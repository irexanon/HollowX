package com.hollow.app.isolation.hook

import android.os.Build
import android.system.Os
import com.hollow.app.isolation.model.DeviceSpoofConsistency
import com.hollow.app.isolation.model.IsolationRuleManager
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Clean-room Kotlin JNI bridge for `libhollow_core.so`.
 *
 * Loads cleanly inside both HollowX's own process (`System.loadLibrary`) and hooked
 * target app processes (via the LSPosed module APK path captured in `initZygote`),
 * with graceful fallback when running on JVM tests or unsupported ABIs.
 */
object HollowNativeBridge {

    private const val LIB_NAME = "hollow_core"

    @Volatile
    private var moduleApkPath: String? = null

    private val loaded = AtomicBoolean(false)
    private val loadAttempted = AtomicBoolean(false)

    private val VPN_IFACE_PREFIXES = listOf("tun", "wg", "ppp", "tap", "utun", "ipsec")

    fun setModuleApkPath(apkPath: String?) {
        if (!apkPath.isNullOrBlank()) {
            moduleApkPath = apkPath.trim()
        }
    }

    fun isLoaded(): Boolean = loaded.get()

    fun ensureLoaded(): Boolean {
        if (loaded.get()) return true
        if (!loadAttempted.compareAndSet(false, true)) return loaded.get()

        // 1. Try standard library path (works inside HollowX manager process)
        val stdOk = runCatching {
            System.loadLibrary(LIB_NAME)
            true
        }.getOrDefault(false)
        if (stdOk) {
            loaded.set(true)
            return true
        }

        // 2. Inside a hooked third-party app process, load from HollowX module APK/lib dir
        val apkPath = moduleApkPath
        if (!apkPath.isNullOrBlank()) {
            val abiCandidates = resolveNativeLibraryCandidates(apkPath, Build.SUPPORTED_ABIS.toList())
            for (candidate in abiCandidates) {
                val ok = runCatching {
                    System.load(candidate)
                    true
                }.getOrDefault(false)
                if (ok) {
                    loaded.set(true)
                    return true
                }
            }
        }
        return false
    }

    /**
     * Pure helper resolving candidate native library paths from a module APK path
     * (supporting both extracted `useLegacyPackaging = true` dirs and APK zip-backed `.so`).
     */
    internal fun resolveNativeLibraryCandidates(
        apkPath: String,
        supportedAbis: List<String>
    ): List<String> {
        val cleanApk = apkPath.trim()
        if (cleanApk.isEmpty()) return emptyList()
        val parentDir = File(cleanApk).parent.orEmpty()
        val candidates = LinkedHashSet<String>()
        for (abi in supportedAbis) {
            val archDir = when (abi) {
                "arm64-v8a" -> "arm64"
                "armeabi-v7a" -> "arm"
                "x86_64" -> "x86_64"
                "x86" -> "x86"
                else -> abi
            }
            if (parentDir.isNotEmpty()) {
                candidates.add("$parentDir/lib/$archDir/lib$LIB_NAME.so")
                candidates.add("$parentDir/lib/$abi/lib$LIB_NAME.so")
            }
            candidates.add("$cleanApk!/lib/$abi/lib$LIB_NAME.so")
        }
        return candidates.toList()
    }

