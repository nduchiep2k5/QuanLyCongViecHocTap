package com.example.quanlycongviechoctap.data.sync

import com.example.quanlycongviechoctap.data.local.dao.PlanEntryDao
import com.example.quanlycongviechoctap.data.local.dao.StepDao
import com.example.quanlycongviechoctap.data.local.dao.SubjectDao
import com.example.quanlycongviechoctap.data.local.dao.TaskDao
import com.example.quanlycongviechoctap.data.local.entity.PlanEntryEntity
import com.example.quanlycongviechoctap.data.local.entity.StepEntity
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import com.example.quanlycongviechoctap.data.local.entity.TaskEntity
import org.json.JSONArray
import org.json.JSONObject

/** P03 wire format. Device-only reminder delivery state is intentionally omitted. */
internal object SyncPayloadCodec {
    fun subjectContent(subject: SubjectEntity) = JSONObject()
        .put("subjectName", subject.subjectName)
        .put("colorHex", subject.colorHex)

    suspend fun taskContent(
        task: TaskEntity,
        subjectDao: SubjectDao,
        stepDao: StepDao,
        planEntryDao: PlanEntryDao
    ): JSONObject {
        val subject = subjectDao.getById(task.subjectId)
            ?: throw IllegalStateException("Task parent is missing")
        return taskContent(
            task = task,
            subjectSyncId = subject.syncId,
            steps = stepDao.getByTask(task.id),
            planEntries = planEntryDao.getByTask(task.id)
        )
    }

    fun taskContent(
        task: TaskEntity,
        subjectSyncId: String,
        steps: List<StepEntity>,
        planEntries: List<PlanEntryEntity>
    ): JSONObject {
        val stepIds = steps.associate { it.id to it.syncId }
        return JSONObject()
            .put("subjectId", subjectSyncId)
            .put("title", task.title)
            .put("description", task.description)
            .put("dueAtMillis", task.dueAtMillis ?: JSONObject.NULL)
            .put("priority", task.priority)
            .put("status", task.status)
            .put("reminderMinutes", task.reminderMinutes ?: JSONObject.NULL)
            .put("steps", JSONArray().apply {
                steps.sortedWith(compareBy<StepEntity> { it.position }.thenBy { it.id }).forEach { step ->
                    put(JSONObject()
                        .put("syncId", step.syncId)
                        .put("title", step.title)
                        .put("position", step.position)
                        .put("isCompleted", step.isCompleted))
                }
            })
            .put("planEntries", JSONArray().apply {
                planEntries.sortedBy { it.plannedStartMillis }.forEach { entry ->
                    put(JSONObject()
                        .put("syncId", entry.syncId)
                        .put("stepSyncId", entry.stepId?.let(stepIds::get) ?: JSONObject.NULL)
                        .put("plannedStartMillis", entry.plannedStartMillis)
                        .put("plannedEndMillis", entry.plannedEndMillis)
                        .put("note", entry.note))
                }
            })
    }
}
