package com.billguard.app.domain.repo

import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.VerificationResult
import kotlinx.coroutines.flow.Flow

interface BillRepository {
    fun getAllBills(): Flow<List<Bill>>
    fun getBillById(id: String): Flow<Bill?>
    suspend fun saveBill(bill: Bill)
    suspend fun saveVerificationResult(result: VerificationResult)
    fun getVerificationResultByBillId(billId: String): Flow<VerificationResult?>
    suspend fun deleteBill(billId: String)
    suspend fun deleteAllBills()
}
