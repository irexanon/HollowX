package com.hollow.app.isolation.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.hollow.app.isolation.model.RegionPreset
import com.hollow.app.isolation.model.RegionPresetCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.NetworkInterface
import java.net.URL
import java.util.Locale

/**
 * Local IP & Environment Audit engine.
 * Runs parallel checks for IPv4/IPv6 exit addresses, geo/ASN/proxy risk metadata,
 * system DNS leak detection, TUN VPN state, and HTTP proxy exposure, then compares
 * the live environment against the user's configured spoofed region and blocked countries.
 */
object EnvironmentAuditEngine {

    enum class AuditLevel { PASS, WARN, FAIL }

    data class AuditCheckItem(
        val title: String,
        val detail: String,
        val level: AuditLevel
    )

    data class IpGeoInfo(
        val ip: String = "",
        val countryCode: String = "",
        val countryName: String = "",
        val city: String = "",
        val isp: String = "",
        val asn: String = "",
        val timezoneId: String = "",
        val isProxyOrHosting: Boolean = false
    )

    data class RawAuditSnapshot(
        val ipv4: String = "",
        val ipv6: String = "",
        val geo: IpGeoInfo = IpGeoInfo(),
        val dnsServers: List<String> = emptyList(),
        val hasTunVpn: Boolean = false,
        val systemHttpProxy: String = ""
    )

    data class AuditReport(
        val snapshot: RawAuditSnapshot,
        val checks: List<AuditCheckItem>,
        val matchedPreset: RegionPreset?,
        val overallLevel: AuditLevel
    )

    private val DOMESTIC_LEAK_DNS = setOf(
        "114.114.114.114", "114.114.115.115",
        "223.5.5.5", "223.6.6.6",
        "119.29.29.29", "182.254.116.116",
        "180.76.76.76", "1.2.4.8", "210.2.4.8",
        "2400:3200::1", "2400:3200:baba::1", "2402:4e00::"
    )

    private val TUN_PREFIXES = listOf("tun", "ppp", "wg", "utun", "ipsec", "tap")

