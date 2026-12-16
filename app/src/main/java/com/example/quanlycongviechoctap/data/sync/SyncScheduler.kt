package com.example.quanlycongviechoctap.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

internal object SyncScheduler {
    private const val PROFILE_KEY = "profile_key"

    fun enqueue(context: Context, uid: String) {
        val profile = com.example.quanlycongviechoctap.data.local.StudyProfile.forUid(uid)
        val work = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(Data.Builder().putString(PROFILE_KEY, profile.storageKey).build())
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag("personal-sync")
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "personal-sync-${profile.storageKey}",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            work
        )
    }

    internal const val PROFILE_INPUT = PROFILE_KEY
}
