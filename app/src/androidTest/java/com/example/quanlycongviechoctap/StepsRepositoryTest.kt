package com.example.quanlycongviechoctap

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.TaskStatus
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class StepsRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "steps-test-${UUID.randomUUID()}.db"
    private lateinit var database: StudyDatabase
    private lateinit var repository: StudyRepository

    private fun openDatabase() {
        database = Room.databaseBuilder(context, StudyDatabase::class.java, databaseName).build()
        repository = StudyRepository(database, database.subjectDao(), database.taskDao(),
            database.stepDao(), database.planEntryDao())
    }

    @Before fun setup() = runBlocking {
        openDatabase()
        repository.saveSubject(SubjectEntity(id = 1, subjectName = "Toán"))
        repository.saveTask(TaskEntity(subjectId = 1, title = "Bài tập"))
    }

    @After fun cleanup() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test fun stepChangesSynchronizeStatusAndSurviveDatabaseReopen() = runBlocking {
        assertProgress(0, TaskStatus.TODO)
        repository.saveStep(StepEntity(taskId = 1, title = "Đọc"))
        repository.saveStep(StepEntity(taskId = 1, title = "Viết"))
        val steps = database.stepDao().getByTask(1)
        assertProgress(0, TaskStatus.TODO)
        assertFalse(repository.setTaskManuallyCompleted(1, true))
        repository.setStepCompleted(steps[0].id, true)
        assertProgress(50, TaskStatus.IN_PROGRESS)
        database.close()
        openDatabase()
        assertProgress(50, TaskStatus.IN_PROGRESS)
        repository.setStepCompleted(steps[1].id, true)
        assertProgress(100, TaskStatus.COMPLETED)
        database.close()
        openDatabase()
        assertProgress(100, TaskStatus.COMPLETED)
        repository.setStepCompleted(steps[0].id, false)
        assertProgress(50, TaskStatus.IN_PROGRESS)
        repository.setStepCompleted(steps[0].id, true)
        repository.saveStep(StepEntity(taskId = 1, title = "Nộp"))
        assertProgress(66, TaskStatus.IN_PROGRESS)
        repository.deleteStep(database.stepDao().getByTask(1).last().id)
        assertProgress(100, TaskStatus.COMPLETED)
    }

    @Test fun editsAndReorderingPreserveCompletionAndDoNotReviveDeletedSteps() = runBlocking {
        repository.saveStep(StepEntity(taskId = 1, title = "A"))
        repository.saveStep(StepEntity(taskId = 1, title = "B"))
        repository.saveStep(StepEntity(taskId = 1, title = "C"))
        val steps = database.stepDao().getByTask(1)
        repository.setStepCompleted(steps[0].id, true)
        repository.saveStep(steps[0].copy(title = "  Đã sửa  "))
        assertTrue(database.stepDao().getById(steps[0].id)!!.isCompleted)
        repository.moveStep(steps[0].id, -1)
        repository.moveStep(steps[2].id, 1)
        repository.moveStep(steps[0].id, 1)
        repository.moveStep(steps[2].id, -1)
        assertEquals(listOf("B", "C", "Đã sửa"), database.stepDao().getByTask(1).map { it.title })
        repository.deleteStep(steps[1].id)
        assertEquals(listOf(0, 1), database.stepDao().getByTask(1).map { it.position })
        repository.saveStep(steps[1].copy(title = "Stale edit"))
        repository.saveStep(StepEntity(taskId = 1, title = "   "))
        assertEquals(2, database.stepDao().getByTask(1).size)
        assertProgress(50, TaskStatus.IN_PROGRESS)
        database.close()
        openDatabase()
        assertEquals(listOf("C", "Đã sửa"), database.stepDao().getByTask(1).map { it.title })
        repository.deleteTask(1)
        assertTrue(database.stepDao().getByTask(1).isEmpty())
    }

    @Test fun manualCompletionAndStaleTaskEditorRespectLatestState() = runBlocking {
        val staleTask = database.taskDao().getById(1)!!
        assertTrue(repository.setTaskManuallyCompleted(1, true))
        repository.saveTask(staleTask.copy(title = "Sửa tiêu đề"))
        assertProgress(100, TaskStatus.COMPLETED)
        database.close()
        openDatabase()
        assertProgress(100, TaskStatus.COMPLETED)
        assertTrue(repository.setTaskManuallyCompleted(1, false))
        assertProgress(0, TaskStatus.TODO)
        repository.setTaskManuallyCompleted(1, true)
        repository.saveStep(StepEntity(taskId = 1, title = "Bước mới"))
        assertProgress(0, TaskStatus.TODO)
        val step = database.stepDao().getByTask(1).single()
        repository.setStepCompleted(step.id, true)
        repository.saveTask(staleTask)
        assertProgress(100, TaskStatus.COMPLETED)
        repository.deleteStep(step.id)
        assertProgress(100, TaskStatus.COMPLETED)
        assertTrue(repository.setTaskManuallyCompleted(1, false))
        assertProgress(0, TaskStatus.TODO)
    }

    private suspend fun assertProgress(percent: Int, status: String) {
        val summary = repository.observeTaskProgress().first().single()
        assertEquals(percent, summary.progress.percent)
        assertEquals(status, summary.task.status)
        assertEquals(status, database.taskDao().getById(1)!!.status)
    }
}
