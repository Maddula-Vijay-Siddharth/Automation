package com.example.automations.domain.model

import kotlinx.coroutines.delay

enum class ActionType {
    SOUND_MODE,
    NOTIFICATION,
    DELAY,
    SETTING,
    CALL,
    SMS,
    MESSAGE_APP,
    LAUNCH_APP,
    ACCESSIBILITY_GLOBAL,
    GESTURE,
    VOLUME,
    VIBRATE,
    PLAY_SOUND,
    LOCATION_ACTION,
    ALARM_CLOCK,
    AUTOMATION_CONTROL,
    SHOW_TOAST
}

enum class SoundMode {
    SILENT,
    VIBRATE,
    RING
}

enum class SettingType {
    WIFI,
    BLUETOOTH
}

enum class CallSubType {
    OPEN_DIALER,
    DIRECT_CALL,
    MUTE_MIC,
    UNMUTE_MIC,
    SPEAKERPHONE_ON,
    SPEAKERPHONE_OFF,
    END_CALL,
    ANSWER_CALL
}

enum class SmsSubType {
    COMPOSE,
    DIRECT_SEND
}

enum class MessageAppType {
    WHATSAPP,
    SIGNAL,
    SHARE_SHEET
}

enum class GlobalActionType {
    BACK,
    HOME,
    NOTIFICATIONS,
    RECENTS,
    SCREENSHOT
}

enum class GestureType {
    TAP,
    DOUBLE_TAP,
    LONG_PRESS,
    SWIPE,
    ENTER_TEXT
}

enum class VolumeStreamType {
    RING,
    MEDIA,
    NOTIFICATION,
    ALARM
}

enum class SoundPlayType {
    NOTIFICATION,
    RINGTONE,
    ALARM
}

enum class LocationActionType {
    NOTIFY_CURRENT_LOCATION,
    OPEN_MAP_CURRENT,
    NAVIGATE_TO_DESTINATION
}

enum class AlarmClockSubType {
    SET_ALARM,
    SET_TIMER
}

enum class AutomationControlSubType {
    ENABLE,
    DISABLE,
    RUN_NOW
}

data class ActionResult(
    val isSuccess: Boolean,
    val message: String,
    val error: Throwable? = null
)

interface Action {
    val type: ActionType
    fun description(): String
    suspend fun execute(context: ExecutionContext): ActionResult
}

/**
 * Executes requested sound profile change.
 */
class SoundModeAction(
    val targetMode: SoundMode,
    private val executor: (SoundMode) -> ActionResult = { ActionResult(isSuccess = true, message = "Set sound mode to $it") }
) : Action {
    override val type: ActionType = ActionType.SOUND_MODE

    override fun description(): String {
        return "Set sound mode to ${targetMode.name.lowercase().replaceFirstChar { it.uppercase() }}"
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor(targetMode)
    }
}

enum class NotificationButtonType {
    DIAL,
    DISMISS
}

data class NotificationButton(
    val id: String = java.util.UUID.randomUUID().toString(),
    val label: String,
    val actionType: NotificationButtonType = NotificationButtonType.DIAL,
    val phoneNumber: String? = null,
    val contactName: String? = null
)

/**
 * Posts a notification to the user, optionally with interactive action buttons.
 */
class NotificationAction(
    val title: String,
    val message: String,
    val buttons: List<NotificationButton> = emptyList(),
    private val executor: ((String, String, List<NotificationButton>) -> ActionResult)? = null
) : Action {

    constructor(
        title: String,
        message: String,
        legacyExecutor: ((String, String) -> ActionResult)?
    ) : this(
        title = title,
        message = message,
        buttons = emptyList(),
        executor = if (legacyExecutor != null) { t, m, _ -> legacyExecutor(t, m) } else null
    )

    override val type: ActionType = ActionType.NOTIFICATION

    override fun description(): String {
        val buttonDesc = if (buttons.isNotEmpty()) {
            " with button " + buttons.joinToString(", ") { "\"${it.label}\"" }
        } else ""
        return "Show notification: \"$title\"$buttonDesc"
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(title, message, buttons)
            ?: ActionResult(isSuccess = true, message = "Notification posted: $title")
    }
}

/**
 * Non-blocking delay in automation sequence.
 */
class DelayAction(
    val durationSeconds: Int
) : Action {
    override val type: ActionType = ActionType.DELAY

    override fun description(): String {
        return "Wait $durationSeconds seconds"
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        val clamped = durationSeconds.coerceIn(1, 3600)
        delay(clamped * 1000L)
        return ActionResult(isSuccess = true, message = "Waited $clamped seconds")
    }
}

/**
 * Handles device setting toggle where permitted or guides user.
 */
