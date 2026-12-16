package com.example.quanlycongviechoctap

import com.example.quanlycongviechoctap.data.*
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import org.junit.Assert.*
import org.junit.Test

class DashboardCalculatorTest {
    private val now = 1_800_000_000_000L
    private fun item(id: Long, due: Long?, done: Boolean = false, title: String = "Đồ án", subject: Long = 1, priority: Int = 1) =
        TaskProgressSummary(TaskEntity(id = id, subjectId = subject, title = title, dueAtMillis = due, priority = priority),
            TaskProgress(if (done) 1 else 0, 1, if (done) 100 else 0, done))
    @Test fun countsDeadlineBoundariesAndCompletedPastDeadline() {
        val rows = listOf(item(1, now), item(2, now - 1), item(3, now + 1),
            item(4, now + DashboardCalculator.UPCOMING_WINDOW),
            item(5, now + DashboardCalculator.UPCOMING_WINDOW + 1), item(6, null), item(7, now - 1, true))
        val result = DashboardCalculator.calculate(rows, DashboardFilter(), now)
        assertEquals(6, result.pending)
        assertEquals(1, result.completed)
        assertEquals(2, result.upcoming)
        assertEquals(2, result.overdue)
        assertEquals(listOf(3L, 4L, 5L), result.nearest.map { it.task.id })
        assertEquals(6L, result.results.last().task.id)
    }
    @Test fun filtersCombineAndSupportVietnameseWithoutAccents() {
        val rows = listOf(item(1, now - 1), item(2, now - 1, subject = 2),
            item(3, now - 1, priority = 2), item(4, now - 1, true), item(5, now - 1, title = "Bài tập"))
        val result = DashboardCalculator.calculate(rows,
            DashboardFilter("  DO AN ", 1, 1, DashboardStatus.OVERDUE), now)
        assertEquals(listOf(1L), result.results.map { it.task.id })
        assertEquals(4, result.pending) // Global counts do not change with filters.
        assertEquals(1, result.completed)
    }
    @Test fun timeChangesMoveTaskFromUpcomingToOverdueWithoutWrites() {
        val task = item(1, now + 1)
        assertEquals(1, DashboardCalculator.calculate(listOf(task), DashboardFilter(), now).upcoming)
        assertEquals(1, DashboardCalculator.calculate(listOf(task), DashboardFilter(), now + 1).overdue)
    }
    @Test fun nearestIsLimitedSortedAndExcludesUndatedCompletedAndOverdue() {
        val rows = (1L..8L).map { item(it, now + it) }.reversed() +
            listOf(item(9, null), item(10, now - 10), item(11, now + 1, true))
        assertEquals((1L..5L).toList(), DashboardCalculator.calculate(rows, DashboardFilter(), now).nearest.map { it.task.id })
    }
    @Test fun progressAndEmptyStates() {
        val partial = item(1, now + 100).copy(progress = TaskProgress(1, 2, 50, false))
        assertEquals(listOf(partial), DashboardCalculator.calculate(listOf(partial), DashboardFilter(status = DashboardStatus.IN_PROGRESS), now).results)
        assertTrue(DashboardCalculator.calculate(listOf(partial), DashboardFilter(status = DashboardStatus.TODO), now).results.isEmpty())
        val result = DashboardCalculator.calculate(emptyList(), DashboardFilter(), now)
        assertEquals(0, result.pending + result.completed + result.upcoming + result.overdue)
        assertTrue(result.results.isEmpty())
        assertTrue(result.nearest.isEmpty())
    }
}
