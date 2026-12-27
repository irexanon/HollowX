package com.hollow.app.isolation.util

import android.content.Context
import android.os.Build
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.hook.HollowNativeBridge
import com.hollow.app.isolation.hook.IsoVaultHookBridge
import com.hollow.app.isolation.mount.MountManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Per-group runtime hook health telemetry, framework API / libxposed readiness probe,
 * and Zero-PII diagnostic report exporter.
 */
object HookHealthDiagnostics {

    enum class HookGroup(val displayName: String, val scopeSummary: String) {
        SELF_BRIDGE("Self Heartbeat Bridge", "LSPosed module active verification & version sync"),
        SYSTEM_STEALTH("System Stealth & Hider", "App hider, work-badge suppression & launcher disguise"),
        DEVICE_IDENTITY("Device Identity & Telemetry", "Build props, hardware IDs, carrier/SIM, network masking"),
        ENVIRONMENT_PARITY("Environment Parity", "TimeZone, Locale/Configuration, Wi-Fi AP & proxy concealment"),
        LOCATION_PARITY("Location & GNSS Parity", "LocationManager, GNSS satellites, GMS Fused & micro-drift"),
        PRE_LAUNCH_GUARD("Pre-Launch Environment Guard", "Fail-closed Activity shield against region/TZ/VPN mismatches"),
        NATIVE_RUNTIME("Native C++ Stealth Engine", "Bionic props, POSIX TZ, getifaddrs VPN filter & memfd virtualization")
    }

    enum class GroupHealthState {
        HEALTHY,
        PARTIAL,
        DEGRADED,
        STANDBY
    }

    data class GroupTelemetry(
        val group: HookGroup,
        val appliedCount: Int,
        val failedCount: Int,
        val lastError: String,
        val state: GroupHealthState
    )

    data class FrameworkRuntimeInfo(
        val xposedBridgeVersion: Int,
        val libxposedApiDetected: Boolean,
        val isHookActive: Boolean,
        val isSharedPrefsHooked: Boolean,
        val isProviderAlive: Boolean,
        val rootAvailable: Boolean,
        val updaterCertPinningReady: Boolean,
        val nativeEngineLoaded: Boolean = false,
        val nativeEngineAbiVersion: Int = 0,
        val statusSummary: String
    )

    private class MutableCounters {
        val applied = AtomicInteger(0)
        val failed = AtomicInteger(0)
        @Volatile var lastError: String = ""
    }

    private val registry = ConcurrentHashMap<HookGroup, MutableCounters>()

    // Redaction patterns for Zero-PII export
    private val IPV4_REGEX = Regex("\\b(?:(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\b")
    private val IPV6_REGEX = Regex("\\b(?:[0-9a-fA-F]{1,4}:){2,7}[0-9a-fA-F]{0,4}\\b")
    private val MAC_REGEX = Regex("\\b(?:[0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}\\b")
    private val UUID_REGEX = Regex("\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b")
    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    private val TOKEN_REGEX = Regex("\\b(?:github_pat_[A-Za-z0-9_]+|gh[pousr]_[A-Za-z0-9]+|Bearer\\s+[A-Za-z0-9._\\-]+)\\b", RegexOption.IGNORE_CASE)
    private val IMEI_IMSI_REGEX = Regex("\\b\\d{14,16}\\b")
    private val HEX_ID_REGEX = Regex("\\b(?=[0-9a-fA-F]*[a-fA-F])(?=[0-9a-fA-F]*\\d)[0-9a-fA-F]{16,32}\\b")

    private fun countersFor(group: HookGroup): MutableCounters {
        return registry.computeIfAbsent(group) { MutableCounters() }
    }

    fun recordApplied(group: HookGroup, count: Int = 1) {
        if (count > 0) countersFor(group).applied.addAndGet(count)
    }

    fun recordFailure(group: HookGroup, error: Throwable?) {
        val c = countersFor(group)
        c.failed.incrementAndGet()
        val msg = error?.let { "${it.javaClass.simpleName}: ${it.message.orEmpty()}" }.orEmpty()
        c.lastError = sanitizePii(msg).take(140)
    }

    fun reset() {
        registry.clear()
    }

    fun snapshotGroups(isFrameworkActive: Boolean): List<GroupTelemetry> {
        return HookGroup.entries.map { group ->
            val c = registry[group]
            val applied = c?.applied?.get() ?: 0
            val failed = c?.failed?.get() ?: 0
            val err = c?.lastError.orEmpty()
            val state = when {
                applied > 0 && failed == 0 -> GroupHealthState.HEALTHY
                applied > 0 && failed > 0 -> GroupHealthState.PARTIAL
                applied == 0 && failed > 0 -> GroupHealthState.DEGRADED
                isFrameworkActive && group == HookGroup.SELF_BRIDGE -> GroupHealthState.HEALTHY
                else -> GroupHealthState.STANDBY
            }
            GroupTelemetry(
                group = group,
                appliedCount = applied,
                failedCount = failed,
                lastError = err,
                state = state
            )
        }
    }

    fun detectXposedBridgeVersion(): Int {
        return runCatching {
            val bridge = Class.forName("de.robv.android.xposed.XposedBridge")
            val method = bridge.getMethod("getXposedVersion")
            (method.invoke(null) as? Int) ?: 0
        }.getOrDefault(0)
    }

    fun isLibxposedModernApiPresent(): Boolean {
        return runCatching {
            Class.forName("io.github.libxposed.api.XposedInterface")
            true
        }.getOrDefault(false)
    }

