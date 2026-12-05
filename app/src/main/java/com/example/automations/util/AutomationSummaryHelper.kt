package com.example.automations.util

import com.example.automations.domain.model.*
import java.util.Calendar
import java.util.Locale

data class DisplayStatus(
    val title: String,
    val explanation: String?,
    val isSuccess: Boolean,
    val isWarning: Boolean,
    val isNeutral: Boolean
)

object AutomationSummaryHelper {

    fun getTriggerDescription(trigger: Trigger): String {
        return when (trigger) {
            is GeofenceTrigger -> {
                val action = if (trigger.transitionType == GeofenceTransitionType.ENTER) "Arrive at" else "Leave"
                val radius = trigger.radiusMeters.toInt()
                "$action location ($radius m radius)"
            }
            is TimeTrigger -> {
                val timeStr = String.format(Locale.US, "%02d:%02d", trigger.hour, trigger.minute)
                if (trigger.daysOfWeek.isEmpty()) {
                    "Every day at $timeStr"
                } else if (trigger.daysOfWeek.size == 7) {
                    "Every day at $timeStr"
                } else if (trigger.daysOfWeek == setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)) {
                    "Weekdays at $timeStr"
                } else if (trigger.daysOfWeek == setOf(Calendar.SATURDAY, Calendar.SUNDAY)) {
                    "Weekends at $timeStr"
                } else {
                    val dayNames = trigger.daysOfWeek.sorted().joinToString(", ") { dayToString(it) }
                    "At $timeStr on $dayNames"
                }
            }
            is WifiTrigger -> {
                val status = if (trigger.isConnected) "Connect to" else "Disconnect from"
                val network = if (trigger.networkSsid.isNullOrBlank()) "any Wi-Fi" else "Wi-Fi \"${trigger.networkSsid}\""
                "$status $network"
            }
            is BluetoothTrigger -> {
                val status = if (trigger.isConnected) "Connect to" else "Disconnect from"
                val device = if (trigger.deviceName.isNullOrBlank()) "any Bluetooth device" else "Bluetooth \"${trigger.deviceName}\""
                "$status $device"
            }
            is BatteryTrigger -> {
                when {
                    trigger.isCharging == true -> "Plug in charger"
                    trigger.isCharging == false -> "Unplug charger"
                    trigger.thresholdPercent != null -> "Battery reaches ${trigger.thresholdPercent}%"
                    else -> "Battery state changes"
                }
            }
            is DeviceStateTrigger -> {
                when (trigger.state) {
                    DeviceStateType.SCREEN_ON -> "Screen turned on"
                    DeviceStateType.SCREEN_OFF -> "Screen turned off"
                    DeviceStateType.DEVICE_UNLOCKED -> "Phone unlocked"
                    DeviceStateType.HEADPHONES_PLUGGED -> "Headphones connected"
                    DeviceStateType.HEADPHONES_UNPLUGGED -> "Headphones disconnected"
                    DeviceStateType.AIRPLANE_ON -> "Airplane mode turned on"
                    DeviceStateType.AIRPLANE_OFF -> "Airplane mode turned off"
                }
            }
            is AppTrigger -> {
                val action = if (trigger.isForeground) "opened" else "closed"
                "App ${trigger.packageName} $action"
            }
            is NotificationTrigger -> {
                val app = if (trigger.targetPackage.isNullOrBlank()) "any app" else trigger.targetPackage
                "Notification received from $app"
            }
            else -> trigger.description()
        }
    }

    fun getConditionsDescription(conditions: List<Condition>): String {
        if (conditions.isEmpty()) return "None (runs anytime)"

        val parts = mutableListOf<String>()
        for (c in conditions) {
            when (c) {
                is DayOfWeekCondition -> {
                    if (c.allowedDays.isNotEmpty() && c.allowedDays.size < 7) {
                        val names = c.allowedDays.sorted().joinToString(", ") { dayToString(it) }
                        parts.add("on $names")
                    }
                }
                is TimeRangeCondition -> {
                    val start = String.format(Locale.US, "%02d:%02d", c.startHour, c.startMinute)
                    val end = String.format(Locale.US, "%02d:%02d", c.endHour, c.endMinute)
                    parts.add("between $start and $end")
                }
                is BatteryLevelCondition -> {
                    if (c.minPercent != null && c.maxPercent != null) {
                        parts.add("battery between ${c.minPercent}% and ${c.maxPercent}%")
                    } else if (c.minPercent != null) {
                        parts.add("battery above ${c.minPercent}%")
                    } else if (c.maxPercent != null) {
                        parts.add("battery below ${c.maxPercent}%")
                    }
                }
                is ChargingStateCondition -> {
                    parts.add(if (c.requireCharging) "phone is charging" else "phone is not charging")
                }
                is WifiConnectedCondition -> {
                    val net = if (c.requiredSsid.isNullOrBlank()) "Wi-Fi" else "Wi-Fi \"${c.requiredSsid}\""
                    parts.add(if (c.requireConnected) "connected to $net" else "not connected to $net")
                }
                is BluetoothConnectedCondition -> {
                    parts.add(if (c.requireConnected) "connected to Bluetooth" else "not connected to Bluetooth")
                }
                else -> parts.add(c.description)
            }
        }

        return if (parts.isEmpty()) "None (runs anytime)" else "Only if " + parts.joinToString(" and ")
    }

    fun getActionsDescription(actions: List<Action>): String {
        if (actions.isEmpty()) return "No actions configured"

        val summaries = actions.map { action ->
            when (action) {
                is SoundModeAction -> {
                    val mode = when (action.targetMode) {
                        SoundMode.SILENT -> "Silent"
                        SoundMode.VIBRATE -> "Vibrate"
                        SoundMode.RING -> "Ring"
                    }
                    "Set sound to $mode"
                }
                is NotificationAction -> {
                    if (action.buttons.isNotEmpty()) {
                        "Show notification with \"${action.buttons.first().label}\" button"
                    } else {
                        "Show notification \"${action.title}\""
                    }
                }
                is DelayAction -> "Wait ${action.durationSeconds}s"
                is SettingAction -> "Turn ${action.settingType.name.lowercase()} ${if (action.targetState) "on" else "off"}"
                else -> action.description()
            }
        }

        return summaries.joinToString(", then ")
    }

    fun getFullSentenceSummary(automation: Automation): String {
        val triggerPart = when (val t = automation.trigger) {
            is GeofenceTrigger -> {
                val act = if (t.transitionType == GeofenceTransitionType.ENTER) "I arrive at" else "I leave"
                "When $act location (${t.radiusMeters.toInt()}m radius)"
            }
            is TimeTrigger -> {
                val timeStr = String.format(Locale.US, "%02d:%02d", t.hour, t.minute)
                if (t.daysOfWeek.isEmpty() || t.daysOfWeek.size == 7) {
                    "Every day at $timeStr"
                } else {
                    val days = t.daysOfWeek.sorted().joinToString(", ") { dayToString(it) }
                    "At $timeStr on $days"
                }
            }
            is WifiTrigger -> {
                val state = if (t.isConnected) "connect to" else "disconnect from"
                val net = if (t.networkSsid.isNullOrBlank()) "Wi-Fi" else "Wi-Fi \"${t.networkSsid}\""
                "When I $state $net"
            }
            is BluetoothTrigger -> {
                val state = if (t.isConnected) "connect to" else "disconnect from"
                val dev = if (t.deviceName.isNullOrBlank()) "Bluetooth device" else "\"${t.deviceName}\""
                "When I $state $dev"
            }
            is BatteryTrigger -> {
                when {
                    t.isCharging == true -> "When I plug in the charger"
                    t.isCharging == false -> "When I unplug the charger"
                    t.thresholdPercent != null -> "When battery reaches ${t.thresholdPercent}%"
                    else -> "When battery changes"
                }
            }
            is DeviceStateTrigger -> {
                when (t.state) {
                    DeviceStateType.SCREEN_ON -> "When screen turns on"
                    DeviceStateType.SCREEN_OFF -> "When screen turns off"
                    DeviceStateType.DEVICE_UNLOCKED -> "When phone is unlocked"
                    DeviceStateType.HEADPHONES_PLUGGED -> "When headphones are connected"
                    DeviceStateType.HEADPHONES_UNPLUGGED -> "When headphones are disconnected"
                    DeviceStateType.AIRPLANE_ON -> "When airplane mode is enabled"
                    DeviceStateType.AIRPLANE_OFF -> "When airplane mode is disabled"
                }
            }
            else -> "When ${t.description()}"
        }

        val actionPart = getActionsDescription(automation.actions)
        return "$triggerPart, $actionPart."
    }

    fun getDefaultAutomationName(trigger: Trigger, actions: List<Action>): String {
        val triggerName = when (trigger) {
            is GeofenceTrigger -> if (trigger.transitionType == GeofenceTransitionType.ENTER) "Arrive at Location" else "Leave Location"
            is TimeTrigger -> String.format(Locale.US, "Schedule at %02d:%02d", trigger.hour, trigger.minute)
            is WifiTrigger -> if (trigger.networkSsid.isNullOrBlank()) "Wi-Fi Trigger" else "Wi-Fi: ${trigger.networkSsid}"
            is BluetoothTrigger -> if (trigger.deviceName.isNullOrBlank()) "Bluetooth Trigger" else "Bluetooth: ${trigger.deviceName}"
            is BatteryTrigger -> if (trigger.isCharging == true) "Plug in Charger" else if (trigger.isCharging == false) "Unplug Charger" else "Battery Alert"
            is DeviceStateTrigger -> when (trigger.state) {
                DeviceStateType.SCREEN_ON -> "Screen On"
                DeviceStateType.SCREEN_OFF -> "Screen Off"
                DeviceStateType.DEVICE_UNLOCKED -> "Phone Unlocked"
                DeviceStateType.HEADPHONES_PLUGGED -> "Headphones Plugged"
                DeviceStateType.HEADPHONES_UNPLUGGED -> "Headphones Unplugged"
                DeviceStateType.AIRPLANE_ON -> "Airplane Mode On"
                DeviceStateType.AIRPLANE_OFF -> "Airplane Mode Off"
            }
            else -> "My Automation"
        }

        val soundAction = actions.filterIsInstance<SoundModeAction>().firstOrNull()
        val notifAction = actions.filterIsInstance<NotificationAction>().firstOrNull()
        return if (soundAction != null) {
            val mode = soundAction.targetMode.name.lowercase().replaceFirstChar { it.uppercase() }
            "$triggerName → $mode"
        } else if (notifAction?.buttons?.isNotEmpty() == true) {
            "$triggerName → ${notifAction.buttons.first().label}"
        } else if (notifAction != null) {
            "$triggerName → Notify"
        } else {
            triggerName
        }
    }

    fun formatStatusForDisplay(
        eventStatus: String,
        rejectionReason: String?,
        errorMessage: String?
    ): DisplayStatus {
        return when (eventStatus) {
            "EXECUTED" -> DisplayStatus(
                title = "Completed",
                explanation = "Action executed successfully.",
                isSuccess = true,
                isWarning = false,
                isNeutral = false
            )
            "SUPPRESSED" -> DisplayStatus(
                title = "Ignored (Cooldown)",
                explanation = rejectionReason ?: "Ignored because the automation ran recently and cooldown is active.",
                isSuccess = false,
                isWarning = false,
                isNeutral = true
            )
            "REJECTED" -> {
                val reason = rejectionReason ?: "Execution skipped."
                val isCond = reason.contains("condition", ignoreCase = true)
                DisplayStatus(
                    title = if (isCond) "Skipped (Conditions not met)" else "Skipped",
                    explanation = reason,
                    isSuccess = false,
                    isWarning = true,
                    isNeutral = false
                )
            }
            else -> {
                // FAILED / ERROR
                val msg = errorMessage ?: rejectionReason ?: "An unexpected error occurred."
                val isPerm = msg.contains("permission", ignoreCase = true) || msg.contains("Do Not Disturb", ignoreCase = true)
                DisplayStatus(
                    title = if (isPerm) "Waiting for permission" else "Failed",
                    explanation = msg,
                    isSuccess = false,
                    isWarning = true,
                    isNeutral = false
                )
            }
        }
    }

    private fun dayToString(dayInt: Int): String {
        return when (dayInt) {
            Calendar.SUNDAY -> "Sun"
            Calendar.MONDAY -> "Mon"
            Calendar.TUESDAY -> "Tue"
            Calendar.WEDNESDAY -> "Wed"
            Calendar.THURSDAY -> "Thu"
            Calendar.FRIDAY -> "Fri"
            Calendar.SATURDAY -> "Sat"
            else -> "$dayInt"
        }
    }
}
