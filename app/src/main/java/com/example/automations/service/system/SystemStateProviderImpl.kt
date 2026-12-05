package com.example.automations.service.system

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import com.example.automations.domain.model.SystemStateProvider
import java.util.Calendar

class SystemStateProviderImpl(
    private val context: Context
) : SystemStateProvider {

    override fun getCurrentDayOfWeek(): Int {
        return Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    }

    override fun getCurrentHour(): Int {
        return Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    }

    override fun getCurrentMinute(): Int {
        return Calendar.getInstance().get(Calendar.MINUTE)
    }

    override fun getBatteryPercent(): Int? {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus: Intent? = context.registerReceiver(null, filter)
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) {
                (level * 100) / scale
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun isCharging(): Boolean? {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus: Intent? = context.registerReceiver(null, filter)
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        } catch (e: Exception) {
            null
        }
    }

    override fun isWifiConnected(): Boolean? {
        return try {
            com.example.automations.util.WifiHelper.isWifiConnected(context)
        } catch (e: Exception) {
            null
        }
    }

    override fun getCurrentWifiSsid(): String? {
        return com.example.automations.util.WifiHelper.getCurrentWifiSsid(context)
    }

    override fun isBluetoothConnected(): Boolean? {
        return try {
            @Suppress("DEPRECATION")
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return null
            if (!adapter.isEnabled) return false
            val a2dpConnected = adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED
            val headsetConnected = adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED
            a2dpConnected || headsetConnected
        } catch (e: Exception) {
            null
        }
    }

    override fun isScreenOn(): Boolean? {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            pm?.isInteractive ?: com.example.automations.service.accessibility.AutomationAccessibilityService.isScreenOnState
        } catch (e: Exception) {
            com.example.automations.service.accessibility.AutomationAccessibilityService.isScreenOnState
        }
    }

    override fun getLastKnownLocation(): Pair<Double, Double>? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
                ?: return null
            val gpsLoc = try { lm.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER) } catch (e: Exception) { null }
            val netLoc = try { lm.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) } catch (e: Exception) { null }
            val best = gpsLoc ?: netLoc
            if (best != null) Pair(best.latitude, best.longitude) else null
        } catch (e: Exception) {
            null
        }
    }

    override fun getForegroundAppPackage(): String? {
        return com.example.automations.service.accessibility.AutomationAccessibilityService.currentForegroundPackage
    }
}
