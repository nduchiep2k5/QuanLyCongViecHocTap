package com.example.quanlycongviechoctap.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncOperationDao {
    @Insert
    suspend fun enqueue(operation: SyncOperationEntity): Long

    @Query("""
        SELECT pending.* FROM sync_operations AS pending
        WHERE pending.state = 'PENDING'
          AND NOT EXISTS (
            SELECT 1 FROM sync_operations AS blocked
            WHERE blocked.entityType = pending.entityType
              AND blocked.syncId = pending.syncId
              AND blocked.state IN ('CONFLICT', 'FAILED')
          )
        ORDER BY pending.queueId
        LIMIT 1
    """)
    suspend fun nextPending(): SyncOperationEntity?

    @Query("SELECT * FROM sync_operations WHERE entityType = :entityType AND syncId = :syncId ORDER BY queueId")
    suspend fun forEntity(entityType: String, syncId: String): List<SyncOperationEntity>

    @Query("SELECT * FROM sync_operations WHERE importBatchId = :importId ORDER BY queueId")
    suspend fun forImport(importId: String): List<SyncOperationEntity>

    @Query("SELECT * FROM sync_operations WHERE state = 'CONFLICT' ORDER BY queueId")
    fun observeConflicts(): Flow<List<SyncOperationEntity>>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE state = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE state = 'CONFLICT'")
    fun observeConflictCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE state = 'FAILED'")
    fun observeFailedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_operations WHERE state = 'PENDING'")
    suspend fun pendingCount(): Int

    @Query("SELECT COUNT(*) FROM sync_operations WHERE state = 'CONFLICT'")
    suspend fun conflictCount(): Int

    @Query("SELECT COUNT(*) FROM sync_operations WHERE importBatchId = :importId")
    suspend fun importOperationCount(importId: String): Int

    @Query("SELECT COUNT(*) FROM sync_operations WHERE importBatchId = :importId AND state != 'PENDING'")
    suspend fun unresolvedImportOperationCount(importId: String): Int

    @Query("DELETE FROM sync_operations WHERE queueId = :queueId")
    suspend fun acknowledge(queueId: Long)

    @Query("DELETE FROM sync_operations WHERE entityType = :entityType AND syncId = :syncId")
    suspend fun deleteForEntity(entityType: String, syncId: String)

    @Query("DELETE FROM sync_operations WHERE importBatchId = :importId")
    suspend fun deleteForImport(importId: String)

    @Query("""
        UPDATE sync_operations
        SET state = 'CONFLICT', serverSnapshotJson = :snapshotJson,
            serverVersion = :serverVersion, lastError = :error
        WHERE queueId = :queueId
    """)
    suspend fun markConflict(
        queueId: Long,
        snapshotJson: String?,
        serverVersion: Long?,
        error: String
    )

    @Query("UPDATE sync_operations SET state = 'PENDING', serverSnapshotJson = NULL, serverVersion = NULL, lastError = NULL WHERE queueId = :queueId")
    suspend fun markPending(queueId: Long)

    @Query("UPDATE sync_operations SET state = 'FAILED', lastError = :error WHERE queueId = :queueId")
    suspend fun markFailed(queueId: Long, error: String)

    @Query("UPDATE sync_operations SET state = 'PENDING', lastError = NULL WHERE state = 'FAILED'")
    suspend fun retryFailed(): Int
}

@Dao
interface SyncStateDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensure(state: com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity =
        com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity())

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    suspend fun get(): com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity?

    @Query("SELECT * FROM sync_state WHERE id = 1 LIMIT 1")
    fun observe(): Flow<com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity)
}

@Dao
interface LegacyImportStateDao {
    @Query("SELECT * FROM legacy_import_state WHERE id = 1 LIMIT 1")
    suspend fun get(): com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity?

    @Query("SELECT * FROM legacy_import_state WHERE id = 1 LIMIT 1")
    fun observe(): Flow<com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(state: com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity)
}

@Dao
interface LegacyTransferClaimDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(claim: com.example.quanlycongviechoctap.data.local.entity.LegacyTransferClaimEntity)

    @Query("SELECT * FROM legacy_transfer_claims WHERE syncId = :syncId AND entityType = :entityType LIMIT 1")
    suspend fun find(syncId: String, entityType: String): com.example.quanlycongviechoctap.data.local.entity.LegacyTransferClaimEntity?

    @Query("SELECT * FROM legacy_transfer_claims")
    suspend fun all(): List<com.example.quanlycongviechoctap.data.local.entity.LegacyTransferClaimEntity>

    @Query("SELECT * FROM legacy_transfer_claims")
    fun observeAll(): Flow<List<com.example.quanlycongviechoctap.data.local.entity.LegacyTransferClaimEntity>>
}
