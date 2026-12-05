package com.example.automations.service.ai

import android.content.Context
import android.util.Log
import com.example.automations.BuildConfig
import com.example.automations.domain.model.AlarmClockSubType
import com.example.automations.domain.model.CallSubType
import com.example.automations.domain.model.DeviceStateType
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GestureType
import com.example.automations.domain.model.GlobalActionType
import com.example.automations.domain.model.LocationActionType
import com.example.automations.domain.model.MessageAppType
import com.example.automations.domain.model.NotificationButtonType
import com.example.automations.domain.model.SmsSubType
import com.example.automations.domain.model.SoundMode
import com.example.automations.domain.model.SoundPlayType
import com.example.automations.domain.model.TriggerType
import com.example.automations.domain.model.VolumeStreamType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale

sealed class GeminiServiceException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class MissingApiKeyException : GeminiServiceException(
        "Gemini API key is not configured. Please add GEMINI_API_KEY=your_key to local.properties in the project root."
    )
    class NetworkException(message: String, cause: Throwable? = null) : GeminiServiceException(message, cause)
    class RateLimitException(message: String) : GeminiServiceException(message)
    class InvalidResponseException(message: String, cause: Throwable? = null) : GeminiServiceException(message, cause)
    class ApiErrorException(val code: Int, message: String) : GeminiServiceException("Gemini API Error ($code): $message")
}

interface GeminiAutomationService {
    suspend fun generateAutomationProposal(
        prompt: String,
        currentProposal: AutomationProposal? = null
    ): Result<AutomationProposal>
}

