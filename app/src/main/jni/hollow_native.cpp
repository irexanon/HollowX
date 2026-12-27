#include "plt_hook.h"

#include <android/log.h>
#include <atomic>
#include <cerrno>
#include <cstdarg>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <fcntl.h>
#include <ifaddrs.h>
#include <jni.h>
#include <mutex>
#include <shared_mutex>
#include <string>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <unistd.h>
#include <unordered_map>

#ifndef MFD_CLOEXEC
#define MFD_CLOEXEC 0x0001U
#endif

#define LOG_TAG "HollowNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int HOLLOW_NATIVE_ABI_VERSION = 1;

// Thread-safe runtime state
std::shared_mutex g_state_mutex;
std::unordered_map<std::string, std::string> g_spoof_props;
std::string g_spoof_mac;
std::string g_synthetic_boot_id;
std::atomic<bool> g_hide_vpn_interfaces{false};
std::atomic<bool> g_filter_proc_route{false};
std::atomic<int> g_total_patched_slots{0};

// Original function pointers
using SystemPropGetFn = int (*)(const char*, char*);
using PropCallbackFn = void (*)(void*, const char*, const char*, uint32_t);
using SystemPropReadCbFn = void (*)(const prop_info*, PropCallbackFn, void*);
using GetIfAddrsFn = int (*)(struct ifaddrs**);
using FreeIfAddrsFn = void (*)(struct ifaddrs*);
using OpenFn = int (*)(const char*, int, ...);
using OpenAtFn = int (*)(int, const char*, int, ...);

SystemPropGetFn g_orig_system_property_get = nullptr;
SystemPropReadCbFn g_orig_system_property_read_callback = nullptr;
GetIfAddrsFn g_orig_getifaddrs = nullptr;
FreeIfAddrsFn g_orig_freeifaddrs = nullptr;
OpenFn g_orig_open = nullptr;
OpenAtFn g_orig_openat = nullptr;

// Track original getifaddrs head pointers so freeifaddrs() frees safely without leaks
std::mutex g_ifaddrs_map_mutex;
std::unordered_map<struct ifaddrs*, struct ifaddrs*> g_ifaddrs_orig_heads;

static bool is_vpn_iface_name(const char* name) {
    if (name == nullptr) return false;
    return std::strncmp(name, "tun", 3) == 0 ||
           std::strncmp(name, "wg", 2) == 0 ||
           std::strncmp(name, "ppp", 3) == 0 ||
           std::strncmp(name, "tap", 3) == 0 ||
           std::strncmp(name, "utun", 4) == 0 ||
           std::strncmp(name, "ipsec", 5) == 0;
}

static int create_memfd_with_content(const std::string& content) {
    int fd = -1;
#ifdef __NR_memfd_create
    fd = static_cast<int>(syscall(__NR_memfd_create, "hollow_vfile", MFD_CLOEXEC));
#endif
    if (fd >= 0) {
        const char* data = content.data();
        size_t remaining = content.size();
        while (remaining > 0) {
            ssize_t w = write(fd, data, remaining);
            if (w <= 0) break;
            data += w;
            remaining -= static_cast<size_t>(w);
        }
        lseek(fd, 0, SEEK_SET);
        return fd;
    }

    // Fallback for older kernels without memfd_create: pipe2
    int pipefds[2] = {-1, -1};
    if (pipe2(pipefds, O_CLOEXEC) == 0) {
        if (!content.empty()) {
            (void)write(pipefds[1], content.data(), content.size());
        }
        close(pipefds[1]);
        return pipefds[0];
    }
    return -1;
}

