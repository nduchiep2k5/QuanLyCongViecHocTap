package com.example.quanlycongviechoctap

import com.example.quanlycongviechoctap.data.TaskProgressCalculator
import com.example.quanlycongviechoctap.data.TaskStatus
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import org.junit.Assert.*
import org.junit.Test

class TaskProgressCalculatorTest {
    private val calculator = TaskProgressCalculator()
    private val task = TaskEntity(id = 1, subjectId = 1, title = "Bài tập")

    @Test fun noStepsUsesManualCompletion() {
        assertProgress(emptyList(), 0, TaskStatus.TODO)
        val completed = task.copy(status = TaskStatus.COMPLETED)
        assertEquals(100, calculator.calculate(completed, emptyList()).percent)
        assertTrue(calculator.calculate(completed, emptyList()).isCompleted)
    }

    @Test fun twoStepsCoverZeroHalfAndComplete() {
        assertProgress(steps(false, false), 0, TaskStatus.TODO)
        assertProgress(steps(true, false), 50, TaskStatus.IN_PROGRESS)
        assertProgress(steps(true, true), 100, TaskStatus.COMPLETED)
    }

    @Test fun uncheckingOrAddingStepReopensCompletedTask() {
        val completed = task.copy(status = TaskStatus.COMPLETED)
        assertEquals(50, calculator.calculate(completed, steps(true, false)).percent)
        assertEquals(TaskStatus.IN_PROGRESS,
            calculator.statusAfterStepChange(completed, steps(true, false)))
        assertEquals(66, calculator.calculate(completed, steps(true, true, false)).percent)
        assertEquals(TaskStatus.TODO,
            calculator.statusAfterStepChange(completed, steps(false)))
    }

    @Test fun unrelatedStepsDoNotAffectTask() {
        val unrelated = StepEntity(taskId = 2, title = "Khác", isCompleted = true)
        assertProgress(steps(false, false) + unrelated, 0, TaskStatus.TODO)
        val completed = task.copy(status = TaskStatus.COMPLETED)
        assertEquals(TaskStatus.COMPLETED,
            calculator.statusAfterStepChange(completed, listOf(unrelated)))
    }

    @Test fun removingAllStepsKeepsCompletionButClearsInProgress() {
        assertEquals(TaskStatus.TODO, calculator.statusAfterStepChange(
            task.copy(status = TaskStatus.IN_PROGRESS), emptyList()))
        assertEquals(TaskStatus.COMPLETED, calculator.statusAfterStepChange(
            task.copy(status = TaskStatus.COMPLETED), emptyList()))
    }

    private fun steps(vararg completed: Boolean) = completed.mapIndexed { index, value ->
        StepEntity(taskId = task.id, title = "Bước $index", position = index, isCompleted = value)
    }

    private fun assertProgress(steps: List<StepEntity>, percent: Int, status: String) {
        val progress = calculator.calculate(task, steps)
        assertEquals(percent, progress.percent)
        assertEquals(percent == 100, progress.isCompleted)
        assertEquals(status, calculator.statusAfterStepChange(task, steps))
    }
}
