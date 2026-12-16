package com.example.quanlycongviechoctap

import android.os.SystemClock
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.Visibility
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.ui.AppSection
import java.util.Calendar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.equalTo
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs only with -Pandroid.testInstrumentationRunnerArguments.realAi=true and a live backend. */
@RunWith(AndroidJUnit4::class)
class AiLiveIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val app = context.applicationContext as StudyApplication
    private val repository = app.repository

    @Test fun realAiBreaksDownAndPlansTheRequestedAndroidAssignment() {
        assumeTrue(
            "Pass realAi=true only when the backend has a configured API key",
            InstrumentationRegistry.getArguments().getString("realAi") == "true"
        )
        val subjectName = "AI live ${System.currentTimeMillis()}"
        val taskTitle = "Hoàn thành bài tập lớn Android"
        var subjectId = 0L
        var taskId = 0L
        runBlocking {
            repository.saveSubject(SubjectEntity(subjectName = subjectName))
            subjectId = repository.observeSubjects().first().single { it.subjectName == subjectName }.id
            val due = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 8) }
            repository.saveTask(TaskEntity(
                subjectId = subjectId,
                title = taskTitle,
                description = "Hoàn thiện ứng dụng Android, kiểm thử và chuẩn bị báo cáo.",
                dueAtMillis = due.timeInMillis,
                priority = 2
            ))
            taskId = repository.observeTasks(subjectId).first().single().id
        }

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.openTaskProgress(taskId) }
                onView(withId(R.id.ai_steps_button)).perform(scrollTo(), click())
                waitForView(R.id.ai_steps_editor)
                onView(withId(R.id.ai_steps_editor)).check { view, _ ->
                    val titles = (view as EditText).text.lineSequence().map(String::trim)
                        .filter(String::isNotEmpty).toList()
                    assertTrue("Live AI should return 3–12 actionable steps", titles.size in 3..12)
                }
                onView(withText(R.string.action_save)).perform(click())
                waitForSteps(taskId, minimum = 3)
                val firstSavedStep = runBlocking { repository.getSteps(taskId).first() }
                assertTrue(firstSavedStep.title.isNotBlank())

                androidx.test.espresso.Espresso.pressBack()
                onView(withId(R.id.card_plan)).perform(scrollTo(), click())
                onView(withId(R.id.dashboard_plan)).perform(scrollTo(), click())
                onView(withId(R.id.plan_task_picker)).perform(click())
                onData(equalTo("$taskTitle · $subjectName"))
                    .inRoot(androidx.test.espresso.matcher.RootMatchers.isPlatformPopup())
                    .perform(click())
                onView(withId(R.id.plan_preview_button)).perform(scrollTo(), click())
                waitForView(R.id.plan_save_button)
                onView(withId(R.id.plan_save_button)).perform(scrollTo(), click())
                waitForSavedPlan(taskId)
                val stepCount = runBlocking { repository.getSteps(taskId).size }
                assertTrue("Live AI plan must include every step", runBlocking {
                    repository.observePlanEntries(taskId).first().size == stepCount
                })

                scenario.onActivity { it.openTaskProgress(taskId) }
                val completedStep = runBlocking { repository.getSteps(taskId).first() }
                onView(withText(completedStep.title)).perform(scrollTo(), click())
                waitForCompletedStep(taskId)
                scenario.onActivity { it.openSection(AppSection.REMINDERS) }
                onView(withId(R.id.reminders_title)).check(matches(isDisplayed()))
            }
        } finally {
            runBlocking { repository.deleteSubject(subjectId) }
        }
    }

    private fun waitForView(id: Int) {
        val deadline = SystemClock.uptimeMillis() + 60_000
        while (true) {
            try { onView(withId(id)).check(matches(withEffectiveVisibility(Visibility.VISIBLE))); return }
            catch (error: Throwable) {
                if (SystemClock.uptimeMillis() >= deadline) throw error
                SystemClock.sleep(100)
            }
        }
    }

    private fun waitForSteps(taskId: Long, minimum: Int) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (runBlocking { repository.getSteps(taskId).size } < minimum) {
            check(SystemClock.uptimeMillis() < deadline) { "AI steps were not saved" }
            SystemClock.sleep(100)
        }
    }

    private fun waitForSavedPlan(taskId: Long) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (runBlocking { repository.observePlanEntries(taskId).first().isEmpty() }) {
            check(SystemClock.uptimeMillis() < deadline) { "AI plan was not saved" }
            SystemClock.sleep(100)
        }
    }

    private fun waitForCompletedStep(taskId: Long) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (runBlocking { repository.getSteps(taskId).none { it.isCompleted } }) {
            check(SystemClock.uptimeMillis() < deadline) { "Step completion was not persisted" }
            SystemClock.sleep(100)
        }
    }
}
