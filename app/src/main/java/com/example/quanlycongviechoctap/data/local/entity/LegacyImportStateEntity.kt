package com.example.quanlycongviechoctap.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "legacy_import_state")
data class LegacyImportStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val importId: String,
    val sourceProfileKey: String = "guest",
    val status: String = QUEUED,
    val expectedSubjectsJson: String,
    val expectedTasksJson: String,
    val sourceVersionsJson: String,
    val expectedOperationCount: Int,
    val acknowledgedOperationCount: Int = 0,
    val lastError: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        const val SINGLETON_ID = 1
        const val QUEUED = "QUEUED"
        const val VERIFYING = "VERIFYING"
        const val COMPLETE = "COMPLETE"
        const val NEEDS_REVIEW = "NEEDS_REVIEW"
    }
}
