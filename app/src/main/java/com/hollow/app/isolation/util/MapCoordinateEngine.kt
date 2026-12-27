package com.hollow.app.isolation.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Zero-API-key multi-source Web Mercator slippy map engine with automatic
 * WGS-84 <-> GCJ-02 datum conversion (for AMap tiles) and Nominatim POI search.
 */
object MapCoordinateEngine {

    enum class TileProvider(val label: String, val usesGcj02: Boolean) {
        OSM("OpenStreetMap", false),
        CARTO_VOYAGER("Carto Voyager", false),
        AMAP("AMap (GCJ-02)", true)
    }

    data class GeoSearchResult(
        val displayName: String,
        val latitude: Double,
        val longitude: Double
    )

    data class TileCoord(val x: Int, val y: Int, val z: Int)

    private const val EARTH_A = 6378245.0
    private const val EARTH_EE = 0.00669342162296594323

    private val tileCache = object : LruCache<String, Bitmap>(64) {}

    fun isOutOfChinaMainland(lat: Double, lon: Double): Boolean {
        return lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271
    }

    /**
     * Converts standard GPS WGS-84 coordinates into GCJ-02 (Mars datum) for AMap tiles.
     */
    fun wgs84ToGcj02(lat: Double, lon: Double): Pair<Double, Double> {
        if (isOutOfChinaMainland(lat, lon)) return lat to lon
        val dLat = transformLat(lon - 105.0, lat - 35.0)
        val dLon = transformLon(lon - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1.0 - EARTH_EE * magic * magic
        val sqrtMagic = sqrt(magic)
        val mgLat = lat + (dLat * 180.0) / ((EARTH_A * (1.0 - EARTH_EE)) / (magic * sqrtMagic) * PI)
        val mgLon = lon + (dLon * 180.0) / (EARTH_A / sqrtMagic * cos(radLat) * PI)
        return mgLat to mgLon
    }

    /**
     * Converts GCJ-02 (AMap display datum) back to true WGS-84 GPS coordinates via iterative refinement.
     */
    fun gcj02ToWgs84(gcjLat: Double, gcjLon: Double): Pair<Double, Double> {
        if (isOutOfChinaMainland(gcjLat, gcjLon)) return gcjLat to gcjLon
        var wLat = gcjLat
        var wLon = gcjLon
        repeat(4) {
            val (mLat, mLon) = wgs84ToGcj02(wLat, wLon)
            val dLat = mLat - gcjLat
            val dLon = mLon - gcjLon
            wLat -= dLat
            wLon -= dLon
            if (abs(dLat) < 1e-7 && abs(dLon) < 1e-7) return wLat to wLon
        }
        return wLat to wLon
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLon(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }

    fun latLonToFractionalTile(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val n = 2.0.pow(zoom)
        val x = (lon + 180.0) / 360.0 * n
        val latRad = Math.toRadians(clampedLat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
        return x to y
    }

    fun fractionalTileToLatLon(x: Double, y: Double, zoom: Int): Pair<Double, Double> {
        val n = 2.0.pow(zoom)
        val lon = ((x / n) * 360.0 - 180.0).coerceIn(-180.0, 180.0)
        val latRad = atan(sinh(PI * (1.0 - 2.0 * y / n)))
        val lat = Math.toDegrees(latRad).coerceIn(-85.0511, 85.0511)
        return lat to lon
    }

    fun buildTileUrl(provider: TileProvider, zoom: Int, x: Int, y: Int): String {
        val n = 1 shl zoom
        val wrappedX = ((x % n) + n) % n
        val clampedY = y.coerceIn(0, n - 1)
        return when (provider) {
            TileProvider.OSM -> "https://tile.openstreetmap.org/$zoom/$wrappedX/$clampedY.png"
            TileProvider.CARTO_VOYAGER -> "https://basemaps.cartocdn.com/rastertiles/voyager/$zoom/$wrappedX/$clampedY.png"
            TileProvider.AMAP -> "https://webrd02.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=$wrappedX&y=$clampedY&z=$zoom"
        }
    }

    suspend fun fetchTileBitmap(provider: TileProvider, zoom: Int, x: Int, y: Int): Bitmap? = withContext(Dispatchers.IO) {
        val n = 1 shl zoom
        if (y < 0 || y >= n) return@withContext null
        val wrappedX = ((x % n) + n) % n
        val key = "${provider.name}:$zoom:$wrappedX:$y"
        tileCache.get(key)?.let { return@withContext it }

        try {
            val conn = (URL(buildTileUrl(provider, zoom, wrappedX, y)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Hollow-MapPicker/2.4 (Android)")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    if (bmp != null) {
                        tileCache.put(key, bmp)
                    }
                    bmp
                } else null
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun parseNominatimJson(raw: String): List<GeoSearchResult> {
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<GeoSearchResult>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("display_name", "").trim()
                val lat = obj.optString("lat", "").toDoubleOrNull() ?: continue
                val lon = obj.optString("lon", "").toDoubleOrNull() ?: continue
                if (name.isNotBlank()) {
                    out.add(GeoSearchResult(name, lat, lon))
                }
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun searchLocations(query: String): List<GeoSearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?format=json&limit=6&q=$encoded")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Hollow-MapPicker/2.4 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val raw = conn.inputStream.bufferedReader().use { it.readText() }
                    parseNominatimJson(raw)
                } else emptyList()
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
