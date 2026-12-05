package com.example.automations.domain.model

import java.util.Calendar
import java.util.Locale
import com.example.automations.util.WifiHelper

enum class TriggerType {
    GEOFENCE,
    TIME,
    WIFI,
    BLUETOOTH,
    APP,
    BATTERY,
    DEVICE_STATE,
    NOTIFICATION
}

enum class GeofenceTransitionType {
    ENTER,
    EXIT
}

enum class DeviceStateType {
    SCREEN_ON,
    SCREEN_OFF,
    DEVICE_UNLOCKED,
    HEADPHONES_PLUGGED,
    HEADPHONES_UNPLUGGED,
    AIRPLANE_ON,
    AIRPLANE_OFF
}

data class TriggerEvent(
    val type: TriggerType,
    val payload: Any
)

data class GeofenceEventPayload(
    val automationId: String,
    val transition: GeofenceTransitionType,
    val locationLatitude: Double? = null,
    val locationLongitude: Double? = null,
    val locationAccuracy: Float? = null,
    val locationTimestamp: Long? = null
)

data class TimeEventPayload(
    val automationId: String? = null,
    val hour: Int,
    val minute: Int,
    val dayOfWeek: Int = Calendar.getInstance().get(Calendar.DAY_OF_WEEK),
    val timestamp: Long = System.currentTimeMillis()
)

data class WifiEventPayload(
    val ssid: String? = null,
    val isConnected: Boolean
)

data class BluetoothEventPayload(
    val deviceName: String? = null,
    val deviceAddress: String? = null,
    val isConnected: Boolean
)

data class BatteryEventPayload(
    val batteryPercent: Int,
    val isCharging: Boolean
)

data class DeviceStateEventPayload(
    val state: DeviceStateType
)

data class AppEventPayload(
    val packageName: String,
    val isForeground: Boolean
)

data class NotificationEventPayload(
    val packageName: String,
    val title: String? = null,
    val text: String? = null
)

interface Trigger {
    val type: TriggerType
    fun matches(event: TriggerEvent): Boolean
    fun description(): String
}

data class GeofenceTrigger(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float,
    val transitionType: GeofenceTransitionType,
    val locationName: String? = null
) : Trigger {
    override val type: TriggerType = TriggerType.GEOFENCE

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.GEOFENCE) return false
        val payload = event.payload as? GeofenceEventPayload ?: return false
        return payload.transition == transitionType
    }

    override fun description(): String {
        val direction = if (transitionType == GeofenceTransitionType.ENTER) "Enter" else "Exit"
        return "$direction region (${String.format(Locale.US, "%.4f", latitude)}, ${String.format(Locale.US, "%.4f", longitude)}, ${radiusMeters.toInt()}m)"
    }
}

data class TimeTrigger(
    val hour: Int,
    val minute: Int,
    val daysOfWeek: Set<Int> = emptySet(), // Calendar.SUNDAY..Calendar.SATURDAY (1..7)
    val isRecurring: Boolean = true
) : Trigger {
    override val type: TriggerType = TriggerType.TIME

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.TIME) return false
        val payload = event.payload as? TimeEventPayload ?: return false
        if (payload.hour != hour || payload.minute != minute) return false
        if (daysOfWeek.isNotEmpty() && !daysOfWeek.contains(payload.dayOfWeek)) return false
        return true
    }

    override fun description(): String {
        val timeStr = String.format(Locale.US, "%02d:%02d", hour, minute)
        return if (daysOfWeek.isEmpty()) {
            "At $timeStr"
        } else {
            val dayNames = daysOfWeek.sorted().joinToString(", ") { dayInt ->
                when (dayInt) {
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
            "At $timeStr on $dayNames"
        }
    }
}

data class WifiTrigger(
    val networkSsid: String? = null,
    val isConnected: Boolean = true
) : Trigger {
    override val type: TriggerType = TriggerType.WIFI

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.WIFI) return false
        val payload = event.payload as? WifiEventPayload ?: return false
        if (payload.isConnected != isConnected) return false
        return WifiHelper.isSsidMatch(networkSsid, payload.ssid)
    }

    override fun description(): String {
        val action = if (isConnected) "Connected to" else "Disconnected from"
        val target = if (networkSsid.isNullOrBlank()) "Wi-Fi" else "Wi-Fi \"$networkSsid\""
        return "$action $target"
    }
}

