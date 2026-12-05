package com.example.automations.util

import android.content.Context
import android.location.Geocoder
import android.util.Log
import com.example.automations.domain.model.LocationSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.UnknownHostException

/**
 * Utility helper for searching geographic locations and addresses using verified,
 * free geocoding services (Photon by Komoot, backed by OpenStreetMap data) with
 * graceful offline / platform Geocoder fallback.
 *
 * Requires no API keys and no paid cloud billing accounts.
 */
object LocationSearchHelper {

    private const val TAG = "LocationSearchHelper"
    private const val USER_AGENT = "AutomationsAndroidApp/1.0 (offline-first-geofence)"
    private const val TIMEOUT_MS = 6000

    /**
     * Checks whether an active internet connection is available.
     */
    fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val activeNet = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNet) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Searches places matching [query] with optional geographical biasing around [biasLat], [biasLng].
     */
    suspend fun searchLocations(
        query: String,
        biasLat: Double? = null,
        biasLng: Double? = null,
        context: Context? = null,
        limit: Int = 5
    ): List<LocationSearchResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@withContext emptyList()

        if (context != null && !isNetworkAvailable(context)) {
            throw UnknownHostException("No internet connection. Please check your network.")
        }

        var networkError: Exception? = null

        // 1. Primary: Photon (OSM-based, high performance, no API key required)
        try {
            val encodedQuery = URLEncoder.encode(cleanQuery, "UTF-8")
            val urlBuilder = StringBuilder("https://photon.komoot.io/api/?q=$encodedQuery&limit=$limit")
            if (biasLat != null && biasLng != null) {
                urlBuilder.append("&lat=").append(String.format(Locale.US, "%.5f", biasLat))
                urlBuilder.append("&lon=").append(String.format(Locale.US, "%.5f", biasLng))
            }

            val url = URL(urlBuilder.toString())
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }

            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                val jsonText = connection.inputStream.bufferedReader().use { it.readText() }
                val results = parsePhotonJson(jsonText)
                if (results.isNotEmpty()) {
                    return@withContext results
                }
            } else {
                Log.w(TAG, "Photon returned HTTP status $responseCode")
                networkError = IOException("Search service returned status $responseCode")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Photon network lookup failed: ${e.message}")
            networkError = e
        }

        // 2. Secondary: Fallback to Android platform Geocoder if available
        if (context != null && Geocoder.isPresent()) {
            try {
                val geocoder = Geocoder(context, Locale.getDefault())
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocationName(cleanQuery, limit) ?: emptyList()
                if (addresses.isNotEmpty()) {
                    return@withContext addresses.map { addr ->
                        val title = addr.featureName
                            ?: addr.thoroughfare
                            ?: addr.locality
                            ?: cleanQuery

                        val parts = listOfNotNull(
                            addr.subLocality,
                            addr.locality,
                            addr.adminArea,
                            addr.countryName
                        ).filter { it != title }.distinct()

                        LocationSearchResult(
                            title = title,
                            subtitle = parts.joinToString(", "),
                            latitude = addr.latitude,
                            longitude = addr.longitude
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Android Geocoder fallback failed: ${e.message}")
            }
        }

        if (networkError != null) {
            throw networkError
        }

        emptyList()
    }

    /**
     * Parses a Photon GeoJSON response string into a list of [LocationSearchResult].
     */
    fun parsePhotonJson(jsonString: String): List<LocationSearchResult> {
        val results = mutableListOf<LocationSearchResult>()
        try {
            val root = JSONObject(jsonString)
            val features = root.optJSONArray("features") ?: return emptyList()

            for (i in 0 until features.length()) {
                val feature = features.optJSONObject(i) ?: continue
                val geometry = feature.optJSONObject("geometry") ?: continue
                val coordinates = geometry.optJSONArray("coordinates") ?: continue
                if (coordinates.length() < 2) continue

                // GeoJSON format specifies [longitude, latitude]
                val lon = coordinates.optDouble(0, Double.NaN)
                val lat = coordinates.optDouble(1, Double.NaN)
                if (lat.isNaN() || lon.isNaN()) continue

                val properties = feature.optJSONObject("properties") ?: JSONObject()
                val name = properties.optString("name", "").trim()
                val street = properties.optString("street", "").trim()
                val housenumber = properties.optString("housenumber", "").trim()
                val locality = properties.optString("locality", "").trim()
                val district = properties.optString("district", "").trim()
                val city = properties.optString("city", "").trim()
                val state = properties.optString("state", "").trim()
                val country = properties.optString("country", "").trim()

                val streetLine = if (housenumber.isNotEmpty() && street.isNotEmpty()) {
                    "$housenumber $street"
                } else {
                    street
                }

                val title = when {
                    name.isNotEmpty() -> name
                    streetLine.isNotEmpty() -> streetLine
                    locality.isNotEmpty() -> locality
                    district.isNotEmpty() -> district
                    city.isNotEmpty() -> city
                    else -> String.format(Locale.US, "%.5f, %.5f", lat, lon)
                }

                val subParts = mutableListOf<String>()
                if (streetLine.isNotEmpty() && streetLine != title) {
                    subParts.add(streetLine)
                }
                val localArea = when {
                    locality.isNotEmpty() && locality != title -> locality
                    district.isNotEmpty() && district != title -> district
                    else -> null
                }
                if (localArea != null && !subParts.contains(localArea)) {
                    subParts.add(localArea)
                }
                if (city.isNotEmpty() && city != title && !subParts.contains(city)) {
                    subParts.add(city)
                }
                if (state.isNotEmpty() && state != title && !subParts.contains(state)) {
                    subParts.add(state)
                }
                if (country.isNotEmpty() && country != title && !subParts.contains(country)) {
                    subParts.add(country)
                }

                val subtitle = subParts.joinToString(", ")

                results.add(
                    LocationSearchResult(
                        title = title,
                        subtitle = subtitle,
                        latitude = lat,
                        longitude = lon
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse Photon JSON: ${e.message}")
        }
        return results
    }
}
