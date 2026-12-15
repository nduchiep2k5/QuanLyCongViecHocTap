package com.example.quanlycongviechoctap.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val initialPullCompleted: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSuccessMillis: Long? = null,
    val lastError: String? = null
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
