package com.example.automations

import com.example.automations.domain.engine.AutomationEngineImpl
import com.example.automations.domain.engine.AutomationEngineRepository
import com.example.automations.domain.model.*
import com.example.automations.service.time.TimeAutomationManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class ExpandedAutomationFeaturesTest {

    private class FakeRepo : AutomationEngineRepository {
        val automations = mutableMapOf<String, Automation>()
        val history = mutableListOf<String>()

        override suspend fun getAutomationById(id: String): Automation? = automations[id]
        override suspend fun getAllEnabledAutomations(): List<Automation> = automations.values.filter { it.isEnabled }
        override suspend fun updateExecutionStatus(id: String, status: AutomationStatus, errorMessage: String?) {}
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
            history.add("$automationId|$eventStatus|$rejectionReason")
        }
    }

    private class FakeStateProvider(
        var day: Int = Calendar.MONDAY,
        var currentH: Int = 10,
        var currentM: Int = 30,
        var battery: Int? = 50,
        var charging: Boolean? = true,
        var wifi: Boolean? = true,
        var ssid: String? = "Home_WiFi",
        var bt: Boolean? = false
    ) : SystemStateProvider {
        override fun getCurrentDayOfWeek(): Int = day
        override fun getCurrentHour(): Int = currentH
        override fun getCurrentMinute(): Int = currentM
        override fun getBatteryPercent(): Int? = battery
        override fun isCharging(): Boolean? = charging
        override fun isWifiConnected(): Boolean? = wifi
        override fun getCurrentWifiSsid(): String? = ssid
        override fun isBluetoothConnected(): Boolean? = bt
    }

    // --- TIME TRIGGER & ALARM TESTS ---

    @Test
    fun testTimeNextTriggerCalculation() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 11, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis

        // Target: 09:30 today (in future)
        val nextSameDay = TimeAutomationManager.calculateNextTriggerTime(
            hour = 9,
            minute = 30,
            daysOfWeek = emptySet(),
            nowMillis = now
        )
        val nextCal = Calendar.getInstance().apply { timeInMillis = nextSameDay }
        assertEquals(9, nextCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, nextCal.get(Calendar.MINUTE))
        assertEquals(11, nextCal.get(Calendar.DAY_OF_MONTH))

        // Target: 07:00 today (already passed, should be tomorrow)
        val nextTomorrow = TimeAutomationManager.calculateNextTriggerTime(
            hour = 7,
            minute = 0,
            daysOfWeek = emptySet(),
            nowMillis = now
        )
        val tomorrowCal = Calendar.getInstance().apply { timeInMillis = nextTomorrow }
        assertEquals(7, tomorrowCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, tomorrowCal.get(Calendar.MINUTE))
        assertEquals(12, tomorrowCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun testTimeTriggerMatching() {
        val trigger = TimeTrigger(
            hour = 8,
            minute = 15,
            daysOfWeek = setOf(Calendar.MONDAY, Calendar.WEDNESDAY)
        )

        // Matching Monday at 08:15
        val matchingEvent = TriggerEvent(
            type = TriggerType.TIME,
            payload = TimeEventPayload(hour = 8, minute = 15, dayOfWeek = Calendar.MONDAY)
        )
        assertTrue(trigger.matches(matchingEvent))

        // Wrong time (08:16)
        val wrongTimeEvent = TriggerEvent(
            type = TriggerType.TIME,
            payload = TimeEventPayload(hour = 8, minute = 16, dayOfWeek = Calendar.MONDAY)
        )
        assertFalse(trigger.matches(wrongTimeEvent))

        // Wrong day of week (Friday)
        val wrongDayEvent = TriggerEvent(
            type = TriggerType.TIME,
            payload = TimeEventPayload(hour = 8, minute = 15, dayOfWeek = Calendar.FRIDAY)
        )
        assertFalse(trigger.matches(wrongDayEvent))
    }

    // --- WI-FI TRIGGER TESTS ---

    @Test
    fun testWifiTriggerMatching() {
        val trigger = WifiTrigger(networkSsid = "Work_Network", isConnected = true)

        // Matches connected to Work_Network
        val event1 = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "\"Work_Network\"", isConnected = true)
        )
        assertTrue(trigger.matches(event1))

        // Fails when disconnected
        val event2 = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "Work_Network", isConnected = false)
        )
        assertFalse(trigger.matches(event2))

        // Fails when connected to different SSID
        val event3 = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "Starbucks", isConnected = true)
        )
        assertFalse(trigger.matches(event3))
    }

    // --- BLUETOOTH TRIGGER TESTS ---

    @Test
    fun testBluetoothTriggerMatching() {
        val trigger = BluetoothTrigger(deviceName = "Car", isConnected = true)

        val matching = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "My Car Bluetooth", isConnected = true)
        )
        assertTrue(trigger.matches(matching))

        val disconnected = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "My Car Bluetooth", isConnected = false)
        )
        assertFalse(trigger.matches(disconnected))
    }

    // --- BATTERY & DEVICE STATE TRIGGER TESTS ---

    @Test
    fun testBatteryTriggerMatching() {
        val chargingTrigger = BatteryTrigger(isCharging = true)
        assertTrue(chargingTrigger.matches(TriggerEvent(TriggerType.BATTERY, BatteryEventPayload(50, isCharging = true))))
        assertFalse(chargingTrigger.matches(TriggerEvent(TriggerType.BATTERY, BatteryEventPayload(50, isCharging = false))))

        val thresholdTrigger = BatteryTrigger(thresholdPercent = 20)
        assertTrue(thresholdTrigger.matches(TriggerEvent(TriggerType.BATTERY, BatteryEventPayload(20, isCharging = false))))
        assertFalse(thresholdTrigger.matches(TriggerEvent(TriggerType.BATTERY, BatteryEventPayload(21, isCharging = false))))
    }

    @Test
    fun testDeviceStateTriggerMatching() {
        val trigger = DeviceStateTrigger(DeviceStateType.SCREEN_ON)
        assertTrue(trigger.matches(TriggerEvent(TriggerType.DEVICE_STATE, DeviceStateEventPayload(DeviceStateType.SCREEN_ON))))
        assertFalse(trigger.matches(TriggerEvent(TriggerType.DEVICE_STATE, DeviceStateEventPayload(DeviceStateType.SCREEN_OFF))))
    }

    // --- CONDITIONS ENGINE (STRICT AND LOGIC) ---

    @Test
    fun testConditionsEvaluationStrictAnd() = runTest {
        val fakeRepo = FakeRepo()
        val fakeState = FakeStateProvider(
            day = Calendar.MONDAY,
            currentH = 14,
            currentM = 0,
            charging = true,
            wifi = true,
            ssid = "Office"
        )
        var simTime = 1_000_000L
        val engine = AutomationEngineImpl(
            repository = fakeRepo,
            systemStateProvider = fakeState,
            timeProvider = { simTime }
        )

        var executed = false
        val automation = Automation(
            id = "auto-multi-cond",
            name = "Office Work Auto",
            trigger = WifiTrigger("Office", isConnected = true),
            conditions = listOf(
                DayOfWeekCondition(setOf(Calendar.MONDAY, Calendar.TUESDAY)),
                TimeRangeCondition(startHour = 9, startMinute = 0, endHour = 17, endMinute = 0),
                ChargingStateCondition(requireCharging = true)
            ),
            actions = listOf(
                SoundModeAction(SoundMode.VIBRATE) {
                    executed = true
                    ActionResult(true, "Vibrated")
                }
            ),
            isEnabled = true
        )
        fakeRepo.automations[automation.id] = automation

        // Case 1: All conditions met (Monday, 14:00, Charging=true)
        val event = TriggerEvent(TriggerType.WIFI, WifiEventPayload("Office", true))
        val reports1 = engine.handleTrigger(event)
        assertEquals(1, reports1.size)
        assertTrue(reports1[0].isSuccess)
        assertTrue(executed)

        // Advance time past 30s deduplication window
        simTime += 60_000L

        // Case 2: One condition fails (Device is not charging)
        executed = false
        fakeState.charging = false
        val reports2 = engine.handleTrigger(event)
        assertEquals(0, reports2.size) // Rejected because condition failed!
        assertFalse(executed)

        val lastHist = fakeRepo.history.lastOrNull()
        assertNotNull(lastHist)
        assertTrue(lastHist!!.contains("REJECTED"))
        assertTrue(lastHist.contains("conditions were not met"))
    }

    @Test
    fun testTimeRangeConditionMidnightSpanning() = runTest {
        val condition = TimeRangeCondition(startHour = 22, startMinute = 0, endHour = 6, endMinute = 0)

        // 23:30 (inside window)
        val ctxNight = ExecutionContext(
            automationId = "test",
            triggerEvent = TriggerEvent(TriggerType.APP, "test"),
            systemStateProvider = FakeStateProvider(currentH = 23, currentM = 30)
        )
        assertTrue(condition.evaluate(ctxNight))

        // 03:15 (inside window)
        val ctxEarlyMorning = ExecutionContext(
            automationId = "test",
            triggerEvent = TriggerEvent(TriggerType.APP, "test"),
            systemStateProvider = FakeStateProvider(currentH = 3, currentM = 15)
        )
        assertTrue(condition.evaluate(ctxEarlyMorning))

        // 12:00 (outside window)
        val ctxNoon = ExecutionContext(
            automationId = "test",
            triggerEvent = TriggerEvent(TriggerType.APP, "test"),
            systemStateProvider = FakeStateProvider(currentH = 12, currentM = 0)
        )
        assertFalse(condition.evaluate(ctxNoon))
    }

    // --- MULTIPLE SEQUENTIAL ACTIONS ---

    @Test
    fun testMultipleSequentialActionsExecution() = runTest {
        val executionOrder = mutableListOf<String>()
        val fakeRepo = FakeRepo()
        val engine = AutomationEngineImpl(
            repository = fakeRepo,
            timeProvider = { 1_000_000L }
        )

        val automation = Automation(
            id = "auto-multi-action",
            name = "Multi Action Auto",
            trigger = TimeTrigger(hour = 8, minute = 0),
            actions = listOf(
                NotificationAction("Good Morning", "Welcome") { title, msg ->
                    executionOrder.add("NOTIF:$title")
                    ActionResult(true, "Notified")
                },
                DelayAction(1), // Delay
                SoundModeAction(SoundMode.RING) { mode ->
                    executionOrder.add("SOUND:$mode")
                    ActionResult(true, "Sound set")
                }
            ),
            isEnabled = true
        )
        fakeRepo.automations[automation.id] = automation

        val event = TriggerEvent(
            type = TriggerType.TIME,
            payload = TimeEventPayload(automationId = automation.id, hour = 8, minute = 0)
        )
        val reports = engine.handleTrigger(event)

        assertEquals(1, reports.size)
        assertTrue(reports[0].isSuccess)
        assertEquals(listOf("NOTIF:Good Morning", "SOUND:RING"), executionOrder)
        assertTrue(reports[0].actionSummary.contains("Show notification"))
        assertTrue(reports[0].actionSummary.contains("Wait 1 seconds"))
        assertTrue(reports[0].actionSummary.contains("Set sound mode to Ring"))
    }
}
