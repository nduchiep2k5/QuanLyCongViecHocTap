package com.example.quanlycongviechoctap.data.sync

import androidx.room.withTransaction
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import org.json.JSONObject

/** Applies one full P03 snapshot without creating outbound operations. */
internal class SyncRoomApplier(private val database: StudyDatabase) {
    private val subjects = database.subjectDao()
    private val tasks = database.taskDao()
    private val steps = database.stepDao()
    private val plans = database.planEntryDao()
    private val outbox = database.syncOperationDao()

    suspend fun apply(snapshot: SyncSnapshot) {
        // Validate completeness and all cross-record relationships before touching Room.
        SyncSnapshotValidator.validate(snapshot)
        database.withTransaction {
            for (subject in snapshot.subjects) applySubject(subject)
            for (task in snapshot.tasks) applyTask(task)
            verifyAppliedRecords(snapshot)
        }
    }

    private suspend fun applySubject(remote: RemoteSubject) {
        val operations = outbox.forEntity(SyncOperationEntity.SUBJECT, remote.syncId)
        if (protectLocalChanges(operations, remote.version, remote.asJson())) return
        if (remote.deleted) {
            val local = subjects.getBySyncId(remote.syncId) ?: return
            val childHasOutbox = tasks.getAllBySubject(local.id).any { task ->
                outbox.forEntity(SyncOperationEntity.TASK, task.syncId).any { it.state != SyncOperationEntity.FAILED }
            }
            if (!childHasOutbox) subjects.deleteById(local.id)
            return
        }
        val content = remote.content ?: return
        val local = subjects.getBySyncId(remote.syncId)
        subjects.save(
            SubjectEntity(
                id = local?.id ?: 0L,
                subjectName = content.getString("subjectName"),
                colorHex = content.getString("colorHex"),
                syncId = remote.syncId,
                syncVersion = remote.version
            )
        )
    }

