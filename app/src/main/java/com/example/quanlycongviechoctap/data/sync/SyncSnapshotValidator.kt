package com.example.quanlycongviechoctap.data.sync

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Validates the entire P03 snapshot before any rows are applied to Room. */
internal object SyncSnapshotValidator {
    private val colorPattern = Regex("^#[0-9a-fA-F]{6}$")

    fun validate(snapshot: SyncSnapshot) {
        if (snapshot.schemaVersion != 1) invalid()

        val subjects = snapshot.subjects.associateByUnique(RemoteSubject::syncId)
        snapshot.subjects.forEach { subject ->
            requireUuid(subject.syncId)
            if (subject.version < 1) invalid()
            if (subject.deleted) {
                if (subject.content != null) invalid()
            } else {
                val content = subject.content ?: invalid()
                val name = content.requiredString("subjectName", 120)
                val color = content.requiredString("colorHex", 7)
                if (name.isBlank() || !colorPattern.matches(color)) invalid()
            }
        }

        val activeSubjectIds = subjects.values
            .filterNot(RemoteSubject::deleted)
            .mapTo(mutableSetOf(), RemoteSubject::syncId)
        snapshot.tasks.associateByUnique(RemoteTask::syncId)
        val allStepIds = mutableSetOf<String>()
        val allPlanIds = mutableSetOf<String>()

        snapshot.tasks.forEach { task ->
            requireUuid(task.syncId)
            if (task.version < 1) invalid()
            if (task.deleted) {
                if (task.content != null) invalid()
                task.subjectSyncId?.let(::requireUuid)
                return@forEach
            }

            val content = task.content ?: invalid()
            val contentSubjectId = content.requiredString("subjectId", 36).also(::requireUuid)
            if (task.subjectSyncId != null && task.subjectSyncId != contentSubjectId) invalid()
            if (contentSubjectId !in activeSubjectIds) invalid()

            val title = content.requiredString("title", 200)
            val description = content.requiredString("description", 2_000)
            if (title.isBlank() || description.length > 2_000) invalid()
            val priority = content.requiredInt("priority")
            if (priority !in 0..2) invalid()
            val status = content.requiredString("status", 20)
            if (status !in setOf("TODO", "IN_PROGRESS", "COMPLETED")) invalid()
            val dueAt = content.requiredNullableLong("dueAtMillis")
            if (dueAt != null && dueAt < 0) invalid()
            val reminderMinutes = content.requiredNullableInt("reminderMinutes")
            if (reminderMinutes != null && reminderMinutes !in setOf(60, 1_440)) invalid()

            val steps = content.requiredArray("steps")
            if (steps.length() > 500) invalid()
            val stepIds = mutableSetOf<String>()
            val positions = mutableSetOf<Int>()
            var completedSteps = 0
            repeat(steps.length()) { index ->
                val step = steps.requiredObject(index)
                val stepId = step.requiredString("syncId", 36).also(::requireUuid)
                val stepTitle = step.requiredString("title", 180)
                val position = step.requiredInt("position")
                val completed = step.requiredBoolean("isCompleted")
                if (stepTitle.isBlank() || position !in 0..100_000) invalid()
                if (!stepIds.add(stepId) || !allStepIds.add(stepId) || !positions.add(position)) invalid()
                if (completed) completedSteps++
            }
            if (steps.length() > 0) {
                val expectedStatus = when (completedSteps) {
                    0 -> "TODO"
                    steps.length() -> "COMPLETED"
                    else -> "IN_PROGRESS"
                }
                if (status != expectedStatus) invalid()
            }

            val plans = content.requiredArray("planEntries")
            if (plans.length() > 500) invalid()
            val linkedStepIds = mutableSetOf<String>()
            repeat(plans.length()) { index ->
                val plan = plans.requiredObject(index)
                val planId = plan.requiredString("syncId", 36).also(::requireUuid)
                if (!allPlanIds.add(planId)) invalid()
                val stepSyncId = plan.requiredNullableString("stepSyncId", 36)
                if (stepSyncId != null) {
                    requireUuid(stepSyncId)
                    if (stepSyncId !in stepIds || !linkedStepIds.add(stepSyncId)) invalid()
                }
                val start = plan.requiredLong("plannedStartMillis")
                val end = plan.requiredLong("plannedEndMillis")
                val note = plan.requiredString("note", 1_000)
                if (start < 0 || end <= start || note.length > 1_000) invalid()
            }
        }
    }

    private fun <T> List<T>.associateByUnique(key: (T) -> String): Map<String, T> {
        val result = LinkedHashMap<String, T>(size)
        forEach { value ->
            val id = key(value)
            if (result.put(id, value) != null) invalid()
        }
        return result
    }

    private fun requireUuid(value: String) {
        val canonical = runCatching { UUID.fromString(value).toString() }.getOrNull()
        if (canonical != value) invalid()
    }

    private fun JSONObject.requiredString(key: String, maxLength: Int): String {
        val value = opt(key) as? String ?: invalid()
        if (value.length > maxLength) invalid()
        return value
    }

    private fun JSONObject.requiredLong(key: String): Long {
        if (!has(key) || isNull(key)) invalid()
        return numberToLong(opt(key))
    }

    private fun JSONObject.requiredInt(key: String): Int {
        val value = requiredLong(key)
        if (value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) invalid()
        return value.toInt()
    }

    private fun JSONObject.requiredNullableLong(key: String): Long? {
        if (!has(key)) invalid()
        if (isNull(key)) return null
        return numberToLong(opt(key))
    }

    private fun JSONObject.requiredNullableInt(key: String): Int? {
        val value = requiredNullableLong(key) ?: return null
        if (value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) invalid()
        return value.toInt()
    }

    private fun JSONObject.requiredNullableString(key: String, maxLength: Int): String? {
        if (!has(key)) invalid()
        if (isNull(key)) return null
        return requiredString(key, maxLength)
    }

    private fun JSONObject.requiredBoolean(key: String): Boolean =
        opt(key) as? Boolean ?: invalid()

    private fun JSONObject.requiredArray(key: String): JSONArray =
        optJSONArray(key) ?: invalid()

    private fun JSONArray.requiredObject(index: Int): JSONObject =
        optJSONObject(index) ?: invalid()

    private fun numberToLong(value: Any?): Long {
        val number = value as? Number ?: invalid()
        val converted = number.toLong()
        if (!number.toDouble().isFinite() || number.toDouble() != converted.toDouble()) invalid()
        return converted
    }

    private fun invalid(): Nothing =
        throw SyncApiException.Permanent(200, "invalid_snapshot")
}
