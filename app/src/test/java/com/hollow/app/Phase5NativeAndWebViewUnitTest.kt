package com.hollow.app

import com.hollow.app.isolation.hook.HollowNativeBridge
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.util.HookHealthDiagnostics
import com.hollow.app.isolation.util.HookHealthDiagnostics.FrameworkRuntimeInfo
import com.hollow.app.isolation.util.HookHealthDiagnostics.GroupHealthState
import com.hollow.app.isolation.util.HookHealthDiagnostics.HookGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase5NativeAndWebViewUnitTest {

    @Before
    fun setUp() {
        HookHealthDiagnostics.reset()
    }

    private fun sampleRule() = IsolationRuleManager.IdentitySpoofRule(
        packageName = "com.example.target",
        brand = "Google",
        manufacturer = "Google",
        model = "Pixel 9 Pro",
        device = "caiman",
        product = "caiman",
        board = "caiman",
        fingerprint = "google/caiman/caiman:14/AD1A.240530.047/12000000:user/release-keys",
        androidId = "a1b2c3d4e5f60718",
        imei = "358240051111110",
        advertisingId = "",
        macAddress = "02:11:22:33:44:55",
        carrierName = "T-Mobile",
        simOperator = "310260",
        serial = "PIXEL90001",
        isIdentitySpoofed = true,
        spoofNetworkCountryIso = "US"
    )

    @Test
    fun resolveNativeLibraryCandidates_includesExtractedAndZipBackedPaths() {
        val candidates = HollowNativeBridge.resolveNativeLibraryCandidates(
            apkPath = "/data/app/~~abc==/com.hollow.app-xyz==/base.apk",
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a")
        )
        assertTrue(candidates.contains("/data/app/~~abc==/com.hollow.app-xyz==/lib/arm64/libhollow_native.so"))
        assertTrue(candidates.contains("/data/app/~~abc==/com.hollow.app-xyz==/base.apk!/lib/arm64-v8a/libhollow_native.so"))
        assertTrue(candidates.contains("/data/app/~~abc==/com.hollow.app-xyz==/lib/arm/libhollow_native.so"))
        assertTrue(HollowNativeBridge.resolveNativeLibraryCandidates("", listOf("arm64-v8a")).isEmpty())
    }

    @Test
    fun buildNativePropertyMap_alignsFingerprintAndIncludesAllCoreBionicProps() {
        val map = HollowNativeBridge.buildNativePropertyMap(
            rule = sampleRule(),
            hostAndroidRelease = "15",
            effectiveTimezoneId = "Asia/Tokyo"
        )
        assertEquals("Google", map["ro.product.brand"])
        assertEquals("Pixel 9 Pro", map["ro.product.model"])
        assertEquals("caiman", map["ro.product.device"])
        assertEquals("Asia/Tokyo", map["persist.sys.timezone"])
        assertEquals("T-Mobile", map["gsm.operator.alpha"])
        assertEquals("310260", map["gsm.operator.numeric"])
        assertEquals("us", map["gsm.operator.iso-country"])
        // Host release 15 must be aligned into ro.build.fingerprint
        assertTrue(map["ro.build.fingerprint"]!!.contains(":15/"))
    }

    @Test
    fun formatAcceptLanguageHeader_generatesValidRfcValues() {
        assertEquals("en-US,en;q=0.9", HollowNativeBridge.formatAcceptLanguageHeader("en-US"))
        assertEquals("ja-JP,ja;q=0.9,en;q=0.5", HollowNativeBridge.formatAcceptLanguageHeader("ja-JP"))
        assertEquals("de-DE,de;q=0.9,en;q=0.5", HollowNativeBridge.formatAcceptLanguageHeader("de_DE"))
        assertEquals("", HollowNativeBridge.formatAcceptLanguageHeader("   "))
    }

    @Test
    fun vpnInterfaceAndProcNetRouteFilter_stripsTunnelInterfacesOnly() {
        assertTrue(HollowNativeBridge.isVpnInterfaceName("tun0"))
        assertTrue(HollowNativeBridge.isVpnInterfaceName("wg0"))
        assertTrue(HollowNativeBridge.isVpnInterfaceName("ppp0"))
        assertTrue(HollowNativeBridge.isVpnInterfaceName("ipsec0"))
        assertFalse(HollowNativeBridge.isVpnInterfaceName("wlan0"))
        assertFalse(HollowNativeBridge.isVpnInterfaceName("rmnet_data0"))

        val rawRoute = """
            Iface	Destination	Gateway 	Flags	RefCnt	Use	Metric	Mask
            wlan0	00000000	0101A8C0	0003	0	0	600	00000000
            tun0	00000000	00000000	0001	0	0	0	00000000
            wg0	0000000A	00000000	0001	0	0	0	00FFFFFF
            rmnet0	00000000	0102000A	0003	0	0	300	00000000
        """.trimIndent()

        val cleaned = HollowNativeBridge.filterProcNetRoute(rawRoute)
        assertTrue(cleaned.contains("Iface"))
        assertTrue(cleaned.contains("wlan0"))
        assertTrue(cleaned.contains("rmnet0"))
        assertFalse(cleaned.contains("tun0"))
        assertFalse(cleaned.contains("wg0"))
    }

    @Test
    fun deriveSyntheticBootId_isDeterministicPerPackageAndUniqueAcrossPackages() {
        val a1 = HollowNativeBridge.deriveSyntheticBootId("com.example.a", "seed1")
        val a2 = HollowNativeBridge.deriveSyntheticBootId("com.example.a", "seed1")
        val b1 = HollowNativeBridge.deriveSyntheticBootId("com.example.b", "seed1")
        assertEquals(a1, a2)
        assertNotEquals(a1, b1)
        assertEquals(36, a1.length)
    }

    @Test
    fun diagnostics_tracksNativeRuntimeGroupAndIncludesNativeEngineStatus() {
        HookHealthDiagnostics.recordApplied(HookGroup.NATIVE_RUNTIME, 6)
        val groups = HookHealthDiagnostics.snapshotGroups(isFrameworkActive = true)
        val nativeGroup = groups.first { it.group == HookGroup.NATIVE_RUNTIME }
        assertEquals(GroupHealthState.HEALTHY, nativeGroup.state)
        assertEquals(6, nativeGroup.appliedCount)

        val report = HookHealthDiagnostics.buildZeroPiiDiagnosticReport(
            runtime = FrameworkRuntimeInfo(
                xposedBridgeVersion = 93,
                libxposedApiDetected = false,
                isHookActive = true,
                isSharedPrefsHooked = true,
                isProviderAlive = true,
                rootAvailable = true,
                updaterCertPinningReady = true,
                nativeEngineLoaded = true,
                nativeEngineAbiVersion = 1,
                statusSummary = "Active"
            ),
            groups = groups,
            configuredAppCount = 3
        )
        assertTrue(report.contains("Native C++ Stealth Engine: Loaded (ABI v1)"))
        assertTrue(report.contains("Native C++ Stealth Engine: HEALTHY"))
    }
}
