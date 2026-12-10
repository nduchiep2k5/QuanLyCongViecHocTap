package com.example.quanlycongviechoctap

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.*
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.equalTo
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DashboardUiTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = StudyDatabase.getDatabase(context)
    private val repository = (context.applicationContext as StudyApplication).repository
    private val id = System.currentTimeMillis()
    private val prefix = "Tổng quan $id"
    private var stepId = 0L
    private var firstStepId = 0L
    @Before fun setup() = runBlocking {
        repository.saveSubject(SubjectEntity(id = id, subjectName = prefix))
        db.taskDao().save(TaskEntity(id = id, subjectId = id, title = "$prefix Đồ án", priority = 2,
            dueAtMillis = System.currentTimeMillis() + 3_600_000))
        db.taskDao().save(TaskEntity(id = id + 1, subjectId = id, title = "$prefix Bài tập", priority = 0,
            dueAtMillis = System.currentTimeMillis() - 3_600_000))
        repository.saveStep(StepEntity(taskId = id, title = "Đọc tài liệu"))
        repository.saveStep(StepEntity(taskId = id, title = "Hoàn tất"))
        firstStepId = db.stepDao().getByTask(id).first().id
        stepId = db.stepDao().getByTask(id).last().id
    }
    @After fun cleanup() = runBlocking { repository.deleteSubject(id) }

    @Test fun countsReactToStepAndManualCompletionAndFiltersSurviveRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.card_plan)).perform(scrollTo(), click())
            val initial = runBlocking { DashboardCalculator.calculate(repository.observeTaskProgress().first(), DashboardFilter(), System.currentTimeMillis()) }
            assertCounts(initial)
            runBlocking { repository.setStepCompleted(firstStepId, true) }
            assertCounts(initial) // One of two steps: still pending and due soon.
            runBlocking { repository.setStepCompleted(stepId, true) }
            assertCounts(initial.copy(pending = initial.pending - 1, completed = initial.completed + 1, upcoming = initial.upcoming - 1))
            runBlocking { repository.setTaskManuallyCompleted(id + 1, true) }
            assertCounts(initial.copy(pending = initial.pending - 2, completed = initial.completed + 2,
                upcoming = initial.upcoming - 1, overdue = initial.overdue - 1))
            runBlocking { repository.setStepCompleted(stepId, false) }
            assertCounts(initial.copy(pending = initial.pending - 1, completed = initial.completed + 1, overdue = initial.overdue - 1))
            onView(withId(R.id.dashboard_query)).perform(scrollTo(), replaceText("tong quan $id"), closeSoftKeyboard())
            awaitText(R.id.dashboard_result_count, "2 nhiệm vụ phù hợp")
            onView(withId(R.id.dashboard_subject_filter)).perform(scrollTo(), click())
            onData(equalTo(prefix)).perform(click())
            onView(withId(R.id.dashboard_priority_filter)).perform(scrollTo(), click())
            onData(equalTo(context.getString(R.string.priority_high))).perform(click())
            awaitText(R.id.dashboard_result_count, "1 nhiệm vụ phù hợp")
            scenario.recreate()
            awaitText(R.id.dashboard_query, "tong quan $id")
            awaitText(R.id.dashboard_result_count, "1 nhiệm vụ phù hợp")
            onView(withId(R.id.dashboard_status_filter)).perform(scrollTo(), click())
            onData(equalTo(context.getString(R.string.dashboard_completed))).perform(click())
            awaitText(R.id.dashboard_result_count, "0 nhiệm vụ phù hợp")
            onView(withId(R.id.dashboard_no_results)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withId(R.id.dashboard_plan)).perform(scrollTo(), click())
            onView(withId(R.id.plan_back)).perform(click())
            awaitText(R.id.dashboard_result_count, "0 nhiệm vụ phù hợp")
            onView(withId(R.id.dashboard_back)).perform(scrollTo(), click())
            onView(withId(R.id.card_plan)).perform(scrollTo()).check(matches(isDisplayed()))
        }
    }
    private fun assertCounts(summary: DashboardSummary) {
        awaitText(R.id.dashboard_pending, summary.pending.toString())
        awaitText(R.id.dashboard_completed, summary.completed.toString())
        awaitText(R.id.dashboard_upcoming, summary.upcoming.toString())
        awaitText(R.id.dashboard_overdue, summary.overdue.toString())
    }
    private fun awaitText(id: Int, text: String) {
        val deadline = SystemClock.uptimeMillis() + 5000
        while (true) {
            try { onView(withId(id)).check(matches(withText(text))); return }
            catch (error: AssertionError) {
                if (SystemClock.uptimeMillis() >= deadline) throw error
                SystemClock.sleep(50)
            }
        }
    }
}
