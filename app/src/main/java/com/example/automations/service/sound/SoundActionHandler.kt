package com.example.automations.service.sound

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.SoundMode
import com.example.automations.util.PermissionHelper

class SoundActionHandler(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun executeSoundMode(mode: SoundMode): ActionResult {
        return try {
            when (mode) {
                SoundMode.SILENT -> {
                    if (!PermissionHelper.hasNotificationPolicyAccess(context)) {
                        return ActionResult(
                            isSuccess = false,
                            message = "Do Not Disturb (Notification Policy) access is required for Silent mode. Please grant permission in Settings."
                        )
                    }
                    audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
                    ActionResult(isSuccess = true, message = "Sound mode set to Silent")
                }
                SoundMode.VIBRATE -> {
                    if (!PermissionHelper.hasNotificationPolicyAccess(context)) {
                        return ActionResult(
                            isSuccess = false,
                            message = "Do Not Disturb (Notification Policy) access is required for Vibrate mode. Please grant permission in Settings."
                        )
                    }
                    audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    ActionResult(isSuccess = true, message = "Sound mode set to Vibrate")
                }
                SoundMode.RING -> {
                    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    ActionResult(isSuccess = true, message = "Sound mode set to Ring (Normal)")
                }
            }
        } catch (e: SecurityException) {
            Log.e("SoundActionHandler", "SecurityException changing sound mode to $mode", e)
            ActionResult(
                isSuccess = false,
                message = "Permission error: ${e.localizedMessage ?: "Cannot change sound mode without Do Not Disturb access"}",
                error = e
            )
        } catch (e: Exception) {
            Log.e("SoundActionHandler", "Unexpected error changing sound mode to $mode", e)
            ActionResult(
                isSuccess = false,
                message = "Failed to change sound mode: ${e.localizedMessage ?: "Unknown error"}",
                error = e
            )
        }
    }

    fun getCurrentRingerMode(): SoundMode {
        return when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> SoundMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> SoundMode.VIBRATE
            else -> SoundMode.RING
        }
    }
}
