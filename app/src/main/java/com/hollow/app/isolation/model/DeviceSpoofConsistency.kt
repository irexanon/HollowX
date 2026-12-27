package com.hollow.app.isolation.model

import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import java.security.MessageDigest
import java.util.Locale
import java.util.Random

/**
 * Guise-inspired consistency & validation helpers for device identity spoofing.
 * Ensures Build fields, SystemProperties, Telephony/SubscriptionInfo, Carrier,
 * and sticky battery broadcasts stay mutually consistent so anti-fraud checks
 * cannot spot mismatched signals.
 */
object DeviceSpoofConsistency {

    data class FingerprintBuildMeta(
        val release: String?,
        val buildId: String?,
        val displayId: String?,
        val incremental: String?
    )

    private val macRegex = Regex("^[0-9a-fA-F]{2}(:[0-9a-fA-F]{2}){5}$")
    private val meidHexRegex = Regex("^[0-9a-fA-F]{14}$")
    private val meidDecRegex = Regex("^[0-9]{18}$")
    private val imsiRegex = Regex("^[0-9]{14,15}$")
    private val iccidRegex = Regex("^[0-9]{18,22}$")
    private val printableIdRegex = Regex("^[^\\p{Cntrl}\\s]{1,128}$")

    /**
     * Parses standard Android Build.FINGERPRINT format:
     * `<brand>/<product>/<device>:<release>/<buildId>/<incremental>:<type>/<tags>`
     */
    fun parseFingerprintMeta(fingerprint: String?): FingerprintBuildMeta {
        if (fingerprint.isNullOrBlank()) {
            return FingerprintBuildMeta(null, null, null, null)
        }
        val colonParts = fingerprint.split(":")
        val middle = colonParts.getOrNull(1)?.split("/") ?: emptyList()
        val release = middle.getOrNull(0)?.takeIf { it.isNotBlank() }
        val buildId = middle.getOrNull(1)?.takeIf { it.isNotBlank() }
        val incremental = middle.getOrNull(2)?.takeIf { it.isNotBlank() }
        val typeTags = colonParts.getOrNull(2)?.split("/") ?: emptyList()
        val tags = typeTags.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "release-keys"
        val displayId = if (buildId != null && incremental != null) {
            "$buildId.$incremental $tags"
        } else {
            buildId
        }
        return FingerprintBuildMeta(
            release = release,
            buildId = buildId,
            displayId = displayId,
            incremental = incremental
        )
    }

    /**
     * Validates that a MAC address has 6 hex octets, is non-zero, and has the
     * multicast bit cleared (`(firstOctet and 1) == 0`) like real hardware NICs.
     */
    fun isValidUnicastMac(value: String?): Boolean {
        if (value == null || !macRegex.matches(value)) return false
        val firstOctet = value.substringBefore(':').toIntOrNull(16) ?: return false
        return (firstOctet and 1) == 0 && !value.equals("00:00:00:00:00:00", ignoreCase = true)
    }

    fun sanitizeUnicastMac(candidate: String?, fallback: String = "02:1A:2B:3C:4D:5E"): String {
        val raw = candidate?.trim().orEmpty()
        if (isValidUnicastMac(raw)) return raw.uppercase()
        if (!macRegex.matches(raw)) return fallback
        val octets = raw.split(":").toMutableList()
        val first = (octets[0].toIntOrNull(16) ?: 0x02) and 0xFE or 0x02
        octets[0] = "%02X".format(first)
        return octets.joinToString(":").uppercase()
    }

    fun isValidImei(value: String?): Boolean =
        value != null && value.length == 15 && value.all { it in '0'..'9' } && hasLuhnCheckDigit(value)

    fun isValidMeid(value: String?): Boolean =
        value != null && (meidHexRegex.matches(value) || meidDecRegex.matches(value))

    fun isValidImsi(value: String?): Boolean =
        value != null && imsiRegex.matches(value)

    fun isValidIccid(value: String?): Boolean =
        value != null && iccidRegex.matches(value)

    fun isValidPrintableIdentifier(value: String?): Boolean =
        value != null && printableIdRegex.matches(value)

    /**
     * Derives a single deterministic 15-digit IMSI consistent with MCC+MNC operator numeric.
     */
    fun buildConsistentImsi(simOperator: String, seedImei: String): String {
        val op = simOperator.filter { it.isDigit() }.ifBlank { "310260" }.take(6)
        val digits = seedImei.filter { it.isDigit() }.ifEmpty { "490154203237518" }
        val needed = (15 - op.length).coerceAtLeast(0)
        val tail = digits.takeLast(needed).padEnd(needed, '4')
        return (op + tail).take(15)
    }

