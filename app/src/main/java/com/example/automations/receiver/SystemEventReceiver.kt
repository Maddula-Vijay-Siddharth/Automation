package com.example.automations.receiver

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.util.Log
import com.example.automations.domain.engine.AutomationEngine
import com.example.automations.domain.model.BatteryEventPayload
import com.example.automations.domain.model.BluetoothEventPayload
import com.example.automations.domain.model.DeviceStateType
import com.example.automations.domain.model.DeviceStateEventPayload
import com.example.automations.domain.model.TriggerEvent
import com.example.automations.domain.model.TriggerType
import com.example.automations.domain.model.WifiEventPayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.automations.util.WifiHelper
import com.example.automations.util.WifiNetworkTracker

class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.i(TAG, "System event received: $action")

        val triggerEvent = when (action) {
            Intent.ACTION_POWER_CONNECTED -> {
                TriggerEvent(
                    type = TriggerType.BATTERY,
                    payload = BatteryEventPayload(batteryPercent = -1, isCharging = true)
                )
            }
            Intent.ACTION_POWER_DISCONNECTED -> {
                TriggerEvent(
                    type = TriggerType.BATTERY,
                    payload = BatteryEventPayload(batteryPercent = -1, isCharging = false)
                )
            }
            Intent.ACTION_BATTERY_CHANGED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val percent = if (level >= 0 && scale > 0) (level * 100) / scale else -1
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                TriggerEvent(
                    type = TriggerType.BATTERY,
                    payload = BatteryEventPayload(batteryPercent = percent, isCharging = isCharging)
                )
            }
            Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                val state = intent.getBooleanExtra("state", false)
                TriggerEvent(
                    type = TriggerType.DEVICE_STATE,
                    payload = DeviceStateEventPayload(
                        state = if (state) DeviceStateType.AIRPLANE_ON else DeviceStateType.AIRPLANE_OFF
                    )
                )
            }
            Intent.ACTION_SCREEN_ON -> {
                TriggerEvent(
                    type = TriggerType.DEVICE_STATE,
                    payload = DeviceStateEventPayload(DeviceStateType.SCREEN_ON)
                )
            }
            Intent.ACTION_SCREEN_OFF -> {
                TriggerEvent(
                    type = TriggerType.DEVICE_STATE,
                    payload = DeviceStateEventPayload(DeviceStateType.SCREEN_OFF)
                )
            }
            Intent.ACTION_USER_PRESENT -> {
                TriggerEvent(
                    type = TriggerType.DEVICE_STATE,
                    payload = DeviceStateEventPayload(DeviceStateType.DEVICE_UNLOCKED)
                )
            }
            Intent.ACTION_HEADSET_PLUG -> {
                val state = intent.getIntExtra("state", -1)
                val deviceState = if (state == 1) DeviceStateType.HEADPHONES_PLUGGED else DeviceStateType.HEADPHONES_UNPLUGGED
                TriggerEvent(
                    type = TriggerType.DEVICE_STATE,
                    payload = DeviceStateEventPayload(deviceState)
                )
            }
            ConnectivityManager.CONNECTIVITY_ACTION,
            WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                val engine = AutomationEngine.getInstance(appContext)

                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val isWifi = WifiHelper.isWifiConnected(appContext)
                        val triggerEvent = if (isWifi) {
                            var ssid = WifiHelper.getCurrentWifiSsid(appContext)
                            if (ssid == null) {
                                // Handshake may still be populating capabilities or DHCP
                                delay(1000L)
                                ssid = WifiHelper.getCurrentWifiSsid(appContext)
                            }
                            if (ssid != null) {
                                WifiNetworkTracker.recordConnected(appContext, ssid)
                            }
                            Log.i(TAG, "Wi-Fi broadcast: connected to ssid='$ssid'")
                            TriggerEvent(
                                type = TriggerType.WIFI,
                                payload = WifiEventPayload(ssid = ssid, isConnected = true)
                            )
                        } else {
                            val lastSsid = WifiNetworkTracker.getLastConnectedSsid(appContext)
                            WifiNetworkTracker.clear(appContext)
                            Log.i(TAG, "Wi-Fi broadcast: disconnected from lastSsid='$lastSsid'")
                            TriggerEvent(
                                type = TriggerType.WIFI,
                                payload = WifiEventPayload(ssid = lastSsid, isConnected = false)
                            )
                        }
                        engine.handleTrigger(triggerEvent)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error processing Wi-Fi system event", e)
                    } finally {
                        pendingResult.finish()
                    }
                }
                return
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                val name = device?.name
                val address = device?.address
                TriggerEvent(
                    type = TriggerType.BLUETOOTH,
                    payload = BluetoothEventPayload(deviceName = name, deviceAddress = address, isConnected = true)
                )
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                val name = device?.name
                val address = device?.address
                TriggerEvent(
                    type = TriggerType.BLUETOOTH,
                    payload = BluetoothEventPayload(deviceName = name, deviceAddress = address, isConnected = false)
                )
            }
            else -> null
        } ?: return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val engine = AutomationEngine.getInstance(appContext)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                engine.handleTrigger(triggerEvent)
            } catch (e: Exception) {
                Log.e(TAG, "Error processing system event trigger", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SystemEventReceiver"
    }
}
