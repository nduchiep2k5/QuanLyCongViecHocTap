package com.example.quanlycongviechoctap.data

import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity

object TaskStatus {
    const val TODO = "TODO"
    const val IN_PROGRESS = "IN_PROGRESS"
    const val COMPLETED = "COMPLETED"
}

data class TaskProgress(
    val completedSteps: Int,
    val totalSteps: Int,
    val percent: Int,
    val isCompleted: Boolean
) {
    val hasSteps: Boolean get() = totalSteps > 0
}

data class TaskProgressSummary(
    val task: TaskEntity,
    val progress: TaskProgress
)

/**
 * Keeps step-based and manual task completion rules in one place.
 */
class TaskProgressCalculator {
    fun calculate(task: TaskEntity, steps: List<StepEntity>): TaskProgress {
        val taskSteps = steps.filter { it.taskId == task.id }
        if (taskSteps.isEmpty()) {
            val completed = task.status == TaskStatus.COMPLETED
            return TaskProgress(
                completedSteps = 0,
                totalSteps = 0,
                percent = if (completed) 100 else 0,
                isCompleted = completed
            )
        }

        val completedCount = taskSteps.count(StepEntity::isCompleted)
        return TaskProgress(
            completedSteps = completedCount,
            totalSteps = taskSteps.size,
            percent = completedCount * 100 / taskSteps.size,
            isCompleted = completedCount == taskSteps.size
        )
    }

    fun statusAfterStepChange(task: TaskEntity, steps: List<StepEntity>): String {
        val progress = calculate(task, steps)
        return when {
            progress.isCompleted -> TaskStatus.COMPLETED
            progress.completedSteps > 0 -> TaskStatus.IN_PROGRESS
            else -> TaskStatus.TODO
        }
    }
}
