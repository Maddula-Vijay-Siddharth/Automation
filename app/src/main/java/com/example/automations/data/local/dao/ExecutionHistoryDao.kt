package com.example.automations.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.automations.data.local.entity.ExecutionHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExecutionHistoryDao {
    @Query("SELECT * FROM execution_history ORDER BY timestamp DESC")
    fun getAllHistoryFlow(): Flow<List<ExecutionHistoryEntity>>

    @Query("SELECT * FROM execution_history WHERE automationId = :automationId ORDER BY timestamp DESC")
    fun getHistoryForAutomation(automationId: String): Flow<List<ExecutionHistoryEntity>>

    @Insert
    suspend fun insert(history: ExecutionHistoryEntity)

    @Query("DELETE FROM execution_history")
    suspend fun clearAll(): Int
}
