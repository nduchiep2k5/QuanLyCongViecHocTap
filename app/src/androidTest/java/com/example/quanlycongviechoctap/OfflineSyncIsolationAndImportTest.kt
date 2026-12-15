package com.example.quanlycongviechoctap

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.sync.LegacyDataImporter
import com.example.quanlycongviechoctap.data.sync.RemoteSubject
import com.example.quanlycongviechoctap.data.sync.RemoteTask
import com.example.quanlycongviechoctap.data.sync.SyncSnapshot
import com.example.quanlycongviechoctap.data.sync.SyncConflictResolver
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineSyncIsolationAndImportTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun accountOutboxSurvivesRestartAndIsScopedToUid() = runBlocking {
        val profileA = StudyProfile.forUid("offline-a-${UUID.randomUUID()}")
        val profileB = StudyProfile.forUid("offline-b-${UUID.randomUUID()}")
        val databaseA = StudyDatabase.getDatabase(context, profileA)
        val databaseB = StudyDatabase.getDatabase(context, profileB)
        try {
            val repositoryA = StudyRepository(
                databaseA, databaseA.subjectDao(), databaseA.taskDao(), databaseA.stepDao(),
                databaseA.planEntryDao(), databaseA.syncOperationDao()
            )
            repositoryA.saveSubject(SubjectEntity(subjectName = "Chỉ A"))
            val subjectOp = databaseA.syncOperationDao().forEntity(
                com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity.SUBJECT,
                databaseA.subjectDao().getAll().single().syncId
            ).single()
            assertEquals(1, databaseA.syncOperationDao().pendingCount())
            assertEquals(0, databaseB.syncOperationDao().pendingCount())
            val operationId = subjectOp.operationId

            StudyDatabase.closeDatabase(profileA)
            val reopenedA = StudyDatabase.getDatabase(context, profileA)
            assertEquals(1, reopenedA.syncOperationDao().pendingCount())
            assertEquals(operationId, reopenedA.syncOperationDao().forEntity(
                "subject", reopenedA.subjectDao().getAll().single().syncId
            ).single().operationId)
            assertEquals(0, databaseB.syncOperationDao().pendingCount())
        } finally {
            StudyDatabase.closeDatabase(profileA)
            StudyDatabase.closeDatabase(profileB)
            context.deleteDatabase(profileA.databaseName)
            context.deleteDatabase(profileB.databaseName)
        }
    }

    @Test fun guestImportResumesAfterRestartAndDeletesSourceOnlyAfterAckAndVerification() = runBlocking {
        val app = context.applicationContext as StudyApplication
        val profileA = StudyProfile.forUid("offline-import-a-${UUID.randomUUID()}")
        val profileB = StudyProfile.forUid("offline-import-b-${UUID.randomUUID()}")
        val guest = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        val accountName = "import-${UUID.randomUUID()}.db"
        var account = Room.databaseBuilder(context, StudyDatabase::class.java, accountName).build()
        try {
            val guestRepository = StudyRepository(
                guest, guest.subjectDao(), guest.taskDao(), guest.stepDao(), guest.planEntryDao()
            )
            guestRepository.saveSubject(SubjectEntity(subjectName = "Hóa học"))
            val guestSubject = guest.subjectDao().getAll().single()
            guestRepository.saveTask(
                TaskEntity(
                    subjectId = guestSubject.id,
                    title = "Bài thực hành",
                    dueAtMillis = System.currentTimeMillis() + 5 * 86_400_000L
                )
            )
            val guestTask = guest.taskDao().getAll().single()
            guestRepository.saveStep(StepEntity(taskId = guestTask.id, title = "Chuẩn bị"))
            val guestStep = guest.stepDao().getByTask(guestTask.id).single()
            guest.planEntryDao().save(
                PlanEntryEntity(
                    taskId = guestTask.id,
                    plannedStartMillis = 1000,
                    plannedEndMillis = 2000,
                    note = "Lịch cũ",
                    stepId = guestStep.id
                )
            )

            account.syncStateDao().ensure()
            account.syncStateDao().save(SyncStateEntity(initialPullCompleted = true))
            account.subjectDao().save(SubjectEntity(id = 40, subjectName = "Đã có trên A"))
            LegacyDataImporter.defer(account)
            assertEquals(1, guest.subjectDao().getAll().size)
            assertEquals(1, guest.taskDao().getAll().size)
            val start = LegacyDataImporter.start(app, profileA, account, guest)
            assertEquals(2, start.operationCount)
            assertEquals(2, start.expectedCount)
            val copiedSubject = account.subjectDao().getBySyncId(guestSubject.syncId)!!
            val copiedTask = account.taskDao().getBySyncId(guestTask.syncId)!!
            assertNotEquals(guestSubject.id, copiedSubject.id)
            assertEquals(copiedSubject.id, copiedTask.subjectId)
            val copiedStep = account.stepDao().getByTask(copiedTask.id).single()
            val copiedPlan = account.planEntryDao().getByTask(copiedTask.id).single()
            assertEquals(copiedTask.id, copiedPlan.taskId)
            assertEquals(copiedStep.id, copiedPlan.stepId)
            assertEquals(1, guest.subjectDao().getAll().size)
            assertEquals(2, account.syncOperationDao().forImport(start.importId).size)

            account.close()
            account = Room.databaseBuilder(context, StudyDatabase::class.java, accountName).build()
            var state = account.legacyImportStateDao().get()!!
            assertEquals(start.importId, state.importId)
            assertEquals(LegacyImportStateEntity.VERIFYING, state.status)
            val operations = account.syncOperationDao().forImport(start.importId)
            assertEquals(2, operations.size)
            account.withTransaction {
                operations.forEach { account.syncOperationDao().acknowledge(it.queueId) }
                state = state.copy(acknowledgedOperationCount = 2)
                account.legacyImportStateDao().save(state)
            }

            val remoteSubjects = operations.filter { it.entityType == "subject" }.map {
                RemoteSubject(it.syncId, 1, false, JSONObject(it.contentJson))
            }
            val remoteTasks = operations.filter { it.entityType == "task" }.map {
                val content = JSONObject(it.contentJson)
                RemoteTask(it.syncId, content.getString("subjectId"), 1, false, content)
            }
            val snapshot = SyncSnapshot(remoteSubjects, remoteTasks)
            LegacyDataImporter.finalizeIfVerified(app, profileA, account, snapshot, guest)
            assertEquals(LegacyImportStateEntity.COMPLETE, account.legacyImportStateDao().get()!!.status)
            assertTrue(guest.subjectDao().getAll().isEmpty())
            assertTrue(guest.taskDao().getAll().isEmpty())
            assertEquals(profileA.storageKey, guest.legacyTransferClaimDao()
                .find(guestSubject.syncId, "subject")!!.ownerProfileKey)

            val accountB = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
            try {
                accountB.syncStateDao().ensure()
                accountB.syncStateDao().save(SyncStateEntity(initialPullCompleted = true))
                val importB = LegacyDataImporter.start(app, profileB, accountB, guest)
                assertEquals(0, importB.expectedCount)
                assertTrue(accountB.subjectDao().getAll().isEmpty())
                assertTrue(accountB.taskDao().getAll().isEmpty())
            } finally {
                accountB.close()
            }
        } finally {
            account.close()
            guest.close()
            context.deleteDatabase(accountName)
            context.deleteFile("$accountName-wal")
            context.deleteFile("$accountName-shm")
        }
    }

    @Test fun deletedImportedTaskCanBeConfirmedAsCopyAndStillCompleteTransfer() = runBlocking {
        val app = context.applicationContext as StudyApplication
        val profile = StudyProfile.forUid("offline-import-copy-${UUID.randomUUID()}")
        val guest = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        val account = Room.inMemoryDatabaseBuilder(context, StudyDatabase::class.java).build()
        try {
            val repository = StudyRepository(
                guest, guest.subjectDao(), guest.taskDao(), guest.stepDao(), guest.planEntryDao()
            )
            repository.saveSubject(SubjectEntity(subjectName = "Lịch sử"))
            val subject = guest.subjectDao().getAll().single()
            repository.saveTask(TaskEntity(subjectId = subject.id, title = "Đọc bài"))
            val task = guest.taskDao().getAll().single()
            repository.saveStep(StepEntity(taskId = task.id, title = "Ghi chú"))
            account.syncStateDao().ensure()
            account.syncStateDao().save(SyncStateEntity(initialPullCompleted = true))

            val start = LegacyDataImporter.start(app, profile, account, guest)
            val operations = account.syncOperationDao().forImport(start.importId)
            val subjectOp = operations.single { it.entityType == SyncOperationEntity.SUBJECT }
            var state = account.legacyImportStateDao().get()!!
            account.syncOperationDao().acknowledge(subjectOp.queueId)
            state = state.copy(acknowledgedOperationCount = 1)
            account.legacyImportStateDao().save(state)

            val taskOp = operations.single { it.entityType == SyncOperationEntity.TASK }
            val tombstone = JSONObject()
                .put("syncId", task.syncId)
                .put("subjectId", subject.syncId)
                .put("version", 1)
                .put("deleted", true)
                .put("content", JSONObject.NULL)
            account.syncOperationDao().markConflict(
                taskOp.queueId, tombstone.toString(), 1L, "entity_deleted"
            )
            SyncConflictResolver.saveAsCopy(
                account,
                taskOp.copy(
                    state = SyncOperationEntity.CONFLICT,
                    serverSnapshotJson = tombstone.toString(),
                    serverVersion = 1L
                )
            )
            val copiedTask = account.taskDao().getAll().single()
            assertNotEquals(task.syncId, copiedTask.syncId)
            val copyOperation = account.syncOperationDao().forImport(start.importId).single()
            assertEquals(copiedTask.syncId, copyOperation.syncId)
            account.syncOperationDao().acknowledge(copyOperation.queueId)
            state = account.legacyImportStateDao().get()!!
            account.legacyImportStateDao().save(state.copy(acknowledgedOperationCount = 2))

            val remoteSubject = RemoteSubject(
                subject.syncId, 1, false, JSONObject(subjectOp.contentJson)
            )
            val content = JSONObject(copyOperation.contentJson)
            val remoteTask = RemoteTask(
                copiedTask.syncId, content.getString("subjectId"), 1, false, content
            )
            LegacyDataImporter.finalizeIfVerified(
                app, profile, account, SyncSnapshot(listOf(remoteSubject), listOf(remoteTask)), guest
            )
            assertEquals(LegacyImportStateEntity.COMPLETE, account.legacyImportStateDao().get()!!.status)
            assertTrue(guest.subjectDao().getAll().isEmpty())
            assertTrue(guest.taskDao().getAll().isEmpty())
            assertEquals(profile.storageKey, guest.legacyTransferClaimDao()
                .find(task.syncId, SyncOperationEntity.TASK)!!.ownerProfileKey)
        } finally {
            account.close()
            guest.close()
        }
    }
}
