package com.example.automations.service.action

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.widget.Toast
import com.example.automations.domain.model.*
import com.example.automations.service.notification.NotificationActionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DeviceControlHandler(
    private val context: Context,
    private val notificationHandler: NotificationActionHandler = NotificationActionHandler(context)
) {

    fun executeSetting(settingType: SettingType, targetState: Boolean): ActionResult {
        val stateStr = if (targetState) "on" else "off"
        return when (settingType) {
            SettingType.WIFI -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        val panelIntent = Intent(android.provider.Settings.Panel.ACTION_WIFI).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(panelIntent)
                        ActionResult(isSuccess = true, message = "Opened Wi-Fi settings panel (direct Wi-Fi toggle restricted by Android OS on Android 10+)")
                    } catch (e: Exception) {
                        try {
                            val settingsIntent = Intent(android.provider.Settings.ACTION_WIFI_SETTINGS).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(settingsIntent)
                            ActionResult(isSuccess = true, message = "Opened Wi-Fi settings (direct Wi-Fi toggle restricted by Android OS on Android 10+)")
                        } catch (ex: Exception) {
                            ActionResult(isSuccess = false, message = "Failed to launch Wi-Fi settings: ${ex.message}", error = ex)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                    if (wifiManager != null) {
                        @Suppress("DEPRECATION")
                        val success = wifiManager.setWifiEnabled(targetState)
                        if (success) {
                            ActionResult(isSuccess = true, message = "Turned Wi-Fi $stateStr")
                        } else {
                            ActionResult(isSuccess = false, message = "Failed to toggle Wi-Fi to $stateStr")
                        }
                    } else {
                        ActionResult(isSuccess = false, message = "Wi-Fi service not available")
                    }
                }
            }
            SettingType.BLUETOOTH -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    try {
                        val intent = Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                        ActionResult(isSuccess = true, message = "Opened Bluetooth settings (direct Bluetooth toggle restricted by Android OS on Android 13+)")
                    } catch (e: Exception) {
                        ActionResult(isSuccess = false, message = "Failed to open Bluetooth settings: ${e.message}", error = e)
                    }
                } else {
                    val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
                    @Suppress("DEPRECATION")
                    val adapter = bluetoothManager?.adapter ?: android.bluetooth.BluetoothAdapter.getDefaultAdapter()
                    if (adapter != null) {
                        try {
                            @Suppress("DEPRECATION")
                            val success = if (targetState) adapter.enable() else adapter.disable()
                            if (success) {
                                ActionResult(isSuccess = true, message = "Turned Bluetooth $stateStr")
                            } else {
                                ActionResult(isSuccess = false, message = "Failed to toggle Bluetooth to $stateStr")
                            }
                        } catch (e: SecurityException) {
                            ActionResult(isSuccess = false, message = "BLUETOOTH_ADMIN / BLUETOOTH_CONNECT permission required to toggle Bluetooth", error = e)
                        } catch (e: Exception) {
                            ActionResult(isSuccess = false, message = "Failed to toggle Bluetooth: ${e.message}", error = e)
                        }
                    } else {
                        ActionResult(isSuccess = false, message = "Bluetooth adapter not available on device")
                    }
                }
            }
        }
    }

    fun executeVolume(streamType: VolumeStreamType, volumePercent: Int): ActionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionResult(isSuccess = false, message = "Audio service not available")

        val stream = when (streamType) {
            VolumeStreamType.RING -> AudioManager.STREAM_RING
            VolumeStreamType.MEDIA -> AudioManager.STREAM_MUSIC
            VolumeStreamType.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
            VolumeStreamType.ALARM -> AudioManager.STREAM_ALARM
        }

        val maxVolume = audioManager.getStreamMaxVolume(stream)
        val clampedPercent = volumePercent.coerceIn(0, 100)
        val targetVolume = (maxVolume * (clampedPercent / 100f)).toInt()

        return try {
            audioManager.setStreamVolume(stream, targetVolume, AudioManager.FLAG_SHOW_UI)
            ActionResult(isSuccess = true, message = "Set ${streamType.name.lowercase()} volume to $clampedPercent% ($targetVolume/$maxVolume)")
        } catch (e: SecurityException) {
            ActionResult(isSuccess = false, message = "Permission required: Do Not Disturb or Notification Policy access is needed to adjust ring volume", error = e)
        } catch (e: Exception) {
            ActionResult(isSuccess = false, message = "Failed to adjust volume: ${e.message}", error = e)
        }
    }

    fun executeVibrate(durationMs: Long): ActionResult {
        val clampedMs = durationMs.coerceIn(50L, 5000L)
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return ActionResult(isSuccess = false, message = "Vibrator service not available on device")

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(clampedMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(clampedMs)
            }
            ActionResult(isSuccess = true, message = "Vibrated device for ${clampedMs}ms")
        } catch (e: Exception) {
            ActionResult(isSuccess = false, message = "Failed to vibrate: ${e.message}", error = e)
        }
    }

    fun executePlaySound(soundType: SoundPlayType): ActionResult {
        val soundUri = when (soundType) {
            SoundPlayType.NOTIFICATION -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            SoundPlayType.RINGTONE -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            SoundPlayType.ALARM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        } ?: return ActionResult(isSuccess = false, message = "Default ${soundType.name.lowercase()} sound URI not found")

        return try {
            val ringtone = RingtoneManager.getRingtone(context, soundUri)
            ringtone?.play()
            ActionResult(isSuccess = true, message = "Playing ${soundType.name.lowercase()} sound")
        } catch (e: Exception) {
            ActionResult(isSuccess = false, message = "Failed to play sound: ${e.message}", error = e)
        }
    }

    fun executeAlarmClock(
        subType: AlarmClockSubType,
        hour: Int,
        minute: Int,
        timerSeconds: Int,
        message: String
    ): ActionResult {
        return when (subType) {
            AlarmClockSubType.SET_ALARM -> {
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    putExtra(AlarmClock.EXTRA_MESSAGE, message)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = String.format("Alarm set for %02d:%02d: \"$message\"", hour, minute))
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to set alarm: ${e.message}", error = e)
                }
            }
            AlarmClockSubType.SET_TIMER -> {
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, timerSeconds.coerceAtLeast(1))
                    putExtra(AlarmClock.EXTRA_MESSAGE, message)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Timer set for ${timerSeconds}s: \"$message\"")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to set timer: ${e.message}", error = e)
                }
            }
        }
    }

    suspend fun executeLocationAction(
        subType: LocationActionType,
        destinationLatitude: Double?,
        destinationLongitude: Double?,
        destinationLabel: String?
    ): ActionResult {
        return when (subType) {
            LocationActionType.NOTIFY_CURRENT_LOCATION -> {
                try {
                    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
                    val location = locationManager?.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                        ?: locationManager?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)

                    if (location != null) {
                        val text = "Current location: ${String.format(java.util.Locale.US, "%.5f, %.5f", location.latitude, location.longitude)} (±${location.accuracy.toInt()}m)"
                        notificationHandler.showNotification("Location Alert", text, emptyList())
                        ActionResult(isSuccess = true, message = "Posted notification with coordinates: $text")
                    } else {
                        ActionResult(isSuccess = false, message = "Could not retrieve current location fix (location service returned null)")
                    }
                } catch (e: SecurityException) {
                    ActionResult(isSuccess = false, message = "Location permission is required to retrieve location", error = e)
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to retrieve location: ${e.message}", error = e)
                }
            }
            LocationActionType.OPEN_MAP_CURRENT -> {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Opened maps application at current position")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "No maps application available to handle geo intent: ${e.message}", error = e)
                }
            }
            LocationActionType.NAVIGATE_TO_DESTINATION -> {
                if (destinationLatitude == null || destinationLongitude == null) {
                    return ActionResult(isSuccess = false, message = "Destination coordinates not configured for navigation")
                }
                val label = destinationLabel ?: "Destination"
                val uri = Uri.parse("google.navigation:q=$destinationLatitude,$destinationLongitude")
                val fallbackUri = Uri.parse("geo:$destinationLatitude,$destinationLongitude?q=$destinationLatitude,$destinationLongitude($label)")

                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Started navigation to $label ($destinationLatitude, $destinationLongitude)")
                } catch (e: Exception) {
                    try {
                        val fallbackIntent = Intent(Intent.ACTION_VIEW, fallbackUri).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(fallbackIntent)
                        ActionResult(isSuccess = true, message = "Opened map destination for $label")
                    } catch (ex: Exception) {
                        ActionResult(isSuccess = false, message = "Failed to launch maps: ${ex.message}", error = ex)
                    }
                }
            }
        }
    }

    suspend fun showToast(message: String): ActionResult {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
        return ActionResult(isSuccess = true, message = "Toast displayed: \"$message\"")
    }
}
