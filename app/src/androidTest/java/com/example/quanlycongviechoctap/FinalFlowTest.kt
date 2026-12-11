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

@RunWith(AndroidJUnit4::class)
class FinalFlowTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = StudyDatabase.getDatabase(context)
    private val repo = (context.applicationContext as StudyApplication).repository

    @Test fun createSubjectTaskStepsSavePlanCompleteSearchAndOpenAllFiveSections() {
        val name = "Demo ${System.currentTimeMillis()}"
        val title = "Bài tập $name"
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
                for (step in listOf("Đọc tài liệu", "Làm bài")) {
                    onView(withId(R.id.add_step_button)).perform(scrollTo(), click())
                    onView(withId(R.id.step_title_input)).perform(replaceText(step), closeSoftKeyboard())
                    onView(withText(R.string.action_save)).perform(click())
                }
                awaitText(R.id.progress_percent, "0/2 bước · 0%")
                androidx.test.espresso.Espresso.pressBack()
                onView(withId(R.id.card_plan)).perform(scrollTo(), click())
                onView(withId(R.id.dashboard_plan)).perform(scrollTo(), click())
                onView(withId(R.id.plan_task_picker)).perform(click())
                onData(equalTo("$title · $name")).inRoot(isPlatformPopup()).perform(click())
                onView(withId(R.id.plan_preview_button)).perform(scrollTo(), click())
                onView(withId(R.id.plan_save_button)).perform(scrollTo(), click())
                awaitPlan(task.id)
                androidx.test.espresso.Espresso.pressBack(); androidx.test.espresso.Espresso.pressBack()
                onView(withId(R.id.card_progress)).perform(scrollTo(), click())
                scenario.onActivity { it.openTaskProgress(task.id) }
                awaitText(R.id.progress_percent, "0/2 bước · 0%")
                onView(allOf(withId(R.id.step_completed), withParent(hasDescendant(withText("Đọc tài liệu")))))
                    .perform(scrollTo(), click())
                awaitText(R.id.progress_percent, "1/2 bước · 50%")
                scenario.recreate()
                awaitText(R.id.progress_percent, "1/2 bước · 50%")
                scenario.onActivity { it.openSection(com.example.quanlycongviechoctap.ui.AppSection.PLAN) }
                onView(withId(R.id.dashboard_query)).perform(scrollTo(), replaceText(title), closeSoftKeyboard())
                awaitText(R.id.dashboard_result_count, "1 nhiệm vụ phù hợp")
                scenario.onActivity { it.openSection(com.example.quanlycongviechoctap.ui.AppSection.REMINDERS) }
                onView(withId(R.id.reminders_title)).check(matches(withText(R.string.section_reminders_title)))
                assertEquals(50, runBlocking { repo.observeTaskProgress().first().single { it.task.id == task.id }.progress.percent })
                assertTrue(runBlocking { repo.observePlanEntries(task.id).first().first().isCompleted })
            }
        } finally {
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
            db.taskDao().save(task.copy(id = id + 1, title = "Quá hạn fixture", dueAtMillis = System.currentTimeMillis() - 600_000))
            val worker = TestListenableWorkerBuilder<ReminderWorker>(context)
                .setInputData(workDataOf("taskId" to id, "key" to ReminderPolicy.key(task))).build()
            assertEquals(androidx.work.ListenableWorker.Result.success(), worker.doWork())
            assertNull(db.taskDao().getById(id)!!.notifiedReminderKey)
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.card_reminders)).perform(scrollTo(), click())
                awaitText(R.id.reminders_permission_status, context.getString(R.string.reminder_permission_disabled))
                onView(withId(R.id.reminders_upcoming)).check(matches(hasDescendant(withSubstring(task.title))))
                onView(withId(R.id.reminders_overdue)).check(matches(hasDescendant(withSubstring("Quá hạn fixture"))))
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
        while (runBlocking { repo.observePlanEntries(id).first().size } != 2) {
            check(SystemClock.uptimeMillis() < end) { "Plan not saved" }; SystemClock.sleep(50)
        }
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
}
