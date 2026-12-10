package com.example.quanlycongviechoctap.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StepDao {
    @Query("SELECT * FROM steps WHERE taskId = :taskId ORDER BY position")
    fun observeByTask(taskId: Long): Flow<List<StepEntity>>

    @Query("SELECT COUNT(*) FROM steps")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun save(step: StepEntity)

    @Query("DELETE FROM steps WHERE id = :id")
    suspend fun deleteById(id: Long)
}
