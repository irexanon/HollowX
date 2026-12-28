package com.hollow.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.hook.HollowNativeBridge
import com.hollow.app.isolation.feature.dashboard.HollowChangelogCatalog
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.SettingsStore
import com.hollow.app.isolation.model.DeviceProfilePreset
import com.hollow.app.isolation.model.IsolationRuleManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase8IndependentSpoofUnitTest {

    private fun baseRule(
        isIdentitySpoofed: Boolean = true,
        preset: DeviceProfilePreset = DeviceProfilePreset.REAL_HARDWARE,
        brand: String = "",
        manufacturer: String = "",
        model: String = "",
        device: String = "",
        product: String = "",
        board: String = "",
        fingerprint: String = "",
        androidId: String = "",
        imei: String = "",
        advertisingId: String = "",
        macAddress: String = "",
        serial: String = ""
    ) = IsolationRuleManager.IdentitySpoofRule(
        packageName = "com.target.app",
        preset = preset,
        brand = brand,
        manufacturer = manufacturer,
        model = model,
        device = device,
        product = product,
        board = board,
        fingerprint = fingerprint,
        androidId = androidId,
        imei = imei,
        advertisingId = advertisingId,
        macAddress = macAddress,
        carrierName = "",
        simOperator = "",
        serial = serial,
        isIdentitySpoofed = isIdentitySpoofed,
        spoofNetworkCountryIso = "",
        spoofNetworkOperatorNumeric = ""
    )

    @Test
    fun deviceIdsOnlyMode_activatesIdsAndLeavesModelUntouched() {
        val idsOnly = baseRule(
            isIdentitySpoofed = true,
            preset = DeviceProfilePreset.REAL_HARDWARE,
            androidId = "a1b2c3d4e5f60708",
            imei = "354891110123456",
            advertisingId = "11111111-2222-3333-4444-555555555555",
            macAddress = "02:aa:bb:cc:dd:ee",
            serial = "SN1234567890"
        )

        assertTrue(idsOnly.isDeviceIdsSpoofActive())
        assertFalse(idsOnly.isDeviceModelSpoofActive())

        val nativeProps = HollowNativeBridge.buildNativePropertyMap(idsOnly, "15", null)
        assertNull(nativeProps["ro.product.brand"])
        assertNull(nativeProps["ro.product.model"])
        assertNull(nativeProps["ro.build.fingerprint"])
    }

    @Test
    fun deviceModelOnlyMode_activatesModelAndLeavesDeviceIdsUntouched() {
        val modelOnly = baseRule(
            isIdentitySpoofed = true,
            preset = DeviceProfilePreset.PIXEL_9_PRO,
            brand = "google",
            manufacturer = "Google",
            model = "Pixel 9 Pro",
            device = "caiman",
            product = "caiman",
            board = "caiman",
            fingerprint = "google/caiman/caiman:15/AP3A.241005.015/12366759:user/release-keys"
        )

        assertTrue(modelOnly.isDeviceModelSpoofActive())
        assertFalse(modelOnly.isDeviceIdsSpoofActive())

        val nativeProps = HollowNativeBridge.buildNativePropertyMap(modelOnly, "15", null)
        assertEquals("google", nativeProps["ro.product.brand"])
        assertEquals("Pixel 9 Pro", nativeProps["ro.product.model"])
        assertNotNull(nativeProps["ro.build.fingerprint"])
    }

    @Test
    fun bothAndNeitherModes_evaluateIndependently() {
        val both = baseRule(
            isIdentitySpoofed = true,
            preset = DeviceProfilePreset.PIXEL_9_PRO,
            brand = "google",
            model = "Pixel 9 Pro",
            androidId = "0123456789abcdef"
        )
        assertTrue(both.isDeviceModelSpoofActive())
        assertTrue(both.isDeviceIdsSpoofActive())

        val neither = baseRule(isIdentitySpoofed = false, preset = DeviceProfilePreset.PIXEL_9_PRO, androidId = "0123456789abcdef")
        assertFalse(neither.isDeviceModelSpoofActive())
        assertFalse(neither.isDeviceIdsSpoofActive())
    }

    @Test
    fun publishAndParseIdentityTable_preservesModelOnlyAndIdsOnlySeparationWithoutSilentClobbering() {
        val idsOnlyCfg = AppIsolationConfig(
            instanceKey = "com.ids.only",
            packageName = "com.ids.only",
            appName = "IDs Only",
            isIdentitySpoofed = true,
            deviceProfilePreset = DeviceProfilePreset.REAL_HARDWARE,
            spoofBrand = "",
            spoofManufacturer = "",
            spoofModel = "",
            spoofDevice = "",
            spoofProduct = "",
            spoofBoard = "",
            spoofHardware = "",
            spoofFingerprint = "",
            spoofAndroidId = "deadbeefcafebabe",
            spoofImei = "354891110123456",
            spoofAdvertisingId = "12345678-1234-1234-1234-1234567890ab",
            spoofMacAddress = "02:11:22:33:44:55",
            spoofSerial = "SER99887766",
            spoofCarrierName = "",
            spoofSimOperator = "",
            spoofNetworkCountryIso = "",
            spoofNetworkOperatorNumeric = "",
            spoofDrmWidevine = true
        )

        val modelOnlyCfg = AppIsolationConfig(
            instanceKey = "com.model.only",
            packageName = "com.model.only",
            appName = "Model Only",
            isIdentitySpoofed = true,
            deviceProfilePreset = DeviceProfilePreset.PIXEL_9_PRO,
            spoofBrand = "google",
            spoofManufacturer = "Google",
            spoofModel = "Pixel 9 Pro",
            spoofDevice = "caiman",
            spoofProduct = "caiman",
            spoofBoard = "caiman",
            spoofHardware = "caiman",
            spoofFingerprint = "google/caiman/caiman:15/AP3A.241005.015/12366759:user/release-keys",
            spoofAndroidId = "",
            spoofImei = "",
            spoofAdvertisingId = "",
            spoofMacAddress = "",
            spoofSerial = "",
            spoofCarrierName = "",
            spoofSimOperator = "",
            spoofNetworkCountryIso = "",
            spoofNetworkOperatorNumeric = "",
            spoofDrmWidevine = false
        )

        IsolationRuleManager.publishStealthTable(listOf(idsOnlyCfg, modelOnlyCfg), AppSettings())

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val raw = IsolationRuleManager.getReadableSharedPrefs(ctx)
            .getString(IsolationRuleManager.KEY_IDENTITY_TABLE, "")
            .orEmpty()
        val parsed = IsolationRuleManager.parseIdentityTable(raw)

        val parsedIds = parsed["com.ids.only"]
        assertNotNull(parsedIds)
        assertTrue(parsedIds!!.isDeviceIdsSpoofActive())
        assertFalse(parsedIds.isDeviceModelSpoofActive())
        assertEquals("", parsedIds.brand)
        assertEquals("", parsedIds.model)
        assertEquals("", parsedIds.fingerprint)
        assertEquals("deadbeefcafebabe", parsedIds.androidId)
        assertEquals("354891110123456", parsedIds.imei)
        assertEquals("", parsedIds.spoofNetworkCountryIso)

        val parsedModel = parsed["com.model.only"]
        assertNotNull(parsedModel)
        assertTrue(parsedModel!!.isDeviceModelSpoofActive())
        assertFalse(parsedModel.isDeviceIdsSpoofActive())
        assertEquals("google", parsedModel.brand)
        assertEquals("Pixel 9 Pro", parsedModel.model)
        assertEquals("", parsedModel.androidId)
        assertEquals("", parsedModel.imei)
        assertEquals("", parsedModel.advertisingId)
        assertEquals("", parsedModel.macAddress)
        assertEquals("", parsedModel.serial)
        assertFalse(parsedModel.spoofDrmWidevine)
    }

    @Test
    fun freshInstallShowsChangelogOnceAfterSetupAndPersistsSeenVersion() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val fresh = SettingsStore.load(ctx)
        assertEquals(0, fresh.lastSeenChangelogVersion)
        assertTrue(HollowChangelogCatalog.currentHighlights.isNotEmpty())

        SettingsStore.save(ctx, fresh.copy(hasCompletedOnboarding = true, lastSeenChangelogVersion = 23))
        val after = SettingsStore.load(ctx)
        assertTrue(after.hasCompletedOnboarding)
        assertEquals(23, after.lastSeenChangelogVersion)
    }
}
