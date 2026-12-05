package com.example.automations.service.notification

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.automations.domain.engine.AutomationEngine
import com.example.automations.domain.model.NotificationEventPayload
import com.example.automations.domain.model.TriggerEvent
import com.example.automations.domain.model.TriggerType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AutomationNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        Log.i(TAG, "AutomationNotificationListenerService connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        Log.i(TAG, "AutomationNotificationListenerService disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val pkg = sbn.packageName ?: return
        // Do not process own app's notifications to prevent infinite execution loops
        if (pkg == packageName) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

        Log.d(TAG, "Notification posted from $pkg: title='$title'")

        val engine = AutomationEngine.getInstance(applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                engine.handleTrigger(
                    TriggerEvent(
                        type = TriggerType.NOTIFICATION,
                        payload = NotificationEventPayload(
                            packageName = pkg,
                            title = title,
                            text = text
                        )
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error handling incoming notification trigger", e)
            }
        }
    }

    companion object {
        private const val TAG = "NotificationListener"

        @Volatile
        var isConnected: Boolean = false
            private set
    }
}
