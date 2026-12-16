package com.example.quanlycongviechoctap.ui.progress

import android.content.Context
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.data.TaskProgress

fun Context.formatTaskProgress(progress: TaskProgress): String {
    val text = if (progress.hasSteps) {
        getString(
            R.string.task_progress_steps,
            progress.completedSteps,
            progress.totalSteps,
            progress.percent
        )
    } else {
        getString(R.string.task_progress_no_steps, progress.percent)
    }
    return if (progress.isCompleted) getString(R.string.task_progress_completed, text) else text
}
