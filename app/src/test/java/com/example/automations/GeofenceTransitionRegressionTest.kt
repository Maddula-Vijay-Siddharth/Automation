package com.example.automations

import com.example.automations.domain.engine.AutomationEngineImpl
import com.example.automations.domain.engine.AutomationEngineRepository
import com.example.automations.domain.model.*
import com.example.automations.service.geofence.GeofenceManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class GeofenceTransitionRegressionTest {

    private lateinit var repository: FakeRegressionRepository
    private var simulatedTime: Long = 1_000_000L
    private lateinit var engine: AutomationEngineImpl

    @Before
    fun setUp() {
        repository = FakeRegressionRepository { simulatedTime }
        engine = AutomationEngineImpl(
            repository = repository,
            timeProvider = { simulatedTime }
        )
    }

    @Test
    fun `ENTER then EXIT then ENTER executes cleanly without false suppression or lockouts`() = runTest {
        var enterExecutions = 0
        val action = SoundModeAction(SoundMode.SILENT) {
            enterExecutions++
            ActionResult(isSuccess = true, message = "Set silent")
        }

        val collegeAutomation = Automation(
            id = "college-enter-1",
            name = "When I reach college remind me",
            trigger = GeofenceTrigger(
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f,
                transitionType = GeofenceTransitionType.ENTER
            ),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 1
        )
        repository.save(collegeAutomation)

        val regionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)
        assertEquals("geo_12.97160_77.59460_250", regionKey)

        // 1. Device arrives at college (ENTER)
        val firstEnterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f,
                locationTimestamp = simulatedTime
            )
        )
        val firstReports = engine.handleTrigger(firstEnterEvent)

        assertEquals(1, firstReports.size)
        assertTrue(firstReports[0].isSuccess)
        assertEquals(1, enterExecutions)
        assertEquals(1, repository.historyRecords.size)
        assertEquals("EXECUTED", repository.historyRecords[0].eventStatus)
        assertEquals("ENTER", repository.historyRecords[0].triggerType)

        // 2. Device leaves college (EXIT)
        simulatedTime += 3_600_000L // 1 hour later
        val exitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9750,
                locationLongitude = 77.6000,
                locationAccuracy = 20f,
                locationTimestamp = simulatedTime
            )
        )
        val exitReports = engine.handleTrigger(exitEvent)

        // EXIT should NOT execute the ENTER automation, nor write a false REJECTED history entry
        assertEquals(0, exitReports.size)
        assertEquals(1, enterExecutions)
        // History record count remains 1 because non-matching automations in a region key don't spam rejection logs
        assertEquals(1, repository.historyRecords.size)

        // 3. Device returns to college the next day (ENTER)
        simulatedTime += 86_400_000L // Next day
        val secondEnterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f,
                locationTimestamp = simulatedTime
            )
        )
        val secondReports = engine.handleTrigger(secondEnterEvent)

        // Must execute cleanly without being blocked as a duplicate ENTER!
        assertEquals(1, secondReports.size)
        assertTrue(secondReports[0].isSuccess)
        assertEquals(2, enterExecutions)
        assertEquals(2, repository.historyRecords.size)
        assertEquals("EXECUTED", repository.historyRecords[1].eventStatus)
        assertEquals("ENTER", repository.historyRecords[1].triggerType)
    }

    @Test
    fun `rapid duplicate events within dedupe window are suppressed`() = runTest {
        var executions = 0
        val action = SoundModeAction(SoundMode.SILENT) {
            executions++
            ActionResult(isSuccess = true, message = "Executed")
        }

        val auto = Automation(
            id = "auto-dedupe",
            name = "Dedupe Test",
            trigger = GeofenceTrigger(
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f,
                transitionType = GeofenceTransitionType.ENTER
            ),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 1
        )
        repository.save(auto)
        val regionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)

        // First ENTER
        val event1 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simulatedTime
            )
        )
        val reports1 = engine.handleTrigger(event1)
        assertEquals(1, reports1.size)
        assertEquals(1, executions)

        // Rapid duplicate ENTER 5 seconds later
        simulatedTime += 5_000L
        val event2 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simulatedTime
            )
        )
        val reports2 = engine.handleTrigger(event2)
        assertEquals(0, reports2.size)
        assertEquals(1, executions)
        assertEquals("SUPPRESSED", repository.historyRecords.last().eventStatus)
        assertTrue(repository.historyRecords.last().rejectionReason!!.contains("Duplicate event suppressed"))

        // Third duplicate ENTER 40 seconds later without prior EXIT
        simulatedTime += 40_000L
        val event3 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simulatedTime
            )
        )
        val reports3 = engine.handleTrigger(event3)
        assertEquals(0, reports3.size)
        assertEquals(1, executions)
        assertEquals("SUPPRESSED", repository.historyRecords.last().eventStatus)
        assertTrue(repository.historyRecords.last().rejectionReason!!.contains("already inside region without prior EXIT"))
    }

    @Test
    fun `shared region retains independent configurations for ENTER and EXIT automations`() = runTest {
        var arriveCount = 0
        var leaveCount = 0

        val arriveAction = SoundModeAction(SoundMode.SILENT) {
            arriveCount++
            ActionResult(isSuccess = true, message = "Arrived")
        }
        val leaveAction = SoundModeAction(SoundMode.RING) {
            leaveCount++
            ActionResult(isSuccess = true, message = "Left")
        }

        val arriveAuto = Automation(
            id = "college-arrive",
            name = "When I reach college make phone silent",
            trigger = GeofenceTrigger(
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f,
                transitionType = GeofenceTransitionType.ENTER
            ),
            actions = listOf(arriveAction),
            isEnabled = true,
            cooldownMinutes = 1
        )

        val leaveAuto = Automation(
            id = "college-leave",
            name = "When I leave college turn on ring mode",
            trigger = GeofenceTrigger(
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f,
                transitionType = GeofenceTransitionType.EXIT
            ),
            actions = listOf(leaveAction),
            isEnabled = true,
            cooldownMinutes = 1
        )

        repository.save(arriveAuto)
        repository.save(leaveAuto)

        val regionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)

        // 1. Device ENTERS region
        val enterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simulatedTime
            )
        )
        val enterReports = engine.handleTrigger(enterEvent)

        assertEquals(1, enterReports.size)
        assertEquals("college-arrive", enterReports[0].automationId)
        assertEquals(1, arriveCount)
        assertEquals(0, leaveCount)

        // 2. Device EXITS region
        simulatedTime += 7_200_000L // 2 hours later
        val exitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9760,
                locationLongitude = 77.6000,
                locationAccuracy = 15f,
                locationTimestamp = simulatedTime
            )
        )
        val exitReports = engine.handleTrigger(exitEvent)

        assertEquals(1, exitReports.size)
        assertEquals("college-leave", exitReports[0].automationId)
        assertEquals(1, arriveCount)
        assertEquals(1, leaveCount)

        // 3. Device ENTERS region again
        simulatedTime += 3_600_000L
        val reEnterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = regionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simulatedTime
            )
        )
        val reEnterReports = engine.handleTrigger(reEnterEvent)

        assertEquals(1, reEnterReports.size)
        assertEquals("college-arrive", reEnterReports[0].automationId)
        assertEquals(2, arriveCount)
        assertEquals(1, leaveCount)
    }

    @Test
    fun `direct targeting of automation with mismatched transition rejects with clear reason`() = runTest {
        var actionRun = false
        val action = SoundModeAction(SoundMode.SILENT) {
            actionRun = true
            ActionResult(isSuccess = true, message = "Executed")
        }

        val auto = Automation(
            id = "direct-auto-1",
            name = "Enter Only Automation",
            trigger = GeofenceTrigger(
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f,
                transitionType = GeofenceTransitionType.ENTER
            ),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 1
        )
        repository.save(auto)

        // Direct dispatch targeting automation id with EXIT
        val mismatchEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = "direct-auto-1",
                transition = GeofenceTransitionType.EXIT
            )
        )
        val reports = engine.handleTrigger(mismatchEvent)

        assertEquals(0, reports.size)
        assertFalse(actionRun)
        assertEquals(1, repository.historyRecords.size)
        val record = repository.historyRecords[0]
        assertEquals("REJECTED", record.eventStatus)
        assertEquals("EXIT", record.triggerType)
        assertTrue(record.rejectionReason!!.contains("Trigger mismatch: configured for ENTER but received EXIT"))
    }
}

class FakeRegressionRepository(
    private val timeProvider: () -> Long
) : AutomationEngineRepository {
    private val automations = mutableMapOf<String, Automation>()
    val historyRecords = mutableListOf<HistoryRecord>()

    data class HistoryRecord(
        val automationId: String,
        val automationName: String,
        val triggerType: String,
        val actionExecuted: String,
        val isSuccess: Boolean,
        val errorMessage: String?,
        val geofenceRequestId: String?,
        val configuredTrigger: String?,
        val eventStatus: String,
        val rejectionReason: String?,
        val locationAccuracyMeters: Float?
    )

    fun save(automation: Automation) {
        automations[automation.id] = automation
    }

    override suspend fun getAutomationById(id: String): Automation? = automations[id]

    override suspend fun getAllEnabledAutomations(): List<Automation> = automations.values.filter { it.isEnabled }

    override suspend fun updateExecutionStatus(id: String, status: AutomationStatus, errorMessage: String?) {
        automations[id]?.let {
            automations[id] = it.copy(
                status = status,
                lastErrorMessage = errorMessage,
                lastTriggeredAt = timeProvider()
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
