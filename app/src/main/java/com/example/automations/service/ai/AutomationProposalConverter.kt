package com.example.automations.service.ai

import com.example.automations.domain.model.*
import com.example.automations.util.WifiHelper
import java.util.UUID

/**
 * Validates and converts an AI-generated [AutomationProposal] into concrete domain [Automation] models.
 * Strictly guarantees that no arbitrary or unsafe actions are created.
 */
object AutomationProposalConverter {

    fun convertToAutomation(
        proposal: AutomationProposal,
        existingId: String? = null,
        overrideLatitude: Double? = null,
        overrideLongitude: Double? = null,
        overrideRadiusMeters: Float? = null,
        overridePhoneNumber: String? = null,
        overrideContactName: String? = null,
        overrideTransitionType: GeofenceTransitionType? = null
    ): Automation {
        val automationId = existingId ?: UUID.randomUUID().toString()
        val name = proposal.suggestedName.trim().ifEmpty { "My Automation" }

        // 1. Build Trigger
        val trigger: Trigger = when (proposal.trigger.type) {
            TriggerType.GEOFENCE -> {
                val lat = overrideLatitude ?: proposal.trigger.latitude ?: 12.9716
                val lng = overrideLongitude ?: proposal.trigger.longitude ?: 77.5946
                val rad = (overrideRadiusMeters ?: proposal.trigger.radiusMeters).coerceIn(50f, 5000f)
                val transition = overrideTransitionType ?: proposal.trigger.transition
                GeofenceTrigger(
                    latitude = lat,
                    longitude = lng,
                    radiusMeters = rad,
                    transitionType = transition,
                    locationName = proposal.trigger.locationName
                )
            }
            TriggerType.TIME -> {
                val h = (proposal.trigger.hour ?: 8).coerceIn(0, 23)
                val m = (proposal.trigger.minute ?: 0).coerceIn(0, 59)
                TimeTrigger(
                    hour = h,
                    minute = m,
                    daysOfWeek = proposal.trigger.daysOfWeek,
                    isRecurring = proposal.trigger.daysOfWeek.isNotEmpty()
                )
            }
            TriggerType.WIFI -> {
                WifiTrigger(
                    networkSsid = WifiHelper.normalizeSsid(proposal.trigger.wifiSsid),
                    isConnected = proposal.trigger.wifiConnected
                )
            }
            TriggerType.BLUETOOTH -> {
                BluetoothTrigger(
                    deviceName = proposal.trigger.bluetoothName,
                    isConnected = proposal.trigger.bluetoothConnected
                )
            }
            TriggerType.BATTERY -> {
                BatteryTrigger(
                    thresholdPercent = proposal.trigger.batteryPercent?.coerceIn(0, 100),
                    isCharging = proposal.trigger.batteryCharging
                )
            }
            TriggerType.DEVICE_STATE -> {
                DeviceStateTrigger(
                    state = proposal.trigger.deviceState ?: DeviceStateType.SCREEN_ON
                )
            }
            TriggerType.NOTIFICATION -> {
                NotificationTrigger(
                    targetPackage = proposal.trigger.notificationPackage,
                    titleKeyword = proposal.trigger.notificationTitleKeyword,
                    textKeyword = proposal.trigger.notificationTextKeyword
                )
            }
            else -> {
                GeofenceTrigger(
                    latitude = overrideLatitude ?: 12.9716,
                    longitude = overrideLongitude ?: 77.5946,
                    radiusMeters = 250f,
                    transitionType = GeofenceTransitionType.ENTER
                )
            }
        }

        // 2. Build Conditions
        val conditions = mutableListOf<Condition>()
        for (c in proposal.conditions) {
            when (c.type.uppercase()) {
                "DAY_OF_WEEK" -> {
                    if (c.allowedDays.isNotEmpty()) {
                        conditions.add(DayOfWeekCondition(c.allowedDays))
                    }
                }
                "TIME_RANGE" -> {
                    if (c.startHour != null && c.endHour != null) {
                        conditions.add(
                            TimeRangeCondition(
                                startHour = c.startHour.coerceIn(0, 23),
                                startMinute = (c.startMinute ?: 0).coerceIn(0, 59),
                                endHour = c.endHour.coerceIn(0, 23),
                                endMinute = (c.endMinute ?: 0).coerceIn(0, 59)
                            )
                        )
                    }
                }
                "CHARGING" -> {
                    conditions.add(ChargingStateCondition(c.requireCharging ?: true))
                }
                "WIFI" -> {
                    conditions.add(WifiConnectedCondition(c.requireWifiConnected ?: true, WifiHelper.normalizeSsid(c.wifiSsid)))
                }
                "BATTERY" -> {
                    conditions.add(BatteryLevelCondition(c.minBatteryPercent, c.maxBatteryPercent))
                }
                "SCREEN" -> {
                    conditions.add(ScreenStateCondition(c.requireScreenOn ?: true))
                }
                "LOCATION" -> {
                    val lat = overrideLatitude ?: 12.9716
                    val lng = overrideLongitude ?: 77.5946
                    conditions.add(LocationStateCondition(latitude = lat, longitude = lng, radiusMeters = 250f, requireInside = c.requireInsideLocation ?: true))
                }
            }
        }

        // 3. Build Actions
        val actions = mutableListOf<Action>()
        for (a in proposal.actions) {
            when (a.type.uppercase()) {
                "SOUND_MODE" -> {
                    actions.add(SoundModeAction(a.soundMode ?: SoundMode.SILENT))
                }
                "NOTIFICATION" -> {
                    val title = a.notificationTitle?.trim()?.ifEmpty { "Notification" } ?: "Notification"
                    val message = a.notificationMessage?.trim()?.ifEmpty { "Automation triggered" } ?: "Automation triggered"

                    val buttons = mutableListOf<NotificationButton>()
                    if (!a.buttonLabel.isNullOrBlank()) {
                        val phone = overridePhoneNumber ?: a.phoneNumber
                        val contact = overrideContactName ?: a.contactName
                        buttons.add(
                            NotificationButton(
                                label = a.buttonLabel.trim(),
                                actionType = a.buttonActionType,
                                phoneNumber = phone,
                                contactName = contact
                            )
                        )
                    }
                    actions.add(NotificationAction(title, message, buttons))
                }
                "CALL" -> {
                    actions.add(CallAction(
                        subType = a.callSubType ?: CallSubType.OPEN_DIALER,
                        phoneNumber = (overridePhoneNumber ?: a.phoneNumber ?: "").trim()
                    ))
                }
                "SMS" -> {
                    actions.add(SmsAction(
                        subType = a.smsSubType ?: SmsSubType.COMPOSE,
                        phoneNumber = (overridePhoneNumber ?: a.phoneNumber ?: "").trim(),
                        messageText = a.messageText?.trim() ?: "Hello from Automations"
                    ))
                }
                "MESSAGE_APP" -> {
                    actions.add(MessageAppAction(
                        appType = a.messageAppType ?: MessageAppType.WHATSAPP,
                        phoneNumber = (overridePhoneNumber ?: a.phoneNumber ?: "").trim(),
                        messageText = a.messageText?.trim() ?: "Hello from Automations"
                    ))
                }
                "LAUNCH_APP" -> {
                    actions.add(LaunchAppAction(
                        packageName = a.targetPackage,
                        urlOrDeepLink = a.url,
                        settingsScreen = a.settingsScreen
                    ))
                }
                "GLOBAL_NAV" -> {
                    actions.add(GlobalAccessibilityAction(
                        actionType = a.globalActionType ?: GlobalActionType.HOME
                    ))
                }
                "GESTURE" -> {
                    actions.add(GestureAction(
                        gestureType = a.gestureType ?: GestureType.TAP,
                        startX = a.gestureStartX ?: 500f,
                        startY = a.gestureStartY ?: 500f,
                        endX = a.gestureEndX ?: 500f,
                        endY = a.gestureEndY ?: 500f
                    ))
                }
                "VOLUME" -> {
                    actions.add(VolumeAction(
                        streamType = a.volumeStreamType ?: VolumeStreamType.MEDIA,
                        volumePercent = (a.volumePercent ?: 50).coerceIn(0, 100)
                    ))
                }
                "VIBRATE" -> {
                    actions.add(VibrateAction(
                        durationMs = a.vibrationDurationMs ?: 500L
                    ))
                }
                "PLAY_SOUND" -> {
                    actions.add(PlaySoundAction(
                        soundType = a.soundPlayType ?: SoundPlayType.NOTIFICATION
                    ))
                }
                "ALARM_CLOCK" -> {
                    actions.add(AlarmClockAction(
                        subType = a.alarmSubType ?: AlarmClockSubType.SET_ALARM,
                        hour = (a.alarmHour ?: 7).coerceIn(0, 23),
                        minute = (a.alarmMinute ?: 0).coerceIn(0, 59),
                        timerSeconds = a.alarmTimerSeconds ?: 60,
                        message = a.alarmMessage?.trim() ?: "Alarm"
                    ))
                }
                "TOAST" -> {
                    actions.add(ShowToastAction(
                        message = a.toastMessage?.trim() ?: "Automation triggered!"
                    ))
                }
                "DELAY" -> {
                    val sec = (a.delaySeconds ?: 5).coerceIn(1, 3600)
                    actions.add(DelayAction(sec))
                }
                "LOCATION", "LOCATION_ACTION" -> {
                    actions.add(LocationAction(
                        subType = a.locationActionType ?: LocationActionType.NOTIFY_CURRENT_LOCATION,
                        destinationLatitude = proposal.trigger.latitude,
                        destinationLongitude = proposal.trigger.longitude,
                        destinationLabel = name
                    ))
                }
                "SETTING" -> {
                    actions.add(SettingAction(
                        settingType = a.settingType ?: SettingType.WIFI,
                        targetState = a.settingTargetState ?: true
                    ))
                }
            }
        }

        // Fallback default action if no actions configured
        if (actions.isEmpty()) {
            actions.add(SoundModeAction(SoundMode.VIBRATE))
        }

        return Automation(
            id = automationId,
            name = name,
            trigger = trigger,
            conditions = conditions,
            actions = actions,
            isEnabled = true,
            cooldownMinutes = 10,
            status = AutomationStatus.ACTIVE
        )
    }
}
