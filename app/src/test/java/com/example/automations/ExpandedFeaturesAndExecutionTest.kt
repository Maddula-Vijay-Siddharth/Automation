package com.example.automations

import com.example.automations.data.serialization.AutomationJsonSerializer
import com.example.automations.domain.model.*
import com.example.automations.service.ai.ActionProposal
import com.example.automations.service.ai.AutomationProposal
import com.example.automations.service.ai.AutomationProposalConverter
import com.example.automations.service.ai.ConditionProposal
import com.example.automations.service.ai.TriggerProposal
import org.junit.Assert.*
import org.junit.Test

class ExpandedFeaturesAndExecutionTest {

    @Test
    fun testNotificationTriggerSerialization() {
        val trigger = NotificationTrigger(
            targetPackage = "com.whatsapp",
            titleKeyword = "Urgent",
            textKeyword = "OTP"
        )
        val json = AutomationJsonSerializer.serializeTrigger(trigger)
        val deserialized = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "NOTIFICATION",
            triggerConfigJson = json
        ) as NotificationTrigger

        assertEquals("com.whatsapp", deserialized.packageName)
        assertEquals("Urgent", deserialized.titleKeyword)
        assertEquals("OTP", deserialized.textKeyword)
        assertTrue(deserialized.matches(TriggerEvent(TriggerType.NOTIFICATION, NotificationEventPayload("com.whatsapp", "Urgent notice", "Your OTP is 1234"))))
        assertFalse(deserialized.matches(TriggerEvent(TriggerType.NOTIFICATION, NotificationEventPayload("com.telegram", "Urgent notice", "Your OTP is 1234"))))
        assertFalse(deserialized.matches(TriggerEvent(TriggerType.NOTIFICATION, NotificationEventPayload("com.whatsapp", "Hello", "Your OTP is 1234"))))
        assertFalse(deserialized.matches(TriggerEvent(TriggerType.NOTIFICATION, NotificationEventPayload("com.whatsapp", "Urgent", "No secret code"))))
    }

    @Test
    fun testExpandedConditionsSerializationAndEvaluation() {
        // Location State Condition
        val locCond = LocationStateCondition(
            latitude = 12.9716,
            longitude = 77.5946,
            radiusMeters = 250f,
            requireInside = true
        )
        val locJson = AutomationJsonSerializer.serializeConditions(listOf(locCond))
        val deserializedLoc = AutomationJsonSerializer.deserializeConditions(locJson).first() as LocationStateCondition

        assertEquals(12.9716, deserializedLoc.latitude, 0.001)
        assertEquals(77.5946, deserializedLoc.longitude, 0.001)
        assertEquals(250f, deserializedLoc.radiusMeters, 0.1f)
        assertTrue(deserializedLoc.requireInside)

        // Screen State Condition
        val screenCond = ScreenStateCondition(requireScreenOn = true)
        val screenJson = AutomationJsonSerializer.serializeConditions(listOf(screenCond))
        val deserializedScreen = AutomationJsonSerializer.deserializeConditions(screenJson).first() as ScreenStateCondition
        assertTrue(deserializedScreen.requireScreenOn)
    }

    @Test
    fun testTelephonyAndMessagingActionsSerialization() {
        val callAct = CallAction(subType = CallSubType.DIRECT_CALL, phoneNumber = "+1234567890")
        val smsAct = SmsAction(subType = SmsSubType.DIRECT_SEND, phoneNumber = "+1234567890", messageText = "Running late")
        val msgAct = MessageAppAction(appType = MessageAppType.WHATSAPP, phoneNumber = "+1234567890", messageText = "See you soon")

        val json = AutomationJsonSerializer.serializeActions(listOf(callAct, smsAct, msgAct))
        val deserialized = AutomationJsonSerializer.deserializeActions(json)

        assertEquals(3, deserialized.size)
        val c = deserialized[0] as CallAction
        assertEquals(CallSubType.DIRECT_CALL, c.subType)
        assertEquals("+1234567890", c.phoneNumber)

        val s = deserialized[1] as SmsAction
        assertEquals(SmsSubType.DIRECT_SEND, s.subType)
        assertEquals("+1234567890", s.phoneNumber)
        assertEquals("Running late", s.messageText)

        val m = deserialized[2] as MessageAppAction
        assertEquals(MessageAppType.WHATSAPP, m.appType)
        assertEquals("+1234567890", m.phoneNumber)
        assertEquals("See you soon", m.messageText)
    }

    @Test
    fun testAppLaunchAndGlobalNavigationActionsSerialization() {
        val launchAct = LaunchAppAction(
            packageName = "com.spotify.music"
        )
        val navAct = GlobalAccessibilityAction(actionType = GlobalActionType.HOME)
        val gestureAct = GestureAction(
            gestureType = GestureType.TAP,
            startX = 50f,
            startY = 75f
        )

        val json = AutomationJsonSerializer.serializeActions(listOf(launchAct, navAct, gestureAct))
        val deserialized = AutomationJsonSerializer.deserializeActions(json)

        assertEquals(3, deserialized.size)
        val l = deserialized[0] as LaunchAppAction
        assertEquals("com.spotify.music", l.packageName)

        val n = deserialized[1] as GlobalAccessibilityAction
        assertEquals(GlobalActionType.HOME, n.actionType)

        val g = deserialized[2] as GestureAction
        assertEquals(GestureType.TAP, g.gestureType)
        assertEquals(50f, g.startX, 0.01f)
        assertEquals(75f, g.startY, 0.01f)
    }

    @Test
    fun testDeviceControlActionsSerialization() {
        val volAct = VolumeAction(streamType = VolumeStreamType.MEDIA, volumePercent = 80)
        val vibAct = VibrateAction(durationMs = 500L)
        val sndAct = PlaySoundAction(soundType = SoundPlayType.RINGTONE)
        val alarmAct = AlarmClockAction(subType = AlarmClockSubType.SET_ALARM, hour = 6, minute = 30, message = "Wake Up")
        val toastAct = ShowToastAction(message = "Done!")

        val json = AutomationJsonSerializer.serializeActions(listOf(volAct, vibAct, sndAct, alarmAct, toastAct))
        val deserialized = AutomationJsonSerializer.deserializeActions(json)

        assertEquals(5, deserialized.size)
        val v = deserialized[0] as VolumeAction
        assertEquals(VolumeStreamType.MEDIA, v.streamType)
        assertEquals(80, v.volumePercent)

        val vb = deserialized[1] as VibrateAction
        assertEquals(500L, vb.durationMs)

        val ps = deserialized[2] as PlaySoundAction
        assertEquals(SoundPlayType.RINGTONE, ps.soundType)

        val a = deserialized[3] as AlarmClockAction
        assertEquals(AlarmClockSubType.SET_ALARM, a.subType)
        assertEquals(6, a.hour)
        assertEquals(30, a.minute)
        assertEquals("Wake Up", a.message)

        val t = deserialized[4] as ShowToastAction
        assertEquals("Done!", t.message)
    }

    @Test
    fun testProposalConverterWithExpandedActions() {
        val proposal = AutomationProposal(
            suggestedName = "Urgent Office Call",
            explanation = "Place call when urgent notification arrives",
            trigger = TriggerProposal(
                type = TriggerType.NOTIFICATION,
                notificationPackage = "com.slack",
                notificationTitleKeyword = "URGENT"
            ),
            conditions = listOf(
                ConditionProposal(
                    type = "SCREEN",
                    requireScreenOn = true
                )
            ),
            actions = listOf(
                ActionProposal(
                    type = "CALL",
                    callSubType = CallSubType.DIRECT_CALL,
                    phoneNumber = "+1987654321"
                ),
                ActionProposal(
                    type = "TOAST",
                    toastMessage = "Calling manager..."
                )
            )
        )

        val automation = AutomationProposalConverter.convertToAutomation(proposal)

        assertEquals("Urgent Office Call", automation.name)
        assertTrue(automation.trigger is NotificationTrigger)
        val notifTrigger = automation.trigger as NotificationTrigger
        assertEquals("com.slack", notifTrigger.packageName)
        assertEquals("URGENT", notifTrigger.titleKeyword)

        assertEquals(1, automation.conditions.size)
        assertTrue(automation.conditions[0] is ScreenStateCondition)

        assertEquals(2, automation.actions.size)
        val callAction = automation.actions[0] as CallAction
        assertEquals(CallSubType.DIRECT_CALL, callAction.subType)
        assertEquals("+1987654321", callAction.phoneNumber)

        val toastAction = automation.actions[1] as ShowToastAction
        assertEquals("Calling manager...", toastAction.message)
    }
}
