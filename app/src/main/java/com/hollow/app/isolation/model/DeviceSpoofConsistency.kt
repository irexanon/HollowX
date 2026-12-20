package com.hollow.app.isolation.model

import android.content.Intent
import android.os.BatteryManager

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
