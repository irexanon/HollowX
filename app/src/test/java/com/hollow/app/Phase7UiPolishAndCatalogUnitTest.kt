package com.hollow.app

import com.hollow.app.isolation.model.RegionPresetCatalog
import com.hollow.app.isolation.util.EnvironmentAuditEngine
import com.hollow.app.isolation.util.HookHealthDiagnostics
import com.hollow.app.isolation.util.HookHealthDiagnostics.FrameworkRuntimeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class Phase7UiPolishAndCatalogUnitTest {

    @Test
    fun environmentAudit_maskIpAddress_masksIpv4AndIpv6Cleanly() {
        assertEquals("163.***.***.165", EnvironmentAuditEngine.maskIpAddress("163.223.93.165"))
        assertEquals("8.***.***.8", EnvironmentAuditEngine.maskIpAddress("8.8.8.8"))
        assertEquals("2001:****:7334", EnvironmentAuditEngine.maskIpAddress("2001:db8:85a3::8a2e:370:7334"))
        assertEquals("—.—.—.—", EnvironmentAuditEngine.maskIpAddress("   "))
    }

    @Test
    fun regionPresetCatalog_contains32ValidUniqueGlobalPresetsAndSearchesCleanly() {
        val presets = RegionPresetCatalog.PRESETS
        assertTrue("Expected at least 30 presets, got ${presets.size}", presets.size >= 32)
        assertEquals(presets.size, presets.map { it.id }.toSet().size)

        val validTzIds = TimeZone.getAvailableIDs().toSet()
        for (p in presets) {
            assertEquals(2, p.countryIso.length)
            assertTrue("Invalid MCC/MNC for ${p.id}", p.simOperatorNumeric.length in 5..6 && p.simOperatorNumeric.all { it.isDigit() })
            assertTrue("Invalid timezone ${p.timezoneId} for ${p.id}", p.timezoneId in validTzIds)
            assertTrue("Invalid latitude for ${p.id}", p.latitude in -90.0..90.0)
            assertTrue("Invalid longitude for ${p.id}", p.longitude in -180.0..180.0)
        }

        val tokyoHits = RegionPresetCatalog.search("docomo")
        assertTrue(tokyoHits.any { it.id == "jp_tyo" })
        val zurichHits = RegionPresetCatalog.search("switzerland")
        assertTrue(zurichHits.any { it.id == "ch_zur" })
        assertEquals(presets.size, RegionPresetCatalog.search("   ").size)
    }

    @Test
    fun hookHealthDiagnostics_formatFrameworkApiLabel_neverMislabelsBridgeAsXposedApi3() {
        val bridgeOnly = FrameworkRuntimeInfo(
            xposedBridgeVersion = 3,
            libxposedApiDetected = false,
            isHookActive = true,
            isSharedPrefsHooked = true,
            isProviderAlive = true,
            rootAvailable = true,
            updaterCertPinningReady = true,
            statusSummary = "Active"
        )
        val label = HookHealthDiagnostics.formatFrameworkApiLabel(bridgeOnly)
        assertFalse("Should not claim Xposed API 3: $label", label.contains("Xposed API 3"))
        assertEquals("HollowX Bridge v3 (LSPosed)", label)

        val realApi93 = bridgeOnly.copy(xposedBridgeVersion = 93)
        assertEquals("LSPosed / Xposed API 93", HookHealthDiagnostics.formatFrameworkApiLabel(realApi93))

        val modernLibxposed = bridgeOnly.copy(libxposedApiDetected = true)
        assertEquals("Modern libxposed (API 100+)", HookHealthDiagnostics.formatFrameworkApiLabel(modernLibxposed))
    }
}
