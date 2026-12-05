package com.example.automations.service.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.NotificationButton
import com.example.automations.domain.model.NotificationButtonType
import com.example.automations.util.PermissionHelper

/**
 * Handles posting notifications with interactive action buttons (such as dialing a contact).
 * Operates 100% offline without any network or AI dependencies.
 */
class NotificationActionHandler(private val context: Context) {

    companion object {
        private const val TAG = "NotificationActionHandler"
        const val CHANNEL_ID = "automations_notifications"
        const val CHANNEL_NAME = "Automations Alerts"
    }

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications and action alerts triggered by automations"
                enableVibration(true)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
    }

    fun showNotification(
        title: String,
        message: String,
        buttons: List<NotificationButton> = emptyList()
    ): ActionResult {
        return try {
            if (!PermissionHelper.hasPostNotifications(context)) {
                return ActionResult(
                    isSuccess = false,
                    message = "Notification permission not granted. Please allow notifications in Settings."
                )
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)

            // Attach interactive buttons (e.g. Call Mom)
            buttons.forEachIndexed { index, button ->
                val pendingIntent = createPendingIntentForButton(button, index)
                if (pendingIntent != null) {
                    val icon = when (button.actionType) {
                        NotificationButtonType.DIAL -> android.R.drawable.ic_menu_call
                        NotificationButtonType.DISMISS -> android.R.drawable.ic_menu_close_clear_cancel
                    }
                    builder.addAction(icon, button.label, pendingIntent)
                }
            }

            val notificationId = (title.hashCode() xor message.hashCode()).let {
                if (it == 0) System.currentTimeMillis().toInt() else it
            }

            val manager = NotificationManagerCompat.from(context)
            manager.notify(notificationId, builder.build())

            ActionResult(
                isSuccess = true,
                message = "Notification posted: \"$title\"" + if (buttons.isNotEmpty()) " with ${buttons.size} button(s)" else ""
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException posting notification", e)
            ActionResult(
                isSuccess = false,
                message = "Permission error posting notification: ${e.message}",
                error = e
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error posting notification", e)
            ActionResult(
                isSuccess = false,
                message = "Failed to post notification: ${e.message}",
                error = e
            )
        }
    }

    private fun createPendingIntentForButton(button: NotificationButton, index: Int): PendingIntent? {
        return when (button.actionType) {
            NotificationButtonType.DIAL -> {
                val phone = button.phoneNumber?.trim()
                if (!phone.isNullOrBlank()) {
                    // Safe ACTION_DIAL intent prepopulates phone app without auto-placing the call
                    val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                        data = Uri.parse("tel:${Uri.encode(phone)}")
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val requestCode = (button.id.hashCode() * 31 + (button.phoneNumber?.hashCode() ?: 0) + index)
                    PendingIntent.getActivity(
                        context,
                        requestCode,
                        dialIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                } else {
                    null
                }
            }
            NotificationButtonType.DISMISS -> null
        }
    }
}
