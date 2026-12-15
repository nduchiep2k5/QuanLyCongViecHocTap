package com.example.quanlycongviechoctap

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.quanlycongviechoctap.auth.AccountSessionState
import com.example.quanlycongviechoctap.ui.AppSection
import com.example.quanlycongviechoctap.ui.account.AccountFragment
import com.example.quanlycongviechoctap.ui.home.HomeFragment
import com.example.quanlycongviechoctap.ui.subjects.SubjectsFragment
import com.example.quanlycongviechoctap.ui.tasks.TasksFragment
import com.example.quanlycongviechoctap.ui.progress.StepsProgressFragment
import com.example.quanlycongviechoctap.ui.plan.StudyPlanFragment
import com.example.quanlycongviechoctap.data.local.StudyProfile
import kotlinx.coroutines.launch

interface SectionNavigator {
    fun openSection(section: AppSection)
    fun openAccount()
    fun openStudyPlan()
    fun openTaskProgress(taskId: Long)
}

class MainActivity : AppCompatActivity(), SectionNavigator {
    private var renderedProfileKey: String? = null
    private var authResolved = false
    private var profileChangedWhileResolving = false
    private var initialNavigationShown = false

    override fun openStudyPlan() {
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragment_container, StudyPlanFragment())
            .addToBackStack("STUDY_PLAN")
            .commit()
    }

    override fun openTaskProgress(taskId: Long) {
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragment_container, StepsProgressFragment.newInstance(taskId))
            .addToBackStack(AppSection.PROGRESS.name)
            .commit()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val root = findViewById<android.view.View>(R.id.main)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val studyApplication = application as StudyApplication
        renderedProfileKey = studyApplication.profileSession.current.storageKey
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    studyApplication.profileSession.activeProfile.collect {
                        if (!authResolved) {
                            profileChangedWhileResolving =
                                profileChangedWhileResolving ||
                                    studyApplication.profileSession.current.storageKey != renderedProfileKey
                        } else {
                            resetNavigationIfProfileChanged()
                        }
                    }
                }
                launch {
                    studyApplication.accountSessionState.collect { state ->
                        if (state !is AccountSessionState.Ready) return@collect
                        authResolved = true
                        findViewById<android.view.View>(R.id.fragment_container).visibility =
                            android.view.View.VISIBLE
                        findViewById<android.view.View>(R.id.auth_loading).visibility =
                            android.view.View.GONE
                        if (savedInstanceState == null && !initialNavigationShown) {
                            showHome()
                            initialNavigationShown = true
                            if (intent.getBooleanExtra("open_reminders", false)) {
                                val notificationProfile = intent.getStringExtra("profileKey")
                                    ?: StudyProfile.GUEST_KEY
                                if (notificationProfile == studyApplication.profileSession.current.storageKey) {
                                    openSection(AppSection.REMINDERS)
                                }
                            }
                        } else if (profileChangedWhileResolving) {
                            resetNavigationIfProfileChanged()
                            profileChangedWhileResolving = false
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resetNavigationIfProfileChanged()
        (application as StudyApplication).apply {
            refreshReminders()
            syncNow(retryFailed = true)
        }
    }

    private fun resetNavigationIfProfileChanged() {
        val currentKey = (application as StudyApplication).profileSession.current.storageKey
        if (!authResolved) {
            profileChangedWhileResolving = profileChangedWhileResolving || currentKey != renderedProfileKey
            return
        }
        if (renderedProfileKey == currentKey || supportFragmentManager.isStateSaved) return
        renderedProfileKey = currentKey
        supportFragmentManager.popBackStackImmediate(
            null,
            androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
        if (supportFragmentManager.findFragmentById(R.id.fragment_container) !is HomeFragment) {
            supportFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.fragment_container, HomeFragment())
                .commit()
        }
    }

    override fun openSection(section: AppSection) {
        val destination = when (section) {
            AppSection.SUBJECTS -> SubjectsFragment()
            AppSection.TASKS -> TasksFragment()
            AppSection.PROGRESS -> StepsProgressFragment()
            AppSection.PLAN -> com.example.quanlycongviechoctap.ui.dashboard.DashboardFragment()
            AppSection.REMINDERS -> com.example.quanlycongviechoctap.ui.reminders.RemindersFragment()
        }
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragment_container, destination)
            .addToBackStack(section.name)
            .commit()
    }

    override fun openAccount() {
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragment_container, AccountFragment())
            .addToBackStack("ACCOUNT")
            .commit()
    }

    private fun showHome() {
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragment_container, HomeFragment())
            .commit()
    }
}
