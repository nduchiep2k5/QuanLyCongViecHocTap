package com.example.quanlycongviechoctap

import android.app.Application
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import com.example.quanlycongviechoctap.data.AiStudyClient
import com.example.quanlycongviechoctap.data.AiStudyService
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.StudyProfileSession
import com.example.quanlycongviechoctap.reminders.ReminderNotifications
import com.example.quanlycongviechoctap.reminders.ReminderScheduler
import kotlinx.coroutines.flow.collectLatest

class StudyApplication : Application() {
    var aiStudyServiceProvider: () -> AiStudyService = { AiStudyClient() }

    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private val reminderRefresh = kotlinx.coroutines.flow.MutableStateFlow(0L)
    fun refreshReminders() { reminderRefresh.value += 1 }

    val profileSession: StudyProfileSession by lazy { StudyProfileSession.persistent(this) }
    private val repositories = mutableMapOf<String, StudyRepository>()

    /** Existing screens use the active profile. P01 starts in guest mode; P02 can attach a UID. */
    val repository: StudyRepository
        get() = repositoryFor(profileSession.current)

    fun repositoryFor(profile: StudyProfile): StudyRepository = synchronized(repositories) {
        repositories[profile.storageKey] ?: run {
            val database = StudyDatabase.getDatabase(this, profile)
            StudyRepository(
                database = database,
                subjectDao = database.subjectDao(),
                taskDao = database.taskDao(),
                stepDao = database.stepDao(),
                planEntryDao = database.planEntryDao()
            ).also { repositories[profile.storageKey] = it }
        }
    }

    fun activateProfile(profile: StudyProfile) {
        if (profileSession.current == profile) return
        profileSession.activate(profile)
        ReminderNotifications.cancelOtherProfiles(this, profile)
    }

    override fun onCreate() {
        super.onCreate()
        ReminderNotifications.createChannel(this)
        ReminderNotifications.cancelOtherProfiles(this, profileSession.current)
        appScope.launch {
            val scheduler = ReminderScheduler(this@StudyApplication)
            profileSession.activeProfile.collectLatest { profile ->
                scheduler.activateProfile(profile)
                combine(repositoryFor(profile).observeAllTasks(), reminderRefresh) { tasks, _ -> tasks }
                    .collect { tasks ->
                        var scheduled = false
                        while (!scheduled) {
                            try {
                                scheduler.reconcile(profile, tasks)
                                scheduled = true
                            } catch (error: java.util.concurrent.ExecutionException) {
                                android.util.Log.w("Reminders", "Scheduling failed; retrying", error)
                                kotlinx.coroutines.delay(5_000)
                            }
                        }
                    }
            }
        }
    }
}
