package com.example.quanlycongviechoctap.ui.plan

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.data.StudyPlanDay
import com.example.quanlycongviechoctap.data.StudyPlanGenerator
import com.example.quanlycongviechoctap.data.StudyPlanProposal
import com.example.quanlycongviechoctap.data.StudyPlanSaveResult
import com.example.quanlycongviechoctap.data.TaskProgressSummary
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryWithStep
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.ui.StudyViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import java.text.NumberFormat
import java.text.ParsePosition
import java.util.Locale
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.Instant
import java.util.Date

class StudyPlanFragment : Fragment() {
    private val studyViewModel: StudyViewModel by activityViewModels()

    private lateinit var planContent: View
    private lateinit var noTasksMessage: TextView
    private lateinit var taskPicker: MaterialAutoCompleteTextView
    private lateinit var taskTitle: TextView
    private lateinit var taskDue: TextView
    private lateinit var dailyLimitPicker: MaterialAutoCompleteTextView
    private lateinit var statusMessage: TextView
    private lateinit var previewHeading: TextView
    private lateinit var previewDays: LinearLayout
    private lateinit var saveButton: MaterialButton
    private lateinit var previewButton: MaterialButton
    private lateinit var cancelButton: MaterialButton
    private lateinit var savedEmptyMessage: TextView
    private lateinit var savedDays: LinearLayout

    private var taskSummaries: List<TaskProgressSummary> = emptyList()
    private var subjects: List<SubjectEntity> = emptyList()
    private var selectedTaskId: Long? = null
    private var selectedPlanJob: Job? = null
    private var previewJob: Job? = null
    private var currentProposal: StudyPlanProposal.Ready? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTaskId = savedInstanceState?.getLong(SELECTED_TASK_ID)?.takeIf { it > 0L }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selectedTaskId?.let { outState.putLong(SELECTED_TASK_ID, it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_study_plan, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        planContent = view.findViewById(R.id.plan_content)
        noTasksMessage = view.findViewById(R.id.plan_no_tasks)
        taskPicker = view.findViewById(R.id.plan_task_picker)
        taskTitle = view.findViewById(R.id.plan_task_title)
        taskDue = view.findViewById(R.id.plan_task_due)
        dailyLimitPicker = view.findViewById(R.id.plan_daily_limit_picker)
        statusMessage = view.findViewById(R.id.plan_status_message)
        previewHeading = view.findViewById(R.id.plan_preview_heading)
        previewDays = view.findViewById(R.id.plan_preview_days)
        saveButton = view.findViewById(R.id.plan_save_button)
        previewButton = view.findViewById(R.id.plan_preview_button)
        cancelButton = view.findViewById(R.id.plan_cancel_button)
        savedEmptyMessage = view.findViewById(R.id.plan_saved_empty)
        savedDays = view.findViewById(R.id.plan_saved_days)

        view.findViewById<TextView>(R.id.plan_back).setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        dailyLimitPicker.setAdapter(
            ArrayAdapter(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                (StudyPlanGenerator.MIN_STEPS_PER_DAY..StudyPlanGenerator.MAX_STEPS_PER_DAY)
                    .map { NumberFormat.getIntegerInstance(Locale.getDefault()).format(it) }
            )
        )
        dailyLimitPicker.setText(
            NumberFormat.getIntegerInstance(Locale.getDefault())
                .format(StudyPlanGenerator.DEFAULT_STEPS_PER_DAY),
            false
        )
        dailyLimitPicker.setOnItemClickListener { _, _, _, _ -> clearProposal() }
        taskPicker.setOnItemClickListener { _, _, position, _ ->
            taskSummaries.getOrNull(position)?.let { selectTask(it.task.id) }
        }
        previewButton.setOnClickListener { createPreview() }
        saveButton.setOnClickListener { saveCurrentProposal() }
        cancelButton.setOnClickListener { clearProposal() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(studyViewModel.taskProgress, studyViewModel.subjects) { summaries, allSubjects ->
                    summaries to allSubjects
                }.collect { (summaries, allSubjects) ->
                    renderTaskChoices(summaries, allSubjects)
                }
            }
        }
    }

    override fun onDestroyView() {
        selectedPlanJob?.cancel()
        selectedPlanJob = null
        previewJob?.cancel()
        previewJob = null
        super.onDestroyView()
    }

