package com.example.quanlycongviechoctap

import com.example.quanlycongviechoctap.data.StudyPlanGenerator
import com.example.quanlycongviechoctap.data.StudyPlanProposal
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyPlanGeneratorTest {
    private val generator = StudyPlanGenerator()
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 10)
    private val nowMillis = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun allPendingStepsFitIntoOrderedDaysThroughTheDeadline() {
        val result = generator.generate(
            task = task(dueInDays = 2),
            allSteps = steps(
                "Third" to 2,
                "First" to 0,
                "Second" to 1,
                "Fourth" to 3,
                "Fifth" to 4,
                "Done" to 5,
                completed = "Done"
            ),
            maxStepsPerDay = 2,
            nowMillis = nowMillis,
            zoneId = zone
        )

        assertTrue(result is StudyPlanProposal.Ready)
        result as StudyPlanProposal.Ready
        assertEquals(listOf(today, today.plusDays(1), today.plusDays(2)), result.days.map { it.date })
        assertEquals(
            listOf(listOf("First", "Second"), listOf("Third", "Fourth"), listOf("Fifth")),
            result.days.map { day -> day.steps.map(StepEntity::title) }
        )
    }

    @Test fun tooManyStepsForAvailableDaysReturnWarningResult() {
        val result = generator.generate(
            task = task(dueInDays = 1),
            allSteps = steps("A" to 0, "B" to 1, "C" to 2, "D" to 3, "E" to 4),
            maxStepsPerDay = 2,
            nowMillis = nowMillis,
            zoneId = zone
        )

        assertEquals(
            StudyPlanProposal.NotEnoughDays(
                availableDays = 2,
                capacity = 4,
                stepCount = 5
            ),
            result
        )
    }

    @Test fun overdueTaskDoesNotProduceAPlan() {
        val result = generator.generate(
            task = task(dueInDays = -1),
            allSteps = steps("A" to 0),
            maxStepsPerDay = 2,
            nowMillis = nowMillis,
            zoneId = zone
        )

        assertTrue(result is StudyPlanProposal.Overdue)
    }

    @Test fun noRemainingStepsDoesNotProduceAPlanEvenWhenTaskIsOverdue() {
        val result = generator.generate(
            task = task(dueInDays = -1),
            allSteps = steps("Done" to 0, completed = "Done"),
            maxStepsPerDay = 2,
            nowMillis = nowMillis,
            zoneId = zone
        )

        assertEquals(StudyPlanProposal.NoRemainingSteps, result)
    }

    @Test fun invalidLimitsMissingDeadlineAndExactDeadlineAreRejected() {
        for (limit in listOf(0, 6)) {
            assertEquals(StudyPlanProposal.InvalidDailyLimit(limit), generator.generate(
                task(0), steps("A" to 0), limit, nowMillis, zone))
        }
        assertEquals(StudyPlanProposal.NoDueDate, generator.generate(
            task(0).copy(dueAtMillis = null), steps("A" to 0), 1, nowMillis, zone))
        assertTrue(generator.generate(task(0).copy(dueAtMillis = nowMillis),
            steps("A" to 0), 1, nowMillis, zone) is StudyPlanProposal.Overdue)
    }

    @Test fun localCalendarDaysWorkAcrossMidnightAndIgnoreOtherTasks() {
        val localZone = ZoneId.of("Asia/Ho_Chi_Minh")
        val start = today.atTime(23, 55).atZone(localZone).toInstant().toEpochMilli()
        val due = today.plusDays(1).atTime(0, 5).atZone(localZone).toInstant().toEpochMilli()
        val result = generator.generate(task(0).copy(dueAtMillis = due),
            steps("A" to 0, "B" to 1) + StepEntity(taskId = 999, title = "Khác"), 1, start, localZone)
        assertTrue(result is StudyPlanProposal.Ready)
        assertEquals(listOf(today, today.plusDays(1)), (result as StudyPlanProposal.Ready).days.map { it.date })
    }

    @Test fun aiAssignmentsAreUsedOnlyWhenEveryPendingStepFitsTheDateWindow() {
        val source = generator.generate(task(2), steps("A" to 0, "B" to 1), 2, nowMillis, zone)
            as StudyPlanProposal.Ready
        val assignments = mapOf(
            1L to today.plusDays(1),
            2L to today
        )
        val result = generator.withAiAssignments(source, assignments)!!
        assertEquals(listOf(today, today.plusDays(1)), result.days.map { it.date })
        assertEquals(listOf("B", "A"), result.days.flatMap { day -> day.steps.map { it.title } })
        assertEquals(null, generator.withAiAssignments(source, mapOf(1L to today)))
        assertEquals(null, generator.withAiAssignments(
            source, mapOf(1L to today, 2L to today.plusDays(3))
        ))
    }

    private fun task(dueInDays: Long) = TaskEntity(
        id = 7,
        subjectId = 1,
        title = "Bài tập",
        dueAtMillis = today.plusDays(dueInDays).atTime(23, 0)
            .atZone(zone).toInstant().toEpochMilli()
    )

    private fun steps(
        vararg namesAndPositions: Pair<String, Int>,
        completed: String? = null
    ) = namesAndPositions.map { (name, position) ->
        StepEntity(
            id = position + 1L,
            taskId = 7,
            title = name,
            position = position,
            isCompleted = name == completed
        )
    }
}
