package com.example.automations

import com.example.automations.data.serialization.AutomationJsonSerializer
import com.example.automations.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class AutomationJsonSerializerTest {

    @Test
    fun testGeofenceTriggerSerialization() {
        val trigger = GeofenceTrigger(
            latitude = 12.9716,
            longitude = 77.5946,
            radiusMeters = 250f,
            transitionType = GeofenceTransitionType.ENTER
        )
        val json = AutomationJsonSerializer.serializeTrigger(trigger)
        val deserialized = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "GEOFENCE",
            triggerConfigJson = json
        ) as GeofenceTrigger

        assertEquals(12.9716, deserialized.latitude, 0.0001)
        assertEquals(77.5946, deserialized.longitude, 0.0001)
        assertEquals(250f, deserialized.radiusMeters, 0.1f)
        assertEquals(GeofenceTransitionType.ENTER, deserialized.transitionType)
    }

    @Test
    fun testTimeTriggerSerialization() {
        val trigger = TimeTrigger(
            hour = 8,
            minute = 30,
            daysOfWeek = setOf(Calendar.MONDAY, Calendar.WEDNESDAY, Calendar.FRIDAY),
            isRecurring = true
        )
        val json = AutomationJsonSerializer.serializeTrigger(trigger)
        val deserialized = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "TIME",
            triggerConfigJson = json
        ) as TimeTrigger

        assertEquals(8, deserialized.hour)
        assertEquals(30, deserialized.minute)
        assertEquals(setOf(Calendar.MONDAY, Calendar.WEDNESDAY, Calendar.FRIDAY), deserialized.daysOfWeek)
        assertTrue(deserialized.isRecurring)
    }

    @Test
    fun testWifiTriggerSerialization() {
        val trigger = WifiTrigger(
            networkSsid = "OfficeWiFi",
            isConnected = true
        )
        val json = AutomationJsonSerializer.serializeTrigger(trigger)
        val deserialized = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "WIFI",
            triggerConfigJson = json
        ) as WifiTrigger

        assertEquals("OfficeWiFi", deserialized.networkSsid)
        assertTrue(deserialized.isConnected)
    }

    @Test
    fun testBluetoothTriggerSerialization() {
        val trigger = BluetoothTrigger(
            deviceName = "Headphones",
            isConnected = false
        )
        val json = AutomationJsonSerializer.serializeTrigger(trigger)
        val deserialized = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "BLUETOOTH",
            triggerConfigJson = json
        ) as BluetoothTrigger

        assertEquals("Headphones", deserialized.deviceName)
        assertFalse(deserialized.isConnected)
    }

    @Test
    fun testBatteryTriggerSerialization() {
        val trigger = BatteryTrigger(
            thresholdPercent = 15,
            isCharging = false
        )
        val json = AutomationJsonSerializer.serializeTrigger(trigger)
        val deserialized = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "BATTERY",
            triggerConfigJson = json
        ) as BatteryTrigger

        assertEquals(15, deserialized.thresholdPercent)
        assertEquals(false, deserialized.isCharging)
    }

    @Test
    fun testDeviceStateTriggerSerialization() {
        val trigger = DeviceStateTrigger(
            state = DeviceStateType.DEVICE_UNLOCKED
        )
        val json = AutomationJsonSerializer.serializeTrigger(trigger)
        val deserialized = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "DEVICE_STATE",
            triggerConfigJson = json
        ) as DeviceStateTrigger

        assertEquals(DeviceStateType.DEVICE_UNLOCKED, deserialized.state)
    }

    @Test
    fun testLegacyFallbackWhenJsonNull() {
        // Simulates an existing database row with null JSON columns
        val deserializedTrigger = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = "GEOFENCE",
            triggerConfigJson = null,
            legacyLatitude = 13.0827,
            legacyLongitude = 80.2707,
            legacyRadiusMeters = 500f,
            legacyTransitionType = "EXIT"
        ) as GeofenceTrigger

        assertEquals(13.0827, deserializedTrigger.latitude, 0.0001)
        assertEquals(80.2707, deserializedTrigger.longitude, 0.0001)
        assertEquals(500f, deserializedTrigger.radiusMeters, 0.1f)
        assertEquals(GeofenceTransitionType.EXIT, deserializedTrigger.transitionType)

        val deserializedActions = AutomationJsonSerializer.deserializeActions(
            actionsJson = null,
            legacySoundMode = "VIBRATE"
        )
        assertEquals(1, deserializedActions.size)
        val soundAct = deserializedActions[0] as SoundModeAction
        assertEquals(SoundMode.VIBRATE, soundAct.targetMode)

        val deserializedConditions = AutomationJsonSerializer.deserializeConditions(null)
        assertTrue(deserializedConditions.isEmpty())
    }

    @Test
    fun testConditionsSerialization() {
        val conditions = listOf(
            DayOfWeekCondition(setOf(Calendar.MONDAY, Calendar.TUESDAY)),
            TimeRangeCondition(startHour = 9, startMinute = 0, endHour = 17, endMinute = 30),
            BatteryLevelCondition(minPercent = 20, maxPercent = 80),
            ChargingStateCondition(requireCharging = true),
            WifiConnectedCondition(requireConnected = true, requiredSsid = "Home"),
            BluetoothConnectedCondition(requireConnected = false)
        )

        val json = AutomationJsonSerializer.serializeConditions(conditions)
        val deserialized = AutomationJsonSerializer.deserializeConditions(json)

        assertEquals(6, deserialized.size)
        assertTrue(deserialized[0] is DayOfWeekCondition)
        assertEquals(setOf(Calendar.MONDAY, Calendar.TUESDAY), (deserialized[0] as DayOfWeekCondition).allowedDays)

        assertTrue(deserialized[1] is TimeRangeCondition)
        val tr = deserialized[1] as TimeRangeCondition
        assertEquals(9, tr.startHour)
        assertEquals(17, tr.endHour)

        assertTrue(deserialized[2] is BatteryLevelCondition)
        val bl = deserialized[2] as BatteryLevelCondition
        assertEquals(20, bl.minPercent)
        assertEquals(80, bl.maxPercent)

        assertTrue(deserialized[3] is ChargingStateCondition)
        assertTrue((deserialized[3] as ChargingStateCondition).requireCharging)

        assertTrue(deserialized[4] is WifiConnectedCondition)
        val wc = deserialized[4] as WifiConnectedCondition
        assertTrue(wc.requireConnected)
        assertEquals("Home", wc.requiredSsid)

        assertTrue(deserialized[5] is BluetoothConnectedCondition)
        assertFalse((deserialized[5] as BluetoothConnectedCondition).requireConnected)
    }

    @Test
    fun testActionsSerialization() {
        val actions = listOf(
            NotificationAction("Alert", "You have arrived"),
            DelayAction(10),
            SoundModeAction(SoundMode.SILENT)
        )

        val json = AutomationJsonSerializer.serializeActions(actions)
        val deserialized = AutomationJsonSerializer.deserializeActions(json)

        assertEquals(3, deserialized.size)
        assertTrue(deserialized[0] is NotificationAction)
        assertEquals("Alert", (deserialized[0] as NotificationAction).title)
        assertEquals("You have arrived", (deserialized[0] as NotificationAction).message)

        assertTrue(deserialized[1] is DelayAction)
        assertEquals(10, (deserialized[1] as DelayAction).durationSeconds)

        assertTrue(deserialized[2] is SoundModeAction)
        assertEquals(SoundMode.SILENT, (deserialized[2] as SoundModeAction).targetMode)
    }
}
