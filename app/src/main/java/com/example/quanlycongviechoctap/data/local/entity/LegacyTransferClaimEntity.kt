package com.example.quanlycongviechoctap.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "legacy_transfer_claims",
    indices = [Index(value = ["syncId", "entityType"])]
)
data class LegacyTransferClaimEntity(
    @PrimaryKey val claimKey: String,
    val syncId: String,
    val entityType: String,
    val ownerProfileKey: String,
    val claimedAtMillis: Long = System.currentTimeMillis()
)
