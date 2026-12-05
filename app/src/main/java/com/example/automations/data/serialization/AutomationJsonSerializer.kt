package com.example.automations.data.serialization

import com.example.automations.domain.model.*
import org.json.JSONArray
import org.json.JSONObject

object AutomationJsonSerializer {

    // --- TRIGGER SERIALIZATION ---

    fun serializeTrigger(trigger: Trigger): String {
        val json = JSONObject()
        json.put("type", trigger.type.name)
        when (trigger) {
            is GeofenceTrigger -> {
                json.put("latitude", trigger.latitude)
                json.put("longitude", trigger.longitude)
                json.put("radiusMeters", trigger.radiusMeters.toDouble())
                json.put("transitionType", trigger.transitionType.name)
                trigger.locationName?.let { json.put("locationName", it) }
            }
            is TimeTrigger -> {
                json.put("hour", trigger.hour)
                json.put("minute", trigger.minute)
                json.put("isRecurring", trigger.isRecurring)
                val daysArray = JSONArray()
                trigger.daysOfWeek.forEach { daysArray.put(it) }
                json.put("daysOfWeek", daysArray)
            }
            is WifiTrigger -> {
                json.put("networkSsid", trigger.networkSsid ?: "")
                json.put("isConnected", trigger.isConnected)
            }
            is BluetoothTrigger -> {
                json.put("deviceName", trigger.deviceName ?: "")
                json.put("isConnected", trigger.isConnected)
            }
            is BatteryTrigger -> {
                trigger.thresholdPercent?.let { json.put("thresholdPercent", it) }
                trigger.isCharging?.let { json.put("isCharging", it) }
            }
            is DeviceStateTrigger -> {
                json.put("state", trigger.state.name)
            }
            is AppTrigger -> {
                json.put("packageName", trigger.packageName)
                json.put("isForeground", trigger.isForeground)
            }
            is NotificationTrigger -> {
                json.put("targetPackage", trigger.targetPackage ?: "")
                json.put("titleKeyword", trigger.titleKeyword ?: "")
                json.put("textKeyword", trigger.textKeyword ?: "")
            }
        }
        return json.toString()
    }

