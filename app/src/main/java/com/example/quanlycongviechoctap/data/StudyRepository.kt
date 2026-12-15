package com.example.quanlycongviechoctap.data

import androidx.room.withTransaction
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.dao.PlanEntryDao
import com.example.quanlycongviechoctap.data.local.dao.StepDao
import com.example.quanlycongviechoctap.data.local.dao.SubjectDao
import com.example.quanlycongviechoctap.data.local.dao.TaskDao
import com.example.quanlycongviechoctap.data.local.dao.SyncOperationDao
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import java.time.ZoneId
import java.time.LocalDate
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.sync.SyncPayloadCodec
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject

data class StudyOverview(
    val subjectCount: Int = 0,
    val taskCount: Int = 0,
    val stepCount: Int = 0,
    val planEntryCount: Int = 0
)

class StudyRepository(
    private val database: StudyDatabase,
    private val subjectDao: SubjectDao,
    private val taskDao: TaskDao,
    private val stepDao: StepDao,
    private val planEntryDao: PlanEntryDao,
    private val syncOperationDao: SyncOperationDao? = null
) {
    private val progressCalculator = TaskProgressCalculator()
    private val studyPlanGenerator = StudyPlanGenerator()

    fun observeOverview(): Flow<StudyOverview> = combine(
        subjectDao.observeCount(),
        taskDao.observeCount(),
        stepDao.observeCount(),
        planEntryDao.observeCount()
    ) { subjects, tasks, steps, planEntries ->
        StudyOverview(
            subjectCount = subjects,
            taskCount = tasks,
            stepCount = steps,
            planEntryCount = planEntries
        )
    }

    fun observePendingCount(): Flow<Int> = syncOperationDao?.observePendingCount() ?: flowOf(0)

    fun observeSubjects() = subjectDao.observeAll()
    fun observeAllTasks() = taskDao.observeAll()
    fun observeTasks(subjectId: Long) = taskDao.observeBySubject(subjectId)
    suspend fun countTasksForSubject(subjectId: Long) = taskDao.countBySubject(subjectId)
    fun observeSteps(taskId: Long) = stepDao.observeByTask(taskId)
    fun observePlanEntries(taskId: Long) = planEntryDao.observeWithStepsByTask(taskId)
    suspend fun getTaskById(taskId: Long) = taskDao.getById(taskId)
    suspend fun getSubjectById(subjectId: Long) = subjectDao.getById(subjectId)
    suspend fun getSteps(taskId: Long) = stepDao.getByTask(taskId)

    fun observeTaskProgress(): Flow<List<TaskProgressSummary>> =
        taskDao.observeWithSteps().map { tasks ->
            tasks.map { (task, steps) ->
                TaskProgressSummary(task, progressCalculator.calculate(task, steps))
            }
        }

    suspend fun saveSubject(subject: SubjectEntity) = database.withTransaction {
        val current = if (subject.id > 0L) subjectDao.getById(subject.id) else null
        val changed = current == null || subject.subjectName != current.subjectName ||
            subject.colorHex != current.colorHex
        val value = if (current == null) {
            subject.copy(syncVersion = if (syncOperationDao != null) maxOf(subject.syncVersion, 1L) else subject.syncVersion)
        } else subject.copy(
                syncId = current.syncId,
                syncVersion = current.syncVersion + if (
                    subject.subjectName != current.subjectName || subject.colorHex != current.colorHex
                ) 1 else 0
            )
        subjectDao.save(value)
        if (changed && syncOperationDao != null) {
            val saved = subjectDao.getBySyncId(value.syncId) ?: return@withTransaction
            enqueueSubject(saved, current?.syncVersion ?: 0L)
        }
    }

    suspend fun saveTask(task: TaskEntity) {
        database.withTransaction {
            // A subject may have been deleted while the task editor was open.
            if (subjectDao.getById(task.subjectId) == null) return@withTransaction
            // An editor may hold an old status. Preserve the latest completion state.
            val isNew = task.id <= 0L
            val current = if (!isNew) {
                taskDao.getById(task.id) ?: return@withTransaction
            } else {
                task.copy(status = TaskStatus.TODO)
            }
            val status = progressCalculator.statusAfterStepChange(
                current, stepDao.getByTask(task.id)
            )
            val versionChanged = task.title != current.title ||
                task.description != current.description ||
                task.dueAtMillis != current.dueAtMillis ||
                task.priority != current.priority ||
                task.reminderMinutes != current.reminderMinutes ||
                status != current.status
            if (task.id > 0 && current.dueAtMillis != task.dueAtMillis) {
                planEntryDao.deleteByTaskId(task.id)
            }
            val sameReminder = current.dueAtMillis == task.dueAtMillis &&
                current.reminderMinutes == task.reminderMinutes
            val saved = task.copy(
                    status = status,
                    notifiedReminderKey = if (sameReminder) current.notifiedReminderKey else null,
                    syncId = current.syncId,
                    syncVersion = if (isNew && syncOperationDao != null) 1L
                        else current.syncVersion + if (versionChanged) 1 else 0
                )
            taskDao.save(saved)
            if (syncOperationDao != null && (isNew || versionChanged)) {
                val stored = taskDao.getBySyncId(saved.syncId) ?: return@withTransaction
                enqueueTask(stored, current.syncVersion)
            }
        }
    }

    suspend fun proposeStudyPlan(
        taskId: Long,
        maxStepsPerDay: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): StudyPlanProposal {
        val task = taskDao.getById(taskId) ?: return StudyPlanProposal.TaskNotFound
        return studyPlanGenerator.generate(
            task = task,
            allSteps = stepDao.getByTask(taskId),
            maxStepsPerDay = maxStepsPerDay,
            nowMillis = nowMillis,
            zoneId = zoneId
        )
    }

    suspend fun saveStudyPlan(
        proposal: StudyPlanProposal.Ready,
        nowMillis: Long = System.currentTimeMillis()
    ): StudyPlanSaveResult = database.withTransaction {
        val task = taskDao.getById(proposal.taskId)
            ?: return@withTransaction StudyPlanSaveResult.TaskNotFound
        if (task.dueAtMillis != proposal.dueAtMillis) {
            return@withTransaction StudyPlanSaveResult.StaleProposal
        }

        val currentSteps = stepDao.getByTask(proposal.taskId)
        val currentPendingSteps = currentSteps
            .filterNot { it.isCompleted }
            .sortedWith(compareBy<StepEntity> { it.position }.thenBy { it.id })
        if (currentPendingSteps != proposal.sourceSteps) {
            return@withTransaction StudyPlanSaveResult.StaleProposal
        }

        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(proposal.zoneId).toLocalDate()
        val dueAtMillis = task.dueAtMillis
        val dueDate = java.time.Instant.ofEpochMilli(dueAtMillis)
            .atZone(proposal.zoneId).toLocalDate()
        val proposedSteps = proposal.days.flatMap { day -> day.steps.map { day.date to it } }
        val proposedIds = proposedSteps.map { it.second.id }
        val expectedIds = proposal.sourceSteps.map { it.id }
        if (dueAtMillis <= nowMillis || proposal.sourceDate != today ||
            proposal.maxStepsPerDay !in 1..5 || proposedIds.size != expectedIds.size ||
            proposedIds.toSet() != expectedIds.toSet() || proposedIds.distinct().size != proposedIds.size ||
            proposedSteps.any { (date, _) -> date < today || date > dueDate } ||
            proposal.days.any { it.steps.isEmpty() } ||
            proposal.days.groupBy { it.date }.values.any { sameDate ->
                sameDate.sumOf { it.steps.size } > proposal.maxStepsPerDay
            }
        ) {
            return@withTransaction StudyPlanSaveResult.StaleProposal
        }

        val oldEntries = planEntryDao.getByTask(proposal.taskId)
        val existingEntries = oldEntries
            .mapNotNull { entry -> entry.stepId?.let { it to entry } }
            .toMap()
        val entries = proposal.days.flatMap { day ->
            val startMillis = day.date.atStartOfDay(proposal.zoneId)
                .toInstant()
                .toEpochMilli()
            val endMillis = day.date.plusDays(1).atStartOfDay(proposal.zoneId)
                .toInstant()
                .toEpochMilli()
            day.steps.map { step ->
                PlanEntryEntity(
                    id = existingEntries[step.id]?.id ?: 0L,
                    taskId = proposal.taskId,
                    plannedStartMillis = startMillis,
                    plannedEndMillis = endMillis,
                    note = existingEntries[step.id]?.note.orEmpty(),
                    stepId = step.id,
                    syncId = existingEntries[step.id]?.syncId
                        ?: java.util.UUID.randomUUID().toString()
                )
            }
        }
        if (entries.size != proposal.sourceSteps.size || entries.isEmpty()) {
            return@withTransaction StudyPlanSaveResult.StaleProposal
        }

        val planChanged = oldEntries.size != entries.size || entries.any { entry ->
            val old = entry.stepId?.let(existingEntries::get)
            old == null || old.plannedStartMillis != entry.plannedStartMillis ||
                old.plannedEndMillis != entry.plannedEndMillis || old.note != entry.note
        }
        if (planChanged) {
            planEntryDao.deleteByTaskId(proposal.taskId)
            planEntryDao.insertAll(entries)
            taskDao.save(task.copy(syncVersion = task.syncVersion + 1))
            if (syncOperationDao != null) {
                val updated = taskDao.getById(task.id) ?: return@withTransaction StudyPlanSaveResult.TaskNotFound
                enqueueTask(updated, task.syncVersion)
            }
        }
        StudyPlanSaveResult.Saved(entries.size)
    }

    suspend fun saveStep(step: StepEntity) {
        if (step.title.isBlank()) return
        database.withTransaction {
            val task = taskDao.getById(step.taskId) ?: return@withTransaction
            val existing = if (step.id > 0L) {
                stepDao.getById(step.id) ?: return@withTransaction
            } else null
            if (existing != null && existing.taskId != task.id) return@withTransaction

            if (existing?.title == step.title.trim()) return@withTransaction
            val baseVersion = task.syncVersion
            val orderedSteps = stepDao.getByTask(task.id)
            val savedStep = if (existing == null) {
                planEntryDao.deleteByTaskId(task.id)
                StepEntity(
                    taskId = task.id,
                    title = step.title.trim(),
                    position = (orderedSteps.maxOfOrNull { it.position } ?: -1) + 1
                )
            } else {
                existing.copy(title = step.title.trim())
            }
            stepDao.save(savedStep)
            refreshTaskStatus(task.id)
            enqueueCurrentTask(task.syncId, baseVersion)
        }
    }

    suspend fun saveSuggestedSteps(taskId: Long, titles: List<String>): Int =
        database.withTransaction {
            val task = taskDao.getById(taskId) ?: return@withTransaction 0
            val current = stepDao.getByTask(taskId)
            val seen = current.map { normalizeStepTitle(it.title) }.toMutableSet()
            val unique = titles.map(String::trim)
                .filter { it.isNotEmpty() && it.length <= 180 && seen.add(normalizeStepTitle(it)) }
            if (unique.isEmpty()) return@withTransaction 0
            val baseVersion = task.syncVersion
            planEntryDao.deleteByTaskId(taskId)
            var position = (current.maxOfOrNull { it.position } ?: -1) + 1
            unique.forEach { title ->
                stepDao.save(StepEntity(taskId = task.id, title = title, position = position++))
            }
            refreshTaskStatus(taskId)
            enqueueCurrentTask(task.syncId, baseVersion)
            unique.size
        }

    private fun normalizeStepTitle(title: String): String =
        title.trim().lowercase(Locale.ROOT)

    suspend fun setStepCompleted(stepId: Long, completed: Boolean) {
        database.withTransaction {
            val step = stepDao.getById(stepId) ?: return@withTransaction
            if (step.isCompleted == completed) return@withTransaction
            val task = taskDao.getById(step.taskId) ?: return@withTransaction
            stepDao.save(step.copy(isCompleted = completed))
            refreshTaskStatus(step.taskId)
            enqueueCurrentTask(task.syncId, task.syncVersion)
        }
    }

    suspend fun deleteStep(stepId: Long) {
        database.withTransaction {
            val step = stepDao.getById(stepId) ?: return@withTransaction
            val task = taskDao.getById(step.taskId) ?: return@withTransaction
            stepDao.deleteById(stepId)
            normalizeStepPositions(step.taskId)
            refreshTaskStatus(step.taskId)
            enqueueCurrentTask(task.syncId, task.syncVersion)
        }
    }

    suspend fun moveStep(stepId: Long, direction: Int) {
        database.withTransaction {
            val step = stepDao.getById(stepId) ?: return@withTransaction
            val task = taskDao.getById(step.taskId) ?: return@withTransaction
            val steps = stepDao.getByTask(step.taskId).toMutableList()
            val currentIndex = steps.indexOfFirst { it.id == stepId }
            if (currentIndex < 0) return@withTransaction

            val targetIndex = (currentIndex + direction).coerceIn(0, steps.lastIndex)
            if (targetIndex == currentIndex) return@withTransaction

            val moved = steps.removeAt(currentIndex)
            steps.add(targetIndex, moved)
            steps.forEachIndexed { index, item ->
                if (item.position != index) stepDao.save(item.copy(position = index))
            }
            refreshTaskStatus(step.taskId)
            enqueueCurrentTask(task.syncId, task.syncVersion)
        }
    }

    suspend fun setTaskManuallyCompleted(taskId: Long, completed: Boolean): Boolean =
        database.withTransaction {
            val task = taskDao.getById(taskId) ?: return@withTransaction false
            if (stepDao.getByTask(taskId).isNotEmpty()) return@withTransaction false
            val changed = taskDao.updateManualStatus(
                taskId,
                if (completed) TaskStatus.COMPLETED else TaskStatus.TODO
            )
            if (changed > 0) enqueueCurrentTask(task.syncId, task.syncVersion)
            true
        }

    private suspend fun refreshTaskStatus(taskId: Long) {
        val task = taskDao.getById(taskId) ?: return
        val steps = stepDao.getByTask(taskId)
        taskDao.updateStatusAndIncrementSyncVersion(
            taskId,
            progressCalculator.statusAfterStepChange(task, steps)
        )
    }

    private suspend fun normalizeStepPositions(taskId: Long) {
        stepDao.getByTask(taskId).forEachIndexed { index, step ->
            if (step.position != index) stepDao.save(step.copy(position = index))
        }
    }

    suspend fun deleteSubject(id: Long) = database.withTransaction {
        val subject = subjectDao.getById(id) ?: return@withTransaction
        val tasks = taskDao.getAllBySubject(id)
        if (syncOperationDao != null) {
            tasks.forEach { task ->
                val baseVersion = failedBaseFor(SyncOperationEntity.TASK, task.syncId)
                    ?: task.syncVersion
                syncOperationDao.enqueue(
                    SyncOperationEntity(
                        entityType = SyncOperationEntity.TASK,
                        operationType = "task.delete",
                        syncId = task.syncId,
                        baseVersion = baseVersion,
                        contentJson = JSONObject().put("subjectId", subject.syncId).toString()
                    )
                )
            }
            val subjectBaseVersion = failedBaseFor(SyncOperationEntity.SUBJECT, subject.syncId)
                ?: subject.syncVersion
            syncOperationDao.enqueue(
                SyncOperationEntity(
                    entityType = SyncOperationEntity.SUBJECT,
                    operationType = "subject.delete",
                    syncId = subject.syncId,
                    baseVersion = subjectBaseVersion,
                    contentJson = JSONObject().toString()
                )
            )
        }
        subjectDao.deleteById(id)
    }

    suspend fun deleteTask(id: Long) = database.withTransaction {
        val task = taskDao.getById(id) ?: return@withTransaction
        if (syncOperationDao != null) {
            val subject = subjectDao.getById(task.subjectId) ?: return@withTransaction
            val baseVersion = failedBaseFor(SyncOperationEntity.TASK, task.syncId) ?: task.syncVersion
            syncOperationDao.enqueue(
                SyncOperationEntity(
                    entityType = SyncOperationEntity.TASK,
                    operationType = "task.delete",
                    syncId = task.syncId,
                    baseVersion = baseVersion,
                    contentJson = JSONObject().put("subjectId", subject.syncId).toString()
                )
            )
        }
        taskDao.deleteById(id)
    }
    suspend fun deletePlanEntry(id: Long) = database.withTransaction {
        val entry = planEntryDao.getById(id) ?: return@withTransaction
        val task = taskDao.getById(entry.taskId) ?: return@withTransaction
        planEntryDao.deleteById(id)
        taskDao.incrementSyncVersion(entry.taskId)
        enqueueCurrentTask(task.syncId, task.syncVersion)
    }

    private suspend fun enqueueSubject(subject: SubjectEntity, baseVersion: Long) {
        val failedBase = failedBaseFor(SyncOperationEntity.SUBJECT, subject.syncId)
        val effectiveSubject = if (failedBase != null) {
            subject.copy(syncVersion = failedBase + 1L).also { subjectDao.save(it) }
        } else subject
        syncOperationDao?.enqueue(
            SyncOperationEntity(
                entityType = SyncOperationEntity.SUBJECT,
                operationType = "subject.upsert",
                syncId = effectiveSubject.syncId,
                baseVersion = failedBase ?: baseVersion,
                contentJson = SyncPayloadCodec.subjectContent(effectiveSubject).toString()
            )
        )
    }

    private suspend fun enqueueCurrentTask(syncId: String, baseVersion: Long) {
        if (syncOperationDao == null) return
        val task = taskDao.getBySyncId(syncId) ?: return
        enqueueTask(task, baseVersion)
    }

    private suspend fun enqueueTask(task: TaskEntity, baseVersion: Long) {
        val failedBase = failedBaseFor(SyncOperationEntity.TASK, task.syncId)
        val effectiveTask = if (failedBase != null) {
            task.copy(syncVersion = failedBase + 1L).also { taskDao.save(it) }
        } else task
        syncOperationDao?.enqueue(
            SyncOperationEntity(
                entityType = SyncOperationEntity.TASK,
                operationType = "task.upsert",
                syncId = effectiveTask.syncId,
                baseVersion = failedBase ?: baseVersion,
                contentJson = SyncPayloadCodec.taskContent(
                    effectiveTask, subjectDao, stepDao, planEntryDao
                ).toString()
            )
        )
    }

    private suspend fun failedBaseFor(entityType: String, syncId: String): Long? {
        val outbox = syncOperationDao ?: return null
        val failed = outbox.forEntity(entityType, syncId)
            .firstOrNull { it.state == SyncOperationEntity.FAILED } ?: return null
        outbox.deleteForEntity(entityType, syncId)
        return failed.baseVersion
    }
}
