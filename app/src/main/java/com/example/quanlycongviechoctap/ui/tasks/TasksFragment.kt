package com.example.quanlycongviechoctap.ui.tasks

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import androidx.core.content.edit
import android.text.format.DateFormat as AndroidDateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.SectionNavigator
import com.example.quanlycongviechoctap.ui.progress.formatTaskProgress
import com.example.quanlycongviechoctap.data.TaskProgressSummary
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.ui.StudyViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class TasksFragment : Fragment() {
    private val notificationPermission = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        (requireActivity().application as com.example.quanlycongviechoctap.StudyApplication).refreshReminders()
        if (!granted) android.widget.Toast.makeText(requireContext(),
            R.string.reminder_permission_disabled, android.widget.Toast.LENGTH_LONG).show()
    }
    private val studyViewModel: StudyViewModel by activityViewModels()

    private lateinit var taskList: LinearLayout
    private lateinit var emptyState: View
    private lateinit var taskScroll: View
    private lateinit var addTaskButton: MaterialButton
    private lateinit var emptyMessage: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_tasks, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        taskList = view.findViewById(R.id.task_list)
        emptyState = view.findViewById(R.id.tasks_empty_state)
        taskScroll = view.findViewById(R.id.tasks_scroll)
        addTaskButton = view.findViewById(R.id.add_task_button)
        emptyMessage = view.findViewById(R.id.tasks_empty_message)

        view.findViewById<TextView>(R.id.tasks_back).setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        addTaskButton.setOnClickListener {
            showTaskEditor(subjects = studyViewModel.subjects.value)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(studyViewModel.taskProgress, studyViewModel.subjects) { progress, subjects ->
                    progress to subjects
                }.collect { (progress, subjects) ->
                    renderTasks(progress, subjects)
                }
            }
        }
    }

    private fun renderTasks(
        summaries: List<TaskProgressSummary>,
        subjects: List<SubjectEntity>
    ) {
        taskList.removeAllViews()
        addTaskButton.isEnabled = subjects.isNotEmpty()

        val hasSubjects = subjects.isNotEmpty()
        emptyMessage.setText(
            when {
                !hasSubjects -> R.string.tasks_need_subject
                else -> R.string.tasks_empty_message
            }
        )
        emptyState.visibility = if (summaries.isEmpty()) View.VISIBLE else View.GONE
        taskScroll.visibility = if (summaries.isEmpty()) View.GONE else View.VISIBLE

        val subjectsById = subjects.associateBy(SubjectEntity::id)
        summaries.forEach { summary ->
            val task = summary.task
            val subject = subjectsById[task.subjectId]
            val item = layoutInflater.inflate(R.layout.item_task, taskList, false)
            item.findViewById<TextView>(R.id.task_title).text = task.title
            item.findViewById<TextView>(R.id.task_subject).text =
                subject?.subjectName ?: getString(R.string.task_subject_unknown)
            item.findViewById<TextView>(R.id.task_due).text =
                getString(R.string.task_due_inline, formatDateTime(task.dueAtMillis))
            item.findViewById<TextView>(R.id.task_priority).text =
                getString(priorityLabel(task.priority))
            item.findViewById<TextView>(R.id.task_progress).text =
                requireContext().formatTaskProgress(summary.progress)
            item.findViewById<ProgressBar>(R.id.task_progress_bar).progress =
                summary.progress.percent

            item.setOnClickListener {
                showTaskDetails(
                    summary,
                    subject?.subjectName ?: getString(R.string.task_subject_unknown)
                )
            }
            item.findViewById<TextView>(R.id.task_edit).setOnClickListener {
                showTaskEditor(task, subjects)
            }
            item.findViewById<TextView>(R.id.task_delete).setOnClickListener {
                confirmTaskDeletion(task)
            }
            taskList.addView(item)
        }
    }

    private fun showTaskEditor(
        task: TaskEntity? = null,
        subjects: List<SubjectEntity>
    ) {
        if (subjects.isEmpty()) return

        val dialogView = layoutInflater.inflate(R.layout.dialog_task, null)
        val subjectLayout = dialogView.findViewById<TextInputLayout>(R.id.task_subject_layout)
        val subjectInput =
            dialogView.findViewById<MaterialAutoCompleteTextView>(R.id.task_subject_input)
        val titleLayout = dialogView.findViewById<TextInputLayout>(R.id.task_title_layout)
        val titleInput = dialogView.findViewById<TextInputEditText>(R.id.task_title_input)
        val descriptionInput =
            dialogView.findViewById<TextInputEditText>(R.id.task_description_input)
        val priorityLayout = dialogView.findViewById<TextInputLayout>(R.id.task_priority_layout)
        val priorityInput =
            dialogView.findViewById<MaterialAutoCompleteTextView>(R.id.task_priority_input)
        val dateButton = dialogView.findViewById<MaterialButton>(R.id.task_date_button)
        val timeButton = dialogView.findViewById<MaterialButton>(R.id.task_time_button)
        val dateError = dialogView.findViewById<TextView>(R.id.task_date_error)
        val timeError = dialogView.findViewById<TextView>(R.id.task_time_error)

        val reminderInput = dialogView.findViewById<android.widget.Spinner>(R.id.task_reminder_input)
        val reminderOptions = listOf<Int?>(null, 1440, 60)
        reminderInput.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.reminder_off), getString(R.string.reminder_24h), getString(R.string.reminder_1h)))
        reminderInput.setSelection(reminderOptions.indexOf(task?.reminderMinutes).coerceAtLeast(0))

        var selectedSubjectId: Long? = task?.subjectId
        val subjectNames = subjects.map(SubjectEntity::subjectName)
        subjectInput.setAdapter(
            ArrayAdapter(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                subjectNames
            )
        )
        val selectedSubject = subjects.firstOrNull { it.id == selectedSubjectId }
        subjectInput.setText(selectedSubject?.subjectName.orEmpty(), false)
        subjectInput.setOnItemClickListener { _, _, position, _ ->
            selectedSubjectId = subjects.getOrNull(position)?.id
            subjectLayout.error = null
        }
        subjectInput.doAfterTextChanged { text ->
            selectedSubjectId = subjects.firstOrNull {
                it.subjectName == text?.toString()
            }?.id
            if (selectedSubjectId != null) subjectLayout.error = null
        }

        titleInput.setText(task?.title.orEmpty())
        titleInput.doAfterTextChanged {
            if (!it.isNullOrBlank()) titleLayout.error = null
        }
        descriptionInput.setText(task?.description.orEmpty())

        val priorityLabels = listOf(
            getString(R.string.priority_low),
            getString(R.string.priority_normal),
            getString(R.string.priority_high)
        )
        var selectedPriority = task?.priority?.takeIf { it in priorityLabels.indices } ?: -1
        priorityInput.setAdapter(
            ArrayAdapter(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                priorityLabels
            )
        )
        priorityInput.setText(priorityLabels.getOrNull(selectedPriority).orEmpty(), false)
        priorityInput.setOnItemClickListener { _, _, position, _ ->
            selectedPriority = position
            priorityLayout.error = null
        }

        var selectedDate = task?.dueAtMillis?.let { millis ->
            Calendar.getInstance().apply { timeInMillis = millis }
        }
        var selectedHour = selectedDate?.get(Calendar.HOUR_OF_DAY)
        var selectedMinute = selectedDate?.get(Calendar.MINUTE)

        fun refreshDateAndTimeButtons() {
            dateButton.text = selectedDate?.let {
                DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
                    .format(it.time)
            } ?: getString(R.string.task_due_date)
            timeButton.text = if (selectedHour != null && selectedMinute != null) {
                String.format(Locale.getDefault(), "%02d:%02d", selectedHour, selectedMinute)
            } else {
                getString(R.string.task_due_time)
            }
        }
        refreshDateAndTimeButtons()

        dateButton.setOnClickListener {
            val initialDate = selectedDate ?: Calendar.getInstance()
            DatePickerDialog(
                requireContext(),
                { _, year, month, dayOfMonth ->
                    selectedDate = Calendar.getInstance().apply {
                        timeInMillis = selectedDate?.timeInMillis ?: System.currentTimeMillis()
                        set(Calendar.YEAR, year)
                        set(Calendar.MONTH, month)
                        set(Calendar.DAY_OF_MONTH, dayOfMonth)
                    }
                    refreshDateAndTimeButtons()
                    dateError.visibility = View.GONE
                },
                initialDate.get(Calendar.YEAR),
                initialDate.get(Calendar.MONTH),
                initialDate.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        timeButton.setOnClickListener {
            val now = Calendar.getInstance()
            TimePickerDialog(
                requireContext(),
                { _, hourOfDay, minute ->
                    selectedHour = hourOfDay
                    selectedMinute = minute
                    refreshDateAndTimeButtons()
                    timeError.visibility = View.GONE
                },
                selectedHour ?: now.get(Calendar.HOUR_OF_DAY),
                selectedMinute ?: now.get(Calendar.MINUTE),
                AndroidDateFormat.is24HourFormat(requireContext())
            ).show()
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (task == null) R.string.task_add_title else R.string.task_edit_title)
            .setView(dialogView)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                var isValid = true

                if (selectedSubjectId == null) {
                    subjectLayout.error = getString(R.string.task_subject_required)
                    isValid = false
                }
                if (titleInput.text.isNullOrBlank()) {
                    titleLayout.error = getString(R.string.task_title_required)
                    isValid = false
                }
                if (selectedPriority !in priorityLabels.indices) {
                    priorityLayout.error = getString(R.string.task_priority_required)
                    isValid = false
                }
                if (selectedDate == null) {
                    dateError.setText(R.string.task_due_date_required)
                    dateError.visibility = View.VISIBLE
                    isValid = false
                }
                if (selectedHour == null || selectedMinute == null) {
                    timeError.setText(R.string.task_due_time_required)
                    timeError.visibility = View.VISIBLE
                    isValid = false
                }
                if (!isValid) return@setOnClickListener

                val dueAtMillis = Calendar.getInstance().apply {
                    timeInMillis = selectedDate!!.timeInMillis
                    set(Calendar.HOUR_OF_DAY, selectedHour!!)
                    set(Calendar.MINUTE, selectedMinute!!)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val saved = studyViewModel.saveTask(
                    TaskEntity(
                        id = task?.id ?: 0L,
                        subjectId = selectedSubjectId!!,
                        title = titleInput.text?.toString().orEmpty(),
                        description = descriptionInput.text?.toString().orEmpty(),
                        dueAtMillis = dueAtMillis,
                        priority = selectedPriority,
                        status = task?.status ?: "TODO",
                        reminderMinutes = reminderOptions[reminderInput.selectedItemPosition]
                    )
                )
                if (saved) {
                    dialog.dismiss()
                    if (reminderOptions[reminderInput.selectedItemPosition] != null && android.os.Build.VERSION.SDK_INT >= 33 &&
                        androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        val prefs = requireContext().getSharedPreferences("reminder_permission", 0)
                        if (!prefs.getBoolean("asked", false)) {
                            prefs.edit { putBoolean("asked", true) }
                            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else android.widget.Toast.makeText(requireContext(), R.string.reminder_permission_disabled, android.widget.Toast.LENGTH_LONG).show()
                    }
                } else {
                    titleLayout.error = getString(R.string.task_title_required)
                }
            }
        }
        dialog.show()
    }

    private fun showTaskDetails(summary: TaskProgressSummary, subjectName: String) {
        val task = summary.task
        val details = layoutInflater.inflate(R.layout.dialog_task_details, null)
        details.findViewById<TextView>(R.id.task_detail_subject).text =
            getString(R.string.task_detail_subject, subjectName)
        details.findViewById<TextView>(R.id.task_detail_priority).text =
            getString(R.string.task_detail_priority, getString(priorityLabel(task.priority)))
        details.findViewById<TextView>(R.id.task_detail_due).text =
            getString(R.string.task_detail_due, formatDateTime(task.dueAtMillis))
        details.findViewById<TextView>(R.id.task_detail_progress).text =
            getString(R.string.task_detail_progress, requireContext().formatTaskProgress(summary.progress))
        details.findViewById<TextView>(R.id.task_detail_description).text =
            task.description.ifBlank { getString(R.string.task_no_description) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(task.title)
            .setView(details)
            .setNeutralButton(R.string.task_manage_steps) { _, _ ->
                (activity as? SectionNavigator)?.openTaskProgress(task.id)
            }
            .setPositiveButton(R.string.action_close, null)
            .show()
    }

    private fun confirmTaskDeletion(task: TaskEntity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.task_delete_title)
            .setMessage(getString(R.string.task_delete_message, task.title))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                studyViewModel.deleteTask(task.id)
            }
            .show()
    }

    private fun priorityLabel(priority: Int): Int = when (priority) {
        0 -> R.string.priority_low
        2 -> R.string.priority_high
        else -> R.string.priority_normal
    }

    private fun formatDateTime(millis: Long?): String = millis?.let {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(it))
    } ?: getString(R.string.task_due_unset)
}
