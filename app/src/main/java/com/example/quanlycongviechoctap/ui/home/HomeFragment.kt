package com.example.quanlycongviechoctap.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.SectionNavigator
import com.example.quanlycongviechoctap.ui.AppSection
import com.example.quanlycongviechoctap.ui.StudyViewModel
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {
    private val studyViewModel: StudyViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_home, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<com.google.android.material.button.MaterialButton>(R.id.button_account)
            .setOnClickListener { (activity as? SectionNavigator)?.openAccount() }
        view.findViewById<com.google.android.material.button.MaterialButton>(R.id.button_inbox)
            .setOnClickListener {
                Toast.makeText(requireContext(), R.string.inbox_not_available, Toast.LENGTH_SHORT).show()
            }

        val destinations = mapOf(
            R.id.card_subjects to AppSection.SUBJECTS,
            R.id.card_tasks to AppSection.TASKS,
            R.id.card_progress to AppSection.PROGRESS,
            R.id.card_plan to AppSection.PLAN,
            R.id.card_reminders to AppSection.REMINDERS
        )
        destinations.forEach { (viewId, section) ->
            view.findViewById<MaterialCardView>(viewId).setOnClickListener {
                (activity as? SectionNavigator)?.openSection(section)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                studyViewModel.overview.collect { overview ->
                    view.findViewById<TextView>(R.id.count_subjects).text =
                        overview.subjectCount.toString()
                    view.findViewById<TextView>(R.id.count_tasks).text =
                        overview.taskCount.toString()
                    view.findViewById<TextView>(R.id.count_steps).text =
                        overview.stepCount.toString()
                    view.findViewById<TextView>(R.id.count_plan_entries).text =
                        overview.planEntryCount.toString()
                }
            }
        }
    }
}
