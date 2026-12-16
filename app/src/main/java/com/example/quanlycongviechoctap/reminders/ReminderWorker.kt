package com.example.quanlycongviechoctap.reminders

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.quanlycongviechoctap.MainActivity
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import java.text.DateFormat
import java.util.Date

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val profileKey = inputData.getString("profileKey") ?: return Result.success()
        val profile = runCatching { StudyProfile.fromStorageKey(profileKey) }.getOrNull()
            ?: return Result.success()
        val app = applicationContext as? StudyApplication ?: return Result.success()
        if (app.profileSession.current != profile) return Result.success()
        val database = StudyDatabase.getDatabase(applicationContext, profile)
        // Serialize the final read + post with task edits/deletions. Never trust input task data.
        return database.withTransaction {
            val task = database.taskDao().getById(inputData.getLong("taskId", -1))
                ?: return@withTransaction Result.success()
            val now = System.currentTimeMillis()
            if (isStopped || !ReminderPolicy.eligible(task, now) ||
                inputData.getString("key") != ReminderPolicy.key(task)) return@withTransaction Result.success()
            if (now < ReminderPolicy.reminderAt(task)) return@withTransaction Result.retry()
            val manager = NotificationManagerCompat.from(applicationContext)
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return@withTransaction Result.success()
            }
            if (!manager.areNotificationsEnabled()) return@withTransaction Result.success()
            ReminderNotifications.createChannel(applicationContext)
            if (manager.getNotificationChannel(ReminderNotifications.CHANNEL)?.importance ==
                android.app.NotificationManager.IMPORTANCE_NONE) return@withTransaction Result.success()
            val intent = Intent(applicationContext, MainActivity::class.java)
                .putExtra("open_reminders", true)
                .putExtra("profileKey", profile.storageKey)
                .setData("quanlyhoctap://reminder/${profile.storageKey}/${task.id}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val requestCode = profile.storageKey.hashCode() xor task.id.hashCode()
            val pending = PendingIntent.getActivity(applicationContext, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val due = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(requireNotNull(task.dueAtMillis)))
            val notification = NotificationCompat.Builder(applicationContext, ReminderNotifications.CHANNEL)
                .setSmallIcon(R.drawable.ic_reminder)
                .setContentTitle(task.title)
                .setContentText(applicationContext.getString(R.string.reminder_notification_due, due))
                .setContentIntent(pending).setAutoCancel(true).setOnlyAlertOnce(true).build()
            try {
                val posted = app.profileSession.ifActive(profile) {
                    manager.notify(ReminderScheduler.notificationTag(profile, task.id), 1, notification)
                }
                if (posted == null) return@withTransaction Result.success()
                database.taskDao().save(task.copy(notifiedReminderKey = ReminderPolicy.key(task)))
            } catch (_: SecurityException) {
                // Permission may be revoked between the permission check and notify().
            }
            Result.success()
        }
    }
}
