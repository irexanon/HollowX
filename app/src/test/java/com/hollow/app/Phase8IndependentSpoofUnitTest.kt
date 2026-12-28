package com.hollow.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.hook.HollowNativeBridge
import com.hollow.app.isolation.feature.dashboard.HollowChangelogCatalog
import com.hollow.app.isolation.util.ChangelogIconKind
import com.hollow.app.isolation.util.GithubReleaseUpdater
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

    @Test
    fun dynamicChangelog_parsesGithubReleaseMarkdownIntoCleanHighlights() {
        val sampleMarkdown = """
            ## HollowX v2.6.0 — Obsidian Core

            ### What's New in v2.6.0
            - **Monochrome AMOLED & Darker Carbon Theme:** Pure `#000000` AMOLED canvas and crisp surfaces
            - **Deep Identity Spoofing Consistency:** Consistent [Build](https://example.com) & IMEI hooks
            - **Region & VPN Sync:** Align carrier, timezone, and GPS with your active VPN exit country
            - Standalone improvements to stability without a colon

            ### Requirements
            - Android 7.0+

            ### Verification (SHA-256)
            ```
            9ddde4545f987f7ed2ec6c457e7ab6bf523bfce74077eeb6a681135d7fb37f42  HollowX.apk
            ```
            **Full Changelog**: https://github.com/irexanon/HollowX/compare/v2.5.0...v2.6.0
        """.trimIndent()

        val highlights = GithubReleaseUpdater.parseChangelogHighlights(sampleMarkdown)
        assertEquals(4, highlights.size)
        assertEquals("Monochrome AMOLED & Darker Carbon Theme", highlights[0].title)
        assertEquals("Pure #000000 AMOLED canvas and crisp surfaces", highlights[0].summary)
        assertEquals(ChangelogIconKind.SHIELD, highlights[0].iconKind)

        assertEquals("Deep Identity Spoofing Consistency", highlights[1].title)
        assertEquals("Consistent Build & IMEI hooks", highlights[1].summary)
        assertEquals(ChangelogIconKind.IDENTITY, highlights[1].iconKind)

        assertEquals("Region & VPN Sync", highlights[2].title)
        assertEquals(ChangelogIconKind.REGION, highlights[2].iconKind)

        assertEquals("Standalone improvements to stability without a colon", highlights[3].summary)
    }

    @Test
    fun dynamicChangelog_selectsMatchingVersionOrFallsBackToLatestAndCaches() {
        val payload = """
            [
              {
                "tag_name": "v2.6.0",
                "name": "HollowX v2.6.0 — Obsidian Core",
                "draft": true,
                "prerelease": false,
                "published_at": "2026-12-28T01:00:00Z",
                "body": "- **Draft Item:** Should be skipped"
              },
              {
                "tag_name": "v2.5.0",
                "name": "HollowX v2.5.0 — Obsidian Core",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-27T01:00:00Z",
                "body": "- **VPN Exit Routing:** Updated xray routing"
              },
              {
                "tag_name": "v2.3.0",
                "name": "HollowX v2.3.0 — Phantom Core",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-20T01:00:00Z",
                "body": "- **Independent Identity:** Split phone model and device IDs"
              }
            ]
        """.trimIndent()

        val matched = GithubReleaseUpdater.parseReleaseChangelogFromArray(payload, localVersion = "2.3.0")
        assertNotNull(matched)
        assertEquals("v2.3.0", matched!!.versionTag)
        assertEquals("Phantom Core", matched.releaseTitle)
        assertEquals("2026-12-20", matched.publishedAt)
        assertEquals("Independent Identity", matched.highlights.first().title)

        val latestFallback = GithubReleaseUpdater.parseReleaseChangelogFromArray(payload, localVersion = "9.9.9")
        assertNotNull(latestFallback)
        assertEquals("v2.5.0", latestFallback!!.versionTag)
        assertEquals("VPN Exit Routing", latestFallback.highlights.first().title)

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        GithubReleaseUpdater.saveCachedChangelog(ctx, matched, localVersion = "2.3.0")
        val loaded = GithubReleaseUpdater.loadCachedOrDefaultChangelog(ctx, HollowChangelogCatalog.defaultHighlights, localVersion = "2.3.0")
        assertTrue(loaded.isFromGithub)
        assertEquals("Independent Identity", loaded.highlights.first().title)

        val upgradedFallback = GithubReleaseUpdater.loadCachedOrDefaultChangelog(ctx, HollowChangelogCatalog.defaultHighlights, localVersion = "2.4.0")
        assertFalse(upgradedFallback.isFromGithub)
        assertEquals(HollowChangelogCatalog.defaultHighlights.size, upgradedFallback.highlights.size)
    }
}