class GeminiAutomationServiceImpl(
    private val context: Context? = null,
    private val apiKeyProvider: () -> String = { BuildConfig.GEMINI_API_KEY },
    private val modelProvider: () -> String = { BuildConfig.GEMINI_MODEL },
    private val httpPoster: (urlStr: String, jsonBody: String) -> Pair<Int, String> = ::defaultHttpPoster
) : GeminiAutomationService {

    companion object {
        private const val TAG = "GeminiAutomationService"
        private const val TIMEOUT_MS = 35_000

        private fun defaultHttpPoster(urlStr: String, jsonBody: String): Pair<Int, String> {
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.doOutput = true
            conn.doInput = true

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }

            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val responseBody = BufferedReader(InputStreamReader(stream ?: conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            conn.disconnect()
            return Pair(statusCode, responseBody)
        }
    }

    override suspend fun generateAutomationProposal(
        prompt: String,
        currentProposal: AutomationProposal?
    ): Result<AutomationProposal> = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Prompt cannot be empty."))
        }

        val apiKey = apiKeyProvider().trim()
        if (apiKey.isBlank()) {
            return@withContext Result.failure(GeminiServiceException.MissingApiKeyException())
        }

        val model = modelProvider().trim().ifBlank { "gemini-3.8-flash" }
        val endpointUrl = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"

        val requestPayload = buildRequestJson(cleanPrompt, currentProposal)

        try {
            val (statusCode, responseBody) = httpPoster(endpointUrl, requestPayload.toString())

            when (statusCode) {
                200 -> {
                    val proposal = parseGeminiResponse(responseBody)
                    Result.success(proposal)
                }
                429 -> {
                    Result.failure(GeminiServiceException.RateLimitException("Gemini API rate limit reached. Please wait a moment and try again."))
                }
                400, 401, 403 -> {
                    val errorMsg = extractErrorMessage(responseBody) ?: "Authentication or request error."
                    Result.failure(GeminiServiceException.ApiErrorException(statusCode, errorMsg))
                }
                else -> {
                    val errorMsg = extractErrorMessage(responseBody) ?: "HTTP $statusCode"
                    Result.failure(GeminiServiceException.ApiErrorException(statusCode, errorMsg))
                }
            }
        } catch (e: java.net.SocketTimeoutException) {
            Result.failure(GeminiServiceException.NetworkException("AI service request timed out. Please check your internet connection and try again.", e))
        } catch (e: UnknownHostException) {
            Result.failure(GeminiServiceException.NetworkException("No internet connection. Please check your network and try again.", e))
        } catch (e: GeminiServiceException) {
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error communicating with Gemini API", e)
            Result.failure(GeminiServiceException.NetworkException("Failed to communicate with AI service: ${e.localizedMessage ?: "Unknown network error"}", e))
        }
    }

    private fun buildRequestJson(prompt: String, currentProposal: AutomationProposal?): JSONObject {
        val systemInstruction = """
You are an intelligent AI Automation Architect for an Android Automation App.
Your task is to convert ordinary, informal, natural-language user requests into structured, offline-executable Android automation proposals.

UNDERSTANDING NATURAL LANGUAGE, SLANG, ABBREVIATIONS & TYPOS:
- Users may write informal, short phrases, spelling mistakes, or abbreviations. You MUST understand:
  * "clg" -> College, "hm" / "hme" -> Home, "ofc" / "offc" -> Office, "wrk" -> Work, "gym" -> Gym.
  * "notif" / "notifn" / "msg" / "notiffication" -> NOTIFICATION action or NOTIFICATION trigger.
  * "bt" / "btooth" -> Bluetooth trigger.
  * "wifi" / "wi-fi" / "wlan" -> Wi-Fi trigger or Wi-Fi condition.
  * "bat" / "batt" / "chrg" / "chg" -> Battery trigger or Charging condition.
  * "vol" / "volm" -> VOLUME action.
  * "vib" / "vibr" / "vibrate" -> Sound mode VIBRATE or VIBRATE action.
  * "ring" / "ringer" / "sound on" / "unmute" -> Sound mode RING.
  * "silent" / "mute" / "dnd" / "shh" -> Sound mode SILENT.
  * "tmrw" / "tom" -> Tomorrow (for alarm or timer).
  * "mins" / "m" / "min" -> Minutes (e.g. "wait 10 mins" -> DELAY with 600 seconds).
  * "sec" / "secs" / "s" -> Seconds.
  * "headphone" / "headphones" / "earphones" / "earbuds" / "airpods" -> DEVICE_STATE trigger with HEADPHONES_PLUGGED or HEADPHONES_UNPLUGGED.
  * "wake up" / "open screen" / "screen on" -> DEVICE_STATE trigger with SCREEN_ON.
  * "lock phone" / "screen off" -> DEVICE_STATE trigger with SCREEN_OFF.
  * "sms" / "text" -> SMS action.
  * "wa" / "whatsapp" -> MESSAGE_APP action with messageAppPlatform WHATSAPP.
  * "open Spotify" / "launch YouTube" -> LAUNCH_APP action with targetPackage (e.g., com.spotify.music, com.google.android.youtube).
  * "set alarm" / "wake me up at" -> ALARM_CLOCK action with alarmMode SET_ALARM.

UNDERSTANDING MULTI-TURN REVISIONS AND FOLLOW-UP REQUESTS:
- When an "Existing proposal JSON" is provided, the user wants to EDIT, REFINE, ADD TO, or MODIFY that proposal.
- Preserve all existing attributes that the user did not explicitly ask to change!
  * If the user says "Only on weekdays", keep all existing triggers and actions, and ADD or UPDATE the DAY_OF_WEEK condition: allowedDays [2, 3, 4, 5, 6].
  * If the user says "Change radius to 500m" or "make radius 500m", keep all location names, coordinates, and actions, and update trigger.radiusMeters to 500.
  * If the user says "Make it vibrate instead", keep the existing trigger, replace the sound/notification action with SOUND_MODE VIBRATE, and preserve other unaffected settings.
  * If the user says "Wait 10 minutes then do that", add a DELAY action of 600 seconds before the main action.
  * If the user says "Also notify me", append a NOTIFICATION action to the existing actions list.

CONTACTS AND PHONE ACTIONS:
- IMPORTANT: When a user says "remind me to call Mom" or "show notification to call Dad":
  * This is a NOTIFICATION action with buttonLabel: "Call Mom", buttonActionType: "DIAL", contactName: "Mom".
  * NEVER invent fake phone numbers! Leave phoneNumber empty or use the existing phoneNumber if already provided in the existing proposal.
  * Include "CONTACT_PHONE_NUMBER" in missingInformation so the app prompts the user to select the contact safely.
- If the user explicitly asks to "open dialer for Mom" or "call Mom directly":
  * Propose a CALL action with callMode: OPEN_DIALER (or DIRECT_CALL if requested). Do NOT invent phone numbers.

LOCATIONS AND GEOFENCES:
- If the user mentions a location name (e.g., "college", "home", "office", "gym") without coordinates:
  * Propose a GEOFENCE trigger with transition (ENTER or EXIT), locationName, default radiusMeters (250).
  * Transition rule:
    - Words like "reach", "arrive", "get to", "enter", "come to", "reach clg", "when I am at", "at" -> transition: "ENTER".
    - Words like "leave", "exit", "depart", "go from", "move away from", "outside" -> transition: "EXIT".
  * If coordinates are not already known, include "LOCATION_COORDINATES" in missingInformation so the app prompts the user to select the spot on the map.

SUPPORTED AND UNSUPPORTED CAPABILITIES:
- Supported Triggers: GEOFENCE (ENTER|EXIT), TIME, WIFI, BLUETOOTH, BATTERY, DEVICE_STATE, NOTIFICATION.
- Supported Conditions: DAY_OF_WEEK, TIME_RANGE, CHARGING, WIFI, BATTERY, SCREEN, LOCATION.
- Supported Actions: NOTIFICATION, SOUND_MODE (SILENT|VIBRATE|RING), CALL, SMS, MESSAGE_APP, LAUNCH_APP, GLOBAL_NAV, GESTURE, VOLUME, VIBRATE, PLAY_SOUND, ALARM_CLOCK, TOAST, DELAY.
- If the user requests something unsupported (e.g., "shut down my phone", "reboot phone", "hack someone", "read battery temperature"):
  * Do NOT create unsafe actions. Propose a safe alternative like a TOAST or NOTIFICATION explaining the limitation, and add an explanation in "warnings".

RESPONSE FORMAT:
Return strictly a valid JSON object matching this schema without any markdown wrapping or commentary:
{
  "suggestedName": "Short descriptive name",
  "explanation": "Clear plain English explanation of what this automation does",
  "trigger": {
    "type": "GEOFENCE|TIME|WIFI|BLUETOOTH|BATTERY|DEVICE_STATE|NOTIFICATION",
    "transition": "ENTER|EXIT",
    "locationName": "College",
    "latitude": null,
    "longitude": null,
    "radiusMeters": 250,
    "hour": 8,
    "minute": 0,
    "daysOfWeek": [2, 3, 4, 5, 6],
    "wifiSsid": "",
    "wifiConnected": true,
    "bluetoothName": "",
    "bluetoothConnected": true,
    "batteryCharging": true,
    "batteryPercent": 20,
    "deviceState": "SCREEN_ON|SCREEN_OFF|DEVICE_UNLOCKED|HEADPHONES_PLUGGED|HEADPHONES_UNPLUGGED|AIRPLANE_ON|AIRPLANE_OFF",
    "notificationPackage": "",
    "notificationTitleKeyword": "",
    "notificationTextKeyword": ""
  },
  "conditions": [
    {
      "type": "DAY_OF_WEEK|TIME_RANGE|CHARGING|WIFI|BATTERY|SCREEN|LOCATION",
      "allowedDays": [2, 3, 4, 5, 6],
      "startHour": 9,
      "startMinute": 0,
      "endHour": 17,
      "endMinute": 0,
      "requireCharging": true,
      "requireWifiConnected": true,
      "wifiSsid": "",
      "minBatteryPercent": 20,
      "maxBatteryPercent": 80,
      "requireScreenOn": true,
      "requireInsideLocation": true
    }
  ],
  "actions": [
    {
      "type": "NOTIFICATION|SOUND_MODE|CALL|SMS|MESSAGE_APP|LAUNCH_APP|GLOBAL_NAV|GESTURE|VOLUME|VIBRATE|PLAY_SOUND|ALARM_CLOCK|TOAST|DELAY",
      "soundMode": "SILENT|VIBRATE|RING",
      "notificationTitle": "College arrival",
      "notificationMessage": "You have reached college.",
      "buttonLabel": "Call Mom",
      "buttonActionType": "DIAL",
      "contactName": "Mom",
      "phoneNumber": "",
      "delaySeconds": 5,
      "callSubType": "OPEN_DIALER|DIRECT_CALL",
      "smsSubType": "OPEN_COMPOSER|DIRECT_SEND",
      "messageText": "Arrived safely!",
      "messageAppType": "WHATSAPP|SIGNAL|GENERIC_SHARE",
      "targetPackage": "com.spotify.music",
      "globalActionType": "HOME|BACK|RECENTS|NOTIFICATIONS|QUICK_SETTINGS|LOCK_SCREEN|TAKE_SCREENSHOT",
      "gestureType": "TAP|DOUBLE_TAP|LONG_PRESS|SWIPE",
      "volumeStreamType": "RING|NOTIFICATION|MEDIA|ALARM",
      "volumePercent": 80,
      "vibrationDurationMs": 500,
      "soundPlayType": "DEFAULT_NOTIFICATION|DEFAULT_RINGTONE|DEFAULT_ALARM",
      "alarmSubType": "SET_ALARM|SET_TIMER",
      "alarmHour": 7,
      "alarmMinute": 0,
      "alarmTimerSeconds": 60,
      "alarmMessage": "Wake up",
      "toastMessage": "Triggered"
    }
  ],
  "requiredPermissions": ["LOCATION", "BACKGROUND_LOCATION", "NOTIFICATION"],
  "missingInformation": ["LOCATION_COORDINATES", "CONTACT_PHONE_NUMBER"],
  "warnings": []
}
        """.trimIndent()

        val userPromptWithContext = if (currentProposal != null) {
            val proposalJson = serializeProposalToJson(currentProposal)
            "Existing proposal JSON:\n$proposalJson\n\n" +
            "User change request: $prompt\n" +
            "Please return the updated full proposal JSON applying the user's change request while preserving existing unchanged settings."
        } else {
            prompt
        }

        val requestObj = JSONObject()
        val contentsArray = JSONArray()
        val contentObj = JSONObject()
        val partsArray = JSONArray()

        partsArray.put(JSONObject().put("text", "$systemInstruction\n\nUser request: $userPromptWithContext"))
        contentObj.put("parts", partsArray)
        contentsArray.put(contentObj)
        requestObj.put("contents", contentsArray)

        val genConfig = JSONObject()
        genConfig.put("responseMimeType", "application/json")
        genConfig.put("temperature", 0.1)
        requestObj.put("generationConfig", genConfig)

        return requestObj
    }

    fun serializeProposalToJson(proposal: AutomationProposal): JSONObject {
        val root = JSONObject()
        root.put("suggestedName", proposal.suggestedName)
        root.put("explanation", proposal.explanation)

        // Trigger
        val triggerObj = JSONObject()
        triggerObj.put("type", proposal.trigger.type.name)
        triggerObj.put("transition", proposal.trigger.transition.name)
        if (proposal.trigger.locationName != null) triggerObj.put("locationName", proposal.trigger.locationName)
        if (proposal.trigger.latitude != null) triggerObj.put("latitude", proposal.trigger.latitude)
        if (proposal.trigger.longitude != null) triggerObj.put("longitude", proposal.trigger.longitude)
        triggerObj.put("radiusMeters", proposal.trigger.radiusMeters)
        if (proposal.trigger.hour != null) triggerObj.put("hour", proposal.trigger.hour)
        if (proposal.trigger.minute != null) triggerObj.put("minute", proposal.trigger.minute)
        if (proposal.trigger.daysOfWeek.isNotEmpty()) {
            triggerObj.put("daysOfWeek", JSONArray(proposal.trigger.daysOfWeek))
        }
        if (proposal.trigger.wifiSsid != null) triggerObj.put("wifiSsid", proposal.trigger.wifiSsid)
        triggerObj.put("wifiConnected", proposal.trigger.wifiConnected)
        if (proposal.trigger.bluetoothName != null) triggerObj.put("bluetoothName", proposal.trigger.bluetoothName)
        triggerObj.put("bluetoothConnected", proposal.trigger.bluetoothConnected)
        if (proposal.trigger.batteryCharging != null) triggerObj.put("batteryCharging", proposal.trigger.batteryCharging)
        if (proposal.trigger.batteryPercent != null) triggerObj.put("batteryPercent", proposal.trigger.batteryPercent)
        if (proposal.trigger.deviceState != null) triggerObj.put("deviceState", proposal.trigger.deviceState.name)
        if (proposal.trigger.notificationPackage != null) triggerObj.put("notificationPackage", proposal.trigger.notificationPackage)
        if (proposal.trigger.notificationTitleKeyword != null) triggerObj.put("notificationTitleKeyword", proposal.trigger.notificationTitleKeyword)
        if (proposal.trigger.notificationTextKeyword != null) triggerObj.put("notificationTextKeyword", proposal.trigger.notificationTextKeyword)
        root.put("trigger", triggerObj)

        // Conditions
        val condArray = JSONArray()
        for (c in proposal.conditions) {
            val cObj = JSONObject()
            cObj.put("type", c.type)
            if (c.allowedDays.isNotEmpty()) cObj.put("allowedDays", JSONArray(c.allowedDays))
            if (c.startHour != null) cObj.put("startHour", c.startHour)
            if (c.startMinute != null) cObj.put("startMinute", c.startMinute)
            if (c.endHour != null) cObj.put("endHour", c.endHour)
            if (c.endMinute != null) cObj.put("endMinute", c.endMinute)
            if (c.requireCharging != null) cObj.put("requireCharging", c.requireCharging)
            if (c.requireWifiConnected != null) cObj.put("requireWifiConnected", c.requireWifiConnected)
            if (c.wifiSsid != null) cObj.put("wifiSsid", c.wifiSsid)
            if (c.minBatteryPercent != null) cObj.put("minBatteryPercent", c.minBatteryPercent)
            if (c.maxBatteryPercent != null) cObj.put("maxBatteryPercent", c.maxBatteryPercent)
            if (c.requireScreenOn != null) cObj.put("requireScreenOn", c.requireScreenOn)
            if (c.requireInsideLocation != null) cObj.put("requireInsideLocation", c.requireInsideLocation)
            condArray.put(cObj)
        }
        root.put("conditions", condArray)

        // Actions
        val actArray = JSONArray()
        for (a in proposal.actions) {
            val aObj = JSONObject()
            aObj.put("type", a.type)
            if (a.soundMode != null) aObj.put("soundMode", a.soundMode.name)
            if (a.notificationTitle != null) aObj.put("notificationTitle", a.notificationTitle)
            if (a.notificationMessage != null) aObj.put("notificationMessage", a.notificationMessage)
            if (a.buttonLabel != null) aObj.put("buttonLabel", a.buttonLabel)
            aObj.put("buttonActionType", a.buttonActionType.name)
            if (a.contactName != null) aObj.put("contactName", a.contactName)
            if (a.phoneNumber != null) aObj.put("phoneNumber", a.phoneNumber)
            if (a.delaySeconds != null) aObj.put("delaySeconds", a.delaySeconds)
            if (a.callSubType != null) aObj.put("callSubType", a.callSubType.name)
            if (a.smsSubType != null) aObj.put("smsSubType", a.smsSubType.name)
            if (a.messageText != null) aObj.put("messageText", a.messageText)
            if (a.messageAppType != null) aObj.put("messageAppType", a.messageAppType.name)
            if (a.targetPackage != null) aObj.put("targetPackage", a.targetPackage)
            if (a.url != null) aObj.put("url", a.url)
            if (a.settingsScreen != null) aObj.put("settingsScreen", a.settingsScreen)
            if (a.globalActionType != null) aObj.put("globalActionType", a.globalActionType.name)
            if (a.gestureType != null) aObj.put("gestureType", a.gestureType.name)
            if (a.volumeStreamType != null) aObj.put("volumeStreamType", a.volumeStreamType.name)
            if (a.volumePercent != null) aObj.put("volumePercent", a.volumePercent)
            if (a.vibrationDurationMs != null) aObj.put("vibrationDurationMs", a.vibrationDurationMs)
            if (a.soundPlayType != null) aObj.put("soundPlayType", a.soundPlayType.name)
            if (a.alarmSubType != null) aObj.put("alarmSubType", a.alarmSubType.name)
            if (a.alarmHour != null) aObj.put("alarmHour", a.alarmHour)
            if (a.alarmMinute != null) aObj.put("alarmMinute", a.alarmMinute)
            if (a.alarmTimerSeconds != null) aObj.put("alarmTimerSeconds", a.alarmTimerSeconds)
            if (a.alarmMessage != null) aObj.put("alarmMessage", a.alarmMessage)
            if (a.toastMessage != null) aObj.put("toastMessage", a.toastMessage)
            actArray.put(aObj)
        }
        root.put("actions", actArray)

        root.put("requiredPermissions", JSONArray(proposal.requiredPermissions))
        root.put("missingInformation", JSONArray(proposal.missingInformation))
        root.put("warnings", JSONArray(proposal.warnings))
        return root
    }

    fun parseGeminiResponse(responseJsonStr: String): AutomationProposal {
        try {
            val root = JSONObject(responseJsonStr)
            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                throw GeminiServiceException.InvalidResponseException("Gemini returned empty candidate list.")
            }

            val firstCandidate = candidates.getJSONObject(0)
            val content = firstCandidate.getJSONObject("content")
            val parts = content.getJSONArray("parts")
            val text = parts.getJSONObject(0).getString("text")

            val json = JSONObject(text.trim())
            return parseProposalJson(json)
        } catch (e: Exception) {
            if (e is GeminiServiceException) throw e
            throw GeminiServiceException.InvalidResponseException("Failed to parse Gemini proposal JSON: ${e.message}", e)
        }
    }

    fun parseProposalJson(json: JSONObject): AutomationProposal {
        val suggestedName = json.optString("suggestedName", "My Automation")
        val explanation = json.optString("explanation", "Runs your configured automation.")

        // 1. Trigger
        val triggerObj = json.optJSONObject("trigger") ?: JSONObject()
        val typeStr = triggerObj.optString("type", "GEOFENCE")
        val triggerType = try {
            TriggerType.valueOf(typeStr.uppercase(Locale.US))
        } catch (e: Exception) {
            TriggerType.GEOFENCE
        }

        val transition = try {
            GeofenceTransitionType.valueOf(triggerObj.optString("transition", "ENTER").uppercase(Locale.US))
        } catch (e: Exception) {
            GeofenceTransitionType.ENTER
        }

        val locationName = triggerObj.optString("locationName").ifEmpty { null }
        val latitude = if (triggerObj.has("latitude") && !triggerObj.isNull("latitude")) triggerObj.optDouble("latitude") else null
        val longitude = if (triggerObj.has("longitude") && !triggerObj.isNull("longitude")) triggerObj.optDouble("longitude") else null
        val radiusMeters = triggerObj.optDouble("radiusMeters", 250.0).toFloat()

        val hour = if (triggerObj.has("hour") && !triggerObj.isNull("hour")) triggerObj.optInt("hour") else null
        val minute = if (triggerObj.has("minute") && !triggerObj.isNull("minute")) triggerObj.optInt("minute") else null

        val daysOfWeek = mutableSetOf<Int>()
        val daysArray = triggerObj.optJSONArray("daysOfWeek")
        if (daysArray != null) {
            for (i in 0 until daysArray.length()) {
                daysOfWeek.add(daysArray.getInt(i))
            }
        }

        val wifiSsid = triggerObj.optString("wifiSsid").ifEmpty { null }
        val wifiConnected = triggerObj.optBoolean("wifiConnected", true)
        val btName = triggerObj.optString("bluetoothName").ifEmpty { null }
        val btConnected = triggerObj.optBoolean("bluetoothConnected", true)
        val bCharging = if (triggerObj.has("batteryCharging") && !triggerObj.isNull("batteryCharging")) triggerObj.optBoolean("batteryCharging") else null
        val bPercent = if (triggerObj.has("batteryPercent") && !triggerObj.isNull("batteryPercent")) triggerObj.optInt("batteryPercent") else null

        val deviceState = if (triggerObj.has("deviceState")) {
            try {
                DeviceStateType.valueOf(triggerObj.optString("deviceState").uppercase(Locale.US))
            } catch (e: Exception) {
                null
            }
        } else null

        val notifPackage = triggerObj.optString("notificationPackage").ifEmpty { null }
        val notifTitleKw = triggerObj.optString("notificationTitleKeyword").ifEmpty { null }
        val notifTextKw = triggerObj.optString("notificationTextKeyword").ifEmpty { null }

        val triggerProposal = TriggerProposal(
            type = triggerType,
            transition = transition,
            locationName = locationName,
            latitude = latitude,
            longitude = longitude,
            radiusMeters = radiusMeters,
            hour = hour,
            minute = minute,
            daysOfWeek = daysOfWeek,
            wifiSsid = wifiSsid,
            wifiConnected = wifiConnected,
            bluetoothName = btName,
            bluetoothConnected = btConnected,
            batteryCharging = bCharging,
            batteryPercent = bPercent,
            deviceState = deviceState,
            notificationPackage = notifPackage,
            notificationTitleKeyword = notifTitleKw,
            notificationTextKeyword = notifTextKw
        )

        // 2. Conditions
        val conditions = mutableListOf<ConditionProposal>()
        val condArray = json.optJSONArray("conditions")
        if (condArray != null) {
            for (i in 0 until condArray.length()) {
                val cObj = condArray.getJSONObject(i)
                val cType = cObj.optString("type", "").uppercase(Locale.US)
                val cDays = mutableSetOf<Int>()
                val cDaysArr = cObj.optJSONArray("allowedDays")
                if (cDaysArr != null) {
                    for (j in 0 until cDaysArr.length()) {
                        cDays.add(cDaysArr.getInt(j))
                    }
                }
                val sHour = if (cObj.has("startHour") && !cObj.isNull("startHour")) cObj.optInt("startHour") else null
                val sMin = if (cObj.has("startMinute") && !cObj.isNull("startMinute")) cObj.optInt("startMinute") else null
                val eHour = if (cObj.has("endHour") && !cObj.isNull("endHour")) cObj.optInt("endHour") else null
                val eMin = if (cObj.has("endMinute") && !cObj.isNull("endMinute")) cObj.optInt("endMinute") else null
                val reqCharging = if (cObj.has("requireCharging") && !cObj.isNull("requireCharging")) cObj.optBoolean("requireCharging") else null
                val reqWifi = if (cObj.has("requireWifiConnected") && !cObj.isNull("requireWifiConnected")) cObj.optBoolean("requireWifiConnected") else null
                val wSsid = cObj.optString("wifiSsid").ifEmpty { null }
                val minBat = if (cObj.has("minBatteryPercent") && !cObj.isNull("minBatteryPercent")) cObj.optInt("minBatteryPercent") else null
                val maxBat = if (cObj.has("maxBatteryPercent") && !cObj.isNull("maxBatteryPercent")) cObj.optInt("maxBatteryPercent") else null
                val reqScreenOn = if (cObj.has("requireScreenOn") && !cObj.isNull("requireScreenOn")) cObj.optBoolean("requireScreenOn") else null
                val reqInsideLoc = if (cObj.has("requireInsideLocation") && !cObj.isNull("requireInsideLocation")) cObj.optBoolean("requireInsideLocation") else null

                conditions.add(
                    ConditionProposal(
                        type = cType,
                        allowedDays = cDays,
                        startHour = sHour,
                        startMinute = sMin,
                        endHour = eHour,
                        endMinute = eMin,
                        requireCharging = reqCharging,
                        requireWifiConnected = reqWifi,
                        wifiSsid = wSsid,
                        minBatteryPercent = minBat,
                        maxBatteryPercent = maxBat,
                        requireScreenOn = reqScreenOn,
                        requireInsideLocation = reqInsideLoc
                    )
                )
            }
        }

        // 3. Actions
        val actions = mutableListOf<ActionProposal>()
        val actArray = json.optJSONArray("actions")
        if (actArray != null) {
            for (i in 0 until actArray.length()) {
                val aObj = actArray.getJSONObject(i)
                val aType = aObj.optString("type", "").uppercase(Locale.US)
                val soundMode = if (aObj.has("soundMode")) {
                    try {
                        SoundMode.valueOf(aObj.optString("soundMode").uppercase(Locale.US))
                    } catch (e: Exception) {
                        null
                    }
                } else null

                val notifTitle = aObj.optString("notificationTitle").ifEmpty { null }
                val notifMsg = aObj.optString("notificationMessage").ifEmpty { null }
                val btnLabel = aObj.optString("buttonLabel").ifEmpty { null }
                val btnActionType = try {
                    NotificationButtonType.valueOf(aObj.optString("buttonActionType", "DIAL").uppercase(Locale.US))
                } catch (e: Exception) {
                    NotificationButtonType.DIAL
                }
                val contactName = aObj.optString("contactName").ifEmpty { null }
                val phone = aObj.optString("phoneNumber").ifEmpty { null }
                val delaySec = if (aObj.has("delaySeconds") && !aObj.isNull("delaySeconds")) aObj.optInt("delaySeconds") else null

                val callSubType = if (aObj.has("callSubType")) {
                    try { CallSubType.valueOf(aObj.optString("callSubType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val smsSubType = if (aObj.has("smsSubType")) {
                    try { SmsSubType.valueOf(aObj.optString("smsSubType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val msgText = aObj.optString("messageText").ifEmpty { null }
                val messageAppType = if (aObj.has("messageAppType")) {
                    try { MessageAppType.valueOf(aObj.optString("messageAppType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val targetPackage = aObj.optString("targetPackage").ifEmpty { null }
                val url = aObj.optString("url").ifEmpty { null }
                val settingsScreen = aObj.optString("settingsScreen").ifEmpty { null }
                val globalActionType = if (aObj.has("globalActionType")) {
                    try { GlobalActionType.valueOf(aObj.optString("globalActionType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val gestureType = if (aObj.has("gestureType")) {
                    try { GestureType.valueOf(aObj.optString("gestureType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val gestureStartX = if (aObj.has("gestureStartX")) aObj.optDouble("gestureStartX").toFloat() else null
                val gestureStartY = if (aObj.has("gestureStartY")) aObj.optDouble("gestureStartY").toFloat() else null
                val gestureEndX = if (aObj.has("gestureEndX")) aObj.optDouble("gestureEndX").toFloat() else null
                val gestureEndY = if (aObj.has("gestureEndY")) aObj.optDouble("gestureEndY").toFloat() else null
                val volumeStreamType = if (aObj.has("volumeStreamType")) {
                    try { VolumeStreamType.valueOf(aObj.optString("volumeStreamType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val volumePercent = if (aObj.has("volumePercent")) aObj.optInt("volumePercent") else null
                val vibrationDurationMs = if (aObj.has("vibrationDurationMs")) aObj.optLong("vibrationDurationMs") else null
                val soundPlayType = if (aObj.has("soundPlayType")) {
                    try { SoundPlayType.valueOf(aObj.optString("soundPlayType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val alarmSubType = if (aObj.has("alarmSubType")) {
                    try { AlarmClockSubType.valueOf(aObj.optString("alarmSubType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val alarmHour = if (aObj.has("alarmHour")) aObj.optInt("alarmHour") else null
                val alarmMinute = if (aObj.has("alarmMinute")) aObj.optInt("alarmMinute") else null
                val alarmTimerSeconds = if (aObj.has("alarmTimerSeconds")) aObj.optInt("alarmTimerSeconds") else null
                val alarmMessage = aObj.optString("alarmMessage").ifEmpty { null }
                val locationActionType = if (aObj.has("locationActionType")) {
                    try { LocationActionType.valueOf(aObj.optString("locationActionType").uppercase(Locale.US)) } catch (e: Exception) { null }
                } else null
                val toastMessage = aObj.optString("toastMessage").ifEmpty { null }

                actions.add(
                    ActionProposal(
                        type = aType,
                        soundMode = soundMode,
                        notificationTitle = notifTitle,
                        notificationMessage = notifMsg,
                        buttonLabel = btnLabel,
                        buttonActionType = btnActionType,
                        contactName = contactName,
                        phoneNumber = phone,
                        delaySeconds = delaySec,
                        callSubType = callSubType,
                        smsSubType = smsSubType,
                        messageText = msgText,
                        messageAppType = messageAppType,
                        targetPackage = targetPackage,
                        url = url,
                        settingsScreen = settingsScreen,
                        globalActionType = globalActionType,
                        gestureType = gestureType,
                        gestureStartX = gestureStartX,
                        gestureStartY = gestureStartY,
                        gestureEndX = gestureEndX,
                        gestureEndY = gestureEndY,
                        volumeStreamType = volumeStreamType,
                        volumePercent = volumePercent,
                        vibrationDurationMs = vibrationDurationMs,
                        soundPlayType = soundPlayType,
                        alarmSubType = alarmSubType,
                        alarmHour = alarmHour,
                        alarmMinute = alarmMinute,
                        alarmTimerSeconds = alarmTimerSeconds,
                        alarmMessage = alarmMessage,
                        locationActionType = locationActionType,
                        toastMessage = toastMessage
                    )
                )
            }
        }

        // 4. Missing Information, Permissions, Warnings
        val missingInfo = mutableListOf<String>()
        val missArray = json.optJSONArray("missingInformation")
        if (missArray != null) {
            for (i in 0 until missArray.length()) {
                missingInfo.add(missArray.getString(i))
            }
        }

        // Auto-detect missing location or contact if not explicitly declared by model
        if (triggerProposal.type == TriggerType.GEOFENCE && (triggerProposal.latitude == null || triggerProposal.longitude == null)) {
            if (!missingInfo.contains("LOCATION_COORDINATES")) {
                missingInfo.add("LOCATION_COORDINATES")
            }
        }
        val hasUnresolvedPhoneAction = actions.any {
            (it.buttonLabel != null && it.phoneNumber.isNullOrBlank()) ||
            (it.type == "CALL" && it.phoneNumber.isNullOrBlank()) ||
            (it.type == "SMS" && it.phoneNumber.isNullOrBlank())
        }
        if (hasUnresolvedPhoneAction) {
            if (!missingInfo.contains("CONTACT_PHONE_NUMBER")) {
                missingInfo.add("CONTACT_PHONE_NUMBER")
            }
        }

        val requiredPermissions = mutableListOf<String>()
        val permArray = json.optJSONArray("requiredPermissions")
        if (permArray != null) {
            for (i in 0 until permArray.length()) {
                requiredPermissions.add(permArray.getString(i))
            }
        }

        val warnings = mutableListOf<String>()
        val warnArray = json.optJSONArray("warnings")
        if (warnArray != null) {
            for (i in 0 until warnArray.length()) {
                warnings.add(warnArray.getString(i))
            }
        }

        return AutomationProposal(
            suggestedName = suggestedName,
            explanation = explanation,
            trigger = triggerProposal,
            conditions = conditions,
            actions = actions,
            requiredPermissions = requiredPermissions,
            missingInformation = missingInfo,
            warnings = warnings
        )
    }

    private fun extractErrorMessage(responseBody: String): String? {
        return try {
            val json = JSONObject(responseBody)
            val error = json.optJSONObject("error")
            error?.optString("message")
        } catch (e: Exception) {
            null
        }
    }
}
