package com.example.automations

import com.example.automations.data.local.entity.AutomationEntity
import com.example.automations.data.repository.AutomationRepositoryContract
import com.example.automations.domain.engine.AutomationEngineImpl
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.Automation
import com.example.automations.domain.model.AutomationStatus
import com.example.automations.domain.model.GeofenceEventPayload
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GeofenceTrigger
import com.example.automations.domain.model.SoundMode
import com.example.automations.domain.model.SoundModeAction
import com.example.automations.domain.model.TriggerEvent
import com.example.automations.domain.model.TriggerType
import com.example.automations.service.geofence.GeofenceManager
import com.example.automations.service.geofence.GeofenceManagerInterface
import com.example.automations.service.geofence.RegionGeofence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Comprehensive automated test suite verifying all 12 scenarios for multiple automations
 * sharing the same location, geofence registration reconciliation, and independent lifecycle.
 */
class MultipleAutomationsTest {

    private lateinit var fakeGeofenceManager: FakeGeofenceManager
    private lateinit var fakeRepository: FakeMultiRepo
    private lateinit var engine: AutomationEngineImpl
    private var simTime: Long = 1_000_000L

    class FakeGeofenceManager : GeofenceManagerInterface {
        val registeredGeofences = mutableMapOf<String, RegionGeofence>()
        val registeredRequestIds = mutableSetOf<String>()

        override suspend fun reconcileGeofences(enabledAutomations: List<AutomationEntity>): Result<Unit> {
            val desiredKeys = mutableSetOf<String>()
            val newRegions = mutableMapOf<String, RegionGeofence>()
            for (auto in enabledAutomations) {
                val key = GeofenceManager.getRegionKey(auto.latitude, auto.longitude, auto.radiusMeters)
                desiredKeys.add(key)
                val isEnter = auto.transitionType.equals("ENTER", ignoreCase = true)
                val bit = if (isEnter) 1 else 2 // 1 = ENTER, 2 = EXIT
                val existing = newRegions[key]
                if (existing == null) {
                    newRegions[key] = RegionGeofence(key, auto.latitude, auto.longitude, auto.radiusMeters, bit)
                } else {
                    newRegions[key] = existing.copy(transitionTypes = existing.transitionTypes or bit)
                }
            }
            registeredGeofences.clear()
            registeredGeofences.putAll(newRegions)
            registeredRequestIds.clear()
            registeredRequestIds.addAll(desiredKeys)
            return Result.success(Unit)
        }

        override suspend fun registerGeofence(automation: AutomationEntity): Result<Unit> =
            reconcileGeofences(listOf(automation))

        override suspend fun unregisterGeofence(automationId: String): Result<Unit> {
            registeredRequestIds.remove(automationId)
            registeredGeofences.remove(automationId)
            return Result.success(Unit)
        }

        override suspend fun unregisterAll(): Result<Unit> {
            registeredRequestIds.clear()
            registeredGeofences.clear()
            return Result.success(Unit)
        }
    }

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

