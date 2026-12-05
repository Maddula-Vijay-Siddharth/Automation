package com.example.automations.data.repository

import android.content.Context
import android.util.Log
import com.example.automations.data.local.AppDatabase
import com.example.automations.data.local.entity.AutomationEntity
import com.example.automations.data.local.entity.ExecutionHistoryEntity
import com.example.automations.data.serialization.AutomationJsonSerializer
import com.example.automations.domain.engine.AutomationEngineRepository
import com.example.automations.domain.model.Action
import com.example.automations.domain.model.ActionResult
import com.example.automations.domain.model.Automation
import com.example.automations.domain.model.AutomationControlSubType
import com.example.automations.domain.model.AutomationStatus
import com.example.automations.domain.model.CallAction
import com.example.automations.domain.model.CallSubType
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GeofenceTrigger
import com.example.automations.domain.model.GestureAction
import com.example.automations.domain.model.GlobalAccessibilityAction
import com.example.automations.domain.model.NotificationTrigger
import com.example.automations.domain.model.SmsAction
import com.example.automations.domain.model.SmsSubType
import com.example.automations.domain.model.SoundMode
import com.example.automations.domain.model.SoundModeAction
import com.example.automations.domain.model.TimeTrigger
import com.example.automations.domain.model.TriggerType
import com.example.automations.service.geofence.GeofenceManager
import com.example.automations.service.geofence.GeofenceManagerInterface
import com.example.automations.service.sound.SoundActionHandler
import com.example.automations.service.time.TimeAutomationManager
import com.example.automations.service.time.TimeAutomationManagerInterface
import com.example.automations.util.PermissionHelper
import com.example.automations.service.notification.NotificationActionHandler
import com.example.automations.service.action.TelephonyActionHandler
import com.example.automations.service.action.MessagingActionHandler
import com.example.automations.service.action.AppLaunchHandler
import com.example.automations.service.action.DeviceControlHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class AutomationRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val geofenceManager: GeofenceManagerInterface,
    private val soundActionHandler: SoundActionHandler,
    private val timeAutomationManager: TimeAutomationManagerInterface = TimeAutomationManager(context),
    private val notificationActionHandler: NotificationActionHandler = NotificationActionHandler(context),
    private val telephonyActionHandler: TelephonyActionHandler = TelephonyActionHandler(context),
    private val messagingActionHandler: MessagingActionHandler = MessagingActionHandler(context),
    private val appLaunchHandler: AppLaunchHandler = AppLaunchHandler(context),
    private val deviceControlHandler: DeviceControlHandler = DeviceControlHandler(context, notificationActionHandler)
) : AutomationRepositoryContract {

    private val automationDao = database.automationDao()
    private val historyDao = database.executionHistoryDao()

    override fun getAllAutomationsFlow(): Flow<List<Automation>> {
        return automationDao.getAllAutomationsFlow().map { entities ->
            entities.map { entityToDomain(it) }
        }
    }

    override suspend fun getAutomationById(id: String): Automation? {
        val entity = automationDao.getAutomationById(id) ?: return null
        return entityToDomain(entity)
    }

    override suspend fun getAllEnabledAutomations(): List<Automation> {
        return automationDao.getEnabledAutomations().map { entityToDomain(it) }
    }

    suspend fun getAutomationEntityById(id: String): AutomationEntity? {
        return automationDao.getAutomationById(id)
    }

    override suspend fun saveFullAutomation(automation: Automation): Result<Unit> {
        val existing = automationDao.getAutomationById(automation.id)
        val now = System.currentTimeMillis()

        var calculatedStatus = if (!automation.isEnabled) {
            AutomationStatus.DISABLED
        } else {
            AutomationStatus.ACTIVE
        }

        var lastError: String? = null

        // Validate permissions for geofence triggers
        if (automation.trigger is GeofenceTrigger && automation.isEnabled) {
            if (!PermissionHelper.hasFineLocation(context)) {
                calculatedStatus = AutomationStatus.PERMISSION_REQUIRED
                lastError = "Location permission required to activate geofence."
            }
        }

        // Validate sound mode permissions if any action changes sound mode
        val soundAction = automation.actions.filterIsInstance<SoundModeAction>().firstOrNull()
        if (soundAction != null && automation.isEnabled) {
            if ((soundAction.targetMode == SoundMode.SILENT || soundAction.targetMode == SoundMode.VIBRATE) &&
                !PermissionHelper.hasNotificationPolicyAccess(context)
            ) {
                calculatedStatus = AutomationStatus.PERMISSION_REQUIRED
                lastError = "Do Not Disturb access required for ${soundAction.targetMode.name.lowercase()} mode."
            }
        }

        // Validate notification listener access for notification triggers
        if (automation.trigger is NotificationTrigger && automation.isEnabled) {
            if (!PermissionHelper.hasNotificationListenerAccess(context)) {
                calculatedStatus = AutomationStatus.PERMISSION_REQUIRED
                lastError = "Notification Access required to detect notifications from other apps."
            }
        }

        // Validate direct call permission
        val directCallAction = automation.actions.filterIsInstance<CallAction>().firstOrNull { it.subType == CallSubType.DIRECT_CALL }
        if (directCallAction != null && automation.isEnabled) {
            if (!PermissionHelper.hasCallPhone(context)) {
                calculatedStatus = AutomationStatus.PERMISSION_REQUIRED
                lastError = "Phone permission required to place direct calls."
            }
        }

        // Validate direct SMS permission
        val directSmsAction = automation.actions.filterIsInstance<SmsAction>().firstOrNull { it.subType == SmsSubType.DIRECT_SEND }
        if (directSmsAction != null && automation.isEnabled) {
            if (!PermissionHelper.hasSendSms(context)) {
                calculatedStatus = AutomationStatus.PERMISSION_REQUIRED
                lastError = "SMS permission required to send direct SMS messages."
            }
        }

        // Validate accessibility service for gestures and global nav
        val needsAccessibility = automation.actions.any { it is GestureAction || it is GlobalAccessibilityAction }
        if (needsAccessibility && automation.isEnabled) {
            if (!PermissionHelper.hasAccessibilityService(context)) {
                calculatedStatus = AutomationStatus.PERMISSION_REQUIRED
                lastError = "Accessibility Service must be enabled in Settings for gestures and navigation."
            }
        }

        val geoTrigger = automation.trigger as? GeofenceTrigger
        val lat = geoTrigger?.latitude ?: 0.0
        val lng = geoTrigger?.longitude ?: 0.0
        val radius = geoTrigger?.radiusMeters ?: 250f
        val transType = geoTrigger?.transitionType?.name ?: "ENTER"
        val soundModeStr = soundAction?.targetMode?.name ?: SoundMode.RING.name

        val entity = AutomationEntity(
            id = automation.id,
            name = automation.name.trim().ifEmpty { "Automation" },
            latitude = lat,
            longitude = lng,
            radiusMeters = radius,
            transitionType = transType,
            soundMode = soundModeStr,
            isEnabled = automation.isEnabled,
            cooldownMinutes = automation.cooldownMinutes.coerceAtLeast(1),
            createdAt = existing?.createdAt ?: automation.createdAt,
            updatedAt = now,
            lastTriggeredAt = existing?.lastTriggeredAt ?: automation.lastTriggeredAt,
            status = calculatedStatus.name,
            lastErrorMessage = lastError,
            triggerType = automation.trigger.type.name,
            triggerConfigJson = AutomationJsonSerializer.serializeTrigger(automation.trigger),
            conditionsJson = AutomationJsonSerializer.serializeConditions(automation.conditions),
            actionsJson = AutomationJsonSerializer.serializeActions(automation.actions)
        )

        automationDao.insertOrUpdate(entity)

        // Schedule or cancel time alarm
        if (automation.trigger is TimeTrigger) {
            if (automation.isEnabled) {
                timeAutomationManager.scheduleTimeAutomation(automation)
            } else {
                timeAutomationManager.cancelTimeAutomation(automation.id)
            }
        }

        // Reconcile region geofences if relevant
        if (PermissionHelper.hasFineLocation(context)) {
            val enabledList = automationDao.getEnabledAutomations()
            val geoResult = geofenceManager.reconcileGeofences(enabledList)
            if (geoResult.isFailure && automation.isEnabled && automation.trigger is GeofenceTrigger) {
                val errorMsg = geoResult.exceptionOrNull()?.message ?: "Failed to register geofence"
                automationDao.setStatus(automation.id, AutomationStatus.ERROR.name, errorMsg)
                return Result.failure(geoResult.exceptionOrNull() ?: Exception(errorMsg))
            }
        }

        try {
            com.example.automations.domain.engine.AutomationEngine.getInstance(context).resetAutomationState(automation.id)
        } catch (e: Exception) {
            // Ignore if context is test or uninitialized
        }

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
        val trigger = GeofenceTrigger(
            latitude = latitude,
            longitude = longitude,
            radiusMeters = radiusMeters,
            transitionType = transitionType
        )
        val action = SoundModeAction(soundMode) { mode ->
            soundActionHandler.executeSoundMode(mode)
        }
        val automation = Automation(
            id = id,
            name = name,
            trigger = trigger,
            conditions = emptyList(),
            actions = listOf(action),
            isEnabled = isEnabled,
            cooldownMinutes = cooldownMinutes
        )
        return saveFullAutomation(automation)
    }

    override suspend fun duplicateAutomation(id: String): Result<Automation> {
        val original = getAutomationById(id)
            ?: return Result.failure(IllegalArgumentException("Automation with id '$id' not found"))

        val newId = UUID.randomUUID().toString()
        val duplicated = original.copy(
            id = newId,
            name = "${original.name} (Copy)",
            isEnabled = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            lastTriggeredAt = null,
            status = AutomationStatus.DISABLED,
            lastErrorMessage = null
        )

        val saveResult = saveFullAutomation(duplicated)
        return if (saveResult.isSuccess) {
            Result.success(duplicated)
        } else {
            Result.failure(saveResult.exceptionOrNull() ?: Exception("Failed to duplicate automation"))
        }
    }

    override suspend fun setEnabled(id: String, isEnabled: Boolean): Result<Unit> {
        val automation = getAutomationById(id)
            ?: return Result.failure(Exception("Automation not found"))
        val now = System.currentTimeMillis()

        if (!isEnabled) {
            automationDao.setEnabled(id, false, now)
            automationDao.setStatus(id, AutomationStatus.DISABLED.name, null)

            if (automation.trigger is TimeTrigger) {
                timeAutomationManager.cancelTimeAutomation(id)
            }
            if (PermissionHelper.hasFineLocation(context)) {
                val enabledList = automationDao.getEnabledAutomations()
                geofenceManager.reconcileGeofences(enabledList)
            }
            return Result.success(Unit)
        }

        // Turning ON
        val soundAction = automation.actions.filterIsInstance<SoundModeAction>().firstOrNull()
        val soundMode = soundAction?.targetMode ?: SoundMode.RING
        val hasLoc = PermissionHelper.hasFineLocation(context)
        val hasDnd = (soundMode == SoundMode.RING) || PermissionHelper.hasNotificationPolicyAccess(context)

        if ((automation.trigger is GeofenceTrigger && !hasLoc) || !hasDnd) {
            val reason = if (!hasLoc && automation.trigger is GeofenceTrigger) {
                "Location permission required"
            } else {
                "Do Not Disturb access required"
            }
            automationDao.setEnabled(id, true, now)
            automationDao.setStatus(id, AutomationStatus.PERMISSION_REQUIRED.name, reason)
            return Result.success(Unit)
        }

        automationDao.setEnabled(id, true, now)

        if (automation.trigger is TimeTrigger) {
            timeAutomationManager.scheduleTimeAutomation(automation.copy(isEnabled = true))
        }

        if (PermissionHelper.hasFineLocation(context)) {
            val enabledList = automationDao.getEnabledAutomations()
            val geoResult = geofenceManager.reconcileGeofences(enabledList)
            if (geoResult.isSuccess) {
                automationDao.setStatus(id, AutomationStatus.ACTIVE.name, null)
                return Result.success(Unit)
            } else {
                val msg = geoResult.exceptionOrNull()?.message ?: "Failed to register geofence"
                automationDao.setStatus(id, AutomationStatus.ERROR.name, msg)
                return Result.failure(Exception(msg))
            }
        }

        automationDao.setStatus(id, AutomationStatus.ACTIVE.name, null)
        return Result.success(Unit)
    }

    override suspend fun deleteAutomation(id: String): Result<Unit> {
        val existing = getAutomationById(id)
        if (existing?.trigger is TimeTrigger) {
            timeAutomationManager.cancelTimeAutomation(id)
        }

        automationDao.deleteById(id)
        try {
            com.example.automations.domain.engine.AutomationEngine.getInstance(context).resetAutomationState(id)
        } catch (e: Exception) {
            // Ignore if context is uninitialized in tests
        }
        if (PermissionHelper.hasFineLocation(context)) {
            val enabledList = automationDao.getEnabledAutomations()
            geofenceManager.reconcileGeofences(enabledList)
        }
        return Result.success(Unit)
    }

    override suspend fun reRegisterAllEnabledGeofences(): Result<Unit> {
        if (!PermissionHelper.hasFineLocation(context)) {
            Log.w("AutomationRepository", "Cannot re-register geofences: fine location missing")
            return Result.failure(SecurityException("Missing fine location permission"))
        }
        try {
            com.example.automations.domain.engine.AutomationEngine.getInstance(context).resetAllStates()
        } catch (e: Exception) {
            // Ignore in tests
        }
        val enabledList = automationDao.getEnabledAutomations()
        val result = geofenceManager.reconcileGeofences(enabledList)
        for (item in enabledList) {
            if (item.triggerType == TriggerType.GEOFENCE.name) {
                if (result.isSuccess) {
                    automationDao.setStatus(item.id, AutomationStatus.ACTIVE.name, null)
                } else {
                    automationDao.setStatus(item.id, AutomationStatus.ERROR.name, result.exceptionOrNull()?.message)
                }
            }
        }
        return result
    }

    override suspend fun reScheduleAllEnabledTimeAlarms(): Result<Unit> {
        val enabledList = getAllEnabledAutomations()
        var anyFailure = false
        for (auto in enabledList) {
            if (auto.trigger is TimeTrigger) {
                val res = timeAutomationManager.scheduleTimeAutomation(auto)
                if (res.isFailure) anyFailure = true
            }
        }
        return if (anyFailure) Result.failure(Exception("Some time automations failed to schedule")) else Result.success(Unit)
    }

    fun getAllHistoryFlow(): Flow<List<ExecutionHistoryEntity>> = historyDao.getAllHistoryFlow()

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
        historyDao.insert(
            ExecutionHistoryEntity(
                automationId = automationId,
                automationName = automationName,
                triggerType = triggerType,
                actionExecuted = actionExecuted,
                timestamp = System.currentTimeMillis(),
                isSuccess = isSuccess,
                errorMessage = errorMessage,
                geofenceRequestId = geofenceRequestId,
                configuredTrigger = configuredTrigger,
                eventStatus = eventStatus,
                rejectionReason = rejectionReason,
                locationAccuracyMeters = locationAccuracyMeters
            )
        )
    }

    suspend fun clearHistory() {
        historyDao.clearAll()
    }

    override suspend fun updateExecutionStatus(
        id: String,
        status: AutomationStatus,
        errorMessage: String?
    ) {
        val now = System.currentTimeMillis()
        automationDao.updateExecutionStatus(
            id = id,
            lastTriggeredAt = now,
            status = status.name,
            errorMessage = errorMessage,
            updatedAt = now
        )
    }

    private fun entityToDomain(entity: AutomationEntity): Automation {
        val trigger = AutomationJsonSerializer.deserializeTrigger(
            triggerTypeStr = entity.triggerType,
            triggerConfigJson = entity.triggerConfigJson,
            legacyLatitude = entity.latitude,
            legacyLongitude = entity.longitude,
            legacyRadiusMeters = entity.radiusMeters,
            legacyTransitionType = entity.transitionType
        )

        val conditions = AutomationJsonSerializer.deserializeConditions(entity.conditionsJson)

        val actions = AutomationJsonSerializer.deserializeActions(
            actionsJson = entity.actionsJson,
            legacySoundMode = entity.soundMode,
            soundExecutor = { mode -> soundActionHandler.executeSoundMode(mode) },
            settingExecutor = { setType, state -> deviceControlHandler.executeSetting(setType, state) },
            notificationButtonExecutor = { title, message, buttons ->
                notificationActionHandler.showNotification(title, message, buttons)
            },
            telephonyExecutor = { subType, phone, name -> telephonyActionHandler.executeCall(subType, phone, name) },
            smsExecutor = { subType, phone, name, msg -> messagingActionHandler.executeSms(subType, phone, name, msg) },
            messageAppExecutor = { appType, phone, msg -> messagingActionHandler.executeMessageApp(appType, phone, msg) },
            appLaunchExecutor = { pkg, url, settings -> appLaunchHandler.executeLaunch(pkg, url, settings) },
            globalActionExecutor = { act -> appLaunchHandler.executeGlobalAction(act) },
            gestureExecutor = { gType, sX, sY, eX, eY, dur, txt -> appLaunchHandler.executeGesture(gType, sX, sY, eX, eY, dur, txt) },
            volumeExecutor = { stream, vol -> deviceControlHandler.executeVolume(stream, vol) },
            vibrateExecutor = { dur -> deviceControlHandler.executeVibrate(dur) },
            playSoundExecutor = { soundType -> deviceControlHandler.executePlaySound(soundType) },
            locationActionExecutor = { subType, lat, lng, lbl -> deviceControlHandler.executeLocationAction(subType, lat, lng, lbl) },
            alarmClockExecutor = { subType, h, m, tSec, msg -> deviceControlHandler.executeAlarmClock(subType, h, m, tSec, msg) },
            automationControlExecutor = { subType, targetId -> executeAutomationControl(subType, targetId) },
            toastExecutor = { msg -> deviceControlHandler.showToast(msg) }
        )

        val status = try {
            AutomationStatus.valueOf(entity.status)
        } catch (e: Exception) {
            AutomationStatus.ACTIVE
        }

        return Automation(
            id = entity.id,
            name = entity.name,
            trigger = trigger,
            conditions = conditions,
            actions = actions,
            isEnabled = entity.isEnabled,
            cooldownMinutes = entity.cooldownMinutes,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt,
            lastTriggeredAt = entity.lastTriggeredAt,
            status = status,
            lastErrorMessage = entity.lastErrorMessage
        )
    }

    private suspend fun executeAutomationControl(subType: AutomationControlSubType, targetId: String): ActionResult {
        return when (subType) {
            AutomationControlSubType.ENABLE -> {
                val res = setEnabled(targetId, true)
                if (res.isSuccess) ActionResult(true, "Enabled automation $targetId")
                else ActionResult(false, "Failed to enable automation $targetId: ${res.exceptionOrNull()?.message}")
            }
            AutomationControlSubType.DISABLE -> {
                val res = setEnabled(targetId, false)
                if (res.isSuccess) ActionResult(true, "Disabled automation $targetId")
                else ActionResult(false, "Failed to disable automation $targetId: ${res.exceptionOrNull()?.message}")
            }
            AutomationControlSubType.RUN_NOW -> {
                val engine = com.example.automations.domain.engine.AutomationEngine.getInstance(context)
                val report = engine.runNow(targetId)
                if (report.isSuccess) ActionResult(true, "Executed automation: ${report.automationName}")
                else ActionResult(false, "Execution failed: ${report.errorMessage}")
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: AutomationRepository? = null

        fun getInstance(context: Context): AutomationRepository {
            return INSTANCE ?: synchronized(this) {
                val db = AppDatabase.getInstance(context)
                val gm = GeofenceManager(context)
                val sh = SoundActionHandler(context)
                val tm = TimeAutomationManager(context)
                INSTANCE ?: AutomationRepository(context, db, gm, sh, tm).also { INSTANCE = it }
            }
        }
    }
}
