package com.example.quanlycongviechoctap.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanEntryDao {
    @Query("SELECT * FROM plan_entries WHERE taskId = :taskId ORDER BY plannedStartMillis")
    fun observeByTask(taskId: Long): Flow<List<PlanEntryEntity>>

    @Query("SELECT COUNT(*) FROM plan_entries")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun save(planEntry: PlanEntryEntity)

    @Query("DELETE FROM plan_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}
