package com.example.automations.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "automations")
data class AutomationEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float,
    val transitionType: String, // "ENTER", "EXIT"
    val soundMode: String,      // "SILENT", "VIBRATE", "RING"
    val isEnabled: Boolean = true,
    val cooldownMinutes: Int = 10,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastTriggeredAt: Long? = null,
    val status: String = "ACTIVE", // "ACTIVE", "DISABLED", "PERMISSION_REQUIRED", "ERROR"
    val lastErrorMessage: String? = null,
    val triggerType: String = "GEOFENCE",
    val triggerConfigJson: String? = null,
    val conditionsJson: String? = null,
    val actionsJson: String? = null
)
