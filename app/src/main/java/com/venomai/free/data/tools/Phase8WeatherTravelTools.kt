package com.venomai.free.data.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.venomai.free.data.storage.VenomLocalDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume

/**
 * Phase 8: Weather & AQI (Open-Meteo Free API), Nearby Places (Maps Deep Link),
 * Parking Spot Saver (SQLite + GPS), and Voice Translator helper.
 * 100% real Android SDK + Open-Meteo HTTPS APIs, zero paid API keys required.
 */
object Phase8WeatherTravelTools {

    @SuppressLint("MissingPermission")
    suspend fun getLastKnownLocation(context: Context): Pair<Double, Double>? {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        val fused = runCatching {
            suspendCancellableCoroutine<Location?> { cont ->
                LocationServices.getFusedLocationProviderClient(context)
                    .lastLocation
                    .addOnSuccessListener { loc -> cont.resume(loc) }
                    .addOnFailureListener { cont.resume(null) }
            }
        }.getOrNull()

        if (fused != null) return fused.latitude to fused.longitude

        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val gps = if (hasFine) lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null
            val net = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val best = gps ?: net
            best?.let { it.latitude to it.longitude }
        }.getOrNull()
    }

    // ─── 1. LIVE WEATHER & AQI (OPEN-METEO FREE) ──────────────────────────────────

    suspend fun getWeatherAndAqi(context: Context, cityQuery: String = ""): JSONObject = withContext(Dispatchers.IO) {
        runCatching {
            var lat: Double? = null
            var lon: Double? = null
            var resolvedPlace = cityQuery.trim()

            if (resolvedPlace.isNotBlank()) {
                val encoded = URLEncoder.encode(resolvedPlace, "UTF-8")
                val geoJson = httpGetJson("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json")
                val results = geoJson?.optJSONArray("results")
                if (results != null && results.length() > 0) {
                    val first = results.getJSONObject(0)
                    lat = first.optDouble("latitude")
                    lon = first.optDouble("longitude")
                    val name = first.optString("name", resolvedPlace)
                    val country = first.optString("country", "")
                    resolvedPlace = if (country.isNotBlank()) "$name, $country" else name
                }
            }

            if (lat == null || lon == null) {
                val loc = getLastKnownLocation(context)
                if (loc != null) {
                    lat = loc.first
                    lon = loc.second
                    if (resolvedPlace.isBlank()) resolvedPlace = "Current GPS Location"
                }
            }

            if (lat == null || lon == null) {
                return@withContext JSONObject()
                    .put("status", "location_required")
                    .put("message", "Please specify a city name or grant Location permission so I can check live weather and AQI.")
            }

            val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,weather_code&timezone=auto"
            val aqiUrl = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi,pm2_5,pm10&timezone=auto"

            val weatherJson = httpGetJson(weatherUrl)
            val aqiJson = httpGetJson(aqiUrl)

            val current = weatherJson?.optJSONObject("current")
            val aqiCurrent = aqiJson?.optJSONObject("current")

            val tempC = current?.optDouble("temperature_2m", Double.NaN) ?: Double.NaN
            val feelsC = current?.optDouble("apparent_temperature", Double.NaN) ?: Double.NaN
            val humidity = current?.optInt("relative_humidity_2m", -1) ?: -1
            val windKmh = current?.optDouble("wind_speed_10m", Double.NaN) ?: Double.NaN
            val code = current?.optInt("weather_code", -1) ?: -1
            val usAqi = aqiCurrent?.optInt("us_aqi", -1) ?: -1
            val pm25 = aqiCurrent?.optDouble("pm2_5", Double.NaN) ?: Double.NaN

            val condition = describeWmoCode(code)
            JSONObject()
                .put("status", "success")
                .put("place", resolvedPlace)
                .put("temperature_c", if (tempC.isNaN()) null else tempC)
                .put("feels_like_c", if (feelsC.isNaN()) null else feelsC)
                .put("humidity_percent", if (humidity < 0) null else humidity)
                .put("wind_kmh", if (windKmh.isNaN()) null else windKmh)
                .put("condition", condition)
                .put("us_aqi", if (usAqi < 0) null else usAqi)
                .put("pm2_5", if (pm25.isNaN()) null else pm25)
                .put(
                    "message",
                    "Weather in $resolvedPlace: ${if (!tempC.isNaN()) "${tempC}°C" else "N/A"} ($condition), Humidity ${if (humidity >= 0) "$humidity%" else "N/A"}, AQI ${if (usAqi >= 0) "$usAqi" else "N/A"}."
                )
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Weather lookup failed: ${e.message}")
        }
    }

    private fun httpGetJson(urlString: String): JSONObject? {
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }
            try {
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    JSONObject(body)
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun describeWmoCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2, 3 -> "Partly cloudy"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Light drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snowfall"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Current conditions"
    }

    // ─── 2. NEARBY PLACES (GOOGLE MAPS DEEP LINK) ─────────────────────────────────

    suspend fun findNearbyPlaces(context: Context, query: String): JSONObject {
        return runCatching {
            val cleanQuery = query.trim().ifBlank { "restaurants" }
            val loc = getLastKnownLocation(context)
            val encoded = Uri.encode(cleanQuery)
            val uri = if (loc != null) {
                Uri.parse("geo:${loc.first},${loc.second}?q=$encoded")
            } else {
                Uri.parse("geo:0,0?q=$encoded")
            }
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            when (
                BalSafeLauncher.launchActivity(
                    context = context,
                    intent = intent,
                    fallbackTitle = "Nearby Search: $cleanQuery",
                    fallbackBody = "Tap to open Maps and view results for '$cleanQuery'."
                )
            ) {
                BalLaunchResult.LAUNCHED -> JSONObject()
                    .put("status", "success")
                    .put("query", cleanQuery)
                    .put("message", "Opened Maps to search for '$cleanQuery' nearby.")
                BalLaunchResult.NOTIFICATION_FALLBACK -> JSONObject()
                    .put("status", "notification_sent")
                    .put("query", cleanQuery)
                    .put("message", "Android blocked background launch. Tap the notification to open Maps for '$cleanQuery'.")
                else -> JSONObject()
                    .put("status", "error")
                    .put("message", "No compatible Maps app found to search '$cleanQuery'.")
            }
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not open Maps: ${e.message}")
        }
    }

    // ─── 3. PARKING SPOT SAVER (GPS + SQLite) ─────────────────────────────────────

    suspend fun saveParkingSpot(context: Context, label: String = "Parked Vehicle", note: String = ""): JSONObject {
        return runCatching {
            val loc = getLastKnownLocation(context)
                ?: return JSONObject()
                    .put("status", "location_required")
                    .put("message", "Please grant Location permission so I can save your exact parking GPS coordinates.")
            VenomLocalDatabase.getInstance(context).saveParkingSpot(loc.first, loc.second, label, note)
            JSONObject()
                .put("status", "success")
                .put("latitude", loc.first)
                .put("longitude", loc.second)
                .put("label", label.ifBlank { "Parked Vehicle" })
                .put("note", note)
                .put("maps_url", "https://maps.google.com/?q=${loc.first},${loc.second}")
                .put("message", "Parking spot saved at (${String.format("%.5f", loc.first)}, ${String.format("%.5f", loc.second)}).")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to save parking spot: ${e.message}")
        }
    }

    fun navigateToSavedParkingSpot(context: Context, openMaps: Boolean = true): JSONObject {
        return runCatching {
            val spot = VenomLocalDatabase.getInstance(context).getLatestParkingSpot()
                ?: return JSONObject()
                    .put("status", "none_found")
                    .put("message", "No saved parking spot found yet.")
            val lat = spot.optDouble("latitude")
            val lon = spot.optDouble("longitude")
            var mapsStatus = "not_opened"
            if (openMaps) {
                val uri = Uri.parse("google.navigation:q=$lat,$lon&mode=w")
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val primaryResult = BalSafeLauncher.launchActivity(
                    context = context,
                    intent = intent,
                    fallbackTitle = "Navigate to Parking Spot",
                    fallbackBody = "Tap for walking directions to ${spot.optString("label")}."
                )
                mapsStatus = when (primaryResult) {
                    BalLaunchResult.LAUNCHED -> "opened_navigation"
                    BalLaunchResult.NOTIFICATION_FALLBACK -> "notification_sent"
                    BalLaunchResult.NOT_FOUND, BalLaunchResult.FAILED -> {
                        val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$lat,$lon")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        when (
                            BalSafeLauncher.launchActivity(
                                context = context,
                                intent = fallback,
                                fallbackTitle = "Navigate to Parking Spot",
                                fallbackBody = "Tap to open ${spot.optString("label")} in Maps."
                            )
                        ) {
                            BalLaunchResult.LAUNCHED -> "opened_browser_maps"
                            BalLaunchResult.NOTIFICATION_FALLBACK -> "notification_sent"
                            else -> "maps_unavailable"
                        }
                    }
                }
            }
            val msg = when (mapsStatus) {
                "notification_sent" -> "Found your saved parking spot (${spot.optString("label")}). Tap the notification for walking directions."
                "maps_unavailable" -> "Found your saved parking spot (${spot.optString("label")}), but no Maps app could be opened."
                else -> "Found your saved parking spot (${spot.optString("label")}). Walking directions opened in Maps."
            }
            spot.put("status", if (mapsStatus == "notification_sent") "notification_sent" else "success")
                .put("maps_status", mapsStatus)
                .put("maps_url", "https://maps.google.com/?q=$lat,$lon")
                .put("message", msg)
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Failed to load parking spot: ${e.message}")
        }
    }

    // ─── 4. REAL-TIME VOICE TRANSLATOR HELPER ─────────────────────────────────────

    fun prepareTranslationContext(text: String, targetLanguage: String, sourceLanguage: String = "auto"): JSONObject {
        return JSONObject()
            .put("status", "ready")
            .put("source_language", sourceLanguage.ifBlank { "auto" })
            .put("target_language", targetLanguage.ifBlank { "English" })
            .put("source_text", text)
            .put(
                "instruction",
                "Translate '$text' naturally into ${targetLanguage.ifBlank { "English" }} and speak the translation clearly to the user."
            )
    }
}
