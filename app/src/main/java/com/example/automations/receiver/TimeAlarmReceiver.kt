package com.example.automations.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.automations.data.repository.AutomationRepository
import com.example.automations.domain.engine.AutomationEngine
import com.example.automations.domain.model.TimeEventPayload
import com.example.automations.domain.model.TimeTrigger
import com.example.automations.domain.model.TriggerEvent
import com.example.automations.domain.model.TriggerType
import com.example.automations.service.time.TimeAutomationManager
import com.example.automations.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

class TimeAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val automationId = intent.getStringExtra(TimeAutomationManager.EXTRA_AUTOMATION_ID)
        val hour = intent.getIntExtra(TimeAutomationManager.EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(TimeAutomationManager.EXTRA_MINUTE, -1)

        Log.i(TAG, "Time alarm received for automation: $automationId ($hour:$minute)")

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val engine = AutomationEngine.getInstance(appContext)
        val repo = AutomationRepository.getInstance(appContext)
        val timeManager = TimeAutomationManager(appContext)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val currentCal = Calendar.getInstance()
                val currentDayOfWeek = currentCal.get(Calendar.DAY_OF_WEEK)
                val currentHour = if (hour >= 0) hour else currentCal.get(Calendar.HOUR_OF_DAY)
                val currentMinute = if (minute >= 0) minute else currentCal.get(Calendar.MINUTE)

                val event = TriggerEvent(
                    type = TriggerType.TIME,
                    payload = TimeEventPayload(
                        automationId = automationId,
                        hour = currentHour,
                        minute = currentMinute,
                        dayOfWeek = currentDayOfWeek,
                        timestamp = System.currentTimeMillis()
                    )
                )

                val reports = engine.handleTrigger(event)
                for (report in reports) {
                    if (report.isSuccess) {
                        showNotification(appContext, report.automationId, report.automationName, report.actionSummary)
                    }
                }

                // Reschedule if recurring
                if (!automationId.isNullOrBlank()) {
                    val automation = repo.getAutomationById(automationId)
                    if (automation != null && automation.isEnabled) {
                        val trigger = automation.trigger as? TimeTrigger
                        if (trigger?.isRecurring == true) {
                            timeManager.scheduleTimeAutomation(automation)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error executing time alarm", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showNotification(
        context: Context,
        automationId: String,
        automationName: String,
        actionSummary: String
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

            val title = "Scheduled Automation Executed"
            val text = "$automationName: $actionSummary"

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(automationId.hashCode(), notification)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post time trigger notification", e)
        }
    }

    companion object {
        private const val TAG = "TimeAlarmReceiver"
    }
}
