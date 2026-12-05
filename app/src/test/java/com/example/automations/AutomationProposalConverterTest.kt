package com.example.automations

import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GeofenceTrigger
import com.example.automations.domain.model.NotificationAction
import com.example.automations.domain.model.NotificationButtonType
import com.example.automations.domain.model.SoundMode
import com.example.automations.domain.model.SoundModeAction
import com.example.automations.domain.model.TriggerType
import com.example.automations.service.ai.*
import org.junit.Assert.*
import org.junit.Test

class AutomationProposalConverterTest {

    @Test
    fun `converts college reminder proposal with location and contact resolution`() {
        val proposal = AutomationProposal(
            suggestedName = "College — Remind me to call Mom",
            explanation = "When arriving at college, notifies you to call Mom.",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                transition = GeofenceTransitionType.ENTER,
                locationName = "College",
                radiusMeters = 250f
            ),
            conditions = emptyList(),
            actions = listOf(
                ActionProposal(
                    type = "NOTIFICATION",
                    notificationTitle = "College Arrival",
                    notificationMessage = "You've reached college. Call Mom.",
                    buttonLabel = "Call Mom",
                    buttonActionType = NotificationButtonType.DIAL,
                    contactName = "Mom"
                )
            ),
            missingInformation = listOf("LOCATION_COORDINATES", "CONTACT_PHONE_NUMBER")
        )

        val automation = AutomationProposalConverter.convertToAutomation(
            proposal = proposal,
            overrideLatitude = 12.9716,
            overrideLongitude = 77.5946,
            overrideRadiusMeters = 250f,
            overrideContactName = "Mom",
            overridePhoneNumber = "+1555123456"
        )

        assertEquals("College — Remind me to call Mom", automation.name)
        assertTrue(automation.trigger is GeofenceTrigger)
        val geo = automation.trigger as GeofenceTrigger
        assertEquals(12.9716, geo.latitude, 0.0001)
        assertEquals(77.5946, geo.longitude, 0.0001)
        assertEquals(250f, geo.radiusMeters, 0.01f)
        assertEquals(GeofenceTransitionType.ENTER, geo.transitionType)
        assertEquals("College", geo.locationName)

        assertEquals(1, automation.actions.size)
        assertTrue(automation.actions[0] is NotificationAction)
        val notif = automation.actions[0] as NotificationAction
        assertEquals("College Arrival", notif.title)
        assertEquals(1, notif.buttons.size)
        val btn = notif.buttons[0]
        assertEquals("Call Mom", btn.label)
        assertEquals(NotificationButtonType.DIAL, btn.actionType)
        assertEquals("+1555123456", btn.phoneNumber)
        assertEquals("Mom", btn.contactName)
    }

    @Test
    fun `converts leave home vibrate proposal accurately`() {
        val proposal = AutomationProposal(
            suggestedName = "Home — Vibrate on departure",
            explanation = "When you leave Home, sets phone to Vibrate.",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                transition = GeofenceTransitionType.EXIT,
                locationName = "Home",
                latitude = 37.7749,
                longitude = -122.4194,
                radiusMeters = 250f
            ),
            conditions = emptyList(),
            actions = listOf(
                ActionProposal(
                    type = "SOUND_MODE",
                    soundMode = SoundMode.VIBRATE
                )
            )
        )

        val automation = AutomationProposalConverter.convertToAutomation(proposal)
        assertEquals("Home — Vibrate on departure", automation.name)
        val geo = automation.trigger as GeofenceTrigger
        assertEquals(GeofenceTransitionType.EXIT, geo.transitionType)
        assertEquals(250f, geo.radiusMeters, 0.01f)
        assertEquals(1, automation.actions.size)
        val soundAction = automation.actions[0] as SoundModeAction
        assertEquals(SoundMode.VIBRATE, soundAction.targetMode)
    }

    @Test
    fun `applies safe defaults if fields are empty`() {
        val proposal = AutomationProposal(
            suggestedName = "   ",
            explanation = "Empty proposal",
            trigger = TriggerProposal(type = TriggerType.GEOFENCE),
            actions = emptyList()
        )

        val automation = AutomationProposalConverter.convertToAutomation(proposal)
        assertEquals("My Automation", automation.name)
        assertTrue(automation.isEnabled)
        assertEquals(1, automation.actions.size)
        assertTrue(automation.actions[0] is SoundModeAction)
    }
}
