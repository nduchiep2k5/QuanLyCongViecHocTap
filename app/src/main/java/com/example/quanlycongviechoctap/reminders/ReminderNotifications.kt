package com.example.quanlycongviechoctap.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.example.quanlycongviechoctap.R

object ReminderNotifications {
    const val CHANNEL = "task_deadlines"
    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun cancelOtherProfiles(context: Context, activeProfile: com.example.quanlycongviechoctap.data.local.StudyProfile) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { shouldCancelForProfile(it.tag, activeProfile) }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    internal fun shouldCancelForProfile(
        notificationTag: String?,
        activeProfile: com.example.quanlycongviechoctap.data.local.StudyProfile
    ): Boolean = when {
        notificationTag?.startsWith("task-reminder:") == true ->
            !notificationTag.startsWith("task-reminder:${activeProfile.storageKey}:")
        notificationTag?.startsWith("task:") == true -> !activeProfile.isGuest
        else -> false
    }
}
