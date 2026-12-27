package com.hollow.app.isolation.hook

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.ProxyInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.system.Os
import android.webkit.WebView
import java.net.URLConnection
import com.hollow.app.isolation.model.DeviceSpoofConsistency
import com.hollow.app.isolation.model.IsolationRuleManager
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Locale
import java.util.TimeZone

/**
 * Modular runtime parity hooks closing environment-leak vectors across:
 *  1. TimeZone (java.util.TimeZone, android.icu.util.TimeZone, java.time.ZoneId)
 *  2. Locale & Configuration (Locale, LocaleList, Configuration, Resources, Context)
 *  3. Wi-Fi Scan Sanitization + Deterministic Synthetic Nearby APs
 *  4. HTTP Proxy / LinkProperties / System.getProperty concealment
 */
internal object EnvironmentParityHooks {

    private val inLocaleHook = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    private val inTzHook = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    private val inPropHook = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    fun attach(
        lpparam: XC_LoadPackage.LoadPackageParam,
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        timezoneResolver: (IsolationRuleManager.IdentitySpoofRule) -> String?,
        auditReporter: (String, String, String, String, String, String) -> Unit
    ) {
        attachTimeZoneParityHooks(currentPkg, xSharedPrefs, ruleLookup, timezoneResolver)
        attachLocaleAndConfigParityHooks(lpparam, currentPkg, xSharedPrefs, ruleLookup)
        attachWifiScanSanitizationHooks(currentPkg, xSharedPrefs, ruleLookup, auditReporter)
        attachHttpProxyConcealmentHooks(currentPkg, xSharedPrefs, ruleLookup, auditReporter)
        attachWebViewAndHttpParityHooks(currentPkg, xSharedPrefs, ruleLookup, timezoneResolver)
    }

