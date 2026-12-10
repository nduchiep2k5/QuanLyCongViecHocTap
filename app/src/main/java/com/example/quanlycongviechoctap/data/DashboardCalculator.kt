package com.example.quanlycongviechoctap.data

import java.text.Normalizer
import java.util.Locale

enum class DashboardStatus { ALL, PENDING, TODO, IN_PROGRESS, COMPLETED, UPCOMING, OVERDUE }
data class DashboardFilter(
    val query: String = "",
    val subjectId: Long? = null,
    val priority: Int? = null,
    val status: DashboardStatus = DashboardStatus.ALL
)
data class DashboardSummary(
    val pending: Int,
    val completed: Int,
    val upcoming: Int,
    val overdue: Int,
    val nearest: List<TaskProgressSummary>,
    val results: List<TaskProgressSummary>
)

/** Derived view data only: completion uses the shared step progress calculation. */
object DashboardCalculator {
    const val UPCOMING_WINDOW = 24 * 60 * 60 * 1000L
    fun isOverdue(item: TaskProgressSummary, now: Long) =
        !item.progress.isCompleted && item.task.dueAtMillis?.let { it <= now } == true
    fun isUpcoming(item: TaskProgressSummary, now: Long) =
        !item.progress.isCompleted && item.task.dueAtMillis?.let {
            it > now && it - now <= UPCOMING_WINDOW
        } == true

    fun calculate(items: List<TaskProgressSummary>, filter: DashboardFilter, now: Long): DashboardSummary {
        val sorted = items.sortedWith(compareBy<TaskProgressSummary> { it.task.dueAtMillis == null }
            .thenBy { it.task.dueAtMillis }.thenBy { it.task.id })
        val query = normalize(filter.query.trim())
        val results = sorted.filter { item ->
            val progress = item.progress
            normalize(item.task.title).contains(query) &&
                (filter.subjectId == null || filter.subjectId == item.task.subjectId) &&
                (filter.priority == null || filter.priority == item.task.priority) &&
                when (filter.status) {
                    DashboardStatus.ALL -> true
                    DashboardStatus.PENDING -> !progress.isCompleted
                    DashboardStatus.TODO -> !progress.isCompleted && progress.completedSteps == 0
                    DashboardStatus.IN_PROGRESS -> !progress.isCompleted && progress.completedSteps > 0
                    DashboardStatus.COMPLETED -> progress.isCompleted
                    DashboardStatus.UPCOMING -> isUpcoming(item, now)
                    DashboardStatus.OVERDUE -> isOverdue(item, now)
                }
        }
        return DashboardSummary(
            pending = items.count { !it.progress.isCompleted },
            completed = items.count { it.progress.isCompleted },
            upcoming = items.count { isUpcoming(it, now) },
            overdue = items.count { isOverdue(it, now) },
            nearest = sorted.filter { !it.progress.isCompleted && (it.task.dueAtMillis ?: Long.MIN_VALUE) > now }.take(5),
            results = results
        )
    }
    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace('đ', 'd')
}
