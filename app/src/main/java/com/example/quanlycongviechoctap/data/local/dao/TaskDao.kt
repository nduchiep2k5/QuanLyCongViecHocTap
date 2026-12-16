package com.example.quanlycongviechoctap.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskWithSteps
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY dueAtMillis IS NULL, dueAtMillis ASC, id DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Transaction
    @Query("SELECT * FROM tasks ORDER BY dueAtMillis IS NULL, dueAtMillis ASC, id DESC")
    fun observeWithSteps(): Flow<List<TaskWithSteps>>

    @Query("SELECT * FROM tasks WHERE subjectId = :subjectId ORDER BY dueAtMillis")
    fun observeBySubject(subjectId: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE subjectId = :subjectId ORDER BY id")
    suspend fun getAllBySubject(subjectId: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks ORDER BY id")
    suspend fun getAll(): List<TaskEntity>

    @Query("UPDATE tasks SET status = :status, syncVersion = syncVersion + 1 WHERE id = :id")
    suspend fun updateStatusAndIncrementSyncVersion(id: Long, status: String)

    @Query("UPDATE tasks SET status = :status, syncVersion = syncVersion + 1 WHERE id = :id AND status != :status")
    suspend fun updateManualStatus(id: Long, status: String): Int

    @Query("UPDATE tasks SET syncVersion = syncVersion + 1 WHERE id = :id")
    suspend fun incrementSyncVersion(id: Long)

    @Query("SELECT COUNT(*) FROM tasks WHERE subjectId = :subjectId")
    suspend fun countBySubject(subjectId: Long): Int

    @Query("SELECT COUNT(*) FROM tasks")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun save(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM tasks WHERE syncId = :syncId")
    suspend fun deleteBySyncId(syncId: String)
}
