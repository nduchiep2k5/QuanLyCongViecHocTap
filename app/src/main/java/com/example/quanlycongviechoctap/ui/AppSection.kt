package com.example.quanlycongviechoctap.ui

import androidx.annotation.StringRes
import com.example.quanlycongviechoctap.R

enum class AppSection(
    val position: Int,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int
) {
    SUBJECTS(1, R.string.section_subject_title, R.string.section_subject_description),
    TASKS(2, R.string.section_tasks_title, R.string.section_tasks_description),
    PROGRESS(3, R.string.section_progress_title, R.string.section_progress_description),
    PLAN(4, R.string.section_plan_title, R.string.section_plan_description),
    REMINDERS(5, R.string.section_reminders_title, R.string.section_reminders_description);

    companion object {
        fun fromName(name: String?): AppSection =
            entries.firstOrNull { it.name == name } ?: SUBJECTS
    }
}
