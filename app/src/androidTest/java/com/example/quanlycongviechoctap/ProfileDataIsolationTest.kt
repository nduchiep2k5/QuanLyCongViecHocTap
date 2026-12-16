package com.example.quanlycongviechoctap

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.StudyProfileSession
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProfileDataIsolationTest {
    @Test fun guestAndAccountsUseSeparateRoomFilesWithStableIdsAndSharedLocalLongIds() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uidA = "p01-test-a-${UUID.randomUUID()}"
        val uidB = "p01-test-b-${UUID.randomUUID()}"
        val profileA = StudyProfile.forUid(uidA)
        val profileB = StudyProfile.forUid(uidB)
        val session = StudyProfileSession.forTest()
        val databaseA = StudyDatabase.getDatabase(context, profileA)
        val databaseB = StudyDatabase.getDatabase(context, profileB)
        val repositoryA = repository(databaseA)
        val repositoryB = repository(databaseB)

        try {
            assertEquals(StudyProfile.GUEST, session.current)
            session.activate(profileA)
            repositoryA.saveSubject(SubjectEntity(id = 7, subjectName = "Môn A"))
            repositoryA.saveTask(TaskEntity(
                subjectId = 7,
                title = "Nhiệm vụ A",
                dueAtMillis = System.currentTimeMillis() + 86_400_000
            ))
            val taskIdA = databaseA.taskDao().observeAll().first().single().id
            repositoryA.saveStep(StepEntity(taskId = taskIdA, title = "Bước A"))
            val uuidA = databaseA.taskDao().getById(taskIdA)!!.syncId

            session.activate(profileB)
            repositoryB.saveSubject(SubjectEntity(id = 7, subjectName = "Môn B"))
            repositoryB.saveTask(TaskEntity(
                subjectId = 7,
                title = "Nhiệm vụ B",
                dueAtMillis = System.currentTimeMillis() + 86_400_000
            ))
            val taskIdB = databaseB.taskDao().observeAll().first().single().id
            repositoryB.saveStep(StepEntity(taskId = taskIdB, title = "Bước B"))

            assertEquals(profileB, session.current)
            assertEquals(taskIdA, taskIdB)
            assertEquals("Nhiệm vụ A", databaseA.taskDao().getById(taskIdA)!!.title)
            assertEquals("Nhiệm vụ B", databaseB.taskDao().getById(taskIdB)!!.title)
            assertNotEquals(uuidA, databaseB.taskDao().getById(taskIdB)!!.syncId)
            assertEquals("Bước A", databaseA.stepDao().getByTask(taskIdA).single().title)
            assertEquals("Bước B", databaseB.stepDao().getByTask(taskIdB).single().title)
            assertTrue(profileA.databaseName != profileB.databaseName)
            assertTrue(profileA.storageKey.matches(Regex("account_[a-f0-9]{64}")))
            assertNull(session.ifActive(profileA) { "must not run in profile B" })

            val originalSyncId = databaseA.subjectDao().getById(7)!!.syncId
            repositoryA.saveSubject(SubjectEntity(id = 7, subjectName = "Môn A đã sửa"))
            assertEquals(originalSyncId, databaseA.subjectDao().getById(7)!!.syncId)
            assertEquals("Môn B", databaseB.subjectDao().getById(7)!!.subjectName)
            assertEquals(1, databaseA.taskDao().observeCount().first())
            assertEquals(1, databaseB.taskDao().observeCount().first())
        } finally {
            StudyDatabase.closeDatabase(profileA)
            StudyDatabase.closeDatabase(profileB)
            context.deleteDatabase(profileA.databaseName)
            context.deleteDatabase(profileB.databaseName)
        }
    }

    private fun repository(database: StudyDatabase) = StudyRepository(
        database = database,
        subjectDao = database.subjectDao(),
        taskDao = database.taskDao(),
        stepDao = database.stepDao(),
        planEntryDao = database.planEntryDao()
    )
}
