package com.example.quanlycongviechoctap

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.StudyPlanProposal
import com.example.quanlycongviechoctap.data.TaskStatus
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.sync.RemoteSubject
import com.example.quanlycongviechoctap.data.sync.RemoteTask
import com.example.quanlycongviechoctap.data.sync.SyncRoomApplier
import com.example.quanlycongviechoctap.data.sync.SyncSnapshot
import com.example.quanlycongviechoctap.data.sync.SyncConflictResolver
import com.example.quanlycongviechoctap.data.sync.SyncApiException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineSyncRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: StudyDatabase
    private lateinit var repository: StudyRepository

    @Before fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        repository = repository(database, withOutbox = true)
    }

    @After fun tearDown() {
        database.close()
    }

    @Test fun everyAccountRepositoryMutationWritesDurableUuidOperations() = runBlocking {
        database.syncStateDao().ensure()
        repository.saveSubject(SubjectEntity(subjectName = "Vật lý"))
        var subject = database.subjectDao().getAll().single()
        assertEquals(1L, subject.syncVersion)
        assertEquals(0L, database.syncOperationDao().forEntity("subject", subject.syncId).single().baseVersion)
        assertEquals("subject.upsert", database.syncOperationDao().nextPending()!!.operationType)

        repository.saveTask(
            TaskEntity(
                subjectId = subject.id,
                title = "Bài tập",
                dueAtMillis = System.currentTimeMillis() + 8 * 86_400_000L,
                notifiedReminderKey = "local-device-key"
            )
        )
        var task = database.taskDao().getAll().single()
        assertEquals(2, database.syncOperationDao().pendingCount())
        val firstTaskPayload = JSONObject(
            database.syncOperationDao().forEntity("task", task.syncId).single().contentJson
        )
        assertEquals(subject.syncId, firstTaskPayload.getString("subjectId"))
        assertFalse(firstTaskPayload.has("notifiedReminderKey"))

        repository.saveSubject(subject.copy(subjectName = "Vật lý nâng cao"))
        repository.saveTask(task.copy(title = "Bài tập đã sửa"))
        task = database.taskDao().getById(task.id)!!
        repository.saveStep(StepEntity(taskId = task.id, title = "Đọc đề"))
        repository.saveSuggestedSteps(task.id, listOf("Lập công thức", "Tính kết quả"))
        var steps = database.stepDao().getByTask(task.id)
        repository.setStepCompleted(steps.first().id, true)
        repository.moveStep(steps.last().id, -1)
        steps = database.stepDao().getByTask(task.id)
        assertTrue(steps.any { it.isCompleted })

        val now = System.currentTimeMillis()
        val proposal = repository.proposeStudyPlan(task.id, 2, now, ZoneId.of("UTC"))
        assertTrue(proposal is StudyPlanProposal.Ready)
        assertTrue(repository.saveStudyPlan(proposal as StudyPlanProposal.Ready, now) is
            com.example.quanlycongviechoctap.data.StudyPlanSaveResult.Saved)
        val plan = database.planEntryDao().getByTask(task.id).first()
        repository.deletePlanEntry(plan.id)

        repository.saveTask(TaskEntity(subjectId = subject.id, title = "Không có bước"))
        val manualTask = database.taskDao().getAll().first { it.title == "Không có bước" }
        assertTrue(repository.setTaskManuallyCompleted(manualTask.id, true))

        repository.deleteTask(task.id)
        val deleteOperation = database.syncOperationDao().forEntity("task", task.syncId).last()
        assertEquals("task.delete", deleteOperation.operationType)
        assertEquals(subject.syncId, JSONObject(deleteOperation.contentJson).getString("subjectId"))
        repository.deleteSubject(subject.id)

        val operations = database.syncOperationDao().observePendingCount().first()
        assertEquals(15, operations)
        val tail = database.syncOperationDao().forEntity("subject", subject.syncId).last()
        assertEquals("subject.delete", tail.operationType)
        val lastOperations = database.syncOperationDao().forEntity("task", manualTask.syncId)
        assertEquals("task.delete", lastOperations.last().operationType)

        val guestDb = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        try {
            val guestRepository = repository(guestDb, withOutbox = false)
            guestRepository.saveSubject(SubjectEntity(subjectName = "Khách"))
            assertEquals(0, guestDb.syncOperationDao().pendingCount())
        } finally {
            guestDb.close()
        }
    }

    @Test fun remoteSnapshotIsIdempotentAndKeepsRoomLongRelationships() = runBlocking {
        val subjectId = UUID.randomUUID().toString()
        val taskId = UUID.randomUUID().toString()
        val stepA = UUID.randomUUID().toString()
        val stepB = UUID.randomUUID().toString()
        val planId = UUID.randomUUID().toString()
        val historicalPlanId = UUID.randomUUID().toString()
        val dueAtMillis = 1_797_354_000_000L
        val content = JSONObject()
            .put("subjectId", subjectId)
            .put("title", "Ôn tập")
            .put("description", "")
            .put("dueAtMillis", dueAtMillis)
            .put("priority", 1)
            .put("status", TaskStatus.IN_PROGRESS)
            .put("reminderMinutes", 60)
            .put("steps", JSONArray()
                .put(JSONObject().put("syncId", stepA).put("title", "Đọc").put("position", 0).put("isCompleted", true))
                .put(JSONObject().put("syncId", stepB).put("title", "Làm").put("position", 1).put("isCompleted", false)))
            .put("planEntries", JSONArray().put(
                JSONObject().put("syncId", planId).put("stepSyncId", stepB)
                    .put("plannedStartMillis", 100L).put("plannedEndMillis", 200L).put("note", "")
            ).put(
                JSONObject().put("syncId", historicalPlanId).put("stepSyncId", JSONObject.NULL)
                    .put("plannedStartMillis", 300L).put("plannedEndMillis", 400L).put("note", "Lịch cũ")
            ))
        val snapshot = SyncSnapshot(
            subjects = listOf(RemoteSubject(subjectId, 3, false,
                JSONObject().put("subjectName", "Sinh học").put("colorHex", "#5146E5"))),
            tasks = listOf(RemoteTask(taskId, subjectId, 7, false, content))
        )
        val applier = SyncRoomApplier(database)
        applier.apply(snapshot)
        val subject = database.subjectDao().getBySyncId(subjectId)!!
        val task = database.taskDao().getBySyncId(taskId)!!
        database.taskDao().save(task.copy(notifiedReminderKey = "local-device-reminder-key"))
        val originalStepIds = database.stepDao().getByTask(task.id).associate { it.syncId to it.id }
        val originalPlanIds = database.planEntryDao().getByTask(task.id).associate { it.syncId to it.id }
        applier.apply(snapshot)

        assertEquals(1, database.subjectDao().getAll().size)
        assertEquals(1, database.taskDao().getAll().size)
        assertEquals(2, database.stepDao().getByTask(task.id).size)
        assertEquals(2, database.planEntryDao().getByTask(task.id).size)
        assertTrue(database.planEntryDao().getByTask(task.id).all { it.taskId == task.id })
        assertEquals(originalStepIds, database.stepDao().getByTask(task.id).associate { it.syncId to it.id })
        assertEquals(originalPlanIds, database.planEntryDao().getByTask(task.id).associate { it.syncId to it.id })
        val restoredTask = database.taskDao().getBySyncId(taskId)!!
        assertEquals(dueAtMillis, restoredTask.dueAtMillis)
        assertEquals(60, restoredTask.reminderMinutes)
        assertEquals("local-device-reminder-key", restoredTask.notifiedReminderKey)
        assertNull(database.planEntryDao().getByTask(task.id).single { it.syncId == historicalPlanId }.stepId)
        assertEquals(3L, database.subjectDao().getBySyncId(subjectId)!!.syncVersion)
        assertEquals(7L, database.taskDao().getBySyncId(taskId)!!.syncVersion)
        assertEquals(0, database.syncOperationDao().pendingCount())

        applier.apply(snapshot.copy(tasks = listOf(RemoteTask(taskId, subjectId, 8, true, null))))
        assertNull(database.taskDao().getBySyncId(taskId))
        assertTrue(database.stepDao().getByTask(task.id).isEmpty())
        assertTrue(database.planEntryDao().getByTask(task.id).isEmpty())
    }

    @Test fun invalidRestoreSnapshotDoesNotPartiallyUpdateLocalRows() = runBlocking {
        val localSubjectId = UUID.randomUUID().toString()
        val missingSubjectId = UUID.randomUUID().toString()
        val taskId = UUID.randomUUID().toString()
        database.subjectDao().save(SubjectEntity(subjectName = "Bản cục bộ", syncId = localSubjectId))
        val updatedSubject = RemoteSubject(
            localSubjectId,
            version = 2,
            deleted = false,
            content = JSONObject().put("subjectName", "Bản máy chủ").put("colorHex", "#5146E5")
        )
        val invalidTaskContent = JSONObject()
            .put("subjectId", missingSubjectId)
            .put("title", "Nhiệm vụ thiếu môn")
            .put("description", "")
            .put("dueAtMillis", JSONObject.NULL)
            .put("priority", 0)
            .put("status", "TODO")
            .put("reminderMinutes", JSONObject.NULL)
            .put("steps", JSONArray())
            .put("planEntries", JSONArray())

        val error = runCatching {
            SyncRoomApplier(database).apply(
                SyncSnapshot(
                    subjects = listOf(updatedSubject),
                    tasks = listOf(RemoteTask(taskId, missingSubjectId, 1, false, invalidTaskContent))
                )
            )
        }.exceptionOrNull()

        assertTrue(error is SyncApiException.Permanent)
        assertEquals("invalid_snapshot", (error as SyncApiException.Permanent).code)
        assertEquals("Bản cục bộ", database.subjectDao().getBySyncId(localSubjectId)!!.subjectName)
        assertNull(database.taskDao().getBySyncId(taskId))
        assertEquals(0, database.syncOperationDao().pendingCount())
    }

    @Test fun aCompleteEmptySnapshotIsAValidEmptyAccount() = runBlocking {
        SyncRoomApplier(database).apply(SyncSnapshot(emptyList(), emptyList()))
        assertTrue(database.subjectDao().getAll().isEmpty())
        assertTrue(database.taskDao().getAll().isEmpty())
    }

    @Test fun conflictsKeepBothVersionsUntilAChoiceAndSaveCopyUsesNewUuid() = runBlocking {
        val subjectId = UUID.randomUUID().toString()
        repository.saveSubject(SubjectEntity(subjectName = "Bản trên máy", syncId = subjectId))
        val local = database.subjectDao().getBySyncId(subjectId)!!
        val remote = RemoteSubject(
            subjectId,
            version = 1,
            deleted = false,
            content = JSONObject().put("subjectName", "Bản máy chủ").put("colorHex", "#5146E5")
        )
        val applier = SyncRoomApplier(database)
        applier.apply(SyncSnapshot(listOf(remote), emptyList()))
        var conflict = database.syncOperationDao().forEntity("subject", subjectId).single()
        assertEquals(SyncOperationEntity.CONFLICT, conflict.state)
        assertEquals("Bản trên máy", database.subjectDao().getBySyncId(subjectId)!!.subjectName)
        assertEquals("Bản máy chủ", JSONObject(conflict.serverSnapshotJson!!)
            .getJSONObject("content").getString("subjectName"))

        SyncConflictResolver.keepLocal(database, conflict)
        conflict = database.syncOperationDao().forEntity("subject", subjectId).single()
        assertEquals(SyncOperationEntity.PENDING, conflict.state)
        assertEquals(1L, conflict.baseVersion)
        assertEquals(2L, database.subjectDao().getBySyncId(subjectId)!!.syncVersion)
        applier.apply(SyncSnapshot(listOf(remote), emptyList()))
        assertEquals("Bản trên máy", database.subjectDao().getBySyncId(subjectId)!!.subjectName)

        val deletedId = UUID.randomUUID().toString()
        repository.saveSubject(SubjectEntity(subjectName = "Cần lưu lại", syncId = deletedId))
        val deletedSnapshot = RemoteSubject(deletedId, 4, true, null)
        applier.apply(SyncSnapshot(listOf(deletedSnapshot), emptyList()))
        val deletedConflict = database.syncOperationDao().forEntity("subject", deletedId).single()
        assertEquals(SyncOperationEntity.CONFLICT, deletedConflict.state)
        SyncConflictResolver.saveAsCopy(database, deletedConflict)
        val copy = database.subjectDao().getAll().first { it.subjectName == "Cần lưu lại" }
        assertNotEquals(deletedId, copy.syncId)
        val copyOperation = database.syncOperationDao().forEntity("subject", copy.syncId).single()
        assertEquals("subject.upsert", copyOperation.operationType)
        assertEquals(0L, copyOperation.baseVersion)
        assertTrue(database.syncOperationDao().forEntity("subject", deletedId).isEmpty())
    }

    @Test fun editingAfterPermanentRejectionReplacesFailedSnapshotAtConfirmedBase() = runBlocking {
        val syncId = UUID.randomUUID().toString()
        repository.saveSubject(SubjectEntity(subjectName = "Bản sai", syncId = syncId))
        val failed = database.syncOperationDao().forEntity("subject", syncId).single()
        database.syncOperationDao().markFailed(failed.queueId, "HTTP_422_invalid_schema")

        repository.saveSubject(database.subjectDao().getBySyncId(syncId)!!.copy(subjectName = "Bản đã sửa"))

        val replacement = database.syncOperationDao().forEntity("subject", syncId).single()
        assertEquals(SyncOperationEntity.PENDING, replacement.state)
        assertEquals(0L, replacement.baseVersion)
        assertNotEquals(failed.operationId, replacement.operationId)
        assertEquals("Bản đã sửa", JSONObject(replacement.contentJson).getString("subjectName"))
        assertEquals(1L, database.subjectDao().getBySyncId(syncId)!!.syncVersion)
    }

    private fun repository(db: StudyDatabase, withOutbox: Boolean) = StudyRepository(
        database = db,
        subjectDao = db.subjectDao(),
        taskDao = db.taskDao(),
        stepDao = db.stepDao(),
        planEntryDao = db.planEntryDao(),
        syncOperationDao = if (withOutbox) db.syncOperationDao() else null
    )
}
