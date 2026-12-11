package com.example.quanlycongviechoctap

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.quanlycongviechoctap.data.StudyPlanProposal
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** The two methods can also be invoked separately with an adb force-stop between them. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RestartPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = StudyDatabase.getDatabase(context)
    private val repo = (context.applicationContext as StudyApplication).repository
    private val prefs = context.getSharedPreferences("restart_test_fixture", 0)
    @Test fun aPrepare() = runBlocking {
        prefs.getLong("id", 0).takeIf { it > 0 }?.let { repo.deleteSubject(it) }
        val id = System.currentTimeMillis()
        assertTrue(prefs.edit().putLong("id", id).commit())
        repo.saveSubject(SubjectEntity(id = id, subjectName = "Restart test"))
        db.taskDao().save(TaskEntity(id = id, subjectId = id, title = "Persisted task",
            dueAtMillis = System.currentTimeMillis() + 172_800_000, reminderMinutes = 1440))
        repo.saveStep(StepEntity(taskId = id, title = "First"))
        repo.saveStep(StepEntity(taskId = id, title = "Second"))
        repo.saveStudyPlan(repo.proposeStudyPlan(id, 1) as StudyPlanProposal.Ready)
        repo.setStepCompleted(db.stepDao().getByTask(id).first().id, true)
    }
    @Test fun zVerifyAndClean() = runBlocking {
        val id = prefs.getLong("id", 0)
        assertTrue("Run aPrepare first", id > 0)
        try {
            val task = db.taskDao().getById(id)!!
            assertEquals("Persisted task", task.title)
            assertEquals(1440, task.reminderMinutes)
            assertEquals("IN_PROGRESS", task.status)
            assertEquals(listOf(true, false), db.stepDao().getByTask(id).map { it.isCompleted })
            assertEquals(50, repo.observeTaskProgress().first().single { it.task.id == id }.progress.percent)
            assertEquals(2, repo.observePlanEntries(id).first().size)
            assertTrue(repo.observePlanEntries(id).first().first().isCompleted)
        } finally { repo.deleteSubject(id); prefs.edit().clear().commit() }
    }
}
