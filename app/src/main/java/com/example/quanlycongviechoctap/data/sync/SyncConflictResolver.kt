package com.example.quanlycongviechoctap.data.sync

import androidx.room.withTransaction
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import org.json.JSONObject
import java.util.UUID

internal object SyncConflictResolver {
    suspend fun useServer(database: StudyDatabase, operation: SyncOperationEntity) {
        database.withTransaction {
            val importBatchId = operation.importBatchId
            database.syncOperationDao().deleteForEntity(operation.entityType, operation.syncId)
            operation.serverSnapshotJson?.let { raw ->
                val snapshot = JSONObject(raw)
                val version = snapshot.optLong("version", operation.serverVersion ?: 0L)
                val deleted = snapshot.optBoolean("deleted")
                val content = snapshot.optJSONObject("content")
                if (operation.entityType == SyncOperationEntity.SUBJECT) {
                    SyncRoomApplier(database).apply(
                        SyncSnapshot(
                            subjects = listOf(RemoteSubject(operation.syncId, version, deleted, content)),
                            tasks = emptyList()
                        )
                    )
                } else {
                    SyncRoomApplier(database).apply(
                        SyncSnapshot(
                            subjects = emptyList(),
                            tasks = listOf(
                                RemoteTask(
                                    syncId = operation.syncId,
                                    subjectSyncId = snapshot.optString("subjectId"),
                                    version = version,
                                    deleted = deleted,
                                    content = content
                                )
                            )
                        )
                    )
                }
            } ?: deleteLocal(database, operation)
            if (importBatchId != null) {
                val importDao = database.legacyImportStateDao()
                val importState = importDao.get()?.takeIf { it.importId == importBatchId }
                if (importState != null) {
                    importDao.save(
                        importState.copy(
                            status = LegacyImportStateEntity.NEEDS_REVIEW,
                            lastError = "SERVER_VERSION_SELECTED",
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    suspend fun keepLocal(database: StudyDatabase, operation: SyncOperationEntity) {
        val version = operation.serverVersion
            ?: operation.serverSnapshotJson?.let { JSONObject(it).optLong("version") }
            ?: return
        database.withTransaction {
            val outbox = database.syncOperationDao()
            val all = outbox.forEntity(operation.entityType, operation.syncId)
            val desired = all.lastOrNull() ?: operation
            outbox.deleteForEntity(operation.entityType, operation.syncId)
            when (operation.entityType) {
                SyncOperationEntity.SUBJECT -> {
                    if (desired.operationType.endsWith(".delete")) {
                        outbox.enqueue(
                            SyncOperationEntity(
                                entityType = SyncOperationEntity.SUBJECT,
                                operationType = "subject.delete",
                                syncId = operation.syncId,
                                baseVersion = version,
                                contentJson = "{}",
                                importBatchId = desired.importBatchId
                            )
                        )
                    } else {
                        val local = database.subjectDao().getBySyncId(operation.syncId)
                            ?: return@withTransaction
                        val updated = local.copy(syncVersion = version + 1)
                        database.subjectDao().save(updated)
                        outbox.enqueue(
                            SyncOperationEntity(
                                entityType = SyncOperationEntity.SUBJECT,
                                operationType = "subject.upsert",
                                syncId = updated.syncId,
                                baseVersion = version,
                                contentJson = SyncPayloadCodec.subjectContent(updated).toString(),
                                importBatchId = desired.importBatchId
                            )
                        )
                    }
                }
                SyncOperationEntity.TASK -> {
                    val local = database.taskDao().getBySyncId(operation.syncId)
                    if (local == null || desired.operationType.endsWith(".delete")) {
                        outbox.enqueue(
                            SyncOperationEntity(
                                entityType = SyncOperationEntity.TASK,
                                operationType = "task.delete",
                                syncId = operation.syncId,
                                baseVersion = version,
                                contentJson = desired.contentJson,
                                importBatchId = desired.importBatchId
                            )
                        )
                    } else {
                        val updated = local.copy(syncVersion = version + 1)
                        database.taskDao().save(updated)
                        enqueueTask(database, updated, version, desired.importBatchId)
                    }
                }
            }
        }
    }

    /** Caller presents a confirmation before invoking this method. */
    suspend fun saveAsCopy(database: StudyDatabase, operation: SyncOperationEntity) {
        val remoteDeleted = operation.serverSnapshotJson?.let { JSONObject(it).optBoolean("deleted") } == true ||
            operation.serverSnapshotJson == null
        check(remoteDeleted) { "A copy is only offered when the server record is deleted" }
        database.withTransaction {
            val outbox = database.syncOperationDao()
            when (operation.entityType) {
                SyncOperationEntity.TASK -> {
                    val task = database.taskDao().getBySyncId(operation.syncId)
                        ?: throw IllegalStateException("The local task is no longer available")
                    outbox.deleteForEntity(SyncOperationEntity.TASK, task.syncId)
                    val copy = task.copy(syncId = UUID.randomUUID().toString(), syncVersion = 1L)
                    database.taskDao().save(copy)
                    refreshChildSyncIds(database, copy)
                    val content = enqueueTask(database, copy, 0L, operation.importBatchId)
                    LegacyDataImporter.recordServerCopy(
                        database, operation.importBatchId, SyncOperationEntity.TASK,
                        operation.syncId, copy.syncId, content
                    )
                }
                SyncOperationEntity.SUBJECT -> {
                    val subject = database.subjectDao().getBySyncId(operation.syncId)
                        ?: throw IllegalStateException("The local subject is no longer available")
                    val children = database.taskDao().getAllBySubject(subject.id)
                    val childImportIds = children.associate { child ->
                        child.syncId to outbox.forEntity(SyncOperationEntity.TASK, child.syncId)
                            .firstOrNull { it.importBatchId != null }?.importBatchId
                    }
                    outbox.deleteForEntity(SyncOperationEntity.SUBJECT, subject.syncId)
                    children.forEach { outbox.deleteForEntity(SyncOperationEntity.TASK, it.syncId) }
                    val copy = subject.copy(syncId = UUID.randomUUID().toString(), syncVersion = 1L)
                    database.subjectDao().save(copy)
                    val subjectContent = SyncPayloadCodec.subjectContent(copy)
                    outbox.enqueue(
                        SyncOperationEntity(
                            entityType = SyncOperationEntity.SUBJECT,
                            operationType = "subject.upsert",
                            syncId = copy.syncId,
                            baseVersion = 0L,
                            contentJson = subjectContent.toString(),
                            importBatchId = operation.importBatchId
                        )
                    )
                    LegacyDataImporter.recordServerCopy(
                        database, operation.importBatchId, SyncOperationEntity.SUBJECT,
                        operation.syncId, copy.syncId, subjectContent
                    )
                    children.forEach { child ->
                        val newTask = child.copy(syncId = UUID.randomUUID().toString(), syncVersion = 1L)
                        database.taskDao().save(newTask)
                        refreshChildSyncIds(database, newTask)
                        val childBatch = childImportIds[child.syncId]
                        val content = enqueueTask(database, newTask, 0L, childBatch)
                        LegacyDataImporter.recordServerCopy(
                            database, childBatch, SyncOperationEntity.TASK,
                            child.syncId, newTask.syncId, content
                        )
                    }
                }
            }
        }
    }

    private suspend fun refreshChildSyncIds(database: StudyDatabase, task: TaskEntity) {
        database.stepDao().getByTask(task.id).forEach { step ->
            database.stepDao().save(step.copy(syncId = UUID.randomUUID().toString()))
        }
        database.planEntryDao().getByTask(task.id).forEach { plan ->
            database.planEntryDao().save(plan.copy(syncId = UUID.randomUUID().toString()))
        }
    }

    private suspend fun enqueueTask(
        database: StudyDatabase,
        task: TaskEntity,
        baseVersion: Long,
        importBatchId: String? = null
    ): JSONObject {
        val content = SyncPayloadCodec.taskContent(
            task, database.subjectDao(), database.stepDao(), database.planEntryDao()
        )
        database.syncOperationDao().enqueue(
            SyncOperationEntity(
                entityType = SyncOperationEntity.TASK,
                operationType = "task.upsert",
                syncId = task.syncId,
                baseVersion = baseVersion,
                contentJson = content.toString(),
                importBatchId = importBatchId
            )
        )
        return content
    }

    private suspend fun deleteLocal(database: StudyDatabase, operation: SyncOperationEntity) {
        if (operation.entityType == SyncOperationEntity.SUBJECT) {
            database.subjectDao().deleteBySyncId(operation.syncId)
        } else {
            database.taskDao().deleteBySyncId(operation.syncId)
        }
    }
}
