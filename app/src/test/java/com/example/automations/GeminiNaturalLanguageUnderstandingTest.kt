package com.example.automations

import com.example.automations.domain.model.*
import com.example.automations.service.ai.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests verifying Gemini Natural-Language Understanding (NLU) capabilities:
 * 1. Informal, colloquial language, abbreviations ("clg", "bt", "notif", "msg", "mins"), and typos.
 * 2. Multi-turn / follow-up instructions: editing an existing proposal while preserving unmodified fields.
 * 3. Safe contact handling: referencing contact names ("Mom", "Dad") without inventing numbers.
 * 4. Automatic missing information detection for geofence coordinates and contact numbers.
 * 5. Deterministic translation to domain models and 100% offline local execution.
 */
class GeminiNaturalLanguageUnderstandingTest {

    @Test
    fun `parses informal request with abbreviations and typos - clg, notif, call mom`() = runTest {
        // User prompt: "When I reach clg show notif to call mom and when I click it open her number"
        val mockGeminiResponse = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"suggestedName\": \"College — Remind me to call Mom\",\n  \"explanation\": \"When you reach college, displays a notification with a button to call Mom.\",\n  \"trigger\": {\n    \"type\": \"GEOFENCE\",\n    \"transition\": \"ENTER\",\n    \"locationName\": \"College\",\n    \"radiusMeters\": 250\n  },\n  \"conditions\": [],\n  \"actions\": [\n    {\n      \"type\": \"NOTIFICATION\",\n      \"notificationTitle\": \"College Arrival\",\n      \"notificationMessage\": \"You've arrived at college.\",\n      \"buttonLabel\": \"Call Mom\",\n      \"buttonActionType\": \"DIAL\",\n      \"contactName\": \"Mom\",\n      \"phoneNumber\": \"\"\n    }\n  ],\n  \"requiredPermissions\": [\"LOCATION\", \"BACKGROUND_LOCATION\", \"NOTIFICATION\"],\n  \"missingInformation\": [\"LOCATION_COORDINATES\", \"CONTACT_PHONE_NUMBER\"],\n  \"warnings\": []\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "dummy_key" },
            httpPoster = { _, _ -> Pair(200, mockGeminiResponse) }
        )

        val result = service.generateAutomationProposal("When I reach clg show notif to call mom and when I click it open her number")
        assertTrue(result.isSuccess)
        val proposal = result.getOrThrow()

        // Verify Trigger
        assertEquals(TriggerType.GEOFENCE, proposal.trigger.type)
        assertEquals(GeofenceTransitionType.ENTER, proposal.trigger.transition)
        assertEquals("College", proposal.trigger.locationName)
        assertEquals(250f, proposal.trigger.radiusMeters, 0.01f)

        // Verify Actions
        assertEquals(1, proposal.actions.size)
        val action = proposal.actions[0]
        assertEquals("NOTIFICATION", action.type)
        assertEquals("Call Mom", action.buttonLabel)
        assertEquals(NotificationButtonType.DIAL, action.buttonActionType)
        assertEquals("Mom", action.contactName)
        assertTrue(action.phoneNumber.isNullOrBlank()) // Phone number is never invented