    fun deserializeTrigger(
        triggerTypeStr: String?,
        triggerConfigJson: String?,
        legacyLatitude: Double = 0.0,
        legacyLongitude: Double = 0.0,
        legacyRadiusMeters: Float = 250f,
        legacyTransitionType: String = "ENTER"
    ): Trigger {
        val parsedType = try {
            TriggerType.valueOf(triggerTypeStr ?: "GEOFENCE")
        } catch (e: Exception) {
            TriggerType.GEOFENCE
        }

        if (triggerConfigJson.isNullOrBlank()) {
            return when (parsedType) {
                TriggerType.GEOFENCE -> {
                    val transition = try {
                        GeofenceTransitionType.valueOf(legacyTransitionType)
                    } catch (e: Exception) {
                        GeofenceTransitionType.ENTER
                    }
                    GeofenceTrigger(
                        latitude = legacyLatitude,
                        longitude = legacyLongitude,
                        radiusMeters = legacyRadiusMeters,
                        transitionType = transition
                    )
                }
                TriggerType.TIME -> TimeTrigger(hour = 8, minute = 0)
                TriggerType.WIFI -> WifiTrigger()
                TriggerType.BLUETOOTH -> BluetoothTrigger()
                TriggerType.BATTERY -> BatteryTrigger(thresholdPercent = 20)
                TriggerType.DEVICE_STATE -> DeviceStateTrigger(DeviceStateType.SCREEN_ON)
                TriggerType.APP -> AppTrigger(packageName = "")
                TriggerType.NOTIFICATION -> NotificationTrigger()
            }
        }

        return try {
            val json = JSONObject(triggerConfigJson)
            val type = try {
                TriggerType.valueOf(json.optString("type", parsedType.name))
            } catch (e: Exception) {
                parsedType
            }

            when (type) {
                TriggerType.GEOFENCE -> {
                    val lat = json.optDouble("latitude", legacyLatitude)
                    val lng = json.optDouble("longitude", legacyLongitude)
                    val radius = json.optDouble("radiusMeters", legacyRadiusMeters.toDouble()).toFloat()
                    val transStr = json.optString("transitionType", legacyTransitionType)
                    val trans = try {
                        GeofenceTransitionType.valueOf(transStr)
                    } catch (e: Exception) {
                        GeofenceTransitionType.ENTER
                    }
                    val locName = if (json.has("locationName")) json.optString("locationName").ifEmpty { null } else null
                    GeofenceTrigger(lat, lng, radius, trans, locName)
                }
                TriggerType.TIME -> {
                    val hour = json.optInt("hour", 8)
                    val minute = json.optInt("minute", 0)
                    val isRecurring = json.optBoolean("isRecurring", true)
                    val days = mutableSetOf<Int>()
                    val daysArray = json.optJSONArray("daysOfWeek")
                    if (daysArray != null) {
                        for (i in 0 until daysArray.length()) {
                            days.add(daysArray.getInt(i))
                        }
                    }
                    TimeTrigger(hour, minute, days, isRecurring)
                }
                TriggerType.WIFI -> {
                    val ssid = json.optString("networkSsid", "").ifEmpty { null }
                    val isConnected = json.optBoolean("isConnected", true)
                    WifiTrigger(ssid, isConnected)
                }
                TriggerType.BLUETOOTH -> {
                    val deviceName = json.optString("deviceName", "").ifEmpty { null }
                    val isConnected = json.optBoolean("isConnected", true)
                    BluetoothTrigger(deviceName, isConnected)
                }
                TriggerType.BATTERY -> {
                    val threshold = if (json.has("thresholdPercent")) json.getInt("thresholdPercent") else null
                    val isCharging = if (json.has("isCharging")) json.getBoolean("isCharging") else null
                    BatteryTrigger(threshold, isCharging)
                }
                TriggerType.DEVICE_STATE -> {
                    val stateStr = json.optString("state", DeviceStateType.SCREEN_ON.name)
                    val state = try {
                        DeviceStateType.valueOf(stateStr)
                    } catch (e: Exception) {
                        DeviceStateType.SCREEN_ON
                    }
                    DeviceStateTrigger(state)
                }
                TriggerType.APP -> {
                    val pkg = json.optString("packageName", "")
                    val isForeground = json.optBoolean("isForeground", true)
                    AppTrigger(pkg, isForeground)
                }
                TriggerType.NOTIFICATION -> {
                    val pkg = json.optString("targetPackage", "").ifEmpty { null }
                    val titleKw = json.optString("titleKeyword", "").ifEmpty { null }
                    val textKw = json.optString("textKeyword", "").ifEmpty { null }
                    NotificationTrigger(pkg, titleKw, textKw)
                }
            }
        } catch (e: Exception) {
            GeofenceTrigger(legacyLatitude, legacyLongitude, legacyRadiusMeters, GeofenceTransitionType.ENTER)
        }
    }

    // --- CONDITION SERIALIZATION ---

