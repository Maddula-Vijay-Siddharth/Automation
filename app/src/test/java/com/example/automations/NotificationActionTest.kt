package com.example.automations

import com.example.automations.data.serialization.AutomationJsonSerializer
import com.example.automations.domain.model.NotificationAction
import com.example.automations.domain.model.NotificationButton
import com.example.automations.domain.model.NotificationButtonType
import org.junit.Assert.*
import org.junit.Test

class NotificationActionTest {

    @Test
    fun `notification with dial button serializes and deserializes accurately`() {
        val button = NotificationButton(
            id = "btn-123",
            label = "Call Mom",
            actionType = NotificationButtonType.DIAL,
            phoneNumber = "+15550199",
            contactName = "Mom"
        )
        val action = NotificationAction(
            title = "College arrival",
            message = "You've reached college. Let Mom know you've arrived.",
            buttons = listOf(button)
        )

        val json = AutomationJsonSerializer.serializeActions(listOf(action))
        assertTrue(json.contains("Call Mom"))
        assertTrue(json.contains("+15550199"))
        assertTrue(json.contains("DIAL"))

        val deserialized = AutomationJsonSerializer.deserializeActions(json)
        assertEquals(1, deserialized.size)
        assertTrue(deserialized[0] is NotificationAction)
        val parsedAction = deserialized[0] as NotificationAction
        assertEquals("College arrival", parsedAction.title)
        assertEquals("You've reached college. Let Mom know you've arrived.", parsedAction.message)
        assertEquals(1, parsedAction.buttons.size)

        val parsedBtn = parsedAction.buttons[0]
        assertEquals("btn-123", parsedBtn.id)
        assertEquals("Call Mom", parsedBtn.label)
        assertEquals(NotificationButtonType.DIAL, parsedBtn.actionType)
        assertEquals("+15550199", parsedBtn.phoneNumber)
        assertEquals("Mom", parsedBtn.contactName)
    }

    @Test
    fun `legacy notification json without buttons deserializes safely`() {
        val legacyJson = """[{"type":"NOTIFICATION","title":"Legacy Title","message":"Legacy Message"}]"""
        val deserialized = AutomationJsonSerializer.deserializeActions(legacyJson)
        assertEquals(1, deserialized.size)
        assertTrue(deserialized[0] is NotificationAction)
        val notif = deserialized[0] as NotificationAction
        assertEquals("Legacy Title", notif.title)
        assertEquals("Legacy Message", notif.message)
        assertTrue(notif.buttons.isEmpty())
    }

    @Test
    fun `description includes button label when present`() {
        val actionWithButton = NotificationAction(
            title = "Arrived at Office",
            message = "Time to start work",
            buttons = listOf(NotificationButton(label = "Check In"))
        )
        assertTrue(actionWithButton.description().contains("\"Check In\""))

        val actionWithoutButton = NotificationAction(
            title = "Simple Alert",
            message = "Just text"
        )
        assertEquals("Show notification: \"Simple Alert\"", actionWithoutButton.description())
    }
}
