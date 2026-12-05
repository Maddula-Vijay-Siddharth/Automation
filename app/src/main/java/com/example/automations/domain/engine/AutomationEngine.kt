package com.example.automations.domain.engine

import android.content.Context
import android.util.Log
import com.example.automations.data.repository.AutomationRepository
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.Automation
import com.example.automations.domain.model.AutomationStatus
import com.example.automations.domain.model.DeviceStateEventPayload
import com.example.automations.domain.model.ExecutionContext
import com.example.automations.domain.model.GeofenceEventPayload
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GeofenceTrigger
import com.example.automations.domain.model.SystemStateProvider
import com.example.automations.domain.model.TimeEventPayload
import com.example.automations.domain.model.TriggerEvent
import com.example.automations.domain.model.TriggerType
import com.example.automations.domain.model.WifiEventPayload
import com.example.automations.domain.model.WifiTrigger
import com.example.automations.domain.model.BluetoothEventPayload
import com.example.automations.domain.model.BluetoothTrigger
import com.example.automations.service.system.SystemStateProviderImpl
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

data class ExecutionReport(
    val automationId: String,
    val automationName: String,
    val triggerType: String,
    val actionSummary: String,
    val isSuccess: Boolean,
    val errorMessage: String?,
    val timestamp: Long = System.currentTimeMillis()
)

interface AutomationEngineRepository {
    suspend fun getAutomationById(id: String): Automation?
    suspend fun getAllEnabledAutomations(): List<Automation> = emptyList()
    suspend fun updateExecutionStatus(id: String, status: AutomationStatus, errorMessage: String?)
    suspend fun recordHistory(
        automationId: String,
        automationName: String,
        triggerType: String,
        actionExecuted: String,
        isSuccess: Boolean,
        errorMessage: String?,
        geofenceRequestId: String? = null,
        configuredTrigger: String? = null,
        eventStatus: String = "EXECUTED",
        rejectionReason: String? = null,
        locationAccuracyMeters: Float? = null
    )
}

interface AutomationEngine {
    suspend fun handleTrigger(event: TriggerEvent): List<ExecutionReport>
    suspend fun runNow(automationId: String): ExecutionReport
    fun resetAutomationState(automationId: String) {}
    fun resetAllStates() {}

    companion object {
        @Volatile
        private var INSTANCE: AutomationEngine? = null

        fun getInstance(context: Context): AutomationEngine {
            return INSTANCE ?: synchronized(this) {
                val repo = AutomationRepository.getInstance(context)
                val stateProvider = SystemStateProviderImpl(context)
                INSTANCE ?: AutomationEngineImpl(repo, systemStateProvider = stateProvider).also { INSTANCE = it }
            }
        }
    }
}

