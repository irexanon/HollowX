package com.hollow.app

import com.hollow.app.isolation.model.DeviceSpoofConsistency
import com.hollow.app.isolation.model.GpsMicroDriftEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class Phase1ParityUnitTest {

    @Test
    fun isIsolatedProcessUid_detectsIsolatedAndAppZygoteAcrossUsers() {
        // Normal user-0 and work-profile user-10 apps must NOT be flagged isolated
        assertFalse(DeviceSpoofConsistency.isIsolatedProcessUid(10_234))
        assertFalse(DeviceSpoofConsistency.isIsolatedProcessUid(1_010_234))
        assertFalse(DeviceSpoofConsistency.isIsolatedProcessUid(1_000)) // system

        // Isolated processes (99000..99999) and AppZygote isolated pool (90000..98999)
        assertTrue(DeviceSpoofConsistency.isIsolatedProcessUid(90_000))
        assertTrue(DeviceSpoofConsistency.isIsolatedProcessUid(95_123))
        assertTrue(DeviceSpoofConsistency.isIsolatedProcessUid(99_001))
        assertTrue(DeviceSpoofConsistency.isIsolatedProcessUid(1_099_042)) // user 10 isolated
    }

    @Test
    fun alignFingerprintWithHostRelease_preventsSdkReleaseContradiction() {
        val olderPresetFp = "google/husky/husky:14/AP2A.240805.005/12025142:user/release-keys"
        val aligned = DeviceSpoofConsistency.alignFingerprintWithHostRelease(olderPresetFp, "16")
        assertEquals("google/husky/husky:16/AP2A.240805.005/12025142:user/release-keys", aligned)

        val meta = DeviceSpoofConsistency.parseFingerprintMeta(aligned)
        assertEquals("16", meta.release)
        assertEquals("AP2A.240805.005", meta.buildId)

        // Blank host release preserves original fingerprint untouched
        assertEquals(olderPresetFp, DeviceSpoofConsistency.alignFingerprintWithHostRelease(olderPresetFp, ""))
    }

    @Test
    fun resolveLocaleForTag_normalizesBcp47AndUnderscoreTags() {
        val us = DeviceSpoofConsistency.resolveLocaleForTag("en_US")
        assertNotNull(us)
        assertEquals("en", us!!.language)
        assertEquals("US", us.country)

        val jp = DeviceSpoofConsistency.resolveLocaleForTag("ja-JP")
        assertNotNull(jp)
        assertEquals("ja", jp!!.language)
        assertEquals("JP", jp.country)

        assertNull(DeviceSpoofConsistency.resolveLocaleForTag(""))
        assertNull(DeviceSpoofConsistency.resolveLocaleForTag("   "))
    }

    @Test
    fun gpsMicroDriftEngine_staysBoundedAndConsistentWithinTick() {
        var now = 10_000L
        val engine = GpsMicroDriftEngine(clockMs = { now }, random = Random(42L))

        val s1 = engine.sample(37.7749, -122.4194, tickIntervalMs = 3_000L, maxRadiusMeters = 5.0)
        // Same tick returns identical lat/lon so consecutive getters match
        now += 500L
        val s2 = engine.sample(37.7749, -122.4194, tickIntervalMs = 3_000L, maxRadiusMeters = 5.0)
        assertEquals(s1.latitude, s2.latitude, 0.0)
        assertEquals(s1.longitude, s2.longitude, 0.0)

        // Advance several ticks and ensure drift occurs while remaining strictly within maxRadiusMeters
        var moved = false
        for (step in 1..25) {
            now += 3_500L
            val next = engine.sample(37.7749, -122.4194, tickIntervalMs = 3_000L, maxRadiusMeters = 5.0)
            if (next.latitude != s1.latitude || next.longitude != s1.longitude) moved = true
            val latMeters = kotlin.math.abs(next.latitude - 37.7749) * GpsMicroDriftEngine.METERS_PER_DEGREE_LAT
            val lonMeters = kotlin.math.abs(next.longitude - (-122.4194)) *
                GpsMicroDriftEngine.METERS_PER_DEGREE_LAT * kotlin.math.cos(Math.toRadians(37.7749))
            assertTrue("Drift exceeded 5.05m radius", kotlin.math.hypot(latMeters, lonMeters) <= 5.05)
            assertTrue("Accuracy should stay realistic", next.accuracyMeters in 3.0f..8.5f)
        }
        assertTrue("GPS coordinates should drift over multiple ticks", moved)
    }

    @Test
    fun generateSyntheticWifiAps_isDeterministicAndValidUnicast() {
        val a = DeviceSpoofConsistency.generateSyntheticWifiAps(
            seed = "com.example.app:seed123",
            connectedSsid = "Home-5G",
            connectedBssid = "02:aa:bb:cc:dd:01",
            countryIso = "gb",
            count = 5
        )
        val b = DeviceSpoofConsistency.generateSyntheticWifiAps(
            seed = "com.example.app:seed123",
            connectedSsid = "Home-5G",
            connectedBssid = "02:aa:bb:cc:dd:01",
            countryIso = "gb",
            count = 5
        )
        assertEquals(5, a.size)
        assertEquals(a, b)
        assertEquals("Home-5G", a.first().ssid)
        assertEquals("02:aa:bb:cc:dd:01", a.first().bssid)
        for (ap in a) {
            assertTrue("Invalid unicast BSSID: ${ap.bssid}", DeviceSpoofConsistency.isValidUnicastMac(ap.bssid))
            assertTrue("Unrealistic RSSI: ${ap.levelDbm}", ap.levelDbm in -90..-30)
            assertTrue("Unrealistic freq: ${ap.frequencyMhz}", ap.frequencyMhz in 2400..5900)
        }
        val otherSeed = DeviceSpoofConsistency.generateSyntheticWifiAps(
            seed = "com.example.app:otherSeed",
            countryIso = "us",
            count = 5
        )
        assertNotEquals(a.map { it.bssid }, otherSeed.map { it.bssid })
    }

    @Test
    fun isSensitiveProxySystemProperty_matchesProxyKeysOnly() {
        assertTrue(DeviceSpoofConsistency.isSensitiveProxySystemProperty("http.proxyHost"))
        assertTrue(DeviceSpoofConsistency.isSensitiveProxySystemProperty("https.proxyPort"))
        assertTrue(DeviceSpoofConsistency.isSensitiveProxySystemProperty("socksProxyHost"))
        assertTrue(DeviceSpoofConsistency.isSensitiveProxySystemProperty("HTTP.PROXYHOST"))
        assertFalse(DeviceSpoofConsistency.isSensitiveProxySystemProperty("java.version"))
        assertFalse(DeviceSpoofConsistency.isSensitiveProxySystemProperty("os.arch"))
        assertFalse(DeviceSpoofConsistency.isSensitiveProxySystemProperty(null))
    }
}
