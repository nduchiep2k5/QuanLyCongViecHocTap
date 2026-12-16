package com.example.quanlycongviechoctap

import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.reminders.ReminderPolicy
import org.junit.Assert.*
import org.junit.Test

class ReminderPolicyTest {
    private val now = 1_800_000_000_000L
    private val task = TaskEntity(id = 1, subjectId = 1, title = "Deadline", dueAtMillis = now + 86_400_000, reminderMinutes = 1440)
    @Test fun reminderUses24HoursAndAllowsLateExecutionBeforeDeadline() {
        assertEquals(now, ReminderPolicy.reminderAt(task))
        assertTrue(ReminderPolicy.eligible(task, now + 60_000))
        assertFalse(ReminderPolicy.eligible(task, task.dueAtMillis!!))
    }
    @Test fun completedDisabledUndatedAndDeliveredTasksNeverNotify() {
        assertFalse(ReminderPolicy.eligible(task.copy(status = "COMPLETED"), now))
        assertFalse(ReminderPolicy.eligible(task.copy(reminderMinutes = null), now))
        assertFalse(ReminderPolicy.eligible(task.copy(dueAtMillis = null), now))
        assertFalse(ReminderPolicy.eligible(task.copy(notifiedReminderKey = ReminderPolicy.key(task)), now))
        assertNotEquals(ReminderPolicy.key(task), ReminderPolicy.key(task.copy(reminderMinutes = 60)))
        assertNotEquals(ReminderPolicy.key(task), ReminderPolicy.key(task.copy(dueAtMillis = now + 1000)))
    }
    @Test fun listIncludesDisabledRemindersButExcludesCompletedAndUndated() {
        val overdue = task.copy(id = 2, dueAtMillis = now - 1, reminderMinutes = null)
        assertEquals(listOf(overdue, task), ReminderPolicy.pending(listOf(task,
            task.copy(id = 3, status = "COMPLETED"), task.copy(id = 4, dueAtMillis = null), overdue)))
    }
}