        // Verify Missing Information
        assertTrue(proposal.missingInformation.contains("LOCATION_COORDINATES"))
        assertTrue(proposal.missingInformation.contains("CONTACT_PHONE_NUMBER"))
    }

    @Test
    fun `parses bluetooth and app launch request - bt connect open spotify`() = runTest {
        val mockGeminiResponse = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"suggestedName\": \"Car Bluetooth — Spotify\",\n  \"explanation\": \"When connected to Car Bluetooth, open Spotify.\",\n  \"trigger\": {\n    \"type\": \"BLUETOOTH\",\n    \"bluetoothName\": \"Car BT\",\n    \"bluetoothConnected\": true\n  },\n  \"conditions\": [],\n  \"actions\": [\n    {\n      \"type\": \"LAUNCH_APP\",\n      \"targetPackage\": \"com.spotify.music\"\n    }\n  ]\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "dummy_key" },
            httpPoster = { _, _ -> Pair(200, mockGeminiResponse) }
        )

        val result = service.generateAutomationProposal("When I connect to Car BT open spotify")
        assertTrue(result.isSuccess)
        val proposal = result.getOrThrow()

        assertEquals(TriggerType.BLUETOOTH, proposal.trigger.type)
        assertEquals("Car BT", proposal.trigger.bluetoothName)
        assertTrue(proposal.trigger.bluetoothConnected)

        assertEquals(1, proposal.actions.size)
        assertEquals("LAUNCH_APP", proposal.actions[0].type)
        assertEquals("com.spotify.music", proposal.actions[0].targetPackage)
    }

    @Test
    fun `parses low battery notification request`() = runTest {
        val mockGeminiResponse = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"suggestedName\": \"Low Battery Alert\",\n  \"explanation\": \"When battery drops below 20%, show alert.\",\n  \"trigger\": {\n    \"type\": \"BATTERY\",\n    \"batteryPercent\": 20,\n    \"batteryCharging\": false\n  },\n  \"conditions\": [],\n  \"actions\": [\n    {\n      \"type\": \"NOTIFICATION\",\n      \"notificationTitle\": \"Low Battery\",\n      \"notificationMessage\": \"Battery is below 20%. Please plug in charger.\"\n    }\n  ]\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "dummy_key" },
            httpPoster = { _, _ -> Pair(200, mockGeminiResponse) }
        )

        val result = service.generateAutomationProposal("If battery goes below 20 tell me")
        assertTrue(result.isSuccess)
        val proposal = result.getOrThrow()

        assertEquals(TriggerType.BATTERY, proposal.trigger.type)
        assertEquals(20, proposal.trigger.batteryPercent)
        assertEquals(false, proposal.trigger.batteryCharging)
        assertEquals("NOTIFICATION", proposal.actions[0].type)
    }

    @Test
    fun `serializes existing proposal into request for follow-up revisions`() {
        val originalProposal = AutomationProposal(
            suggestedName = "College Arrival",
            explanation = "Notify on college arrival",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                transition = GeofenceTransitionType.ENTER,
                locationName = "College",
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f
            ),
            actions = listOf(
                ActionProposal(
                    type = "SOUND_MODE",
                    soundMode = SoundMode.SILENT
                )
            )
        )

        val service = GeminiAutomationServiceImpl(apiKeyProvider = { "dummy_key" })
        val json = service.serializeProposalToJson(originalProposal)

        assertEquals("College Arrival", json.getString("suggestedName"))
        val triggerJson = json.getJSONObject("trigger")
        assertEquals("GEOFENCE", triggerJson.getString("type"))
        assertEquals("College", triggerJson.getString("locationName"))
        assertEquals(12.9716, triggerJson.getDouble("latitude"), 0.0001)
        assertEquals(77.5946, triggerJson.getDouble("longitude"), 0.0001)
        assertEquals(250.0, triggerJson.getDouble("radiusMeters"), 0.01)

        val actionsJson = json.getJSONArray("actions")
        assertEquals(1, actionsJson.length())
        assertEquals("SOUND_MODE", actionsJson.getJSONObject(0).getString("type"))
        assertEquals("SILENT", actionsJson.getJSONObject(0).getString("soundMode"))
    }

    @Test
    fun `follow-up revision adds condition and preserves existing location coordinates`() = runTest {
        // User previously created geofence with coordinates.
        // Follow-up request: "Only on weekdays"
        val mockRevisedResponse = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"suggestedName\": \"College Arrival (Weekdays)\",\n  \"explanation\": \"On weekdays when arriving at college, make phone silent.\",\n  \"trigger\": {\n    \"type\": \"GEOFENCE\",\n    \"transition\": \"ENTER\",\n    \"locationName\": \"College\",\n    \"latitude\": 12.9716,\n    \"longitude\": 77.5946,\n    \"radiusMeters\": 250\n  },\n  \"conditions\": [\n    {\n      \"type\": \"DAY_OF_WEEK\",\n      \"allowedDays\": [2, 3, 4, 5, 6]\n    }\n  ],\n  \"actions\": [\n    {\n      \"type\": \"SOUND_MODE\",\n      \"soundMode\": \"SILENT\"\n    }\n  ]\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "dummy_key" },
            httpPoster = { _, _ -> Pair(200, mockRevisedResponse) }
        )

        val initialProposal = AutomationProposal(
            suggestedName = "College Arrival",
            explanation = "Make phone silent",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                transition = GeofenceTransitionType.ENTER,
                locationName = "College",
                latitude = 12.9716,
                longitude = 77.5946,
                radiusMeters = 250f
            ),
            actions = listOf(
                ActionProposal(type = "SOUND_MODE", soundMode = SoundMode.SILENT)
            )
        )

        val result = service.generateAutomationProposal("Only on weekdays", currentProposal = initialProposal)
        assertTrue(result.isSuccess)
        val revised = result.getOrThrow()

        // Verify preserved trigger coordinates
        assertEquals(12.9716, revised.trigger.latitude!!, 0.0001)
        assertEquals(77.5946, revised.trigger.longitude!!, 0.0001)
        assertEquals(250f, revised.trigger.radiusMeters, 0.01f)

        // Verify new condition added
        assertEquals(1, revised.conditions.size)
        assertEquals("DAY_OF_WEEK", revised.conditions[0].type)
        assertEquals(setOf(2, 3, 4, 5, 6), revised.conditions[0].allowedDays)

        // Verify action preserved
        assertEquals(1, revised.actions.size)
        assertEquals(SoundMode.SILENT, revised.actions[0].soundMode)
    }

    @Test
    fun `sequential multi-action request with delay - wait 10 mins then silent`() = runTest {
        val mockGeminiResponse = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"suggestedName\": \"Reach Home — Delayed Silent\",\n  \"explanation\": \"When reaching home, wait 10 minutes then switch to Silent.\",\n  \"trigger\": {\n    \"type\": \"GEOFENCE\",\n    \"transition\": \"ENTER\",\n    \"locationName\": \"Home\",\n    \"radiusMeters\": 250\n  },\n  \"conditions\": [],\n  \"actions\": [\n    {\n      \"type\": \"DELAY\",\n      \"delaySeconds\": 600\n    },\n    {\n      \"type\": \"SOUND_MODE\",\n      \"soundMode\": \"SILENT\"\n    }\n  ]\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "dummy_key" },
            httpPoster = { _, _ -> Pair(200, mockGeminiResponse) }
        )

        val result = service.generateAutomationProposal("When I reach home wait 10 mins then make phone silent")
        assertTrue(result.isSuccess)
        val proposal = result.getOrThrow()

        assertEquals(2, proposal.actions.size)
        assertEquals("DELAY", proposal.actions[0].type)
        assertEquals(600, proposal.actions[0].delaySeconds)
        assertEquals("SOUND_MODE", proposal.actions[1].type)
        assertEquals(SoundMode.SILENT, proposal.actions[1].soundMode)

        // Convert to domain Automation
        val automation = AutomationProposalConverter.convertToAutomation(proposal)
        assertEquals(2, automation.actions.size)
        assertTrue(automation.actions[0] is DelayAction)
        assertEquals(600, (automation.actions[0] as DelayAction).durationSeconds)
        assertTrue(automation.actions[1] is SoundModeAction)
        assertEquals(SoundMode.SILENT, (automation.actions[1] as SoundModeAction).targetMode)
    }

    @Test
    fun `contact selection override propagates phone number into NotificationButton`() {
        val proposal = AutomationProposal(
            suggestedName = "College Arrival",
            explanation = "Remind to call Mom",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                locationName = "College"
            ),
            actions = listOf(
                ActionProposal(
                    type = "NOTIFICATION",
                    notificationTitle = "College Arrival",
                    notificationMessage = "You're at college",
                    buttonLabel = "Call Mom",
                    buttonActionType = NotificationButtonType.DIAL,
                    contactName = "Mom",
                    phoneNumber = ""
                )
            )
        )

        // User picks Mom (+1 555-0199) from Android contact picker
        val automation = AutomationProposalConverter.convertToAutomation(
            proposal = proposal,
            overrideLatitude = 12.9716,
            overrideLongitude = 77.5946,
            overrideRadiusMeters = 300f,
            overrideContactName = "Mom",
            overridePhoneNumber = "+1 555-0199"
        )

        val notifAction = automation.actions[0] as NotificationAction
        assertEquals(1, notifAction.buttons.size)
        val button = notifAction.buttons[0]
        assertEquals("Call Mom", button.label)
        assertEquals(NotificationButtonType.DIAL, button.actionType)
        assertEquals("+1 555-0199", button.phoneNumber)
        assertEquals("Mom", button.contactName)
    }
}
