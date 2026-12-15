package com.example.quanlycongviechoctap.reminders

import android.content.Context
import androidx.work.*
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import java.util.concurrent.TimeUnit

/** Reconciles persisted tasks on every Room change and process start, including cascade deletes. */
class ReminderScheduler(context: Context) {
    private val manager = WorkManager.getInstance(context)

    // Called sequentially on the application IO scope. Await operations to preserve ordering.
    fun activateProfile(profile: StudyProfile) {
        manager.getWorkInfosByTag(TAG).get()
            .filterNot { it.state.isFinished }
            .filter { profileTag(profile) !in it.tags }
            .forEach { manager.cancelWorkById(it.id).result.get() }
    }

    fun reconcile(profile: StudyProfile, tasks: List<TaskEntity>) {
        val now = System.currentTimeMillis()
        val desired = tasks.filter { ReminderPolicy.eligible(it, now) }.associateBy { it.id }
        val profileTag = profileTag(profile)
        val active = manager.getWorkInfosByTag(TAG).get()
            .filter { profileTag in it.tags }
            .filterNot { it.state.isFinished }
        active.forEach { work ->
            val taskId = work.tags.firstOrNull { it.startsWith("task:") }
                ?.removePrefix("task:")?.toLongOrNull()
            val task = desired[taskId]
            if (task == null || "schedule:${ReminderPolicy.key(task)}" !in work.tags) {
                manager.cancelWorkById(work.id).result.get()
            }
        }
        desired.values.forEach { task ->
            if (active.none { "task:${task.id}" in it.tags &&
                    "schedule:${ReminderPolicy.key(task)}" in it.tags }) {
                val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                    .addTag(TAG).addTag(profileTag).addTag("task:${task.id}")
                    .addTag("schedule:${ReminderPolicy.key(task)}")
                    .setInputData(workDataOf(
                        "profileKey" to profile.storageKey,
                        "taskId" to task.id,
                        "key" to ReminderPolicy.key(task)
                    ))
                    .setInitialDelay((ReminderPolicy.reminderAt(task) - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                    .build()
                manager.enqueueUniqueWork(uniqueWorkName(profile, task.id), ExistingWorkPolicy.REPLACE, request)
                    .result.get()
            }
        }
    }
    companion object {
        const val TAG = "task-reminders"
        fun profileTag(profile: StudyProfile) = "profile:${profile.storageKey}"
        fun uniqueWorkName(profile: StudyProfile, taskId: Long) =
            "reminder:${profile.storageKey}:$taskId"
        fun notificationTag(profile: StudyProfile, taskId: Long) =
            "task-reminder:${profile.storageKey}:$taskId"
    }
}
