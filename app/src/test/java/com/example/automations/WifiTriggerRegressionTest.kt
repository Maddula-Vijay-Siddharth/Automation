package com.example.automations

import com.example.automations.domain.engine.AutomationEngineImpl
import com.example.automations.domain.engine.AutomationEngineRepository
import com.example.automations.domain.model.*
import com.example.automations.util.WifiHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class WifiTriggerRegressionTest {

    private lateinit var fakeRepository: FakeWifiEngineRepository
    private lateinit var engine: AutomationEngineImpl
    private var currentTime = 1_000_000L

    @Before
    fun setUp() {
        currentTime = 1_000_000L
        fakeRepository = FakeWifiEngineRepository()
        engine = AutomationEngineImpl(
            repository = fakeRepository,
            systemStateProvider = null,
            timeProvider = { currentTime }
        )
    }

    // =========================================================================
    // 1. SSID Normalization Unit Tests
    // =========================================================================

    @Test
    fun testSsidNormalization_validSsids() {
        assertEquals("HomeNetwork", WifiHelper.normalizeSsid("HomeNetwork"))
        assertEquals("HomeNetwork", WifiHelper.normalizeSsid("\"HomeNetwork\""))
        assertEquals("HomeNetwork", WifiHelper.normalizeSsid("  HomeNetwork  "))
        assertEquals("HomeNetwork", WifiHelper.normalizeSsid("  \"HomeNetwork\"  "))
        assertEquals("HomeNetwork", WifiHelper.normalizeSsid("\"  HomeNetwork  \""))
        assertEquals("HomeNetwork", WifiHelper.normalizeSsid("\"\"HomeNetwork\"\""))
        assertEquals("Campus-Wi-Fi_5G", WifiHelper.normalizeSsid("\"Campus-Wi-Fi_5G\""))
    }

    @Test
    fun testSsidNormalization_invalidAndUnknownSsids() {
        assertNull(WifiHelper.normalizeSsid(null))
        assertNull(WifiHelper.normalizeSsid(""))
        assertNull(WifiHelper.normalizeSsid("   "))
        assertNull(WifiHelper.normalizeSsid("\"\""))
        assertNull(WifiHelper.normalizeSsid("\"   \""))
        assertNull(WifiHelper.normalizeSsid("<unknown ssid>"))
        assertNull(WifiHelper.normalizeSsid("\"<unknown ssid>\""))
        assertNull(WifiHelper.normalizeSsid("<UNKNOWN SSID>"))
        assertNull(WifiHelper.normalizeSsid("\"<UNKNOWN SSID>\""))
        assertNull(WifiHelper.normalizeSsid("0x"))
        assertNull(WifiHelper.normalizeSsid("\"0x\""))
        assertNull(WifiHelper.normalizeSsid("null"))
        assertNull(WifiHelper.normalizeSsid("\"null\""))
    }

    // =========================================================================
    // 2. SSID Matching Logic Tests
    // =========================================================================

    @Test
    fun testIsSsidMatch_exactAndCaseInsensitive() {
        assertTrue(WifiHelper.isSsidMatch("HomeNet", "HomeNet"))
        assertTrue(WifiHelper.isSsidMatch("HomeNet", "homenet"))
        assertTrue(WifiHelper.isSsidMatch("HOMENET", "HomeNet"))
        assertTrue(WifiHelper.isSsidMatch("HomeNet", "\"HomeNet\""))
        assertTrue(WifiHelper.isSsidMatch("\"HomeNet\"", "HomeNet"))
        assertTrue(WifiHelper.isSsidMatch("  HomeNet  ", "\"homenet\""))
    }

    @Test
    fun testIsSsidMatch_mismatchedSsids() {
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "OfficeGuest"))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "HomeNet2"))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "Home"))
    }

    @Test
    fun testIsSsidMatch_configuredSpecificNeverMatchesUnknownOrNull() {
        // Critical requirement: Never treat an unknown SSID as a valid match for a configured SSID
        assertFalse(WifiHelper.isSsidMatch("HomeNet", null))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", ""))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "   "))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "<unknown ssid>"))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "\"<unknown ssid>\""))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "0x"))
        assertFalse(WifiHelper.isSsidMatch("HomeNet", "null"))
    }

    @Test
    fun testIsSsidMatch_configuredAnyWifiMatchesAnyConnection() {
        // When configured SSID is null or blank, matches any Wi-Fi connection
        assertTrue(WifiHelper.isSsidMatch(null, "HomeNet"))
        assertTrue(WifiHelper.isSsidMatch("", "HomeNet"))
        assertTrue(WifiHelper.isSsidMatch("   ", "HomeNet"))
        assertTrue(WifiHelper.isSsidMatch(null, "<unknown ssid>"))
        assertTrue(WifiHelper.isSsidMatch(null, null))
        assertTrue(WifiHelper.isSsidMatch("", null))
    }

    // =========================================================================
    // 3. Trigger.matches() Unit Tests
    // =========================================================================

    @Test
    fun testWifiTrigger_connectMatchesProperly() {
        val trigger = WifiTrigger(networkSsid = "CampusNet", isConnected = true)

        // Matching connect
        val matchEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "CampusNet", isConnected = true)
        )
        assertTrue(trigger.matches(matchEvent))

        // Quoted SSID connect
        val quotedEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "\"campusnet\"", isConnected = true)
        )
        assertTrue(trigger.matches(quotedEvent))

        // Different SSID connect
        val diffSsidEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "OtherNet", isConnected = true)
        )
        assertFalse(trigger.matches(diffSsidEvent))

        // REGRESSION: Null SSID payload must NOT match specific SSID
        val nullSsidEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = null, isConnected = true)
        )
        assertFalse(trigger.matches(nullSsidEvent))

        // Unknown SSID payload must NOT match specific SSID
        val unknownSsidEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "<unknown ssid>", isConnected = true)
        )
        assertFalse(trigger.matches(unknownSsidEvent))

        // Disconnect event for same SSID must NOT match connect trigger
        val disconnectEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "CampusNet", isConnected = false)
        )
        assertFalse(trigger.matches(disconnectEvent))

        // Non-WIFI trigger type must NOT match
        val nonWifiEvent = TriggerEvent(
            type = TriggerType.BLUETOOTH,
            payload = BluetoothEventPayload(deviceName = "Headphones", isConnected = true)
        )
        assertFalse(trigger.matches(nonWifiEvent))
    }

    @Test
    fun testWifiTrigger_disconnectMatchesProperly() {
        val trigger = WifiTrigger(networkSsid = "CampusNet", isConnected = false)

        // Matching disconnect
        val matchEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "CampusNet", isConnected = false)
        )
        assertTrue(trigger.matches(matchEvent))

        // Different SSID disconnect
        val diffSsidEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "OtherNet", isConnected = false)
        )
        assertFalse(trigger.matches(diffSsidEvent))

        // Unknown SSID disconnect must NOT trigger specific SSID disconnect automation
        val unknownEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = null, isConnected = false)
        )
        assertFalse(trigger.matches(unknownEvent))

        // Connect event must NOT match disconnect trigger
        val connectEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "CampusNet", isConnected = true)
        )
        assertFalse(trigger.matches(connectEvent))
    }

    @Test
    fun testWifiTrigger_genericAnyWifiTrigger() {
        val connectAny = WifiTrigger(networkSsid = null, isConnected = true)
        val disconnectAny = WifiTrigger(networkSsid = null, isConnected = false)

        assertTrue(connectAny.matches(TriggerEvent(TriggerType.WIFI, WifiEventPayload("Home", true))))
        assertTrue(connectAny.matches(TriggerEvent(TriggerType.WIFI, WifiEventPayload(null, true))))
        assertTrue(connectAny.matches(TriggerEvent(TriggerType.WIFI, WifiEventPayload("<unknown ssid>", true))))
        assertFalse(connectAny.matches(TriggerEvent(TriggerType.WIFI, WifiEventPayload("Home", false))))

        assertTrue(disconnectAny.matches(TriggerEvent(TriggerType.WIFI, WifiEventPayload("Home", false))))
        assertTrue(disconnectAny.matches(TriggerEvent(TriggerType.WIFI, WifiEventPayload(null, false))))
        assertFalse(disconnectAny.matches(TriggerEvent(TriggerType.WIFI, WifiEventPayload("Home", true))))
    }

    // =========================================================================
    // 4. Condition Evaluation Unit Tests
    // =========================================================================

    @Test
    fun testWifiConnectedCondition_evaluation() = runTest {
        val fakeStateProvider = object : SystemStateProvider {
            var wifiConnected = true
            var wifiSsid: String? = "HomeNet"
            override fun isWifiConnected(): Boolean = wifiConnected
            override fun getCurrentWifiSsid(): String? = wifiSsid
        }

        val context = ExecutionContext(
            automationId = "test",
            triggerEvent = TriggerEvent(TriggerType.APP, "manual"),
            systemStateProvider = fakeStateProvider
        )

        // Case 1: Must be connected to "HomeNet"
        val specificCondition = WifiConnectedCondition(requireConnected = true, requiredSsid = "HomeNet")
        assertTrue(specificCondition.evaluate(context))

        // Case 2: Must be connected to "WorkNet"
        val wrongCondition = WifiConnectedCondition(requireConnected = true, requiredSsid = "WorkNet")
        assertFalse(wrongCondition.evaluate(context))

        // Case 3: Quoted match
        val quotedCondition = WifiConnectedCondition(requireConnected = true, requiredSsid = "\"homenet\"")
        assertTrue(quotedCondition.evaluate(context))

        // Case 4: Must be connected to ANY Wi-Fi
        val anyCondition = WifiConnectedCondition(requireConnected = true, requiredSsid = null)
        assertTrue(anyCondition.evaluate(context))

        // Case 5: When SSID is unknown or missing permissions, specific condition MUST NOT pass
        fakeStateProvider.wifiSsid = null
        assertFalse(specificCondition.evaluate(context))
        assertTrue(anyCondition.evaluate(context)) // generic condition still passes

        // Case 6: Wi-Fi disconnected
        fakeStateProvider.wifiConnected = false
        val disconnectCondition = WifiConnectedCondition(requireConnected = false, requiredSsid = null)
        assertFalse(specificCondition.evaluate(context))
        assertFalse(anyCondition.evaluate(context))
        assertTrue(disconnectCondition.evaluate(context))
    }

    // =========================================================================
    // 5. AutomationEngine End-to-End Execution Tests
    // =========================================================================

    @Test
    fun testEndToEnd_specificSsidTriggersOnlyTargetAutomation() = runTest {
        var homeExecuted = false
        var officeExecuted = false
        var anyExecuted = false

        val homeAuto = Automation(
            id = "auto-home",
            name = "Home Connect",
            trigger = WifiTrigger("HomeNet", isConnected = true),
            actions = listOf(CustomAction("home-action") { homeExecuted = true; ActionResult(true, "OK") }),
            isEnabled = true
        )
        val officeAuto = Automation(
            id = "auto-office",
            name = "Office Connect",
            trigger = WifiTrigger("OfficeNet", isConnected = true),
            actions = listOf(CustomAction("office-action") { officeExecuted = true; ActionResult(true, "OK") }),
            isEnabled = true
        )
        val anyAuto = Automation(
            id = "auto-any",
            name = "Any Connect",
            trigger = WifiTrigger(null, isConnected = true),
            actions = listOf(CustomAction("any-action") { anyExecuted = true; ActionResult(true, "OK") }),
            isEnabled = true
        )

        fakeRepository.save(homeAuto)
        fakeRepository.save(officeAuto)
        fakeRepository.save(anyAuto)

        // Dispatch connect to HomeNet
        val event = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "HomeNet", isConnected = true)
        )
        val reports = engine.handleTrigger(event)

        assertEquals(2, reports.size)
        assertTrue(homeExecuted)
        assertFalse(officeExecuted)
        assertTrue(anyExecuted)
    }

    @Test
    fun testEndToEnd_unknownSsidConnectDoesNotTriggerSpecificAutomations() = runTest {
        var homeExecuted = false
        var anyExecuted = false

        val homeAuto = Automation(
            id = "auto-home",
            name = "Home Connect",
            trigger = WifiTrigger("HomeNet", isConnected = true),
            actions = listOf(CustomAction("home-action") { homeExecuted = true; ActionResult(true, "OK") }),
            isEnabled = true
        )
        val anyAuto = Automation(
            id = "auto-any",
            name = "Any Connect",
            trigger = WifiTrigger(null, isConnected = true),
            actions = listOf(CustomAction("any-action") { anyExecuted = true; ActionResult(true, "OK") }),
            isEnabled = true
        )

        fakeRepository.save(homeAuto)
        fakeRepository.save(anyAuto)

        // Connect with unknown SSID (e.g. location permission not granted or early broadcast)
        val event = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "<unknown ssid>", isConnected = true)
        )
        val reports = engine.handleTrigger(event)

        // Only the generic Wi-Fi automation should execute
        assertEquals(1, reports.size)
        assertEquals("auto-any", reports[0].automationId)
        assertFalse(homeExecuted)
        assertTrue(anyExecuted)
    }

    @Test
    fun testEndToEnd_connectThenDisconnectOppositeTransitionsNotSuppressed() = runTest {
        var connectCount = 0
        var disconnectCount = 0

        val connectAuto = Automation(
            id = "auto-connect",
            name = "Home Connect",
            trigger = WifiTrigger("HomeNet", isConnected = true),
            actions = listOf(CustomAction("connect-action") { connectCount++; ActionResult(true, "OK") }),
            isEnabled = true,
            cooldownMinutes = 0
        )
        val disconnectAuto = Automation(
            id = "auto-disconnect",
            name = "Home Disconnect",
            trigger = WifiTrigger("HomeNet", isConnected = false),
            actions = listOf(CustomAction("disconnect-action") { disconnectCount++; ActionResult(true, "OK") }),
            isEnabled = true,
            cooldownMinutes = 0
        )

        fakeRepository.save(connectAuto)
        fakeRepository.save(disconnectAuto)

        // 1. Connect at t = 1000s
        currentTime = 1000_000L
        engine.handleTrigger(TriggerEvent(TriggerType.WIFI, WifiEventPayload("HomeNet", true)))
        assertEquals(1, connectCount)
        assertEquals(0, disconnectCount)

        // 2. Disconnect 5 seconds later at t = 1005s (within 30s dedupe window!)
        currentTime = 1005_000L
        engine.handleTrigger(TriggerEvent(TriggerType.WIFI, WifiEventPayload("HomeNet", false)))
        assertEquals(1, connectCount)
        assertEquals(1, disconnectCount) // MUST NOT be suppressed!

        // 3. Reconnect 5 seconds later at t = 1010s
        currentTime = 1010_000L
        engine.handleTrigger(TriggerEvent(TriggerType.WIFI, WifiEventPayload("HomeNet", true)))
        assertEquals(2, connectCount) // MUST NOT be suppressed because disconnect cleared connect dedupe!
    }

    @Test
    fun testEndToEnd_disconnectFromTrackedSsidMatchesConfiguredDisconnect() = runTest {
        var homeDisconnectExecuted = false
        var workDisconnectExecuted = false

        val homeDisconnectAuto = Automation(
            id = "auto-disc-home",
            name = "Home Disconnect",
            trigger = WifiTrigger("HomeNet", isConnected = false),
            actions = listOf(CustomAction("disc-home") { homeDisconnectExecuted = true; ActionResult(true, "OK") }),
            isEnabled = true
        )
        val workDisconnectAuto = Automation(
            id = "auto-disc-work",
            name = "Work Disconnect",
            trigger = WifiTrigger("WorkNet", isConnected = false),
            actions = listOf(CustomAction("disc-work") { workDisconnectExecuted = true; ActionResult(true, "OK") }),
            isEnabled = true
        )

        fakeRepository.save(homeDisconnectAuto)
        fakeRepository.save(workDisconnectAuto)

        // Disconnect event with tracked SSID "HomeNet"
        val disconnectHomeEvent = TriggerEvent(
            type = TriggerType.WIFI,
            payload = WifiEventPayload(ssid = "HomeNet", isConnected = false)
        )
        engine.handleTrigger(disconnectHomeEvent)

        assertTrue(homeDisconnectExecuted)
        assertFalse(workDisconnectExecuted)
    }

    // Helper Action
    private class CustomAction(
        val name: String,
        private val block: () -> ActionResult
    ) : Action {
        override val type: ActionType = ActionType.NOTIFICATION
        override suspend fun execute(context: ExecutionContext): ActionResult = block()
        override fun description(): String = "Custom Action ($name)"
    }
}

private class FakeWifiEngineRepository : AutomationEngineRepository {
    private val automations = mutableMapOf<String, Automation>()

    fun save(automation: Automation) {
        automations[automation.id] = automation
    }

    override suspend fun getAutomationById(id: String): Automation? = automations[id]

    override suspend fun getAllEnabledAutomations(): List<Automation> =
        automations.values.filter { it.isEnabled }

    override suspend fun updateExecutionStatus(
        id: String,
        status: AutomationStatus,
        errorMessage: String?
    ) {
        automations[id] = automations[id]?.copy(status = status, lastErrorMessage = errorMessage) ?: return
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
        // No-op for test
    }
}
