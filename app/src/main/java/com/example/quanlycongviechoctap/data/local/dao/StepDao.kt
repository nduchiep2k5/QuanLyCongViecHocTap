package com.example.quanlycongviechoctap.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StepDao {
    @Query("SELECT * FROM steps WHERE taskId = :taskId ORDER BY position, id")
    fun observeByTask(taskId: Long): Flow<List<StepEntity>>

    @Query("SELECT * FROM steps WHERE taskId = :taskId ORDER BY position, id")
    suspend fun getByTask(taskId: Long): List<StepEntity>

    @Query("SELECT * FROM steps WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): StepEntity?

    @Query("SELECT * FROM steps WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): StepEntity?

    @Query("SELECT COUNT(*) FROM steps")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun save(step: StepEntity)

    @Query("DELETE FROM steps WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM steps WHERE taskId = :taskId")
    suspend fun deleteByTaskId(taskId: Long)
}
