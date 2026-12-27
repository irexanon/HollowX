package com.hollow.app

import com.hollow.app.isolation.hook.PreLaunchGuardEvaluator
import com.hollow.app.isolation.hook.PreLaunchGuardEvaluator.RawSystemBaseline
import com.hollow.app.isolation.hook.PreLaunchGuardEvaluator.ViolationCode
import com.hollow.app.isolation.model.DeviceProfilePreset
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.RegionPresetCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2GuardAndRegionUnitTest {

    private fun baseRule(
        isIdentitySpoofed: Boolean = true,
        countryIso: String = "us",
        preLaunchGuardEnabled: Boolean = true,
        guardBlockedCountries: String = RegionPresetCatalog.DEFAULT_BLOCKED_COUNTRIES,
        guardBlockHttpProxy: Boolean = true,
        guardBlockIpMismatch: Boolean = true,
        lastVerifiedExitCountry: String = "US",
        vpnProxyEnabled: Boolean = false
    ) = IsolationRuleManager.IdentitySpoofRule(
        packageName = "com.example.target",
        preset = DeviceProfilePreset.PIXEL_9_PRO,
        brand = "google",
        manufacturer = "Google",
        model = "Pixel 9 Pro",
        device = "caiman",
        product = "caiman",
        board = "caiman",
        fingerprint = "google/caiman/caiman:15/AP3A.241005.015/12366759:user/release-keys",
        androidId = "0123456789abcdef",
        imei = "354891110123456",
        advertisingId = "00000000-0000-0000-0000-000000000001",
        macAddress = "02:aa:bb:cc:dd:ee",
        carrierName = "T-Mobile",
        simOperator = "310260",
        serial = "R5CT1234567",
        isIdentitySpoofed = isIdentitySpoofed,
        spoofNetworkCountryIso = countryIso,
        vpnProxyEnabled = vpnProxyEnabled,
        preLaunchGuardEnabled = preLaunchGuardEnabled,
        guardBlockedCountries = guardBlockedCountries,
        guardBlockHttpProxy = guardBlockHttpProxy,
        guardBlockIpMismatch = guardBlockIpMismatch,
        lastVerifiedExitCountry = lastVerifiedExitCountry
    )

    @Test
    fun regionPresetCatalog_containsConsistentCarrierMccTimezoneAndCoords() {
        assertTrue(RegionPresetCatalog.PRESETS.size >= 10)
        val us = RegionPresetCatalog.findById("us_ny")
        assertNotNull(us)
        assertEquals("us", us!!.countryIso)
        assertEquals("310260", us.simOperatorNumeric)
        assertEquals("America/New_York", us.timezoneId)
        assertEquals("en-US", us.localeTag)

        val jp = RegionPresetCatalog.findByCountryIso("JP")
        assertNotNull(jp)
        assertEquals("Asia/Tokyo", jp!!.timezoneId)

        assertTrue(RegionPresetCatalog.isCountryBlocked("cn", RegionPresetCatalog.DEFAULT_BLOCKED_COUNTRIES))
        assertFalse(RegionPresetCatalog.isCountryBlocked("us", RegionPresetCatalog.DEFAULT_BLOCKED_COUNTRIES))
    }

    @Test
    fun preLaunchGuard_allowsCleanMatchingEnvironment() {
        val decision = PreLaunchGuardEvaluator.evaluate(
            rule = baseRule(countryIso = "us", lastVerifiedExitCountry = "US"),
            baseline = RawSystemBaseline(
                rawSimCountryIso = "cn", // masked because isIdentitySpoofed=true
                rawLocaleCountryIso = "CN",
                rawHttpProxyHost = "",
                hasTunInterface = true
            )
        )
        assertTrue(decision.allowed)
        assertTrue(decision.violations.isEmpty())
    }

    @Test
    fun preLaunchGuard_blocksNonTunHttpProxyLeak() {
        val decision = PreLaunchGuardEvaluator.evaluate(
            rule = baseRule(guardBlockHttpProxy = true, vpnProxyEnabled = false),
            baseline = RawSystemBaseline(
                rawHttpProxyHost = "127.0.0.1",
                hasTunInterface = false
            )
        )
        assertFalse(decision.allowed)
        assertTrue(decision.violations.any { it.code == ViolationCode.NON_TUN_HTTP_PROXY_LEAK })
    }

    @Test
    fun preLaunchGuard_blocksExitIpCountryMismatchAndBlockedCountry() {
        val mismatch = PreLaunchGuardEvaluator.evaluate(
            rule = baseRule(countryIso = "us", lastVerifiedExitCountry = "DE"),
            baseline = RawSystemBaseline(hasTunInterface = true)
        )
        assertFalse(mismatch.allowed)
        assertTrue(mismatch.violations.any { it.code == ViolationCode.EXIT_IP_REGION_MISMATCH })

        val blocked = PreLaunchGuardEvaluator.evaluate(
            rule = baseRule(countryIso = "us", lastVerifiedExitCountry = "CN"),
            baseline = RawSystemBaseline(hasTunInterface = true)
        )
        assertFalse(blocked.allowed)
        assertTrue(blocked.violations.any { it.code == ViolationCode.EXIT_IP_COUNTRY_BLOCKED })
    }

    @Test
    fun preLaunchGuard_blocksRawCountryWhenSpoofingDisabled() {
        val decision = PreLaunchGuardEvaluator.evaluate(
            rule = baseRule(isIdentitySpoofed = false, lastVerifiedExitCountry = ""),
            baseline = RawSystemBaseline(rawSimCountryIso = "RU", hasTunInterface = false)
        )
        assertFalse(decision.allowed)
        assertTrue(decision.violations.any { it.code == ViolationCode.RAW_SYSTEM_COUNTRY_BLOCKED })
    }

    @Test
    fun isolationRuleManager_parsesPhase2Extended88FieldRowsAndLegacyRows() {
        // Legacy 20-field row keeps safe Phase 2 defaults
        val legacyCols = MutableList(20) { "0" }
        legacyCols[0] = "com.legacy.app"
        legacyCols[1] = "PIXEL_9_PRO"
        val legacy = legacyCols.joinToString("|")
        val legacyMap = IsolationRuleManager.parseIdentityTable(legacy)
        val lr = legacyMap["com.legacy.app"]
        assertNotNull(lr)
        assertTrue(lr!!.gpsDriftEnabled)
        assertEquals(5, lr.gpsDriftMeters)
        assertTrue(lr.sanitizeWifiScans)
        assertFalse(lr.preLaunchGuardEnabled)

        // Extended 88-field row round-trips all Phase 2 fields accurately
        val cols = MutableList(88) { "0" }
        cols[0] = "com.modern.app"
        cols[1] = "PIXEL_9_PRO"
        cols[2] = "google"
        cols[3] = "Pixel 9 Pro"
        cols[4] = "caiman"
        cols[5] = "0123456789abcdef"
        cols[6] = "354891110123456"
        cols[7] = "adid"
        cols[8] = "02:aa:bb:cc:dd:ee"
        cols[9] = "EE"
        cols[10] = "23430"
        cols[11] = "SN999"
        cols[73] = "gb"
        cols[74] = "23430"
        cols[75] = "1"
        cols[76] = "gb_lon"
        cols[77] = "1"
        cols[78] = "12"
        cols[79] = "6"
        cols[80] = "1"
        cols[81] = "7"
        cols[82] = "0"
        cols[83] = "1"
        cols[84] = "CN,RU"
        cols[85] = "1"
        cols[86] = "1"
        cols[87] = "GB"
        val modernMap = IsolationRuleManager.parseIdentityTable(cols.joinToString("|"))
        val mr = modernMap["com.modern.app"]
        assertNotNull(mr)
        assertEquals("gb_lon", mr!!.regionPresetId)
        assertEquals(12, mr.gpsDriftMeters)
        assertEquals(6, mr.gpsDriftIntervalSec)
        assertEquals(7, mr.fakeNearbyWifiCount)
        assertFalse(mr.spoofUnmeteredNetwork)
        assertTrue(mr.preLaunchGuardEnabled)
        assertEquals("CN,RU", mr.guardBlockedCountries)
        assertEquals("GB", mr.lastVerifiedExitCountry)
    }
}