class AutomationEngineImpl(
    private val repository: AutomationEngineRepository,
    private val systemStateProvider: SystemStateProvider? = null,
    private val timeProvider: () -> Long = { System.currentTimeMillis() }
) : AutomationEngine {

    private val executionMutex = Mutex()

    // Deduplication tracking: key is "${automationId}_${transition}" -> timestamp
    private val recentEventTimestamps = ConcurrentHashMap<String, Long>()

    // Last known transition state per automation: automationId -> GeofenceTransitionType
    private val lastTransitionStates = ConcurrentHashMap<String, GeofenceTransitionType>()

    override fun resetAutomationState(automationId: String) {
        lastTransitionStates.remove(automationId)
        recentEventTimestamps.keys.filter { it.startsWith("${automationId}_") }.forEach {
            recentEventTimestamps.remove(it)
        }
        Log.i(TAG, "[GeofenceTransition] State reset for automation: $automationId")
    }

    override fun resetAllStates() {
        lastTransitionStates.clear()
        recentEventTimestamps.clear()
        Log.i(TAG, "[GeofenceTransition] All geofence automation states reset")
    }

    companion object {
        private const val TAG = "AutomationEngine"
        private const val DEDUPE_WINDOW_MS = 30_000L // 30 seconds duplicate suppression
        private const val MAX_STALENESS_MS = 10 * 60 * 1000L // 10 minutes

        /**
         * Calculates the great-circle distance between two points in meters using the Haversine formula.
         * Pure Kotlin implementation that runs identically on Android and plain JVM unit tests.
         */
        fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val earthRadius = 6371000.0 // meters
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                    Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                    Math.sin(dLon / 2) * Math.sin(dLon / 2)
            val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
            return (earthRadius * c).toFloat()
        }
    }

    override suspend fun handleTrigger(event: TriggerEvent): List<ExecutionReport> = executionMutex.withLock {
        val reports = mutableListOf<ExecutionReport>()

        if (event.type == TriggerType.GEOFENCE) {
            val payload = event.payload as? GeofenceEventPayload
            val id = payload?.automationId
            if (id == null) {
                Log.w(TAG, "[GeofenceTransition] Geofence trigger missing automationId")
                return@withLock emptyList()
            }

            Log.i(
                TAG,
                "[GeofenceTransition] Handling geofence event: requestId='$id', transition=${payload.transition.name}, " +
                        "location=(lat=${payload.locationLatitude}, lng=${payload.locationLongitude}, acc=${payload.locationAccuracy?.let { "±${it}m" } ?: "unknown"}, time=${payload.locationTimestamp})"
            )

            val automation = repository.getAutomationById(id)
            if (automation != null) {
                // Direct targeting of specific automation by ID (e.g., legacy or test trigger)
                Log.i(
                    TAG,
                    "[GeofenceTransition] Direct automation target matched: '${automation.name}' ($id), " +
                            "configured=${(automation.trigger as? GeofenceTrigger)?.transitionType?.name}, received=${payload.transition.name}"
                )
                try {
                    val report = processAutomation(automation, event, isManualRun = false)
                    if (report != null) {
                        reports.add(report)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "[GeofenceTransition] Unexpected error executing automation '${automation.name}' (${automation.id})", e)
                    repository.recordHistory(
                        automationId = automation.id,
                        automationName = automation.name,
                        triggerType = payload.transition.name,
                        actionExecuted = "ERROR",
                        isSuccess = false,
                        errorMessage = e.message ?: "Unexpected error",
                        geofenceRequestId = id,
                        configuredTrigger = (automation.trigger as? GeofenceTrigger)?.transitionType?.name,
                        eventStatus = "ERROR",
                        rejectionReason = e.message,
                        locationAccuracyMeters = payload.locationAccuracy
                    )
                }
            } else {
                // Shared geofence or regionKey support:
                // Evaluates all enabled automations associated with this physical region.
                val enabledAutomations = repository.getAllEnabledAutomations()
                val candidateAutomations = enabledAutomations.filter { auto ->
                    val geo = auto.trigger as? GeofenceTrigger ?: return@filter false
                    val regionKey = com.example.automations.service.geofence.GeofenceManager.getRegionKey(
                        geo.latitude, geo.longitude, geo.radiusMeters
                    )
                    val isRegionKeyMatch = (regionKey == id)
                    val isProximityMatch = if (payload.locationLatitude != null && payload.locationLongitude != null) {
                        val dist = calculateDistanceMeters(
                            payload.locationLatitude, payload.locationLongitude,
                            geo.latitude, geo.longitude
                        )
                        dist <= (geo.radiusMeters + (payload.locationAccuracy ?: 0f) + 50f)
                    } else {
                        false
                    }
                    isRegionKeyMatch || isProximityMatch
                }

                if (candidateAutomations.isEmpty()) {
                    Log.w(TAG, "[GeofenceTransition] Received geofence event for unknown or deleted automation/region: $id")
                    repository.recordHistory(
                        automationId = id,
                        automationName = "Unknown Automation",
                        triggerType = payload.transition.name,
                        actionExecuted = "NONE",
                        isSuccess = false,
                        errorMessage = "Automation not found or was deleted",
                        geofenceRequestId = id,
                        configuredTrigger = null,
                        eventStatus = "REJECTED",
                        rejectionReason = "Automation with ID '$id' does not exist in database or match any active region",
                        locationAccuracyMeters = payload.locationAccuracy
                    )
                } else {
                    Log.i(
                        TAG,
                        "[GeofenceTransition] Region '$id' matched ${candidateAutomations.size} candidate automations: " +
                                candidateAutomations.joinToString { "${it.name} (${it.id}, configured=${(it.trigger as? GeofenceTrigger)?.transitionType?.name})" }
                    )

                    val (matchingAutomations, nonMatchingAutomations) = candidateAutomations.partition { auto ->
                        auto.trigger.matches(event)
                    }

                    // For non-matching automations sharing this physical region (e.g. an ENTER automation on EXIT):
                    // Update transition state and prime opposite deduplication so that subsequent matching events trigger reliably,
                    // without writing spurious REJECTED records to user history.
                    for (nonMatching in nonMatchingAutomations) {
                        lastTransitionStates[nonMatching.id] = payload.transition
                        val oppositeTransition = if (payload.transition == GeofenceTransitionType.ENTER) {
                            GeofenceTransitionType.EXIT
                        } else {
                            GeofenceTransitionType.ENTER
                        }
                        recentEventTimestamps.remove("${nonMatching.id}_${oppositeTransition.name}")

                        val configuredStr = (nonMatching.trigger as? GeofenceTrigger)?.transitionType?.name ?: nonMatching.trigger.type.name
                        Log.i(
                            TAG,
                            "[GeofenceTransition] Region '$id': Skipped non-matching automation '${nonMatching.name}' (${nonMatching.id}) " +
                                    "- configured for $configuredStr, received ${payload.transition.name}. State updated to ${payload.transition.name}."
                        )
                    }

                    // Execute matching automations
                    for (matchingAuto in matchingAutomations) {
                        try {
                            val report = processAutomation(matchingAuto, event, isManualRun = false)
                            if (report != null) {
                                reports.add(report)
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "[GeofenceTransition] Unexpected error executing automation '${matchingAuto.name}' (${matchingAuto.id})", e)
                            repository.recordHistory(
                                automationId = matchingAuto.id,
                                automationName = matchingAuto.name,
                                triggerType = payload.transition.name,
                                actionExecuted = "ERROR",
                                isSuccess = false,
                                errorMessage = e.message ?: "Unexpected error",
                                geofenceRequestId = id,
                                configuredTrigger = (matchingAuto.trigger as? GeofenceTrigger)?.transitionType?.name,
                                eventStatus = "ERROR",
                                rejectionReason = e.message,
                                locationAccuracyMeters = payload.locationAccuracy
                            )
                        }
                    }
                }
            }
        } else if (event.type == TriggerType.TIME) {
            val payload = event.payload as? TimeEventPayload
            if (payload?.automationId != null) {
                val automation = repository.getAutomationById(payload.automationId)
                if (automation != null) {
                    try {
                        val report = processAutomation(automation, event, isManualRun = false)
                        if (report != null) reports.add(report)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error executing time automation '${automation.name}'", e)
                    }
                }
            } else {
                val enabledAutomations = repository.getAllEnabledAutomations()
                for (auto in enabledAutomations) {
                    if (auto.trigger.type == TriggerType.TIME && auto.trigger.matches(event)) {
                        try {
                            val report = processAutomation(auto, event, isManualRun = false)
                            if (report != null) reports.add(report)
                        } catch (e: Exception) {
                            Log.e(TAG, "Error executing time automation '${auto.name}'", e)
                        }
                    }
                }
            }
        } else {
            // Broadcasters: WIFI, BLUETOOTH, BATTERY, DEVICE_STATE, APP
            if (event.type == TriggerType.WIFI) {
                val wifiPayload = event.payload as? WifiEventPayload
                Log.i(TAG, "[WifiEvent] Handling Wi-Fi event: isConnected=${wifiPayload?.isConnected}, ssid='${wifiPayload?.ssid}'")
            }
            val enabledAutomations = repository.getAllEnabledAutomations()
            for (auto in enabledAutomations) {
                if (auto.trigger.type == event.type && auto.trigger.matches(event)) {
                    if (event.type == TriggerType.WIFI) {
                        Log.i(TAG, "[WifiEvent] Automation '${auto.name}' (${auto.id}) MATCHED Wi-Fi event")
                    }
                    try {
                        val report = processAutomation(auto, event, isManualRun = false)
                        if (report != null) reports.add(report)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error executing automation '${auto.name}' for event ${event.type}", e)
                    }
                } else if (event.type == TriggerType.WIFI && auto.trigger.type == TriggerType.WIFI) {
                    val wifiTrigger = auto.trigger as? WifiTrigger
                    val wifiPayload = event.payload as? WifiEventPayload
                    Log.d(TAG, "[WifiEvent] Automation '${auto.name}' did not match: configured(ssid='${wifiTrigger?.networkSsid}', isConnected=${wifiTrigger?.isConnected}) vs event(ssid='${wifiPayload?.ssid}', isConnected=${wifiPayload?.isConnected})")
                    if (wifiPayload != null && wifiTrigger != null && wifiTrigger.isConnected != wifiPayload.isConnected) {
                        val priorState = if (wifiTrigger.isConnected) "WIFI_CONNECTED" else "WIFI_DISCONNECTED"
                        recentEventTimestamps.remove("${auto.id}_$priorState")
                    }
                } else if (event.type == TriggerType.BLUETOOTH && auto.trigger.type == TriggerType.BLUETOOTH) {
                    val btTrigger = auto.trigger as? BluetoothTrigger
                    val btPayload = event.payload as? BluetoothEventPayload
                    if (btPayload != null && btTrigger != null && btTrigger.isConnected != btPayload.isConnected) {
                        val priorState = if (btTrigger.isConnected) "BLUETOOTH_CONNECTED" else "BLUETOOTH_DISCONNECTED"
                        recentEventTimestamps.remove("${auto.id}_$priorState")
                    }
                }
            }
        }

        reports
    }

    override suspend fun runNow(automationId: String): ExecutionReport = executionMutex.withLock {
        val automation = repository.getAutomationById(automationId)
            ?: return@withLock ExecutionReport(
                automationId = automationId,
                automationName = "Unknown",
                triggerType = "RUN_NOW",
                actionSummary = "None",
                isSuccess = false,
                errorMessage = "Automation not found"
            )

        val manualEvent = TriggerEvent(
            type = TriggerType.APP,
            payload = "Run Now Triggered"
        )

        processAutomation(automation, manualEvent, isManualRun = true)
            ?: ExecutionReport(
                automationId = automationId,
                automationName = automation.name,
                triggerType = "RUN_NOW",
                actionSummary = "None",
                isSuccess = false,
                errorMessage = "Execution failed"
            )
    }

    private suspend fun processAutomation(
        automation: Automation,
        event: TriggerEvent,
        isManualRun: Boolean
    ): ExecutionReport? {
        val now = timeProvider()
        val payload = event.payload as? GeofenceEventPayload
        val wifiPayload = event.payload as? WifiEventPayload
        val btPayload = event.payload as? BluetoothEventPayload
        val transitionName = when {
            payload != null -> payload.transition.name
            event.type == TriggerType.TIME -> "TIME"
            event.type == TriggerType.WIFI -> if (wifiPayload?.isConnected == true) "WIFI_CONNECTED" else "WIFI_DISCONNECTED"
            event.type == TriggerType.BLUETOOTH -> if (btPayload?.isConnected == true) "BLUETOOTH_CONNECTED" else "BLUETOOTH_DISCONNECTED"
            event.type == TriggerType.BATTERY -> "BATTERY"
            event.type == TriggerType.DEVICE_STATE -> (event.payload as? DeviceStateEventPayload)?.state?.name ?: "DEVICE_STATE"
            event.type == TriggerType.NOTIFICATION -> "NOTIFICATION"
            else -> event.type.name
        }
        val configuredTriggerStr = (automation.trigger as? GeofenceTrigger)?.transitionType?.name ?: automation.trigger.type.name

        // 1. Check if automation is enabled
        if (!automation.isEnabled && !isManualRun) {
            Log.i(TAG, "Automation '${automation.name}' is disabled. Rejecting trigger.")
            repository.recordHistory(
                automationId = automation.id,
                automationName = automation.name,
                triggerType = transitionName,
                actionExecuted = "NONE",
                isSuccess = false,
                errorMessage = null,
                geofenceRequestId = automation.id,
                configuredTrigger = configuredTriggerStr,
                eventStatus = "REJECTED",
                rejectionReason = "Automation is disabled",
                locationAccuracyMeters = payload?.locationAccuracy
            )
            return null
        }

        // 2. Trigger matching check (e.g. ENTER vs EXIT, Time match, etc.)
        if (!isManualRun) {
            val matches = automation.trigger.matches(event)
            if (!matches) {
                Log.i(TAG, "[GeofenceTransition] Trigger did not match event for '${automation.name}': configured $configuredTriggerStr but received $transitionName")
                if (payload != null) {
                    lastTransitionStates[automation.id] = payload.transition
                    val oppositeTransition = if (payload.transition == GeofenceTransitionType.ENTER) {
                        GeofenceTransitionType.EXIT
                    } else {
                        GeofenceTransitionType.ENTER
                    }
                    recentEventTimestamps.remove("${automation.id}_${oppositeTransition.name}")
                }
                if (wifiPayload != null) {
                    val oppositeTransition = if (wifiPayload.isConnected) "WIFI_DISCONNECTED" else "WIFI_CONNECTED"
                    recentEventTimestamps.remove("${automation.id}_$oppositeTransition")
                }
                if (btPayload != null) {
                    val oppositeTransition = if (btPayload.isConnected) "BLUETOOTH_DISCONNECTED" else "BLUETOOTH_CONNECTED"
                    recentEventTimestamps.remove("${automation.id}_$oppositeTransition")
                }
                repository.recordHistory(
                    automationId = automation.id,
                    automationName = automation.name,
                    triggerType = transitionName,
                    actionExecuted = "NONE",
                    isSuccess = false,
                    errorMessage = null,
                    geofenceRequestId = payload?.automationId ?: automation.id,
                    configuredTrigger = configuredTriggerStr,
                    eventStatus = "REJECTED",
                    rejectionReason = "Trigger mismatch: configured for $configuredTriggerStr but received $transitionName",
                    locationAccuracyMeters = payload?.locationAccuracy
                )
                return null
            }
        }

        // 3. Duplicate event suppression
        if (!isManualRun) {
            val dedupeKey = "${automation.id}_$transitionName"
            val lastSeen = recentEventTimestamps[dedupeKey]
            if (lastSeen != null && (now - lastSeen) < DEDUPE_WINDOW_MS) {
                val diffSecs = (now - lastSeen) / 1000
                Log.i(TAG, "[GeofenceTransition] Duplicate $transitionName event for '${automation.name}' received ${diffSecs}s after prior event. Suppressing.")
                repository.recordHistory(
                    automationId = automation.id,
                    automationName = automation.name,
                    triggerType = transitionName,
                    actionExecuted = "NONE",
                    isSuccess = false,
                    errorMessage = null,
                    geofenceRequestId = payload?.automationId ?: automation.id,
                    configuredTrigger = configuredTriggerStr,
                    eventStatus = "SUPPRESSED",
                    rejectionReason = "Duplicate event suppressed (received ${diffSecs}s after previous event)",
                    locationAccuracyMeters = payload?.locationAccuracy
                )
                return null
            }

            // 4. State transition check: Prevent duplicate ENTER without prior EXIT for geofences
            if (payload != null) {
                val lastState = lastTransitionStates[automation.id]
                if (payload.transition == GeofenceTransitionType.ENTER && lastState == GeofenceTransitionType.ENTER) {
                    Log.i(TAG, "[GeofenceTransition] Duplicate ENTER transition for '${automation.name}': already in ENTER state without prior EXIT. Suppressing.")
                    repository.recordHistory(
                        automationId = automation.id,
                        automationName = automation.name,
                        triggerType = transitionName,
                        actionExecuted = "NONE",
                        isSuccess = false,
                        errorMessage = null,
                        geofenceRequestId = payload.automationId,
                        configuredTrigger = configuredTriggerStr,
                        eventStatus = "SUPPRESSED",
                        rejectionReason = "Duplicate transition: device is already inside region without prior EXIT",
                        locationAccuracyMeters = payload.locationAccuracy
                    )
                    return null
                }
            }
        }

        // 5. Cooldown check: verify that automation is not within cooldown window
        if (!isManualRun && automation.isInCooldown(now)) {
            val remainingSecs = automation.remainingCooldownSeconds(now)
            Log.i(TAG, "[GeofenceTransition] Cooldown active for '${automation.name}'. $remainingSecs seconds remaining. Suppressing.")
            repository.recordHistory(
                automationId = automation.id,
                automationName = automation.name,
                triggerType = transitionName,
                actionExecuted = "NONE",
                isSuccess = false,
                errorMessage = null,
                geofenceRequestId = payload?.automationId ?: automation.id,
                configuredTrigger = configuredTriggerStr,
                eventStatus = "SUPPRESSED",
                rejectionReason = "Cooldown active ($remainingSecs seconds remaining)",
                locationAccuracyMeters = payload?.locationAccuracy
            )
            return null
        }

        // 6. Location metadata verification (drift, accuracy, staleness)
        if (!isManualRun && payload != null && payload.locationLatitude != null && payload.locationLongitude != null) {
            val geoTrigger = automation.trigger as? GeofenceTrigger
            if (geoTrigger != null) {
                // A. Check staleness
                if (payload.locationTimestamp != null) {
                    val ageMs = now - payload.locationTimestamp
                    if (ageMs > MAX_STALENESS_MS) {
                        Log.w(TAG, "Location fix for '${automation.name}' is stale (${ageMs / 1000}s old). Rejecting.")
                        repository.recordHistory(
                            automationId = automation.id,
                            automationName = automation.name,
                            triggerType = transitionName,
                            actionExecuted = "NONE",
                            isSuccess = false,
                            errorMessage = null,
                            geofenceRequestId = automation.id,
                            configuredTrigger = configuredTriggerStr,
                            eventStatus = "REJECTED",
                            rejectionReason = "Location fix is stale (${ageMs / 1000}s old)",
                            locationAccuracyMeters = payload.locationAccuracy
                        )
                        return null
                    }
                }

                // B. Check accuracy uncertainty
                val acc = payload.locationAccuracy
                if (acc != null) {
                    val maxAllowableAccuracy = maxOf(200f, geoTrigger.radiusMeters * 1.5f)
                    if (acc > maxAllowableAccuracy) {
                        Log.w(TAG, "Location accuracy ±${acc.toInt()}m for '${automation.name}' exceeds threshold ±${maxAllowableAccuracy.toInt()}m. Rejecting.")
                        repository.recordHistory(
                            automationId = automation.id,
                            automationName = automation.name,
                            triggerType = transitionName,
                            actionExecuted = "NONE",
                            isSuccess = false,
                            errorMessage = null,
                            geofenceRequestId = automation.id,
                            configuredTrigger = configuredTriggerStr,
                            eventStatus = "REJECTED",
                            rejectionReason = "Location accuracy ±${acc.toInt()}m too uncertain (threshold: ±${maxAllowableAccuracy.toInt()}m)",
                            locationAccuracyMeters = acc
                        )
                        return null
                    }
                }

                // C. Distance sanity check for ENTER
                val dist = calculateDistanceMeters(
                    payload.locationLatitude, payload.locationLongitude,
                    geoTrigger.latitude, geoTrigger.longitude
                )
                val tolerance = (acc ?: 0f) + 50f
                if (payload.transition == GeofenceTransitionType.ENTER) {
                    if (dist > (geoTrigger.radiusMeters + tolerance)) {
                        Log.w(TAG, "Location distance ${dist.toInt()}m for '${automation.name}' is outside radius ${geoTrigger.radiusMeters.toInt()}m (tolerance ±${tolerance.toInt()}m). Rejecting.")
                        repository.recordHistory(
                            automationId = automation.id,
                            automationName = automation.name,
                            triggerType = transitionName,
                            actionExecuted = "NONE",
                            isSuccess = false,
                            errorMessage = null,
                            geofenceRequestId = automation.id,
                            configuredTrigger = configuredTriggerStr,
                            eventStatus = "REJECTED",
                            rejectionReason = "Reported location is ${dist.toInt()}m from center, outside radius ${geoTrigger.radiusMeters.toInt()}m",
                            locationAccuracyMeters = acc
                        )
                        return null
                    }
                }
            }
        }

        // 7. Evaluate conditions generically with strict AND logic
        val context = ExecutionContext(
            automationId = automation.id,
            triggerEvent = event,
            timestamp = now,
            systemStateProvider = systemStateProvider
        )

        val allConditionsMet = if (automation.conditions.isEmpty()) {
            true
        } else {
            automation.conditions.all { condition ->
                try {
                    condition.evaluate(context)
                } catch (e: Exception) {
                    Log.w(TAG, "Condition '${condition.id}' threw exception: ${e.message}")
                    false // Never silently treat failed / unknown conditions as satisfied
                }
            }
        }

        if (!allConditionsMet) {
            Log.i(TAG, "Conditions not met for '${automation.name}'. Rejecting.")
            repository.recordHistory(
                automationId = automation.id,
                automationName = automation.name,
                triggerType = transitionName,
                actionExecuted = "NONE",
                isSuccess = false,
                errorMessage = null,
                geofenceRequestId = automation.id,
                configuredTrigger = configuredTriggerStr,
                eventStatus = "REJECTED",
                rejectionReason = "Automation conditions were not met",
                locationAccuracyMeters = payload?.locationAccuracy
            )
            return null
        }

        // 8. Record state updates immediately to prevent concurrent races
        if (!isManualRun) {
            val dedupeKey = "${automation.id}_$transitionName"
            recentEventTimestamps[dedupeKey] = now
            if (payload != null) {
                lastTransitionStates[automation.id] = payload.transition
                val oppositeTransition = if (payload.transition == GeofenceTransitionType.ENTER) {
                    GeofenceTransitionType.EXIT
                } else {
                    GeofenceTransitionType.ENTER
                }
                recentEventTimestamps.remove("${automation.id}_${oppositeTransition.name}")
            }
            if (wifiPayload != null) {
                val oppositeTransition = if (wifiPayload.isConnected) "WIFI_DISCONNECTED" else "WIFI_CONNECTED"
                recentEventTimestamps.remove("${automation.id}_$oppositeTransition")
            }
            if (btPayload != null) {
                val oppositeTransition = if (btPayload.isConnected) "BLUETOOTH_DISCONNECTED" else "BLUETOOTH_CONNECTED"
                recentEventTimestamps.remove("${automation.id}_$oppositeTransition")
            }
        }

        // 9. Execute actions sequentially in configured order
        val actionSummaries = mutableListOf<String>()
        var overallSuccess = true
        var firstError: String? = null

        for (action in automation.actions) {
            actionSummaries.add(action.description())
            val result: ActionResult = action.execute(context)
            if (!result.isSuccess) {
                overallSuccess = false
                if (firstError == null) {
                    firstError = result.message
                }
            }
        }

        val triggerName = if (isManualRun) "RUN_NOW" else transitionName
        val actionSummary = actionSummaries.joinToString(", ")
        val finalStatus = if (overallSuccess) {
            AutomationStatus.ACTIVE
        } else if (firstError?.contains("permission", ignoreCase = true) == true ||
            firstError?.contains("Do Not Disturb", ignoreCase = true) == true
        ) {
            AutomationStatus.PERMISSION_REQUIRED
        } else {
            AutomationStatus.ERROR
        }

        Log.i(
            TAG,
            "[GeofenceTransition] Executed automation '${automation.name}' (${automation.id}): " +
                    "trigger=$triggerName, success=$overallSuccess, status=$finalStatus, error=$firstError"
        )

        // 10. Update DB status and lastTriggeredAt
        repository.updateExecutionStatus(
            id = automation.id,
            status = finalStatus,
            errorMessage = firstError
        )

        // 11. Record execution in history
        repository.recordHistory(
            automationId = automation.id,
            automationName = automation.name,
            triggerType = triggerName,
            actionExecuted = actionSummary,
            isSuccess = overallSuccess,
            errorMessage = firstError,
            geofenceRequestId = payload?.automationId ?: automation.id,
            configuredTrigger = configuredTriggerStr,
            eventStatus = if (overallSuccess) "EXECUTED" else "FAILED",
            rejectionReason = if (!overallSuccess) firstError else null,
            locationAccuracyMeters = payload?.locationAccuracy
        )

        return ExecutionReport(
            automationId = automation.id,
            automationName = automation.name,
            triggerType = triggerName,
            actionSummary = actionSummary,
            isSuccess = overallSuccess,
            errorMessage = firstError,
            timestamp = now
        )
    }
}
