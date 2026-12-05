package com.example.automations.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.automations.data.repository.AutomationRepository
import com.example.automations.data.repository.AutomationRepositoryContract
import com.example.automations.domain.model.Action
import com.example.automations.domain.model.AlarmClockAction
import com.example.automations.domain.model.AlarmClockSubType
import com.example.automations.domain.model.AppForegroundCondition
import com.example.automations.domain.model.Automation
import com.example.automations.domain.model.BatteryLevelCondition
import com.example.automations.domain.model.BatteryTrigger
import com.example.automations.domain.model.BluetoothConnectedCondition
import com.example.automations.domain.model.BluetoothTrigger
import com.example.automations.domain.model.CallAction
import com.example.automations.domain.model.CallSubType
import com.example.automations.domain.model.ChargingStateCondition
import com.example.automations.domain.model.Condition
import com.example.automations.domain.model.DayOfWeekCondition
import com.example.automations.domain.model.DelayAction
import com.example.automations.domain.model.DeviceStateType
import com.example.automations.domain.model.DeviceStateTrigger
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GeofenceTrigger
import com.example.automations.domain.model.GestureAction
import com.example.automations.domain.model.GestureType
import com.example.automations.domain.model.GlobalAccessibilityAction
import com.example.automations.domain.model.GlobalActionType
import com.example.automations.domain.model.LaunchAppAction
import com.example.automations.domain.model.LocationAction
import com.example.automations.domain.model.LocationActionType
import com.example.automations.domain.model.LocationStateCondition
import com.example.automations.domain.model.MessageAppAction
import com.example.automations.domain.model.MessageAppType
import com.example.automations.domain.model.NotificationAction
import com.example.automations.domain.model.NotificationTrigger
import com.example.automations.domain.model.PlaySoundAction
import com.example.automations.domain.model.ScreenStateCondition
import com.example.automations.domain.model.ShowToastAction
import com.example.automations.domain.model.SmsAction
import com.example.automations.domain.model.SmsSubType
import com.example.automations.domain.model.SoundMode
import com.example.automations.domain.model.SoundModeAction
import com.example.automations.domain.model.SoundPlayType
import com.example.automations.domain.model.TimeRangeCondition
import com.example.automations.domain.model.TimeTrigger
import com.example.automations.domain.model.Trigger
import com.example.automations.domain.model.TriggerType
import com.example.automations.domain.model.VibrateAction
import com.example.automations.domain.model.VolumeAction
import com.example.automations.domain.model.VolumeStreamType
import com.example.automations.domain.model.WifiConnectedCondition
import com.example.automations.domain.model.WifiTrigger
import com.example.automations.util.AutomationSummaryHelper
import com.example.automations.util.WifiHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class CreateEditUiState(
    val id: String = UUID.randomUUID().toString(),
    val isEditMode: Boolean = false,
    val name: String = "",
    val isNameCustomized: Boolean = false,
    val currentStep: Int = 1,
    val selectedTriggerType: TriggerType = TriggerType.GEOFENCE,

    // Geofence trigger fields
    val latitude: Double = 12.9716,
    val longitude: Double = 77.5946,
    val radiusMeters: Float = 250f,
    val radiusPreset: String = "250m", // "100m", "250m", "500m", "1km", "Custom"
    val transitionType: GeofenceTransitionType = GeofenceTransitionType.ENTER,

    // Time trigger fields
    val timeHour: Int = 8,
    val timeMinute: Int = 0,
    val timeDaysOfWeek: Set<Int> = emptySet(),
    val isTimeRecurring: Boolean = true,

    // Wi-Fi trigger fields
    val wifiSsid: String = "",
    val wifiIsConnected: Boolean = true,

    // Bluetooth trigger fields
    val bluetoothDeviceName: String = "",
    val bluetoothIsConnected: Boolean = true,

    // Battery trigger fields
    val batteryThresholdPercent: Int? = null,
    val batteryIsCharging: Boolean? = true,

    // Device State trigger fields
    val deviceStateType: DeviceStateType = DeviceStateType.SCREEN_ON,

    // Notification trigger fields
    val notificationPackage: String = "",
    val notificationTitleKeyword: String = "",
    val notificationTextKeyword: String = "",

    // Conditions
    val conditionDaysOfWeek: Set<Int> = emptySet(),
    val conditionHasTimeRange: Boolean = false,
    val conditionStartHour: Int = 9,
    val conditionStartMinute: Int = 0,
    val conditionEndHour: Int = 17,
    val conditionEndMinute: Int = 0,
    val conditionHasBatteryLevel: Boolean = false,
    val conditionBatteryMin: Int? = null,
    val conditionBatteryMax: Int? = null,
    val conditionHasCharging: Boolean = false,
    val conditionRequireCharging: Boolean = true,
    val conditionHasWifi: Boolean = false,
    val conditionWifiRequireConnected: Boolean = true,
    val conditionWifiSsid: String = "",
    val conditionHasBluetooth: Boolean = false,
    val conditionBluetoothRequireConnected: Boolean = true,
    val conditionHasLocation: Boolean = false,
    val conditionLocationLat: Double = 12.9716,
    val conditionLocationLng: Double = 77.5946,
    val conditionLocationRadius: Float = 250f,
    val conditionLocationInside: Boolean = true,
    val conditionHasScreen: Boolean = false,
    val conditionScreenOn: Boolean = true,

    // Actions
    val actionSoundEnabled: Boolean = true,
    val soundMode: SoundMode = SoundMode.SILENT,
    val actionNotificationEnabled: Boolean = false,
    val notificationTitle: String = "Automation triggered",
    val notificationMessage: String = "Action completed",
    val actionDelayEnabled: Boolean = false,
    val delaySeconds: Int = 5,

    // Telephony Actions
    val actionCallEnabled: Boolean = false,
    val callSubType: CallSubType = CallSubType.OPEN_DIALER,
    val callPhoneNumber: String = "",

    // SMS Actions
    val actionSmsEnabled: Boolean = false,
    val smsSubType: SmsSubType = SmsSubType.COMPOSE,
    val smsPhoneNumber: String = "",
    val smsMessage: String = "Hello from Automations",

    // Messaging App Actions
    val actionMessageAppEnabled: Boolean = false,
    val messageAppType: MessageAppType = MessageAppType.WHATSAPP,
    val messageAppRecipient: String = "",
    val messageAppText: String = "Hello from Automations",

    // App Launch Actions
    val actionLaunchAppEnabled: Boolean = false,
    val launchAppPackage: String = "",
    val launchAppUrl: String = "",
    val launchAppSettingsAction: String = "android.settings.SETTINGS",

    // Accessibility Global Actions
    val actionGlobalNavEnabled: Boolean = false,
    val globalNavAction: GlobalActionType = GlobalActionType.HOME,

    // Gesture Actions
    val actionGestureEnabled: Boolean = false,
    val gestureType: GestureType = GestureType.TAP,
    val gestureStartX: Float = 500f,
    val gestureStartY: Float = 500f,
    val gestureEndX: Float = 500f,
    val gestureEndY: Float = 500f,
    val gestureInputText: String = "",

    // Volume Actions
    val actionVolumeEnabled: Boolean = false,
    val volumeStreamType: VolumeStreamType = VolumeStreamType.MEDIA,
    val volumePercent: Int = 50,

    // Vibrate Actions
    val actionVibrateEnabled: Boolean = false,
    val vibrationDurationMs: Long = 500L,

    // Play Sound Actions
    val actionPlaySoundEnabled: Boolean = false,
    val soundPlayType: SoundPlayType = SoundPlayType.NOTIFICATION,

    // Alarm / Timer Actions
    val actionAlarmClockEnabled: Boolean = false,
    val alarmSubType: AlarmClockSubType = AlarmClockSubType.SET_ALARM,
    val alarmHour: Int = 7,
    val alarmMinute: Int = 0,
    val alarmMessage: String = "Wake Up",
    val alarmTimerSeconds: Int = 60,

    // Location Actions
    val actionLocationEnabled: Boolean = false,
    val locationActionType: LocationActionType = LocationActionType.NOTIFY_CURRENT_LOCATION,
    val locationDestLat: Double = 12.9716,
    val locationDestLng: Double = 77.5946,

    // Toast Actions
    val actionShowToastEnabled: Boolean = false,
    val toastMessage: String = "Automation triggered successfully!",

    val cooldownMinutes: Int = 10,
    val isEnabled: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val errorMessage: String? = null
) {
    fun getWhenSummary(): String {
        return when (selectedTriggerType) {
            TriggerType.GEOFENCE -> {
                val act = if (transitionType == GeofenceTransitionType.ENTER) "I arrive at" else "I leave"
                "When $act this location (${radiusMeters.toInt()} m radius)"
            }
            TriggerType.TIME -> {
                val timeStr = String.format(Locale.US, "%02d:%02d", timeHour, timeMinute)
                if (timeDaysOfWeek.isEmpty() || timeDaysOfWeek.size == 7) {
                    "Every day at $timeStr"
                } else {
                    val dayNames = timeDaysOfWeek.sorted().joinToString(", ") {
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
                    "At $timeStr on $dayNames"
                }
            }
            TriggerType.WIFI -> {
                val act = if (wifiIsConnected) "connect to" else "disconnect from"
                val net = if (wifiSsid.isBlank()) "any Wi-Fi" else "Wi-Fi \"$wifiSsid\""
                "When I $act $net"
            }
            TriggerType.BLUETOOTH -> {
                val act = if (bluetoothIsConnected) "connect to" else "disconnect from"
                val dev = if (bluetoothDeviceName.isBlank()) "any Bluetooth device" else "Bluetooth \"$bluetoothDeviceName\""
                "When I $act $dev"
            }
            TriggerType.BATTERY -> {
                when {
                    batteryIsCharging == true -> "When I plug in the charger"
                    batteryIsCharging == false -> "When I unplug the charger"
                    batteryThresholdPercent != null -> "When battery reaches $batteryThresholdPercent%"
                    else -> "When battery state changes"
                }
            }
            TriggerType.DEVICE_STATE -> {
                when (deviceStateType) {
                    DeviceStateType.SCREEN_ON -> "When screen turns on"
                    DeviceStateType.SCREEN_OFF -> "When screen turns off"
                    DeviceStateType.DEVICE_UNLOCKED -> "When phone is unlocked"
                    DeviceStateType.HEADPHONES_PLUGGED -> "When headphones are connected"
                    DeviceStateType.HEADPHONES_UNPLUGGED -> "When headphones are disconnected"
                    DeviceStateType.AIRPLANE_ON -> "When airplane mode is enabled"
                    DeviceStateType.AIRPLANE_OFF -> "When airplane mode is disabled"
                }
            }
            TriggerType.NOTIFICATION -> {
                val pkg = if (notificationPackage.isNotBlank()) " from $notificationPackage" else ""
                val kw = if (notificationTitleKeyword.isNotBlank()) " matching \"$notificationTitleKeyword\"" else ""
                "When notification received$pkg$kw"
            }
            TriggerType.APP -> "When app is opened"
        }
    }

    fun getConditionsSummary(): String {
        val parts = mutableListOf<String>()
        if (conditionDaysOfWeek.isNotEmpty() && conditionDaysOfWeek.size < 7) {
            val days = conditionDaysOfWeek.sorted().joinToString(", ") {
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
            parts.add("on $days")
        }
        if (conditionHasTimeRange) {
            val s = String.format(Locale.US, "%02d:%02d", conditionStartHour, conditionStartMinute)
            val e = String.format(Locale.US, "%02d:%02d", conditionEndHour, conditionEndMinute)
            parts.add("between $s and $e")
        }
        if (conditionHasCharging) {
            parts.add(if (conditionRequireCharging) "phone is charging" else "phone is not charging")
        }
        if (conditionHasWifi) {
            val net = if (conditionWifiSsid.isBlank()) "Wi-Fi" else "Wi-Fi \"$conditionWifiSsid\""
            parts.add(if (conditionWifiRequireConnected) "connected to $net" else "not connected to $net")
        }
        if (conditionHasBluetooth) {
            parts.add(if (conditionBluetoothRequireConnected) "connected to Bluetooth" else "not connected to Bluetooth")
        }
        if (conditionHasLocation) {
            parts.add(if (conditionLocationInside) "inside location area" else "outside location area")
        }
        if (conditionHasScreen) {
            parts.add(if (conditionScreenOn) "screen is on" else "screen is off")
        }
        return if (parts.isEmpty()) "None (runs every time)" else "Only if " + parts.joinToString(" and ")
    }

    fun getThenSummary(): String {
        val list = mutableListOf<String>()
        if (actionSoundEnabled) {
            val mode = when (soundMode) {
                SoundMode.SILENT -> "Silent"
                SoundMode.VIBRATE -> "Vibrate"
                SoundMode.RING -> "Ring"
            }
            list.add("Set sound to $mode")
        }
        if (actionNotificationEnabled) {
            list.add("Show notification \"$notificationTitle\"")
        }
        if (actionCallEnabled) {
            val modeStr = if (callSubType == CallSubType.DIRECT_CALL) "Direct call" else "Open dialer for"
            list.add("$modeStr $callPhoneNumber")
        }
        if (actionSmsEnabled) {
            val modeStr = if (smsSubType == SmsSubType.DIRECT_SEND) "Direct SMS to" else "Compose SMS to"
            list.add("$modeStr $smsPhoneNumber")
        }
        if (actionMessageAppEnabled) {
            list.add("Send via ${messageAppType.name} to $messageAppRecipient")
        }
        if (actionLaunchAppEnabled) {
            val target = when {
                launchAppPackage.isNotBlank() -> "Launch $launchAppPackage"
                launchAppUrl.isNotBlank() -> "Open URL $launchAppUrl"
                else -> "Open Settings"
            }
            list.add(target)
        }
        if (actionGlobalNavEnabled) {
            list.add("Global action ${globalNavAction.name}")
        }
        if (actionGestureEnabled) {
            list.add("Perform ${gestureType.name} gesture")
        }
        if (actionVolumeEnabled) {
            list.add("Set ${volumeStreamType.name} volume to $volumePercent%")
        }
        if (actionVibrateEnabled) {
            list.add("Vibrate device (${vibrationDurationMs}ms)")
        }
        if (actionPlaySoundEnabled) {
            list.add("Play ${soundPlayType.name}")
        }
        if (actionAlarmClockEnabled) {
            val alarmStr = if (alarmSubType == AlarmClockSubType.SET_ALARM) {
                String.format(Locale.US, "Alarm for %02d:%02d", alarmHour, alarmMinute)
            } else {
                "Timer for ${alarmTimerSeconds}s"
            }
            list.add(alarmStr)
        }
        if (actionLocationEnabled) {
            list.add("Location action (${locationActionType.name})")
        }
        if (actionShowToastEnabled) {
            list.add("Show Toast: \"$toastMessage\"")
        }
        if (actionDelayEnabled) {
            list.add("Wait ${delaySeconds}s")
        }
        return if (list.isEmpty()) "Set phone to ${soundMode.name.lowercase().replaceFirstChar { it.uppercase() }}" else list.joinToString(", then ")
    }
}

class CreateEditViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AutomationRepositoryContract = AutomationRepository.getInstance(application)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(CreateEditUiState())
    val uiState: StateFlow<CreateEditUiState> = _uiState.asStateFlow()

    private var isInitialized = false
    private var initializedAutomationId: String? = null

    fun initForCreate() {
        if (isInitialized && !uiState.value.isEditMode) return
        isInitialized = true
        initializedAutomationId = null
        _uiState.value = CreateEditUiState()
    }

    fun initForEdit(automationId: String) {
        if (isInitialized && initializedAutomationId == automationId) return
        isInitialized = true
        initializedAutomationId = automationId
        viewModelScope.launch {
            val automation = repository.getAutomationById(automationId)
            if (automation != null) {
                var triggerType = automation.trigger.type
                var lat = 12.9716
                var lng = 77.5946
                var radius = 250f
                var trans = GeofenceTransitionType.ENTER
                var preset = "250m"

                var tHour = 8
                var tMin = 0
                var tDays = emptySet<Int>()
                var tRecurring = true

                var wSsid = ""
                var wConnected = true

                var btName = ""
                var btConnected = true

                var bThreshold: Int? = null
                var bCharging: Boolean? = true

                var devState = DeviceStateType.SCREEN_ON
                var notifPkg = ""
                var notifTitleKw = ""
                var notifTextKw = ""

                when (val t = automation.trigger) {
                    is GeofenceTrigger -> {
                        lat = t.latitude
                        lng = t.longitude
                        radius = Math.round(t.radiusMeters).toFloat()
                        trans = t.transitionType
                        preset = when (radius.toInt()) {
                            100 -> "100m"
                            250 -> "250m"
                            500 -> "500m"
                            1000 -> "1km"
                            else -> "Custom"
                        }
                    }
                    is TimeTrigger -> {
                        tHour = t.hour
                        tMin = t.minute
                        tDays = t.daysOfWeek
                        tRecurring = t.isRecurring
                    }
                    is WifiTrigger -> {
                        wSsid = t.networkSsid ?: ""
                        wConnected = t.isConnected
                    }
                    is BluetoothTrigger -> {
                        btName = t.deviceName ?: ""
                        btConnected = t.isConnected
                    }
                    is BatteryTrigger -> {
                        bThreshold = t.thresholdPercent
                        bCharging = t.isCharging
                    }
                    is DeviceStateTrigger -> {
                        devState = t.state
                    }
                    is NotificationTrigger -> {
                        notifPkg = t.packageName ?: ""
                        notifTitleKw = t.titleKeyword ?: ""
                        notifTextKw = t.textKeyword ?: ""
                    }
                    else -> {}
                }

                // Conditions
                var cDays = emptySet<Int>()
                var hasTimeRange = false
                var cStartH = 9
                var cStartM = 0
                var cEndH = 17
                var cEndM = 0
                var hasBattery = false
                var cBatMin: Int? = null
                var cBatMax: Int? = null
                var hasCharging = false
                var cReqCharging = true
                var hasWifi = false
                var cWifiReq = true
                var cWifiSsid = ""
                var hasBt = false
                var cBtReq = true
                var hasLocCond = false
                var condLat = 12.9716
                var condLng = 77.5946
                var condRad = 250f
                var condInside = true
                var hasScreenCond = false
                var condScreenOn = true

                for (cond in automation.conditions) {
                    when (cond) {
                        is DayOfWeekCondition -> cDays = cond.allowedDays
                        is TimeRangeCondition -> {
                            hasTimeRange = true
                            cStartH = cond.startHour
                            cStartM = cond.startMinute
                            cEndH = cond.endHour
                            cEndM = cond.endMinute
                        }
                        is BatteryLevelCondition -> {
                            hasBattery = true
                            cBatMin = cond.minPercent
                            cBatMax = cond.maxPercent
                        }
                        is ChargingStateCondition -> {
                            hasCharging = true
                            cReqCharging = cond.requireCharging
                        }
                        is WifiConnectedCondition -> {
                            hasWifi = true
                            cWifiReq = cond.requireConnected
                            cWifiSsid = cond.requiredSsid ?: ""
                        }
                        is BluetoothConnectedCondition -> {
                            hasBt = true
                            cBtReq = cond.requireConnected
                        }
                        is LocationStateCondition -> {
                            hasLocCond = true
                            condLat = cond.latitude
                            condLng = cond.longitude
                            condRad = cond.radiusMeters
                            condInside = cond.requireInside
                        }
                        is ScreenStateCondition -> {
                            hasScreenCond = true
                            condScreenOn = cond.requireScreenOn
                        }
                        else -> {}
                    }
                }

                // Actions
                var soundEnabled = false
                var soundMode = SoundMode.SILENT
                var notifEnabled = false
                var notifTitle = "Automation triggered"
                var notifMsg = "Action completed"
                var delayEnabled = false
                var delaySec = 5

                var callEnabled = false
                var callSub = CallSubType.OPEN_DIALER
                var callPhone = ""

                var smsEnabled = false
                var smsSub = SmsSubType.COMPOSE
                var smsPhone = ""
                var smsMsg = "Hello from Automations"

                var msgAppEnabled = false
                var msgAppType = MessageAppType.WHATSAPP
                var msgRecipient = ""
                var msgText = "Hello from Automations"

                var launchEnabled = false
                var launchPkg = ""
                var launchUrl = ""
                var launchSettings = "android.settings.SETTINGS"

                var globalNavEnabled = false
                var globalNavAct = GlobalActionType.HOME

                var gestureEnabled = false
                var gestureType = GestureType.TAP
                var gestureStartX = 500f
                var gestureStartY = 500f
                var gestureEndX = 500f
                var gestureEndY = 500f
                var gestureText = ""

                var volEnabled = false
                var volStream = VolumeStreamType.MEDIA
                var volPercent = 50

                var vibEnabled = false
                var vibDuration = 500L

                var playSoundEnabled = false
                var playSoundType = SoundPlayType.NOTIFICATION

                var alarmEnabled = false
                var alarmSub = AlarmClockSubType.SET_ALARM
                var alarmH = 7
                var alarmM = 0
                var alarmMsg = "Wake Up"
                var alarmTimerSec = 60

                var locActionEnabled = false
                var locActionSub = LocationActionType.NOTIFY_CURRENT_LOCATION
                var locLat = 12.9716
                var locLng = 77.5946

                var toastEnabled = false
                var toastMsg = "Automation triggered successfully!"

                for (act in automation.actions) {
                    when (act) {
                        is SoundModeAction -> {
                            soundEnabled = true
                            soundMode = act.targetMode
                        }
                        is NotificationAction -> {
                            notifEnabled = true
                            notifTitle = act.title
                            notifMsg = act.message
                        }
                        is DelayAction -> {
                            delayEnabled = true
                            delaySec = act.durationSeconds
                        }
                        is CallAction -> {
                            callEnabled = true
                            callSub = act.subType
                            callPhone = act.phoneNumber ?: ""
                        }
                        is SmsAction -> {
                            smsEnabled = true
                            smsSub = act.subType
                            smsPhone = act.phoneNumber
                            smsMsg = act.messageText
                        }
                        is MessageAppAction -> {
                            msgAppEnabled = true
                            msgAppType = act.appType
                            msgRecipient = act.phoneNumber ?: ""
                            msgText = act.messageText
                        }
                        is LaunchAppAction -> {
                            launchEnabled = true
                            launchPkg = act.packageName ?: ""
                            launchUrl = act.urlOrDeepLink ?: ""
                            launchSettings = act.settingsScreen ?: "android.settings.SETTINGS"
                        }
                        is GlobalAccessibilityAction -> {
                            globalNavEnabled = true
                            globalNavAct = act.actionType
                        }
                        is GestureAction -> {
                            gestureEnabled = true
                            gestureType = act.gestureType
                            gestureStartX = act.startX
                            gestureStartY = act.startY
                            gestureEndX = act.endX
                            gestureEndY = act.endY
                            gestureText = act.textToEnter ?: ""
                        }
                        is VolumeAction -> {
                            volEnabled = true
                            volStream = act.streamType
                            volPercent = act.volumePercent
                        }
                        is VibrateAction -> {
                            vibEnabled = true
                            vibDuration = act.durationMs
                        }
                        is PlaySoundAction -> {
                            playSoundEnabled = true
                            playSoundType = act.soundType
                        }
                        is AlarmClockAction -> {
                            alarmEnabled = true
                            alarmSub = act.subType
                            alarmH = act.hour
                            alarmM = act.minute
                            alarmMsg = act.message
                            alarmTimerSec = act.timerSeconds
                        }
                        is LocationAction -> {
                            locActionEnabled = true
                            locActionSub = act.subType
                            locLat = act.destinationLatitude ?: 12.9716
                            locLng = act.destinationLongitude ?: 77.5946
                        }
                        is ShowToastAction -> {
                            toastEnabled = true
                            toastMsg = act.message
                        }
                        else -> {}
                    }
                }
                if (!soundEnabled && !notifEnabled && !delayEnabled && !callEnabled && !smsEnabled && !msgAppEnabled &&
                    !launchEnabled && !globalNavEnabled && !gestureEnabled && !volEnabled && !vibEnabled && !playSoundEnabled &&
                    !alarmEnabled && !locActionEnabled && !toastEnabled) {
                    soundEnabled = true
                }

                _uiState.value = _uiState.value.copy(
                    id = automation.id,
                    isEditMode = true,
                    name = automation.name,
                    isNameCustomized = true,
                    selectedTriggerType = triggerType,
                    latitude = lat,
                    longitude = lng,
                    radiusMeters = radius,
                    radiusPreset = preset,
                    transitionType = trans,
                    timeHour = tHour,
                    timeMinute = tMin,
                    timeDaysOfWeek = tDays,
                    isTimeRecurring = tRecurring,
                    wifiSsid = wSsid,
                    wifiIsConnected = wConnected,
                    bluetoothDeviceName = btName,
                    bluetoothIsConnected = btConnected,
                    batteryThresholdPercent = bThreshold,
                    batteryIsCharging = bCharging,
                    deviceStateType = devState,
                    notificationPackage = notifPkg,
                    notificationTitleKeyword = notifTitleKw,
                    notificationTextKeyword = notifTextKw,
                    conditionDaysOfWeek = cDays,
                    conditionHasTimeRange = hasTimeRange,
                    conditionStartHour = cStartH,
                    conditionStartMinute = cStartM,
                    conditionEndHour = cEndH,
                    conditionEndMinute = cEndM,
                    conditionHasBatteryLevel = hasBattery,
                    conditionBatteryMin = cBatMin,
                    conditionBatteryMax = cBatMax,
                    conditionHasCharging = hasCharging,
                    conditionRequireCharging = cReqCharging,
                    conditionHasWifi = hasWifi,
                    conditionWifiRequireConnected = cWifiReq,
                    conditionWifiSsid = cWifiSsid,
                    conditionHasBluetooth = hasBt,
                    conditionBluetoothRequireConnected = cBtReq,
                    conditionHasLocation = hasLocCond,
                    conditionLocationLat = condLat,
                    conditionLocationLng = condLng,
                    conditionLocationRadius = condRad,
                    conditionLocationInside = condInside,
                    conditionHasScreen = hasScreenCond,
                    conditionScreenOn = condScreenOn,
                    actionSoundEnabled = soundEnabled,
                    soundMode = soundMode,
                    actionNotificationEnabled = notifEnabled,
                    notificationTitle = notifTitle,
                    notificationMessage = notifMsg,
                    actionDelayEnabled = delayEnabled,
                    delaySeconds = delaySec,
                    actionCallEnabled = callEnabled,
                    callSubType = callSub,
                    callPhoneNumber = callPhone,
                    actionSmsEnabled = smsEnabled,
                    smsSubType = smsSub,
                    smsPhoneNumber = smsPhone,
                    smsMessage = smsMsg,
                    actionMessageAppEnabled = msgAppEnabled,
                    messageAppType = msgAppType,
                    messageAppRecipient = msgRecipient,
                    messageAppText = msgText,
                    actionLaunchAppEnabled = launchEnabled,
                    launchAppPackage = launchPkg,
                    launchAppUrl = launchUrl,
                    launchAppSettingsAction = launchSettings,
                    actionGlobalNavEnabled = globalNavEnabled,
                    globalNavAction = globalNavAct,
                    actionGestureEnabled = gestureEnabled,
                    gestureType = gestureType,
                    gestureStartX = gestureStartX,
                    gestureStartY = gestureStartY,
                    gestureEndX = gestureEndX,
                    gestureEndY = gestureEndY,
                    gestureInputText = gestureText,
                    actionVolumeEnabled = volEnabled,
                    volumeStreamType = volStream,
                    volumePercent = volPercent,
                    actionVibrateEnabled = vibEnabled,
                    vibrationDurationMs = vibDuration,
                    actionPlaySoundEnabled = playSoundEnabled,
                    soundPlayType = playSoundType,
                    actionAlarmClockEnabled = alarmEnabled,
                    alarmSubType = alarmSub,
                    alarmHour = alarmH,
                    alarmMinute = alarmM,
                    alarmMessage = alarmMsg,
                    alarmTimerSeconds = alarmTimerSec,
                    actionLocationEnabled = locActionEnabled,
                    locationActionType = locActionSub,
                    locationDestLat = locLat,
                    locationDestLng = locLng,
                    actionShowToastEnabled = toastEnabled,
                    toastMessage = toastMsg,
                    cooldownMinutes = automation.cooldownMinutes,
                    isEnabled = automation.isEnabled
                )
            }
        }
    }

    fun nextStep() {
        val curr = _uiState.value.currentStep
        if (curr < 5) {
            _uiState.value = _uiState.value.copy(currentStep = curr + 1)
            autoPopulateNameIfBlank()
        }
    }

    fun previousStep() {
        val curr = _uiState.value.currentStep
        if (curr > 1) {
            _uiState.value = _uiState.value.copy(currentStep = curr - 1)
        }
    }

    fun goToStep(step: Int) {
        _uiState.value = _uiState.value.copy(currentStep = step.coerceIn(1, 5))
        if (step == 5) {
            autoPopulateNameIfBlank()
        }
    }

    fun autoPopulateNameIfBlank() {
        if (!_uiState.value.isNameCustomized && _uiState.value.name.isBlank()) {
            val generated = generateSuggestedName()
            _uiState.value = _uiState.value.copy(name = generated)
        }
    }

    private fun generateSuggestedName(): String {
        val s = _uiState.value
        val triggerName = when (s.selectedTriggerType) {
            TriggerType.GEOFENCE -> if (s.transitionType == GeofenceTransitionType.ENTER) "Arrive at Location" else "Leave Location"
            TriggerType.TIME -> String.format(Locale.US, "Schedule at %02d:%02d", s.timeHour, s.timeMinute)
            TriggerType.WIFI -> if (s.wifiSsid.isBlank()) "Wi-Fi Trigger" else "Wi-Fi: ${s.wifiSsid}"
            TriggerType.BLUETOOTH -> if (s.bluetoothDeviceName.isBlank()) "Bluetooth Trigger" else "Bluetooth: ${s.bluetoothDeviceName}"
            TriggerType.BATTERY -> if (s.batteryIsCharging == true) "Plug in Charger" else if (s.batteryIsCharging == false) "Unplug Charger" else "Battery Alert"
            TriggerType.DEVICE_STATE -> when (s.deviceStateType) {
                DeviceStateType.SCREEN_ON -> "Screen On"
                DeviceStateType.SCREEN_OFF -> "Screen Off"
                DeviceStateType.DEVICE_UNLOCKED -> "Phone Unlocked"
                DeviceStateType.HEADPHONES_PLUGGED -> "Headphones Plugged"
                DeviceStateType.HEADPHONES_UNPLUGGED -> "Headphones Unplugged"
                DeviceStateType.AIRPLANE_ON -> "Airplane Mode On"
                DeviceStateType.AIRPLANE_OFF -> "Airplane Mode Off"
            }
            else -> "My Automation"
        }
        val modeStr = s.soundMode.name.lowercase().replaceFirstChar { it.uppercase() }
        return "$triggerName → $modeStr"
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun updateName(name: String) {
        _uiState.value = _uiState.value.copy(
            name = name,
            isNameCustomized = name.isNotBlank(),
            errorMessage = null
        )
    }

    fun setTriggerType(type: TriggerType) {
        _uiState.value = _uiState.value.copy(selectedTriggerType = type, errorMessage = null)
        if (!_uiState.value.isNameCustomized && _uiState.value.name.isNotBlank()) {
            _uiState.value = _uiState.value.copy(name = generateSuggestedName())
        }
    }

    fun updateLocation(
        latitude: Double,
        longitude: Double,
        radius: Float,
        transition: GeofenceTransitionType,
        preset: String? = null
    ) {
        val roundedRadius = Math.round(radius).toFloat().coerceAtLeast(50f)
        val calculatedPreset = preset ?: when (roundedRadius.toInt()) {
            100 -> "100m"
            250 -> "250m"
            500 -> "500m"
            1000 -> "1km"
            else -> "Custom"
        }
        _uiState.value = _uiState.value.copy(
            latitude = latitude,
            longitude = longitude,
            radiusMeters = roundedRadius,
            radiusPreset = calculatedPreset,
            transitionType = transition,
            errorMessage = null
        )
        if (!_uiState.value.isNameCustomized && _uiState.value.name.isNotBlank()) {
            _uiState.value = _uiState.value.copy(name = generateSuggestedName())
        }
    }

    fun selectRadiusPreset(preset: String) {
        val meters = when (preset) {
            "100m" -> 100f
            "250m" -> 250f
            "500m" -> 500f
            "1km" -> 1000f
            else -> _uiState.value.radiusMeters
        }
        _uiState.value = _uiState.value.copy(
            radiusPreset = preset,
            radiusMeters = meters
        )
    }

    fun updateCustomRadius(meters: Float) {
        val rounded = Math.round(meters).toFloat().coerceIn(50f, 10000f)
        _uiState.value = _uiState.value.copy(
            radiusPreset = "Custom",
            radiusMeters = rounded
        )
    }

    fun updateTransitionType(type: GeofenceTransitionType) {
        _uiState.value = _uiState.value.copy(transitionType = type)
        if (!_uiState.value.isNameCustomized && _uiState.value.name.isNotBlank()) {
            _uiState.value = _uiState.value.copy(name = generateSuggestedName())
        }
    }

    fun updateTime(hour: Int, minute: Int) {
        _uiState.value = _uiState.value.copy(timeHour = hour, timeMinute = minute)
    }

    fun toggleTimeDay(day: Int) {
        val current = _uiState.value.timeDaysOfWeek.toMutableSet()
        if (current.contains(day)) current.remove(day) else current.add(day)
        _uiState.value = _uiState.value.copy(timeDaysOfWeek = current)
    }

    fun updateWifiTrigger(ssid: String, isConnected: Boolean) {
        _uiState.value = _uiState.value.copy(wifiSsid = ssid, wifiIsConnected = isConnected)
    }

    fun updateBluetoothTrigger(deviceName: String, isConnected: Boolean) {
        _uiState.value = _uiState.value.copy(bluetoothDeviceName = deviceName, bluetoothIsConnected = isConnected)
    }

    fun updateBatteryTrigger(threshold: Int?, isCharging: Boolean?) {
        _uiState.value = _uiState.value.copy(batteryThresholdPercent = threshold, batteryIsCharging = isCharging)
    }

    fun updateDeviceStateTrigger(state: DeviceStateType) {
        _uiState.value = _uiState.value.copy(deviceStateType = state)
    }

    fun updateSoundMode(mode: SoundMode) {
        _uiState.value = _uiState.value.copy(soundMode = mode, actionSoundEnabled = true)
        if (!_uiState.value.isNameCustomized && _uiState.value.name.isNotBlank()) {
            _uiState.value = _uiState.value.copy(name = generateSuggestedName())
        }
    }

    fun setActionSoundEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(actionSoundEnabled = enabled)
    }

    fun setActionNotification(enabled: Boolean, title: String = _uiState.value.notificationTitle, message: String = _uiState.value.notificationMessage) {
        _uiState.value = _uiState.value.copy(
            actionNotificationEnabled = enabled,
            notificationTitle = title,
            notificationMessage = message
        )
    }

    fun setActionDelay(enabled: Boolean, seconds: Int = _uiState.value.delaySeconds) {
        _uiState.value = _uiState.value.copy(actionDelayEnabled = enabled, delaySeconds = seconds)
    }

    fun updateCooldown(minutes: Int) {
        _uiState.value = _uiState.value.copy(cooldownMinutes = minutes.coerceIn(1, 1440))
    }

    fun updateEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(isEnabled = enabled)
    }

    fun toggleConditionDay(day: Int) {
        val current = _uiState.value.conditionDaysOfWeek.toMutableSet()
        if (current.contains(day)) current.remove(day) else current.add(day)
        _uiState.value = _uiState.value.copy(conditionDaysOfWeek = current)
    }

    fun setConditionTimeRange(enabled: Boolean, startH: Int = 9, startM: Int = 0, endH: Int = 17, endM: Int = 0) {
        _uiState.value = _uiState.value.copy(
            conditionHasTimeRange = enabled,
            conditionStartHour = startH,
            conditionStartMinute = startM,
            conditionEndHour = endH,
            conditionEndMinute = endM
        )
    }

    fun setConditionBattery(enabled: Boolean, min: Int? = null, max: Int? = null) {
        _uiState.value = _uiState.value.copy(conditionHasBatteryLevel = enabled, conditionBatteryMin = min, conditionBatteryMax = max)
    }

    fun setConditionCharging(enabled: Boolean, requireCharging: Boolean = true) {
        _uiState.value = _uiState.value.copy(conditionHasCharging = enabled, conditionRequireCharging = requireCharging)
    }

    fun setConditionWifi(enabled: Boolean, requireConnected: Boolean = true, ssid: String = "") {
        _uiState.value = _uiState.value.copy(conditionHasWifi = enabled, conditionWifiRequireConnected = requireConnected, conditionWifiSsid = ssid)
    }

    fun setConditionBluetooth(enabled: Boolean, requireConnected: Boolean = true) {
        _uiState.value = _uiState.value.copy(conditionHasBluetooth = enabled, conditionBluetoothRequireConnected = requireConnected)
    }

    fun updateNotificationTrigger(packageName: String, titleKeyword: String, textKeyword: String) {
        _uiState.value = _uiState.value.copy(
            notificationPackage = packageName,
            notificationTitleKeyword = titleKeyword,
            notificationTextKeyword = textKeyword
        )
    }

    fun setConditionLocation(enabled: Boolean, lat: Double = 12.9716, lng: Double = 77.5946, radius: Float = 250f, isInside: Boolean = true) {
        _uiState.value = _uiState.value.copy(
            conditionHasLocation = enabled,
            conditionLocationLat = lat,
            conditionLocationLng = lng,
            conditionLocationRadius = radius,
            conditionLocationInside = isInside
        )
    }

    fun setConditionScreen(enabled: Boolean, screenOn: Boolean = true) {
        _uiState.value = _uiState.value.copy(
            conditionHasScreen = enabled,
            conditionScreenOn = screenOn
        )
    }

    fun setActionCall(enabled: Boolean, subType: CallSubType = _uiState.value.callSubType, phoneNumber: String = _uiState.value.callPhoneNumber) {
        _uiState.value = _uiState.value.copy(
            actionCallEnabled = enabled,
            callSubType = subType,
            callPhoneNumber = phoneNumber
        )
    }

    fun setActionSms(enabled: Boolean, subType: SmsSubType = _uiState.value.smsSubType, phoneNumber: String = _uiState.value.smsPhoneNumber, message: String = _uiState.value.smsMessage) {
        _uiState.value = _uiState.value.copy(
            actionSmsEnabled = enabled,
            smsSubType = subType,
            smsPhoneNumber = phoneNumber,
            smsMessage = message
        )
    }

    fun setActionMessageApp(enabled: Boolean, appType: MessageAppType = _uiState.value.messageAppType, recipient: String = _uiState.value.messageAppRecipient, text: String = _uiState.value.messageAppText) {
        _uiState.value = _uiState.value.copy(
            actionMessageAppEnabled = enabled,
            messageAppType = appType,
            messageAppRecipient = recipient,
            messageAppText = text
        )
    }

    fun setActionLaunchApp(enabled: Boolean, targetPackage: String = _uiState.value.launchAppPackage, url: String = _uiState.value.launchAppUrl, settingsAction: String = _uiState.value.launchAppSettingsAction) {
        _uiState.value = _uiState.value.copy(
            actionLaunchAppEnabled = enabled,
            launchAppPackage = targetPackage,
            launchAppUrl = url,
            launchAppSettingsAction = settingsAction
        )
    }

    fun setActionGlobalNav(enabled: Boolean, action: GlobalActionType = _uiState.value.globalNavAction) {
        _uiState.value = _uiState.value.copy(
            actionGlobalNavEnabled = enabled,
            globalNavAction = action
        )
    }

    fun setActionGesture(enabled: Boolean, type: GestureType = _uiState.value.gestureType, startX: Float = _uiState.value.gestureStartX, startY: Float = _uiState.value.gestureStartY, endX: Float = _uiState.value.gestureEndX, endY: Float = _uiState.value.gestureEndY, inputText: String = _uiState.value.gestureInputText) {
        _uiState.value = _uiState.value.copy(
            actionGestureEnabled = enabled,
            gestureType = type,
            gestureStartX = startX,
            gestureStartY = startY,
            gestureEndX = endX,
            gestureEndY = endY,
            gestureInputText = inputText
        )
    }

    fun setActionVolume(enabled: Boolean, streamType: VolumeStreamType = _uiState.value.volumeStreamType, percent: Int = _uiState.value.volumePercent) {
        _uiState.value = _uiState.value.copy(
            actionVolumeEnabled = enabled,
            volumeStreamType = streamType,
            volumePercent = percent
        )
    }

    fun setActionVibrate(enabled: Boolean, durationMs: Long = _uiState.value.vibrationDurationMs) {
        _uiState.value = _uiState.value.copy(
            actionVibrateEnabled = enabled,
            vibrationDurationMs = durationMs
        )
    }

    fun setActionPlaySound(enabled: Boolean, soundType: SoundPlayType = _uiState.value.soundPlayType) {
        _uiState.value = _uiState.value.copy(
            actionPlaySoundEnabled = enabled,
            soundPlayType = soundType
        )
    }

    fun setActionAlarmClock(enabled: Boolean, subType: AlarmClockSubType = _uiState.value.alarmSubType, hour: Int = _uiState.value.alarmHour, minute: Int = _uiState.value.alarmMinute, message: String = _uiState.value.alarmMessage, timerSeconds: Int = _uiState.value.alarmTimerSeconds) {
        _uiState.value = _uiState.value.copy(
            actionAlarmClockEnabled = enabled,
            alarmSubType = subType,
            alarmHour = hour,
            alarmMinute = minute,
            alarmMessage = message,
            alarmTimerSeconds = timerSeconds
        )
    }

    fun setActionLocation(enabled: Boolean, subType: LocationActionType = _uiState.value.locationActionType, lat: Double = _uiState.value.locationDestLat, lng: Double = _uiState.value.locationDestLng) {
        _uiState.value = _uiState.value.copy(
            actionLocationEnabled = enabled,
            locationActionType = subType,
            locationDestLat = lat,
            locationDestLng = lng
        )
    }

    fun setActionToast(enabled: Boolean, message: String = _uiState.value.toastMessage) {
        _uiState.value = _uiState.value.copy(
            actionShowToastEnabled = enabled,
            toastMessage = message
        )
    }

    fun saveAutomation() {
        val state = _uiState.value
        val trimmedName = state.name.trim()

        if (trimmedName.isEmpty()) {
            _uiState.value = state.copy(errorMessage = "Please enter an automation name.")
            return
        }

        if (state.selectedTriggerType == TriggerType.GEOFENCE && state.radiusMeters < 50f) {
            _uiState.value = state.copy(errorMessage = "Radius must be at least 50 meters.")
            return
        }

        // Build Trigger
        val trigger: Trigger = when (state.selectedTriggerType) {
            TriggerType.GEOFENCE -> GeofenceTrigger(
                latitude = state.latitude,
                longitude = state.longitude,
                radiusMeters = state.radiusMeters,
                transitionType = state.transitionType
            )
            TriggerType.TIME -> TimeTrigger(
                hour = state.timeHour,
                minute = state.timeMinute,
                daysOfWeek = state.timeDaysOfWeek,
                isRecurring = state.isTimeRecurring
            )
            TriggerType.WIFI -> WifiTrigger(
                networkSsid = WifiHelper.normalizeSsid(state.wifiSsid),
                isConnected = state.wifiIsConnected
            )
            TriggerType.BLUETOOTH -> BluetoothTrigger(
                deviceName = state.bluetoothDeviceName.trim().ifEmpty { null },
                isConnected = state.bluetoothIsConnected
            )
            TriggerType.BATTERY -> BatteryTrigger(
                thresholdPercent = state.batteryThresholdPercent,
                isCharging = state.batteryIsCharging
            )
            TriggerType.DEVICE_STATE -> DeviceStateTrigger(
                state = state.deviceStateType
            )
            TriggerType.NOTIFICATION -> NotificationTrigger(
                targetPackage = state.notificationPackage.trim().ifEmpty { null },
                titleKeyword = state.notificationTitleKeyword.trim().ifEmpty { null },
                textKeyword = state.notificationTextKeyword.trim().ifEmpty { null }
            )
            TriggerType.APP -> com.example.automations.domain.model.AppTrigger(
                packageName = ""
            )
        }

        // Build Conditions
        val conditions = mutableListOf<Condition>()
        if (state.conditionDaysOfWeek.isNotEmpty()) {
            conditions.add(DayOfWeekCondition(state.conditionDaysOfWeek))
        }
        if (state.conditionHasTimeRange) {
            conditions.add(TimeRangeCondition(
                startHour = state.conditionStartHour,
                startMinute = state.conditionStartMinute,
                endHour = state.conditionEndHour,
                endMinute = state.conditionEndMinute
            ))
        }
        if (state.conditionHasBatteryLevel && (state.conditionBatteryMin != null || state.conditionBatteryMax != null)) {
            conditions.add(BatteryLevelCondition(
                minPercent = state.conditionBatteryMin,
                maxPercent = state.conditionBatteryMax
            ))
        }
        if (state.conditionHasCharging) {
            conditions.add(ChargingStateCondition(state.conditionRequireCharging))
        }
        if (state.conditionHasWifi) {
            conditions.add(WifiConnectedCondition(
                requireConnected = state.conditionWifiRequireConnected,
                requiredSsid = WifiHelper.normalizeSsid(state.conditionWifiSsid)
            ))
        }
        if (state.conditionHasBluetooth) {
            conditions.add(BluetoothConnectedCondition(state.conditionBluetoothRequireConnected))
        }
        if (state.conditionHasLocation) {
            conditions.add(LocationStateCondition(
                latitude = state.conditionLocationLat,
                longitude = state.conditionLocationLng,
                radiusMeters = state.conditionLocationRadius,
                requireInside = state.conditionLocationInside
            ))
        }
        if (state.conditionHasScreen) {
            conditions.add(ScreenStateCondition(
                requireScreenOn = state.conditionScreenOn
            ))
        }

        // Build Actions
        val actions = mutableListOf<Action>()
        if (state.actionNotificationEnabled) {
            actions.add(NotificationAction(
                title = state.notificationTitle.trim().ifEmpty { "Automation" },
                message = state.notificationMessage.trim().ifEmpty { "Action completed" }
            ))
        }
        if (state.actionCallEnabled) {
            actions.add(CallAction(
                subType = state.callSubType,
                phoneNumber = state.callPhoneNumber.trim().ifEmpty { null }
            ))
        }
        if (state.actionSmsEnabled) {
            actions.add(SmsAction(
                subType = state.smsSubType,
                phoneNumber = state.smsPhoneNumber.trim(),
                messageText = state.smsMessage.trim()
            ))
        }
        if (state.actionMessageAppEnabled) {
            actions.add(MessageAppAction(
                appType = state.messageAppType,
                phoneNumber = state.messageAppRecipient.trim().ifEmpty { null },
                messageText = state.messageAppText.trim()
            ))
        }
        if (state.actionLaunchAppEnabled) {
            actions.add(LaunchAppAction(
                packageName = state.launchAppPackage.trim().ifEmpty { null },
                urlOrDeepLink = state.launchAppUrl.trim().ifEmpty { null },
                settingsScreen = state.launchAppSettingsAction.trim().ifEmpty { null }
            ))
        }
        if (state.actionGlobalNavEnabled) {
            actions.add(GlobalAccessibilityAction(
                actionType = state.globalNavAction
            ))
        }
        if (state.actionGestureEnabled) {
            actions.add(GestureAction(
                gestureType = state.gestureType,
                startX = state.gestureStartX,
                startY = state.gestureStartY,
                endX = state.gestureEndX,
                endY = state.gestureEndY,
                durationMs = 300L,
                textToEnter = state.gestureInputText.trim().ifEmpty { null }
            ))
        }
        if (state.actionVolumeEnabled) {
            actions.add(VolumeAction(
                streamType = state.volumeStreamType,
                volumePercent = state.volumePercent
            ))
        }
        if (state.actionVibrateEnabled) {
            actions.add(VibrateAction(
                durationMs = state.vibrationDurationMs
            ))
        }
        if (state.actionPlaySoundEnabled) {
            actions.add(PlaySoundAction(
                soundType = state.soundPlayType
            ))
        }
        if (state.actionAlarmClockEnabled) {
            actions.add(AlarmClockAction(
                subType = state.alarmSubType,
                hour = state.alarmHour,
                minute = state.alarmMinute,
                timerSeconds = state.alarmTimerSeconds,
                message = state.alarmMessage.trim()
            ))
        }
        if (state.actionLocationEnabled) {
            actions.add(LocationAction(
                subType = state.locationActionType,
                destinationLatitude = state.locationDestLat,
                destinationLongitude = state.locationDestLng
            ))
        }
        if (state.actionShowToastEnabled) {
            actions.add(ShowToastAction(
                message = state.toastMessage.trim().ifEmpty { "Automation triggered!" }
            ))
        }
        if (state.actionDelayEnabled) {
            actions.add(DelayAction(durationSeconds = state.delaySeconds.coerceIn(1, 3600)))
        }
        if (state.actionSoundEnabled || actions.isEmpty()) {
            actions.add(SoundModeAction(state.soundMode))
        }

        val automation = Automation(
            id = state.id,
            name = trimmedName,
            trigger = trigger,
            conditions = conditions,
            actions = actions,
            isEnabled = state.isEnabled,
            cooldownMinutes = state.cooldownMinutes
        )

        viewModelScope.launch {
            _uiState.value = state.copy(isSaving = true, errorMessage = null)
            val result = repository.saveFullAutomation(automation)

            if (result.isSuccess) {
                _uiState.value = _uiState.value.copy(isSaving = false, isSaved = true)
            } else {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    errorMessage = result.exceptionOrNull()?.message ?: "Failed to save automation"
                )
            }
        }
    }
}
