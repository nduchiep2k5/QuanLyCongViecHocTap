package com.example.quanlycongviechoctap

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.quanlycongviechoctap.ui.AppSection
import com.example.quanlycongviechoctap.ui.home.HomeFragment
import com.example.quanlycongviechoctap.ui.subjects.SubjectsFragment
import com.example.quanlycongviechoctap.ui.tasks.TasksFragment
import com.example.quanlycongviechoctap.ui.progress.StepsProgressFragment
import com.example.quanlycongviechoctap.ui.plan.StudyPlanFragment

interface SectionNavigator {
    fun openSection(section: AppSection)
    fun openStudyPlan()
    fun openTaskProgress(taskId: Long)
}

class MainActivity : AppCompatActivity(), SectionNavigator {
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

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.fragment_container, HomeFragment())
                .commit()
            if (intent.getBooleanExtra("open_reminders", false)) openSection(AppSection.REMINDERS)
        }
    }

    override fun onResume() {
        super.onResume()
        (application as StudyApplication).refreshReminders()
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
}
