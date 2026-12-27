package com.hollow.app.isolation.hook

import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import com.hollow.app.isolation.model.GpsMicroDriftEngine
import com.hollow.app.isolation.model.IsolationRuleManager
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Proxy
import java.util.Locale
import java.util.concurrent.Executor
import java.util.function.Consumer

/**
 * Full GPS + GMS Fused Location + GNSS parity hooks backed by a single coherent
 * [GpsMicroDriftEngine] so every location API in the process returns smooth,
 * mutually-consistent, non-mock coordinates with realistic accuracy and altitude.
 */
internal object LocationParityHooks {

    private val driftEngine = GpsMicroDriftEngine()

    private fun resolveSample(rule: IsolationRuleManager.IdentitySpoofRule): GpsMicroDriftEngine.DriftedSample {
        if (!rule.gpsDriftEnabled) {
            return GpsMicroDriftEngine.DriftedSample(
                latitude = rule.spoofLatitude,
                longitude = rule.spoofLongitude,
                altitudeMeters = GpsMicroDriftEngine.BASE_ALTITUDE_METERS,
                accuracyMeters = 4.2f,
                bearingDegrees = 0.0f
            )
        }
        return driftEngine.sample(
            baseLat = rule.spoofLatitude,
            baseLon = rule.spoofLongitude,
            tickIntervalMs = rule.gpsDriftIntervalSec.coerceIn(1, 30) * 1_000L,
            maxRadiusMeters = rule.gpsDriftMeters.coerceIn(1, 40).toDouble()
        )
    }

    private fun buildDriftedLocation(
        provider: String,
        rule: IsolationRuleManager.IdentitySpoofRule
    ): Location {
        val sample = resolveSample(rule)
        return Location(provider).apply {
            latitude = sample.latitude
            longitude = sample.longitude
            altitude = sample.altitudeMeters
            accuracy = sample.accuracyMeters
            bearing = sample.bearingDegrees
            speed = 0.0f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            if (rule.hideMockLocation) {
                clearMockFlag(this)
            }
        }
    }

    private fun patchLocationInPlace(
        location: Location,
        rule: IsolationRuleManager.IdentitySpoofRule
    ): Location {
        val sample = resolveSample(rule)
        location.latitude = sample.latitude
        location.longitude = sample.longitude
        location.altitude = sample.altitudeMeters
        location.accuracy = sample.accuracyMeters
        location.bearing = sample.bearingDegrees
        location.time = System.currentTimeMillis()
        location.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        if (rule.hideMockLocation) {
            clearMockFlag(location)
        }
        return location
    }