class SettingAction(
    val settingType: SettingType,
    val targetState: Boolean,
    private val executor: ((SettingType, Boolean) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.SETTING

    override fun description(): String {
        val stateStr = if (targetState) "on" else "off"
        return "Turn ${settingType.name.lowercase()} $stateStr"
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(settingType, targetState)
            ?: ActionResult(isSuccess = true, message = "${settingType.name} setting request processed")
    }
}

/**
 * Calling & Telephony actions.
 */
class CallAction(
    val subType: CallSubType,
    val phoneNumber: String? = null,
    val contactName: String? = null,
    private val executor: (suspend (CallSubType, String?, String?) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.CALL

    override fun description(): String {
        val target = if (!contactName.isNullOrBlank()) contactName else (phoneNumber ?: "unknown")
        return when (subType) {
            CallSubType.OPEN_DIALER -> if (phoneNumber != null) "Open dialer for $target" else "Open dialer"
            CallSubType.DIRECT_CALL -> "Direct call to $target"
            CallSubType.MUTE_MIC -> "Mute microphone"
            CallSubType.UNMUTE_MIC -> "Unmute microphone"
            CallSubType.SPEAKERPHONE_ON -> "Turn speakerphone on"
            CallSubType.SPEAKERPHONE_OFF -> "Turn speakerphone off"
            CallSubType.END_CALL -> "End active call"
            CallSubType.ANSWER_CALL -> "Answer incoming call"
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(subType, phoneNumber, contactName)
            ?: ActionResult(isSuccess = true, message = "Call action executed: ${description()}")
    }
}

/**
 * SMS Actions.
 */
class SmsAction(
    val subType: SmsSubType,
    val phoneNumber: String,
    val contactName: String? = null,
    val messageText: String,
    private val executor: (suspend (SmsSubType, String, String?, String) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.SMS

    override fun description(): String {
        val target = if (!contactName.isNullOrBlank()) contactName else phoneNumber
        return when (subType) {
            SmsSubType.COMPOSE -> "Compose SMS to $target: \"$messageText\""
            SmsSubType.DIRECT_SEND -> "Send SMS to $target: \"$messageText\""
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(subType, phoneNumber, contactName, messageText)
            ?: ActionResult(isSuccess = true, message = "SMS action executed: ${description()}")
    }
}

/**
 * Messaging App & Share Sheet Actions (WhatsApp, Signal, Share).
 */
class MessageAppAction(
    val appType: MessageAppType,
    val phoneNumber: String? = null,
    val messageText: String,
    private val executor: (suspend (MessageAppType, String?, String) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.MESSAGE_APP

    override fun description(): String {
        return when (appType) {
            MessageAppType.WHATSAPP -> "Send WhatsApp message to ${phoneNumber ?: "recipient"}: \"$messageText\""
            MessageAppType.SIGNAL -> "Send Signal message: \"$messageText\""
            MessageAppType.SHARE_SHEET -> "Share text via system share sheet: \"$messageText\""
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(appType, phoneNumber, messageText)
            ?: ActionResult(isSuccess = true, message = "Messaging app action executed: ${description()}")
    }
}

/**
 * Launch Application, URL, Deep Link, or System Settings.
 */
class LaunchAppAction(
    val packageName: String? = null,
    val appName: String? = null,
    val urlOrDeepLink: String? = null,
    val settingsScreen: String? = null,
    private val executor: (suspend (String?, String?, String?) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.LAUNCH_APP

    override fun description(): String {
        return when {
            !packageName.isNullOrBlank() -> "Open app: ${appName ?: packageName}"
            !urlOrDeepLink.isNullOrBlank() -> "Open URL/link: $urlOrDeepLink"
            !settingsScreen.isNullOrBlank() -> "Open $settingsScreen settings"
            else -> "Launch application"
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(packageName, urlOrDeepLink, settingsScreen)
            ?: ActionResult(isSuccess = true, message = "App launch executed: ${description()}")
    }
}

/**
 * Global Navigation Actions executed via Accessibility Service.
 */
class GlobalAccessibilityAction(
    val actionType: GlobalActionType,
    private val executor: (suspend (GlobalActionType) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.ACCESSIBILITY_GLOBAL

    override fun description(): String {
        return when (actionType) {
            GlobalActionType.BACK -> "Press Back button"
            GlobalActionType.HOME -> "Press Home button"
            GlobalActionType.NOTIFICATIONS -> "Open notifications panel"
            GlobalActionType.RECENTS -> "Open recent apps"
            GlobalActionType.SCREENSHOT -> "Take screenshot"
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(actionType)
            ?: ActionResult(isSuccess = true, message = "Global navigation executed: ${description()}")
    }
}

/**
 * Screen Gestures simulated via Accessibility Service.
 */
class GestureAction(
    val gestureType: GestureType,
    val startX: Float = 0f,
    val startY: Float = 0f,
    val endX: Float = 0f,
    val endY: Float = 0f,
    val durationMs: Long = 300L,
    val textToEnter: String? = null,
    private val executor: (suspend (GestureType, Float, Float, Float, Float, Long, String?) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.GESTURE

    override fun description(): String {
        return when (gestureType) {
            GestureType.TAP -> "Tap screen at (${startX.toInt()}, ${startY.toInt()})"
            GestureType.DOUBLE_TAP -> "Double tap screen at (${startX.toInt()}, ${startY.toInt()})"
            GestureType.LONG_PRESS -> "Long press at (${startX.toInt()}, ${startY.toInt()})"
            GestureType.SWIPE -> "Swipe from (${startX.toInt()}, ${startY.toInt()}) to (${endX.toInt()}, ${endY.toInt()}) in ${durationMs}ms"
            GestureType.ENTER_TEXT -> "Enter text: \"${textToEnter ?: ""}\""
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(gestureType, startX, startY, endX, endY, durationMs, textToEnter)
            ?: ActionResult(isSuccess = true, message = "Gesture executed: ${description()}")
    }
}

/**
 * Volume level adjustments.
 */
class VolumeAction(
    val streamType: VolumeStreamType,
    val volumePercent: Int, // 0..100
    private val executor: (suspend (VolumeStreamType, Int) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.VOLUME

    override fun description(): String {
        return "Set ${streamType.name.lowercase()} volume to $volumePercent%"
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(streamType, volumePercent.coerceIn(0, 100))
            ?: ActionResult(isSuccess = true, message = "Volume set: ${description()}")
    }
}

/**
 * Device vibration.
 */
class VibrateAction(
    val durationMs: Long = 500L,
    private val executor: (suspend (Long) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.VIBRATE

    override fun description(): String {
        return "Vibrate device for ${durationMs}ms"
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(durationMs)
            ?: ActionResult(isSuccess = true, message = "Vibrated device for ${durationMs}ms")
    }
}

/**
 * System sound playback.
 */
class PlaySoundAction(
    val soundType: SoundPlayType,
    private val executor: (suspend (SoundPlayType) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.PLAY_SOUND

    override fun description(): String {
        return "Play ${soundType.name.lowercase()} sound"
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(soundType)
            ?: ActionResult(isSuccess = true, message = "Played ${soundType.name.lowercase()} sound")
    }
}

/**
 * Location Actions (retrieve & notify, open map, navigate).
 */
class LocationAction(
    val subType: LocationActionType,
    val destinationLatitude: Double? = null,
    val destinationLongitude: Double? = null,
    val destinationLabel: String? = null,
    private val executor: (suspend (LocationActionType, Double?, Double?, String?) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.LOCATION_ACTION

    override fun description(): String {
        return when (subType) {
            LocationActionType.NOTIFY_CURRENT_LOCATION -> "Show notification with current location"
            LocationActionType.OPEN_MAP_CURRENT -> "Open maps at current location"
            LocationActionType.NAVIGATE_TO_DESTINATION -> "Start navigation to ${destinationLabel ?: "destination"}"
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(subType, destinationLatitude, destinationLongitude, destinationLabel)
            ?: ActionResult(isSuccess = true, message = "Location action executed: ${description()}")
    }
}

/**
 * Alarms & Timers Clock Actions.
 */
class AlarmClockAction(
    val subType: AlarmClockSubType,
    val hour: Int = 7,
    val minute: Int = 0,
    val timerSeconds: Int = 60,
    val message: String = "Automation Alarm",
    private val executor: (suspend (AlarmClockSubType, Int, Int, Int, String) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.ALARM_CLOCK

    override fun description(): String {
        return when (subType) {
            AlarmClockSubType.SET_ALARM -> String.format("Set alarm for %02d:%02d (\"$message\")", hour, minute)
            AlarmClockSubType.SET_TIMER -> "Set timer for ${timerSeconds}s (\"$message\")"
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(subType, hour, minute, timerSeconds, message)
            ?: ActionResult(isSuccess = true, message = "Clock action executed: ${description()}")
    }
}

/**
 * Automation Control (Enable/Disable/Run another automation).
 */
class AutomationControlAction(
    val subType: AutomationControlSubType,
    val targetAutomationId: String,
    val targetAutomationName: String? = null,
    private val executor: (suspend (AutomationControlSubType, String) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.AUTOMATION_CONTROL

    override fun description(): String {
        val target = targetAutomationName ?: targetAutomationId
        return when (subType) {
            AutomationControlSubType.ENABLE -> "Enable automation: \"$target\""
            AutomationControlSubType.DISABLE -> "Disable automation: \"$target\""
            AutomationControlSubType.RUN_NOW -> "Run automation: \"$target\""
        }
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(subType, targetAutomationId)
            ?: ActionResult(isSuccess = true, message = "Automation control executed: ${description()}")
    }
}

/**
 * In-app Toast / Notification feedback.
 */
class ShowToastAction(
    val message: String,
    private val executor: (suspend (String) -> ActionResult)? = null
) : Action {
    override val type: ActionType = ActionType.SHOW_TOAST

    override fun description(): String {
        return "Show on-screen message: \"$message\""
    }

    override suspend fun execute(context: ExecutionContext): ActionResult {
        return executor?.invoke(message)
            ?: ActionResult(isSuccess = true, message = "Toast displayed: \"$message\"")
    }
}
