package com.hollow.app

import com.hollow.app.isolation.util.GithubReleaseUpdater
import com.hollow.app.isolation.util.HookHealthDiagnostics
import com.hollow.app.isolation.util.HookHealthDiagnostics.FrameworkRuntimeInfo
import com.hollow.app.isolation.util.HookHealthDiagnostics.GroupHealthState
import com.hollow.app.isolation.util.HookHealthDiagnostics.HookGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase4UpdaterAndDiagnosticsUnitTest {

    @Before
    fun setUp() {
        HookHealthDiagnostics.reset()
    }

    @Test
    fun updater_buildDownloadCandidateUrls_generatesHttpsFailoverMirrors() {
        val direct = "https://github.com/iArshman/HollowX/releases/download/v2.4.0/HollowX-v2.4.0.apk"
        val candidates = GithubReleaseUpdater.buildDownloadCandidateUrls(direct)
        assertTrue(candidates.size >= 3)
        assertEquals(direct, candidates.first())
        assertTrue(candidates.all { it.startsWith("https://") })
        assertTrue(candidates.drop(1).all { it.endsWith(direct) })
    }

    @Test
    fun updater_buildDownloadCandidateUrls_rejectsHttpAndKeepsNonGithubDirect() {
        assertTrue(GithubReleaseUpdater.buildDownloadCandidateUrls("http://github.com/a/b.apk").isEmpty())
        assertTrue(GithubReleaseUpdater.buildDownloadCandidateUrls("   ").isEmpty())

        val external = "https://example.org/releases/HollowX.apk"
        assertEquals(listOf(external), GithubReleaseUpdater.buildDownloadCandidateUrls(external))
    }

    @Test
    fun updater_doSignerDigestsMatch_enforcesStrictEquality() {
        val certA = GithubReleaseUpdater.sha256BytesHex("release-signing-cert-A".toByteArray())
        val certB = GithubReleaseUpdater.sha256BytesHex("tampered-signing-cert-B".toByteArray())

        assertEquals(64, certA.length)
        assertTrue(GithubReleaseUpdater.doSignerDigestsMatch(setOf(certA), setOf(certA)))
        assertFalse(GithubReleaseUpdater.doSignerDigestsMatch(setOf(certA), setOf(certB)))
        assertFalse(GithubReleaseUpdater.doSignerDigestsMatch(emptySet(), setOf(certA)))
        assertFalse(GithubReleaseUpdater.doSignerDigestsMatch(setOf(certA), emptySet()))
        assertFalse(GithubReleaseUpdater.doSignerDigestsMatch(setOf(certA), setOf(certA, certB)))
    }

    @Test
    fun hookHealthDiagnostics_tracksPerGroupStatesCleanly() {
        HookHealthDiagnostics.recordApplied(HookGroup.DEVICE_IDENTITY, 3)
        HookHealthDiagnostics.recordApplied(HookGroup.ENVIRONMENT_PARITY, 2)
        HookHealthDiagnostics.recordFailure(HookGroup.ENVIRONMENT_PARITY, IllegalStateException("Hook skipped on 192.168.1.10"))
        HookHealthDiagnostics.recordFailure(HookGroup.LOCATION_PARITY, SecurityException("No provider for 352099001761481"))

        val groups = HookHealthDiagnostics.snapshotGroups(isFrameworkActive = true)
            .associateBy { it.group }

        assertEquals(GroupHealthState.HEALTHY, groups[HookGroup.SELF_BRIDGE]!!.state)
        assertEquals(GroupHealthState.HEALTHY, groups[HookGroup.DEVICE_IDENTITY]!!.state)
        assertEquals(3, groups[HookGroup.DEVICE_IDENTITY]!!.appliedCount)

        assertEquals(GroupHealthState.PARTIAL, groups[HookGroup.ENVIRONMENT_PARITY]!!.state)
        assertFalse(groups[HookGroup.ENVIRONMENT_PARITY]!!.lastError.contains("192.168.1.10"))
        assertTrue(groups[HookGroup.ENVIRONMENT_PARITY]!!.lastError.contains("[REDACTED_IP]"))

        assertEquals(GroupHealthState.DEGRADED, groups[HookGroup.LOCATION_PARITY]!!.state)
        assertFalse(groups[HookGroup.LOCATION_PARITY]!!.lastError.contains("352099001761481"))
        assertTrue(groups[HookGroup.LOCATION_PARITY]!!.lastError.contains("[REDACTED_ID]"))

        assertEquals(GroupHealthState.STANDBY, groups[HookGroup.PRE_LAUNCH_GUARD]!!.state)
    }

    @Test
    fun hookHealthDiagnostics_sanitizePii_stripsAllSensitiveIdentifiers() {
        val dirty = """
            exitIp=203.0.113.45 ipv6=2001:db8:85a3::8a2e:370:7334
            mac=AA:BB:CC:DD:EE:FF imei=358240051111110
            androidId=9774d56d682e549c uuid=550e8400-e29b-41d4-a716-446655440000
            email=user.test@example.com token=github_pat_11ABCDEF1234567890
            bearer=Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig
            appVersion=2.3.0
        """.trimIndent()

        val clean = HookHealthDiagnostics.sanitizePii(dirty)
        assertFalse(clean.contains("203.0.113.45"))
        assertFalse(clean.contains("2001:db8"))
        assertFalse(clean.contains("AA:BB:CC:DD:EE:FF"))
        assertFalse(clean.contains("358240051111110"))
        assertFalse(clean.contains("9774d56d682e549c"))
        assertFalse(clean.contains("550e8400-e29b-41d4-a716-446655440000"))
        assertFalse(clean.contains("user.test@example.com"))
        assertFalse(clean.contains("github_pat_"))
        assertFalse(clean.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue(clean.contains("appVersion=2.3.0"))
        assertTrue(clean.contains("[REDACTED_IP]"))
        assertTrue(clean.contains("[REDACTED_MAC]"))
        assertTrue(clean.contains("[REDACTED_EMAIL]"))
        assertTrue(clean.contains("[REDACTED_TOKEN]"))
    }

    @Test
    fun hookHealthDiagnostics_zeroPiiReportContainsMetadataWithoutLeaks() {
        HookHealthDiagnostics.recordApplied(HookGroup.DEVICE_IDENTITY, 4)
        val runtime = FrameworkRuntimeInfo(
            xposedBridgeVersion = 93,
            libxposedApiDetected = false,
            isHookActive = true,
            isSharedPrefsHooked = true,
            isProviderAlive = true,
            rootAvailable = true,
            updaterCertPinningReady = true,
            statusSummary = "Active (LSPosed hooks & XSharedPrefs operational)"
        )
        val report = HookHealthDiagnostics.buildZeroPiiDiagnosticReport(
            runtime = runtime,
            groups = HookHealthDiagnostics.snapshotGroups(isFrameworkActive = true),
            configuredAppCount = 5,
            extraNote = "User note with 8.8.4.4 and dev@hollow.app"
        )

        assertTrue(report.contains("HollowX Zero-PII Diagnostic Report"))
        assertTrue(report.contains("Updater Cert Self-Match Pinning: Verified Active"))
        assertTrue(report.contains("Configured Protected Apps: 5"))
        assertTrue(report.contains("Device Identity & Telemetry: HEALTHY"))
        assertFalse(report.contains("8.8.4.4"))
        assertFalse(report.contains("dev@hollow.app"))
        assertTrue(report.contains("[REDACTED_IP]"))
        assertTrue(report.contains("[REDACTED_EMAIL]"))
    }
}
