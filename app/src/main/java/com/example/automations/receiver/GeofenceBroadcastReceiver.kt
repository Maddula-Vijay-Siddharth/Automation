package com.example.automations.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.automations.domain.engine.AutomationEngine
import com.example.automations.domain.model.GeofenceEventPayload
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.TriggerEvent
import com.example.automations.domain.model.TriggerType
import com.example.automations.util.PermissionHelper
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val geofencingEvent = GeofencingEvent.fromIntent(intent)
        if (geofencingEvent == null) {
            Log.w(TAG, "GeofencingEvent is null")
            return
        }

        if (geofencingEvent.hasError()) {
            val errorMessage = GeofenceStatusCodes.getStatusCodeString(geofencingEvent.errorCode)
            Log.e(TAG, "GeofencingEvent error: $errorMessage (code ${geofencingEvent.errorCode})")
            return
        }

        val transition = geofencingEvent.geofenceTransition
        val rawCodeName = when (transition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "GEOFENCE_TRANSITION_ENTER ($transition)"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "GEOFENCE_TRANSITION_EXIT ($transition)"
            Geofence.GEOFENCE_TRANSITION_DWELL -> "GEOFENCE_TRANSITION_DWELL ($transition)"
            else -> "UNKNOWN ($transition)"
        }

        val transitionType = when (transition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> GeofenceTransitionType.ENTER
            Geofence.GEOFENCE_TRANSITION_EXIT -> GeofenceTransitionType.EXIT
            else -> {
                Log.w(TAG, "[GeofenceTransition] Unhandled geofence transition code: $transition ($rawCodeName)")
                return
            }
        }

        val triggeringGeofences = geofencingEvent.triggeringGeofences
        if (triggeringGeofences.isNullOrEmpty()) {
            Log.w(TAG, "[GeofenceTransition] No triggering geofences in event (transition: $rawCodeName)")
            return
        }

        // Extract triggering location metadata for drift and accuracy validation
        val triggeringLocation = geofencingEvent.triggeringLocation
        val locLat = triggeringLocation?.latitude
        val locLng = triggeringLocation?.longitude
        val locAcc = if (triggeringLocation != null && triggeringLocation.hasAccuracy()) triggeringLocation.accuracy else null
        val locTime = triggeringLocation?.time

        Log.i(
            TAG,
            "[GeofenceTransition] Raw Android transition received: $rawCodeName mapped to ${transitionType.name}. " +
                    "Triggering geofences count: ${triggeringGeofences.size}, requestIds: ${triggeringGeofences.map { it.requestId }}, " +
                    "location: (lat=$locLat, lng=$locLng, accuracy=${locAcc?.let { "±${it}m" } ?: "unknown"}, time=$locTime)"
        )

        val pendingResult = goAsync()
        val engine = AutomationEngine.getInstance(context.applicationContext)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                for (geofence in triggeringGeofences) {
                    val automationId = geofence.requestId
                    Log.i(
                        TAG,
                        "[GeofenceTransition] Dispatching to AutomationEngine: requestId='$automationId', " +
                                "rawTransition=$transition ($rawCodeName), mappedTransition=${transitionType.name}"
                    )

                    val event = TriggerEvent(
                        type = TriggerType.GEOFENCE,
                        payload = GeofenceEventPayload(
                            automationId = automationId,
                            transition = transitionType,
                            locationLatitude = locLat,
                            locationLongitude = locLng,
                            locationAccuracy = locAcc,
                            locationTimestamp = locTime
                        )
                    )

                    val reports = engine.handleTrigger(event)
                    for (report in reports) {
                        if (report.isSuccess) {
                            showNotification(
                                context,
                                report.automationId,
                                report.automationName,
                                report.actionSummary,
                                report.isSuccess
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error processing geofence transition", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showNotification(
        context: Context,
        automationId: String,
        automationName: String,
        actionSummary: String,
        isSuccess: Boolean
    ) {
        if (!PermissionHelper.hasPostNotifications(context)) return

        try {
            val channelId = "automation_events_channel"
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    channelId,
                    "Automation Executions",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notifications when automations trigger in background"
                }
                notificationManager.createNotificationChannel(channel)
            }

            val title = if (isSuccess) "Automation Executed" else "Automation Failed"
            val text = "$automationName: $actionSummary"

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build()

            // Key notification by unique automationId so multiple automations at the same
            // location never overwrite or collide in the status bar
            notificationManager.notify(automationId.hashCode(), notification)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post notification", e)
        }
    }

    companion object {
        private const val TAG = "GeofenceReceiver"
    }
}
