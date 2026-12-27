package com.hollow.app.isolation.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generates clean 1-tap domain routing rule payloads for companion proxy clients
 * (Clash / Mihomo, Sing-box, v2rayNG, and NekoBox) so geo-sensitive domains always
 * route through the user's selected outbound proxy without leaking over direct ISP.
 */
object CompanionRoutingExporter {

    enum class RoutingFormat(val label: String) {
        CLASH_MIHOMO("Clash / Mihomo"),
        SING_BOX("Sing-box"),
        V2RAY_NG("v2rayNG"),
        NEKOBOX("NekoBox")
    }

    val DEFAULT_PRIVACY_DOMAINS: List<String> = listOf(
        "anthropic.com",
        "claude.ai",
        "openai.com",
        "chatgpt.com",
        "googleapis.com",
        "gstatic.com",
        "google.com",
        "recaptcha.net",
        "ipwho.is",
        "ipinfo.io",
        "ipify.org"
    )

    private val KNOWN_CLIENT_PACKAGES = mapOf(
        RoutingFormat.CLASH_MIHOMO to listOf("com.github.kr328.clash", "com.github.metacubex.clash.meta", "com.follow.clash"),
        RoutingFormat.SING_BOX to listOf("io.nekohasekai.sfa"),
        RoutingFormat.V2RAY_NG to listOf("com.v2ray.ang"),
        RoutingFormat.NEKOBOX to listOf("moe.nb4a")
    )

    fun normalizeDomains(rawDomains: List<String>): List<String> {
        return rawDomains.asSequence()
            .map { it.trim().lowercase().removePrefix("http://").removePrefix("https://").substringBefore('/').trimStart('.') }
            .filter { it.isNotEmpty() && '.' in it && !it.contains(' ') }
            .distinct()
            .toList()
    }

    fun generate(
        format: RoutingFormat,
        domains: List<String> = DEFAULT_PRIVACY_DOMAINS,
        outboundTag: String = "PROXY"
    ): String {
        val clean = normalizeDomains(domains)
        return when (format) {
            RoutingFormat.CLASH_MIHOMO -> generateClashYaml(clean)
            RoutingFormat.SING_BOX -> generateSingBoxJson(clean)
            RoutingFormat.V2RAY_NG -> generateV2rayNgJson(clean, outboundTag.lowercase())
            RoutingFormat.NEKOBOX -> generateNekoBoxLines(clean)
        }
    }

    fun generateClashYaml(domains: List<String> = DEFAULT_PRIVACY_DOMAINS): String = buildString {
        appendLine("payload:")
        for (d in normalizeDomains(domains)) {
            appendLine("  - DOMAIN-SUFFIX,$d")
        }
    }.trimEnd()

    fun generateSingBoxJson(domains: List<String> = DEFAULT_PRIVACY_DOMAINS): String {
        val rule = JSONObject().put("domain_suffix", JSONArray(normalizeDomains(domains)))
        val root = JSONObject()
            .put("version", 2)
            .put("rules", JSONArray().put(rule))
        return root.toString(2)
    }

    fun generateV2rayNgJson(
        domains: List<String> = DEFAULT_PRIVACY_DOMAINS,
        outboundTag: String = "proxy"
    ): String {
        val prefixed = normalizeDomains(domains).map { "domain:$it" }
        val root = JSONObject()
            .put("type", "field")
            .put("domain", JSONArray(prefixed))
            .put("outboundTag", outboundTag.ifBlank { "proxy" })
        return root.toString(2)
    }

    fun generateNekoBoxLines(domains: List<String> = DEFAULT_PRIVACY_DOMAINS): String {
        return normalizeDomains(domains).joinToString("\n") { "domain:$it" }
    }

    fun detectInstalledClientPackage(context: Context, format: RoutingFormat): String? {
        val pm = context.packageManager
        val candidates = KNOWN_CLIENT_PACKAGES[format].orEmpty()
        for (pkg in candidates) {
            try {
                pm.getPackageInfo(pkg, 0)
                return pkg
            } catch (_: Throwable) {}
        }
        return null
    }
}
