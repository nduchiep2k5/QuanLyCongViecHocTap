package com.example.quanlycongviechoctap

import android.view.View
import android.widget.DatePicker
import android.widget.TimePicker
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.matcher.RootMatchers.isPlatformPopup
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.AiStudyService
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.reminders.*
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matcher
import org.hamcrest.Matchers.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import java.util.Calendar
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class FinalFlowTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = StudyDatabase.getDatabase(context)
    private val repo = (context.applicationContext as StudyApplication).repository

    @Test fun createSubjectTaskStepsSavePlanCompleteSearchAndOpenAllFiveSections() {
        val name = "Demo ${System.currentTimeMillis()}"
        val title = "Bài tập $name"
        val app = context.applicationContext as StudyApplication
        val previousAiProvider = app.aiStudyServiceProvider
        val fakeAi = InstrumentedFakeAiService()
        app.aiStudyServiceProvider = { fakeAi }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                assertEquals(5, com.example.quanlycongviechoctap.ui.AppSection.entries.size)
                onView(withId(R.id.card_subjects)).perform(scrollTo(), click())
                onView(withId(R.id.add_subject_button)).perform(click())
                onView(withId(R.id.subject_name_input)).perform(replaceText(name), closeSoftKeyboard())
                onView(withText(R.string.action_save)).perform(click())
                awaitText(R.id.subject_name, name)
                onView(withId(R.id.subjects_back)).perform(click())
                onView(withId(R.id.card_tasks)).perform(scrollTo(), click())
                onView(withId(R.id.add_task_button)).perform(click())
                onView(withId(R.id.task_subject_input)).perform(click())
                onData(equalTo(name)).inRoot(isPlatformPopup()).perform(click())
                onView(withId(R.id.task_title_input)).perform(scrollTo(), replaceText(title), closeSoftKeyboard())
                onView(withId(R.id.task_priority_input)).perform(scrollTo(), click())
                onData(equalTo(context.getString(R.string.priority_normal))).inRoot(isPlatformPopup()).perform(click())
                onView(withId(R.id.task_date_button)).perform(scrollTo(), click())
                val date = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 2) }
                onView(isAssignableFrom(DatePicker::class.java)).perform(widgetAction(DatePicker::class.java) {
                    (it as DatePicker).updateDate(date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH))
                })
                onView(withText(android.R.string.ok)).perform(click())
                onView(withId(R.id.task_time_button)).perform(scrollTo(), click())
                onView(isAssignableFrom(TimePicker::class.java)).perform(widgetAction(TimePicker::class.java) {
                    (it as TimePicker).hour = 23; it.minute = 0
                })
                onView(withText(android.R.string.ok)).perform(click())
                onView(withText(R.string.action_save)).perform(click())
                awaitText(R.id.task_title, title)
                val task = runBlocking { repo.observeAllTasks().first().single { it.title == title } }
                onView(withId(R.id.tasks_back)).perform(click())
                onView(withId(R.id.card_progress)).perform(scrollTo(), click())
                onView(withId(R.id.progress_task_picker)).perform(click())
                onData(equalTo("$title · $name")).inRoot(isPlatformPopup()).perform(click())
                onView(withId(R.id.ai_steps_button)).perform(scrollTo(), click())
                onView(withId(R.id.ai_steps_editor)).check(matches(isDisplayed()))
                onView(withId(R.id.ai_steps_editor)).perform(
                    replaceText("Phân tích yêu cầu\nThiết kế giao diện\nKiểm thử ứng dụng"),
                    closeSoftKeyboard()
                )
                onView(withText(R.string.action_save)).perform(click())
                awaitText(R.id.progress_percent, "0/3 bước · 0%")
                onView(withId(R.id.ai_steps_button)).perform(scrollTo(), click())
                onView(withText(R.string.action_cancel)).perform(click())
                assertEquals(3, runBlocking { db.stepDao().getByTask(task.id).size })
                onView(withId(R.id.ai_steps_button)).perform(scrollTo(), click())
                onView(withId(R.id.ai_steps_editor)).check(matches(isDisplayed()))
                onView(withText(R.string.action_save)).perform(click())
                awaitText(R.id.progress_percent, "0/3 bước · 0%")
                assertEquals(3, runBlocking { db.stepDao().getByTask(task.id).size })
                fakeAi.failNextBreakdown = true
                onView(withId(R.id.ai_steps_button)).perform(scrollTo(), click())
                awaitEnabled(R.id.ai_steps_button)
                assertEquals(3, runBlocking { db.stepDao().getByTask(task.id).size })
                androidx.test.espresso.Espresso.pressBack()
                onView(withId(R.id.card_plan)).perform(scrollTo(), click())
                onView(withId(R.id.dashboard_plan)).perform(scrollTo(), click())
                onView(withId(R.id.plan_task_picker)).perform(click())
                onData(equalTo("$title · $name")).inRoot(isPlatformPopup()).perform(click())
                onView(withId(R.id.plan_preview_button)).perform(scrollTo(), click())
                onView(withId(R.id.plan_save_button)).perform(scrollTo(), click())
                awaitPlan(task.id)
                onView(withId(R.id.plan_preview_button)).perform(scrollTo(), click())
                onView(withId(R.id.plan_cancel_button)).check(matches(isDisplayed())).perform(scrollTo(), click())
                assertEquals(3, runBlocking { repo.observePlanEntries(task.id).first().size })
                androidx.test.espresso.Espresso.pressBack(); androidx.test.espresso.Espresso.pressBack()
                onView(withId(R.id.card_progress)).perform(scrollTo(), click())
                scenario.onActivity { it.openTaskProgress(task.id) }
                awaitText(R.id.progress_percent, "0/3 bước · 0%")
                onView(allOf(withId(R.id.step_completed), withParent(hasDescendant(withText("Phân tích yêu cầu")))))
                    .perform(scrollTo(), click())
                awaitText(R.id.progress_percent, "1/3 bước · 33%")
                scenario.recreate()
                awaitText(R.id.progress_percent, "1/3 bước · 33%")
                scenario.onActivity { it.openSection(com.example.quanlycongviechoctap.ui.AppSection.PLAN) }
                onView(withId(R.id.dashboard_query)).perform(scrollTo(), replaceText(title), closeSoftKeyboard())
                awaitText(R.id.dashboard_result_count, "1 nhiệm vụ phù hợp")
                scenario.onActivity { it.openSection(com.example.quanlycongviechoctap.ui.AppSection.REMINDERS) }
                onView(withId(R.id.reminders_title)).check(matches(withText(R.string.section_reminders_title)))
                assertEquals(33, runBlocking { repo.observeTaskProgress().first().single { it.task.id == task.id }.progress.percent })
                assertTrue(runBlocking { repo.observePlanEntries(task.id).first().first().isCompleted })
            }
        } finally {
            app.aiStudyServiceProvider = previousAiProvider
            runBlocking { repo.observeSubjects().first().filter { it.subjectName == name }.forEach { repo.deleteSubject(it.id) } }
        }
    }

    @Test fun deniedNotificationsStillAllowDeadlineListsAndWorkerDoesNotMarkSent(): Unit = runBlocking {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        assumeTrue(context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
        val id = System.currentTimeMillis()
        repo.saveSubject(SubjectEntity(id = id, subjectName = "Denied fixture"))
        try {
            val task = TaskEntity(id = id, subjectId = id, title = "Nhắc bị từ chối", dueAtMillis = System.currentTimeMillis() + 600_000, reminderMinutes = 1440)
            db.taskDao().save(task)
            db.taskDao().save(task.copy(
                id = id + 1,
                title = "Quá hạn fixture",
                dueAtMillis = System.currentTimeMillis() - 600_000,
                syncId = java.util.UUID.randomUUID().toString()
            ))
            val worker = TestListenableWorkerBuilder<ReminderWorker>(context)
                .setInputData(workDataOf(
                    "profileKey" to (context.applicationContext as StudyApplication).profileSession.current.storageKey,
                    "taskId" to id,
                    "key" to ReminderPolicy.key(task)
                )).build()
            assertEquals(androidx.work.ListenableWorker.Result.success(), worker.doWork())
            assertNull(db.taskDao().getById(id)!!.notifiedReminderKey)
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.card_reminders)).perform(scrollTo(), click())
                awaitText(R.id.reminders_permission_status, context.getString(R.string.reminder_permission_disabled))
                awaitDescendant(R.id.reminders_upcoming, task.title)
                awaitDescendant(R.id.reminders_overdue, "Quá hạn fixture")
            }
        } finally { repo.deleteSubject(id) }
    }
    private fun widgetAction(type: Class<out View>, action: (View) -> Unit) = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(type)
        override fun getDescription() = "Set picker value"
        override fun perform(ui: UiController, view: View) { action(view); ui.loopMainThreadUntilIdle() }
    }
    private fun awaitPlan(id: Long) {
        val end = SystemClock.uptimeMillis() + 5000
        while (runBlocking { repo.observePlanEntries(id).first().size } != 3) {
            check(SystemClock.uptimeMillis() < end) { "Plan not saved" }; SystemClock.sleep(50)
        }
    }

    private class InstrumentedFakeAiService : AiStudyService {
        var failNextBreakdown = false

        override suspend fun suggestSteps(
            taskTitle: String,
            subject: String,
            description: String,
            existingSteps: List<String>
        ): List<String> {
            if (failNextBreakdown) {
                failNextBreakdown = false
                throw java.io.IOException("test-only failure")
            }
            return listOf("Phân tích yêu cầu", "Thiết kế giao diện", "Kiểm thử ứng dụng")
        }

        override suspend fun suggestPlan(
            taskTitle: String,
            today: LocalDate,
            dueDate: LocalDate,
            dailyLimit: Int,
            steps: List<StepEntity>
        ): Map<Long, LocalDate> = steps.sortedWith(compareBy(StepEntity::position, StepEntity::id))
            .mapIndexed { index, step -> step.id to today.plusDays((index / dailyLimit).toLong()) }
            .toMap()
    }
    private fun awaitText(id: Int, text: String) {
        val end = SystemClock.uptimeMillis() + 5000
        while (true) {
            try { onView(allOf(withId(id), withText(text))).check(matches(withText(text))); return }
            catch (error: Throwable) {
                if (SystemClock.uptimeMillis() >= end) throw error
                SystemClock.sleep(50)
            }
        }
    }

    private fun awaitEnabled(id: Int) {
        val end = SystemClock.uptimeMillis() + 5000
        while (true) {
            try { onView(withId(id)).check(matches(isEnabled())); return }
            catch (error: Throwable) {
                if (SystemClock.uptimeMillis() >= end) throw error
                SystemClock.sleep(50)
            }
        }
    }

    private fun awaitDescendant(parentId: Int, text: String) {
        val end = SystemClock.uptimeMillis() + 5000
        while (true) {
            try {
                onView(withId(parentId)).check(matches(hasDescendant(withSubstring(text))))
                return
            } catch (error: Throwable) {
                if (SystemClock.uptimeMillis() >= end) throw error
                SystemClock.sleep(50)
            }
        }
    }
}