    /**
     * Pure helper computing the native Bionic property override map for a spoof rule.
     */
    internal fun buildNativePropertyMap(
        rule: IsolationRuleManager.IdentitySpoofRule,
        hostAndroidRelease: String,
        effectiveTimezoneId: String?
    ): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        if (rule.isDeviceModelSpoofActive()) {
            if (rule.brand.isNotBlank()) {
                map["ro.product.brand"] = rule.brand
                map["ro.product.system.brand"] = rule.brand
                map["ro.product.vendor.brand"] = rule.brand
            }
            if (rule.manufacturer.isNotBlank()) {
                map["ro.product.manufacturer"] = rule.manufacturer
                map["ro.product.system.manufacturer"] = rule.manufacturer
            }
            if (rule.model.isNotBlank()) {
                map["ro.product.model"] = rule.model
                map["ro.product.system.model"] = rule.model
            }
            if (rule.device.isNotBlank()) {
                map["ro.product.device"] = rule.device
                map["ro.product.system.device"] = rule.device
            }
            if (rule.product.isNotBlank()) {
                map["ro.product.name"] = rule.product
            }
            if (rule.board.isNotBlank()) {
                map["ro.product.board"] = rule.board
            }
            if (rule.fingerprint.isNotBlank()) {
                val alignedFp = DeviceSpoofConsistency.alignFingerprintWithHostRelease(
                    rule.fingerprint,
                    hostAndroidRelease
                )
                map["ro.build.fingerprint"] = alignedFp
                map["ro.system.build.fingerprint"] = alignedFp
                map["ro.vendor.build.fingerprint"] = alignedFp
            }
        }
        if (!effectiveTimezoneId.isNullOrBlank()) {
            map["persist.sys.timezone"] = effectiveTimezoneId.trim()
        }
        if (rule.carrierName.isNotBlank()) {
            map["gsm.operator.alpha"] = rule.carrierName
            map["gsm.sim.operator.alpha"] = rule.carrierName
        }
        if (rule.simOperator.isNotBlank()) {
            map["gsm.operator.numeric"] = rule.simOperator
            map["gsm.sim.operator.numeric"] = rule.simOperator
        }
        if (rule.spoofNetworkCountryIso.isNotBlank()) {
            val iso = rule.spoofNetworkCountryIso.trim().lowercase(Locale.US)
            map["gsm.operator.iso-country"] = iso
            map["gsm.sim.operator.iso-country"] = iso
        }
        return map
    }

    /**
     * Formats an RFC-compliant HTTP `Accept-Language` header matching a spoofed BCP-47 locale tag
     * (e.g. `"ja-JP"` -> `"ja-JP,ja;q=0.9,en;q=0.5"`, `"en-US"` -> `"en-US,en;q=0.9"`).
     */
    internal fun formatAcceptLanguageHeader(localeTag: String): String {
        val locale = DeviceSpoofConsistency.resolveLocaleForTag(localeTag) ?: return ""
        val lang = locale.language.ifBlank { return "" }
        val country = locale.country
        val fullTag = if (country.isNotBlank()) "$lang-$country" else lang
        return if (lang.equals("en", ignoreCase = true)) {
            if (country.isNotBlank()) "$fullTag,en;q=0.9" else "en;q=0.9"
        } else {
            if (country.isNotBlank()) "$fullTag,$lang;q=0.9,en;q=0.5" else "$lang;q=0.9,en;q=0.5"
        }
    }

    /**
     * Pure helper mirroring native C++ VPN interface name filtering.
     */
    internal fun isVpnInterfaceName(name: String): Boolean {
        val clean = name.trim().lowercase(Locale.US)
        return VPN_IFACE_PREFIXES.any { clean.startsWith(it) }
    }

    /**
     * Pure helper mirroring native `/proc/net/route` VPN route stripping.
     */
    internal fun filterProcNetRoute(raw: String): String {
        if (raw.isEmpty()) return ""
        return raw.lineSequence()
            .filter { line ->
                val iface = line.trimStart().substringBefore('\t').substringBefore(' ')
                iface.isEmpty() || !isVpnInterfaceName(iface)
            }
            .joinToString("\n")
    }

    /**
     * Generates a deterministic per-package synthetic UUID for `/proc/sys/kernel/random/boot_id`.
     */
    internal fun deriveSyntheticBootId(packageName: String, seedHex: String): String {
        val input = "hollow_boot_id:${packageName.trim()}:${seedHex.trim()}".toByteArray()
        return UUID.nameUUIDFromBytes(input).toString()
    }

    /**
     * Applies POSIX `TZ` environment sync (via `Os.setenv` AND native `tzset()` when loaded),
     * populates native Bionic property spoof table, configures native `getifaddrs` / `openat`
     * stealth filters, and installs PLT hooks across loaded app/SDK DSOs.
     *
     * Returns the number of patched GOT/PLT slots (or 0 if native lib is not loaded).
     */
    fun applyRuleToNativeRuntime(
        packageName: String,
        rule: IsolationRuleManager.IdentitySpoofRule,
        hostAndroidRelease: String,
        effectiveTimezoneId: String?
    ): Int {
        // 1. POSIX TZ env var works even without .so via android.system.Os.setenv
        if (!effectiveTimezoneId.isNullOrBlank()) {
            runCatching { Os.setenv("TZ", effectiveTimezoneId.trim(), true) }
        }

        if (!ensureLoaded()) return 0

        if (!effectiveTimezoneId.isNullOrBlank()) {
            runCatching { nativeApplyTimezone(effectiveTimezoneId.trim()) }
        }

        runCatching {
            nativeClearSpoofProperties()
            val props = buildNativePropertyMap(rule, hostAndroidRelease, effectiveTimezoneId)
            for ((k, v) in props) {
                nativeSetSpoofProperty(k, v)
            }
        }

        val bootId = if (rule.isDeviceIdsSpoofActive() || rule.hideCloneEnvironment) {
            deriveSyntheticBootId(packageName, rule.androidId.ifBlank { packageName })
        } else {
            ""
        }
        val hideVpn = rule.hideVpnAndProxy || rule.vpnProxyEnabled
        runCatching {
            nativeConfigureNetworkStealth(
                hideVpnInterfaces = hideVpn,
                filterProcRoute = hideVpn,
                spoofMac = if (rule.isDeviceIdsSpoofActive()) rule.macAddress.trim() else "",
                syntheticBootId = bootId
            )
        }

        return runCatching { nativeInstallPltHooks() }.getOrDefault(0)
    }

    fun getAbiVersionSafe(): Int {
        if (!ensureLoaded()) return 0
        return runCatching { nativeGetAbiVersion() }.getOrDefault(0)
    }

    fun getPatchedSlotCountSafe(): Int {
        if (!loaded.get()) return 0
        return runCatching { nativeGetPatchedSlotCount() }.getOrDefault(0)
    }

    // --- JNI Native Declarations ---
    private external fun nativeGetAbiVersion(): Int
    private external fun nativeApplyTimezone(tzId: String): Boolean
    private external fun nativeSetSpoofProperty(key: String, value: String)
    private external fun nativeClearSpoofProperties()
    private external fun nativeConfigureNetworkStealth(
        hideVpnInterfaces: Boolean,
        filterProcRoute: Boolean,
        spoofMac: String,
        syntheticBootId: String
    )
    private external fun nativeInstallPltHooks(): Int
    private external fun nativeGetPatchedSlotCount(): Int
}
