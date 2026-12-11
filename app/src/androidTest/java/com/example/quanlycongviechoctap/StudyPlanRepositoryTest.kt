package com.example.quanlycongviechoctap

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.StudyPlanProposal
import com.example.quanlycongviechoctap.data.StudyPlanSaveResult
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudyPlanRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "study-plan-test-${UUID.randomUUID()}.db"
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 10)
    private val nowMillis = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
    private val dueAtMillis = today.plusDays(3).atTime(23, 0).atZone(zone).toInstant().toEpochMilli()

    private lateinit var database: StudyDatabase
    private lateinit var repository: StudyRepository

    private fun openDatabase() {
        database = Room.databaseBuilder(context, StudyDatabase::class.java, databaseName).build()
        repository = StudyRepository(
            database,
            database.subjectDao(),
            database.taskDao(),
            database.stepDao(),
            database.planEntryDao()
        )
    }

    @Before fun setup() = runBlocking {
        openDatabase()
        repository.saveSubject(SubjectEntity(id = 1, subjectName = "Toán"))
        repository.saveTask(
            TaskEntity(
                subjectId = 1,
                title = "Bài tập",
                dueAtMillis = dueAtMillis
            )
        )
    }

    @After fun cleanup() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test fun savedPlanSurvivesReopenReplacesOldEntriesAndTracksDeletedSteps() = runBlocking {
        repository.saveStep(StepEntity(taskId = 1, title = "Đọc"))
        repository.saveStep(StepEntity(taskId = 1, title = "Làm"))
        repository.saveStep(StepEntity(taskId = 1, title = "Đã xong"))
        val steps = database.stepDao().getByTask(1)
        repository.setStepCompleted(steps.last().id, true)

        val firstProposal = ready(repository.proposeStudyPlan(1, 2, nowMillis, zone))
        assertEquals(
            StudyPlanSaveResult.Saved(2),
            repository.saveStudyPlan(firstProposal, nowMillis)
        )
        assertEquals(
            listOf("Đọc", "Làm"),
            repository.observePlanEntries(1).first().map { it.stepTitle }
        )

        database.close()
        openDatabase()
        assertEquals(
            listOf("Đọc", "Làm"),
            repository.observePlanEntries(1).first().map { it.stepTitle }
        )

        val readStep = database.stepDao().getByTask(1).first()
        repository.deleteStep(readStep.id)
        assertEquals(listOf("Làm"), repository.observePlanEntries(1).first().map { it.stepTitle })

        repository.saveStep(StepEntity(taskId = 1, title = "Nộp"))
        val replacement = ready(repository.proposeStudyPlan(1, 1, nowMillis, zone))
        assertEquals(
            StudyPlanSaveResult.Saved(2),
            repository.saveStudyPlan(replacement, nowMillis)
        )
        assertEquals(
            listOf("Làm", "Nộp"),
            repository.observePlanEntries(1).first().map { it.stepTitle }
        )
    }

    @Test fun aStaleProposalCannotReplaceThePreviouslySavedPlan() = runBlocking {
        repository.saveStep(StepEntity(taskId = 1, title = "A"))
        repository.saveStep(StepEntity(taskId = 1, title = "B"))
        val first = ready(repository.proposeStudyPlan(1, 2, nowMillis, zone))
        repository.saveStudyPlan(first, nowMillis)

        val stale = ready(repository.proposeStudyPlan(1, 1, nowMillis, zone))
        val step = database.stepDao().getByTask(1).first()
        repository.deleteStep(step.id)

        assertEquals(
            StudyPlanSaveResult.StaleProposal,
            repository.saveStudyPlan(stale, nowMillis)
        )
        assertEquals(listOf("B"), repository.observePlanEntries(1).first().map { it.stepTitle })
    }

    @Test fun editsKeepCompletionAndDeadlineChangesInvalidateSavedPlan() = runBlocking {
        repository.saveStep(StepEntity(taskId = 1, title = "A"))
        val proposal = ready(repository.proposeStudyPlan(1, 2, nowMillis, zone))
        repository.saveStudyPlan(proposal, nowMillis)
        val step = database.stepDao().getByTask(1).single()
        repository.setStepCompleted(step.id, true)
        assertTrue(repository.observePlanEntries(1).first().single().isCompleted)
        repository.saveStep(step.copy(title = "Đổi tên", isCompleted = false))
        assertEquals("Đổi tên", repository.observePlanEntries(1).first().single().stepTitle)
        assertTrue(repository.observePlanEntries(1).first().single().isCompleted)
        val task = database.taskDao().getById(1)!!
        repository.saveTask(task.copy(title = "Đổi nhiệm vụ", status = "TODO"))
        assertEquals("COMPLETED", database.taskDao().getById(1)!!.status)
        assertEquals(1, repository.observePlanEntries(1).first().size)
        repository.saveTask(task.copy(dueAtMillis = dueAtMillis + 86_400_000))
        assertTrue(repository.observePlanEntries(1).first().isEmpty())
        assertEquals(StudyPlanSaveResult.StaleProposal, repository.saveStudyPlan(proposal, nowMillis))
    }

    @Test fun deletingTaskAndSubjectCascadesWithoutAffectingOtherSubjects() = runBlocking {
        repository.saveSubject(SubjectEntity(id = 2, subjectName = "Vật lý"))
        repository.saveTask(TaskEntity(subjectId = 2, title = "Giữ lại", dueAtMillis = dueAtMillis))
        for (taskId in listOf(1L, 2L)) {
            repository.saveStep(StepEntity(taskId = taskId, title = "Bước"))
            repository.saveStudyPlan(ready(repository.proposeStudyPlan(taskId, 2, nowMillis, zone)), nowMillis)
        }
        repository.deleteTask(1)
        assertTrue(database.stepDao().getByTask(1).isEmpty())
        assertTrue(repository.observePlanEntries(1).first().isEmpty())
        assertEquals(1, repository.observePlanEntries(2).first().size)
        repository.deleteSubject(2)
        assertTrue(repository.observeAllTasks().first().isEmpty())
        assertEquals(0, database.stepDao().observeCount().first())
        assertEquals(0, database.planEntryDao().observeCount().first())
        repository.saveTask(TaskEntity(subjectId = 2, title = "Môn đã xóa"))
        assertTrue(repository.observeAllTasks().first().isEmpty())
        try {
            database.stepDao().save(StepEntity(taskId = 999, title = "Mồ côi"))
            org.junit.Assert.fail("Foreign key must reject an orphan step")
        } catch (_: android.database.sqlite.SQLiteConstraintException) { }
    }

    private fun ready(proposal: StudyPlanProposal): StudyPlanProposal.Ready {
        assertTrue(proposal is StudyPlanProposal.Ready)
        return proposal as StudyPlanProposal.Ready
    }
}
