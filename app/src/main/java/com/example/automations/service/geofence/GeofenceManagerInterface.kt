package com.example.automations.service.geofence

import com.example.automations.data.local.entity.AutomationEntity

interface GeofenceManagerInterface {
    suspend fun reconcileGeofences(enabledAutomations: List<AutomationEntity>): Result<Unit>
    suspend fun registerGeofence(automation: AutomationEntity): Result<Unit>
    suspend fun unregisterGeofence(automationId: String): Result<Unit>
    suspend fun unregisterAll(): Result<Unit>
}
