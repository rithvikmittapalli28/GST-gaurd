package com.billguard.app.domain.model

data class RateEntry(
    val id: Long = 0,
    val hsnCode: String,
    val description: String,
    val category: String,
    val rate: Double,
    val priceThreshold: Double?,
    val effectiveFrom: String,
    val effectiveTo: String?
)
