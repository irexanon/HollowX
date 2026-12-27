package com.hollow.app.isolation.hook

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.RegionPresetCatalog
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.net.NetworkInterface
import java.util.Locale

/**
 * Pure, unit-testable evaluator for Hollow's fail-closed Pre-Launch Environment Guard.
 * Evaluates raw unhooked system baseline signals, proxy/TUN state, blocked-country rules,
 * and last verified exit-IP country before allowing a target Activity to render.
 */
object PreLaunchGuardEvaluator {

    enum class ViolationCode {
        TARGET_COUNTRY_BLOCKED,
        RAW_SYSTEM_COUNTRY_BLOCKED,
        NON_TUN_HTTP_PROXY_LEAK,
        EXIT_IP_COUNTRY_BLOCKED,
        EXIT_IP_REGION_MISMATCH
    }

    data class Violation(
        val code: ViolationCode,
        val summary: String
    )

    data class RawSystemBaseline(
        val rawSimCountryIso: String = "",
        val rawLocaleCountryIso: String = "",
        val rawHttpProxyHost: String = "",
        val hasTunInterface: Boolean = false
    )

    data class GuardDecision(
        val allowed: Boolean,
        val violations: List<Violation>
    )

    fun evaluate(
        rule: IsolationRuleManager.IdentitySpoofRule,
        baseline: RawSystemBaseline
    ): GuardDecision {
        if (!rule.preLaunchGuardEnabled) {
            return GuardDecision(allowed = true, violations = emptyList())
        }

        val violations = ArrayList<Violation>(4)
        val blockedCsv = rule.guardBlockedCountries

        // 1. Target spoofed region itself must not be in the blocked country list
        if (rule.isIdentitySpoofed && RegionPresetCatalog.isCountryBlocked(rule.spoofNetworkCountryIso, blockedCsv)) {
            violations.add(
                Violation(
                    code = ViolationCode.TARGET_COUNTRY_BLOCKED,
                    summary = "Configured target region (${rule.spoofNetworkCountryIso.uppercase(Locale.US)}) is in blocked countries"
                )
            )
        }

        // 2. If identity spoofing is disabled, raw SIM/locale country must not be blocked
        if (!rule.isIdentitySpoofed) {
            val rawCountry = baseline.rawSimCountryIso.ifBlank { baseline.rawLocaleCountryIso }
            if (RegionPresetCatalog.isCountryBlocked(rawCountry, blockedCsv)) {
                violations.add(
                    Violation(
                        code = ViolationCode.RAW_SYSTEM_COUNTRY_BLOCKED,
                        summary = "Raw device region (${rawCountry.uppercase(Locale.US)}) is blocked while spoofing is off"
                    )
                )
            }
        }

        // 3. Detect leaky non-TUN HTTP proxy (e.g. Wi-Fi manual HTTP proxy without TUN VPN)
        if (rule.guardBlockHttpProxy && !rule.vpnProxyEnabled) {
            if (baseline.rawHttpProxyHost.isNotBlank() && !baseline.hasTunInterface) {
                violations.add(
                    Violation(
                        code = ViolationCode.NON_TUN_HTTP_PROXY_LEAK,
                        summary = "Non-TUN system HTTP proxy detected (${baseline.rawHttpProxyHost})"
                    )
                )
            }
        }

        // 4. Verified exit-IP country check (blocked country or region mismatch)
        val exitCountry = rule.lastVerifiedExitCountry.trim().uppercase(Locale.US)
        if (rule.guardBlockIpMismatch && exitCountry.length == 2) {
            if (RegionPresetCatalog.isCountryBlocked(exitCountry, blockedCsv)) {
                violations.add(
                    Violation(
                        code = ViolationCode.EXIT_IP_COUNTRY_BLOCKED,
                        summary = "Exit IP country ($exitCountry) is in blocked countries"
                    )
                )
            } else if (rule.isIdentitySpoofed && rule.spoofNetworkCountryIso.isNotBlank()) {
                val targetIso = rule.spoofNetworkCountryIso.trim().uppercase(Locale.US)
                if (targetIso.length == 2 && exitCountry != targetIso) {
                    violations.add(
                        Violation(
                            code = ViolationCode.EXIT_IP_REGION_MISMATCH,
                            summary = "Exit IP ($exitCountry) does not match spoofed region ($targetIso)"
                        )
                    )
                }
            }
        }

        return GuardDecision(allowed = violations.isEmpty(), violations = violations)
    }
}

/**
 * Runtime Activity hook for Hollow's fail-closed Pre-Launch Guard.
 * Captures unhooked raw baseline once before spoofing hooks attach, then validates every
 * Activity presentation before the target app renders sensitive UI.
 */
internal object PreLaunchEnvironmentGuard {

    private val TUN_PREFIXES = listOf("tun", "ppp", "wg", "utun", "ipsec", "tap")

