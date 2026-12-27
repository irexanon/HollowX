package com.hollow.app

import com.hollow.app.isolation.util.CompanionRoutingExporter
import com.hollow.app.isolation.util.CompanionRoutingExporter.RoutingFormat
import com.hollow.app.isolation.util.EnvironmentAuditEngine
import com.hollow.app.isolation.util.EnvironmentAuditEngine.AuditLevel
import com.hollow.app.isolation.util.EnvironmentAuditEngine.IpGeoInfo
import com.hollow.app.isolation.util.EnvironmentAuditEngine.RawAuditSnapshot
import com.hollow.app.isolation.util.MapCoordinateEngine
import com.hollow.app.isolation.util.MapCoordinateEngine.TileProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3AuditMapRoutingUnitTest {

    @Test
    fun parseIpWhoIsJson_parsesGeoAndFlagsDatacenter() {
        val sample = """
            {
              "success": true,
              "ip": "34.120.55.10",
              "country": "United States",
              "country_code": "US",
              "city": "New York",
              "connection": {
                "asn": 15169,
                "org": "Google Cloud",
                "isp": "Google LLC"
              },
              "timezone": {
                "id": "America/New_York"
              },
              "security": {
                "vpn": false,
                "proxy": false,
                "hosting": true
              }
            }
        """.trimIndent()

        val parsed = EnvironmentAuditEngine.parseIpWhoIsJson(sample)
        assertNotNull(parsed)
        assertEquals("34.120.55.10", parsed!!.ip)
        assertEquals("US", parsed.countryCode)
        assertEquals("New York", parsed.city)
        assertEquals("America/New_York", parsed.timezoneId)
        assertTrue(parsed.isProxyOrHosting)
    }

    @Test
    fun parseIpWhoIsJson_returnsNullWhenUnsuccessful() {
        val sample = """{"success": false, "message": "rate limit"}"""
        assertNull(EnvironmentAuditEngine.parseIpWhoIsJson(sample))
    }

    @Test
    fun parseIpApiJson_parsesFallbackSchema() {
        val sample = """
            {
              "ip": "203.0.113.42",
              "country_code": "JP",
              "country_name": "Japan",
              "city": "Tokyo",
              "org": "NTT Communications",
              "asn": "AS2914",
              "timezone": "Asia/Tokyo"
            }
        """.trimIndent()

        val parsed = EnvironmentAuditEngine.parseIpApiJson(sample)
        assertNotNull(parsed)
        assertEquals("JP", parsed!!.countryCode)
        assertEquals("Tokyo", parsed.city)
        assertEquals("Asia/Tokyo", parsed.timezoneId)
        assertFalse(parsed.isProxyOrHosting)
    }

    @Test
    fun evaluateAudit_passesCleanMatchedResidentialEnvironment() {
        val snap = RawAuditSnapshot(
            ipv4 = "73.120.11.22",
            ipv6 = "",
            geo = IpGeoInfo(
                ip = "73.120.11.22",
                countryCode = "US",
                countryName = "United States",
                city = "New York",
                isp = "Comcast Cable",
                asn = "AS7922",
                timezoneId = "America/New_York",
                isProxyOrHosting = false
            ),
            dnsServers = listOf("1.1.1.1", "8.8.8.8"),
            hasTunVpn = true,
            systemHttpProxy = ""
        )

        val report = EnvironmentAuditEngine.evaluateAudit(
            snapshot = snap,
            expectedCountryIso = "US"
        )
        assertEquals(AuditLevel.PASS, report.overallLevel)
        assertNotNull(report.matchedPreset)
        assertEquals("us", report.matchedPreset!!.countryIso.lowercase())
    }

    @Test
    fun evaluateAudit_failsOnBlockedCountryAndDomesticDnsLeak() {
        val snap = RawAuditSnapshot(
            ipv4 = "202.96.128.86",
            geo = IpGeoInfo(
                ip = "202.96.128.86",
                countryCode = "CN",
                countryName = "China",
                city = "Beijing",
                isp = "China Telecom",
                isProxyOrHosting = false
            ),
            dnsServers = listOf("114.114.114.114", "223.5.5.5"),
            hasTunVpn = false,
            systemHttpProxy = "127.0.0.1:7890"
        )

        val report = EnvironmentAuditEngine.evaluateAudit(
            snapshot = snap,
            expectedCountryIso = "US"
        )
        assertEquals(AuditLevel.FAIL, report.overallLevel)
        assertTrue(EnvironmentAuditEngine.isDomesticLeakDns("114.114.114.114"))
        assertFalse(EnvironmentAuditEngine.isDomesticLeakDns("1.1.1.1"))
        assertTrue(report.checks.any { it.level == AuditLevel.FAIL && it.detail.contains("BLOCKED REGION") })
        assertTrue(report.checks.any { it.level == AuditLevel.FAIL && it.detail.contains("114.114.114.114") })
        assertTrue(report.checks.any { it.level == AuditLevel.FAIL && it.detail.contains("127.0.0.1:7890") })
    }

    @Test
    fun evaluateAudit_warnsOnRegionMismatch() {
        val snap = RawAuditSnapshot(
            ipv4 = "81.2.69.142",
            geo = IpGeoInfo(
                ip = "81.2.69.142",
                countryCode = "GB",
                city = "London",
                isp = "BT Residential",
                isProxyOrHosting = false
            ),
            dnsServers = listOf("1.1.1.1"),
            hasTunVpn = true
        )

        val report = EnvironmentAuditEngine.evaluateAudit(
            snapshot = snap,
            expectedCountryIso = "JP"
        )
        assertEquals(AuditLevel.WARN, report.overallLevel)
        assertEquals("gb", report.matchedPreset?.countryIso?.lowercase())
    }

    @Test
    fun companionRoutingExporter_normalizesAndGeneratesAllFormats() {
        val normalized = CompanionRoutingExporter.normalizeDomains(
            listOf(" HTTPS://Anthropic.com/path ", ".openai.com", "anthropic.com", "invalid domain", "localhost")
        )
        assertEquals(listOf("anthropic.com", "openai.com"), normalized)

        val clash = CompanionRoutingExporter.generate(RoutingFormat.CLASH_MIHOMO, normalized)
        assertTrue(clash.contains("payload:"))
        assertTrue(clash.contains("DOMAIN-SUFFIX,anthropic.com"))
        assertTrue(clash.contains("DOMAIN-SUFFIX,openai.com"))

        val singBox = CompanionRoutingExporter.generate(RoutingFormat.SING_BOX, normalized)
        assertTrue(singBox.contains("domain_suffix"))
        assertTrue(singBox.contains("\"version\": 2"))
        assertTrue(singBox.contains("anthropic.com"))

        val v2ray = CompanionRoutingExporter.generate(RoutingFormat.V2RAY_NG, normalized)
        assertTrue(v2ray.contains("domain:anthropic.com"))
        assertTrue(v2ray.contains("outboundTag"))

        val neko = CompanionRoutingExporter.generate(RoutingFormat.NEKOBOX, normalized)
        assertTrue(neko.contains("domain:anthropic.com"))
        assertTrue(neko.contains("domain:openai.com"))
    }

    @Test
    fun mapCoordinateEngine_wgs84Gcj02RoundTripAndOutsideChinaNoOp() {
        val (nyLat, nyLon) = MapCoordinateEngine.wgs84ToGcj02(40.7128, -74.0060)
        assertEquals(40.7128, nyLat, 1e-9)
        assertEquals(-74.0060, nyLon, 1e-9)

        val shLat = 31.230416
        val shLon = 121.473701
        val (gcjLat, gcjLon) = MapCoordinateEngine.wgs84ToGcj02(shLat, shLon)
        assertTrue(abs(gcjLat - shLat) > 0.0005 || abs(gcjLon - shLon) > 0.0005)

        val (backLat, backLon) = MapCoordinateEngine.gcj02ToWgs84(gcjLat, gcjLon)
        assertEquals(shLat, backLat, 1e-4)
        assertEquals(shLon, backLon, 1e-4)
    }

    @Test
    fun mapCoordinateEngine_slippyTileProjectionAndUrls() {
        val lat = 35.6895
        val lon = 139.6917
        val zoom = 14
        val (tx, ty) = MapCoordinateEngine.latLonToFractionalTile(lat, lon, zoom)
        val (backLat, backLon) = MapCoordinateEngine.fractionalTileToLatLon(tx, ty, zoom)
        assertEquals(lat, backLat, 1e-5)
        assertEquals(lon, backLon, 1e-5)

        val osmUrl = MapCoordinateEngine.buildTileUrl(TileProvider.OSM, 12, 1205, 1539)
        assertTrue(osmUrl.startsWith("https://tile.openstreetmap.org/12/1205/1539.png"))

        val cartoUrl = MapCoordinateEngine.buildTileUrl(TileProvider.CARTO_VOYAGER, 12, 1205, 1539)
        assertTrue(cartoUrl.contains("basemaps.cartocdn.com/rastertiles/voyager/12/1205/1539.png"))

        val amapUrl = MapCoordinateEngine.buildTileUrl(TileProvider.AMAP, 12, 1205, 1539)
        assertTrue(amapUrl.contains("autonavi.com") && amapUrl.contains("x=1205&y=1539&z=12"))
    }

    @Test
    fun mapCoordinateEngine_parsesNominatimSearchJson() {
        val raw = """
            [
              {"display_name": "Shibuya, Tokyo, Japan", "lat": "35.6594945", "lon": "139.7005536"},
              {"display_name": "Invalid", "lat": "not_a_num", "lon": "0"}
            ]
        """.trimIndent()
        val results = MapCoordinateEngine.parseNominatimJson(raw)
        assertEquals(1, results.size)
        assertEquals("Shibuya, Tokyo, Japan", results[0].displayName)
        assertEquals(35.6594945, results[0].latitude, 1e-6)
        assertEquals(139.7005536, results[0].longitude, 1e-6)
    }
}
