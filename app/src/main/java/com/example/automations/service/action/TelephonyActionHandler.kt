package com.example.automations.service.action

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.CallSubType

class TelephonyActionHandler(private val context: Context) {

    fun executeCall(subType: CallSubType, phoneNumber: String?, contactName: String?): ActionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val targetNumber = phoneNumber?.trim() ?: ""

        return when (subType) {
            CallSubType.OPEN_DIALER -> {
                val uri = if (targetNumber.isNotEmpty()) Uri.parse("tel:$targetNumber") else Uri.parse("tel:")
                val intent = Intent(Intent.ACTION_DIAL, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Opened dialer for ${contactName ?: targetNumber}")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to open dialer: ${e.message}", error = e)
                }
            }
            CallSubType.DIRECT_CALL -> {
                if (targetNumber.isEmpty()) {
                    return ActionResult(isSuccess = false, message = "No phone number specified for call")
                }
                val hasPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CALL_PHONE
                ) == PackageManager.PERMISSION_GRANTED

                if (!hasPermission) {
                    return ActionResult(
                        isSuccess = false,
                        message = "Direct call requires CALL_PHONE permission. Please enable Phone permission in Settings."
                    )
                }

                val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$targetNumber")).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Direct call placed to ${contactName ?: targetNumber}")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to place call: ${e.message}", error = e)
                }
            }
            CallSubType.MUTE_MIC -> {
                if (audioManager == null) {
                    ActionResult(isSuccess = false, message = "Audio service not available")
                } else {
                    audioManager.isMicrophoneMute = true
                    ActionResult(isSuccess = true, message = "Microphone muted")
                }
            }
            CallSubType.UNMUTE_MIC -> {
                if (audioManager == null) {
                    ActionResult(isSuccess = false, message = "Audio service not available")
                } else {
                    audioManager.isMicrophoneMute = false
                    ActionResult(isSuccess = true, message = "Microphone unmuted")
                }
            }
            CallSubType.SPEAKERPHONE_ON -> {
                if (audioManager == null) {
                    ActionResult(isSuccess = false, message = "Audio service not available")
                } else {
                    audioManager.isSpeakerphoneOn = true
                    ActionResult(isSuccess = true, message = "Speakerphone turned on")
                }
            }
            CallSubType.SPEAKERPHONE_OFF -> {
                if (audioManager == null) {
                    ActionResult(isSuccess = false, message = "Audio service not available")
                } else {
                    audioManager.isSpeakerphoneOn = false
                    ActionResult(isSuccess = true, message = "Speakerphone turned off")
                }
            }
            CallSubType.END_CALL -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    val hasAnswerPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ANSWER_PHONE_CALLS
                    ) == PackageManager.PERMISSION_GRANTED

                    if (telecomManager != null && hasAnswerPermission) {
                        try {
                            val ended = telecomManager.endCall()
                            if (ended) ActionResult(isSuccess = true, message = "Call ended via Telecom API")
                            else ActionResult(isSuccess = false, message = "No active call found to end")
                        } catch (e: Exception) {
                            ActionResult(isSuccess = false, message = "Failed to end call: ${e.message}", error = e)
                        }
                    } else {
                        ActionResult(isSuccess = false, message = "Ending calls requires ANSWER_PHONE_CALLS permission or Telecom call control")
                    }
                } else {
                    ActionResult(isSuccess = false, message = "Direct endCall is not supported on Android < 9 without system telephony privileges")
                }
            }
            CallSubType.ANSWER_CALL -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                    val hasAnswerPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ANSWER_PHONE_CALLS
                    ) == PackageManager.PERMISSION_GRANTED

                    if (telecomManager != null && hasAnswerPermission) {
                        try {
                            telecomManager.acceptRingingCall()
                            ActionResult(isSuccess = true, message = "Incoming call answered via Telecom API")
                        } catch (e: Exception) {
                            ActionResult(isSuccess = false, message = "Failed to answer call: ${e.message}", error = e)
                        }
                    } else {
                        ActionResult(isSuccess = false, message = "Answering calls requires ANSWER_PHONE_CALLS permission")
                    }
                } else {
                    ActionResult(isSuccess = false, message = "Direct call answering requires Android 8.0+")
                }
            }
        }
    }
}