    /**
     * Derives a single deterministic 19-digit ICCID (`89` + operator + tail) shared identically
     * between `TelephonyManager.getSimSerialNumber()` and `SubscriptionInfo.getIccId()`.
     */
    fun buildConsistentIccid(simOperator: String, seedImei: String): String {
        val op = simOperator.filter { it.isDigit() }.ifBlank { "310260" }.take(6)
        val digits = seedImei.filter { it.isDigit() }.ifEmpty { "490154203237518" }
        val needed = (19 - 2 - op.length).coerceAtLeast(0)
        val tail = digits.takeLast(needed).padEnd(needed, '7')
        return "89$op$tail"
    }

    /**
     * Splits a 5- or 6-digit operator numeric string (`"310260"`) into `(mcc, mnc)`.
     */
    fun splitMccMnc(simOperator: String): Pair<String, String> {
        val clean = simOperator.filter { it.isDigit() }
        if (clean.length !in 5..6) return "" to ""
        return clean.take(3) to clean.drop(3)
    }

    private fun hasLuhnCheckDigit(value: String): Boolean {
        val sum = value.reversed().mapIndexed { index, ch ->
            val digit = ch.digitToInt()
            if (index % 2 == 1) (digit * 2).let { if (it > 9) it - 9 else it } else digit
        }.sum()
        return sum % 10 == 0
    }

    /**
     * Returns true when [uid] belongs to an Android isolated sandbox process
     * (`99000..99999`) or AppZygote isolated pool (`90000..98999`) for any user.
     * Isolated processes run under strict seccomp/SELinux policies where prefs/IPC
     * lookups crash or stall the sandboxed renderer.
     */
    fun isIsolatedProcessUid(uid: Int): Boolean {
        val appId = Math.floorMod(uid, 100_000)
        return appId in 90_000..99_999
    }

