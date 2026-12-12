package com.example.quanlycongviechoctap

import android.app.Application
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import com.example.quanlycongviechoctap.data.AiStudyClient
import com.example.quanlycongviechoctap.data.AiStudyService
import com.example.quanlycongviechoctap.data.StudyRepository
import com.example.quanlycongviechoctap.data.local.StudyDatabase

class StudyApplication : Application() {
    var aiStudyServiceProvider: () -> AiStudyService = { AiStudyClient() }

    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private val reminderRefresh = kotlinx.coroutines.flow.MutableStateFlow(0L)
    fun refreshReminders() { reminderRefresh.value += 1 }

    override fun onCreate() {
        super.onCreate()
        com.example.quanlycongviechoctap.reminders.ReminderNotifications.createChannel(this)
        appScope.launch {
            val scheduler = com.example.quanlycongviechoctap.reminders.ReminderScheduler(this@StudyApplication)
            combine(repository.observeAllTasks(), reminderRefresh) { tasks, _ -> tasks }
                .collect { tasks ->
                    var scheduled = false
                    while (!scheduled) {
                        try {
                            scheduler.reconcile(tasks)
                            scheduled = true
                        } catch (error: java.util.concurrent.ExecutionException) {
                            android.util.Log.w("Reminders", "Scheduling failed; retrying", error)
                            kotlinx.coroutines.delay(5_000)
                        }
                    }
                }
        }
    }

    val repository: StudyRepository by lazy {
        val database = StudyDatabase.getDatabase(this)
        StudyRepository(
            database = database,
            subjectDao = database.subjectDao(),
            taskDao = database.taskDao(),
            stepDao = database.stepDao(),
            planEntryDao = database.planEntryDao()
        )
    }
}