data class BluetoothTrigger(
    val deviceName: String? = null,
    val isConnected: Boolean = true
) : Trigger {
    override val type: TriggerType = TriggerType.BLUETOOTH

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.BLUETOOTH) return false
        val payload = event.payload as? BluetoothEventPayload ?: return false
        if (payload.isConnected != isConnected) return false
        if (!deviceName.isNullOrBlank()) {
            val actual = payload.deviceName?.trim() ?: return false
            if (!actual.contains(deviceName.trim(), ignoreCase = true)) return false
        }
        return true
    }

    override fun description(): String {
        val action = if (isConnected) "Connected to" else "Disconnected from"
        val target = if (deviceName.isNullOrBlank()) "Bluetooth device" else "Bluetooth \"$deviceName\""
        return "$action $target"
    }
}

data class BatteryTrigger(
    val thresholdPercent: Int? = null,
    val isCharging: Boolean? = null
) : Trigger {
    override val type: TriggerType = TriggerType.BATTERY

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.BATTERY) return false
        val payload = event.payload as? BatteryEventPayload ?: return false
        if (isCharging != null && payload.isCharging != isCharging) return false
        if (thresholdPercent != null && payload.batteryPercent != thresholdPercent) return false
        return true
    }

    override fun description(): String {
        return when {
            isCharging == true -> "Charger connected"
            isCharging == false -> "Charger disconnected"
            thresholdPercent != null -> "Battery reaches $thresholdPercent%"
            else -> "Battery state change"
        }
    }
}

data class DeviceStateTrigger(
    val state: DeviceStateType
) : Trigger {
    override val type: TriggerType = TriggerType.DEVICE_STATE

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.DEVICE_STATE) return false
        val payload = event.payload as? DeviceStateEventPayload ?: return false
        return payload.state == state
    }

    override fun description(): String {
        return when (state) {
            DeviceStateType.SCREEN_ON -> "Screen turned on"
            DeviceStateType.SCREEN_OFF -> "Screen turned off"
            DeviceStateType.DEVICE_UNLOCKED -> "Device unlocked"
            DeviceStateType.HEADPHONES_PLUGGED -> "Headphones connected"
            DeviceStateType.HEADPHONES_UNPLUGGED -> "Headphones disconnected"
            DeviceStateType.AIRPLANE_ON -> "Airplane mode enabled"
            DeviceStateType.AIRPLANE_OFF -> "Airplane mode disabled"
        }
    }
}

data class AppTrigger(
    val packageName: String,
    val isForeground: Boolean = true
) : Trigger {
    override val type: TriggerType = TriggerType.APP

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.APP) return false
        val payload = event.payload as? AppEventPayload ?: return false
        return payload.packageName == packageName && payload.isForeground == isForeground
    }

    override fun description(): String {
        val action = if (isForeground) "opened" else "closed"
        return "App $packageName $action"
    }
}

data class NotificationTrigger(
    val targetPackage: String? = null,
    val titleKeyword: String? = null,
    val textKeyword: String? = null
) : Trigger {
    val packageName: String? get() = targetPackage
    override val type: TriggerType = TriggerType.NOTIFICATION

    override fun matches(event: TriggerEvent): Boolean {
        if (event.type != TriggerType.NOTIFICATION) return false
        val payload = event.payload as? NotificationEventPayload ?: return false

        if (!targetPackage.isNullOrBlank() && !payload.packageName.equals(targetPackage, ignoreCase = true)) {
            return false
        }
        if (!titleKeyword.isNullOrBlank()) {
            val title = payload.title ?: ""
            if (!title.contains(titleKeyword, ignoreCase = true)) return false
        }
        if (!textKeyword.isNullOrBlank()) {
            val text = payload.text ?: ""
            if (!text.contains(textKeyword, ignoreCase = true)) return false
        }
        return true
    }

    override fun description(): String {
        val appDesc = if (targetPackage.isNullOrBlank()) "any app" else targetPackage
        val matchDesc = when {
            !titleKeyword.isNullOrBlank() && !textKeyword.isNullOrBlank() -> " (title contains \"$titleKeyword\", text contains \"$textKeyword\")"
            !titleKeyword.isNullOrBlank() -> " (title contains \"$titleKeyword\")"
            !textKeyword.isNullOrBlank() -> " (text contains \"$textKeyword\")"
            else -> ""
        }
        return "Notification from $appDesc$matchDesc"
    }
}

