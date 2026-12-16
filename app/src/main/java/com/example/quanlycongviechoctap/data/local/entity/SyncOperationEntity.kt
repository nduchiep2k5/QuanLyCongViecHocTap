package com.example.quanlycongviechoctap.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "sync_operations",
    indices = [
        Index(value = ["operationId"], unique = true),
        Index(value = ["entityType", "syncId"]),
        Index(value = ["state"]),
        Index(value = ["importBatchId"])
    ]
)
data class SyncOperationEntity(
    @PrimaryKey(autoGenerate = true) val queueId: Long = 0,
    val operationId: String = UUID.randomUUID().toString(),
    val entityType: String,
    val operationType: String,
    val syncId: String,
    val baseVersion: Long,
    val contentJson: String,
    val state: String = PENDING,
    val serverSnapshotJson: String? = null,
    val serverVersion: Long? = null,
    val importBatchId: String? = null,
    val lastError: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        const val PENDING = "PENDING"
        const val CONFLICT = "CONFLICT"
        const val FAILED = "FAILED"
        const val SUBJECT = "subject"
        const val TASK = "task"
    }
}
