package com.example.automations.domain.model

import java.util.Calendar
import java.util.Locale
import com.example.automations.util.WifiHelper

interface SystemStateProvider {
    fun getCurrentDayOfWeek(): Int = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    fun getCurrentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    fun getCurrentMinute(): Int = Calendar.getInstance().get(Calendar.MINUTE)
    fun getBatteryPercent(): Int? = null
    fun isCharging(): Boolean? = null
    fun isWifiConnected(): Boolean? = null
    fun getCurrentWifiSsid(): String? = null
    fun isBluetoothConnected(): Boolean? = null
    fun isScreenOn(): Boolean? = null
    fun getLastKnownLocation(): Pair<Double, Double>? = null
    fun getForegroundAppPackage(): String? = null
}

data class ExecutionContext(
    val automationId: String,
    val triggerEvent: TriggerEvent,
    val timestamp: Long = System.currentTimeMillis(),
    val systemStateProvider: SystemStateProvider? = null
)

interface Condition {
    val id: String
    val description: String
    suspend fun evaluate(context: ExecutionContext): Boolean
}

class AlwaysTrueCondition : Condition {
    override val id: String = "always_true"
    override val description: String = "Always True"
    override suspend fun evaluate(context: ExecutionContext): Boolean = true
}

data class DayOfWeekCondition(
    val allowedDays: Set<Int> // Calendar.SUNDAY..Calendar.SATURDAY (1..7)
) : Condition {
    override val id: String = "day_of_week"

    override val description: String
        get() {
            val names = allowedDays.sorted().joinToString(", ") {
                when (it) {
                    Calendar.SUNDAY -> "Sun"
                    Calendar.MONDAY -> "Mon"
                    Calendar.TUESDAY -> "Tue"
                    Calendar.WEDNESDAY -> "Wed"
                    Calendar.THURSDAY -> "Thu"
                    Calendar.FRIDAY -> "Fri"
                    Calendar.SATURDAY -> "Sat"
                    else -> "$it"
                }
            }
            return "Days: $names"
        }

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        if (allowedDays.isEmpty()) return true
        val currentDay = context.systemStateProvider?.getCurrentDayOfWeek()
            ?: Calendar.getInstance().apply { timeInMillis = context.timestamp }.get(Calendar.DAY_OF_WEEK)
        return allowedDays.contains(currentDay)
    }
}

data class TimeRangeCondition(
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
) : Condition {
    override val id: String = "time_range"

    override val description: String
        get() = String.format(Locale.US, "Between %02d:%02d and %02d:%02d", startHour, startMinute, endHour, endMinute)

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val currentHour = context.systemStateProvider?.getCurrentHour()
            ?: Calendar.getInstance().apply { timeInMillis = context.timestamp }.get(Calendar.HOUR_OF_DAY)
        val currentMinute = context.systemStateProvider?.getCurrentMinute()
            ?: Calendar.getInstance().apply { timeInMillis = context.timestamp }.get(Calendar.MINUTE)

        val currentTotalMinutes = currentHour * 60 + currentMinute
        val startTotalMinutes = startHour * 60 + startMinute
        val endTotalMinutes = endHour * 60 + endMinute

        return if (startTotalMinutes <= endTotalMinutes) {
            currentTotalMinutes in startTotalMinutes..endTotalMinutes
        } else {
            // Range spans midnight (e.g. 22:00 to 06:00)
            currentTotalMinutes >= startTotalMinutes || currentTotalMinutes <= endTotalMinutes
        }
    }
}

data class BatteryLevelCondition(
    val minPercent: Int? = null,
    val maxPercent: Int? = null
) : Condition {
    override val id: String = "battery_level"

    override val description: String
        get() {
            return when {
                minPercent != null && maxPercent != null -> "Battery between $minPercent% and $maxPercent%"
                minPercent != null -> "Battery >= $minPercent%"
                maxPercent != null -> "Battery <= $maxPercent%"
                else -> "Any battery level"
            }
        }

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val current = context.systemStateProvider?.getBatteryPercent() ?: return false
        if (minPercent != null && current < minPercent) return false
        if (maxPercent != null && current > maxPercent) return false
        return true
    }
}

data class ChargingStateCondition(
    val requireCharging: Boolean
) : Condition {
    override val id: String = "charging_state"
    override val description: String
        get() = if (requireCharging) "Device is charging" else "Device is not charging"

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val isCharging = context.systemStateProvider?.isCharging() ?: return false
        return isCharging == requireCharging
    }
}

data class WifiConnectedCondition(
    val requireConnected: Boolean,
    val requiredSsid: String? = null
) : Condition {
    override val id: String = "wifi_connected"
    override val description: String
        get() {
            val status = if (requireConnected) "connected to" else "disconnected from"
            val target = if (requiredSsid.isNullOrBlank()) "Wi-Fi" else "Wi-Fi \"$requiredSsid\""
            return "Must be $status $target"
        }

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val isConnected = context.systemStateProvider?.isWifiConnected() ?: return false
        if (isConnected != requireConnected) return false
        if (requireConnected && !requiredSsid.isNullOrBlank()) {
            val currentSsid = context.systemStateProvider.getCurrentWifiSsid()
            return WifiHelper.isSsidMatch(requiredSsid, currentSsid)
        }
        return true
    }
}

data class BluetoothConnectedCondition(
    val requireConnected: Boolean
) : Condition {
    override val id: String = "bluetooth_connected"
    override val description: String
        get() = if (requireConnected) "Must be connected to Bluetooth" else "Must not be connected to Bluetooth"

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val isConnected = context.systemStateProvider?.isBluetoothConnected() ?: return false
        return isConnected == requireConnected
    }
}

data class LocationStateCondition(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float,
    val requireInside: Boolean = true
) : Condition {
    override val id: String = "location_state"
    override val description: String
        get() {
            val status = if (requireInside) "inside" else "outside"
            return "Must be $status location (${radiusMeters.toInt()}m radius)"
        }

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val lastLoc = context.systemStateProvider?.getLastKnownLocation() ?: return false
        val dist = calculateDistance(lastLoc.first, lastLoc.second, latitude, longitude)
        val isInside = dist <= radiusMeters
        return isInside == requireInside
    }

    companion object {
        private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val earthRadius = 6371000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                    Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                    Math.sin(dLon / 2) * Math.sin(dLon / 2)
            val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
            return (earthRadius * c).toFloat()
        }
    }
}

data class ScreenStateCondition(
    val requireScreenOn: Boolean = true
) : Condition {
    override val id: String = "screen_state"
    override val description: String
        get() = if (requireScreenOn) "Screen must be on" else "Screen must be off"

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val isScreenOn = context.systemStateProvider?.isScreenOn() ?: return false
        return isScreenOn == requireScreenOn
    }
}

data class AppForegroundCondition(
    val targetPackage: String,
    val requireForeground: Boolean = true
) : Condition {
    override val id: String = "app_foreground"
    override val description: String
        get() = if (requireForeground) "App \"$targetPackage\" must be in foreground" else "App \"$targetPackage\" must not be in foreground"

    override suspend fun evaluate(context: ExecutionContext): Boolean {
        val currentForeground = context.systemStateProvider?.getForegroundAppPackage() ?: return false
        val isMatch = currentForeground.equals(targetPackage, ignoreCase = true)
        return isMatch == requireForeground
    }
}

