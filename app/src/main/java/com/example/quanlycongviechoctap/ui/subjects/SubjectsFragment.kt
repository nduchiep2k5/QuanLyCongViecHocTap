package com.example.quanlycongviechoctap.ui.subjects

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.ui.StudyViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

class SubjectsFragment : Fragment() {
    private val studyViewModel: StudyViewModel by activityViewModels()

    private lateinit var subjectList: LinearLayout
    private lateinit var emptyState: View
    private lateinit var subjectScroll: View

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_subjects, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        subjectList = view.findViewById(R.id.subject_list)
        emptyState = view.findViewById(R.id.subjects_empty_state)
        subjectScroll = view.findViewById(R.id.subjects_scroll)

        view.findViewById<TextView>(R.id.subjects_back).setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        view.findViewById<View>(R.id.add_subject_button).setOnClickListener {
            showSubjectEditor()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                studyViewModel.subjects.collect(::renderSubjects)
            }
        }
    }

    private fun renderSubjects(subjects: List<SubjectEntity>) {
        subjectList.removeAllViews()
        emptyState.visibility = if (subjects.isEmpty()) View.VISIBLE else View.GONE
        subjectScroll.visibility = if (subjects.isEmpty()) View.GONE else View.VISIBLE

        subjects.forEach { subject ->
            val item = layoutInflater.inflate(R.layout.item_subject, subjectList, false)
            item.findViewById<TextView>(R.id.subject_name).text = subject.subjectName
            item.findViewById<TextView>(R.id.subject_edit).setOnClickListener {
                showSubjectEditor(subject)
            }
            item.findViewById<TextView>(R.id.subject_delete).setOnClickListener {
                confirmSubjectDeletion(subject)
            }
            subjectList.addView(item)
        }
    }

    private fun showSubjectEditor(subject: SubjectEntity? = null) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_subject, null)
        val nameLayout = dialogView.findViewById<TextInputLayout>(R.id.subject_name_layout)
        val nameInput = dialogView.findViewById<TextInputEditText>(R.id.subject_name_input)
        nameInput.setText(subject?.subjectName.orEmpty())
        nameInput.setSelection(nameInput.text?.length ?: 0)
        nameInput.doAfterTextChanged {
            if (!it.isNullOrBlank()) nameLayout.error = null
        }

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (subject == null) R.string.subject_add_title else R.string.subject_edit_title)
            .setView(dialogView)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val saved = studyViewModel.saveSubject(
                    name = nameInput.text?.toString().orEmpty(),
                    subjectId = subject?.id
                )
                if (saved) {
                    nameLayout.error = null
                    dialog.dismiss()
                } else {
                    nameLayout.error = getString(R.string.subject_name_required)
                    nameInput.requestFocus()
                }
            }
        }
        dialog.show()
    }

    private fun confirmSubjectDeletion(subject: SubjectEntity) {
        viewLifecycleOwner.lifecycleScope.launch {
            val taskCount = studyViewModel.countTasksForSubject(subject.id)
            if (!isAdded) return@launch

            val message = if (taskCount > 0) {
                resources.getQuantityString(
                    R.plurals.subject_delete_with_tasks,
                    taskCount,
                    subject.subjectName,
                    taskCount
                )
            } else {
                getString(R.string.subject_delete_without_tasks, subject.subjectName)
            }

            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.subject_delete_title)
                .setMessage(message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_delete) { _, _ ->
                    studyViewModel.deleteSubject(subject.id)
                }
                .show()
        }
    }
}
