package com.example.automations.service.geofence

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.automations.data.local.entity.AutomationEntity
import com.example.automations.receiver.GeofenceBroadcastReceiver
import com.example.automations.util.PermissionHelper
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

data class RegionGeofence(
    val regionKey: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float,
    val transitionTypes: Int
)

class GeofenceManager(private val context: Context) : GeofenceManagerInterface {

    private val geofencingClient: GeofencingClient = LocationServices.getGeofencingClient(context)

    private val geofencePendingIntent: PendingIntent by lazy {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    @SuppressLint("MissingPermission")
    override suspend fun reconcileGeofences(enabledAutomations: List<AutomationEntity>): Result<Unit> {
        if (!PermissionHelper.hasFineLocation(context)) {
            val msg = "Missing fine location permission required for geofencing"
            Log.w(TAG, msg)
            return Result.failure(SecurityException(msg))
        }

        // 1. Filter enabled automations to only genuine GEOFENCE triggers
        val geofenceAutomations = enabledAutomations.filter {
            it.triggerType.equals("GEOFENCE", ignoreCase = true)
        }

        val regionsMap = mutableMapOf<String, RegionGeofence>()
        for (auto in geofenceAutomations) {
            val key = getRegionKey(auto.latitude, auto.longitude, auto.radiusMeters)
            // Physical regions monitor BOTH ENTER and EXIT transitions so that:
            // 1. Operating system informs the app on entry to trigger ENTER automations.
            // 2. Operating system informs the app on exit to trigger EXIT automations and reset state for ENTER automations.
            val monitoredTransitions = Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT

            val existing = regionsMap[key]
            if (existing == null) {
                regionsMap[key] = RegionGeofence(
                    regionKey = key,
                    latitude = auto.latitude,
                    longitude = auto.longitude,
                    radiusMeters = auto.radiusMeters.coerceAtLeast(50f),
                    transitionTypes = monitoredTransitions
                )
            }
        }

        val desiredKeys = regionsMap.keys
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentlyRegistered = prefs.getStringSet(KEY_REGISTERED_REGIONS, emptySet())?.toSet() ?: emptySet()

        // 2. Remove stale region keys that are no longer needed
        // Also remove legacy individual automation IDs if any were tracked
        val staleKeys = (currentlyRegistered - desiredKeys) + enabledAutomations.map { it.id }.toSet()
        if (staleKeys.isNotEmpty()) {
            try {
                removeGeofencesInternal(staleKeys.toList())
                Log.i(TAG, "[GeofenceManager] Removed stale/legacy geofences: $staleKeys")
            } catch (e: Exception) {
                Log.w(TAG, "[GeofenceManager] Failed to remove stale geofences: ${e.message}")
            }
        }

        if (regionsMap.isEmpty()) {
            prefs.edit().putStringSet(KEY_REGISTERED_REGIONS, emptySet()).apply()
            Log.i(TAG, "[GeofenceManager] No enabled geofence automations: all regions cleared.")
            return Result.success(Unit)
        }

        // 3. Build a single Geofence per physical region combining ENTER and EXIT transitions
        val geofences = regionsMap.values.map { region ->
            Geofence.Builder()
                .setRequestId(region.regionKey)
                .setCircularRegion(
                    region.latitude,
                    region.longitude,
                    region.radiusMeters
                )
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(region.transitionTypes)
                .setNotificationResponsiveness(30000)
                .build()
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofences(geofences)
            .build()

        return suspendCancellableCoroutine { continuation ->
            try {
                geofencingClient.addGeofences(request, geofencePendingIntent)
                    .addOnSuccessListener {
                        prefs.edit().putStringSet(KEY_REGISTERED_REGIONS, desiredKeys).apply()
                        Log.i(TAG, "Successfully reconciled and registered ${geofences.size} region geofence(s): $desiredKeys")
                        if (continuation.isActive) continuation.resume(Result.success(Unit))
                    }
                    .addOnFailureListener { error ->
                        Log.e(TAG, "Failed to register region geofences", error)
                        if (continuation.isActive) continuation.resume(Result.failure(error))
                    }
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException while registering region geofences", e)
                if (continuation.isActive) continuation.resume(Result.failure(e))
            }
        }
    }

    private suspend fun removeGeofencesInternal(requestIds: List<String>): Result<Unit> {
        if (requestIds.isEmpty()) return Result.success(Unit)
        return suspendCancellableCoroutine { continuation ->
            geofencingClient.removeGeofences(requestIds)
                .addOnSuccessListener {
                    if (continuation.isActive) continuation.resume(Result.success(Unit))
                }
                .addOnFailureListener { error ->
                    Log.w(TAG, "Failed to remove geofence IDs $requestIds: ${error.message}")
                    if (continuation.isActive) continuation.resume(Result.failure(error))
                }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun registerGeofence(automation: AutomationEntity): Result<Unit> {
        return reconcileGeofences(listOf(automation))
    }

    override suspend fun unregisterGeofence(automationId: String): Result<Unit> {
        return suspendCancellableCoroutine { continuation ->
            geofencingClient.removeGeofences(listOf(automationId))
                .addOnSuccessListener {
                    Log.i(TAG, "Geofence removed successfully: $automationId")
                    if (continuation.isActive) continuation.resume(Result.success(Unit))
                }
                .addOnFailureListener { error ->
                    Log.e(TAG, "Failed to remove geofence: $automationId", error)
                    if (continuation.isActive) continuation.resume(Result.failure(error))
                }
        }
    }

    override suspend fun unregisterAll(): Result<Unit> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_REGISTERED_REGIONS, emptySet()).apply()
        return suspendCancellableCoroutine { continuation ->
            geofencingClient.removeGeofences(geofencePendingIntent)
                .addOnSuccessListener {
                    Log.i(TAG, "All geofences removed")
                    if (continuation.isActive) continuation.resume(Result.success(Unit))
                }
                .addOnFailureListener { error ->
                    Log.e(TAG, "Failed to remove all geofences", error)
                    if (continuation.isActive) continuation.resume(Result.failure(error))
                }
        }
    }

    companion object {
        private const val TAG = "GeofenceManager"
        private const val PREFS_NAME = "geofence_manager_prefs"
        private const val KEY_REGISTERED_REGIONS = "registered_region_keys"

        /**
         * Computes a canonical, deterministic physical region key from coordinates and radius.
         * Formatted to 5 decimal places (~1.1m precision at equator) to absorb floating point jitter.
         */
        fun getRegionKey(latitude: Double, longitude: Double, radiusMeters: Float): String {
            val latStr = String.format(Locale.US, "%.5f", latitude)
            val lngStr = String.format(Locale.US, "%.5f", longitude)
            val radiusInt = Math.round(radiusMeters)
            return "geo_${latStr}_${lngStr}_$radiusInt"
        }
    }
}
