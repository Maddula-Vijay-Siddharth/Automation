package com.example.automations.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "execution_history")
data class ExecutionHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val automationId: String,
    val automationName: String,
    val triggerType: String, // "ENTER", "EXIT", "RUN_NOW"
    val actionExecuted: String, // "SILENT", "VIBRATE", "RING", "NONE"
    val timestamp: Long = System.currentTimeMillis(),
    val isSuccess: Boolean,
    val errorMessage: String? = null,
    // Diagnostic & audit fields
    val geofenceRequestId: String? = null,
    val configuredTrigger: String? = null, // "ENTER", "EXIT", "RUN_NOW"
    val eventStatus: String = "EXECUTED", // "EXECUTED", "REJECTED", "SUPPRESSED", "FAILED"
    val rejectionReason: String? = null,
    val locationAccuracyMeters: Float? = null
)
