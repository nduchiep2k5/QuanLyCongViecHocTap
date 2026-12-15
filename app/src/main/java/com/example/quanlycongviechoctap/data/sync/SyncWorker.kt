package com.example.quanlycongviechoctap.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.room.withTransaction
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.auth.awaitResult
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity
import com.google.firebase.auth.FirebaseAuth

internal class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val profile = runCatching {
            StudyProfile.fromStorageKey(inputData.getString(SyncScheduler.PROFILE_INPUT).orEmpty())
        }.getOrNull() ?: return Result.failure()
        val app = applicationContext as? StudyApplication ?: return Result.failure()
        if (!sessionActive(app, profile)) return Result.success()

        val database = StudyDatabase.getDatabase(app, profile)
        val stateDao = database.syncStateDao()
        val outbox = database.syncOperationDao()
        stateDao.ensure()
        val initial = stateDao.get() ?: SyncStateEntity()
        stateDao.save(initial.copy(isSyncing = true, lastError = null))
        val api = SyncApiClient(tokenProvider = token@{ forceRefresh ->
            val user = FirebaseAuth.getInstance().currentUser?.takeIf {
                StudyProfile.forUid(it.uid) == profile
            }
                ?: return@token null
            user.getIdToken(forceRefresh).awaitResult().token
        })
        val applier = SyncRoomApplier(database)
        var activeOperation: com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity? = null

        return try {
            var syncState = stateDao.get() ?: initial
            // An empty device must learn the account snapshot before any local writes can be sent.
            if (!syncState.initialPullCompleted) {
                if (!sessionActive(app, profile)) return finishInactive(stateDao)
                val snapshot = api.pull()
                if (!sessionActive(app, profile)) return finishInactive(stateDao)
                applier.apply(snapshot)
                syncState = (stateDao.get() ?: syncState).copy(
                    initialPullCompleted = true,
                    lastError = null
                )
                stateDao.save(syncState)
            }

            var processed = 0
            while (processed < MAX_OPERATIONS_PER_RUN && sessionActive(app, profile)) {
                val operation = outbox.nextPending() ?: break
                if (!sessionActive(app, profile)) return finishInactive(stateDao)
                activeOperation = operation
                when (val result = api.push(operation)) {
                    is PushResult.Applied -> {
                        if (!sessionActive(app, profile)) return finishInactive(stateDao)
                        // A timeout after server commit retries the same durable operationId.
                        database.withTransaction {
                            outbox.acknowledge(operation.queueId)
                            operation.importBatchId?.let { importId ->
                                val importStateDao = database.legacyImportStateDao()
                                val importState = importStateDao.get()
                                if (importState?.importId == importId) {
                                    importStateDao.save(
                                        importState.copy(
                                            acknowledgedOperationCount = importState.acknowledgedOperationCount + 1,
                                            updatedAtMillis = System.currentTimeMillis()
                                        )
                                    )
                                }
                            }
                        }
                    }
                    is PushResult.Conflict -> {
                        if (!sessionActive(app, profile)) return finishInactive(stateDao)
                        outbox.markConflict(
                            operation.queueId,
                            result.current?.toString(),
                            result.version,
                            result.code
                        )
                    }
                }
                activeOperation = null
                processed++
            }

            if (!sessionActive(app, profile)) return finishInactive(stateDao)
            val snapshot = api.pull()
            if (!sessionActive(app, profile)) return finishInactive(stateDao)
            applier.apply(snapshot)
            if (!sessionActive(app, profile)) return finishInactive(stateDao)
            LegacyDataImporter.finalizeIfVerified(app, profile, database, snapshot)
            if (!sessionActive(app, profile)) return finishInactive(stateDao)
            app.refreshReminders()
            val conflictCount = outbox.conflictCount()
            val latest = stateDao.get() ?: syncState
            stateDao.save(
                latest.copy(
                    isSyncing = false,
                    lastSuccessMillis = System.currentTimeMillis(),
                    lastError = if (conflictCount > 0) "CONFLICTS" else null
                )
            )
            if (processed == MAX_OPERATIONS_PER_RUN && outbox.pendingCount() > 0) {
                FirebaseAuth.getInstance().currentUser?.uid?.let { SyncScheduler.enqueue(app, it) }
            }
            Result.success()
        } catch (error: SyncApiException.Unauthorized) {
            val latest = stateDao.get() ?: initial
            stateDao.save(latest.copy(isSyncing = false, lastError = "AUTH_REQUIRED"))
            Result.success()
        } catch (error: SyncApiException.Forbidden) {
            val latest = stateDao.get() ?: initial
            stateDao.save(latest.copy(isSyncing = false, lastError = "ACCESS_DENIED"))
            Result.success()
        } catch (error: SyncApiException.Retryable) {
            val latest = stateDao.get() ?: initial
            stateDao.save(latest.copy(isSyncing = false, lastError = "NETWORK_RETRY"))
            Result.retry()
        } catch (error: SyncApiException.Permanent) {
            activeOperation?.let {
                outbox.markFailed(it.queueId, "HTTP_${error.httpStatus}_${error.code}")
            }
            val latest = stateDao.get() ?: initial
            stateDao.save(latest.copy(isSyncing = false, lastError = "HTTP_${error.httpStatus}_${error.code}"))
            Result.success()
        } catch (error: Exception) {
            val latest = stateDao.get() ?: initial
            stateDao.save(latest.copy(isSyncing = false, lastError = "SYNC_ERROR"))
            Result.retry()
        }
    }

    private fun sessionActive(app: StudyApplication, profile: StudyProfile): Boolean =
        FirebaseAuth.getInstance().currentUser?.uid?.let(StudyProfile::forUid) == profile &&
            app.profileSession.current == profile

    private suspend fun finishInactive(stateDao: com.example.quanlycongviechoctap.data.local.dao.SyncStateDao): Result {
        val state = stateDao.get()
        if (state != null) stateDao.save(state.copy(isSyncing = false))
        return Result.success()
    }

    companion object {
        private const val MAX_OPERATIONS_PER_RUN = 200
    }
}
