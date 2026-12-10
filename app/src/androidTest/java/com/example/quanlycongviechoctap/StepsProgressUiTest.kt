package com.example.quanlycongviechoctap

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.action.ViewActions.*
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.espresso.matcher.RootMatchers.isPlatformPopup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.ui.AppSection
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.equalTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StepsProgressUiTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = StudyDatabase.getDatabase(context)
    private val fixtureId = System.currentTimeMillis()
    private val title = "Kiểm thử tiến độ $fixtureId"
    private val otherTitle = "Nhiệm vụ không bước $fixtureId"

    @Before fun setup() = runBlocking {
        database.subjectDao().save(SubjectEntity(id = fixtureId, subjectName = "Kiểm thử"))
        database.taskDao().save(TaskEntity(id = fixtureId, subjectId = fixtureId,
            title = title, dueAtMillis = 0))
        database.taskDao().save(TaskEntity(id = fixtureId + 1, subjectId = fixtureId,
            title = otherTitle, dueAtMillis = 1))
    }

    @After fun cleanup() = runBlocking { database.subjectDao().deleteById(fixtureId) }

    @Test fun manageStepsAndShowProgressInListAndDetailsAfterReopening() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.openTaskProgress(fixtureId) }
            awaitText(R.id.progress_task_title, title)
            awaitText(R.id.progress_percent, "Chưa có bước · 0%")
            addStep("Đọc tài liệu")
            addStep("Làm bài tập")
            awaitText(R.id.progress_percent, "0/2 bước · 0%")
            toggleStep("Đọc tài liệu")
            awaitText(R.id.progress_percent, "1/2 bước · 50%")
            toggleStep("Làm bài tập")
            awaitText(R.id.progress_percent, "2/2 bước · 100% · Đã hoàn thành")
            toggleStep("Đọc tài liệu")
            awaitText(R.id.progress_percent, "1/2 bước · 50%")
            toggleStep("Đọc tài liệu")
            addStep("Nộp bài")
            awaitText(R.id.progress_percent, "2/3 bước · 66%")
            stepAction(R.id.step_edit, "Nộp bài")
            onView(withId(R.id.step_title_input)).perform(replaceText("Kiểm tra"), closeSoftKeyboard())
            onView(withText(R.string.action_save)).perform(click())
            stepAction(R.id.step_move_up, "Kiểm tra")
            stepAction(R.id.step_move_down, "Kiểm tra")
            stepAction(R.id.step_delete, "Kiểm tra")
            onView(withText(R.string.action_delete)).perform(click())
            awaitText(R.id.progress_percent, "2/2 bước · 100% · Đã hoàn thành")
            toggleStep("Đọc tài liệu")
            awaitText(R.id.progress_percent, "1/2 bước · 50%")
            scenario.recreate()
            awaitText(R.id.progress_task_title, title)
            awaitText(R.id.progress_percent, "1/2 bước · 50%")
            runBlocking {
                assertEquals(listOf("Đọc tài liệu", "Làm bài tập"),
                    database.stepDao().getByTask(fixtureId).map { it.title })
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.openSection(AppSection.TASKS) }
            awaitText(R.id.task_title, title)
            onView(allOf(withId(R.id.task_progress), withParent(hasDescendant(withText(title)))))
                .check(matches(withText("1/2 bước · 50%")))
            onView(withText(title)).perform(click())
            awaitText(R.id.task_detail_progress, "Tiến độ: 1/2 bước · 50%")
            onView(withText(R.string.task_manage_steps)).perform(click())
            awaitText(R.id.progress_task_title, title)
            awaitText(R.id.progress_percent, "1/2 bước · 50%")
        }
    }

    @Test fun selectAnotherTaskAndToggleManualCompletion() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.openTaskProgress(fixtureId) }
            awaitText(R.id.progress_task_title, title)
            onView(withId(R.id.progress_task_picker)).perform(click())
            onData(equalTo("$otherTitle · Kiểm thử")).inRoot(isPlatformPopup()).perform(click())
            awaitText(R.id.progress_task_title, otherTitle)
            onView(withId(R.id.manual_complete_button)).perform(scrollTo(), click())
            awaitText(R.id.progress_percent, "Chưa có bước · 100% · Đã hoàn thành")
            scenario.recreate()
            awaitText(R.id.progress_task_title, otherTitle)
            awaitText(R.id.progress_percent, "Chưa có bước · 100% · Đã hoàn thành")
            onView(withId(R.id.manual_complete_button)).perform(scrollTo(), click())
            awaitText(R.id.progress_percent, "Chưa có bước · 0%")
            onView(withId(R.id.add_step_button)).perform(scrollTo(), click())
            onView(withText(R.string.action_save)).perform(click())
            onView(withId(R.id.step_title_layout)).check(matches(hasDescendant(
                withText(R.string.step_title_required))))
            onView(withText(R.string.action_cancel)).perform(click())
        }
    }

    private fun addStep(title: String) {
        onView(withId(R.id.add_step_button)).perform(scrollTo(), click())
        onView(withId(R.id.step_title_input)).perform(replaceText(title), closeSoftKeyboard())
        onView(withText(R.string.action_save)).perform(click())
        awaitText(R.id.step_completed, title)
    }

    private fun toggleStep(title: String) {
        onView(allOf(withId(R.id.step_completed), withText(title))).perform(scrollTo(), click())
    }

    private fun stepAction(id: Int, title: String) {
        onView(allOf(withId(id), withParent(withParent(hasDescendant(withText(title))))))
            .perform(scrollTo(), click())
    }

    private fun awaitText(id: Int, text: String) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (true) {
            try {
                onView(allOf(withId(id), withText(text))).check(matches(withText(text)))
                return
            } catch (error: Throwable) {
                if (SystemClock.uptimeMillis() >= deadline) throw error
                SystemClock.sleep(50)
            }
        }
    }
}
