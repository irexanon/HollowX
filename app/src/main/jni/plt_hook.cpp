#include "plt_hook.h"

#include <android/log.h>
#include <cstdint>
#include <cstring>
#include <dlfcn.h>
#include <elf.h>
#include <link.h>
#include <mutex>
#include <string>
#include <sys/mman.h>
#include <unistd.h>
#include <unordered_set>

#define LOG_TAG "HollowNativePlt"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

namespace hollow::plt {

namespace {

std::mutex g_plt_mutex;
std::unordered_set<uintptr_t> g_patched_slots;

#if defined(__LP64__)
using ElfEhdr = Elf64_Ehdr;
using ElfPhdr = Elf64_Phdr;
using ElfDyn = Elf64_Dyn;
using ElfSym = Elf64_Sym;
using ElfRel = Elf64_Rel;
using ElfRela = Elf64_Rela;
#define ELF_R_SYM(i) ELF64_R_SYM(i)
#define ELF_R_TYPE(i) ELF64_R_TYPE(i)
#else
using ElfEhdr = Elf32_Ehdr;
using ElfPhdr = Elf32_Phdr;
using ElfDyn = Elf32_Dyn;
using ElfSym = Elf32_Sym;
using ElfRel = Elf32_Rel;
using ElfRela = Elf32_Rela;
#define ELF_R_SYM(i) ELF32_R_SYM(i)
#define ELF_R_TYPE(i) ELF32_R_TYPE(i)
#endif

static bool is_jump_slot_reloc(uintptr_t type) {
#if defined(__aarch64__)
    return type == R_AARCH64_JUMP_SLOT || type == R_AARCH64_GLOB_DAT;
#elif defined(__arm__)
    return type == R_ARM_JUMP_SLOT || type == R_ARM_GLOB_DAT;
#elif defined(__x86_64__)
    return type == R_X86_64_JUMP_SLOT || type == R_X86_64_GLOB_DAT;
#elif defined(__i386__)
    return type == R_386_JMP_SLOT || type == R_386_GLOB_DAT;
#else
    (void)type;
    return false;
#endif
}

static bool should_skip_dso(const char* name) {
    if (name == nullptr || name[0] == '\0') return true;
    // Never hook our own runtime, linker, vDSO, bionic core, or ART VM
    if (std::strstr(name, "libhollow_native.so") != nullptr) return true;
    if (std::strstr(name, "linux-vdso") != nullptr) return true;
    if (std::strstr(name, "/linker") != nullptr) return true;
    if (std::strstr(name, "/libc.so") != nullptr) return true;
    if (std::strstr(name, "/libm.so") != nullptr) return true;
    if (std::strstr(name, "/libdl.so") != nullptr) return true;
    if (std::strstr(name, "/libart.so") != nullptr) return true;
    if (std::strstr(name, "/libartbase.so") != nullptr) return true;
    if (std::strstr(name, "/liblsposed") != nullptr) return true;
    if (std::strstr(name, "/libdobby") != nullptr) return true;
    // Focus strictly on app/SDK/WebView libraries under /data/, /product/, /vendor/, or APK zip libs
    bool is_app_or_sdk =
        std::strstr(name, "/data/") != nullptr ||
        std::strstr(name, ".apk!") != nullptr ||
        std::strstr(name, "webview") != nullptr ||
        std::strstr(name, "monochrome") != nullptr ||
        std::strstr(name, "trichrome") != nullptr;
    return !is_app_or_sdk;
}

static bool patch_got_slot(void** slot, void* replacement, void** out_original) {
    uintptr_t slot_addr = reinterpret_cast<uintptr_t>(slot);
    if (g_patched_slots.count(slot_addr) != 0) {
        return false;
    }

    long page_size = sysconf(_SC_PAGESIZE);
    if (page_size <= 0) page_size = 4096;
    uintptr_t page_start = slot_addr & ~static_cast<uintptr_t>(page_size - 1);

    if (mprotect(reinterpret_cast<void*>(page_start), static_cast<size_t>(page_size), PROT_READ | PROT_WRITE) != 0) {
        return false;
    }

    void* current = *slot;
    if (current == replacement) {
        mprotect(reinterpret_cast<void*>(page_start), static_cast<size_t>(page_size), PROT_READ);
        return false;
    }

    if (out_original != nullptr && *out_original == nullptr && current != nullptr) {
        *out_original = current;
    }
    *slot = replacement;
    __sync_synchronize();
    g_patched_slots.insert(slot_addr);

    // Restore read-only protection cleanly
    mprotect(reinterpret_cast<void*>(page_start), static_cast<size_t>(page_size), PROT_READ);
    return true;
}

struct HookContext {
    const char* symbol_name;
    void* replacement;
    void** out_original;
    int patched_count;
};

static int phdr_callback(struct dl_phdr_info* info, size_t /*size*/, void* data) {
    auto* ctx = static_cast<HookContext*>(data);
    if (info == nullptr || should_skip_dso(info->dlpi_name)) {
        return 0;
    }

    const ElfDyn* dynamic = nullptr;
    for (uint16_t i = 0; i < info->dlpi_phnum; ++i) {
        if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) {
            dynamic = reinterpret_cast<const ElfDyn*>(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
            break;
        }
    }
    if (dynamic == nullptr) return 0;

    const char* strtab = nullptr;
    const ElfSym* symtab = nullptr;
    uintptr_t jmprel = 0;
    size_t pltrelsz = 0;
    uintptr_t pltrel_type = 0;
    uintptr_t rela = 0;
    size_t relasz = 0;
    uintptr_t rel = 0;
    size_t relsz = 0;

    for (const ElfDyn* d = dynamic; d->d_tag != DT_NULL; ++d) {
        switch (d->d_tag) {
            case DT_STRTAB:
                strtab = reinterpret_cast<const char*>(
                    d->d_un.d_ptr > info->dlpi_addr ? d->d_un.d_ptr : info->dlpi_addr + d->d_un.d_ptr);
                break;
            case DT_SYMTAB:
                symtab = reinterpret_cast<const ElfSym*>(
                    d->d_un.d_ptr > info->dlpi_addr ? d->d_un.d_ptr : info->dlpi_addr + d->d_un.d_ptr);
                break;
            case DT_JMPREL:
                jmprel = d->d_un.d_ptr > info->dlpi_addr ? d->d_un.d_ptr : info->dlpi_addr + d->d_un.d_ptr;
                break;
            case DT_PLTRELSZ:
                pltrelsz = static_cast<size_t>(d->d_un.d_val);
                break;
            case DT_PLTREL:
                pltrel_type = static_cast<uintptr_t>(d->d_un.d_val);
                break;
            case DT_RELA:
                rela = d->d_un.d_ptr > info->dlpi_addr ? d->d_un.d_ptr : info->dlpi_addr + d->d_un.d_ptr;
                break;
            case DT_RELASZ:
                relasz = static_cast<size_t>(d->d_un.d_val);
                break;
            case DT_REL:
                rel = d->d_un.d_ptr > info->dlpi_addr ? d->d_un.d_ptr : info->dlpi_addr + d->d_un.d_ptr;
                break;
            case DT_RELSZ:
                relsz = static_cast<size_t>(d->d_un.d_val);
                break;
            default:
                break;
        }
    }

    if (strtab == nullptr || symtab == nullptr) return 0;

    auto scan_rela = [&](uintptr_t table_addr, size_t byte_size) {
        if (table_addr == 0 || byte_size == 0) return;
        const auto* entries = reinterpret_cast<const ElfRela*>(table_addr);
        size_t count = byte_size / sizeof(ElfRela);
        for (size_t i = 0; i < count; ++i) {
            if (!is_jump_slot_reloc(ELF_R_TYPE(entries[i].r_info))) continue;
            uintptr_t sym_idx = ELF_R_SYM(entries[i].r_info);
            const char* name = strtab + symtab[sym_idx].st_name;
            if (name != nullptr && std::strcmp(name, ctx->symbol_name) == 0) {
                void** got_slot = reinterpret_cast<void**>(info->dlpi_addr + entries[i].r_offset);
                if (patch_got_slot(got_slot, ctx->replacement, ctx->out_original)) {
                    ctx->patched_count++;
                }
            }
        }
    };

    auto scan_rel = [&](uintptr_t table_addr, size_t byte_size) {
        if (table_addr == 0 || byte_size == 0) return;
        const auto* entries = reinterpret_cast<const ElfRel*>(table_addr);
        size_t count = byte_size / sizeof(ElfRel);
        for (size_t i = 0; i < count; ++i) {
            if (!is_jump_slot_reloc(ELF_R_TYPE(entries[i].r_info))) continue;
            uintptr_t sym_idx = ELF_R_SYM(entries[i].r_info);
            const char* name = strtab + symtab[sym_idx].st_name;
            if (name != nullptr && std::strcmp(name, ctx->symbol_name) == 0) {
                void** got_slot = reinterpret_cast<void**>(info->dlpi_addr + entries[i].r_offset);
                if (patch_got_slot(got_slot, ctx->replacement, ctx->out_original)) {
                    ctx->patched_count++;
                }
            }
        }
    };

    if (jmprel != 0 && pltrelsz > 0) {
        if (pltrel_type == DT_RELA) {
            scan_rela(jmprel, pltrelsz);
        } else if (pltrel_type == DT_REL) {
            scan_rel(jmprel, pltrelsz);
        }
    }
    scan_rela(rela, relasz);
    scan_rel(rel, relsz);

    return 0;
}

} // namespace

int hook_symbol_all_app_dsos(const char* symbol_name, void* replacement, void** out_original) {
    if (symbol_name == nullptr || replacement == nullptr) return 0;
    std::lock_guard<std::mutex> lock(g_plt_mutex);

    // Pre-resolve canonical libc address as reliable fallback
    if (out_original != nullptr && *out_original == nullptr) {
        void* sym = dlsym(RTLD_DEFAULT, symbol_name);
        if (sym != nullptr && sym != replacement) {
            *out_original = sym;
        }
    }

    HookContext ctx{symbol_name, replacement, out_original, 0};
    dl_iterate_phdr(phdr_callback, &ctx);
    LOGD("PLT hook [%s] patched %d slots", symbol_name, ctx.patched_count);
    return ctx.patched_count;
}

} // namespace hollow::plt
