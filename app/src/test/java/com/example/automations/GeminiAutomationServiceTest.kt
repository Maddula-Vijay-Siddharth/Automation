package com.example.automations

import android.content.Context
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.NotificationButtonType
import com.example.automations.domain.model.TriggerType
import com.example.automations.service.ai.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GeminiAutomationServiceTest {

    @Test
    fun `missing API key returns MissingApiKeyException`() = runTest {
        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "" },
            httpPoster = { _, _ -> Pair(200, "{}") }
        )

        val result = service.generateAutomationProposal("When I reach college, remind me to call Mom.")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is GeminiServiceException.MissingApiKeyException)
    }

    @Test
    fun `empty prompt returns failure`() = runTest {
        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "fake_key" },
            httpPoster = { _, _ -> Pair(200, "{}") }
        )

        val result = service.generateAutomationProposal("   ")
        assertTrue(result.isFailure)
    }

    @Test
    fun `HTTP 429 returns RateLimitException`() = runTest {
        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "fake_key" },
            httpPoster = { _, _ -> Pair(429, """{"error":{"message":"Rate limit exceeded"}}""") }
        )

        val result = service.generateAutomationProposal("When I leave Home, set my phone to Vibrate.")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is GeminiServiceException.RateLimitException)
    }

    @Test
    fun `malformed JSON response returns InvalidResponseException`() = runTest {
        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "fake_key" },
            httpPoster = { _, _ -> Pair(200, "not valid json at all") }
        )

        val result = service.generateAutomationProposal("When battery drops below 20%, notify me.")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is GeminiServiceException.InvalidResponseException)
    }

    @Test
    fun `valid Gemini response parses college reminder to call mom correctly`() = runTest {
        val validGeminiJson = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"suggestedName\": \"College — Call Mom Reminder\",\n  \"explanation\": \"When you reach college, displays a notification with a button to call Mom.\",\n  \"trigger\": {\n    \"type\": \"GEOFENCE\",\n    \"transition\": \"ENTER\",\n    \"locationName\": \"College\",\n    \"radiusMeters\": 250\n  },\n  \"conditions\": [],\n  \"actions\": [\n    {\n      \"type\": \"NOTIFICATION\",\n      \"notificationTitle\": \"College arrival\",\n      \"notificationMessage\": \"You've reached college. Let Mom know you've arrived.\",\n      \"buttonLabel\": \"Call Mom\",\n      \"buttonActionType\": \"DIAL\",\n      \"contactName\": \"Mom\"\n    }\n  ],\n  \"requiredPermissions\": [\"LOCATION\", \"BACKGROUND_LOCATION\", \"NOTIFICATION\"],\n  \"missingInformation\": [\"LOCATION_COORDINATES\", \"CONTACT_PHONE_NUMBER\"],\n  \"warnings\": []\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "fake_key" },
            httpPoster = { _, _ -> Pair(200, validGeminiJson) }
        )

        val result = service.generateAutomationProposal("When I reach college, show me a notification reminding me to call Mom.")
        assertTrue(result.isSuccess)
        val proposal = result.getOrThrow()

        assertEquals("College — Call Mom Reminder", proposal.suggestedName)
        assertEquals(TriggerType.GEOFENCE, proposal.trigger.type)
        assertEquals(GeofenceTransitionType.ENTER, proposal.trigger.transition)
        assertEquals("College", proposal.trigger.locationName)
        assertEquals(250f, proposal.trigger.radiusMeters, 0.01f)

        assertEquals(1, proposal.actions.size)
        val action = proposal.actions[0]
        assertEquals("NOTIFICATION", action.type)
        assertEquals("College arrival", action.notificationTitle)
        assertEquals("Call Mom", action.buttonLabel)
        assertEquals(NotificationButtonType.DIAL, action.buttonActionType)
        assertEquals("Mom", action.contactName)

        assertTrue(proposal.missingInformation.contains("LOCATION_COORDINATES"))
        assertTrue(proposal.missingInformation.contains("CONTACT_PHONE_NUMBER"))
    }

    @Test
    fun `valid Gemini response parses time and sound mode triggers`() = runTest {
        val validGeminiJson = """
        {
          "candidates": [
            {
              "content": {
                "parts": [
                  {
                    "text": "{\n  \"suggestedName\": \"Morning Focus\",\n  \"explanation\": \"Every weekday at 8 AM, sets phone to Vibrate.\",\n  \"trigger\": {\n    \"type\": \"TIME\",\n    \"hour\": 8,\n    \"minute\": 0,\n    \"daysOfWeek\": [2, 3, 4, 5, 6]\n  },\n  \"conditions\": [],\n  \"actions\": [\n    {\n      \"type\": \"SOUND_MODE\",\n      \"soundMode\": \"VIBRATE\"\n    }\n  ]\n}"
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent()

        val service = GeminiAutomationServiceImpl(
            apiKeyProvider = { "fake_key" },
            httpPoster = { _, _ -> Pair(200, validGeminiJson) }
        )

        val result = service.generateAutomationProposal("Every weekday at 8 AM, set my phone to Vibrate.")
        assertTrue(result.isSuccess)
        val proposal = result.getOrThrow()

        assertEquals("Morning Focus", proposal.suggestedName)
        assertEquals(TriggerType.TIME, proposal.trigger.type)
        assertEquals(8, proposal.trigger.hour)
        assertEquals(0, proposal.trigger.minute)
        assertEquals(setOf(2, 3, 4, 5, 6), proposal.trigger.daysOfWeek)
        assertEquals(1, proposal.actions.size)
        assertEquals(com.example.automations.domain.model.SoundMode.VIBRATE, proposal.actions[0].soundMode)
    }
}