    private fun attachTimeZoneParityHooks(
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        timezoneResolver: (IsolationRuleManager.IdentitySpoofRule) -> String?
    ) {
        // 1a. java.util.TimeZone.getDefault & getDefaultRef
        val javaTzHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (inTzHook.get() == true) return
                val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                val tzId = timezoneResolver(rule) ?: return
                inTzHook.set(true)
                try {
                    param.result = TimeZone.getTimeZone(tzId)
                } finally {
                    inTzHook.set(false)
                }
            }
        }
        for (method in listOf("getDefault", "getDefaultRef")) {
            try {
                XposedBridge.hookAllMethods(TimeZone::class.java, method, javaTzHook)
            } catch (_: Throwable) {}
        }

        // 1b. android.icu.util.TimeZone.getDefault & getFrozenTimeZone (Android 7+ ICU)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                val icuTzCls = android.icu.util.TimeZone::class.java
                val icuDefaultHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (inTzHook.get() == true) return
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        val tzId = timezoneResolver(rule) ?: return
                        inTzHook.set(true)
                        try {
                            param.result = android.icu.util.TimeZone.getFrozenTimeZone(tzId)
                        } finally {
                            inTzHook.set(false)
                        }
                    }
                }
                XposedBridge.hookAllMethods(icuTzCls, "getDefault", icuDefaultHook)
                XposedBridge.hookAllMethods(
                    icuTzCls,
                    "getFrozenTimeZone",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (inTzHook.get() == true) return
                            val arg = param.args.firstOrNull() as? String ?: return
                            if (arg.isNotBlank()) return
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            val tzId = timezoneResolver(rule) ?: return
                            inTzHook.set(true)
                            try {
                                param.args[0] = tzId
                            } finally {
                                inTzHook.set(false)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        // 1c. java.time.ZoneId.systemDefault (API 26+ / desugared java.time)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val zoneIdCls = XposedHelpers.findClassIfExists("java.time.ZoneId", null)
                if (zoneIdCls != null) {
                    XposedBridge.hookAllMethods(
                        zoneIdCls,
                        "systemDefault",
                        object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                if (inTzHook.get() == true) return
                                val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                                val tzId = timezoneResolver(rule) ?: return
                                inTzHook.set(true)
                                try {
                                    param.result = XposedHelpers.callStaticMethod(zoneIdCls, "of", tzId)
                                } catch (_: Throwable) {
                                } finally {
                                    inTzHook.set(false)
                                }
                            }
                        }
                    )
                }
            } catch (_: Throwable) {}
        }
    }

    private fun attachLocaleAndConfigParityHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?
    ) {
        fun activeLocale(): Locale? {
            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return null
            if (!rule.isIdentitySpoofed || rule.localeTag.isBlank()) return null
            return DeviceSpoofConsistency.resolveLocaleForTag(rule.localeTag)
        }

        // 2a. java.util.Locale.getDefault() and getDefault(Locale.Category)
        try {
            XposedBridge.hookAllMethods(
                Locale::class.java,
                "getDefault",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (inLocaleHook.get() == true) return
                        inLocaleHook.set(true)
                        try {
                            val loc = activeLocale() ?: return
                            param.result = loc
                        } finally {
                            inLocaleHook.set(false)
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 2b. android.os.LocaleList.getDefault() & getAdjustedDefault()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val localeListHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (inLocaleHook.get() == true) return
                    inLocaleHook.set(true)
                    try {
                        val loc = activeLocale() ?: return
                        param.result = LocaleList(loc)
                    } finally {
                        inLocaleHook.set(false)
                    }
                }
            }
            for (method in listOf("getDefault", "getAdjustedDefault")) {
                try {
                    XposedBridge.hookAllMethods(LocaleList::class.java, method, localeListHook)
                } catch (_: Throwable) {}
            }

            // 2c. Configuration.getLocales()
            try {
                XposedBridge.hookAllMethods(
                    Configuration::class.java,
                    "getLocales",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (inLocaleHook.get() == true) return
                            inLocaleHook.set(true)
                            try {
                                val loc = activeLocale() ?: return
                                param.result = LocaleList(loc)
                            } finally {
                                inLocaleHook.set(false)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        // 2d. Resources.getConfiguration()
        try {
            XposedBridge.hookAllMethods(
                Resources::class.java,
                "getConfiguration",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (inLocaleHook.get() == true) return
                        val cfg = param.result as? Configuration ?: return
                        inLocaleHook.set(true)
                        try {
                            val loc = activeLocale() ?: return
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                cfg.setLocales(LocaleList(loc))
                            } else {
                                @Suppress("DEPRECATION")
                                cfg.locale = loc
                            }
                        } catch (_: Throwable) {
                        } finally {
                            inLocaleHook.set(false)
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 2e. ContextImpl / ContextWrapper createConfigurationContext
        val createCfgHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (inLocaleHook.get() == true) return
                val overrideCfg = param.args.firstOrNull() as? Configuration ?: return
                inLocaleHook.set(true)
                try {
                    val loc = activeLocale() ?: return
                    val patched = Configuration(overrideCfg)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        patched.setLocales(LocaleList(loc))
                    } else {
                        @Suppress("DEPRECATION")
                        patched.locale = loc
                    }
                    param.args[0] = patched
                } catch (_: Throwable) {
                } finally {
                    inLocaleHook.set(false)
                }
            }
        }
        try {
            val ctxImplCls = XposedHelpers.findClassIfExists("android.app.ContextImpl", lpparam.classLoader)
            if (ctxImplCls != null) {
                XposedBridge.hookAllMethods(ctxImplCls, "createConfigurationContext", createCfgHook)
            }
        } catch (_: Throwable) {}
        try {
            XposedBridge.hookAllMethods(ContextWrapper::class.java, "createConfigurationContext", createCfgHook)
        } catch (_: Throwable) {}
    }

    private fun attachWifiScanSanitizationHooks(
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        auditReporter: (String, String, String, String, String, String) -> Unit
    ) {
        try {
            XposedBridge.hookAllMethods(
                WifiManager::class.java,
                "getScanResults",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        val shouldSanitize = rule.sanitizeWifiScans &&
                            ((rule.isIdentitySpoofed && rule.spoofWifiBssid) || rule.spoofLocationEnabled)
                        if (!shouldSanitize) return

                        val seed = "${currentPkg}:${rule.androidId.ifBlank { rule.macAddress }}:${rule.spoofNetworkCountryIso}"
                        val connectedSsid = rule.spoofWifiSsid.ifBlank {
                            if (rule.brand.isNotBlank()) "${rule.brand.replaceFirstChar { it.uppercase() }}-5G" else ""
                        }
                        val connectedBssid = rule.spoofWifiBssidValue.ifBlank {
                            if (DeviceSpoofConsistency.isValidUnicastMac(rule.macAddress)) {
                                rule.macAddress.dropLast(2) + "01"
                            } else {
                                ""
                            }
                        }
                        val specs = DeviceSpoofConsistency.generateSyntheticWifiAps(
                            seed = seed,
                            connectedSsid = connectedSsid,
                            connectedBssid = connectedBssid,
                            countryIso = rule.spoofNetworkCountryIso,
                            count = rule.fakeNearbyWifiCount.coerceIn(0, 12)
                        )
                        val results = specs.mapNotNull { buildScanResult(it) }
                        param.result = results
                        auditReporter(
                            currentPkg,
                            "mac_wifi",
                            "Wi-Fi Scan Results Sanitized (${results.size} synthetic APs)",
                            "IDENTITY_SPOOFED",
                            "WIFI_SCAN",
                            ""
                        )
                    }
                }
            )
            XposedBridge.hookAllMethods(
                WifiManager::class.java,
                "startScan",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.sanitizeWifiScans && ((rule.isIdentitySpoofed && rule.spoofWifiBssid) || rule.spoofLocationEnabled)) {
                            param.result = true
                        }
                    }
                }
            )
        } catch (_: Throwable) {}
    }

    @Suppress("DEPRECATION")
    private fun buildScanResult(spec: DeviceSpoofConsistency.SyntheticWifiApSpec): ScanResult? {
        return try {
            val sr = XposedHelpers.newInstance(ScanResult::class.java) as ScanResult
            sr.SSID = spec.ssid
            sr.BSSID = spec.bssid
            sr.level = spec.levelDbm
            sr.frequency = spec.frequencyMhz
            sr.capabilities = spec.capabilities
            sr.timestamp = SystemClock.elapsedRealtimeNanos() / 1_000L
            sr
        } catch (_: Throwable) {
            null
        }
    }

    private fun attachHttpProxyConcealmentHooks(
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        auditReporter: (String, String, String, String, String, String) -> Unit
    ) {
        // 4a. ConnectivityManager.getDefaultProxy() -> null
        try {
            XposedBridge.hookAllMethods(
                ConnectivityManager::class.java,
                "getDefaultProxy",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.hideVpnAndProxy && !rule.vpnProxyEnabled) {
                            param.result = null
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 4b. LinkProperties.getHttpProxy() -> null
        try {
            XposedBridge.hookAllMethods(
                LinkProperties::class.java,
                "getHttpProxy",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.hideVpnAndProxy && !rule.vpnProxyEnabled) {
                            param.result = null
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 4c. ProxyInfo.getHost() -> null, getPort() -> -1
        try {
            XposedBridge.hookAllMethods(
                ProxyInfo::class.java,
                "getHost",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.hideVpnAndProxy && !rule.vpnProxyEnabled) {
                            param.result = null
                        }
                    }
                }
            )
            XposedBridge.hookAllMethods(
                ProxyInfo::class.java,
                "getPort",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.hideVpnAndProxy && !rule.vpnProxyEnabled) {
                            param.result = -1
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 4d. System.getProperty("http.proxyHost" / "https.proxyHost" / "socksProxyHost" / ...)
        try {
            XposedBridge.hookAllMethods(
                System::class.java,
                "getProperty",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (inPropHook.get() == true) return
                        val key = param.args.firstOrNull() as? String ?: return
                        if (!DeviceSpoofConsistency.isSensitiveProxySystemProperty(key)) return
                        inPropHook.set(true)
                        try {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (rule.hideVpnAndProxy && !rule.vpnProxyEnabled) {
                                val defaultVal = param.args.getOrNull(1) as? String
                                param.result = defaultVal
                                auditReporter(
                                    currentPkg,
                                    "vpn_hide",
                                    "System Proxy Property Masked ($key)",
                                    "BLOCKED",
                                    "NET_SHIELD",
                                    ""
                                )
                            }
                        } finally {
                            inPropHook.set(false)
                        }
                    }
                }
            )
        } catch (_: Throwable) {}
    }

    /**
     * Synchronizes POSIX `TZ` env var (for Chromium/V8 `Intl.DateTimeFormat`) and
     * injects consistent `Accept-Language` headers across WebView.loadUrl and URLConnection.
     */
    private fun attachWebViewAndHttpParityHooks(
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        timezoneResolver: (IsolationRuleManager.IdentitySpoofRule) -> String?
    ) {
        // Sync POSIX TZ immediately for active rule
        try {
            val initialRule = ruleLookup(currentPkg, xSharedPrefs)
            val tz = initialRule?.let { timezoneResolver(it) }
            if (!tz.isNullOrBlank()) {
                Os.setenv("TZ", tz.trim(), true)
            }
        } catch (_: Throwable) {}

        // 1. WebView.loadUrl(String, Map<String, String>) -> inject Accept-Language matching spoofed locale
        try {
            XposedHelpers.findAndHookMethod(
                WebView::class.java,
                "loadUrl",
                String::class.java,
                Map::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (!rule.spoofClientHints && !rule.isIdentitySpoofed) return
                        val acceptLang = HollowNativeBridge.formatAcceptLanguageHeader(rule.localeTag)
                        if (acceptLang.isBlank()) return
                        @Suppress("UNCHECKED_CAST")
                        val existing = param.args[1] as? Map<String, String>
                        val merged = LinkedHashMap<String, String>()
                        if (existing != null) merged.putAll(existing)
                        val hasLang = merged.keys.any { it.equals("Accept-Language", ignoreCase = true) }
                        if (!hasLang) {
                            merged["Accept-Language"] = acceptLang
                            param.args[1] = merged
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 2. URLConnection.setRequestProperty(String, String) -> align Accept-Language
        try {
            XposedHelpers.findAndHookMethod(
                URLConnection::class.java,
                "setRequestProperty",
                String::class.java,
                String::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val key = param.args.getOrNull(0) as? String ?: return
                        if (!key.equals("Accept-Language", ignoreCase = true)) return
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (!rule.spoofClientHints && !rule.isIdentitySpoofed) return
                        val acceptLang = HollowNativeBridge.formatAcceptLanguageHeader(rule.localeTag)
                        if (acceptLang.isNotBlank()) {
                            param.args[1] = acceptLang
                        }
                    }
                }
            )
        } catch (_: Throwable) {}
    }
}
