package com.example.automations

import com.example.automations.data.serialization.AutomationJsonSerializer
import com.example.automations.domain.engine.AutomationEngineImpl
import com.example.automations.domain.model.*
import com.example.automations.service.ai.ActionProposal
import com.example.automations.service.ai.AutomationProposal
import com.example.automations.service.ai.AutomationProposalConverter
import com.example.automations.service.ai.TriggerProposal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class FeatureAuditRegressionTest {

    private lateinit var fakeRepository: FakeAutomationRepository
    private var currentTime = 1_000_000L
    private lateinit var engine: AutomationEngineImpl

    @Before
    fun setUp() {
        currentTime = 1_000_000L
        fakeRepository = FakeAutomationRepository().apply {
            currentTimeProvider = { currentTime }
        }
        engine = AutomationEngineImpl(
            repository = fakeRepository,
            timeProvider = { currentTime }
        )
    }

    // --- 1. BLUETOOTH TRIGGER TESTS ---

    @Test
    fun testBluetoothTrigger_nullDeviceNameDoesNotMatchSpecificDeviceTrigger() {
        val trigger = BluetoothTrigger(deviceName = "Car Audio", isConnected = true)

        // Event has null device name -> must NOT match
        val nullDeviceEvent = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = null, isConnected = true)
        )
        assertFalse(trigger.matches(nullDeviceEvent))

        // Event has empty device name -> must NOT match
        val blankDeviceEvent = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "  ", isConnected = true)
        )
        assertFalse(trigger.matches(blankDeviceEvent))

        // Event has different device name -> must NOT match
        val differentDeviceEvent = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "AirPods Pro", isConnected = true)
        )
        assertFalse(trigger.matches(differentDeviceEvent))

        // Event has matching device name -> matches
        val matchingDeviceEvent = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "My Car Audio BT", isConnected = true)
        )
        assertTrue(trigger.matches(matchingDeviceEvent))
    }

    @Test
    fun testBluetoothTrigger_wildcardMatchesAnyDevice() {
        val wildcardTrigger = BluetoothTrigger(deviceName = null, isConnected = true)

        val event1 = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "Any Device", isConnected = true)
        )
        assertTrue(wildcardTrigger.matches(event1))

        val event2 = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = null, isConnected = true)
        )
        assertTrue(wildcardTrigger.matches(event2))
    }

    @Test
    fun testBluetoothDeduplication_disconnectClearsConnectSuppression() = runTest {
        var actionsCount = 0
        val action = SoundModeAction(SoundMode.VIBRATE) {
            actionsCount++
            ActionResult(isSuccess = true, message = "Vibrated")
        }

        val automation = Automation(
            id = "bt-auto-1",
            name = "Car BT Mode",
            trigger = BluetoothTrigger(deviceName = "Car Audio", isConnected = true),
            actions = listOf(action),
            isEnabled = true,
            cooldownMinutes = 0 // test duplicate suppression independently
        )
        fakeRepository.save(automation)

        // 1. Initial connect
        val connectEvent = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "Car Audio", isConnected = true)
        )
        val reports1 = engine.handleTrigger(connectEvent)
        assertEquals(1, reports1.size)
        assertEquals(1, actionsCount)

        // 2. Duplicate connect within 30s -> suppressed
        currentTime += 5_000L
        val reports2 = engine.handleTrigger(connectEvent)
        assertEquals(0, reports2.size)
        assertEquals(1, actionsCount)

        // 3. Disconnect event received -> clears connect suppression
        currentTime += 2_000L
        val disconnectEvent = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "Car Audio", isConnected = false)
        )
        engine.handleTrigger(disconnectEvent)

        // 4. Reconnect immediately -> should fire without being blocked by 30s deduplication!
        currentTime += 1_000L
        val reports3 = engine.handleTrigger(connectEvent)
        assertEquals(1, reports3.size)
        assertEquals(2, actionsCount)
    }

    // --- 2. APP TRIGGER TESTS ---

    @Test
    fun testAppTrigger_openAndCloseMatching() {
        val openTrigger = AppTrigger(packageName = "com.spotify.music", isForeground = true)
        val closeTrigger = AppTrigger(packageName = "com.spotify.music", isForeground = false)

        val openEvent = TriggerEvent(
            type = TriggerType.APP,
            payload = AppEventPayload(packageName = "com.spotify.music", isForeground = true)
        )
        val closeEvent = TriggerEvent(
            type = TriggerType.APP,
            payload = AppEventPayload(packageName = "com.spotify.music", isForeground = false)
        )
        val differentAppEvent = TriggerEvent(
            type = TriggerType.APP,
            payload = AppEventPayload(packageName = "com.google.android.youtube", isForeground = true)
        )

        assertTrue(openTrigger.matches(openEvent))
        assertFalse(openTrigger.matches(closeEvent))
        assertFalse(openTrigger.matches(differentAppEvent))

        assertTrue(closeTrigger.matches(closeEvent))
        assertFalse(closeTrigger.matches(openEvent))
    }

    // --- 3. SETTING ACTION TESTS ---

    @Test
    fun testSettingAction_executionCallsExecutorWithCorrectParameters() = runTest {
        var capturedType: SettingType? = null
        var capturedState: Boolean? = null

        val action = SettingAction(
            settingType = SettingType.WIFI,
            targetState = false,
            executor = { type, state ->
                capturedType = type
                capturedState = state
                ActionResult(isSuccess = true, message = "Turned ${type.name} off")
            }
        )

        val context = ExecutionContext(
            automationId = "test-auto",
            triggerEvent = TriggerEvent(TriggerType.DEVICE_STATE, DeviceStateEventPayload(DeviceStateType.SCREEN_ON)),
            timestamp = System.currentTimeMillis()
        )

        val result = action.execute(context)
        assertTrue(result.isSuccess)
        assertEquals(SettingType.WIFI, capturedType)
        assertEquals(false, capturedState)
        assertEquals("Turn wifi off", action.description())
    }

    @Test
    fun testSettingAction_roundTripSerialization() {
        val action = SettingAction(settingType = SettingType.BLUETOOTH, targetState = true)
        val json = AutomationJsonSerializer.serializeActions(listOf(action))

        var executed = false
        val deserialized = AutomationJsonSerializer.deserializeActions(
            actionsJson = json,
            settingExecutor = { type, state ->
                assertEquals(SettingType.BLUETOOTH, type)
                assertTrue(state)
                executed = true
                ActionResult(isSuccess = true, message = "Bluetooth toggled")
            }
        )

        assertEquals(1, deserialized.size)
        assertTrue(deserialized[0] is SettingAction)
        val s = deserialized[0] as SettingAction
        assertEquals(SettingType.BLUETOOTH, s.settingType)
        assertTrue(s.targetState)
    }

    // --- 4. AI PROPOSAL CONVERTER REGRESSION TESTS ---

    @Test
    fun testAutomationProposalConverter_locationActionNotDropped() {
        val proposal = AutomationProposal(
            suggestedName = "Arrive Home — Open Map",
            explanation = "Opens map when reaching home",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 200f
            ),
            actions = listOf(
                ActionProposal(
                    type = "LOCATION",
                    locationActionType = LocationActionType.OPEN_MAP_CURRENT
                )
            )
        )

        val automation = AutomationProposalConverter.convertToAutomation(proposal)
        assertEquals(1, automation.actions.size)
        assertTrue("Action must be LocationAction, not fallback SoundModeAction", automation.actions[0] is LocationAction)
        val locationAction = automation.actions[0] as LocationAction
        assertEquals(LocationActionType.OPEN_MAP_CURRENT, locationAction.subType)
    }

    @Test
    fun testAutomationProposalConverter_settingActionConverted() {
        val proposal = AutomationProposal(
            suggestedName = "Leaving Home — Wi-Fi Off",
            explanation = "Turns off Wi-Fi when leaving home",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 200f
            ),
            actions = listOf(
                ActionProposal(
                    type = "SETTING",
                    settingType = SettingType.WIFI,
                    settingTargetState = false
                )
            )
        )

        val automation = AutomationProposalConverter.convertToAutomation(proposal)
        assertEquals(1, automation.actions.size)
        assertTrue(automation.actions[0] is SettingAction)
        val settingAction = automation.actions[0] as SettingAction
        assertEquals(SettingType.WIFI, settingAction.settingType)
        assertFalse(settingAction.targetState)
    }
}