static int maybe_open_virtual_path(const char* pathname, int flags) {
    if (pathname == nullptr) return -1;
    // Only intercept read-only opens
    if ((flags & O_ACCMODE) != O_RDONLY) return -1;

    // 1. /sys/class/net/wlan0/address or eth0/address -> Spoofed MAC
    if (std::strcmp(pathname, "/sys/class/net/wlan0/address") == 0 ||
        std::strcmp(pathname, "/sys/class/net/eth0/address") == 0) {
        std::string mac;
        {
            std::shared_lock<std::shared_mutex> lock(g_state_mutex);
            mac = g_spoof_mac;
        }
        if (!mac.empty()) {
            return create_memfd_with_content(mac + "\n");
        }
    }

    // 2. /proc/sys/kernel/random/boot_id -> Consistent synthetic per-app boot ID
    if (std::strcmp(pathname, "/proc/sys/kernel/random/boot_id") == 0) {
        std::string boot_id;
        {
            std::shared_lock<std::shared_mutex> lock(g_state_mutex);
            boot_id = g_synthetic_boot_id;
        }
        if (!boot_id.empty()) {
            return create_memfd_with_content(boot_id + "\n");
        }
    }

    // 3. /proc/net/route -> Filter out VPN TUN/WG/PPP route entries when enabled
    if (g_filter_proc_route.load(std::memory_order_relaxed) &&
        std::strcmp(pathname, "/proc/net/route") == 0) {
        int real_fd = g_orig_openat != nullptr
                          ? g_orig_openat(AT_FDCWD, pathname, flags, 0)
                          : static_cast<int>(syscall(__NR_openat, AT_FDCWD, pathname, flags, 0));
        if (real_fd < 0) return -1;

        std::string raw;
        char buf[4096];
        ssize_t n;
        while ((n = read(real_fd, buf, sizeof(buf))) > 0) {
            raw.append(buf, static_cast<size_t>(n));
            if (raw.size() > 262144) break;
        }
        close(real_fd);

        std::string filtered;
        filtered.reserve(raw.size());
        size_t pos = 0;
        while (pos < raw.size()) {
            size_t nl = raw.find('\n', pos);
            size_t end = (nl == std::string::npos) ? raw.size() : (nl + 1);
            std::string line = raw.substr(pos, end - pos);
            if (!is_vpn_iface_name(line.c_str())) {
                filtered.append(line);
            }
            pos = end;
        }
        return create_memfd_with_content(filtered);
    }

    return -1;
}

// --- Hook Replacements ---

int hook_system_property_get(const char* name, char* value) {
    if (name != nullptr && value != nullptr) {
        std::shared_lock<std::shared_mutex> lock(g_state_mutex);
        auto it = g_spoof_props.find(name);
        if (it != g_spoof_props.end()) {
            size_t copy_len = it->second.size();
            if (copy_len >= PROP_VALUE_MAX) {
                copy_len = PROP_VALUE_MAX - 1;
            }
            std::memcpy(value, it->second.data(), copy_len);
            value[copy_len] = '\0';
            return static_cast<int>(copy_len);
        }
    }
    if (g_orig_system_property_get != nullptr) {
        return g_orig_system_property_get(name, value);
    }
    return __system_property_get(name, value);
}

struct PropCbProxy {
    PropCallbackFn orig_cb;
    void* orig_cookie;
};

static void prop_cb_trampoline(void* cookie, const char* name, const char* value, uint32_t serial) {
    auto* proxy = static_cast<PropCbProxy*>(cookie);
    if (proxy == nullptr || proxy->orig_cb == nullptr) return;
    if (name != nullptr) {
        std::string spoofed;
        bool found = false;
        {
            std::shared_lock<std::shared_mutex> lock(g_state_mutex);
            auto it = g_spoof_props.find(name);
            if (it != g_spoof_props.end()) {
                spoofed = it->second;
                found = true;
            }
        }
        if (found) {
            proxy->orig_cb(proxy->orig_cookie, name, spoofed.c_str(), serial);
            return;
        }
    }
    proxy->orig_cb(proxy->orig_cookie, name, value, serial);
}

void hook_system_property_read_callback(
    const prop_info* pi,
    PropCallbackFn callback,
    void* cookie) {
    if (g_orig_system_property_read_callback == nullptr) return;
    if (callback == nullptr) {
        g_orig_system_property_read_callback(pi, callback, cookie);
        return;
    }
    PropCbProxy proxy{callback, cookie};
    g_orig_system_property_read_callback(pi, &prop_cb_trampoline, &proxy);
}

