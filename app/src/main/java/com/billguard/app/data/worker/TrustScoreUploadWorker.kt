package com.billguard.app.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.billguard.app.data.local.dao.PendingUploadDao
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@HiltWorker
class TrustScoreUploadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val pendingUploadDao: PendingUploadDao,
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val pendingList = pendingUploadDao.getAllPending()
        if (pendingList.isEmpty()) return Result.success()

        try {
            if (auth.currentUser == null) {
                auth.signInAnonymously().await()
            }
            val userId = auth.currentUser?.uid ?: return Result.retry()

            val currentDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

            for (upload in pendingList) {
                // Submit contribution submission doc
                val submissionData = hashMapOf(
                    "gstin" to upload.gstin,
                    "invoice_hash" to upload.invoiceHash,
                    "user_id" to userId,
                    "has_rate_mismatch" to upload.hasRateMismatch,
                    "has_gstin_issue" to upload.hasGstinIssue,
                    "has_calc_inconsistency" to upload.hasCalcInconsistency,
                    "timestamp" to FieldValue.serverTimestamp()
                )

                firestore.collection("contributions")
                    .document(upload.invoiceHash)
                    .set(submissionData, SetOptions.merge())
                    .await()

                pendingUploadDao.deletePending(upload.invoiceHash)
            }
            return Result.success()
        } catch (e: Exception) {
            return Result.retry()
        }
    }
}
