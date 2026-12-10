package com.example.quanlycongviechoctap.ui.section

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.ui.AppSection

class SectionFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_section, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val section = AppSection.fromName(arguments?.getString(ARG_SECTION))
        view.findViewById<TextView>(R.id.section_back).setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        view.findViewById<TextView>(R.id.section_number).text =
            getString(R.string.section_number, section.position)
        view.findViewById<TextView>(R.id.section_title).setText(section.titleRes)
        view.findViewById<TextView>(R.id.section_description).setText(section.descriptionRes)
    }

    companion object {
        private const val ARG_SECTION = "section"

        fun newInstance(section: AppSection) = SectionFragment().apply {
            arguments = Bundle().apply { putString(ARG_SECTION, section.name) }
        }
    }
}
