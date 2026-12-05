package com.example.automations

import com.example.automations.domain.engine.AutomationEngineImpl
import com.example.automations.domain.engine.AutomationEngineRepository
import com.example.automations.domain.model.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AutomationEngineTest {

    private lateinit var fakeRepository: FakeAutomationRepository
    private lateinit var engine: AutomationEngineImpl

    @Before
    fun setUp() {
        fakeRepository = FakeAutomationRepository()
        engine = AutomationEngineImpl(fakeRepository)
    }

    @Test
    fun testGeofenceEnterEventExecutesSoundAction() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.SILENT) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Sound mode set to Silent")
        }

        val automation = Automation(
            id = "auto-1",
            name = "Office Silent",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-1",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 20f,
                locationTimestamp = System.currentTimeMillis()
            )
        )

        val reports = engine.handleTrigger(event)

        assertEquals(1, reports.size)
        assertTrue(reports[0].isSuccess)
        assertEquals("ENTER", reports[0].triggerType)
        assertTrue(actionExecuted)
        assertEquals(AutomationStatus.ACTIVE, fakeRepository.lastStatus)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("ENTER", fakeRepository.historyRecords[0].triggerType)
        assertEquals("EXECUTED", fakeRepository.historyRecords[0].eventStatus)
    }

    @Test
    fun testGeofenceExitEventIgnoredWhenConfiguredForEnter() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.RING) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Sound mode set to Ring")
        }

        val automation = Automation(
            id = "auto-2",
            name = "Home Normal",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        val exitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-2",
                transition = GeofenceTransitionType.EXIT
            )
        )

        val reports = engine.handleTrigger(exitEvent)

        assertEquals(0, reports.size)
        assertFalse(actionExecuted)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("REJECTED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("Trigger mismatch"))
    }

    @Test
    fun testGeofenceEnterEventIgnoredWhenConfiguredForExit() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.RING) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Set to Ring")
        }

        val automation = Automation(
            id = "auto-exit-only",
            name = "Leave Work Ring",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        val enterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-exit-only",
                transition = GeofenceTransitionType.ENTER
            )
        )

        val reports = engine.handleTrigger(enterEvent)
        assertEquals(0, reports.size)
        assertFalse(actionExecuted)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("REJECTED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("Trigger mismatch"))
    }

    @Test
    fun testEventsForUnknownGeofenceIdAreRejected() = runTest {
        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "non-existent-id",
                transition = GeofenceTransitionType.ENTER
            )
        )

        val reports = engine.handleTrigger(event)
        assertEquals(0, reports.size)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("REJECTED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("does not exist"))
    }

    @Test
    fun testCooldownSuppressesRepeatedTrigger() = runTest {
        var executionCount = 0
        val action = SoundModeAction(SoundMode.VIBRATE) {
            executionCount++
            ActionResult(isSuccess = true, message = "Set to Vibrate")
        }

        val automation = Automation(
            id = "auto-3",
            name = "Gym Vibrate",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10,
            lastTriggeredAt = null
        )
        fakeRepository.save(automation)

        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-3",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f,
                locationTimestamp = System.currentTimeMillis()
            )
        )

        // 1. First trigger: should execute
        val firstReports = engine.handleTrigger(event)
        assertEquals(1, firstReports.size)
        assertEquals(1, executionCount)

        // Simulate updated lastTriggeredAt = current time
        val updatedAutomation = automation.copy(lastTriggeredAt = System.currentTimeMillis())
        fakeRepository.save(updatedAutomation)

        // 2. Second trigger immediately after: should be suppressed
        val secondReports = engine.handleTrigger(event)
        assertEquals(0, secondReports.size)
        assertEquals(1, executionCount)
        assertTrue(fakeRepository.historyRecords.any { it.eventStatus == "SUPPRESSED" })
    }

    @Test
    fun testCooldownPersistsAcrossAppReload() = runTest {
        var executionCount = 0
        val action = SoundModeAction(SoundMode.SILENT) {
            executionCount++
            ActionResult(isSuccess = true, message = "Set to Silent")
        }

        // Automation was triggered 2 minutes ago (still in 10-minute cooldown window)
        val now = System.currentTimeMillis()
        val twoMinutesAgo = now - (2 * 60 * 1000L)
        val automation = Automation(
            id = "auto-cooldown-persist",
            name = "Cinema Silent",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10,
            lastTriggeredAt = twoMinutesAgo
        )
        fakeRepository.save(automation)

        // Create fresh engine instance simulating app restart
        val freshEngine = AutomationEngineImpl(fakeRepository)

        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-cooldown-persist",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = now
            )
        )

        val reports = freshEngine.handleTrigger(event)
        assertEquals(0, reports.size)
        assertEquals(0, executionCount)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("SUPPRESSED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("Cooldown active"))
    }

    @Test
    fun testLaterEntryExecutesAfterCooldownAndPriorExit() = runTest {
        var executionCount = 0
        val action = SoundModeAction(SoundMode.SILENT) {
            executionCount++
            ActionResult(isSuccess = true, message = "Set to Silent")
        }

        val automation = Automation(
            id = "auto-reenter",
            name = "Office Entry",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10,
            lastTriggeredAt = null
        )
        fakeRepository.save(automation)

        // 1. Initial Entry: triggers action
        val enterEvent1 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-reenter",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val reports1 = engine.handleTrigger(enterEvent1)
        assertEquals(1, reports1.size)
        assertEquals(1, executionCount)

        // 2. User leaves the area (EXIT event arrives)
        val exitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-reenter",
                transition = GeofenceTransitionType.EXIT
            )
        )
        engine.handleTrigger(exitEvent)

        // 3. User returns after cooldown window (simulate cooldown expiration in DB)
        val pastTime = System.currentTimeMillis() - (15 * 60 * 1000L) // 15 mins ago
        fakeRepository.save(automation.copy(lastTriggeredAt = pastTime))

        val enterEvent2 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-reenter",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val reports2 = engine.handleTrigger(enterEvent2)
        assertEquals(1, reports2.size)
        assertEquals(2, executionCount)
    }

    @Test
    fun testIndependentAutomationsAtSameLocationDoNotInterfere() = runTest {
        var enterExecuted = false
        var exitExecuted = false

        val enterAction = SoundModeAction(SoundMode.SILENT) {
            enterExecuted = true
            ActionResult(isSuccess = true, message = "Set to Silent")
        }
        val exitAction = SoundModeAction(SoundMode.RING) {
            exitExecuted = true
            ActionResult(isSuccess = true, message = "Set to Ring")
        }

        // Two automations at the exact same location
        val enterAuto = Automation(
            id = "home-enter",
            name = "Home Arrive",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(enterAction),
            isEnabled = true,
            cooldownMinutes = 10
        )
        val exitAuto = Automation(
            id = "home-exit",
            name = "Home Depart",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT),
            actions = listOf(exitAction),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(enterAuto)
        fakeRepository.save(exitAuto)

        // 1. Deliver ENTER event for enterAuto
        val enterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "home-enter",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val enterReports = engine.handleTrigger(enterEvent)
        assertEquals(1, enterReports.size)
        assertTrue(enterExecuted)
        assertFalse(exitExecuted)

        // 2. Deliver EXIT event for exitAuto
        val exitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "home-exit",
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9800,
                locationLongitude = 77.6000,
                locationAccuracy = 15f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val exitReports = engine.handleTrigger(exitEvent)
        assertEquals(1, exitReports.size)
        assertTrue(exitExecuted)
    }

    @Test
    fun testMultipleAutomationsAtSameLocation_EnterTriggersOnlyEnter_ExitTriggersOnlyExit() = runTest {
        var ringCount = 0
        var vibrateCount = 0

        val enterAction = SoundModeAction(SoundMode.RING) {
            ringCount++
            ActionResult(isSuccess = true, message = "Sound mode set to Ring")
        }
        val exitAction = SoundModeAction(SoundMode.VIBRATE) {
            vibrateCount++
            ActionResult(isSuccess = true, message = "Sound mode set to Vibrate")
        }

        // Automation A: Enter home -> Ring
        val autoA = Automation(
            id = "auto-A",
            name = "Enter Home Ring",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(enterAction),
            isEnabled = true,
            cooldownMinutes = 10
        )

        // Automation B: Exit home -> Vibrate
        val autoB = Automation(
            id = "auto-B",
            name = "Exit Home Vibrate",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT),
            actions = listOf(exitAction),
            isEnabled = true,
            cooldownMinutes = 10
        )

        // Both are saved and persist independently at the exact same location
        fakeRepository.save(autoA)
        fakeRepository.save(autoB)
        assertEquals(2, fakeRepository.getCount())
        assertNotNull(fakeRepository.getAutomationById("auto-A"))
        assertNotNull(fakeRepository.getAutomationById("auto-B"))

        // 1. Deliver ENTER event for Automation A
        val enterEventA = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-A",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val reportsA = engine.handleTrigger(enterEventA)
        assertEquals(1, reportsA.size)
        assertTrue(reportsA[0].isSuccess)
        assertEquals(1, ringCount) // Only Automation A triggered
        assertEquals(0, vibrateCount) // Automation B was NOT triggered

        // 2. Deliver ENTER event sent with Automation B's ID (should mismatch and be rejected)
        val enterEventB = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-B",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val reportsEnterB = engine.handleTrigger(enterEventB)
        assertEquals(0, reportsEnterB.size)
        assertEquals(0, vibrateCount) // Still not triggered
        assertEquals(1, ringCount)

        // 3. Deliver EXIT event for Automation B
        val exitEventB = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-B",
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9800,
                locationLongitude = 77.6000,
                locationAccuracy = 15f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val reportsExitB = engine.handleTrigger(exitEventB)
        assertEquals(1, reportsExitB.size)
        assertTrue(reportsExitB[0].isSuccess)
        assertEquals(1, vibrateCount) // Automation B triggered
        assertEquals(1, ringCount) // Automation A was NOT triggered again

        // 4. Deliver EXIT event sent with Automation A's ID (should mismatch and be rejected)
        val exitEventA = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-A",
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9800,
                locationLongitude = 77.6000,
                locationAccuracy = 15f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val reportsExitA = engine.handleTrigger(exitEventA)
        assertEquals(0, reportsExitA.size)
        assertEquals(1, ringCount) // Still unchanged
        assertEquals(1, vibrateCount) // Still unchanged
    }

    @Test
    fun testMultipleAutomationsAtSameLocation_CooldownsAreCompletelyIndependent() = runTest {
        var ringCount = 0
        var vibrateCount = 0

        var simTime = 1_000_000L
        fakeRepository.currentTimeProvider = { simTime }
        val testEngine = AutomationEngineImpl(fakeRepository) { simTime }

        val enterAction = SoundModeAction(SoundMode.RING) {
            ringCount++
            ActionResult(isSuccess = true, message = "Ring")
        }
        val exitAction = SoundModeAction(SoundMode.VIBRATE) {
            vibrateCount++
            ActionResult(isSuccess = true, message = "Vibrate")
        }

        val autoA = Automation(
            id = "cooldown-auto-A",
            name = "Enter Home Ring",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(enterAction),
            isEnabled = true,
            cooldownMinutes = 10,
            lastTriggeredAt = null
        )
        val autoB = Automation(
            id = "cooldown-auto-B",
            name = "Exit Home Vibrate",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT),
            actions = listOf(exitAction),
            isEnabled = true,
            cooldownMinutes = 10,
            lastTriggeredAt = null
        )
        fakeRepository.save(autoA)
        fakeRepository.save(autoB)

        // Step 1: At simTime = 1,000,000, Automation A triggers on ENTER
        val eventA1 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "cooldown-auto-A",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val rA1 = testEngine.handleTrigger(eventA1)
        assertEquals(1, rA1.size)
        assertEquals(1, ringCount)
        assertEquals(0, vibrateCount)

        // Step 2: Advance time by 2 minutes (120,000ms). Automation A is in cooldown.
        // Automation B has never triggered, so its cooldown is NOT active.
        simTime += 2 * 60 * 1000L
        val eventB1 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "cooldown-auto-B",
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9800,
                locationLongitude = 77.6000,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val rB1 = testEngine.handleTrigger(eventB1)
        assertEquals(1, rB1.size)
        assertEquals(1, vibrateCount) // Automation B executed successfully despite A's cooldown!

        // Step 3: Advance time by 1 minute (now 3 minutes from start). Both are in cooldown.
        simTime += 1 * 60 * 1000L
        // Try trigger A again: should be SUPPRESSED
        val rA2 = testEngine.handleTrigger(eventA1.copy(payload = (eventA1.payload as GeofenceEventPayload).copy(locationTimestamp = simTime)))
        assertEquals(0, rA2.size)
        assertEquals(1, ringCount)

        // Try trigger B again: should be SUPPRESSED
        val rB2 = testEngine.handleTrigger(eventB1.copy(payload = (eventB1.payload as GeofenceEventPayload).copy(locationTimestamp = simTime)))
        assertEquals(0, rB2.size)
        assertEquals(1, vibrateCount)

        // Step 4: Advance time to 11 minutes after Automation A's trigger.
        // Automation A's 10-minute cooldown is EXPIRED.
        // Automation B's cooldown is STILL ACTIVE (triggered at t+2m, so 9m elapsed < 10m).
        simTime = 1_000_000L + (11 * 60 * 1000L) // t = 1,660,000

        // Reset transition state for A by passing an EXIT event, then advance past 30s dedupe
        testEngine.handleTrigger(TriggerEvent(TriggerType.GEOFENCE, GeofenceEventPayload("cooldown-auto-A", GeofenceTransitionType.EXIT)))
        simTime += 35_000L

        // Trigger Automation A: should EXECUTE!
        val eventA3 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "cooldown-auto-A",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val rA3 = testEngine.handleTrigger(eventA3)
        assertEquals(1, rA3.size)
        assertEquals(2, ringCount) // Automation A executed a 2nd time!

        // Trigger Automation B at this time: should still be SUPPRESSED (only 9m 35s since B's trigger)
        val eventB3 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "cooldown-auto-B",
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9800,
                locationLongitude = 77.6000,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val rB3 = testEngine.handleTrigger(eventB3)
        assertEquals(0, rB3.size)
        assertEquals(1, vibrateCount) // Automation B stayed suppressed!
    }

    @Test
    fun testMultipleAutomationsAtSameLocation_PersistIndependentlyWithoutOverwritingOrMerging() = runTest {
        val enterAction = SoundModeAction(SoundMode.RING) { ActionResult(true, "Ring") }
        val exitAction = SoundModeAction(SoundMode.VIBRATE) { ActionResult(true, "Vibrate") }
        val silentAction = SoundModeAction(SoundMode.SILENT) { ActionResult(true, "Silent") }

        val autoA = Automation(
            id = "persist-auto-A",
            name = "Enter Home Ring",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(enterAction),
            isEnabled = true
        )
        val autoB = Automation(
            id = "persist-auto-B",
            name = "Exit Home Vibrate",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT),
            actions = listOf(exitAction),
            isEnabled = true
        )
        val autoC = Automation(
            id = "persist-auto-C",
            name = "Enter Home Silent",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(silentAction),
            isEnabled = true
        )

        // Save all 3 to repository
        fakeRepository.save(autoA)
        fakeRepository.save(autoB)
        fakeRepository.save(autoC)

        // Assert all 3 exist concurrently without replacement or merging
        assertEquals(3, fakeRepository.getCount())
        val savedA = fakeRepository.getAutomationById("persist-auto-A")!!
        val savedB = fakeRepository.getAutomationById("persist-auto-B")!!
        val savedC = fakeRepository.getAutomationById("persist-auto-C")!!

        assertEquals("Enter Home Ring", savedA.name)
        assertEquals(GeofenceTransitionType.ENTER, (savedA.trigger as GeofenceTrigger).transitionType)

        assertEquals("Exit Home Vibrate", savedB.name)
        assertEquals(GeofenceTransitionType.EXIT, (savedB.trigger as GeofenceTrigger).transitionType)

        assertEquals("Enter Home Silent", savedC.name)
        assertEquals(GeofenceTransitionType.ENTER, (savedC.trigger as GeofenceTrigger).transitionType)

        // Disable Automation A: others must remain unaffected
        fakeRepository.save(savedA.copy(isEnabled = false))
        assertFalse(fakeRepository.getAutomationById("persist-auto-A")!!.isEnabled)
        assertTrue(fakeRepository.getAutomationById("persist-auto-B")!!.isEnabled)
        assertTrue(fakeRepository.getAutomationById("persist-auto-C")!!.isEnabled)

        // Delete Automation B: others must remain intact
        fakeRepository.delete("persist-auto-B")
        assertEquals(2, fakeRepository.getCount())
        assertNull(fakeRepository.getAutomationById("persist-auto-B"))
        assertNotNull(fakeRepository.getAutomationById("persist-auto-A"))
        assertNotNull(fakeRepository.getAutomationById("persist-auto-C"))
    }

    @Test
    fun testSharedGeofenceDispatchesToAllMatchingEnabledAutomations() = runTest {
        var ringCount = 0
        var silentCount = 0
        var vibrateCount = 0

        val ringAction = SoundModeAction(SoundMode.RING) {
            ringCount++
            ActionResult(isSuccess = true, message = "Ring")
        }
        val silentAction = SoundModeAction(SoundMode.SILENT) {
            silentCount++
            ActionResult(isSuccess = true, message = "Silent")
        }
        val vibrateAction = SoundModeAction(SoundMode.VIBRATE) {
            vibrateCount++
            ActionResult(isSuccess = true, message = "Vibrate")
        }

        // Two ENTER automations and one EXIT automation at the exact same location
        val autoA = Automation(
            id = "shared-enter-1",
            name = "Home Ring on Enter",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(ringAction),
            isEnabled = true
        )
        val autoB = Automation(
            id = "shared-enter-2",
            name = "Home Silent on Enter",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(silentAction),
            isEnabled = true
        )
        val autoC = Automation(
            id = "shared-exit-1",
            name = "Home Vibrate on Exit",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT),
            actions = listOf(vibrateAction),
            isEnabled = true
        )

        fakeRepository.save(autoA)
        fakeRepository.save(autoB)
        fakeRepository.save(autoC)

        // 1. Deliver ENTER transition with a shared geofence ID
        val sharedEnterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "shared-geofence-home", // Shared ID not matching single automation
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val enterReports = engine.handleTrigger(sharedEnterEvent)

        // Both ENTER automations (autoA and autoB) must be executed
        assertEquals(2, enterReports.size)
        assertTrue(enterReports.all { it.isSuccess })
        assertEquals(1, ringCount)
        assertEquals(1, silentCount)
        assertEquals(0, vibrateCount) // EXIT automation was NOT executed

        // 2. Deliver EXIT transition with the shared geofence ID
        val sharedExitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "shared-geofence-home",
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = System.currentTimeMillis()
            )
        )
        val exitReports = engine.handleTrigger(sharedExitEvent)

        // Only the EXIT automation (autoC) must be executed
        assertEquals(1, exitReports.size)
        assertTrue(exitReports[0].isSuccess)
        assertEquals(1, vibrateCount)
        assertEquals(1, ringCount) // Unchanged
        assertEquals(1, silentCount) // Unchanged
    }

    @Test
    fun testLowLocationAccuracyRejectsEvent() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.RING) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Set to Ring")
        }

        val automation = Automation(
            id = "auto-acc-test",
            name = "Home High Precision",
            trigger = GeofenceTrigger(12.9716, 77.5946, 100f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        // Reported location accuracy is ±500m (e.g. coarse cellular fix indoors)
        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-acc-test",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 500f, // Much larger than 100m radius!
                locationTimestamp = System.currentTimeMillis()
            )
        )

        val reports = engine.handleTrigger(event)
        assertEquals(0, reports.size)
        assertFalse(actionExecuted)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("REJECTED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("Location accuracy"))
    }

    @Test
    fun testDistanceOutsideGeofenceBoundaryRejectsEvent() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.RING) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Set to Ring")
        }

        val automation = Automation(
            id = "auto-dist-test",
            name = "Home Boundary Test",
            trigger = GeofenceTrigger(12.9716, 77.5946, 100f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        // Device reported point is ~1.5 km away despite an ENTER event
        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-dist-test",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9850, // ~1.5km north
                locationLongitude = 77.5946,
                locationAccuracy = 20f,
                locationTimestamp = System.currentTimeMillis()
            )
        )

        val reports = engine.handleTrigger(event)
        assertEquals(0, reports.size)
        assertFalse(actionExecuted)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("REJECTED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("outside radius"))
    }

    @Test
    fun testStaleLocationFixRejectsEvent() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.RING) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Set to Ring")
        }

        val automation = Automation(
            id = "auto-stale-test",
            name = "Stale Fix Test",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        // Fix timestamp is 20 minutes ago
        val twentyMinutesAgo = System.currentTimeMillis() - (20 * 60 * 1000L)
        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "auto-stale-test",
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 20f,
                locationTimestamp = twentyMinutesAgo
            )
        )

        val reports = engine.handleTrigger(event)
        assertEquals(0, reports.size)
        assertFalse(actionExecuted)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("REJECTED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("stale"))
    }

    @Test
    fun testRunNowBypassesCooldownAndGeofence() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.RING) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Set to Ring")
        }

        // Automation is within cooldown window
        val automation = Automation(
            id = "auto-4",
            name = "Test Run Now",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10,
            lastTriggeredAt = System.currentTimeMillis()
        )
        fakeRepository.save(automation)

        val report = engine.runNow("auto-4")

        assertTrue(report.isSuccess)
        assertEquals("RUN_NOW", report.triggerType)
        assertTrue(actionExecuted)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("RUN_NOW", fakeRepository.historyRecords[0].triggerType)
        assertEquals("EXECUTED", fakeRepository.historyRecords[0].eventStatus)
    }

    @Test
    fun testDisabledAutomationDoesNotTrigger() = runTest {
        var actionExecuted = false
        val action = SoundModeAction(SoundMode.SILENT) {
            actionExecuted = true
            ActionResult(isSuccess = true, message = "Set to Silent")
        }

        val automation = Automation(
            id = "auto-5",
            name = "Disabled Auto",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = false,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload("auto-5", GeofenceTransitionType.ENTER)
        )

        val reports = engine.handleTrigger(event)
        assertEquals(0, reports.size)
        assertFalse(actionExecuted)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("REJECTED", fakeRepository.historyRecords[0].eventStatus)
        assertTrue(fakeRepository.historyRecords[0].rejectionReason!!.contains("disabled"))
    }

    @Test
    fun testActionFailureUpdatesStatusToPermissionRequired() = runTest {
        val action = SoundModeAction(SoundMode.SILENT) {
            ActionResult(
                isSuccess = false,
                message = "Do Not Disturb (Notification Policy) access is required for Silent mode."
            )
        }

        val automation = Automation(
            id = "auto-6",
            name = "Silent Without DND",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(automation)

        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload("auto-6", GeofenceTransitionType.ENTER)
        )

        val reports = engine.handleTrigger(event)
        assertEquals(1, reports.size)
        assertFalse(reports[0].isSuccess)
        assertEquals(AutomationStatus.PERMISSION_REQUIRED, fakeRepository.lastStatus)
        assertEquals(1, fakeRepository.historyRecords.size)
        assertEquals("FAILED", fakeRepository.historyRecords[0].eventStatus)
        assertFalse(fakeRepository.historyRecords[0].isSuccess)
    }
}