    private fun renderTaskChoices(
        summaries: List<TaskProgressSummary>,
        allSubjects: List<SubjectEntity>
    ) {
        taskSummaries = summaries
        subjects = allSubjects
        noTasksMessage.visibility = if (summaries.isEmpty()) View.VISIBLE else View.GONE
        planContent.visibility = if (summaries.isEmpty()) View.GONE else View.VISIBLE

        if (summaries.isEmpty()) {
            selectedPlanJob?.cancel()
            selectedPlanJob = null
            currentProposal = null
            return
        }

        val subjectsById = allSubjects.associateBy(SubjectEntity::id)
        taskPicker.setAdapter(
            ArrayAdapter(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                summaries.map { taskOptionLabel(it.task, subjectsById[it.task.subjectId]) }
            )
        )

        val selected = summaries.firstOrNull { it.task.id == selectedTaskId } ?: summaries.first()
        taskPicker.setText(
            taskOptionLabel(selected.task, subjectsById[selected.task.subjectId]),
            false
        )
        if (selected.task.id != selectedTaskId || selectedPlanJob == null) {
            selectTask(selected.task.id)
        } else {
            renderSelectedTask()
        }
    }

    private fun selectTask(taskId: Long) {
        if (selectedTaskId == taskId && selectedPlanJob != null) {
            renderSelectedTask()
            return
        }
        selectedTaskId = taskId
        clearProposal()
        previewJob?.cancel()
        previewButton.isEnabled = true
        previewButton.setText(R.string.plan_preview_action)
        selectedPlanJob?.cancel()
        selectedPlanJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                studyViewModel.observePlanEntries(taskId).collect(::renderSavedPlan)
            }
        }
        renderSelectedTask()
        renderSavedPlan(emptyList())
    }

    private fun renderSelectedTask() {
        val summary = taskSummaries.firstOrNull { it.task.id == selectedTaskId } ?: return
        taskTitle.text = summary.task.title
        taskDue.text = getString(
            R.string.plan_task_due,
            formatDateTime(summary.task.dueAtMillis)
        )
        val subjectsById = subjects.associateBy(SubjectEntity::id)
        taskPicker.setText(
            taskOptionLabel(summary.task, subjectsById[summary.task.subjectId]),
            false
        )
    }

    private fun createPreview() {
        val taskId = selectedTaskId ?: return
        if (previewJob?.isActive == true) return
        val maxStepsPerDay = parseDailyLimit()
        if (maxStepsPerDay == null) {
            showStatus(R.string.plan_invalid_limit)
            return
        }

        clearProposal()
        previewButton.isEnabled = false
        previewButton.setText(R.string.plan_ai_generating)
        showStatus(R.string.plan_ai_generating, isError = false)
        previewJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val proposal = studyViewModel.proposeStudyPlan(taskId, maxStepsPerDay)
                if (selectedTaskId == taskId && view != null) renderProposal(proposal)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (selectedTaskId == taskId && view != null) showStatus(R.string.ai_request_failed)
            } finally {
                if (selectedTaskId == taskId && view != null) {
                    previewButton.isEnabled = true
                    previewButton.setText(R.string.plan_preview_action)
                }
            }
        }
    }

    private fun renderProposal(proposal: StudyPlanProposal) {
        currentProposal = proposal as? StudyPlanProposal.Ready
        previewDays.removeAllViews()
        previewHeading.visibility = View.GONE
        previewDays.visibility = View.GONE
        saveButton.visibility = View.GONE
        cancelButton.visibility = View.GONE
        statusMessage.visibility = View.GONE

        when (proposal) {
            is StudyPlanProposal.Ready -> {
                previewHeading.visibility = View.VISIBLE
                previewDays.visibility = View.VISIBLE
                saveButton.visibility = View.VISIBLE
                cancelButton.visibility = View.VISIBLE
                renderPlanDays(
                    previewDays,
                    proposal.days.map { day ->
                        day.dateLabel(proposal.zoneId) to day.steps.map { it.title }
                    }
                )
            }

            is StudyPlanProposal.InvalidDailyLimit -> showStatus(R.string.plan_invalid_limit)
            StudyPlanProposal.TaskNotFound -> showStatus(R.string.plan_task_missing)
            StudyPlanProposal.NoRemainingSteps -> showStatus(R.string.plan_no_remaining_steps)
            StudyPlanProposal.NoDueDate -> showStatus(R.string.plan_no_due_date)
            is StudyPlanProposal.Overdue -> showStatus(
                R.string.plan_overdue,
                formatDateTime(proposal.dueAtMillis)
            )
            is StudyPlanProposal.NotEnoughDays -> showStatus(
                R.plurals.plan_not_enough_days,
                proposal.availableDays,
                proposal.availableDays,
                proposal.capacity,
                proposal.stepCount,
                parseDailyLimit() ?: StudyPlanGenerator.DEFAULT_STEPS_PER_DAY
            )
        }
    }

    private fun saveCurrentProposal() {
        val proposal = currentProposal ?: return
        if (!saveButton.isEnabled) return
        saveButton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            when (studyViewModel.saveStudyPlan(proposal)) {
                is StudyPlanSaveResult.Saved -> {
                    currentProposal = null
                    previewHeading.visibility = View.GONE
                    previewDays.visibility = View.GONE
                    saveButton.visibility = View.GONE
                    cancelButton.visibility = View.GONE
                    showStatus(R.string.plan_saved, isError = false)
                }

                StudyPlanSaveResult.StaleProposal -> {
                    currentProposal = null
                    previewHeading.visibility = View.GONE
                    previewDays.visibility = View.GONE
                    saveButton.visibility = View.GONE
                    cancelButton.visibility = View.GONE
                    showStatus(R.string.plan_stale)
                }

                StudyPlanSaveResult.TaskNotFound -> {
                    currentProposal = null
                    showStatus(R.string.plan_task_missing)
                }
            }
            saveButton.isEnabled = true
        }
    }

    private fun clearProposal() {
        currentProposal = null
        if (!::previewHeading.isInitialized) return
        previewHeading.visibility = View.GONE
        previewDays.removeAllViews()
        previewDays.visibility = View.GONE
        saveButton.visibility = View.GONE
        cancelButton.visibility = View.GONE
        statusMessage.visibility = View.GONE
    }

    private fun parseDailyLimit(): Int? {
        val text = dailyLimitPicker.text?.toString().orEmpty()
        val position = ParsePosition(0)
        val parsed = NumberFormat.getIntegerInstance(Locale.getDefault()).parse(text, position)
            ?: return null
        return parsed.toInt().takeIf { position.index == text.length }
    }

    private fun showStatus(
        messageRes: Int,
        vararg formatArgs: Any,
        isError: Boolean = true
    ) {
        statusMessage.text = if (messageRes == R.plurals.plan_not_enough_days) {
            resources.getQuantityString(messageRes, formatArgs[0] as Int, *formatArgs)
        } else {
            getString(messageRes, *formatArgs)
        }
        val color = if (isError) R.color.danger else R.color.brand_primary
        statusMessage.setTextColor(ContextCompat.getColor(requireContext(), color))
        statusMessage.visibility = View.VISIBLE
    }

    private fun renderSavedPlan(entries: List<PlanEntryWithStep>) {
        savedDays.removeAllViews()
        savedEmptyMessage.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        if (entries.isEmpty()) return

        val groups = entries.groupBy { entry ->
            Instant.ofEpochMilli(entry.plannedStartMillis)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate()
        }
        renderPlanDays(
            savedDays,
            groups.map { (date, dayEntries) ->
                DateFormat.getDateInstance(DateFormat.FULL)
                    .format(Date(date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())) to
                    dayEntries.map { getString(if (it.isCompleted) R.string.plan_step_done else R.string.plan_step_pending, it.stepTitle) }
            }
        )
    }

    private fun renderPlanDays(
        container: LinearLayout,
        days: List<Pair<String, List<String>>>
    ) {
        container.removeAllViews()
        days.forEach { (dateLabel, stepTitles) ->
            val item = layoutInflater.inflate(R.layout.item_plan_day, container, false)
            item.findViewById<TextView>(R.id.plan_day_date).text = dateLabel
            val stepList = item.findViewById<LinearLayout>(R.id.plan_day_steps)
            stepTitles.forEach { title ->
                val label = TextView(requireContext()).apply {
                    text = getString(R.string.plan_step_item, title)
                    setTextColor(ContextCompat.getColor(requireContext(), R.color.ink))
                    textSize = 15f
                    setPadding(0, 3, 0, 3)
                }
                stepList.addView(label)
            }
            container.addView(item)
        }
    }

    private fun taskOptionLabel(task: TaskEntity, subject: SubjectEntity?): String =
        getString(
            R.string.progress_task_option,
            task.title,
            subject?.subjectName ?: getString(R.string.task_subject_unknown)
        )

    private fun formatDateTime(millis: Long?): String = millis?.let {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
    } ?: getString(R.string.task_due_unset)

    private fun StudyPlanDay.dateLabel(zoneId: java.time.ZoneId): String {
        val millis = date.atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
        return DateFormat.getDateInstance(DateFormat.FULL).format(Date(millis))
    }

    companion object {
        private const val SELECTED_TASK_ID = "selected_task_id"
    }
}
