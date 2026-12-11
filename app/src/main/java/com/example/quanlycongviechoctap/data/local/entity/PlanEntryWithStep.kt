package com.example.quanlycongviechoctap.data.local.entity

data class PlanEntryWithStep(
    val id: Long,
    val taskId: Long,
    val plannedStartMillis: Long,
    val plannedEndMillis: Long,
    val note: String,
    val stepId: Long,
    val stepTitle: String,
    val isCompleted: Boolean
)
