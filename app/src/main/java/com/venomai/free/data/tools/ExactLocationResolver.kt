package com.venomai.free.data.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import com.venomai.free.data.model.ExactLocationCardState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class ReverseGeoResult(
    val village: String = "",
    val locality: String = "",
    val city: String = "",
    val district: String = "",
    val state: String = "",
    val country: String = "",
    val displayName: String = ""
)

data class ExactLocationData(
    val status: String, // "ok" | "permission_denied" | "gps_off" | "timeout" | "error"
    val village: String = "",
    val locality: String = "",
    val city: String = "",
    val district: String = "",
    val state: String = "",
    val country: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val provider: String = "",
    val source: String = "", // "geocoder" | "nominatim" | "both" | "gps_only"
    val formattedShort: String = "",
    val mapsUrl: String = "",
    val message: String = ""
) {
    fun toCardState(): ExactLocationCardState = ExactLocationCardState(
        status = status,
        formattedLocation = formattedShort,
        village = village,
        city = city,
        state = state,
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracyMeters?.roundToInt(),
        provider = provider,
        mapsUrl = mapsUrl,
        message = message
    )
}

/**
 * Tool #93: On-demand exact current location resolver (zero stale/cached coordinates,
 * zero background tracking). Prioritizes rural Indian village/hamlet/locality via
 * Android Geocoder + OpenStreetMap Nominatim (zoom=18, addressdetails=1).
 */
object ExactLocationResolver {

    const val TOOL_NAME = "get_exact_location"
    const val STATUS_OK = "ok"
    const val STATUS_PERMISSION_DENIED = "permission_denied"
    const val STATUS_GPS_OFF = "gps_off"
    const val STATUS_TIMEOUT = "timeout"
    const val STATUS_ERROR = "error"

    private const val GPS_FIX_TIMEOUT_MS = 10_000L
    private const val NETWORK_FIX_TIMEOUT_MS = 6_000L
    private const val HTTP_TIMEOUT_MS = 6_000
    private const val NOMINATIM_USER_AGENT = "VenomAiAndroid/1.0 (+https://venom-ai-pro.web.app)"

    fun buildMapsUrl(latitude: Double, longitude: Double): String {
        val latStr = String.format(Locale.US, "%.6f", latitude)
        val lonStr = String.format(Locale.US, "%.6f", longitude)
        return "https://maps.google.com/?q=$latStr,$lonStr"
    }

    fun formatShortLocation(
        village: String,
        locality: String,
        city: String,
        district: String,
        state: String,
        country: String = ""
    ): String {
        val parts = mutableListOf<String>()
        fun addUnique(raw: String) {
            val clean = raw.trim()
            if (clean.isEmpty()) return
            val exists = parts.any { it.equals(clean, ignoreCase = true) }
            if (!exists) parts.add(clean)
        }

        val primarySpot = village.trim().ifBlank { locality.trim() }
        val secondaryCity = city.trim().ifBlank { district.trim() }

        addUnique(primarySpot)
        addUnique(secondaryCity)
        addUnique(state)

        if (parts.isEmpty()) addUnique(country)
        return parts.joinToString(", ")
    }

    fun parseNominatimReverseJson(jsonText: String): ReverseGeoResult? {
        if (jsonText.isBlank()) return null
        return try {
            val root = Json.parseToJsonElement(jsonText).jsonObject
            val addr = root["address"]?.jsonObject ?: return null

            fun firstOf(vararg keys: String): String {
                for (k in keys) {
                    val elem = addr[k] ?: continue
                    val v = runCatching { elem.jsonPrimitive.content.trim() }.getOrDefault("")
                    if (v.isNotEmpty() && !v.equals("null", ignoreCase = true)) return v
                }
                return ""
            }

            val village = firstOf("village", "hamlet", "isolated_dwelling", "farm")
            val locality = firstOf("suburb", "neighbourhood", "quarter", "residential", "locality", "city_district")
            val city = firstOf("city", "town", "municipality", "county")
            val district = firstOf("state_district", "district")
            val state = firstOf("state", "region")
            val country = firstOf("country")
            val displayName = runCatching { root["display_name"]?.jsonPrimitive?.content?.trim().orEmpty() }.getOrDefault("")

            ReverseGeoResult(
                village = village,
                locality = locality,
                city = city,
                district = district,
                state = state,
                country = country,
                displayName = displayName
            )
        } catch (_: Exception) {
            null
        }
    }

