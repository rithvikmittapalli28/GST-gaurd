package com.billguard.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class StrictBillJson(
    val gstin: String? = null,
    val store_name: String? = null,
    val invoice_number: String? = null,
    val invoice_date: String? = null,
    val items: List<StrictBillItemJson> = emptyList(),
    val total_tax: Double? = null,
    val grand_total: Double? = null,
    val confidence: Double = 0.0
)

@Serializable
data class StrictBillItemJson(
    val name: String,
    val hsn_code: String? = null,
    val quantity: Double = 1.0,
    val unit_price: Double = 0.0,
    val taxable_value: Double = 0.0,
    val gst_rate_charged: Double? = null,
    val cgst: Double? = null,
    val sgst: Double? = null,
    val igst: Double? = null,
    val line_total: Double = 0.0
)
