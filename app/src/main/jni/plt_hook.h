#pragma once

#include <cstddef>

namespace hollow::plt {

/**
 * Installs a clean-room ELF PLT/GOT hook for `symbol_name` across currently loaded
 * application & SDK shared objects (skipping core Android linker, ART, libc, and
 * libhollow_native.so itself for maximum process stability).
 *
 * Returns the number of GOT slots patched.
 */
int hook_symbol_all_app_dsos(const char* symbol_name, void* replacement, void** out_original);

} // namespace hollow::plt
