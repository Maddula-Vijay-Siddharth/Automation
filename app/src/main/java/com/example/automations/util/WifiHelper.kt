package com.example.automations.util

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log

object WifiHelper {
    private const val TAG = "WifiHelper"
    private const val UNKNOWN_SSID = "<unknown ssid>"

    /**
     * Normalizes an SSID string:
     * - Trims surrounding whitespace
     * - Strips surrounding double quotes (e.g. "\"HomeNet\"" -> "HomeNet")
     * - Treats null, blank, "<unknown ssid>", "0x", or literal "null" as null (invalid/unknown SSID)
     */
    fun normalizeSsid(raw: String?): String? {
        if (raw == null) return null
        var s = raw.trim()

        // Strip double quotes if wrapped
        while (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length - 1).trim()
        }

        if (s.isEmpty() || s.isBlank()) return null
        if (s.equals(UNKNOWN_SSID, ignoreCase = true)) return null
        if (s.equals("0x", ignoreCase = true)) return null
        if (s.equals("null", ignoreCase = true)) return null

        return s
    }

    /**
     * Determines whether an actual Wi-Fi SSID matches a configured trigger/condition SSID.
     *
     * Rules:
     * 1. If configuredSsid is null or blank (or normalizes to null), it represents "ANY Wi-Fi".
     *    In this case, any Wi-Fi connection event matches regardless of whether the SSID is known.
     * 2. If configuredSsid is non-empty (normalizes to a valid SSID), actualSsid MUST normalize
     *    to a valid SSID and match configuredSsid (case-insensitive and trimmed).
     * 3. An unknown SSID (<unknown ssid>, null, blank) NEVER matches a configured specific SSID.
     */
    fun isSsidMatch(configuredSsid: String?, actualSsid: String?): Boolean {
        val cleanConfigured = normalizeSsid(configuredSsid)
        if (cleanConfigured == null) {
            // Trigger configured for any Wi-Fi network
            return true
        }

        val cleanActual = normalizeSsid(actualSsid) ?: return false
        return cleanActual.equals(cleanConfigured, ignoreCase = true)
    }

    /**
     * Checks if the device currently has an active Wi-Fi connection.
     */
    fun isWifiConnected(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (e: Exception) {
            Log.w(TAG, "Error checking Wi-Fi connection state", e)
            false
        }
    }

    /**
     * Retrieves the current Wi-Fi SSID if connected and readable.
     * Returns null if not connected, if SSID is unknown (<unknown ssid>), or if permissions prevent reading it.
     */
    fun getCurrentWifiSsid(context: Context): String? {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(network)
            val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

            if (!isWifi) {
                return null
            }

            var ssid: String? = null

            // 1. Android 10+ (API 29+): Obtain WifiInfo from NetworkCapabilities transportInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val wifiInfo = caps.transportInfo as? WifiInfo
                ssid = wifiInfo?.ssid
            }

            // 2. Fallback to WifiManager.connectionInfo
            if (normalizeSsid(ssid) == null) {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val info = wm?.connectionInfo
                ssid = info?.ssid
            }

            normalizeSsid(ssid)
        } catch (e: Exception) {
            Log.w(TAG, "Error getting current Wi-Fi SSID", e)
            null
        }
    }
}

/**
 * Tracks the last known connected Wi-Fi SSID in memory and SharedPreferences.
 * Used during Wi-Fi disconnect events so disconnect automations know which network was lost.
 */
object WifiNetworkTracker {
    private const val TAG = "WifiNetworkTracker"
    private const val PREFS_NAME = "wifi_network_tracker_prefs"
    private const val KEY_LAST_CONNECTED_SSID = "last_connected_ssid"

    @Volatile
    private var inMemorySsid: String? = null

    fun recordConnected(context: Context, rawSsid: String?) {
        val normalized = WifiHelper.normalizeSsid(rawSsid)
        if (normalized != null) {
            inMemorySsid = normalized
            try {
                val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().putString(KEY_LAST_CONNECTED_SSID, normalized).apply()
                Log.d(TAG, "Recorded connected Wi-Fi SSID: $normalized")
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist last connected SSID", e)
            }
        }
    }

    fun getLastConnectedSsid(context: Context): String? {
        inMemorySsid?.let { return it }
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val saved = prefs.getString(KEY_LAST_CONNECTED_SSID, null)
            val normalized = WifiHelper.normalizeSsid(saved)
            inMemorySsid = normalized
            normalized
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read last connected SSID from SharedPreferences", e)
            null
        }
    }

    fun clear(context: Context) {
        inMemorySsid = null
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_LAST_CONNECTED_SSID).apply()
            Log.d(TAG, "Cleared last connected Wi-Fi SSID")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear last connected SSID", e)
        }
    }
}