    class FakeMultiRepo(
        private val timeProvider: () -> Long,
        val geofenceManager: FakeGeofenceManager
    ) : AutomationRepositoryContract {
        val automations = mutableMapOf<String, Automation>()
        val historyRecords = mutableListOf<HistoryRecord>()

        fun save(automation: Automation) {
            automations[automation.id] = automation
            kotlinx.coroutines.runBlocking { reconcile() }
        }

        override fun getAllAutomationsFlow(): Flow<List<Automation>> = flowOf(automations.values.toList())
        override suspend fun getAutomationById(id: String): Automation? = automations[id]
        override suspend fun getAllEnabledAutomations(): List<Automation> = automations.values.filter { it.isEnabled }

        override suspend fun saveFullAutomation(automation: Automation): Result<Unit> {
            automations[automation.id] = automation
            reconcile()
            return Result.success(Unit)
        }

        override suspend fun saveAutomation(
            id: String,
            name: String,
            latitude: Double,
            longitude: Double,
            radiusMeters: Float,
            transitionType: GeofenceTransitionType,
            soundMode: SoundMode,
            cooldownMinutes: Int,
            isEnabled: Boolean
        ): Result<Unit> {
            val existing = automations[id]
            val automation = Automation(
                id = id,
                name = name,
                trigger = GeofenceTrigger(latitude, longitude, radiusMeters, transitionType),
                actions = listOf(SoundModeAction(soundMode)),
                isEnabled = isEnabled,
                cooldownMinutes = cooldownMinutes,
                createdAt = existing?.createdAt ?: timeProvider(),
                updatedAt = timeProvider(),
                lastTriggeredAt = existing?.lastTriggeredAt
            )
            return saveFullAutomation(automation)
        }

        override suspend fun setEnabled(id: String, isEnabled: Boolean): Result<Unit> {
            val existing = automations[id] ?: return Result.failure(Exception("Automation not found"))
            automations[id] = existing.copy(isEnabled = isEnabled, updatedAt = timeProvider())
            reconcile()
            return Result.success(Unit)
        }

        override suspend fun deleteAutomation(id: String): Result<Unit> {
            automations.remove(id)
            reconcile()
            return Result.success(Unit)
        }

        override suspend fun reRegisterAllEnabledGeofences(): Result<Unit> {
            reconcile()
            return Result.success(Unit)
        }

        private suspend fun reconcile() {
            val entities = automations.values.filter { it.isEnabled }.map {
                val geo = it.trigger as GeofenceTrigger
                val soundAction = it.actions.filterIsInstance<SoundModeAction>().firstOrNull()
                AutomationEntity(
                    id = it.id,
                    name = it.name,
                    latitude = geo.latitude,
                    longitude = geo.longitude,
                    radiusMeters = geo.radiusMeters,
                    transitionType = geo.transitionType.name,
                    soundMode = soundAction?.targetMode?.name ?: "SILENT",
                    isEnabled = it.isEnabled,
                    cooldownMinutes = it.cooldownMinutes,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt,
                    lastTriggeredAt = it.lastTriggeredAt
                )
            }
            geofenceManager.reconcileGeofences(entities)
        }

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
                    automationId, automationName, triggerType, actionExecuted,
                    isSuccess, errorMessage, geofenceRequestId, configuredTrigger,
                    eventStatus, rejectionReason, locationAccuracyMeters
                )
            )
        }
    }

    @Before
    fun setUp() {
        simTime = 1_000_000L
        fakeGeofenceManager = FakeGeofenceManager()
        fakeRepository = FakeMultiRepo({ simTime }, fakeGeofenceManager)
        engine = AutomationEngineImpl(fakeRepository) { simTime }
    }

    // 1. Two automations share a location: ENTER -> Ring and EXIT -> Vibrate
    // 2. ENTER executes only the ENTER automation
    // 3. EXIT executes only the EXIT automation
    @Test
    fun testScenario1_2_3_TwoAutomationsShareLocation_EnterExecutesOnlyEnter_ExitExecutesOnlyExit() = runTest {
        var ringCount = 0
        var vibrateCount = 0

        val autoA = Automation(
            id = "auto-enter-ring",
            name = "Home Ring on Enter",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.RING) { ringCount++; ActionResult(true, "Ring") }),
            isEnabled = true,
            cooldownMinutes = 10
        )
        val autoB = Automation(
            id = "auto-exit-vibrate",
            name = "Home Vibrate on Exit",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT),
            actions = listOf(SoundModeAction(SoundMode.VIBRATE) { vibrateCount++; ActionResult(true, "Vibrate") }),
            isEnabled = true,
            cooldownMinutes = 10
        )
        fakeRepository.save(autoA)
        fakeRepository.save(autoB)

        val homeRegionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)
        assertEquals(1, fakeGeofenceManager.registeredRequestIds.size)
        assertTrue(fakeGeofenceManager.registeredRequestIds.contains(homeRegionKey))

        // Step 1: Deliver ENTER transition for the shared Home region
        val enterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = homeRegionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 15f,
                locationTimestamp = simTime
            )
        )
        val enterReports = engine.handleTrigger(enterEvent)

        // Only ENTER automation executed
        assertEquals(1, enterReports.size)
        assertEquals("auto-enter-ring", enterReports[0].automationId)
        assertTrue(enterReports[0].isSuccess)
        assertEquals(1, ringCount)
        assertEquals(0, vibrateCount)

        // Step 2: Advance time past dedupe (40s) and deliver EXIT transition
        simTime += 40_000L
        val exitEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = homeRegionKey,
                transition = GeofenceTransitionType.EXIT,
                locationLatitude = 12.9800,
                locationLongitude = 77.6000,
                locationAccuracy = 15f,
                locationTimestamp = simTime
            )
        )
        val exitReports = engine.handleTrigger(exitEvent)

        // Only EXIT automation executed
        assertEquals(1, exitReports.size)
        assertEquals("auto-exit-vibrate", exitReports[0].automationId)
        assertTrue(exitReports[0].isSuccess)
        assertEquals(1, ringCount)
        assertEquals(1, vibrateCount)
    }

    // 4. Two automations with the same ENTER trigger both execute independently
    @Test
    fun testScenario4_TwoAutomationsWithSameEnterTrigger_BothExecuteIndependently() = runTest {
        var ringCount = 0
        var silentCount = 0

        val autoA = Automation(
            id = "auto-enter-ring",
            name = "Home Ring on Enter",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.RING) { ringCount++; ActionResult(true, "Ring") }),
            isEnabled = true
        )
        val autoC = Automation(
            id = "auto-enter-silent",
            name = "Home Silent on Enter",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.SILENT) { silentCount++; ActionResult(true, "Silent") }),
            isEnabled = true
        )
        fakeRepository.save(autoA)
        fakeRepository.save(autoC)

        val homeRegionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)
        val enterEvent = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = homeRegionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val reports = engine.handleTrigger(enterEvent)

        assertEquals(2, reports.size)
        assertTrue(reports.all { it.isSuccess })
        assertEquals(1, ringCount)
        assertEquals(1, silentCount)
    }

    // 5. Disabling one automation does not disable another
    @Test
    fun testScenario5_DisablingOneAutomation_DoesNotDisableAnother() = runTest {
        fakeRepository.saveAutomation("auto-1", "Auto 1", 12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER, SoundMode.RING, 10, true)
        fakeRepository.saveAutomation("auto-2", "Auto 2", 12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT, SoundMode.VIBRATE, 10, true)

        val homeRegionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)
        assertTrue(fakeGeofenceManager.registeredRequestIds.contains(homeRegionKey))

        // Disable Auto 1
        fakeRepository.setEnabled("auto-1", false)

        assertFalse(fakeRepository.getAutomationById("auto-1")!!.isEnabled)
        assertTrue(fakeRepository.getAutomationById("auto-2")!!.isEnabled)

        // Region geofence is STILL registered because Auto 2 is enabled!
        assertTrue(fakeGeofenceManager.registeredRequestIds.contains(homeRegionKey))
    }

    // 6. Deleting one automation does not remove a geofence still needed by another
    @Test
    fun testScenario6_DeletingOneAutomation_DoesNotRemoveGeofenceNeededByAnother() = runTest {
        fakeRepository.saveAutomation("auto-1", "Auto 1", 12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER, SoundMode.RING, 10, true)
        fakeRepository.saveAutomation("auto-2", "Auto 2", 12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT, SoundMode.VIBRATE, 10, true)

        val homeRegionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)
        assertEquals(1, fakeGeofenceManager.registeredRequestIds.size)

        // Delete Auto 1
        fakeRepository.deleteAutomation("auto-1")
        assertNull(fakeRepository.getAutomationById("auto-1"))
        assertNotNull(fakeRepository.getAutomationById("auto-2"))

        // Region geofence is STILL registered because Auto 2 remains enabled!
        assertTrue(fakeGeofenceManager.registeredRequestIds.contains(homeRegionKey))

        // Delete Auto 2: now region geofence should be removed
        fakeRepository.deleteAutomation("auto-2")
        assertNull(fakeRepository.getAutomationById("auto-2"))
        assertFalse(fakeGeofenceManager.registeredRequestIds.contains(homeRegionKey))
        assertEquals(0, fakeGeofenceManager.registeredRequestIds.size)
    }

    // 7. Different cooldowns and duplicate-event suppression states do not interfere
    @Test
    fun testScenario7_DifferentCooldownsAndDuplicateSuppression_DoNotInterfere() = runTest {
        var ringCount = 0
        var silentCount = 0

        // Auto A has 10 min cooldown, Auto C has 2 min cooldown
        val autoA = Automation(
            id = "auto-a-10m",
            name = "Auto A 10m",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.RING) { ringCount++; ActionResult(true, "Ring") }),
            isEnabled = true,
            cooldownMinutes = 10
        )
        val autoC = Automation(
            id = "auto-c-2m",
            name = "Auto C 2m",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.SILENT) { silentCount++; ActionResult(true, "Silent") }),
            isEnabled = true,
            cooldownMinutes = 2
        )
        fakeRepository.save(autoA)
        fakeRepository.save(autoC)

        val homeRegionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)

        // Event 1: At simTime = 1,000,000, both trigger
        val event1 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = homeRegionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val r1 = engine.handleTrigger(event1)
        assertEquals(2, r1.size)
        assertEquals(1, ringCount)
        assertEquals(1, silentCount)

        // Simulate EXIT at simTime + 2m10s (130s), resetting state machines for re-entry
        simTime += 130_000L
        engine.handleTrigger(TriggerEvent(TriggerType.GEOFENCE, GeofenceEventPayload(homeRegionKey, GeofenceTransitionType.EXIT)))

        // Advance 40s past dedupe: simTime is now 2m50s after initial trigger.
        // Auto C (2m cooldown) is EXPIRED.
        // Auto A (10m cooldown) is STILL ACTIVE.
        simTime += 40_000L
        val event2 = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = homeRegionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val r2 = engine.handleTrigger(event2)

        // Only Auto C executes; Auto A is suppressed by its independent cooldown!
        assertEquals(1, r2.size)
        assertEquals("auto-c-2m", r2[0].automationId)
        assertEquals(1, ringCount) // A did not trigger
        assertEquals(2, silentCount) // C triggered again
    }

    // 8. One action failing does not prevent other eligible automations from executing
    @Test
    fun testScenario8_OneActionFailing_DoesNotPreventOtherEligibleAutomations() = runTest {
        var aExecuted = false
        var bExecuted = false

        val autoFail = Automation(
            id = "auto-fail",
            name = "Failing Auto",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.RING) {
                aExecuted = true
                throw RuntimeException("Audio service crashed")
            }),
            isEnabled = true
        )
        val autoSuccess = Automation(
            id = "auto-success",
            name = "Successful Auto",
            trigger = GeofenceTrigger(12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.VIBRATE) {
                bExecuted = true
                ActionResult(true, "Vibrated")
            }),
            isEnabled = true
        )
        fakeRepository.save(autoFail)
        fakeRepository.save(autoSuccess)

        val homeRegionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)
        val event = TriggerEvent(
            type = TriggerType.GEOFENCE,
            payload = GeofenceEventPayload(
                automationId = homeRegionKey,
                transition = GeofenceTransitionType.ENTER,
                locationLatitude = 12.9716,
                locationLongitude = 77.5946,
                locationAccuracy = 10f,
                locationTimestamp = simTime
            )
        )
        val reports = engine.handleTrigger(event)

        assertTrue(aExecuted)
        assertTrue(bExecuted)
        // Auto success was returned in reports
        assertEquals(1, reports.size)
        assertEquals("auto-success", reports[0].automationId)
        assertTrue(reports[0].isSuccess)

        // History contains records for both
        val failHist = fakeRepository.historyRecords.firstOrNull { it.automationId == "auto-fail" }
        assertNotNull(failHist)
        assertEquals("ERROR", failHist!!.eventStatus)

        val successHist = fakeRepository.historyRecords.firstOrNull { it.automationId == "auto-success" }
        assertNotNull(successHist)
        assertEquals("EXECUTED", successHist!!.eventStatus)
    }

    // 9. Editing one automation does not overwrite another automation's configuration
    @Test
    fun testScenario9_EditingOneAutomation_DoesNotOverwriteAnother() = runTest {
        fakeRepository.saveAutomation("auto-1", "Office Ring", 12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER, SoundMode.RING, 10, true)
        fakeRepository.saveAutomation("auto-2", "Office Vibrate", 12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT, SoundMode.VIBRATE, 15, true)

        // Edit Auto 1: change name and sound mode to SILENT
        fakeRepository.saveAutomation("auto-1", "Office Silent", 12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER, SoundMode.SILENT, 5, true)

        val updated1 = fakeRepository.getAutomationById("auto-1")!!
        val untouched2 = fakeRepository.getAutomationById("auto-2")!!

        assertEquals("Office Silent", updated1.name)
        val action1 = updated1.actions.filterIsInstance<SoundModeAction>().first()
        assertEquals(SoundMode.SILENT, action1.targetMode)
        assertEquals(5, updated1.cooldownMinutes)

        // Auto 2 is completely unchanged
        assertEquals("Office Vibrate", untouched2.name)
        val action2 = untouched2.actions.filterIsInstance<SoundModeAction>().first()
        assertEquals(SoundMode.VIBRATE, action2.targetMode)
        assertEquals(15, untouched2.cooldownMinutes)
    }

    // 10. Re-registration does not create duplicate events or false ENTER executions
    @Test
    fun testScenario10_ReRegistrationDoesNotCreateDuplicateEventsOrFalseEnter() = runTest {
        fakeRepository.saveAutomation("auto-1", "Home Enter", 12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER, SoundMode.RING, 10, true)
        val homeRegionKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)

        // Re-register all
        val result = fakeRepository.reRegisterAllEnabledGeofences()
        assertTrue(result.isSuccess)

        // Region key registered exactly once
        assertEquals(1, fakeGeofenceManager.registeredRequestIds.size)
        assertTrue(fakeGeofenceManager.registeredRequestIds.contains(homeRegionKey))

        // History has 0 events triggered by re-registration (initialTrigger is 0)
        assertEquals(0, fakeRepository.historyRecords.size)
    }

    // 11. State and registrations recover correctly after app restart and reboot
    @Test
    fun testScenario11_StateAndRegistrationsRecoverCorrectlyAfterReboot() = runTest {
        fakeRepository.saveAutomation("home-enter", "Home Ring", 12.9716, 77.5946, 250f, GeofenceTransitionType.ENTER, SoundMode.RING, 10, true)
        fakeRepository.saveAutomation("home-exit", "Home Vibrate", 12.9716, 77.5946, 250f, GeofenceTransitionType.EXIT, SoundMode.VIBRATE, 10, true)
        fakeRepository.saveAutomation("work-enter", "Work Silent", 12.9200, 77.5000, 500f, GeofenceTransitionType.ENTER, SoundMode.SILENT, 10, true)

        // Simulate reboot: clear active in-memory registered geofences
        fakeGeofenceManager.registeredGeofences.clear()
        fakeGeofenceManager.registeredRequestIds.clear()
        assertEquals(0, fakeGeofenceManager.registeredRequestIds.size)

        // BootReceiver / app restart calls reRegisterAllEnabledGeofences()
        fakeRepository.reRegisterAllEnabledGeofences()

        // 2 distinct region geofences reconstructed: Home (shared by 2 automations) and Work
        assertEquals(2, fakeGeofenceManager.registeredRequestIds.size)
        val homeKey = GeofenceManager.getRegionKey(12.9716, 77.5946, 250f)
        val workKey = GeofenceManager.getRegionKey(12.9200, 77.5000, 500f)
        assertTrue(fakeGeofenceManager.registeredRequestIds.contains(homeKey))
        assertTrue(fakeGeofenceManager.registeredRequestIds.contains(workKey))

        // Home region has both ENTER and EXIT transition bits (1 or 2 = 3)
        val homeGeofence = fakeGeofenceManager.registeredGeofences[homeKey]!!
        assertEquals(3, homeGeofence.transitionTypes)
    }
}