    fun serializeConditions(conditions: List<Condition>): String {
        val array = JSONArray()
        for (c in conditions) {
            val json = JSONObject()
            when (c) {
                is DayOfWeekCondition -> {
                    json.put("type", "DAY_OF_WEEK")
                    val daysArray = JSONArray()
                    c.allowedDays.forEach { daysArray.put(it) }
                    json.put("allowedDays", daysArray)
                }
                is TimeRangeCondition -> {
                    json.put("type", "TIME_RANGE")
                    json.put("startHour", c.startHour)
                    json.put("startMinute", c.startMinute)
                    json.put("endHour", c.endHour)
                    json.put("endMinute", c.endMinute)
                }
                is BatteryLevelCondition -> {
                    json.put("type", "BATTERY_LEVEL")
                    c.minPercent?.let { json.put("minPercent", it) }
                    c.maxPercent?.let { json.put("maxPercent", it) }
                }
                is ChargingStateCondition -> {
                    json.put("type", "CHARGING_STATE")
                    json.put("requireCharging", c.requireCharging)
                }
                is WifiConnectedCondition -> {
                    json.put("type", "WIFI_CONNECTED")
                    json.put("requireConnected", c.requireConnected)
                    c.requiredSsid?.let { json.put("requiredSsid", it) }
                }
                is BluetoothConnectedCondition -> {
                    json.put("type", "BLUETOOTH_CONNECTED")
                    json.put("requireConnected", c.requireConnected)
                }
                is LocationStateCondition -> {
                    json.put("type", "LOCATION_STATE")
                    json.put("latitude", c.latitude)
                    json.put("longitude", c.longitude)
                    json.put("radiusMeters", c.radiusMeters.toDouble())
                    json.put("requireInside", c.requireInside)
                }
                is ScreenStateCondition -> {
                    json.put("type", "SCREEN_STATE")
                    json.put("requireScreenOn", c.requireScreenOn)
                }
                is AppForegroundCondition -> {
                    json.put("type", "APP_FOREGROUND")
                    json.put("targetPackage", c.targetPackage)
                    json.put("requireForeground", c.requireForeground)
                }
            }
            if (json.length() > 0) {
                array.put(json)
            }
        }
        return array.toString()
    }

    fun deserializeConditions(conditionsJson: String?): List<Condition> {
        if (conditionsJson.isNullOrBlank()) return emptyList()
        val list = mutableListOf<Condition>()
        try {
            val array = JSONArray(conditionsJson)
            for (i in 0 until array.length()) {
                val json = array.getJSONObject(i)
                when (json.optString("type")) {
                    "DAY_OF_WEEK" -> {
                        val days = mutableSetOf<Int>()
                        val daysArray = json.optJSONArray("allowedDays")
                        if (daysArray != null) {
                            for (j in 0 until daysArray.length()) {
                                days.add(daysArray.getInt(j))
                            }
                        }
                        list.add(DayOfWeekCondition(days))
                    }
                    "TIME_RANGE" -> {
                        val sH = json.optInt("startHour", 0)
                        val sM = json.optInt("startMinute", 0)
                        val eH = json.optInt("endHour", 23)
                        val eM = json.optInt("endMinute", 59)
                        list.add(TimeRangeCondition(sH, sM, eH, eM))
                    }
                    "BATTERY_LEVEL" -> {
                        val min = if (json.has("minPercent")) json.getInt("minPercent") else null
                        val max = if (json.has("maxPercent")) json.getInt("maxPercent") else null
                        list.add(BatteryLevelCondition(min, max))
                    }
                    "CHARGING_STATE" -> {
                        val req = json.optBoolean("requireCharging", true)
                        list.add(ChargingStateCondition(req))
                    }
                    "WIFI_CONNECTED" -> {
                        val req = json.optBoolean("requireConnected", true)
                        val ssid = json.optString("requiredSsid", "").ifEmpty { null }
                        list.add(WifiConnectedCondition(req, ssid))
                    }
                    "BLUETOOTH_CONNECTED" -> {
                        val req = json.optBoolean("requireConnected", true)
                        list.add(BluetoothConnectedCondition(req))
                    }
                    "LOCATION_STATE" -> {
                        val lat = json.optDouble("latitude", 0.0)
                        val lng = json.optDouble("longitude", 0.0)
                        val radius = json.optDouble("radiusMeters", 250.0).toFloat()
                        val reqInside = json.optBoolean("requireInside", true)
                        list.add(LocationStateCondition(lat, lng, radius, reqInside))
                    }
                    "SCREEN_STATE" -> {
                        val reqOn = json.optBoolean("requireScreenOn", true)
                        list.add(ScreenStateCondition(reqOn))
                    }
                    "APP_FOREGROUND" -> {
                        val pkg = json.optString("targetPackage", "")
                        val reqFg = json.optBoolean("requireForeground", true)
                        list.add(AppForegroundCondition(pkg, reqFg))
                    }
                }
            }
        } catch (e: Exception) {
            // Return empty list on parse failure
        }
        return list
    }

