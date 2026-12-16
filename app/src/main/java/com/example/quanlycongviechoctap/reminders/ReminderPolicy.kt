package com.example.quanlycongviechoctap.reminders

import com.example.quanlycongviechoctap.data.TaskStatus
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity

object ReminderPolicy {
    fun key(task: TaskEntity): String = "${task.dueAtMillis}:${task.reminderMinutes}"
    fun eligible(task: TaskEntity, now: Long): Boolean =
        task.status != TaskStatus.COMPLETED && task.dueAtMillis != null &&
            task.dueAtMillis > now && (task.reminderMinutes ?: 0) > 0 &&
            task.notifiedReminderKey != key(task)
    fun reminderAt(task: TaskEntity): Long =
        requireNotNull(task.dueAtMillis) - requireNotNull(task.reminderMinutes) * 60_000L
    fun pending(tasks: List<TaskEntity>): List<TaskEntity> = tasks
        .filter { it.status != TaskStatus.COMPLETED && it.dueAtMillis != null }
        .sortedBy { it.dueAtMillis }
}
