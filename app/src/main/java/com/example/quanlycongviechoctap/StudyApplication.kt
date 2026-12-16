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
import kotlinx.coroutines.flow.drop
import com.example.quanlycongviechoctap.auth.AccountSessionState
import com.example.quanlycongviechoctap.auth.FirebaseAccountSession
import com.example.quanlycongviechoctap.auth.awaitResult
import com.google.firebase.auth.FirebaseAuth

class StudyApplication : Application() {
    lateinit var firebaseAuth: FirebaseAuth
        private set
    lateinit var firebaseAccountSession: FirebaseAccountSession
        private set

    val accountSessionState
        get() = firebaseAccountSession.state

    var aiStudyServiceProvider: () -> AiStudyService = {
        AiStudyClient(tokenProvider = { forceRefresh ->
            firebaseAuth.currentUser?.getIdToken(forceRefresh)?.let { it.awaitResult().token }
        })
    }

    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private val reminderRefresh = kotlinx.coroutines.flow.MutableStateFlow(0L)
    fun refreshReminders() { reminderRefresh.value += 1 }

    fun syncNow(retryFailed: Boolean = false) {
        val uid = firebaseAuth.currentUser?.uid ?: return
        val profile = StudyProfile.forUid(uid)
        if (profileSession.current == profile) {
            if (retryFailed) {
                appScope.launch {
                    StudyDatabase.getDatabase(this@StudyApplication, profile).syncOperationDao().retryFailed()
                    com.example.quanlycongviechoctap.data.sync.SyncScheduler.enqueue(this@StudyApplication, uid)
                }
            } else {
                com.example.quanlycongviechoctap.data.sync.SyncScheduler.enqueue(this, uid)
            }
        }
    }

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
                planEntryDao = database.planEntryDao(),
                syncOperationDao = if (profile.isGuest) null else database.syncOperationDao()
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
        firebaseAuth = FirebaseAuth.getInstance()
        if (BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank()) {
            firebaseAuth.useEmulator(BuildConfig.AUTH_EMULATOR_HOST, BuildConfig.AUTH_EMULATOR_PORT)
        }
        firebaseAccountSession = FirebaseAccountSession(firebaseAuth) { uid ->
            val profile = uid?.let { StudyProfile.forUid(it) } ?: StudyProfile.GUEST
            activateProfile(profile)
            ReminderNotifications.cancelOtherProfiles(this, profile)
        }
        firebaseAccountSession.start()
        appScope.launch {
            firebaseAccountSession.state.collectLatest { state ->
                if (state is AccountSessionState.Ready && state.uid != null) syncNow(retryFailed = true)
            }
        }
        appScope.launch {
            profileSession.activeProfile.collectLatest { profile ->
                if (profile.isGuest) return@collectLatest
                repositoryFor(profile).observePendingCount().drop(1).collect { pending ->
                    if (pending > 0) syncNow()
                }
            }
        }
        ReminderNotifications.createChannel(this)
        appScope.launch {
            val scheduler = ReminderScheduler(this@StudyApplication)
            firebaseAccountSession.state.collectLatest { accountState ->
                if (accountState !is AccountSessionState.Ready) return@collectLatest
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
}