// In-memory fake repository for deterministic, isolated unit testing
class FakeAutomationRepository : AutomationEngineRepository {
    private val automations = mutableMapOf<String, Automation>()
    val historyRecords = mutableListOf<HistoryRecord>()
    var lastStatus: AutomationStatus? = null
    var lastErrorMessage: String? = null

    data class HistoryRecord(
        val automationId: String,
        val automationName: String,
        val triggerType: String,
        val actionExecuted: String,
        val isSuccess: Boolean,
        val errorMessage: String?,
        val geofenceRequestId: String? = null,
        val configuredTrigger: String? = null,
        val eventStatus: String = "EXECUTED",
        val rejectionReason: String? = null,
        val locationAccuracyMeters: Float? = null
    )

    var currentTimeProvider: () -> Long = { System.currentTimeMillis() }

    fun save(automation: Automation) {
        automations[automation.id] = automation
    }

    fun delete(id: String) {
        automations.remove(id)
    }

    fun getCount(): Int = automations.size

    fun getAll(): List<Automation> = automations.values.toList()

    override suspend fun getAutomationById(id: String): Automation? {
        return automations[id]
    }

    override suspend fun getAllEnabledAutomations(): List<Automation> {
        return automations.values.filter { it.isEnabled }
    }

    override suspend fun updateExecutionStatus(
        id: String,
        status: AutomationStatus,
        errorMessage: String?
    ) {
        lastStatus = status
        lastErrorMessage = errorMessage
        automations[id]?.let {
            automations[id] = it.copy(
                status = status,
                lastErrorMessage = errorMessage,
                lastTriggeredAt = currentTimeProvider()
            )
        }
    }

    override suspend fun recordHistory(
        automationId: String,
        automationName: String,
        triggerType: String,
        actionExecuted: String,
        isSuccess: Boolean,
        errorMessage: String?,
        geofenceRequestId: String?,
        configuredTrigger: String?,
        eventStatus: String,
        rejectionReason: String?,
        locationAccuracyMeters: Float?
    ) {
        historyRecords.add(
            HistoryRecord(
                automationId = automationId,
                automationName = automationName,
                triggerType = triggerType,
                actionExecuted = actionExecuted,
                isSuccess = isSuccess,
                errorMessage = errorMessage,
                geofenceRequestId = geofenceRequestId,
                configuredTrigger = configuredTrigger,
                eventStatus = eventStatus,
                rejectionReason = rejectionReason,
                locationAccuracyMeters = locationAccuracyMeters
            )
        )
    }
}
