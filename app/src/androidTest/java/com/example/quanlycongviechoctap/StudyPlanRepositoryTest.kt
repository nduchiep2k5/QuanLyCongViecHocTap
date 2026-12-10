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

    private fun ready(proposal: StudyPlanProposal): StudyPlanProposal.Ready {
        assertTrue(proposal is StudyPlanProposal.Ready)
        return proposal as StudyPlanProposal.Ready
    }
}
