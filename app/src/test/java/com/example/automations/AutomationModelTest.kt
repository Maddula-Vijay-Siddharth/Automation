package com.example.automations

import com.example.automations.domain.model.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AutomationModelTest {

    @Test
    fun testGeofenceTriggerMatching() {
        val trigger = GeofenceTrigger(
            latitude = 12.9716,
            longitude = 77.5946,
            radiusMeters = 250f,
            transitionType = GeofenceTransitionType.ENTER
        )

        // Matching ENTER event
        val enterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload("test-id", GeofenceTransitionType.ENTER)
        )
        assertTrue(trigger.matches(enterEvent))

        // Non-matching EXIT event
        val exitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload("test-id", GeofenceTransitionType.EXIT)
        )
        assertFalse(trigger.matches(exitEvent))

        // Non-matching trigger type
        val otherEvent = TriggerEvent(
            type = TriggerType.TIME,
            payload = "time_event"
        )
        assertFalse(trigger.matches(otherEvent))
    }

    @Test
    fun testSoundModeActionExecution() = runTest {
        var capturedMode: SoundMode? = null
        val action = SoundModeAction(SoundMode.VIBRATE) { mode ->
            capturedMode = mode
            ActionResult(isSuccess = true, message = "Set to $mode")
        }

        assertEquals(ActionType.SOUND_MODE, action.type)
        assertEquals("Set sound mode to Vibrate", action.description())

        val context = ExecutionContext(
            automationId = "test-auto",
            triggerEvent = TriggerEvent(TriggerType.APP, "manual")
        )

        val result = action.execute(context)
        assertTrue(result.isSuccess)
        assertEquals(SoundMode.VIBRATE, capturedMode)
    }

    @Test
    fun testAlwaysTrueCondition() = runTest {
        val condition = AlwaysTrueCondition()
        val context = ExecutionContext(
            automationId = "test-auto",
            triggerEvent = TriggerEvent(TriggerType.APP, "manual")
        )
        assertTrue(condition.evaluate(context))
    }

    @Test
    fun testCooldownCalculation() {
        val now = 1000000L
        val cooldownMinutes = 10
        val cooldownMillis = cooldownMinutes * 60 * 1000L // 600,000 ms

        val action = SoundModeAction(SoundMode.SILENT) { ActionResult(true, "OK") }
        val trigger = GeofenceTrigger(12.0, 77.0, 100f, GeofenceTransitionType.ENTER)

        // Automation with no prior trigger
        val newAutomation = Automation(
            id = "1",
            name = "Test",
            trigger = trigger,
            actions = listOf(action),
            cooldownMinutes = cooldownMinutes,
            lastTriggeredAt = null
        )
        assertFalse(newAutomation.isInCooldown(now))
        assertEquals(0L, newAutomation.remainingCooldownSeconds(now))

        // Automation triggered 3 minutes ago (cooldown should be active)
        val threeMinsAgo = now - (3 * 60 * 1000L)
        val activeCooldownAutomation = newAutomation.copy(lastTriggeredAt = threeMinsAgo)
        assertTrue(activeCooldownAutomation.isInCooldown(now))
        // 7 minutes remaining = 420 seconds
        assertEquals(420L, activeCooldownAutomation.remainingCooldownSeconds(now))

        // Automation triggered 15 minutes ago (cooldown should be expired)
        val fifteenMinsAgo = now - (15 * 60 * 1000L)
        val expiredCooldownAutomation = newAutomation.copy(lastTriggeredAt = fifteenMinsAgo)
        assertFalse(expiredCooldownAutomation.isInCooldown(now))
        assertEquals(0L, expiredCooldownAutomation.remainingCooldownSeconds(now))
    }
}
