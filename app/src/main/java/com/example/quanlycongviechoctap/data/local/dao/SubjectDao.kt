package com.example.quanlycongviechoctap.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY subjectName")
    fun observeAll(): Flow<List<SubjectEntity>>

    @Query("SELECT COUNT(*) FROM subjects")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM subjects WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SubjectEntity?

    @Query("SELECT * FROM subjects WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): SubjectEntity?

    @Query("SELECT * FROM subjects ORDER BY id")
    suspend fun getAll(): List<SubjectEntity>

    @Upsert
    suspend fun save(subject: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM subjects WHERE syncId = :syncId")
    suspend fun deleteBySyncId(syncId: String)
}
