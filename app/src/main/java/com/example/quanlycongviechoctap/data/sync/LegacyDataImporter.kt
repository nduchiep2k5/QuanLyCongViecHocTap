package com.example.quanlycongviechoctap.data.sync

import androidx.room.withTransaction
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity
import com.example.quanlycongviechoctap.data.local.entity.LegacyTransferClaimEntity
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.StudyOverview
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.security.MessageDigest
import java.nio.charset.StandardCharsets

/** Copies guest aggregates by UUID and keeps an account-side journal until server verification. */
internal object LegacyDataImporter {
    data class StartResult(val importId: String, val operationCount: Int, val expectedCount: Int)

    suspend fun eligibleOverview(guest: StudyDatabase, destination: StudyProfile): StudyOverview {
        val claims = guest.legacyTransferClaimDao().all().associateBy { it.claimKey }
        val subjects = guest.subjectDao().getAll()
        val eligibleSubjects = subjects.filter { source ->
            val claim = claims[claimKey(SyncOperationEntity.SUBJECT, source.syncId)]
            claim == null
        }
        val allowedSubjectIds = eligibleSubjects.map { it.id }.toSet()
        val eligibleTasks = guest.taskDao().getAll().filter { task ->
            val claim = claims[claimKey(SyncOperationEntity.TASK, task.syncId)]
            val parent = subjects.firstOrNull { it.id == task.subjectId }
            val parentClaim = parent?.let { claims[claimKey(SyncOperationEntity.SUBJECT, it.syncId)] }
            claim == null && (task.subjectId in allowedSubjectIds ||
                parentClaim?.ownerProfileKey == destination.storageKey)
        }
        var stepCount = 0
        var planCount = 0
        eligibleTasks.forEach { task ->
            stepCount += guest.stepDao().getByTask(task.id).size
            planCount += guest.planEntryDao().getByTask(task.id).size
        }
        return StudyOverview(eligibleSubjects.size, eligibleTasks.size, stepCount, planCount)
    }

    suspend fun defer(account: StudyDatabase) {
        account.legacyImportStateDao().save(
            LegacyImportStateEntity(
                importId = "deferred",
                status = DEFERRED,
                expectedSubjectsJson = "[]",
                expectedTasksJson = "[]",
                sourceVersionsJson = "{}",
                expectedOperationCount = 0
            )
        )
    }

