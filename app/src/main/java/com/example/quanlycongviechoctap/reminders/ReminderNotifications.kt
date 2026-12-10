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
}
