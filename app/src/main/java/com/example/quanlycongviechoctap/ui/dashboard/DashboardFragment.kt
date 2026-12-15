package com.example.quanlycongviechoctap.ui.dashboard

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.SectionNavigator
import com.example.quanlycongviechoctap.data.*
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.ui.AppSection
import com.example.quanlycongviechoctap.ui.StudyViewModel
import com.example.quanlycongviechoctap.ui.progress.formatTaskProgress
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class DashboardFragment : Fragment(R.layout.fragment_dashboard) {
    private val studyViewModel: StudyViewModel by activityViewModels()
    private val filter = MutableStateFlow(DashboardFilter())
    private var subjectOptions: List<SubjectEntity> = emptyList()
    private val priorities = listOf(null, 0, 1, 2)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            filter.value = DashboardFilter(it.getString("query").orEmpty(),
                it.getLong("subject", -1).takeIf { id -> id > 0 },
                it.getInt("priority", -1).takeIf { priority -> priority in 0..2 },
                DashboardStatus.entries.firstOrNull { status -> status.name == it.getString("status") } ?: DashboardStatus.ALL)
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", filter.value.query)
        outState.putLong("subject", filter.value.subjectId ?: -1)
        outState.putInt("priority", filter.value.priority ?: -1)
        outState.putString("status", filter.value.status.name)
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val navigator = activity as? SectionNavigator
        view.findViewById<View>(R.id.dashboard_back).setOnClickListener { parentFragmentManager.popBackStack() }
        view.findViewById<View>(R.id.dashboard_plan).setOnClickListener { navigator?.openStudyPlan() }
        view.findViewById<View>(R.id.dashboard_manage).setOnClickListener { navigator?.openSection(AppSection.TASKS) }
        view.findViewById<View>(R.id.dashboard_subjects).setOnClickListener { navigator?.openSection(AppSection.SUBJECTS) }
        val query = view.findViewById<TextInputEditText>(R.id.dashboard_query)
        query.setText(filter.value.query)
        query.doAfterTextChanged { filter.value = filter.value.copy(query = it?.toString().orEmpty()) }
        setupSpinner(view, R.id.dashboard_priority_filter,
            listOf(R.string.dashboard_all_priorities, R.string.priority_low, R.string.priority_normal, R.string.priority_high).map(::getString),
            priorities.indexOf(filter.value.priority)) { filter.value = filter.value.copy(priority = priorities[it]) }
        setupSpinner(view, R.id.dashboard_status_filter, DashboardStatus.entries.map { getString(statusLabel(it)) },
            filter.value.status.ordinal) { filter.value = filter.value.copy(status = DashboardStatus.entries[it]) }
        view.findViewById<View>(R.id.dashboard_clear).setOnClickListener {
            filter.value = DashboardFilter()
            query.setText("")
            listOf(R.id.dashboard_subject_filter, R.id.dashboard_priority_filter, R.id.dashboard_status_filter)
                .forEach { view.findViewById<Spinner>(it).setSelection(0) }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val clock = flow { while (true) { emit(System.currentTimeMillis()); delay(15_000) } }
                var previous: Pair<DashboardSummary, List<SubjectEntity>>? = null
                combine(studyViewModel.taskProgress, studyViewModel.subjects, filter, clock) { tasks, subjects, selection, now ->
                    Triple(DashboardCalculator.calculate(tasks, selection, now), subjects, now)
                }.collect { (summary, subjects, now) ->
                    if (summary to subjects != previous) {
                        updateSubjects(view, subjects)
                        render(view, summary, subjects, now)
                        previous = summary to subjects
                    }
                }
            }
        }
    }
    private fun setupSpinner(view: View, id: Int, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        view.findViewById<Spinner>(id).apply {
            isSaveEnabled = false
            onItemSelectedListener = null
            adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, labels)
            setSelection(selected.coerceAtLeast(0), false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                override fun onItemSelected(parent: AdapterView<*>?, child: View?, position: Int, rowId: Long) { onSelect(position) }
            }
        }
    }
    private fun updateSubjects(view: View, subjects: List<SubjectEntity>) {
        val spinner = view.findViewById<Spinner>(R.id.dashboard_subject_filter)
        if (subjects == subjectOptions && spinner.adapter != null) return
        subjectOptions = subjects
        val subjectId = filter.value.subjectId
        if (subjectId != null && subjects.none { it.id == subjectId }) filter.value = filter.value.copy(subjectId = null)
        val index = subjects.indexOfFirst { it.id == filter.value.subjectId } + 1
        setupSpinner(view, R.id.dashboard_subject_filter,
            listOf(getString(R.string.dashboard_all_subjects)) + subjects.map { it.subjectName }, index) {
            filter.value = filter.value.copy(subjectId = subjectOptions.getOrNull(it - 1)?.id)
        }
    }
    private fun render(view: View, summary: DashboardSummary, subjects: List<SubjectEntity>, now: Long) {
        mapOf(R.id.dashboard_pending to summary.pending, R.id.dashboard_completed to summary.completed,
            R.id.dashboard_upcoming to summary.upcoming, R.id.dashboard_overdue to summary.overdue).forEach { (id, count) ->
            view.findViewById<TextView>(id).text = getString(R.string.stat_count, count)
        }
        val empty = summary.pending + summary.completed == 0
        view.findViewById<View>(R.id.dashboard_empty).visibility = if (empty) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.dashboard_nearest_empty).visibility = if (summary.nearest.isEmpty()) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.dashboard_no_results).visibility = if (!empty && summary.results.isEmpty()) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.dashboard_result_count).text = resources.getQuantityString(
            R.plurals.dashboard_result_count,
            summary.results.size,
            summary.results.size
        )
        val subjectNames = subjects.associate { it.id to it.subjectName }
        renderRows(view.findViewById(R.id.dashboard_nearest_list), summary.nearest, subjectNames, now)
        renderRows(view.findViewById(R.id.dashboard_results), summary.results, subjectNames, now)
    }
    private fun renderRows(container: LinearLayout, items: List<TaskProgressSummary>, subjects: Map<Long, String>, now: Long) {
        container.removeAllViews()
        items.forEach { item ->
            val task = item.task
            val row = layoutInflater.inflate(R.layout.item_task, container, false)
            row.findViewById<TextView>(R.id.task_title).text = task.title
            row.findViewById<TextView>(R.id.task_subject).text = subjects[task.subjectId] ?: getString(R.string.task_subject_unknown)
            val due = task.dueAtMillis?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) }
                ?: getString(R.string.task_due_unset)
            row.findViewById<TextView>(R.id.task_due).text = getString(R.string.task_due_inline, due)
            row.findViewById<TextView>(R.id.task_priority).setText(when(task.priority) {
                0 -> R.string.priority_low; 2 -> R.string.priority_high; else -> R.string.priority_normal
            })
            val state = when {
                item.progress.isCompleted -> R.string.dashboard_completed
                DashboardCalculator.isOverdue(item, now) -> R.string.reminder_overdue
                DashboardCalculator.isUpcoming(item, now) -> R.string.reminder_upcoming
                item.progress.completedSteps > 0 -> R.string.dashboard_in_progress
                else -> R.string.dashboard_todo
            }
            row.findViewById<TextView>(R.id.task_progress).text = getString(R.string.dashboard_row_state,
                getString(state), requireContext().formatTaskProgress(item.progress))
            row.findViewById<ProgressBar>(R.id.task_progress_bar).progress = item.progress.percent
            row.findViewById<View>(R.id.task_edit).visibility = View.GONE
            row.findViewById<View>(R.id.task_delete).visibility = View.GONE
            row.setOnClickListener { (activity as? SectionNavigator)?.openTaskProgress(task.id) }
            container.addView(row)
        }
    }
    private fun statusLabel(status: DashboardStatus): Int = when(status) {
        DashboardStatus.ALL -> R.string.dashboard_all_statuses
        DashboardStatus.PENDING -> R.string.dashboard_pending
        DashboardStatus.TODO -> R.string.dashboard_todo
        DashboardStatus.IN_PROGRESS -> R.string.dashboard_in_progress
        DashboardStatus.COMPLETED -> R.string.dashboard_completed
        DashboardStatus.UPCOMING -> R.string.reminder_upcoming
        DashboardStatus.OVERDUE -> R.string.reminder_overdue
    }
}
