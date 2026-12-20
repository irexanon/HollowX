package com.hollow.app

import android.content.Intent
import android.os.BatteryManager
import com.hollow.app.isolation.model.DeviceSpoofConsistency
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.withSpoofedBatteryLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GuisePortUnitTest {

    @Test
    fun parseFingerprintMeta_extractsReleaseBuildAndDisplayId() {
        val fp = "google/caiman/caiman:15/AP3A.241005.015/12366759:user/release-keys"
        val meta = DeviceSpoofConsistency.parseFingerprintMeta(fp)
        assertEquals("15", meta.release)
        assertEquals("AP3A.241005.015", meta.buildId)
        assertEquals("12366759", meta.incremental)
        assertEquals("AP3A.241005.015.12366759 release-keys", meta.displayId)
    }

    @Test
    fun isValidUnicastMac_rejectsMulticastAndAllZero() {
        assertFalse(DeviceSpoofConsistency.isValidUnicastMac("00:00:00:00:00:00"))
        assertFalse(DeviceSpoofConsistency.isValidUnicastMac("01:1A:2B:3C:4D:5E")) // multicast bit set
        assertTrue(DeviceSpoofConsistency.isValidUnicastMac("02:1A:2B:3C:4D:5E"))
        val sanitized = DeviceSpoofConsistency.sanitizeUnicastMac("01:1A:2B:3C:4D:5E")
        assertTrue(DeviceSpoofConsistency.isValidUnicastMac(sanitized))
    }

    @Test
    fun generatedIdentifiersSatisfyGuiseFormatChecks() {
        repeat(10) {
            val imei = IsolationRuleManager.generateLuhnImei()
            val mac = IsolationRuleManager.generateMacAddress()
            val serial = IsolationRuleManager.generateSerial()
            val adId = IsolationRuleManager.generateAdvertisingId()

            assertTrue("Generated IMEI must pass Luhn: $imei", DeviceSpoofConsistency.isValidImei(imei))
            assertTrue("Generated MAC must be unicast: $mac", DeviceSpoofConsistency.isValidUnicastMac(mac))
            assertTrue("Generated serial must be valid: $serial", DeviceSpoofConsistency.isValidPrintableIdentifier(serial))
            assertTrue("Generated AdID must be valid: $adId", DeviceSpoofConsistency.isValidPrintableIdentifier(adId))

            val imsi = DeviceSpoofConsistency.buildConsistentImsi("310260", imei)
            val iccid = DeviceSpoofConsistency.buildConsistentIccid("310260", imei)
            assertTrue("Consistent IMSI valid: $imsi", DeviceSpoofConsistency.isValidImsi(imsi))
            assertTrue("Consistent ICCID valid: $iccid", DeviceSpoofConsistency.isValidIccid(iccid))
            assertTrue(imsi.startsWith("310260"))
            assertTrue(iccid.startsWith("89310260"))
        }
    }

    @Test
    fun splitMccMnc_parsesFiveAndSixDigitOperators() {
        assertEquals("310" to "260", DeviceSpoofConsistency.splitMccMnc("310260"))
        assertEquals("410" to "01", DeviceSpoofConsistency.splitMccMnc("41001"))
        assertEquals("" to "", DeviceSpoofConsistency.splitMccMnc("12"))
    }

    @Test
    fun withSpoofedBatteryLevel_patchesStickyBroadcastCopy() {
        val batteryIntent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_PRESENT, true)
            putExtra(BatteryManager.EXTRA_LEVEL, 42)
            putExtra(BatteryManager.EXTRA_SCALE, 100)
        }
        val patched = batteryIntent.withSpoofedBatteryLevel(88)
        assertNotSame(batteryIntent, patched)
        assertEquals(88, patched.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))
        assertEquals(100, patched.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
        assertEquals(42, batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1))

        val otherIntent = Intent(Intent.ACTION_VIEW)
        assertSame(otherIntent, otherIntent.withSpoofedBatteryLevel(88))
    }
}
