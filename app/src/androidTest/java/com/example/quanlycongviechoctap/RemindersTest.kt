package com.example.quanlycongviechoctap

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.work.workDataOf
import androidx.work.testing.TestListenableWorkerBuilder
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.reminders.ReminderPolicy
import com.example.quanlycongviechoctap.reminders.ReminderNotifications
import com.example.quanlycongviechoctap.reminders.ReminderWorker
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RemindersTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val app = context.applicationContext as StudyApplication
    private val db = StudyDatabase.getDatabase(context)
    private val manager = WorkManager.getInstance(context)

    private val activeProfile get() = app.profileSession.current

    private suspend fun active(id: Long) = manager.getWorkInfosForUniqueWork(
        com.example.quanlycongviechoctap.reminders.ReminderScheduler.uniqueWorkName(activeProfile, id)
    ).get().filterNot { it.state.isFinished }
    private suspend fun awaitWork(id: Long, key: String): WorkInfo = withTimeout(10_000) {
        var result: WorkInfo? = null
        while (result == null) {
            result = active(id).singleOrNull { "schedule:$key" in it.tags }
            if (result == null) delay(50)
        }
        result
    }
    private suspend fun awaitCancelled(id: Long) = withTimeout(10_000) {
        while (active(id).isNotEmpty()) delay(50)
    }

    @Test fun homeAndNotificationOpenRemindersWithoutRequiringPermission() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.card_reminders)).perform(scrollTo(), click())
            onView(withText(R.string.reminder_upcoming)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText(R.string.reminder_overdue)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withId(R.id.reminders_back)).perform(scrollTo(), click())
            onView(withId(R.id.card_reminders)).perform(scrollTo()).check(matches(isDisplayed()))
        }
        val intent = android.content.Intent(context, MainActivity::class.java)
            .putExtra("open_reminders", true)
        ActivityScenario.launch<MainActivity>(intent).use {
            onView(withId(R.id.reminders_title)).check(matches(withText(R.string.section_reminders_title)))
            onView(withId(R.id.reminders_back)).perform(click())
            onView(withId(R.id.card_reminders)).perform(scrollTo()).check(matches(isDisplayed()))
        }
    }

    @Test fun replaceCancelCascadeAndGuardStaleWorkers() = runBlocking {
        val subjectId = System.currentTimeMillis()
        app.repository.saveSubject(SubjectEntity(id = subjectId, subjectName = "Reminder test ${UUID.randomUUID()}"))
        try {
            val id = subjectId
            var task = TaskEntity(id = id, subjectId = subjectId, title = "Reminder test",
                dueAtMillis = System.currentTimeMillis() + 172_800_000, reminderMinutes = 1440)
            // Insert directly because repository deliberately rejects edits of nonexistent IDs.
            db.taskDao().save(task)
            val first = awaitWork(id, ReminderPolicy.key(task))
            val staleKey = ReminderPolicy.key(task)
            task = task.copy(dueAtMillis = task.dueAtMillis!! + 3_600_000)
            app.repository.saveTask(task)
            val second = awaitWork(id, ReminderPolicy.key(task))
            assertNotEquals(first.id, second.id)
            val oldWork = manager.getWorkInfoById(first.id).get()
            // REPLACE may prune the cancelled request immediately.
            assertTrue(oldWork == null || oldWork.state == WorkInfo.State.CANCELLED)
            task = task.copy(reminderMinutes = 60)
            app.repository.saveTask(task)
            val third = awaitWork(id, ReminderPolicy.key(task))
            assertNotEquals(second.id, third.id)
            val worker = TestListenableWorkerBuilder<ReminderWorker>(context)
                .setInputData(workDataOf(
                    "profileKey" to activeProfile.storageKey,
                    "taskId" to id,
                    "key" to staleKey
                )).build()
            assertEquals(androidx.work.ListenableWorker.Result.success(), worker.doWork())
            assertNull(db.taskDao().getById(id)!!.notifiedReminderKey)
            app.repository.setTaskManuallyCompleted(id, true)
            awaitCancelled(id)
            app.repository.setTaskManuallyCompleted(id, false)
            awaitWork(id, ReminderPolicy.key(task))
            app.repository.saveStep(StepEntity(taskId = id, title = "Finish"))
            app.repository.setStepCompleted(db.stepDao().getByTask(id).single().id, true)
            awaitCancelled(id)
            app.repository.setStepCompleted(db.stepDao().getByTask(id).single().id, false)
            awaitWork(id, ReminderPolicy.key(task))
            app.repository.deleteTask(id)
            awaitCancelled(id)
            db.taskDao().save(task)
            awaitWork(id, ReminderPolicy.key(task))
            app.repository.deleteSubject(subjectId)
            awaitCancelled(id)
            assertNull(db.taskDao().getById(id))
            val deletedWorker = TestListenableWorkerBuilder<ReminderWorker>(context)
                .setInputData(workDataOf(
                    "profileKey" to activeProfile.storageKey,
                    "taskId" to id,
                    "key" to ReminderPolicy.key(task)
                )).build()
            assertEquals(androidx.work.ListenableWorker.Result.success(), deletedWorker.doWork())
        } finally { app.repository.deleteSubject(subjectId) }
    }

    @Test fun legacyUnscopedWorkerIsIgnoredAndProfileNamesDoNotCollide() = runBlocking {
        val guest = StudyProfile.GUEST
        val accountA = StudyProfile.forUid("p01-reminder-a")
        val accountB = StudyProfile.forUid("p01-reminder-b")
        assertNotEquals(
            com.example.quanlycongviechoctap.reminders.ReminderScheduler.uniqueWorkName(guest, 41L),
            com.example.quanlycongviechoctap.reminders.ReminderScheduler.uniqueWorkName(accountA, 41L)
        )
        assertNotEquals(
            com.example.quanlycongviechoctap.reminders.ReminderScheduler.notificationTag(accountA, 41L),
            com.example.quanlycongviechoctap.reminders.ReminderScheduler.notificationTag(accountB, 41L)
        )

        val id = System.currentTimeMillis()
        val subject = SubjectEntity(id = id, subjectName = "Legacy reminder ${UUID.randomUUID()}")
        app.repository.saveSubject(subject)
        try {
            val task = TaskEntity(
                id = id,
                subjectId = id,
                title = "Legacy worker must not run",
                dueAtMillis = System.currentTimeMillis() + 172_800_000,
                reminderMinutes = 1440
            )
            db.taskDao().save(task)
            val legacyWorker = TestListenableWorkerBuilder<ReminderWorker>(context)
                .setInputData(workDataOf("taskId" to id, "key" to ReminderPolicy.key(task)))
                .build()
            assertEquals(androidx.work.ListenableWorker.Result.success(), legacyWorker.doWork())
            assertNull(db.taskDao().getById(id)!!.notifiedReminderKey)
        } finally {
            app.repository.deleteSubject(id)
        }
    }

    @Test fun legacyAndProfileNotificationTagsAreScopedToActiveProfile() {
        val guest = StudyProfile.GUEST
        val accountA = StudyProfile.forUid("p01-notification-a")
        val accountB = StudyProfile.forUid("p01-notification-b")
        val legacyTag = "task:41"
        val guestTag = com.example.quanlycongviechoctap.reminders.ReminderScheduler.notificationTag(guest, 41L)
        val accountATag = com.example.quanlycongviechoctap.reminders.ReminderScheduler.notificationTag(accountA, 41L)
        val accountBTag = com.example.quanlycongviechoctap.reminders.ReminderScheduler.notificationTag(accountB, 41L)

        assertFalse(ReminderNotifications.shouldCancelForProfile(legacyTag, guest))
        assertTrue(ReminderNotifications.shouldCancelForProfile(legacyTag, accountA))
        assertFalse(ReminderNotifications.shouldCancelForProfile(guestTag, guest))
        assertTrue(ReminderNotifications.shouldCancelForProfile(guestTag, accountA))
        assertFalse(ReminderNotifications.shouldCancelForProfile(accountATag, accountA))
        assertTrue(ReminderNotifications.shouldCancelForProfile(accountATag, accountB))
        assertFalse(ReminderNotifications.shouldCancelForProfile("group-notice:41", accountB))
    }
}