    private suspend fun applyTask(remote: RemoteTask) {
        val operations = outbox.forEntity(SyncOperationEntity.TASK, remote.syncId)
        if (protectLocalChanges(operations, remote.version, remote.asJson())) return
        if (remote.deleted) {
            tasks.deleteBySyncId(remote.syncId)
            return
        }
        val content = remote.content ?: return
        val subjectSyncId = remote.subjectSyncId ?: content.optString("subjectId")
        val subject = subjects.getBySyncId(subjectSyncId)
            ?: return
        val local = tasks.getBySyncId(remote.syncId)
        val dueAt = content.nullableLong("dueAtMillis")
        val reminder = content.nullableInt("reminderMinutes")
        val task = TaskEntity(
            id = local?.id ?: 0L,
            subjectId = subject.id,
            title = content.getString("title"),
            description = content.optString("description"),
            dueAtMillis = dueAt,
            priority = content.optInt("priority"),
            status = content.optString("status", "TODO"),
            reminderMinutes = reminder,
            notifiedReminderKey = if (local?.let { it.dueAtMillis == dueAt && it.reminderMinutes == reminder } == true) {
                local.notifiedReminderKey
            } else null,
            syncId = remote.syncId,
            syncVersion = remote.version
        )
        tasks.save(task)
        val stored = tasks.getBySyncId(remote.syncId) ?: return
        val oldSteps = steps.getByTask(stored.id).associateBy { it.syncId }
        val oldPlans = plans.getByTask(stored.id).associateBy { it.syncId }
        plans.deleteByTaskId(stored.id)
        steps.deleteByTaskId(stored.id)
        val stepIds = linkedMapOf<String, Long>()
        content.optJSONArray("steps")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val syncId = item.getString("syncId")
                steps.save(
                    StepEntity(
                        id = oldSteps[syncId]?.id ?: 0L,
                        taskId = stored.id,
                        title = item.getString("title"),
                        position = item.optInt("position"),
                        isCompleted = item.optBoolean("isCompleted"),
                        syncId = syncId
                    )
                )
                stepIds[syncId] = steps.getBySyncId(syncId)?.id ?: continue
            }
        }
        content.optJSONArray("planEntries")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val syncId = item.getString("syncId")
                val stepSyncId = item.nullableString("stepSyncId")
                val stepId = stepSyncId?.let(stepIds::get)
                plans.save(
                    PlanEntryEntity(
                        id = oldPlans[syncId]?.id ?: 0L,
                        taskId = stored.id,
                        plannedStartMillis = item.getLong("plannedStartMillis"),
                        plannedEndMillis = item.getLong("plannedEndMillis"),
                        note = item.optString("note"),
                        stepId = stepId,
                        syncId = syncId
                    )
                )
            }
        }
    }

    private suspend fun protectLocalChanges(
        operations: List<SyncOperationEntity>,
        remoteVersion: Long,
        snapshot: JSONObject
    ): Boolean {
        val pending = operations.firstOrNull { it.state == SyncOperationEntity.PENDING }
        if (operations.any { it.state == SyncOperationEntity.CONFLICT }) return true
        if (operations.any { it.state == SyncOperationEntity.FAILED }) return true
        if (pending == null || pending.baseVersion == remoteVersion) return pending != null
        outbox.markConflict(
            pending.queueId,
            snapshot.toString(),
            remoteVersion,
            "version_conflict"
        )
        return true
    }

    private suspend fun verifyAppliedRecords(snapshot: SyncSnapshot) {
        snapshot.subjects.filterNot(RemoteSubject::deleted).forEach { remote ->
            if (hasUnresolvedLocalOperation(SyncOperationEntity.SUBJECT, remote.syncId)) return@forEach
            val content = remote.content ?: invalidSnapshot()
            val local = subjects.getBySyncId(remote.syncId) ?: invalidSnapshot()
            if (local.subjectName != content.getString("subjectName") ||
                local.colorHex != content.getString("colorHex") || local.syncVersion != remote.version
            ) invalidSnapshot()
        }

        snapshot.tasks.filterNot(RemoteTask::deleted).forEach { remote ->
            if (hasUnresolvedLocalOperation(SyncOperationEntity.TASK, remote.syncId)) return@forEach
            val content = remote.content ?: invalidSnapshot()
            val local = tasks.getBySyncId(remote.syncId) ?: invalidSnapshot()
            val expectedSubject = remote.subjectSyncId ?: content.getString("subjectId")
            val localSubject = subjects.getById(local.subjectId) ?: invalidSnapshot()
            if (localSubject.syncId != expectedSubject ||
                local.title != content.getString("title") ||
                local.description != content.getString("description") ||
                local.dueAtMillis != content.nullableLong("dueAtMillis") ||
                local.priority != content.getInt("priority") ||
                local.status != content.getString("status") ||
                local.reminderMinutes != content.nullableInt("reminderMinutes") ||
                local.syncVersion != remote.version
            ) invalidSnapshot()

            val expectedSteps = content.getJSONArray("steps")
            val storedSteps = steps.getByTask(local.id).associateBy(StepEntity::syncId)
            if (storedSteps.size != expectedSteps.length()) invalidSnapshot()
            repeat(expectedSteps.length()) { index ->
                val expected = expectedSteps.getJSONObject(index)
                val stored = storedSteps[expected.getString("syncId")] ?: invalidSnapshot()
                if (stored.title != expected.getString("title") ||
                    stored.position != expected.getInt("position") ||
                    stored.isCompleted != expected.getBoolean("isCompleted")
                ) invalidSnapshot()
            }

            val expectedPlans = content.getJSONArray("planEntries")
            val storedPlans = plans.getByTask(local.id).associateBy(PlanEntryEntity::syncId)
            if (storedPlans.size != expectedPlans.length()) invalidSnapshot()
            val storedStepIds = storedSteps.values.associate { it.syncId to it.id }
            repeat(expectedPlans.length()) { index ->
                val expected = expectedPlans.getJSONObject(index)
                val stored = storedPlans[expected.getString("syncId")] ?: invalidSnapshot()
                val expectedStepId = expected.nullableString("stepSyncId")?.let(storedStepIds::get)
                if (stored.plannedStartMillis != expected.getLong("plannedStartMillis") ||
                    stored.plannedEndMillis != expected.getLong("plannedEndMillis") ||
                    stored.note != expected.getString("note") || stored.stepId != expectedStepId
                ) invalidSnapshot()
            }
        }
    }

    private suspend fun hasUnresolvedLocalOperation(entityType: String, syncId: String): Boolean =
        outbox.forEntity(entityType, syncId).any { operation ->
            operation.state == SyncOperationEntity.PENDING ||
                operation.state == SyncOperationEntity.CONFLICT ||
                operation.state == SyncOperationEntity.FAILED
        }

    private fun invalidSnapshot(): Nothing =
        throw SyncApiException.Permanent(200, "invalid_snapshot")

    private fun RemoteSubject.asJson() = JSONObject()
        .put("syncId", syncId)
        .put("version", version)
        .put("deleted", deleted)
        .put("content", content ?: JSONObject.NULL)

    private fun RemoteTask.asJson() = JSONObject()
        .put("syncId", syncId)
        .put("subjectId", subjectSyncId ?: JSONObject.NULL)
        .put("version", version)
        .put("deleted", deleted)
        .put("content", content ?: JSONObject.NULL)

    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else optLong(key)

    private fun JSONObject.nullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key)
}