    fun isIsolatedProcess(): Boolean {
        val uid = try {
            Process.myUid()
        } catch (_: Throwable) {
            return false
        }
        if (isIsolatedProcessUid(uid)) return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                Process.isIsolated()
            } catch (_: Throwable) {
                false
            }
        } else {
            false
        }
    }

    /**
     * Rewrites the Android release segment inside a standard `Build.FINGERPRINT`
     * (`<brand>/<product>/<device>:<release>/<id>/<inc>:<type>/<tags>`) to match
     * [hostRelease] so anti-fraud checks never see a fingerprint claiming an older
     * Android version than the live ART runtime / `Build.VERSION.SDK_INT`.
     */
    fun alignFingerprintWithHostRelease(fingerprint: String, hostRelease: String): String {
        val fp = fingerprint.trim()
        val host = hostRelease.trim()
        if (fp.isEmpty() || host.isEmpty()) return fp
        val colonParts = fp.split(":")
        if (colonParts.size < 3) return fp
        val middleParts = colonParts[1].split("/")
        if (middleParts.size < 3) return fp
        val currentRel = middleParts[0].trim()
        if (currentRel == host) return fp
        val updatedMiddle = buildString {
            append(host)
            for (i in 1 until middleParts.size) {
                append('/')
                append(middleParts[i])
            }
        }
        return buildString {
            append(colonParts[0])
            append(':')
            append(updatedMiddle)
            for (i in 2 until colonParts.size) {
                append(':')
                append(colonParts[i])
            }
        }
    }

    /**
     * Normalizes BCP-47 / underscore locale tags (`"en-US"`, `"en_GB"`, `"ja-JP"`)
     * into a valid [Locale], returning null when blank or unparseable.
     */
    fun resolveLocaleForTag(localeTag: String): Locale? {
        val normalized = localeTag.trim().replace('_', '-')
        if (normalized.isEmpty()) return null
        val locale = Locale.forLanguageTag(normalized)
        if (locale.language.isNullOrBlank() || locale.language == "und") return null
        return locale
    }

    private val SENSITIVE_PROXY_PROPS = setOf(
        "http.proxyhost",
        "http.proxyport",
        "http.proxyuser",
        "http.proxypassword",
        "http.nonproxyhosts",
        "https.proxyhost",
        "https.proxyport",
        "https.proxyuser",
        "https.proxypassword",
        "socksproxyhost",
        "socksproxyport",
        "ftp.proxyhost",
        "ftp.proxyport"
    )

    fun isSensitiveProxySystemProperty(key: String?): Boolean {
        if (key.isNullOrBlank()) return false
        return key.trim().lowercase(Locale.US) in SENSITIVE_PROXY_PROPS
    }

    data class SyntheticWifiApSpec(
        val ssid: String,
        val bssid: String,
        val levelDbm: Int,
        val frequencyMhz: Int,
        val capabilities: String
    )

    /**
     * Deterministically generates plausible nearby Wi-Fi AP descriptors so apps
     * reading `WifiManager.getScanResults()` cannot triangulate the real physical
     * location via nearby BSSIDs while still seeing a natural residential scan list.
     */
    fun generateSyntheticWifiAps(
        seed: String,
        connectedSsid: String = "",
        connectedBssid: String = "",
        countryIso: String = "us",
        count: Int = 5
    ): List<SyntheticWifiApSpec> {
        val clampedCount = count.coerceIn(0, 12)
        if (clampedCount == 0) return emptyList()

        val iso = countryIso.trim().uppercase(Locale.US).ifBlank { "US" }
        val regionalPrefixes = when (iso) {
            "GB", "UK" -> listOf("BT-Hub", "Sky", "VM-Home", "Plusnet", "EE-WiFi", "VodafoneHome")
            "DE" -> listOf("FRITZ!Box", "Telekom", "Vodafone", "o2-WLAN", "Speedport", "EasyBox")
            "JP" -> listOf("aterm-", "Buffalo-A-", "elecom-", "SoftBank-", "docomo-", "NURO-")
            "SG" -> listOf("Singtel-", "StarHub-", "M1-Fiber-", "MyRepublic-", "ViewQwest-", "ASUS-")
            "FR" -> listOf("Livebox-", "Freebox-", "SFR_", "Bbox-", "Orange-", "TP-Link_")
            "CA" -> listOf("BELL", "ROGERS-", "TELUS", "Shaw-", "Videotron-", "NETGEAR")
            "AU" -> listOf("Telstra", "Optus_", "TPG-", "AussieBB-", "iiNet-", "NETGEAR")
            else -> listOf("Xfinity-", "ATT-Fiber-", "Spectrum-", "Verizon-", "NETGEAR", "Linksys-")
        }
        val freqs = intArrayOf(5180, 5220, 5745, 2412, 2437, 2462, 5260, 5805)
        val out = ArrayList<SyntheticWifiApSpec>(clampedCount)

        if (connectedSsid.isNotBlank() && isValidUnicastMac(connectedBssid)) {
            out.add(
                SyntheticWifiApSpec(
                    ssid = connectedSsid.trim().removeSurrounding("\""),
                    bssid = connectedBssid.lowercase(Locale.US),
                    levelDbm = -46,
                    frequencyMhz = 5180,
                    capabilities = "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"
                )
            )
        }

        val digest = MessageDigest.getInstance("SHA-256")
        var idx = 0
        while (out.size < clampedCount) {
            val hash = digest.digest("hollow:wifi:$seed:$iso:$idx".toByteArray(Charsets.UTF_8))
            // Build locally-administered unicast MAC: clear bit 0 (multicast), set bit 1 (local)
            val b0 = ((hash[0].toInt() and 0xFC) or 0x02) and 0xFF
            val bssid = String.format(
                Locale.US,
                "%02x:%02x:%02x:%02x:%02x:%02x",
                b0,
                hash[1].toInt() and 0xFF,
                hash[2].toInt() and 0xFF,
                hash[3].toInt() and 0xFF,
                hash[4].toInt() and 0xFF,
                hash[5].toInt() and 0xFF
            )
            val prefix = regionalPrefixes[(hash[6].toInt() and 0xFF) % regionalPrefixes.size]
            val suffix = String.format(Locale.US, "%04X", ((hash[7].toInt() and 0xFF) shl 8) or (hash[8].toInt() and 0xFF))
            val bandTag = if ((hash[9].toInt() and 1) == 0) "-5G" else ""
            val freq = freqs[(hash[10].toInt() and 0xFF) % freqs.size]
            val rssi = -54 - ((hash[11].toInt() and 0xFF) % 32) // -54..-85 dBm
            out.add(
                SyntheticWifiApSpec(
                    ssid = "$prefix$suffix$bandTag",
                    bssid = bssid,
                    levelDbm = rssi,
                    frequencyMhz = freq,
                    capabilities = "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]"
                )
            )
            idx++
        }
        return out
    }
}