    /**
     * Privacy-masks public IPv4 (`163.***.***.165`) and IPv6 (`2001:db8:****:7334`)
     * addresses for safe screenshot/dashboard display.
     */
    fun maskIpAddress(ip: String): String {
        val clean = ip.trim()
        if (clean.isEmpty()) return "—.—.—.—"
        if ('.' in clean) {
            val parts = clean.split('.')
            if (parts.size == 4) {
                return "${parts[0]}.***.***.${parts[3]}"
            }
        }
        if (':' in clean) {
            val parts = clean.split(':').filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                return "${parts.first()}:****:${parts.last()}"
            }
        }
        return if (clean.length <= 4) "****" else "${clean.take(2)}***${clean.takeLast(2)}"
    }

    fun isDomesticLeakDns(ip: String): Boolean {
        val clean = ip.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return false
        return clean in DOMESTIC_LEAK_DNS
    }

    fun parseIpWhoIsJson(raw: String): IpGeoInfo? {
        return try {
            val obj = JSONObject(raw)
            if (obj.has("success") && !obj.optBoolean("success", true)) return null
            val conn = obj.optJSONObject("connection")
            val tz = obj.optJSONObject("timezone")
            val sec = obj.optJSONObject("security")
            val orgStr = conn?.optString("org", "").orEmpty().ifBlank { conn?.optString("isp", "").orEmpty() }
            val isHosting = sec?.optBoolean("vpn", false) == true ||
                sec?.optBoolean("proxy", false) == true ||
                sec?.optBoolean("tor", false) == true ||
                sec?.optBoolean("hosting", false) == true ||
                looksLikeDatacenterOrg(orgStr)
            IpGeoInfo(
                ip = obj.optString("ip", "").trim(),
                countryCode = obj.optString("country_code", "").trim().uppercase(Locale.US),
                countryName = obj.optString("country", "").trim(),
                city = obj.optString("city", "").trim(),
                isp = orgStr.trim(),
                asn = conn?.optInt("asn", 0)?.takeIf { it > 0 }?.let { "AS$it" } ?: "",
                timezoneId = tz?.optString("id", "").orEmpty().trim(),
                isProxyOrHosting = isHosting
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun parseIpApiJson(raw: String): IpGeoInfo? {
        return try {
            val obj = JSONObject(raw)
            if (obj.optBoolean("error", false)) return null
            val orgStr = obj.optString("org", "").trim()
            IpGeoInfo(
                ip = obj.optString("ip", "").trim(),
                countryCode = obj.optString("country_code", "").trim().uppercase(Locale.US),
                countryName = obj.optString("country_name", "").trim(),
                city = obj.optString("city", "").trim(),
                isp = orgStr,
                asn = obj.optString("asn", "").trim(),
                timezoneId = obj.optString("timezone", "").trim(),
                isProxyOrHosting = looksLikeDatacenterOrg(orgStr)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun looksLikeDatacenterOrg(org: String): Boolean {
        val lower = org.lowercase(Locale.US)
        if (lower.isEmpty()) return false
        return listOf(
            "digitalocean", "hetzner", "vultr", "linode", "akamai connected",
            "amazon", "aws", "google cloud", "microsoft azure", "ovh",
            "cloudflare", "oracle cloud", "alibaba", "tencent", "choopa", "m247"
        ).any { it in lower }
    }

    fun evaluateAudit(
        snapshot: RawAuditSnapshot,
        expectedCountryIso: String = "",
        blockedCountriesCsv: String = RegionPresetCatalog.DEFAULT_BLOCKED_COUNTRIES
    ): AuditReport {
        val checks = ArrayList<AuditCheckItem>(6)
        val exitCountry = snapshot.geo.countryCode.trim().uppercase(Locale.US)
        val expected = expectedCountryIso.trim().uppercase(Locale.US)

        // 1. Exit IP & Geo check
        if (snapshot.geo.ip.isBlank() && snapshot.ipv4.isBlank()) {
            checks.add(
                AuditCheckItem(
                    title = "Exit IP Connectivity",
                    detail = "Unable to resolve public exit IP (offline or blocked)",
                    level = AuditLevel.FAIL
                )
            )
        } else {
            val ipLabel = snapshot.geo.ip.ifBlank { snapshot.ipv4 }
            val locLabel = listOf(snapshot.geo.city, snapshot.geo.countryCode).filter { it.isNotBlank() }.joinToString(", ")
            val blocked = RegionPresetCatalog.isCountryBlocked(exitCountry, blockedCountriesCsv)
            val mismatch = expected.length == 2 && exitCountry.length == 2 && exitCountry != expected
            val level = when {
                blocked -> AuditLevel.FAIL
                mismatch -> AuditLevel.WARN
                else -> AuditLevel.PASS
            }
            val statusSuffix = when {
                blocked -> " • BLOCKED REGION"
                mismatch -> " • Mismatch vs target ($expected)"
                else -> ""
            }
            checks.add(
                AuditCheckItem(
                    title = "Exit IP & Geolocation",
                    detail = "$ipLabel${if (locLabel.isNotBlank()) " ($locLabel)" else ""}$statusSuffix",
                    level = level
                )
            )
        }

        // 2. IPv4 / IPv6 Dual-Stack Leak check
        val dualStackLevel = if (snapshot.ipv6.isNotBlank() && snapshot.ipv4.isNotBlank()) {
            AuditLevel.WARN
        } else {
            AuditLevel.PASS
        }
        val dualDetail = when {
            snapshot.ipv4.isNotBlank() && snapshot.ipv6.isNotBlank() ->
                "IPv4 ${snapshot.ipv4} + IPv6 ${snapshot.ipv6} (verify IPv6 is routed via VPN)"
            snapshot.ipv4.isNotBlank() -> "IPv4 only (${snapshot.ipv4}) — no IPv6 leak"
            snapshot.ipv6.isNotBlank() -> "IPv6 only (${snapshot.ipv6})"
            else -> "No public IP detected"
        }
        checks.add(AuditCheckItem("Dual-Stack (IPv4 / IPv6)", dualDetail, dualStackLevel))

        // 3. ASN / Datacenter Risk
        if (snapshot.geo.isp.isNotBlank() || snapshot.geo.asn.isNotBlank()) {
            val orgText = listOf(snapshot.geo.asn, snapshot.geo.isp).filter { it.isNotBlank() }.joinToString(" • ")
            checks.add(
                AuditCheckItem(
                    title = "Network Type & ASN",
                    detail = if (snapshot.geo.isProxyOrHosting) "$orgText (Datacenter / VPN IP)" else "$orgText (Residential / ISP)",
                    level = if (snapshot.geo.isProxyOrHosting) AuditLevel.WARN else AuditLevel.PASS
                )
            )
        }

        // 4. System DNS Leak check
        val leakingDns = snapshot.dnsServers.filter { isDomesticLeakDns(it) }
        val dnsLevel = if (leakingDns.isNotEmpty()) AuditLevel.FAIL else AuditLevel.PASS
        val dnsDetail = when {
            leakingDns.isNotEmpty() -> "Domestic DNS detected: ${leakingDns.joinToString(", ")}"
            snapshot.dnsServers.isNotEmpty() -> snapshot.dnsServers.joinToString(", ")
            else -> "No raw system DNS servers exposed"
        }
        checks.add(AuditCheckItem("System DNS Servers", dnsDetail, dnsLevel))

        // 5. TUN VPN & HTTP Proxy Exposure
        val proxyLeak = snapshot.systemHttpProxy.isNotBlank() && !snapshot.hasTunVpn
        checks.add(
            AuditCheckItem(
                title = "VPN Tunnel & Proxy State",
                detail = when {
                    proxyLeak -> "Non-TUN HTTP proxy exposed (${snapshot.systemHttpProxy})"
                    snapshot.hasTunVpn -> "TUN VPN interface active"
                    else -> "Direct connection (no active TUN VPN)"
                },
                level = if (proxyLeak) AuditLevel.FAIL else if (snapshot.hasTunVpn) AuditLevel.PASS else AuditLevel.WARN
            )
        )

        val overall = when {
            checks.any { it.level == AuditLevel.FAIL } -> AuditLevel.FAIL
            checks.any { it.level == AuditLevel.WARN } -> AuditLevel.WARN
            else -> AuditLevel.PASS
        }
        val matched = RegionPresetCatalog.findByCountryIso(exitCountry)
        return AuditReport(
            snapshot = snapshot,
            checks = checks,
            matchedPreset = matched,
            overallLevel = overall
        )
    }

    suspend fun runLiveAudit(
        context: Context,
        expectedCountryIso: String = "",
        blockedCountriesCsv: String = RegionPresetCatalog.DEFAULT_BLOCKED_COUNTRIES
    ): AuditReport = withContext(Dispatchers.IO) {
        coroutineScope {
            val ipv4Def = async { fetchPlainIp("https://api4.ipify.org") ?: fetchPlainIp("https://ipv4.icanhazip.com") }
            val ipv6Def = async { fetchPlainIp("https://api6.ipify.org") }
            val geoDef = async { fetchGeoInfo() }

            val dnsServers = collectSystemDns(context)
            val hasTun = detectTunInterface(context)
            val sysProxy = detectSystemHttpProxy(context)

            val snapshot = RawAuditSnapshot(
                ipv4 = ipv4Def.await().orEmpty(),
                ipv6 = ipv6Def.await().orEmpty(),
                geo = geoDef.await() ?: IpGeoInfo(),
                dnsServers = dnsServers,
                hasTunVpn = hasTun,
                systemHttpProxy = sysProxy
            )
            evaluateAudit(snapshot, expectedCountryIso, blockedCountriesCsv)
        }
    }

    private fun fetchPlainIp(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4_500
                readTimeout = 4_500
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Hollow-Audit/2.4")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText().trim() }
                        .takeIf { it.length in 7..45 && !it.contains('<') }
                } else null
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchGeoInfo(): IpGeoInfo? {
        val raw1 = fetchText("https://ipwho.is/")
        if (raw1 != null) {
            parseIpWhoIsJson(raw1)?.let { return it }
        }
        val raw2 = fetchText("https://ipapi.co/json/")
        if (raw2 != null) {
            parseIpApiJson(raw2)?.let { return it }
        }
        return null
    }

    private fun fetchText(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Hollow-Audit/2.4")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else null
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun collectSystemDns(context: Context): List<String> {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return emptyList()
            val net = cm.activeNetwork ?: return emptyList()
            val lp = cm.getLinkProperties(net) ?: return emptyList()
            lp.dnsServers.mapNotNull { it.hostAddress?.trim() }.distinct()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun detectTunInterface(context: Context): Boolean {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return true
        } catch (_: Throwable) {}
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val ni = ifaces.nextElement()
                val name = ni.name?.lowercase(Locale.US).orEmpty()
                if (ni.isUp && TUN_PREFIXES.any { name.startsWith(it) }) return true
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun detectSystemHttpProxy(context: Context): String {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val proxy = cm?.defaultProxy
            val host = proxy?.host?.trim().orEmpty()
            if (host.isNotBlank()) {
                return if (proxy != null && proxy.port > 0) "$host:${proxy.port}" else host
            }
        } catch (_: Throwable) {}
        val propHost = System.getProperty("http.proxyHost")?.trim().orEmpty()
        val propPort = System.getProperty("http.proxyPort")?.trim().orEmpty()
        return if (propHost.isNotBlank()) {
            if (propPort.isNotBlank()) "$propHost:$propPort" else propHost
        } else ""
    }
}