    // --- ACTION SERIALIZATION ---

    fun serializeActions(actions: List<Action>): String {
        val array = JSONArray()
        for (a in actions) {
            val json = JSONObject()
            json.put("type", a.type.name)
            when (a) {
                is SoundModeAction -> {
                    json.put("targetMode", a.targetMode.name)
                }
                is NotificationAction -> {
                    json.put("title", a.title)
                    json.put("message", a.message)
                    if (a.buttons.isNotEmpty()) {
                        val btnArr = JSONArray()
                        for (btn in a.buttons) {
                            val btnJson = JSONObject()
                            btnJson.put("id", btn.id)
                            btnJson.put("label", btn.label)
                            btnJson.put("actionType", btn.actionType.name)
                            if (btn.phoneNumber != null) btnJson.put("phoneNumber", btn.phoneNumber)
                            if (btn.contactName != null) btnJson.put("contactName", btn.contactName)
                            btnArr.put(btnJson)
                        }
                        json.put("buttons", btnArr)
                    }
                }
                is DelayAction -> {
                    json.put("durationSeconds", a.durationSeconds)
                }
                is SettingAction -> {
                    json.put("settingType", a.settingType.name)
                    json.put("targetState", a.targetState)
                }
                is CallAction -> {
                    json.put("subType", a.subType.name)
                    if (a.phoneNumber != null) json.put("phoneNumber", a.phoneNumber)
                    if (a.contactName != null) json.put("contactName", a.contactName)
                }
                is SmsAction -> {
                    json.put("subType", a.subType.name)
                    json.put("phoneNumber", a.phoneNumber)
                    if (a.contactName != null) json.put("contactName", a.contactName)
                    json.put("messageText", a.messageText)
                }
                is MessageAppAction -> {
                    json.put("appType", a.appType.name)
                    if (a.phoneNumber != null) json.put("phoneNumber", a.phoneNumber)
                    json.put("messageText", a.messageText)
                }
                is LaunchAppAction -> {
                    if (a.packageName != null) json.put("packageName", a.packageName)
                    if (a.appName != null) json.put("appName", a.appName)
                    if (a.urlOrDeepLink != null) json.put("urlOrDeepLink", a.urlOrDeepLink)
                    if (a.settingsScreen != null) json.put("settingsScreen", a.settingsScreen)
                }
                is GlobalAccessibilityAction -> {
                    json.put("actionType", a.actionType.name)
                }
                is GestureAction -> {
                    json.put("gestureType", a.gestureType.name)
                    json.put("startX", a.startX.toDouble())
                    json.put("startY", a.startY.toDouble())
                    json.put("endX", a.endX.toDouble())
                    json.put("endY", a.endY.toDouble())
                    json.put("durationMs", a.durationMs)
                    if (a.textToEnter != null) json.put("textToEnter", a.textToEnter)
                }
                is VolumeAction -> {
                    json.put("streamType", a.streamType.name)
                    json.put("volumePercent", a.volumePercent)
                }
                is VibrateAction -> {
                    json.put("durationMs", a.durationMs)
                }
                is PlaySoundAction -> {
                    json.put("soundType", a.soundType.name)
                }
                is LocationAction -> {
                    json.put("subType", a.subType.name)
                    if (a.destinationLatitude != null) json.put("destinationLatitude", a.destinationLatitude)
                    if (a.destinationLongitude != null) json.put("destinationLongitude", a.destinationLongitude)
                    if (a.destinationLabel != null) json.put("destinationLabel", a.destinationLabel)
                }
                is AlarmClockAction -> {
                    json.put("subType", a.subType.name)
                    json.put("hour", a.hour)
                    json.put("minute", a.minute)
                    json.put("timerSeconds", a.timerSeconds)
                    json.put("message", a.message)
                }
                is AutomationControlAction -> {
                    json.put("subType", a.subType.name)
                    json.put("targetAutomationId", a.targetAutomationId)
                    if (a.targetAutomationName != null) json.put("targetAutomationName", a.targetAutomationName)
                }
                is ShowToastAction -> {
                    json.put("message", a.message)
                }
            }
            array.put(json)
        }
        return array.toString()
    }

