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

    @Query("UPDATE tasks SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("SELECT COUNT(*) FROM tasks WHERE subjectId = :subjectId")
    suspend fun countBySubject(subjectId: Long): Int

    @Query("SELECT COUNT(*) FROM tasks")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun save(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long)
}
