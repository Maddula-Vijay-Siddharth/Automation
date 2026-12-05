package com.example.automations.data.repository

import com.example.automations.domain.engine.AutomationEngineRepository
import com.example.automations.domain.model.Automation
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.SoundMode
import kotlinx.coroutines.flow.Flow

interface AutomationRepositoryContract : AutomationEngineRepository {
    fun getAllAutomationsFlow(): Flow<List<Automation>>
    suspend fun saveAutomation(
        id: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Float,
        transitionType: GeofenceTransitionType,
        soundMode: SoundMode,
        cooldownMinutes: Int = 10,
        isEnabled: Boolean = true
    ): Result<Unit>
    suspend fun saveFullAutomation(automation: Automation): Result<Unit> = Result.success(Unit)
    suspend fun duplicateAutomation(id: String): Result<Automation> = Result.failure(UnsupportedOperationException())
    suspend fun setEnabled(id: String, isEnabled: Boolean): Result<Unit>
    suspend fun deleteAutomation(id: String): Result<Unit>
    suspend fun reRegisterAllEnabledGeofences(): Result<Unit>
    suspend fun reScheduleAllEnabledTimeAlarms(): Result<Unit> = Result.success(Unit)
}
