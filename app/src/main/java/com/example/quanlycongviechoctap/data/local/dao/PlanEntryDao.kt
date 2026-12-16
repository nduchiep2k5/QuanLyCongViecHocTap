package com.example.quanlycongviechoctap.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryWithStep
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanEntryDao {
    @Query("SELECT * FROM plan_entries WHERE taskId = :taskId ORDER BY plannedStartMillis")
    fun observeByTask(taskId: Long): Flow<List<PlanEntryEntity>>

    @Query("SELECT * FROM plan_entries WHERE taskId = :taskId ORDER BY plannedStartMillis")
    suspend fun getByTask(taskId: Long): List<PlanEntryEntity>

    @Query("SELECT * FROM plan_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PlanEntryEntity?

    @Query("SELECT * FROM plan_entries WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): PlanEntryEntity?

    @Query("""
        SELECT plan_entries.id AS id,
               plan_entries.taskId AS taskId,
               plan_entries.plannedStartMillis AS plannedStartMillis,
               plan_entries.plannedEndMillis AS plannedEndMillis,
               plan_entries.note AS note,
               plan_entries.stepId AS stepId,
               steps.title AS stepTitle,
               steps.isCompleted AS isCompleted
        FROM plan_entries
        INNER JOIN steps ON steps.id = plan_entries.stepId
        WHERE plan_entries.taskId = :taskId
        ORDER BY plan_entries.plannedStartMillis, steps.position, steps.id
    """)
    fun observeWithStepsByTask(taskId: Long): Flow<List<PlanEntryWithStep>>

    @Query("SELECT COUNT(*) FROM plan_entries")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun save(planEntry: PlanEntryEntity)

    @Insert
    suspend fun insertAll(planEntries: List<PlanEntryEntity>)

    @Query("DELETE FROM plan_entries WHERE taskId = :taskId")
    suspend fun deleteByTaskId(taskId: Long)

    @Query("DELETE FROM plan_entries WHERE id = :id")
    suspend fun deleteById(id: Long)
}