int hook_getifaddrs(struct ifaddrs** ifap) {
    int rc = g_orig_getifaddrs != nullptr ? g_orig_getifaddrs(ifap) : getifaddrs(ifap);
    if (rc != 0 || ifap == nullptr || *ifap == nullptr) return rc;
    if (!g_hide_vpn_interfaces.load(std::memory_order_relaxed)) return rc;

    struct ifaddrs* orig_head = *ifap;
    struct ifaddrs* new_head = nullptr;
    struct ifaddrs* tail = nullptr;

    struct ifaddrs* cur = orig_head;
    while (cur != nullptr) {
        struct ifaddrs* next = cur->ifa_next;
        if (!is_vpn_iface_name(cur->ifa_name)) {
            if (new_head == nullptr) {
                new_head = cur;
                tail = cur;
            } else {
                tail->ifa_next = cur;
                tail = cur;
            }
            tail->ifa_next = nullptr;
        }
        cur = next;
    }

    // Preserve mapping so freeifaddrs() releases original allocation cleanly
    if (new_head != orig_head) {
        std::lock_guard<std::mutex> lock(g_ifaddrs_map_mutex);
        g_ifaddrs_orig_heads[new_head] = orig_head;
    }
    *ifap = new_head;
    return 0;
}

void hook_freeifaddrs(struct ifaddrs* ifa) {
    struct ifaddrs* to_free = ifa;
    {
        std::lock_guard<std::mutex> lock(g_ifaddrs_map_mutex);
        auto it = g_ifaddrs_orig_heads.find(ifa);
        if (it != g_ifaddrs_orig_heads.end()) {
            to_free = it->second;
            g_ifaddrs_orig_heads.erase(it);
        }
    }
    if (g_orig_freeifaddrs != nullptr) {
        g_orig_freeifaddrs(to_free);
    } else {
        freeifaddrs(to_free);
    }
}

int hook_open(const char* pathname, int flags, ...) {
    mode_t mode = 0;
    if ((flags & O_CREAT) != 0 || (flags & O_TMPFILE) == O_TMPFILE) {
        va_list ap;
        va_start(ap, flags);
        mode = static_cast<mode_t>(va_arg(ap, int));
        va_end(ap);
    }

    int vfd = maybe_open_virtual_path(pathname, flags);
    if (vfd >= 0) return vfd;

    if (g_orig_open != nullptr) {
        return g_orig_open(pathname, flags, mode);
    }
    return static_cast<int>(syscall(__NR_openat, AT_FDCWD, pathname, flags, mode));
}

int hook_openat(int dirfd, const char* pathname, int flags, ...) {
    mode_t mode = 0;
    if ((flags & O_CREAT) != 0 || (flags & O_TMPFILE) == O_TMPFILE) {
        va_list ap;
        va_start(ap, flags);
        mode = static_cast<mode_t>(va_arg(ap, int));
        va_end(ap);
    }

    if (dirfd == AT_FDCWD || (pathname != nullptr && pathname[0] == '/')) {
        int vfd = maybe_open_virtual_path(pathname, flags);
        if (vfd >= 0) return vfd;
    }

    if (g_orig_openat != nullptr) {
        return g_orig_openat(dirfd, pathname, flags, mode);
    }
    return static_cast<int>(syscall(__NR_openat, dirfd, pathname, flags, mode));
}

std::string jstring_to_std(JNIEnv* env, jstring jstr) {
    if (jstr == nullptr) return "";
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (chars == nullptr) return "";
    std::string out(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return out;
}

} // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_com_hollow_app_isolation_hook_HollowNativeBridge_nativeGetAbiVersion(
    JNIEnv* /*env*/, jobject /*thiz*/) {
    return HOLLOW_NATIVE_ABI_VERSION;
}