    private fun clearMockFlag(location: Location) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                location.isMock = false
            } else {
                XposedHelpers.callMethod(location, "setIsFromMockProvider", false)
            }
        } catch (_: Throwable) {
            try {
                XposedHelpers.callMethod(location, "setIsFromMockProvider", false)
            } catch (_: Throwable) {}
        }
    }

    fun attach(
        lpparam: XC_LoadPackage.LoadPackageParam,
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        auditReporter: (String, String, String, String, String, String) -> Unit
    ) {
        // 1. LocationManager.getLastKnownLocation
        try {
            XposedBridge.hookAllMethods(
                LocationManager::class.java,
                "getLastKnownLocation",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (!rule.spoofLocationEnabled) return
                        val provider = param.args.firstOrNull() as? String ?: LocationManager.GPS_PROVIDER
                        val loc = buildDriftedLocation(provider, rule)
                        param.result = loc
                        val coords = String.format(Locale.US, "%.4f, %.4f", loc.latitude, loc.longitude)
                        auditReporter(currentPkg, "gps_location", "GPS Location Spoofed • $coords", "REDIRECTED", "GPS_MOCK", "")
                    }
                }
            )
        } catch (_: Throwable) {}

        // 2. LocationManager.getCurrentLocation (API 30+ Consumer<Location>)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                XposedBridge.hookAllMethods(
                    LocationManager::class.java,
                    "getCurrentLocation",
                    object : XC_MethodHook() {
                        @Suppress("UNCHECKED_CAST")
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (!rule.spoofLocationEnabled) return
                            val provider = param.args.firstOrNull() as? String ?: LocationManager.GPS_PROVIDER
                            val executor = param.args.firstOrNull { it is Executor } as? Executor
                            val consumer = param.args.lastOrNull() as? Consumer<Location> ?: return
                            val spoofed = buildDriftedLocation(provider, rule)
                            if (executor != null) {
                                executor.execute { consumer.accept(spoofed) }
                            } else {
                                consumer.accept(spoofed)
                            }
                            param.result = null
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        // 3. LocationManager.requestLocationUpdates (rewrite listener callbacks)
        try {
            XposedBridge.hookAllMethods(
                LocationManager::class.java,
                "requestLocationUpdates",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (!rule.spoofLocationEnabled) return
                        for (i in param.args.indices) {
                            val arg = param.args[i]
                            if (arg is LocationListener) {
                                val origListener = arg
                                param.args[i] = object : LocationListener {
                                    override fun onLocationChanged(location: Location) {
                                        val latest = ruleLookup(currentPkg, xSharedPrefs)
                                        val delivered = if (latest != null && latest.spoofLocationEnabled) {
                                            patchLocationInPlace(Location(location), latest)
                                        } else {
                                            location
                                        }
                                        origListener.onLocationChanged(delivered)
                                    }

                                    override fun onLocationChanged(locations: MutableList<Location>) {
                                        val latest = ruleLookup(currentPkg, xSharedPrefs)
                                        if (latest != null && latest.spoofLocationEnabled) {
                                            val patched = locations.map { patchLocationInPlace(Location(it), latest) }
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                origListener.onLocationChanged(patched)
                                            } else {
                                                patched.lastOrNull()?.let { origListener.onLocationChanged(it) }
                                            }
                                        } else {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                origListener.onLocationChanged(locations)
                                            } else {
                                                locations.lastOrNull()?.let { origListener.onLocationChanged(it) }
                                            }
                                        }
                                    }

                                    override fun onProviderEnabled(provider: String) {
                                        origListener.onProviderEnabled(provider)
                                    }

                                    override fun onProviderDisabled(provider: String) {
                                        origListener.onProviderDisabled(provider)
                                    }
                                }
                                // Immediately deliver a fresh drifted fix asynchronously if desired by listener
                                break
                            }
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 4. Location getters (getLatitude, getLongitude, getAltitude, getAccuracy, isFromMockProvider, isMock)
        try {
            XposedBridge.hookAllMethods(
                Location::class.java,
                "getLatitude",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.spoofLocationEnabled) {
                            val sample = resolveSample(rule)
                            param.result = sample.latitude
                        }
                    }
                }
            )
            XposedBridge.hookAllMethods(
                Location::class.java,
                "getLongitude",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.spoofLocationEnabled) {
                            val sample = resolveSample(rule)
                            param.result = sample.longitude
                        }
                    }
                }
            )
            XposedBridge.hookAllMethods(
                Location::class.java,
                "getAltitude",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.spoofLocationEnabled) {
                            val sample = resolveSample(rule)
                            param.result = sample.altitudeMeters
                        }
                    }
                }
            )
            XposedBridge.hookAllMethods(
                Location::class.java,
                "getAccuracy",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.spoofLocationEnabled) {
                            val sample = resolveSample(rule)
                            param.result = sample.accuracyMeters
                        }
                    }
                }
            )
            XposedBridge.hookAllMethods(
                Location::class.java,
                "isFromMockProvider",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                        if (rule.hideMockLocation) {
                            param.result = false
                        }
                    }
                }
            )
            val isMockMethod = XposedHelpers.findMethodExactIfExists(Location::class.java, "isMock")
            if (isMockMethod != null) {
                XposedBridge.hookMethod(
                    isMockMethod,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (rule.hideMockLocation) {
                                param.result = false
                            }
                        }
                    }
                )
            }
        } catch (_: Throwable) {}

        // 5. GnssStatus satellite count realism (avoid 0-satellite anomaly while spoofing)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                XposedBridge.hookAllMethods(
                    GnssStatus::class.java,
                    "getSatelliteCount",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (rule.spoofLocationEnabled) {
                                val orig = param.result as? Int ?: 0
                                if (orig < 6) param.result = 9
                            }
                        }
                    }
                )
                XposedBridge.hookAllMethods(
                    GnssStatus::class.java,
                    "usedInFix",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (rule.spoofLocationEnabled) {
                                val idx = param.args.firstOrNull() as? Int ?: return
                                if (idx in 0..6) param.result = true
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        // 6. GMS Fused Location (LocationResult, LocationAvailability, LocationCallback)
        attachGmsFusedLocationHooks(lpparam, currentPkg, xSharedPrefs, ruleLookup, auditReporter)
    }

    private fun attachGmsFusedLocationHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?,
        ruleLookup: (String, XSharedPreferences?) -> IsolationRuleManager.IdentitySpoofRule?,
        auditReporter: (String, String, String, String, String, String) -> Unit
    ) {
        val cl = lpparam.classLoader ?: return

        // 6a. com.google.android.gms.location.LocationResult
        try {
            val locResultCls = XposedHelpers.findClassIfExists(
                "com.google.android.gms.location.LocationResult",
                cl
            )
            if (locResultCls != null) {
                XposedBridge.hookAllMethods(
                    locResultCls,
                    "getLastLocation",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (!rule.spoofLocationEnabled) return
                            val orig = param.result as? Location
                            val spoofed = if (orig != null) {
                                patchLocationInPlace(Location(orig), rule)
                            } else {
                                buildDriftedLocation("fused", rule)
                            }
                            param.result = spoofed
                            val coords = String.format(Locale.US, "%.4f, %.4f", spoofed.latitude, spoofed.longitude)
                            auditReporter(currentPkg, "gps_location", "GMS Fused Location Spoofed • $coords", "REDIRECTED", "GMS_FUSED", "")
                        }
                    }
                )
                XposedBridge.hookAllMethods(
                    locResultCls,
                    "getLocations",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (!rule.spoofLocationEnabled) return
                            val list = param.result as? List<*>
                            val patched = if (!list.isNullOrEmpty()) {
                                list.mapNotNull { item ->
                                    (item as? Location)?.let { patchLocationInPlace(Location(it), rule) }
                                }
                            } else {
                                listOf(buildDriftedLocation("fused", rule))
                            }
                            param.result = patched
                        }
                    }
                )
            }
        } catch (_: Throwable) {}

        // 6b. com.google.android.gms.location.LocationAvailability
        try {
            val availCls = XposedHelpers.findClassIfExists(
                "com.google.android.gms.location.LocationAvailability",
                cl
            )
            if (availCls != null) {
                XposedBridge.hookAllMethods(
                    availCls,
                    "isLocationAvailable",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                            if (rule.spoofLocationEnabled) {
                                param.result = true
                            }
                        }
                    }
                )
            }
        } catch (_: Throwable) {}

        // 6c. com.google.android.gms.tasks.Task.getResult() returning Location or LocationResult
        try {
            val taskImplCls = XposedHelpers.findClassIfExists("com.google.android.gms.tasks.zzw", cl)
            if (taskImplCls != null) {
                XposedBridge.hookAllMethods(
                    taskImplCls,
                    "getResult",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val res = param.result ?: return
                            if (res is Location) {
                                val rule = ruleLookup(currentPkg, xSharedPrefs) ?: return
                                if (rule.spoofLocationEnabled) {
                                    param.result = patchLocationInPlace(Location(res), rule)
                                }
                            }
                        }
                    }
                )
            }
        } catch (_: Throwable) {}
    }
}
