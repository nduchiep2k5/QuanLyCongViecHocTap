package com.example.quanlycongviechoctap.ui.progress

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import android.text.InputType
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.data.TaskProgressSummary
import com.example.quanlycongviechoctap.ui.ProfileBoundStepSuggestions
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.ui.StudyViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class StepsProgressFragment : Fragment() {
    private val studyViewModel: StudyViewModel by activityViewModels()

    private lateinit var taskContent: View
    private lateinit var noTasksMessage: TextView
    private lateinit var taskPicker: MaterialAutoCompleteTextView
    private lateinit var taskTitle: TextView
    private lateinit var taskSubject: TextView
    private lateinit var taskDue: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var progressPercent: TextView
    private lateinit var manualCompleteButton: MaterialButton
    private lateinit var addStepButton: MaterialButton
    private lateinit var aiStepsButton: MaterialButton
    private lateinit var stepList: LinearLayout
    private lateinit var stepsEmptyMessage: TextView

    private var taskSummaries: List<TaskProgressSummary> = emptyList()
    private var subjects: List<SubjectEntity> = emptyList()
    private var selectedTaskId: Long? = null
    private var selectedStepsJob: Job? = null
    private var aiStepsJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTaskId = (savedInstanceState ?: arguments)?.getLong(SELECTED_TASK_ID)
            ?.takeIf { it > 0L }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selectedTaskId?.let { outState.putLong(SELECTED_TASK_ID, it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_steps_progress, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        taskContent = view.findViewById(R.id.progress_task_content)
        noTasksMessage = view.findViewById(R.id.progress_no_tasks)
        taskPicker = view.findViewById(R.id.progress_task_picker)
        taskTitle = view.findViewById(R.id.progress_task_title)
        taskSubject = view.findViewById(R.id.progress_task_subject)
        taskDue = view.findViewById(R.id.progress_task_due)
        progressBar = view.findViewById(R.id.progress_bar)
        progressPercent = view.findViewById(R.id.progress_percent)
        manualCompleteButton = view.findViewById(R.id.manual_complete_button)
        addStepButton = view.findViewById(R.id.add_step_button)
        aiStepsButton = view.findViewById(R.id.ai_steps_button)
        stepList = view.findViewById(R.id.progress_steps_list)
        stepsEmptyMessage = view.findViewById(R.id.progress_steps_empty)

        view.findViewById<TextView>(R.id.progress_back).setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        addStepButton.setOnClickListener { showStepEditor() }
        aiStepsButton.setOnClickListener { requestAiSteps() }
        taskPicker.setOnItemClickListener { _, _, position, _ ->
            taskSummaries.getOrNull(position)?.let { selectTask(it.task.id) }
        }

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
        selectedStepsJob?.cancel()
        selectedStepsJob = null
        aiStepsJob?.cancel()
        aiStepsJob = null
        super.onDestroyView()
    }

    private fun renderTaskChoices(
        summaries: List<TaskProgressSummary>,
        allSubjects: List<SubjectEntity>
    ) {
        taskSummaries = summaries
        subjects = allSubjects
        noTasksMessage.visibility = if (summaries.isEmpty()) View.VISIBLE else View.GONE
        taskContent.visibility = if (summaries.isEmpty()) View.GONE else View.VISIBLE
        if (summaries.isEmpty()) {
            selectedStepsJob?.cancel()
            selectedStepsJob = null
            return
        }

        val subjectNames = allSubjects.associateBy(SubjectEntity::id)
        taskPicker.setAdapter(
            ArrayAdapter(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                summaries.map { taskOptionLabel(it.task, subjectNames[it.task.subjectId]) }
            )
        )

        val selected = summaries.firstOrNull { it.task.id == selectedTaskId } ?: summaries.first()
        taskPicker.setText(taskOptionLabel(selected.task, subjectNames[selected.task.subjectId]), false)
        if (selected.task.id != selectedTaskId || selectedStepsJob == null) {
            selectTask(selected.task.id)
        } else {
            renderSelectedTask()
        }
    }

    private fun selectTask(taskId: Long) {
        if (selectedTaskId == taskId && selectedStepsJob != null) {
            renderSelectedTask()
            return
        }
        selectedTaskId = taskId
        aiStepsJob?.cancel()
        aiStepsButton.isEnabled = true
        aiStepsButton.setText(R.string.progress_ai_steps)
        selectedStepsJob?.cancel()
        selectedStepsJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                studyViewModel.observeSteps(taskId).collect { steps ->
                    renderSteps(steps)
                    renderSelectedTask()
                }
            }
        }
        renderSteps(emptyList())
        renderSelectedTask()
    }

    private fun requestAiSteps() {
        val taskId = selectedTaskId ?: return
        if (aiStepsJob?.isActive == true) return
        aiStepsButton.isEnabled = false
        aiStepsButton.setText(R.string.ai_generating)
        aiStepsJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val suggestions = studyViewModel.suggestTaskSteps(taskId)
                if (selectedTaskId == taskId && view != null) showAiStepReview(taskId, suggestions)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (selectedTaskId == taskId && view != null) {
                    Toast.makeText(requireContext(), R.string.ai_request_failed, Toast.LENGTH_LONG).show()
                }
            } finally {
                if (selectedTaskId == taskId && view != null) {
                    aiStepsButton.isEnabled = true
                    aiStepsButton.setText(R.string.progress_ai_steps)
                }
            }
        }
    }

    private fun showAiStepReview(taskId: Long, suggestions: ProfileBoundStepSuggestions) {
        val editor = EditText(requireContext()).apply {
            id = R.id.ai_steps_editor
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 5
            maxLines = 12
            setText(suggestions.titles.joinToString("\n"))
            setSelection(text.length)
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.ai_steps_review_title)
            .setMessage(R.string.ai_steps_review_help)
            .setView(editor)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val titles = editor.text.toString().lineSequence().map(String::trim)
                    .filter(String::isNotEmpty).toList()
                if (titles.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.ai_steps_empty, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (titles.any { it.length > 180 }) {
                    Toast.makeText(requireContext(), R.string.ai_step_too_long, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val save = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                save.isEnabled = false
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val inserted = studyViewModel.saveSuggestedSteps(
                            taskId,
                            suggestions.copy(titles = titles)
                        )
                        dialog.dismiss()
                        Toast.makeText(
                            requireContext(),
                            if (inserted > 0) getString(R.string.ai_steps_saved, inserted)
                            else getString(R.string.ai_steps_no_new),
                            Toast.LENGTH_LONG
                        ).show()
                    } catch (_: Exception) {
                        save.isEnabled = true
                        Toast.makeText(requireContext(), R.string.ai_local_save_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun renderSelectedTask() {
        val summary = taskSummaries.firstOrNull { it.task.id == selectedTaskId } ?: return
        val task = summary.task
        val subjectName = subjects.firstOrNull { it.id == task.subjectId }?.subjectName
            ?: getString(R.string.task_subject_unknown)

        taskPicker.setText(
            taskOptionLabel(task, subjects.firstOrNull { it.id == task.subjectId }), false
        )
        taskTitle.text = task.title
        taskSubject.text = getString(R.string.progress_task_subject, subjectName)
        taskDue.text = getString(R.string.progress_task_due, formatDateTime(task.dueAtMillis))
        progressBar.progress = summary.progress.percent
        progressPercent.text = requireContext().formatTaskProgress(summary.progress)

        manualCompleteButton.visibility =
            if (summary.progress.hasSteps) View.GONE else View.VISIBLE
        manualCompleteButton.setText(
            if (summary.progress.isCompleted) {
                R.string.progress_manual_reset
            } else {
                R.string.progress_manual_complete
            }
        )
        manualCompleteButton.setOnClickListener {
            studyViewModel.setTaskManuallyCompleted(task.id, !summary.progress.isCompleted)
        }
    }

    private fun renderSteps(steps: List<StepEntity>) {
        stepList.removeAllViews()
        stepsEmptyMessage.visibility = if (steps.isEmpty()) View.VISIBLE else View.GONE
        if (steps.isEmpty()) return

        steps.forEachIndexed { index, step ->
            val item = layoutInflater.inflate(R.layout.item_step, stepList, false)
            val completedCheckBox = item.findViewById<CheckBox>(R.id.step_completed)
            completedCheckBox.text = step.title
            completedCheckBox.setOnCheckedChangeListener(null)
            completedCheckBox.isChecked = step.isCompleted
            completedCheckBox.setOnCheckedChangeListener { _, checked ->
                studyViewModel.setStepCompleted(step.id, checked)
            }

            val moveUp = item.findViewById<TextView>(R.id.step_move_up)
            val moveDown = item.findViewById<TextView>(R.id.step_move_down)
            moveUp.isEnabled = index > 0
            moveDown.isEnabled = index < steps.lastIndex
            moveUp.alpha = if (moveUp.isEnabled) 1f else 0.35f
            moveDown.alpha = if (moveDown.isEnabled) 1f else 0.35f
            moveUp.setOnClickListener { studyViewModel.moveStep(step.id, -1) }
            moveDown.setOnClickListener { studyViewModel.moveStep(step.id, 1) }
            item.findViewById<TextView>(R.id.step_edit).setOnClickListener {
                showStepEditor(step)
            }
            item.findViewById<TextView>(R.id.step_delete).setOnClickListener {
                confirmStepDeletion(step)
            }
            stepList.addView(item)
        }
    }

    private fun showStepEditor(step: StepEntity? = null) {
        val taskId = selectedTaskId ?: return
        val dialogView = layoutInflater.inflate(R.layout.dialog_step, null)
        val titleLayout = dialogView.findViewById<TextInputLayout>(R.id.step_title_layout)
        val titleInput = dialogView.findViewById<TextInputEditText>(R.id.step_title_input)
        titleInput.setText(step?.title.orEmpty())
        titleInput.doAfterTextChanged {
            if (!it.isNullOrBlank()) titleLayout.error = null
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (step == null) R.string.step_add_title else R.string.step_edit_title)
            .setView(dialogView)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = titleInput.text?.toString().orEmpty().trim()
                if (title.isEmpty()) {
                    titleLayout.error = getString(R.string.step_title_required)
                    return@setOnClickListener
                }

                val saved = studyViewModel.saveStep(
                    StepEntity(
                        id = step?.id ?: 0L,
                        taskId = taskId,
                        title = title
                    )
                )
                if (saved) dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun confirmStepDeletion(step: StepEntity) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.step_delete_title)
            .setMessage(getString(R.string.step_delete_message, step.title))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                studyViewModel.deleteStep(step.id)
            }
            .show()
    }

    private fun taskOptionLabel(task: TaskEntity, subject: SubjectEntity?): String =
        getString(
            R.string.progress_task_option,
            task.title,
            subject?.subjectName ?: getString(R.string.task_subject_unknown)
        )

    private fun formatDateTime(millis: Long?): String = millis?.let {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(it))
    } ?: getString(R.string.task_due_unset)
    companion object {
        private const val SELECTED_TASK_ID = "selected_task_id"

        fun newInstance(taskId: Long) = StepsProgressFragment().apply {
            arguments = Bundle().apply { putLong(SELECTED_TASK_ID, taskId) }
        }
    }
}
