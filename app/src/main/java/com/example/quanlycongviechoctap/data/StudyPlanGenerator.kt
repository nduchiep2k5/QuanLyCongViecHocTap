package com.example.quanlycongviechoctap.data

import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class StudyPlanDay(
    val date: LocalDate,
    val steps: List<StepEntity>
)

sealed interface StudyPlanProposal {
    data class Ready(
        val taskId: Long,
        val dueAtMillis: Long,
        val maxStepsPerDay: Int,
        val zoneId: ZoneId,
        val sourceDate: LocalDate,
        val sourceSteps: List<StepEntity>,
        val days: List<StudyPlanDay>,
        /** Origin profile binding prevents a preview from being applied to another profile. */
        val profileKey: String = "guest"
    ) : StudyPlanProposal

    data class InvalidDailyLimit(val value: Int) : StudyPlanProposal
    data object TaskNotFound : StudyPlanProposal
    data object NoRemainingSteps : StudyPlanProposal
    data object NoDueDate : StudyPlanProposal
    data class Overdue(val dueAtMillis: Long) : StudyPlanProposal
    data class NotEnoughDays(
        val availableDays: Int,
        val capacity: Int,
        val stepCount: Int
    ) : StudyPlanProposal
}

sealed interface StudyPlanSaveResult {
    data class Saved(val stepCount: Int) : StudyPlanSaveResult
    data object StaleProposal : StudyPlanSaveResult
    data object TaskNotFound : StudyPlanSaveResult
}

class StudyPlanGenerator {
    fun generate(
        task: TaskEntity,
        allSteps: List<StepEntity>,
        maxStepsPerDay: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): StudyPlanProposal {
        if (maxStepsPerDay !in MIN_STEPS_PER_DAY..MAX_STEPS_PER_DAY) {
            return StudyPlanProposal.InvalidDailyLimit(maxStepsPerDay)
        }

        val pendingSteps = allSteps
            .asSequence()
            .filter { it.taskId == task.id && !it.isCompleted }
            .sortedWith(compareBy<StepEntity> { it.position }.thenBy { it.id })
            .toList()
        if (pendingSteps.isEmpty()) return StudyPlanProposal.NoRemainingSteps

        val dueAtMillis = task.dueAtMillis ?: return StudyPlanProposal.NoDueDate
        if (dueAtMillis <= nowMillis) return StudyPlanProposal.Overdue(dueAtMillis)

        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val dueDate = Instant.ofEpochMilli(dueAtMillis).atZone(zoneId).toLocalDate()
        val availableDays = (ChronoUnit.DAYS.between(today, dueDate) + 1)
            .coerceAtLeast(0)
            .toInt()
        val capacity = availableDays * maxStepsPerDay
        if (pendingSteps.size > capacity) {
            return StudyPlanProposal.NotEnoughDays(
                availableDays = availableDays,
                capacity = capacity,
                stepCount = pendingSteps.size
            )
        }

        val days = pendingSteps.chunked(maxStepsPerDay).mapIndexed { index, steps ->
            StudyPlanDay(date = today.plusDays(index.toLong()), steps = steps)
        }
        return StudyPlanProposal.Ready(
            taskId = task.id,
            dueAtMillis = dueAtMillis,
            maxStepsPerDay = maxStepsPerDay,
            zoneId = zoneId,
            sourceDate = today,
            sourceSteps = pendingSteps,
            days = days
        )
    }

    fun withAiAssignments(
        proposal: StudyPlanProposal.Ready,
        assignments: Map<Long, LocalDate>
    ): StudyPlanProposal.Ready? {
        if (assignments.keys != proposal.sourceSteps.map { it.id }.toSet()) return null
        val dueDate = Instant.ofEpochMilli(proposal.dueAtMillis)
            .atZone(proposal.zoneId).toLocalDate()
        if (assignments.values.any { it < proposal.sourceDate || it > dueDate }) return null
        if (assignments.values.groupingBy { it }.eachCount().values.any {
                it > proposal.maxStepsPerDay
            }) return null

        val days = assignments.values.distinct().sorted().map { date ->
            StudyPlanDay(date, proposal.sourceSteps.filter { assignments[it.id] == date })
        }
        return proposal.copy(days = days)
    }

    companion object {
        const val MIN_STEPS_PER_DAY = 1
        const val MAX_STEPS_PER_DAY = 5
        const val DEFAULT_STEPS_PER_DAY = 2
    }
}
