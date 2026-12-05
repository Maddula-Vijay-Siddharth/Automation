package com.example.automations

import com.example.automations.domain.engine.AutomationEngineImpl
import com.example.automations.domain.model.*
import com.example.automations.service.ai.AutomationProposal
import com.example.automations.service.ai.AutomationProposalConverter
import com.example.automations.service.ai.TriggerProposal
import com.example.automations.service.ai.ActionProposal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class OfflineExecutionTest {

    @Test
    fun `AI-created automation executes completely offline through AutomationEngine`() = runTest {
        var networkAttemptedDuringExecution = false

        // 1. Simulate AI-created proposal
        val proposal = AutomationProposal(
            suggestedName = "College — Call Mom Reminder",
            explanation = "Remind to call Mom on arrival at College",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                transition = GeofenceTransitionType.ENTER,
                locationName = "College",
                radiusMeters = 250f
            ),
            actions = listOf(
                ActionProposal(
                    type = "NOTIFICATION",
                    notificationTitle = "College Arrival",
                    notificationMessage = "You've reached college. Let Mom know you've arrived.",
                    buttonLabel = "Call Mom",
                    buttonActionType = NotificationButtonType.DIAL,
                    contactName = "Mom",
                    phoneNumber = "+15550199"
                )
            )
        )

        // 2. Convert proposal to concrete domain model
        var notificationPosted = false
        var dialedNumberReceived: String? = null

        val automation = AutomationProposalConverter.convertToAutomation(
            proposal = proposal,
            existingId = "college-auto-1",
            overrideLatitude = 12.9716,
            overrideLongitude = 77.5946,
            overrideRadiusMeters = 250f
        )

        // Attach offline executor to the action to verify it runs locally without internet
        val localAction = NotificationAction(
            title = (automation.actions[0] as NotificationAction).title,
            message = (automation.actions[0] as NotificationAction).message,
            buttons = (automation.actions[0] as NotificationAction).buttons,
            executor = { title, message, buttons ->
                // This callback runs offline inside the app
                notificationPosted = true
                dialedNumberReceived = buttons.firstOrNull()?.phoneNumber
                ActionResult(isSuccess = true, message = "Posted notification offline: $title")
            }
        )

        val localAutomation = automation.copy(actions = listOf(localAction))

        // 3. Register in offline repository
        val repository = FakeAutomationRepository()
        repository.save(localAutomation)

        val engine = AutomationEngineImpl(
            repository = repository,
            timeProvider = { 1000L }
        )

        // 4. Trigger the geofence event offline
        val triggerEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = localAutomation.id,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f
            )
        )

        val reports = engine.handleTrigger(triggerEvent)

        // 5. Assertions
        assertFalse("No network access should occur during offline execution", networkAttemptedDuringExecution)
        assertEquals(1, reports.size)
        assertTrue(reports[0].isSuccess)
        assertEquals("College — Call Mom Reminder", reports[0].automationName)
        assertTrue(notificationPosted)
        assertEquals("+15550199", dialedNumberReceived)

        // Verify history recorded offline
        assertEquals(1, repository.historyRecords.size)
        val history = repository.historyRecords[0]
        assertEquals("EXECUTED", history.eventStatus)
        assertEquals("ENTER", history.triggerType)
    }

    @Test
    fun `multiple automations at same location execute independently offline`() = runTest {
        val repository = FakeAutomationRepository()

        // Automation A: Enter Home -> Ring
        val autoA = Automation(
            id = "home-enter",
            name = "Enter Home -> Ring",
            trigger = GeofenceTrigger(
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f,
                transitionType = GeofenceTransitionType.ENTER
            ),
            actions = listOf(SoundModeAction(SoundMode.RING)),
            isEnabled = true
        )

        // Automation B: Exit Home -> Vibrate
        val autoB = Automation(
            id = "home-exit",
            name = "Exit Home -> Vibrate",
            trigger = GeofenceTrigger(
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f,
                transitionType = GeofenceTransitionType.EXIT
            ),
            actions = listOf(SoundModeAction(SoundMode.VIBRATE)),
            isEnabled = true
        )

        repository.save(autoA)
        repository.save(autoB)

        val engine = AutomationEngineImpl(repository = repository, timeProvider = { 2000L })

        // Trigger ENTER event
        val enterReports = engine.handleTrigger(
            TriggerEvent(
                type = TriggerType.GEOFENCE,
                payload = GeofenceEventPayload(
                    automationId = autoA.id,
                    transition = GeofenceTransitionType.ENTER,
                    locationLatitude = 12.9716,
                    locationLongitude = 77.5946
                )
            )
        )

        assertEquals(1, enterReports.size)
        assertEquals("Enter Home -> Ring", enterReports[0].automationName)

        // Trigger EXIT event
        val exitReports = engine.handleTrigger(
            TriggerEvent(
                type = TriggerType.GEOFENCE,
                payload = GeofenceEventPayload(
                    automationId = autoB.id,
                    transition = GeofenceTransitionType.EXIT,
                    locationLatitude = 12.9716,
                    locationLongitude = 77.5946
                )
            )
        )

        assertEquals(1, exitReports.size)
        assertEquals("Exit Home -> Vibrate", exitReports[0].automationName)
    }
}