/**
 * Smooth bounded GPS micro-drift generator so spoofed coordinates exhibit realistic
 * sub-5m GNSS jitter, accuracy variance, and subtle altitude fluctuation instead of
 * returning suspiciously frozen identical coordinates on every read.
 */
class GpsMicroDriftEngine(
    private val clockMs: () -> Long = {
        try {
            SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            System.currentTimeMillis()
        }
    },
    private val random: Random = Random()
) {
    data class DriftedSample(
        val latitude: Double,
        val longitude: Double,
        val altitudeMeters: Double,
        val accuracyMeters: Float,
        val bearingDegrees: Float
    )

    private var lastTickMs: Long = Long.MIN_VALUE
    private var offsetNorthMeters: Double = 0.0
    private var offsetEastMeters: Double = 0.0
    private var altitudeOffsetMeters: Double = 0.0
    private var currentAccuracyMeters: Float = 4.2f
    private var currentBearingDegrees: Float = 0.0f

    @Synchronized
    fun sample(
        baseLat: Double,
        baseLon: Double,
        tickIntervalMs: Long = DEFAULT_TICK_MS,
        maxRadiusMeters: Double = DEFAULT_MAX_RADIUS_METERS
    ): DriftedSample {
        val interval = tickIntervalMs.coerceAtLeast(500L)
        val radius = maxRadiusMeters.coerceIn(0.5, 40.0)
        val step = (radius * 0.45).coerceAtLeast(0.4)
        val now = clockMs()

        if (lastTickMs == Long.MIN_VALUE || (now - lastTickMs) >= interval) {
            lastTickMs = now
            val dNorth = (random.nextDouble() * 2.0 - 1.0) * step
            val dEast = (random.nextDouble() * 2.0 - 1.0) * step
            var nextNorth = offsetNorthMeters + dNorth
            var nextEast = offsetEastMeters + dEast
            val dist = kotlin.math.hypot(nextNorth, nextEast)
            if (dist > radius && dist > 0.0) {
                val scale = radius / dist
                nextNorth *= scale
                nextEast *= scale
            }
            offsetNorthMeters = nextNorth
            offsetEastMeters = nextEast
            altitudeOffsetMeters = (altitudeOffsetMeters + (random.nextDouble() * 2.0 - 1.0) * 0.8)
                .coerceIn(-4.0, 4.0)
            currentAccuracyMeters = (3.2f + random.nextFloat() * 4.8f)
            currentBearingDegrees = ((kotlin.math.atan2(dEast, dNorth) * 180.0 / Math.PI) + 360.0)
                .toFloat() % 360.0f
        }

        val latDelta = offsetNorthMeters / METERS_PER_DEGREE_LAT
        val cosLat = kotlin.math.cos(Math.toRadians(baseLat)).coerceAtLeast(0.01)
        val lonDelta = offsetEastMeters / (METERS_PER_DEGREE_LAT * cosLat)

        return DriftedSample(
            latitude = (baseLat + latDelta).coerceIn(-89.9999, 89.9999),
            longitude = (baseLon + lonDelta).coerceIn(-179.9999, 179.9999),
            altitudeMeters = BASE_ALTITUDE_METERS + altitudeOffsetMeters,
            accuracyMeters = currentAccuracyMeters,
            bearingDegrees = currentBearingDegrees
        )
    }

    companion object {
        const val DEFAULT_TICK_MS = 3_000L
        const val DEFAULT_MAX_RADIUS_METERS = 4.5
        const val METERS_PER_DEGREE_LAT = 111_320.0
        const val BASE_ALTITUDE_METERS = 28.0
    }
}

internal fun Intent.withSpoofedBatteryLevel(level: Int): Intent {
    if (action != Intent.ACTION_BATTERY_CHANGED || !getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) {
        return this
    }
    val bounded = level.coerceIn(1, 100)
    val previous = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (scale <= 0 || previous !in 0..scale || (previous == bounded && scale == 100)) {
        return this
    }
    return Intent(this).apply {
        putExtra(BatteryManager.EXTRA_LEVEL, bounded)
        putExtra(BatteryManager.EXTRA_SCALE, 100)
        putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
    }
}