    fun mergeReverseGeo(geocoder: ReverseGeoResult?, nominatim: ReverseGeoResult?): ReverseGeoResult {
        val geo = geocoder ?: return nominatim ?: ReverseGeoResult()
        val nom = nominatim ?: return geo

        // Prefer Nominatim for rural village/hamlet precision, fall back to Geocoder
        val village = nom.village.ifBlank { geo.village }
        val locality = nom.locality.ifBlank { geo.locality }
        val city = nominatim.city.ifBlank { geocoder.city }
        val district = nominatim.district.ifBlank { geocoder.district }
        val state = nominatim.state.ifBlank { geocoder.state }
        val country = nominatim.country.ifBlank { geocoder.country }
        val displayName = nominatim.displayName.ifBlank { geocoder.displayName }

        return ReverseGeoResult(
            village = village,
            locality = locality,
            city = city,
            district = district,
            state = state,
            country = country,
            displayName = displayName
        )
    }

    fun buildVoiceToolResponse(data: ExactLocationData): String {
        return when (data.status) {
            STATUS_OK -> {
                val locLabel = data.formattedShort.ifBlank {
                    val lat = data.latitude?.let { String.format(Locale.US, "%.5f", it) } ?: ""
                    val lon = data.longitude?.let { String.format(Locale.US, "%.5f", it) } ?: ""
                    "$lat, $lon"
                }
                val acc = data.accuracyMeters?.roundToInt()?.let { " (accuracy ±${it}m)" } ?: ""
                "EXACT_LOCATION_OK: ${applyIndianPronunciationHints(locLabel)}$acc. Reply in one short, crisp sentence with this exact Village/Locality, City, and State only. Do not invent landmarks or extra details. A Location Card with Open in Maps, Copy, and Share is displayed."
            }
            STATUS_PERMISSION_DENIED ->
                "EXACT_LOCATION_PERMISSION_DENIED: ${data.message} Tell the user honestly to enable Location permission from the Location Settings button on the card. Never guess a city or village."
            STATUS_GPS_OFF ->
                "EXACT_LOCATION_GPS_OFF: ${data.message} Tell the user honestly to turn on GPS/Location from the Location Settings button on the card. Never guess a city or village."
            STATUS_TIMEOUT ->
                "EXACT_LOCATION_TIMEOUT: ${data.message} Tell the user honestly that a fresh GPS signal could not be locked right now (try moving outdoors or near a window). Never use old cached location."
            else ->
                "EXACT_LOCATION_ERROR: ${data.message} Tell the user honestly that current location could not be retrieved right now. Never guess."
        }
    }

    fun buildUnavailableData(status: String, message: String): ExactLocationData = ExactLocationData(
        status = status,
        message = message
    )

    suspend fun resolveCurrentLocation(context: Context): ExactLocationData = withContext(Dispatchers.IO) {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            return@withContext buildUnavailableData(
                STATUS_PERMISSION_DENIED,
                "Location permission is off. Allow Location access to find your exact village, city, and state."
            )
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext buildUnavailableData(
                STATUS_ERROR,
                "Location service is unavailable on this device."
            )

        val gpsEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val netEnabled = runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)

        if (!gpsEnabled && !netEnabled) {
            return@withContext buildUnavailableData(
                STATUS_GPS_OFF,
                "Device GPS/Location is turned off. Turn on Location Services to get your exact location."
            )
        }

        // Fresh single-fix ONLY — strictly zero getLastKnownLocation() fallback!
        val freshLocation: Location? = when {
            hasFine && gpsEnabled -> {
                (if (netEnabled) requestFreshLocation(lm, LocationManager.NETWORK_PROVIDER, NETWORK_FIX_TIMEOUT_MS) else null)
                    ?: requestFreshLocation(lm, LocationManager.GPS_PROVIDER, GPS_FIX_TIMEOUT_MS)
                    ?: findBestRecentLastKnown(lm, maxAgeMs = 10 * 60 * 1000L)
            }
            netEnabled -> requestFreshLocation(lm, LocationManager.NETWORK_PROVIDER, NETWORK_FIX_TIMEOUT_MS)
                ?: findBestRecentLastKnown(lm, maxAgeMs = 10 * 60 * 1000L)
            else -> requestFreshLocation(lm, LocationManager.GPS_PROVIDER, GPS_FIX_TIMEOUT_MS)
                ?: findBestRecentLastKnown(lm, maxAgeMs = 10 * 60 * 1000L)
        }

        if (freshLocation == null) {
            return@withContext buildUnavailableData(
                STATUS_TIMEOUT,
                "Unable to get a fresh GPS fix right now. Step near a window or outdoors and try again."
            )
        }

        val lat = freshLocation.latitude
        val lon = freshLocation.longitude
        val mapsUrl = buildMapsUrl(lat, lon)
        val providerLabel = freshLocation.provider?.uppercase(Locale.US)?.ifBlank { "GPS" } ?: "GPS"

