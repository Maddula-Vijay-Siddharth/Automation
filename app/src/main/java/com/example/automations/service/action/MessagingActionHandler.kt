package com.example.automations.service.action

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.MessageAppType
import com.example.automations.domain.model.SmsSubType
import java.net.URLEncoder

class MessagingActionHandler(private val context: Context) {

    fun executeSms(
        subType: SmsSubType,
        phoneNumber: String,
        contactName: String?,
        messageText: String
    ): ActionResult {
        val targetNumber = phoneNumber.trim()
        val displayName = contactName ?: targetNumber

        return when (subType) {
            SmsSubType.COMPOSE -> {
                val uri = if (targetNumber.isNotEmpty()) Uri.parse("smsto:$targetNumber") else Uri.parse("smsto:")
                val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                    putExtra("sms_body", messageText)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Opened messaging app to compose SMS to $displayName")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to open SMS app: ${e.message}", error = e)
                }
            }
            SmsSubType.DIRECT_SEND -> {
                if (targetNumber.isEmpty()) {
                    return ActionResult(isSuccess = false, message = "Phone number is empty for direct SMS")
                }

                val hasSmsPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.SEND_SMS
                ) == PackageManager.PERMISSION_GRANTED

                if (!hasSmsPermission) {
                    return ActionResult(
                        isSuccess = false,
                        message = "Direct SMS requires SEND_SMS permission. Please grant SMS permission in Settings or use Compose mode."
                    )
                }

                try {
                    @Suppress("DEPRECATION")
                    val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.getSystemService(SmsManager::class.java)
                    } else {
                        SmsManager.getDefault()
                    }

                    val parts = smsManager.divideMessage(messageText)
                    if (parts.size > 1) {
                        smsManager.sendMultipartTextMessage(targetNumber, null, parts, null, null)
                    } else {
                        smsManager.sendTextMessage(targetNumber, null, messageText, null, null)
                    }
                    ActionResult(isSuccess = true, message = "Direct SMS successfully dispatched to $displayName")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to send SMS directly: ${e.message}", error = e)
                }
            }
        }
    }

    fun executeMessageApp(
        appType: MessageAppType,
        phoneNumber: String?,
        messageText: String
    ): ActionResult {
        return when (appType) {
            MessageAppType.WHATSAPP -> {
                val cleanPhone = phoneNumber?.replace(Regex("[^0-9+]"), "")?.removePrefix("+") ?: ""
                val url = if (cleanPhone.isNotEmpty()) {
                    "https://api.whatsapp.com/send?phone=$cleanPhone&text=${URLEncoder.encode(messageText, "UTF-8")}"
                } else {
                    "https://api.whatsapp.com/send?text=${URLEncoder.encode(messageText, "UTF-8")}"
                }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Opened WhatsApp with prefilled message")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "WhatsApp is not installed or cannot open link: ${e.message}", error = e)
                }
            }
            MessageAppType.SIGNAL -> {
                val cleanPhone = phoneNumber?.replace(Regex("[^0-9+]"), "") ?: ""
                val url = if (cleanPhone.isNotEmpty()) {
                    "https://signal.me/#p/$cleanPhone"
                } else {
                    "https://signal.me"
                }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Opened Signal conversation link")
                } catch (e: Exception) {
                    // Fallback to share intent targeted at Signal
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, messageText)
                        `package` = "org.thoughtcrime.securesms"
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    try {
                        context.startActivity(shareIntent)
                        ActionResult(isSuccess = true, message = "Shared message to Signal")
                    } catch (ex: Exception) {
                        ActionResult(isSuccess = false, message = "Signal is not installed or could not be opened: ${ex.message}", error = ex)
                    }
                }
            }
            MessageAppType.SHARE_SHEET -> {
                val sendIntent = Intent().apply {
                    action = Intent.ACTION_SEND
                    putExtra(Intent.EXTRA_TEXT, messageText)
                    type = "text/plain"
                }
                val shareIntent = Intent.createChooser(sendIntent, "Share via").apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(shareIntent)
                    ActionResult(isSuccess = true, message = "Opened system share sheet")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to launch share sheet: ${e.message}", error = e)
                }
            }
        }
    }
}
