package com.example.automations.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.automations.data.local.entity.AutomationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AutomationDao {
    @Query("SELECT * FROM automations ORDER BY createdAt DESC")
    fun getAllAutomationsFlow(): Flow<List<AutomationEntity>>

    @Query("SELECT * FROM automations WHERE isEnabled = 1")
    suspend fun getEnabledAutomations(): List<AutomationEntity>

    @Query("SELECT * FROM automations WHERE id = :id")
    suspend fun getAutomationById(id: String): AutomationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(automation: AutomationEntity)

    @Update
    suspend fun update(automation: AutomationEntity)

    @Delete
    suspend fun delete(automation: AutomationEntity)

    @Query("DELETE FROM automations WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("UPDATE automations SET isEnabled = :isEnabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setEnabled(id: String, isEnabled: Boolean, updatedAt: Long): Int

    @Query("UPDATE automations SET lastTriggeredAt = :lastTriggeredAt, status = :status, lastErrorMessage = :errorMessage, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateExecutionStatus(
        id: String,
        lastTriggeredAt: Long,
        status: String,
        errorMessage: String?,
        updatedAt: Long
    ): Int

    @Query("UPDATE automations SET status = :status, lastErrorMessage = :errorMessage WHERE id = :id")
    suspend fun setStatus(id: String, status: String, errorMessage: String?): Int
}