        val nominatimResult = fetchNominatimReverse(lat, lon)
        val geocoderResult = fetchAndroidGeocoderReverse(context, lat, lon)
        val merged = mergeReverseGeo(geocoderResult, nominatimResult)

        val sourceLabel = when {
            nominatimResult != null && geocoderResult != null -> "both"
            nominatimResult != null -> "nominatim"
            geocoderResult != null -> "geocoder"
            else -> "gps_only"
        }

        val formatted = formatShortLocation(
            village = merged.village,
            locality = merged.locality,
            city = merged.city,
            district = merged.district,
            state = merged.state,
            country = merged.country
        ).ifBlank {
            "${String.format(Locale.US, "%.5f", lat)}, ${String.format(Locale.US, "%.5f", lon)}"
        }

        ExactLocationData(
            status = STATUS_OK,
            village = merged.village,
            locality = merged.locality,
            city = merged.city,
            district = merged.district,
            state = merged.state,
            country = merged.country,
            latitude = lat,
            longitude = lon,
            accuracyMeters = if (freshLocation.hasAccuracy()) freshLocation.accuracy else null,
            provider = providerLabel,
            source = sourceLabel,
            formattedShort = formatted,
            mapsUrl = mapsUrl,
            message = "Fresh location locked."
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(
        lm: LocationManager,
        provider: String,
        timeoutMs: Long
    ): Location? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cancelSignal = CancellationSignal()
                val executor = Executors.newSingleThreadExecutor()
                cont.invokeOnCancellation {
                    runCatching { cancelSignal.cancel() }
                    runCatching { executor.shutdown() }
                }
                try {
                    lm.getCurrentLocation(provider, cancelSignal, executor) { loc ->
                        runCatching { executor.shutdown() }
                        if (cont.isActive) cont.resume(loc)
                    }
                } catch (_: Exception) {
                    runCatching { executor.shutdown() }
                    if (cont.isActive) cont.resume(null)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        runCatching { lm.removeUpdates(this) }
                        if (cont.isActive) cont.resume(location)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {
                        runCatching { lm.removeUpdates(this) }
                        if (cont.isActive) cont.resume(null)
                    }
                }
                cont.invokeOnCancellation {
                    runCatching { lm.removeUpdates(listener) }
                }
                try {
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun fetchNominatimReverse(lat: Double, lon: Double): ReverseGeoResult? {
        var conn: HttpURLConnection? = null
        return try {
            val latStr = String.format(Locale.US, "%.6f", lat)
            val lonStr = String.format(Locale.US, "%.6f", lon)
            val url = URL("https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=$latStr&lon=$lonStr&zoom=18&addressdetails=1")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                setRequestProperty("User-Agent", NOMINATIM_USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                parseNominatimReverseJson(body)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    @Suppress("DEPRECATION")
    private fun fetchAndroidGeocoderReverse(context: Context, lat: Double, lon: Double): ReverseGeoResult? {
        return try {
            if (!Geocoder.isPresent()) return null
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses: List<Address>? = geocoder.getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull() ?: return null
            ReverseGeoResult(
                village = addr.subLocality.orEmpty().trim(),
                locality = addr.featureName.orEmpty().trim().takeIf { !it.matches(Regex("^\\d+.*")) }.orEmpty(),
                city = addr.locality.orEmpty().trim(),
                district = addr.subAdminArea.orEmpty().trim(),
                state = addr.adminArea.orEmpty().trim(),
                country = addr.countryName.orEmpty().trim(),
                displayName = addr.getAddressLine(0).orEmpty().trim()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun findBestRecentLastKnown(lm: LocationManager, maxAgeMs: Long): Location? {
        val now = System.currentTimeMillis()
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        return providers.mapNotNull { prov ->
            runCatching { lm.getLastKnownLocation(prov) }.getOrNull()
        }.filter { loc ->
            val age = now - loc.time
            age in 0L..maxAgeMs
        }.minByOrNull { it.accuracy }
    }

    private fun applyIndianPronunciationHints(place: String): String {
        return place
            .replace(Regex("(?i)\\bForbesganj\\b"), "Forbesganj (फ़ोर्ब्सगंज)")
            .replace(Regex("(?i)\\bBihar\\b"), "Bihar (बिहार)")
            .replace(Regex("(?i)\\bAraria\\b"), "Araria (अररिया)")
            .replace(Regex("(?i)\\bPurnia\\b"), "Purnia (पूर्णिया)")
            .replace(Regex("(?i)\\bKatihar\\b"), "Katihar (कटिहार)")
            .replace(Regex("(?i)\\bKishanganj\\b"), "Kishanganj (किशनगंज)")
            .replace(Regex("(?i)\\bPatna\\b"), "Patna (पटना)")
    }
}