    fun deserializeActions(
        actionsJson: String?,
        legacySoundMode: String = "RING",
        soundExecutor: ((SoundMode) -> ActionResult)? = null,
        notificationExecutor: ((String, String) -> ActionResult)? = null,
        notificationButtonExecutor: ((String, String, List<NotificationButton>) -> ActionResult)? = null,
        settingExecutor: ((SettingType, Boolean) -> ActionResult)? = null,
        telephonyExecutor: (suspend (CallSubType, String?, String?) -> ActionResult)? = null,
        smsExecutor: (suspend (SmsSubType, String, String?, String) -> ActionResult)? = null,
        messageAppExecutor: (suspend (MessageAppType, String?, String) -> ActionResult)? = null,
        appLaunchExecutor: (suspend (String?, String?, String?) -> ActionResult)? = null,
        globalActionExecutor: (suspend (GlobalActionType) -> ActionResult)? = null,
        gestureExecutor: (suspend (GestureType, Float, Float, Float, Float, Long, String?) -> ActionResult)? = null,
        volumeExecutor: (suspend (VolumeStreamType, Int) -> ActionResult)? = null,
        vibrateExecutor: (suspend (Long) -> ActionResult)? = null,
        playSoundExecutor: (suspend (SoundPlayType) -> ActionResult)? = null,
        locationActionExecutor: (suspend (LocationActionType, Double?, Double?, String?) -> ActionResult)? = null,
        alarmClockExecutor: (suspend (AlarmClockSubType, Int, Int, Int, String) -> ActionResult)? = null,
        automationControlExecutor: (suspend (AutomationControlSubType, String) -> ActionResult)? = null,
        toastExecutor: (suspend (String) -> ActionResult)? = null
    ): List<Action> {
        val soundExec = soundExecutor ?: { mode -> ActionResult(isSuccess = true, message = "Set sound mode to $mode") }

        if (actionsJson.isNullOrBlank()) {
            val mode = try {
                SoundMode.valueOf(legacySoundMode)
            } catch (e: Exception) {
                SoundMode.RING
            }
            return listOf(SoundModeAction(mode, soundExec))
        }

        val list = mutableListOf<Action>()
        try {
            val array = JSONArray(actionsJson)
            for (i in 0 until array.length()) {
                val json = array.getJSONObject(i)
                val typeStr = json.optString("type")
                val actionType = try {
                    ActionType.valueOf(typeStr)
                } catch (e: Exception) {
                    null
                }

                when (actionType) {
                    ActionType.SOUND_MODE -> {
                        val modeStr = json.optString("targetMode", "RING")
                        val mode = try {
                            SoundMode.valueOf(modeStr)
                        } catch (e: Exception) {
                            SoundMode.RING
                        }
                        list.add(SoundModeAction(mode, soundExec))
                    }
                    ActionType.NOTIFICATION -> {
                        val title = json.optString("title", "Automation")
                        val message = json.optString("message", "Automation executed")
                        val buttons = mutableListOf<NotificationButton>()
                        val btnArr = json.optJSONArray("buttons")
                        if (btnArr != null) {
                            for (b in 0 until btnArr.length()) {
                                val bObj = btnArr.getJSONObject(b)
                                val bId = bObj.optString("id", java.util.UUID.randomUUID().toString())
                                val bLabel = bObj.optString("label", "Action")
                                val bTypeStr = bObj.optString("actionType", NotificationButtonType.DIAL.name)
                                val bType = try {
                                    NotificationButtonType.valueOf(bTypeStr)
                                } catch (e: Exception) {
                                    NotificationButtonType.DIAL
                                }
                                val bPhone = if (bObj.has("phoneNumber")) bObj.optString("phoneNumber").ifEmpty { null } else null
                                val bContact = if (bObj.has("contactName")) bObj.optString("contactName").ifEmpty { null } else null
                                buttons.add(NotificationButton(bId, bLabel, bType, bPhone, bContact))
                            }
                        }
                        val exec: ((String, String, List<NotificationButton>) -> ActionResult)? = when {
                            notificationButtonExecutor != null -> notificationButtonExecutor
                            notificationExecutor != null -> { t, m, _ -> notificationExecutor(t, m) }
                            else -> null
                        }
                        list.add(NotificationAction(title, message, buttons, exec))
                    }
                    ActionType.DELAY -> {
                        val duration = json.optInt("durationSeconds", 5)
                        list.add(DelayAction(duration))
                    }
                    ActionType.SETTING -> {
                        val setStr = json.optString("settingType", SettingType.WIFI.name)
                        val settingType = try {
                            SettingType.valueOf(setStr)
                        } catch (e: Exception) {
                            SettingType.WIFI
                        }
                        val targetState = json.optBoolean("targetState", true)
                        list.add(SettingAction(settingType, targetState, settingExecutor))
                    }
                    ActionType.CALL -> {
                        val subTypeStr = json.optString("subType", CallSubType.OPEN_DIALER.name)
                        val subType = try { CallSubType.valueOf(subTypeStr) } catch (e: Exception) { CallSubType.OPEN_DIALER }
                        val phone = if (json.has("phoneNumber")) json.optString("phoneNumber").ifEmpty { null } else null
                        val contact = if (json.has("contactName")) json.optString("contactName").ifEmpty { null } else null
                        list.add(CallAction(subType, phone, contact, telephonyExecutor))
                    }
                    ActionType.SMS -> {
                        val subTypeStr = json.optString("subType", SmsSubType.COMPOSE.name)
                        val subType = try { SmsSubType.valueOf(subTypeStr) } catch (e: Exception) { SmsSubType.COMPOSE }
                        val phone = json.optString("phoneNumber", "")
                        val contact = if (json.has("contactName")) json.optString("contactName").ifEmpty { null } else null
                        val text = json.optString("messageText", "")
                        list.add(SmsAction(subType, phone, contact, text, smsExecutor))
                    }
                    ActionType.MESSAGE_APP -> {
                        val appTypeStr = json.optString("appType", MessageAppType.WHATSAPP.name)
                        val appType = try { MessageAppType.valueOf(appTypeStr) } catch (e: Exception) { MessageAppType.WHATSAPP }
                        val phone = if (json.has("phoneNumber")) json.optString("phoneNumber").ifEmpty { null } else null
                        val text = json.optString("messageText", "")
                        list.add(MessageAppAction(appType, phone, text, messageAppExecutor))
                    }
                    ActionType.LAUNCH_APP -> {
                        val pkg = if (json.has("packageName")) json.optString("packageName").ifEmpty { null } else null
                        val appName = if (json.has("appName")) json.optString("appName").ifEmpty { null } else null
                        val url = if (json.has("urlOrDeepLink")) json.optString("urlOrDeepLink").ifEmpty { null } else null
                        val settings = if (json.has("settingsScreen")) json.optString("settingsScreen").ifEmpty { null } else null
                        list.add(LaunchAppAction(pkg, appName, url, settings, appLaunchExecutor))
                    }
                    ActionType.ACCESSIBILITY_GLOBAL -> {
                        val actStr = json.optString("actionType", GlobalActionType.HOME.name)
                        val act = try { GlobalActionType.valueOf(actStr) } catch (e: Exception) { GlobalActionType.HOME }
                        list.add(GlobalAccessibilityAction(act, globalActionExecutor))
                    }
                    ActionType.GESTURE -> {
                        val gStr = json.optString("gestureType", GestureType.TAP.name)
                        val gType = try { GestureType.valueOf(gStr) } catch (e: Exception) { GestureType.TAP }
                        val sX = json.optDouble("startX", 0.0).toFloat()
                        val sY = json.optDouble("startY", 0.0).toFloat()
                        val eX = json.optDouble("endX", 0.0).toFloat()
                        val eY = json.optDouble("endY", 0.0).toFloat()
                        val dur = json.optLong("durationMs", 300L)
                        val text = if (json.has("textToEnter")) json.optString("textToEnter").ifEmpty { null } else null
                        list.add(GestureAction(gType, sX, sY, eX, eY, dur, text, gestureExecutor))
                    }
                    ActionType.VOLUME -> {
                        val stStr = json.optString("streamType", VolumeStreamType.MEDIA.name)
                        val stream = try { VolumeStreamType.valueOf(stStr) } catch (e: Exception) { VolumeStreamType.MEDIA }
                        val vol = json.optInt("volumePercent", 50)
                        list.add(VolumeAction(stream, vol, volumeExecutor))
                    }
                    ActionType.VIBRATE -> {
                        val dur = json.optLong("durationMs", 500L)
                        list.add(VibrateAction(dur, vibrateExecutor))
                    }
                    ActionType.PLAY_SOUND -> {
                        val stStr = json.optString("soundType", SoundPlayType.NOTIFICATION.name)
                        val sound = try { SoundPlayType.valueOf(stStr) } catch (e: Exception) { SoundPlayType.NOTIFICATION }
                        list.add(PlaySoundAction(sound, playSoundExecutor))
                    }
                    ActionType.LOCATION_ACTION -> {
                        val subStr = json.optString("subType", LocationActionType.NOTIFY_CURRENT_LOCATION.name)
                        val sub = try { LocationActionType.valueOf(subStr) } catch (e: Exception) { LocationActionType.NOTIFY_CURRENT_LOCATION }
                        val lat = if (json.has("destinationLatitude")) json.optDouble("destinationLatitude") else null
                        val lng = if (json.has("destinationLongitude")) json.optDouble("destinationLongitude") else null
                        val label = if (json.has("destinationLabel")) json.optString("destinationLabel").ifEmpty { null } else null
                        list.add(LocationAction(sub, lat, lng, label, locationActionExecutor))
                    }
                    ActionType.ALARM_CLOCK -> {
                        val subStr = json.optString("subType", AlarmClockSubType.SET_ALARM.name)
                        val sub = try { AlarmClockSubType.valueOf(subStr) } catch (e: Exception) { AlarmClockSubType.SET_ALARM }
                        val h = json.optInt("hour", 7)
                        val m = json.optInt("minute", 0)
                        val tSec = json.optInt("timerSeconds", 60)
                        val msg = json.optString("message", "Automation Alarm")
                        list.add(AlarmClockAction(sub, h, m, tSec, msg, alarmClockExecutor))
                    }
                    ActionType.AUTOMATION_CONTROL -> {
                        val subStr = json.optString("subType", AutomationControlSubType.RUN_NOW.name)
                        val sub = try { AutomationControlSubType.valueOf(subStr) } catch (e: Exception) { AutomationControlSubType.RUN_NOW }
                        val targetId = json.optString("targetAutomationId", "")
                        val targetName = if (json.has("targetAutomationName")) json.optString("targetAutomationName").ifEmpty { null } else null
                        list.add(AutomationControlAction(sub, targetId, targetName, automationControlExecutor))
                    }
                    ActionType.SHOW_TOAST -> {
                        val msg = json.optString("message", "")
                        list.add(ShowToastAction(msg, toastExecutor))
                    }
                    null -> {}
                }
            }
        } catch (e: Exception) {
            val mode = try {
                SoundMode.valueOf(legacySoundMode)
            } catch (ex: Exception) {
                SoundMode.RING
            }
            return listOf(SoundModeAction(mode, soundExec))
        }

        if (list.isEmpty()) {
            val mode = try {
                SoundMode.valueOf(legacySoundMode)
            } catch (e: Exception) {
                SoundMode.RING
            }
            return listOf(SoundModeAction(mode, soundExec))
        }

        return list
    }
}
