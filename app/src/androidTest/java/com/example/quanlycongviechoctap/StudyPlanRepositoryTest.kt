package com.example.quanlycongviechoctap

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.StudyPlanProposal
import com.example.quanlycongviechoctap.data.StudyPlanSaveResult
import com.example.quanlycongviechoctap.data.StudyPlanGenerator
import com.example.quanlycongviechoctap.data.StudyPlanDay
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

    @Test fun aiPlanDatesPersistAndRepeatedStepSaveDoesNotDuplicateRows() = runBlocking {
        val inserted = repository.saveSuggestedSteps(1, listOf("Phân tích", "Thiết kế", "Kiểm thử"))
        assertEquals(3, inserted)
        assertEquals(0, repository.saveSuggestedSteps(1, listOf("phân tích", " Thiết kế ")))
        assertEquals(3, database.stepDao().getByTask(1).size)

        val base = ready(repository.proposeStudyPlan(1, 2, nowMillis, zone))
        val steps = base.sourceSteps
        val aiProposal = StudyPlanGenerator().withAiAssignments(
            base,
            mapOf(
                steps[0].id to today.plusDays(2),
                steps[1].id to today,
                steps[2].id to today.plusDays(1)
            )
        )!!
        assertEquals(StudyPlanSaveResult.Saved(3), repository.saveStudyPlan(aiProposal, nowMillis))
        assertEquals(StudyPlanSaveResult.Saved(3), repository.saveStudyPlan(aiProposal, nowMillis))
        val saved = repository.observePlanEntries(1).first()
        assertEquals(3, saved.size)
        assertEquals(
            listOf(today, today.plusDays(1), today.plusDays(2)),
            saved.map { java.time.Instant.ofEpochMilli(it.plannedStartMillis).atZone(zone).toLocalDate() }
        )
    }

    @Test fun syncIdsStayStableAndTaskAggregateVersionAdvancesForEditsStepsAndPlans() = runBlocking {
        val subject = database.subjectDao().getById(1)!!
        val subjectSyncId = subject.syncId
        repository.saveSubject(subject.copy(subjectName = "Toán nâng cao"))
        assertEquals(subjectSyncId, database.subjectDao().getById(1)!!.syncId)
        assertEquals(1L, database.subjectDao().getById(1)!!.syncVersion)

        val originalTask = database.taskDao().getById(1)!!
        val taskSyncId = originalTask.syncId
        repository.saveTask(originalTask.copy(title = "Bài tập mới"))
        assertEquals(1L, database.taskDao().getById(1)!!.syncVersion)
        assertEquals(taskSyncId, database.taskDao().getById(1)!!.syncId)

        repository.saveStep(StepEntity(taskId = 1, title = "Đọc"))
        repository.saveStep(StepEntity(taskId = 1, title = "Làm"))
        assertEquals(3L, database.taskDao().getById(1)!!.syncVersion)
        val firstStep = database.stepDao().getByTask(1).first()
        val stepSyncId = firstStep.syncId
        repository.saveStep(firstStep.copy(title = "Đọc tài liệu"))
        assertEquals(stepSyncId, database.stepDao().getById(firstStep.id)!!.syncId)
        assertEquals(4L, database.taskDao().getById(1)!!.syncVersion)

        val proposal = ready(repository.proposeStudyPlan(1, 2, nowMillis, zone))
        assertEquals(StudyPlanSaveResult.Saved(2), repository.saveStudyPlan(proposal, nowMillis))
        assertEquals(5L, database.taskDao().getById(1)!!.syncVersion)
        assertEquals(StudyPlanSaveResult.Saved(2), repository.saveStudyPlan(proposal, nowMillis))
        assertEquals(5L, database.taskDao().getById(1)!!.syncVersion)

        val planSyncIds = database.planEntryDao().getByTask(1)
            .associate { requireNotNull(it.stepId) to it.syncId }
        val rescheduled = proposal.copy(days = proposal.sourceSteps.mapIndexed { index, step ->
            StudyPlanDay(today.plusDays(index + 1L), listOf(step))
        })
        assertEquals(StudyPlanSaveResult.Saved(2), repository.saveStudyPlan(rescheduled, nowMillis))
        assertEquals(
            planSyncIds,
            database.planEntryDao().getByTask(1).associate { requireNotNull(it.stepId) to it.syncId }
        )
        assertEquals(6L, database.taskDao().getById(1)!!.syncVersion)
        assertEquals(StudyPlanSaveResult.Saved(2), repository.saveStudyPlan(rescheduled, nowMillis))
        assertEquals(6L, database.taskDao().getById(1)!!.syncVersion)

        val planEntry = database.planEntryDao().getByTask(1).first()
        repository.deletePlanEntry(planEntry.id)
        assertEquals(7L, database.taskDao().getById(1)!!.syncVersion)
    }

    @Test fun saveRejectsDuplicateDateSectionsThatExceedTheDailyLimit() = runBlocking {
        repository.saveStep(StepEntity(taskId = 1, title = "A"))
        repository.saveStep(StepEntity(taskId = 1, title = "B"))
        repository.saveStep(StepEntity(taskId = 1, title = "C"))
        val valid = ready(repository.proposeStudyPlan(1, 2, nowMillis, zone))
        val malformed = valid.copy(days = listOf(
            StudyPlanDay(today, listOf(valid.sourceSteps[0])),
            StudyPlanDay(today, valid.sourceSteps.drop(1))
        ))
        assertEquals(
            StudyPlanSaveResult.StaleProposal,
            repository.saveStudyPlan(malformed, nowMillis)
        )
        assertTrue(repository.observePlanEntries(1).first().isEmpty())
    }

    private fun ready(proposal: StudyPlanProposal): StudyPlanProposal.Ready {
        assertTrue(proposal is StudyPlanProposal.Ready)
        return proposal as StudyPlanProposal.Ready
    }
}
