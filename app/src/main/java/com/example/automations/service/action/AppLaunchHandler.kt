package com.example.automations.service.action

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.GestureType
import com.example.automations.domain.model.GlobalActionType
import com.example.automations.service.accessibility.AutomationAccessibilityService
import kotlinx.coroutines.delay

class AppLaunchHandler(private val context: Context) {

    fun executeLaunch(
        packageName: String?,
        urlOrDeepLink: String?,
        settingsScreen: String?
    ): ActionResult {
        return when {
            !packageName.isNullOrBlank() -> {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName.trim())
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(launchIntent)
                        ActionResult(isSuccess = true, message = "Launched app: $packageName")
                    } catch (e: Exception) {
                        ActionResult(isSuccess = false, message = "Failed to launch app $packageName: ${e.message}", error = e)
                    }
                } else {
                    ActionResult(isSuccess = false, message = "App with package \"$packageName\" is not installed or has no launchable activity")
                }
            }
            !urlOrDeepLink.isNullOrBlank() -> {
                try {
                    val raw = urlOrDeepLink.trim()
                    val uri = if (!raw.startsWith("http://") && !raw.startsWith("https://") && !raw.contains("://")) {
                        Uri.parse("https://$raw")
                    } else {
                        Uri.parse(raw)
                    }
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Opened link: $urlOrDeepLink")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to open link \"$urlOrDeepLink\": ${e.message}", error = e)
                }
            }
            !settingsScreen.isNullOrBlank() -> {
                val intent = when (settingsScreen.uppercase()) {
                    "WIFI" -> Intent(Settings.ACTION_WIFI_SETTINGS)
                    "BLUETOOTH" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                    "SOUND" -> Intent(Settings.ACTION_SOUND_SETTINGS)
                    "DISPLAY" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
                    "LOCATION" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    "ACCESSIBILITY" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    "NOTIFICATIONS" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    "APP_DETAILS" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    else -> Intent(Settings.ACTION_SETTINGS)
                }.apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    context.startActivity(intent)
                    ActionResult(isSuccess = true, message = "Opened $settingsScreen settings")
                } catch (e: Exception) {
                    ActionResult(isSuccess = false, message = "Failed to open settings: ${e.message}", error = e)
                }
            }
            else -> ActionResult(isSuccess = false, message = "No target package, URL, or settings screen configured")
        }
    }

    fun executeGlobalAction(actionType: GlobalActionType): ActionResult {
        val service = AutomationAccessibilityService.instance
            ?: return ActionResult(
                isSuccess = false,
                message = "Accessibility Service is not enabled. Please enable Automations Accessibility Service in Android Settings to perform navigation actions."
            )

        val globalActionId = when (actionType) {
            GlobalActionType.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            GlobalActionType.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            GlobalActionType.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            GlobalActionType.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            GlobalActionType.SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
                } else {
                    return ActionResult(isSuccess = false, message = "Accessibility screenshot requires Android 9.0+")
                }
            }
        }

        val performed = service.performGlobalAction(globalActionId)
        return if (performed) {
            ActionResult(isSuccess = true, message = "Performed accessibility action: ${actionType.name}")
        } else {
            ActionResult(isSuccess = false, message = "Failed to perform accessibility action: ${actionType.name}")
        }
    }

    suspend fun executeGesture(
        gestureType: GestureType,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long,
        textToEnter: String?
    ): ActionResult {
        val service = AutomationAccessibilityService.instance
            ?: return ActionResult(
                isSuccess = false,
                message = "Accessibility Service is not enabled. Please enable Automations Accessibility Service in Android Settings to perform screen gestures."
            )

        return when (gestureType) {
            GestureType.TAP -> {
                val success = service.performGesture(startX, startY, startX, startY, 100L)
                if (success) ActionResult(isSuccess = true, message = "Tapped screen at (${startX.toInt()}, ${startY.toInt()})")
                else ActionResult(isSuccess = false, message = "Tap gesture failed or was cancelled")
            }
            GestureType.DOUBLE_TAP -> {
                val tap1 = service.performGesture(startX, startY, startX, startY, 80L)
                delay(120L)
                val tap2 = service.performGesture(startX, startY, startX, startY, 80L)
                if (tap1 && tap2) ActionResult(isSuccess = true, message = "Double-tapped screen at (${startX.toInt()}, ${startY.toInt()})")
                else ActionResult(isSuccess = false, message = "Double tap gesture failed")
            }
            GestureType.LONG_PRESS -> {
                val success = service.performGesture(startX, startY, startX, startY, 800L)
                if (success) ActionResult(isSuccess = true, message = "Long pressed at (${startX.toInt()}, ${startY.toInt()})")
                else ActionResult(isSuccess = false, message = "Long press gesture failed")
            }
            GestureType.SWIPE -> {
                val success = service.performGesture(startX, startY, endX, endY, durationMs)
                if (success) ActionResult(isSuccess = true, message = "Swiped from (${startX.toInt()}, ${startY.toInt()}) to (${endX.toInt()}, ${endY.toInt()})")
                else ActionResult(isSuccess = false, message = "Swipe gesture failed")
            }
            GestureType.ENTER_TEXT -> {
                // Focus target node text replacement where accessible
                val rootNode = service.rootInActiveWindow
                val focusedNode = rootNode?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                if (focusedNode != null && !textToEnter.isNullOrEmpty()) {
                    val arguments = android.os.Bundle().apply {
                        putCharSequence(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                            textToEnter
                        )
                    }
                    val set = focusedNode.performAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,
                        arguments
                    )
                    if (set) ActionResult(isSuccess = true, message = "Entered text into focused field: \"$textToEnter\"")
                    else ActionResult(isSuccess = false, message = "Failed to set text into focused input field")
                } else {
                    ActionResult(isSuccess = false, message = "No focused accessible text input field found on screen")
                }
            }
        }
    }
}
