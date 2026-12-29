package com.billguard.app.data.remote.service

import com.billguard.app.data.local.dao.PendingUploadDao
import com.billguard.app.data.local.entity.PendingUploadEntity
import com.billguard.app.domain.model.DisputeReport
import com.billguard.app.domain.model.ShopTrustScore
import com.billguard.app.domain.repo.TrustScoreRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

class FirestoreTrustScoreRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val pendingUploadDao: PendingUploadDao
) : TrustScoreRepository {

    override suspend fun getTrustScore(gstin: String): Result<ShopTrustScore> = withContext(Dispatchers.IO) {
        try {
            val doc = firestore.collection("shop_trust_aggregates").document(gstin).get().await()
            if (!doc.exists()) {
                return@withContext Result.success(
                    ShopTrustScore(
                        gstin = gstin,
                        totalBillsChecked = 0,
                        billsWithNoIssues = 0,
                        billsWithPossibleRateMismatch = 0,
                        gstinStatusIssues = 0,
                        calculationInconsistencies = 0,
                        lastCheckedDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
                        distinctUsersCount = 0,
                        hasActiveDispute = false
                    )
                )
            }

            val totalBills = doc.getLong("total_bills_checked")?.toInt() ?: 0
            val noIssues = doc.getLong("bills_with_no_issues")?.toInt() ?: 0
            val rateMismatch = doc.getLong("bills_with_possible_rate_mismatch")?.toInt() ?: 0
            val statusIssues = doc.getLong("gstin_status_issues")?.toInt() ?: 0
            val calcInconsistencies = doc.getLong("calculation_inconsistencies")?.toInt() ?: 0
            val lastChecked = doc.getString("last_checked_date") ?: ""
            val distinctUsers = doc.getLong("distinct_users_count")?.toInt() ?: 0
            val activeDispute = doc.getBoolean("has_active_dispute") ?: false

            Result.success(
                ShopTrustScore(
                    gstin = gstin,
                    totalBillsChecked = totalBills,
                    billsWithNoIssues = noIssues,
                    billsWithPossibleRateMismatch = rateMismatch,
                    gstinStatusIssues = statusIssues,
                    calculationInconsistencies = calcInconsistencies,
                    lastCheckedDate = lastChecked,
                    distinctUsersCount = distinctUsers,
                    hasActiveDispute = activeDispute
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun queueContribution(
        gstin: String,
        invoiceHash: String,
        hasRateMismatch: Boolean,
        hasGstinIssue: Boolean,
        hasCalcInconsistency: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // Save locally to pending uploads
            pendingUploadDao.insertPending(
                PendingUploadEntity(
                    invoiceHash = invoiceHash,
                    gstin = gstin,
                    hasRateMismatch = hasRateMismatch,
                    hasGstinIssue = hasGstinIssue,
                    hasCalcInconsistency = hasCalcInconsistency,
                    timestamp = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun submitDispute(report: DisputeReport): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            ensureAuthenticated()
            val disputeMap = mapOf(
                "id" to report.id,
                "gstin" to report.gstin,
                "reason" to report.reason,
                "contact_email" to report.contactEmail,
                "created_at" to report.createdAtTimestamp,
                "status" to "UNDER_REVIEW"
            )
            firestore.collection("disputes").document(report.id).set(disputeMap).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun ensureAuthenticated() {
        if (auth.currentUser == null) {
            auth.signInAnonymously().await()
        }
    }
}