JNIEXPORT jboolean JNICALL
Java_com_hollow_app_isolation_hook_HollowNativeBridge_nativeApplyTimezone(
    JNIEnv* env, jobject /*thiz*/, jstring tzId) {
    std::string tz = jstring_to_std(env, tzId);
    if (tz.empty()) return JNI_FALSE;
    if (setenv("TZ", tz.c_str(), 1) != 0) {
        return JNI_FALSE;
    }
    tzset();
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_hollow_app_isolation_hook_HollowNativeBridge_nativeSetSpoofProperty(
    JNIEnv* env, jobject /*thiz*/, jstring key, jstring value) {
    std::string k = jstring_to_std(env, key);
    std::string v = jstring_to_std(env, value);
    if (k.empty()) return;
    std::unique_lock<std::shared_mutex> lock(g_state_mutex);
    if (v.empty()) {
        g_spoof_props.erase(k);
    } else {
        g_spoof_props[k] = v;
    }
}

JNIEXPORT void JNICALL
Java_com_hollow_app_isolation_hook_HollowNativeBridge_nativeClearSpoofProperties(
    JNIEnv* /*env*/, jobject /*thiz*/) {
    std::unique_lock<std::shared_mutex> lock(g_state_mutex);
    g_spoof_props.clear();
}

JNIEXPORT void JNICALL
Java_com_hollow_app_isolation_hook_HollowNativeBridge_nativeConfigureNetworkStealth(
    JNIEnv* env,
    jobject /*thiz*/,
    jboolean hideVpnInterfaces,
    jboolean filterProcRoute,
    jstring spoofMac,
    jstring syntheticBootId) {
    g_hide_vpn_interfaces.store(hideVpnInterfaces == JNI_TRUE, std::memory_order_relaxed);
    g_filter_proc_route.store(filterProcRoute == JNI_TRUE, std::memory_order_relaxed);
    std::string mac = jstring_to_std(env, spoofMac);
    std::string boot = jstring_to_std(env, syntheticBootId);
    std::unique_lock<std::shared_mutex> lock(g_state_mutex);
    g_spoof_mac = mac;
    g_synthetic_boot_id = boot;
}

JNIEXPORT jint JNICALL
Java_com_hollow_app_isolation_hook_HollowNativeBridge_nativeInstallPltHooks(
    JNIEnv* /*env*/, jobject /*thiz*/) {
    int total = 0;
    total += hollow::plt::hook_symbol_all_app_dsos(
        "__system_property_get",
        reinterpret_cast<void*>(&hook_system_property_get),
        reinterpret_cast<void**>(&g_orig_system_property_get));
    total += hollow::plt::hook_symbol_all_app_dsos(
        "__system_property_read_callback",
        reinterpret_cast<void*>(&hook_system_property_read_callback),
        reinterpret_cast<void**>(&g_orig_system_property_read_callback));
    total += hollow::plt::hook_symbol_all_app_dsos(
        "getifaddrs",
        reinterpret_cast<void*>(&hook_getifaddrs),
        reinterpret_cast<void**>(&g_orig_getifaddrs));
    total += hollow::plt::hook_symbol_all_app_dsos(
        "freeifaddrs",
        reinterpret_cast<void*>(&hook_freeifaddrs),
        reinterpret_cast<void**>(&g_orig_freeifaddrs));
    total += hollow::plt::hook_symbol_all_app_dsos(
        "open",
        reinterpret_cast<void*>(&hook_open),
        reinterpret_cast<void**>(&g_orig_open));
    total += hollow::plt::hook_symbol_all_app_dsos(
        "openat",
        reinterpret_cast<void*>(&hook_openat),
        reinterpret_cast<void**>(&g_orig_openat));

    g_total_patched_slots.fetch_add(total, std::memory_order_relaxed);
    LOGI("HollowNative PLT hooks installed (%d new slots, %d total)", total, g_total_patched_slots.load());
    return total;
}

JNIEXPORT jint JNICALL
Java_com_hollow_app_isolation_hook_HollowNativeBridge_nativeGetPatchedSlotCount(
    JNIEnv* /*env*/, jobject /*thiz*/) {
    return g_total_patched_slots.load(std::memory_order_relaxed);
}

} // extern "C"