    @Volatile
    private var capturedBaseline: PreLaunchGuardEvaluator.RawSystemBaseline? = null

    /**
     * MUST be invoked BEFORE spoofing hooks attach so raw SIM/Locale/Proxy/TUN signals
     * are recorded without self-spoofing contamination.
     */
    fun captureRawBaselineOnce(): PreLaunchGuardEvaluator.RawSystemBaseline {
        capturedBaseline?.let { return it }
        val rawSimIso = readRawSystemProperty("gsm.sim.operator.iso-country")
            .ifBlank { readRawSystemProperty("gsm.operator.iso-country") }
        val rawLocaleCountry = try {
            Locale.getDefault().country.orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val rawProxyHost = try {
            System.getProperty("http.proxyHost")?.trim().orEmpty()
                .ifBlank { System.getProperty("https.proxyHost")?.trim().orEmpty() }
        } catch (_: Throwable) {
            ""
        }
        val hasTun = try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            var found = false
            while (ifaces != null && ifaces.hasMoreElements()) {
                val ni = ifaces.nextElement()
                val name = ni.name?.lowercase(Locale.US).orEmpty()
                if (ni.isUp && TUN_PREFIXES.any { name.startsWith(it) }) {
                    found = true
                    break
                }
            }
            found
        } catch (_: Throwable) {
            false
        }
        val baseline = PreLaunchGuardEvaluator.RawSystemBaseline(
            rawSimCountryIso = rawSimIso,
            rawLocaleCountryIso = rawLocaleCountry,
            rawHttpProxyHost = rawProxyHost,
            hasTunInterface = hasTun
        )
        capturedBaseline = baseline
        return baseline
    }

    fun attach(
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        auditReporter: (String, String, String, String, String, String) -> Unit
    ) {
        val baseline = captureRawBaselineOnce()
        val enforceHook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val activity = param.thisObject as? Activity ?: return
                val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                if (!rule.preLaunchGuardEnabled) return

                val decision = PreLaunchGuardEvaluator.evaluate(rule, baseline)
                if (!decision.allowed) {
                    val reasonText = decision.violations.joinToString("\n• ", prefix = "• ") { it.summary }
                    auditReporter(
                        currentPkg,
                        "prelaunch_guard",
                        "Pre-Launch Guard Blocked • ${decision.violations.first().code.name}",
                        "BLOCKED",
                        "GUARD",
                        decision.violations.joinToString("; ") { it.code.name }
                    )
                    activity.runOnUiThread {
                        installFailClosedOverlay(activity, currentPkg, reasonText)
                    }
                }
            }
        }

        try {
            XposedBridge.hookAllMethods(Activity::class.java, "onCreate", enforceHook)
        } catch (_: Throwable) {}
        try {
            XposedBridge.hookAllMethods(Activity::class.java, "onStart", enforceHook)
        } catch (_: Throwable) {}
    }

    private fun installFailClosedOverlay(
        activity: Activity,
        pkg: String,
        reasons: String
    ) {
        try {
            val dp = { v: Int ->
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    v.toFloat(),
                    activity.resources.displayMetrics
                ).toInt()
            }
            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#0F1115"))
                setPadding(dp(28), dp(40), dp(28), dp(40))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }

            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(22), dp(22), dp(22), dp(22))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1A1E26"))
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(1), Color.parseColor("#E5534B"))
                }
            }

            val title = TextView(activity).apply {
                text = "Hollow Pre-Launch Guard"
                setTextColor(Color.parseColor("#FF7B72"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.DEFAULT_BOLD
            }
            val sub = TextView(activity).apply {
                text = "Launch blocked fail-closed for $pkg to prevent environment leak:"
                setTextColor(Color.parseColor("#C9D1D9"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(0, dp(10), 0, dp(12))
            }
            val body = TextView(activity).apply {
                text = reasons
                setTextColor(Color.parseColor("#F0F6FC"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, 0, 0, dp(18))
            }
            val closeBtn = Button(activity).apply {
                text = "Close App"
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#DA3633"))
                    cornerRadius = dp(12).toFloat()
                }
                setOnClickListener {
                    try {
                        activity.finishAffinity()
                    } catch (_: Throwable) {
                        activity.finish()
                    }
                }
            }

            card.addView(title)
            card.addView(sub)
            card.addView(body)
            card.addView(closeBtn)
            root.addView(card)
            activity.setContentView(root)
        } catch (_: Throwable) {
            try {
                activity.finishAffinity()
            } catch (_: Throwable) {}
        }
    }

    private fun readRawSystemProperty(key: String): String {
        return try {
            val spCls = XposedHelpers.findClassIfExists("android.os.SystemProperties", null) ?: return ""
            (XposedHelpers.callStaticMethod(spCls, "get", key, "") as? String)?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }
}
