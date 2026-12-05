package com.example.automations.service.time

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.automations.domain.model.Automation
import com.example.automations.domain.model.TimeTrigger
import com.example.automations.receiver.TimeAlarmReceiver
import java.util.Calendar

interface TimeAutomationManagerInterface {
    fun scheduleTimeAutomation(automation: Automation): Result<Long>
    fun cancelTimeAutomation(automationId: String): Result<Unit>
    fun calculateNextTriggerMillis(hour: Int, minute: Int, daysOfWeek: Set<Int>, nowMillis: Long = System.currentTimeMillis()): Long
}

class TimeAutomationManager(
    private val context: Context,
    private val alarmManager: AlarmManager? = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
) : TimeAutomationManagerInterface {

    companion object {
        private const val TAG = "TimeAutomationManager"
        const val EXTRA_AUTOMATION_ID = "com.example.automations.EXTRA_AUTOMATION_ID"
        const val EXTRA_HOUR = "com.example.automations.EXTRA_HOUR"
        const val EXTRA_MINUTE = "com.example.automations.EXTRA_MINUTE"

        fun calculateNextTriggerTime(
            hour: Int,
            minute: Int,
            daysOfWeek: Set<Int>,
            nowMillis: Long = System.currentTimeMillis()
        ): Long {
            val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }

            if (daysOfWeek.isEmpty()) {
                val targetCal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (targetCal.timeInMillis <= nowMillis) {
                    targetCal.add(Calendar.DAY_OF_YEAR, 1)
                }
                return targetCal.timeInMillis
            }

            // Search next 7 days for the first matching day of week
            for (dayOffset in 0..7) {
                val candidateCal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    add(Calendar.DAY_OF_YEAR, dayOffset)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }

                if (candidateCal.timeInMillis > nowMillis) {
                    val candidateDayOfWeek = candidateCal.get(Calendar.DAY_OF_WEEK)
                    if (daysOfWeek.contains(candidateDayOfWeek)) {
                        return candidateCal.timeInMillis
                    }
                }
            }

            // Fallback (e.g. next week)
            val fallback = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return fallback.timeInMillis
        }
    }

    override fun calculateNextTriggerMillis(
        hour: Int,
        minute: Int,
        daysOfWeek: Set<Int>,
        nowMillis: Long
    ): Long {
        return calculateNextTriggerTime(hour, minute, daysOfWeek, nowMillis)
    }

    override fun scheduleTimeAutomation(automation: Automation): Result<Long> {
        val trigger = automation.trigger as? TimeTrigger
            ?: return Result.failure(IllegalArgumentException("Automation is not a TimeTrigger"))

        if (!automation.isEnabled) {
            cancelTimeAutomation(automation.id)
            return Result.success(0L)
        }

        if (alarmManager == null) {
            return Result.failure(IllegalStateException("AlarmManager not available"))
        }

        val nextTriggerMillis = calculateNextTriggerMillis(trigger.hour, trigger.minute, trigger.daysOfWeek)
        val intent = Intent(context, TimeAlarmReceiver::class.java).apply {
            putExtra(EXTRA_AUTOMATION_ID, automation.id)
            putExtra(EXTRA_HOUR, trigger.hour)
            putExtra(EXTRA_MINUTE, trigger.minute)
        }

        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            automation.id.hashCode(),
            intent,
            flags
        )

        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }

            if (canExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerMillis,
                    pendingIntent
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerMillis,
                    pendingIntent
                )
            } else {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerMillis,
                    pendingIntent
                )
            }

            Log.i(TAG, "Scheduled alarm for '${automation.name}' (${automation.id}) at $nextTriggerMillis")
            return Result.success(nextTriggerMillis)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule alarm for '${automation.name}'", e)
            return Result.failure(e)
        }
    }

    override fun cancelTimeAutomation(automationId: String): Result<Unit> {
        if (alarmManager == null) return Result.success(Unit)

        val intent = Intent(context, TimeAlarmReceiver::class.java)
        val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            automationId.hashCode(),
            intent,
            flags
        )

        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.i(TAG, "Cancelled alarm for $automationId")
        }
        return Result.success(Unit)
    }
}