    suspend fun start(
        app: StudyApplication,
        profile: StudyProfile,
        account: StudyDatabase,
        guest: StudyDatabase = StudyDatabase.getDatabase(app, StudyProfile.GUEST)
    ): StartResult {
        check(account.syncStateDao().get()?.initialPullCompleted == true) {
            "Initial account pull is still running"
        }
        val sourceSubjects = guest.subjectDao().getAll()
        val sourceTasks = guest.taskDao().getAll()
        val claims = guest.legacyTransferClaimDao().all().associateBy { it.claimKey }
        val accountSubjects = account.subjectDao()
        val accountTasks = account.taskDao()
        val selectedSubjects = sourceSubjects.filter { source ->
            claims[claimKey(SyncOperationEntity.SUBJECT, source.syncId)] == null
        }
        val selectedIds = selectedSubjects.map { it.syncId }.toSet()
        val selectedTasks = sourceTasks.filter { task ->
            val sourceParent = sourceSubjects.firstOrNull { it.id == task.subjectId }
            val parentClaim = sourceParent?.let {
                claims[claimKey(SyncOperationEntity.SUBJECT, it.syncId)]
            }
            claims[claimKey(SyncOperationEntity.TASK, task.syncId)] == null &&
                (sourceParent?.syncId in selectedIds ||
                    parentClaim?.ownerProfileKey == profile.storageKey ||
                    (parentClaim == null && accountSubjects.getBySyncId(sourceParent?.syncId.orEmpty()) != null))
        }
        val importId = UUID.randomUUID().toString()
        val expectedSubjects = selectedSubjects.map { it.syncId }
        val expectedTasks = selectedTasks.map { it.syncId }
        val versions = JSONObject().apply {
            selectedSubjects.forEach {
                put("subject:${it.syncId}", it.syncVersion)
                val hash = hashContent(SyncPayloadCodec.subjectContent(it))
                put("hash:subject:${it.syncId}", hash)
                put("hash:serverSubject:${it.syncId}", hash)
            }
            selectedTasks.forEach { task ->
                put("task:${task.syncId}", task.syncVersion)
                val sourceSubject = sourceSubjects.first { it.id == task.subjectId }
                val content = SyncPayloadCodec.taskContent(
                    task,
                    sourceSubject.syncId,
                    guest.stepDao().getByTask(task.id),
                    guest.planEntryDao().getByTask(task.id)
                )
                val hash = hashContent(content)
                put("hash:task:${task.syncId}", hash)
                put("hash:serverTask:${task.syncId}", hash)
            }
        }
        var operationCount = 0

        account.withTransaction {
            val stepDao = account.stepDao()
            val planDao = account.planEntryDao()
            account.legacyImportStateDao().save(
                LegacyImportStateEntity(
                    importId = importId,
                    status = LegacyImportStateEntity.QUEUED,
                    expectedSubjectsJson = JSONArray(expectedSubjects).toString(),
                    expectedTasksJson = JSONArray(expectedTasks).toString(),
                    sourceVersionsJson = versions.toString(),
                    expectedOperationCount = 0
                )
            )

            for (source in selectedSubjects) {
                if (accountSubjects.getBySyncId(source.syncId) != null) continue
                accountSubjects.save(
                    SubjectEntity(
                        subjectName = source.subjectName,
                        colorHex = source.colorHex,
                        syncId = source.syncId,
                        syncVersion = 1L
                    )
                )
                val copy = accountSubjects.getBySyncId(source.syncId) ?: continue
                account.syncOperationDao().enqueue(
                    SyncOperationEntity(
                        entityType = SyncOperationEntity.SUBJECT,
                        operationType = "subject.upsert",
                        syncId = copy.syncId,
                        baseVersion = 0L,
                        contentJson = SyncPayloadCodec.subjectContent(copy).toString(),
                        importBatchId = importId
                    )
                )
                operationCount++
            }

            for (source in selectedTasks) {
                if (accountTasks.getBySyncId(source.syncId) != null) continue
                val sourceSubject = sourceSubjects.firstOrNull { it.id == source.subjectId } ?: continue
                val destinationSubject = accountSubjects.getBySyncId(sourceSubject.syncId) ?: continue
                accountTasks.save(
                    source.copy(
                        id = 0L,
                        subjectId = destinationSubject.id,
                        syncVersion = 1L,
                        notifiedReminderKey = null
                    )
                )
                val copy = accountTasks.getBySyncId(source.syncId) ?: continue
                val sourceSteps = guest.stepDao().getByTask(source.id)
                sourceSteps.forEach { sourceStep ->
                    stepDao.save(sourceStep.copy(id = 0L, taskId = copy.id))
                }
                val copiedSteps = stepDao.getByTask(copy.id).associateBy { it.syncId }
                val sourceStepIds = sourceSteps.associate { it.id to it.syncId }
                guest.planEntryDao().getByTask(source.id).forEach { sourcePlan ->
                    val stepSyncId = sourcePlan.stepId?.let(sourceStepIds::get)
                    planDao.save(
                        sourcePlan.copy(
                            id = 0L,
                            taskId = copy.id,
                            stepId = stepSyncId?.let(copiedSteps::get)?.id
                        )
                    )
                }
                account.syncOperationDao().enqueue(
                    SyncOperationEntity(
                        entityType = SyncOperationEntity.TASK,
                        operationType = "task.upsert",
                        syncId = copy.syncId,
                        baseVersion = 0L,
                        contentJson = SyncPayloadCodec.taskContent(
                            copy, account.subjectDao(), account.stepDao(), account.planEntryDao()
                        ).toString(),
                        importBatchId = importId
                    )
                )
                operationCount++
            }
            account.legacyImportStateDao().save(
                account.legacyImportStateDao().get()!!.copy(
                    expectedOperationCount = operationCount,
                    status = LegacyImportStateEntity.VERIFYING,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
        if (operationCount > 0) app.syncNow()
        return StartResult(importId, operationCount, expectedSubjects.size + expectedTasks.size)
    }

    suspend fun finalizeIfVerified(
        app: StudyApplication,
        profile: StudyProfile,
        account: StudyDatabase,
        snapshot: SyncSnapshot,
        guest: StudyDatabase = StudyDatabase.getDatabase(app, StudyProfile.GUEST)
    ) {
        val stateDao = account.legacyImportStateDao()
        val state = stateDao.get() ?: return
        if (state.status == LegacyImportStateEntity.COMPLETE || state.status == DEFERRED) return
        val outbox = account.syncOperationDao()
        val queuedImportOps = outbox.importOperationCount(state.importId)
        val unresolvedImportOps = outbox.unresolvedImportOperationCount(state.importId)
        if (queuedImportOps > 0 || unresolvedImportOps > 0) return
        if (state.acknowledgedOperationCount != state.expectedOperationCount) {
            stateDao.save(
                state.copy(
                    status = LegacyImportStateEntity.NEEDS_REVIEW,
                    lastError = "SERVER_VERSION_SELECTED",
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            return
        }

        val subjectIds = JSONArray(state.expectedSubjectsJson).strings()
        val taskIds = JSONArray(state.expectedTasksJson).strings()
        val expectedHashes = JSONObject(state.sourceVersionsJson)
        val remoteSubjectRows = snapshot.subjects.associateBy { it.syncId }
        val remoteTaskRows = snapshot.tasks.associateBy { it.syncId }
        val serverSubjectIds = subjectIds.associateWith { expectedHashes.optString("serverSubject:$it", it) }
        val serverTaskIds = taskIds.associateWith { expectedHashes.optString("serverTask:$it", it) }
        if (serverSubjectIds.values.any { remoteSubjectRows[it]?.deleted != false } ||
            serverTaskIds.values.any { remoteTaskRows[it]?.deleted != false }
        ) return
        if (subjectIds.any { sourceId ->
                hashContent(remoteSubjectRows[serverSubjectIds.getValue(sourceId)]?.content ?: return@any true) !=
                    expectedHashes.optString(
                        "hash:serverSubject:$sourceId",
                        expectedHashes.optString("hash:subject:$sourceId")
                    )
            } || taskIds.any { sourceId ->
                hashContent(remoteTaskRows[serverTaskIds.getValue(sourceId)]?.content ?: return@any true) !=
                    expectedHashes.optString(
                        "hash:serverTask:$sourceId",
                        expectedHashes.optString("hash:task:$sourceId")
                    )
            }
        ) return

        val versions = JSONObject(state.sourceVersionsJson)
        val guestSubjects = guest.subjectDao()
        val guestTasks = guest.taskDao()
        val claimDao = guest.legacyTransferClaimDao()
        guest.withTransaction {
            subjectIds.forEach { syncId ->
                claimDao.save(
                    LegacyTransferClaimEntity(
                        claimKey = claimKey(SyncOperationEntity.SUBJECT, syncId),
                        syncId = syncId,
                        entityType = SyncOperationEntity.SUBJECT,
                        ownerProfileKey = profile.storageKey
                    )
                )
            }
            taskIds.forEach { syncId ->
                claimDao.save(
                    LegacyTransferClaimEntity(
                        claimKey = claimKey(SyncOperationEntity.TASK, syncId),
                        syncId = syncId,
                        entityType = SyncOperationEntity.TASK,
                        ownerProfileKey = profile.storageKey
                    )
                )
            }
            taskIds.forEach { syncId ->
                val task = guestTasks.getBySyncId(syncId) ?: return@forEach
                val expected = versions.optLong("task:$syncId", Long.MIN_VALUE)
                if (task.syncVersion == expected) guestTasks.deleteById(task.id)
            }
            subjectIds.forEach { syncId ->
                val subject = guestSubjects.getBySyncId(syncId) ?: return@forEach
                val expected = versions.optLong("subject:$syncId", Long.MIN_VALUE)
                if (subject.syncVersion == expected) guestSubjects.deleteById(subject.id)
            }
        }
        stateDao.save(
            state.copy(status = LegacyImportStateEntity.COMPLETE, lastError = null,
                updatedAtMillis = System.currentTimeMillis())
        )
    }

    private fun JSONArray.strings(): List<String> =
        (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }

    private fun sha256(value: JSONObject): String = MessageDigest.getInstance("SHA-256")
        .digest(canonical(value).toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }

    internal suspend fun recordServerCopy(
        account: StudyDatabase,
        importBatchId: String?,
        entityType: String,
        sourceSyncId: String,
        serverSyncId: String,
        content: JSONObject
    ) {
        if (importBatchId == null) return
        val stateDao = account.legacyImportStateDao()
        val state = stateDao.get()?.takeIf { it.importId == importBatchId } ?: return
        val versions = JSONObject(state.sourceVersionsJson)
        if (entityType == SyncOperationEntity.SUBJECT) {
            versions.put("serverSubject:$sourceSyncId", serverSyncId)
            versions.put("hash:serverSubject:$sourceSyncId", hashContent(content))
        } else {
            versions.put("serverTask:$sourceSyncId", serverSyncId)
            versions.put("hash:serverTask:$sourceSyncId", hashContent(content))
        }
        stateDao.save(
            state.copy(sourceVersionsJson = versions.toString(), updatedAtMillis = System.currentTimeMillis())
        )
    }

    internal fun hashContent(value: JSONObject): String = sha256(value)

    private fun canonical(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(",", "{", "}") { key ->
            JSONObject.quote(key) + ":" + canonical(value.get(key))
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.get(it)) }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }

    private fun claimKey(type: String, syncId: String) = "$type:$syncId"

    const val DEFERRED = "DEFERRED"
}
