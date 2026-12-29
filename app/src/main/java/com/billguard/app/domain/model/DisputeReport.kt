package com.billguard.app.domain.model

data class DisputeReport(
    val id: String,
    val gstin: String,
    val reason: String,
    val contactEmail: String?,
    val createdAtTimestamp: Long = System.currentTimeMillis(),
    val status: String = "UNDER_REVIEW"
)