    /**
     * Human-accurate label distinguishing true Xposed API levels (82..100+) from
     * HollowX's internal bridge spec version (e.g. v3).
     */
    fun formatFrameworkApiLabel(runtime: FrameworkRuntimeInfo): String {
        return when {
            runtime.libxposedApiDetected -> "Modern libxposed (API 100+)"
            runtime.xposedBridgeVersion >= 80 -> "LSPosed / Xposed API ${runtime.xposedBridgeVersion}"
            runtime.isHookActive && runtime.xposedBridgeVersion > 0 ->
                "HollowX Bridge v${runtime.xposedBridgeVersion} (LSPosed)"
            runtime.isHookActive -> "LSPosed Active (API 82–93)"
            else -> "Standby (Module not active)"
        }
    }

    fun collectRuntimeInfo(context: Context): FrameworkRuntimeInfo {
        val status = IsoVaultHookBridge.checkStatus(context)
        val xposedVer = detectXposedBridgeVersion().takeIf { it > 0 } ?: status.hookVersion
        val modernApi = isLibxposedModernApiPresent()
        val rootOk = runCatching { MountManager.isRootAvailable() }.getOrDefault(false)
        val certPinReady = runCatching {
            GithubReleaseUpdater.getInstalledSignerDigests(context).isNotEmpty()
        }.getOrDefault(false)
        return FrameworkRuntimeInfo(
            xposedBridgeVersion = xposedVer,
            libxposedApiDetected = modernApi,
            isHookActive = status.isHookActive,
            isSharedPrefsHooked = status.isSharedPrefsHooked,
            isProviderAlive = status.isProviderAlive,
            rootAvailable = rootOk,
            updaterCertPinningReady = certPinReady,
            nativeEngineLoaded = HollowNativeBridge.ensureLoaded(),
            nativeEngineAbiVersion = HollowNativeBridge.getAbiVersionSafe(),
            statusSummary = status.summary
        )
    }

    /**
     * Strips personally identifiable values (IPs, MACs, IMEI/IMSI, Android IDs,
     * UUIDs, emails, and auth tokens) so diagnostic exports contain zero PII.
     */
    fun sanitizePii(input: String): String {
        if (input.isBlank()) return ""
        var out = input
        out = TOKEN_REGEX.replace(out, "[REDACTED_TOKEN]")
        out = EMAIL_REGEX.replace(out, "[REDACTED_EMAIL]")
        out = UUID_REGEX.replace(out, "[REDACTED_UUID]")
        out = MAC_REGEX.replace(out, "[REDACTED_MAC]")
        out = IPV4_REGEX.replace(out, "[REDACTED_IP]")
        out = IPV6_REGEX.replace(out, "[REDACTED_IPV6]")
        out = IMEI_IMSI_REGEX.replace(out, "[REDACTED_ID]")
        out = HEX_ID_REGEX.replace(out, "[REDACTED_HEX_ID]")
        return out
    }

    fun buildZeroPiiDiagnosticReport(
        runtime: FrameworkRuntimeInfo,
        groups: List<GroupTelemetry>,
        configuredAppCount: Int,
        mirrorCount: Int = GithubReleaseUpdater.DOWNLOAD_MIRROR_PREFIXES.size + 1,
        extraNote: String = ""
    ): String {
        val utcFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val timestamp = utcFmt.format(Date())
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "unknown" }

        val raw = buildString {
            appendLine("=== HollowX Zero-PII Diagnostic Report ===")
            appendLine("Generated (UTC): $timestamp")
            appendLine("App Version: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
            appendLine("Android Host: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}, ABI $abi)")
            appendLine()
            appendLine("[Framework & Security]")
            appendLine("Hook Bridge Active: ${runtime.isHookActive}")
            appendLine("XSharedPrefs Hooked: ${runtime.isSharedPrefsHooked}")
            appendLine("Provider IPC Alive: ${runtime.isProviderAlive}")
            appendLine("Framework API: ${formatFrameworkApiLabel(runtime)}")
            appendLine("libxposed Modern API Host: ${if (runtime.libxposedApiDetected) "Detected (API 100+)" else "Legacy / Compat API 82-93"}")
            appendLine("Root Access: ${if (runtime.rootAvailable) "Available" else "Unavailable"}")
            appendLine("Updater Cert Self-Match Pinning: ${if (runtime.updaterCertPinningReady) "Verified Active" else "Unavailable"}")
            appendLine("Native C++ Stealth Engine: ${if (runtime.nativeEngineLoaded) "Loaded (ABI v${runtime.nativeEngineAbiVersion})" else "Standby (Java/Kotlin parity active)"}")
            appendLine("Updater HTTPS Endpoints: $mirrorCount (Direct + Failover Mirrors)")
            appendLine("Configured Protected Apps: $configuredAppCount (package names omitted)")
            appendLine("Summary: ${runtime.statusSummary}")
            appendLine()
            appendLine("[Per-Group Hook Health]")
            for (g in groups) {
                val errSuffix = if (g.lastError.isNotBlank()) " | err=${g.lastError}" else ""
                appendLine("- ${g.group.displayName}: ${g.state.name} (applied=${g.appliedCount}, failed=${g.failedCount}$errSuffix)")
            }
            if (extraNote.isNotBlank()) {
                appendLine()
                appendLine("[Sanitized Note]")
                appendLine(extraNote)
            }
            appendLine("=== End Report (Zero PII Verified) ===")
        }
        return sanitizePii(raw)
    }
}
