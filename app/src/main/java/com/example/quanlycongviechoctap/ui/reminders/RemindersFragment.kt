package com.example.quanlycongviechoctap.ui.reminders

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.edit
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.SectionNavigator
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.reminders.ReminderPolicy
import com.example.quanlycongviechoctap.ui.AppSection
import com.example.quanlycongviechoctap.ui.StudyViewModel
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class RemindersFragment : Fragment(R.layout.fragment_reminders) {
    private val model: StudyViewModel by activityViewModels()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        updatePermission()
        (requireActivity().application as com.example.quanlycongviechoctap.StudyApplication).refreshReminders()
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<View>(R.id.reminders_back).setOnClickListener { parentFragmentManager.popBackStack() }
        view.findViewById<View>(R.id.reminders_edit).setOnClickListener {
            (activity as? SectionNavigator)?.openSection(AppSection.TASKS)
        }
        view.findViewById<View>(R.id.reminders_permission).setOnClickListener {
            val prefs = requireContext().getSharedPreferences("reminder_permission", 0)
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(requireContext(),
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                (!prefs.getBoolean("asked", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
                prefs.edit { putBoolean("asked", true) }
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName))
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val clock = flow { while (true) { emit(System.currentTimeMillis()); delay(15_000) } }
                combine(model.tasks, model.subjects, clock) { tasks, subjects, now ->
                    Triple(ReminderPolicy.pending(tasks), subjects.associate { it.id to it.subjectName }, now)
                }.collect { (tasks, subjects, now) ->
                    render(view.findViewById(R.id.reminders_upcoming), tasks.filter { it.dueAtMillis!! > now }, subjects)
                    render(view.findViewById(R.id.reminders_overdue), tasks.filter { it.dueAtMillis!! <= now }, subjects)
                }
            }
        }
    }
    override fun onResume() { super.onResume(); updatePermission() }
    private fun updatePermission() {
        val view = view ?: return
        val manager = NotificationManagerCompat.from(requireContext())
        val enabled = manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(com.example.quanlycongviechoctap.reminders.ReminderNotifications.CHANNEL)
                ?.importance != android.app.NotificationManager.IMPORTANCE_NONE
        view.findViewById<TextView>(R.id.reminders_permission_status).setText(
            if (enabled) R.string.reminder_permission_enabled else R.string.reminder_permission_disabled)
    }
    private fun render(container: LinearLayout, tasks: List<TaskEntity>, subjects: Map<Long, String>) {
        container.removeAllViews()
        if (tasks.isEmpty()) container.addView(TextView(requireContext()).apply { setText(R.string.reminder_empty); setPadding(0, 16, 0, 16) })
        tasks.forEach { task ->
            container.addView(MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                val due = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(task.dueAtMillis!!))
                text = getString(R.string.reminder_task_row, task.title, subjects[task.subjectId].orEmpty(), due,
                    when (task.reminderMinutes) { 1440 -> getString(R.string.reminder_24h); 60 -> getString(R.string.reminder_1h); else -> getString(R.string.reminder_off) })
                isAllCaps = false
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                setOnClickListener { (activity as? SectionNavigator)?.openTaskProgress(task.id) }
            })
        }
    }
}
