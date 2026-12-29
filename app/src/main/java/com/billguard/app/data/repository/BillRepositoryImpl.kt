package com.billguard.app.data.repository

import com.billguard.app.data.local.dao.BillDao
import com.billguard.app.data.local.entity.BillEntity
import com.billguard.app.data.local.entity.BillItemEntity
import com.billguard.app.data.local.entity.VerificationResultEntity
import com.billguard.app.domain.model.*
import com.billguard.app.domain.repo.BillRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BillRepositoryImpl @Inject constructor(
    private val billDao: BillDao,
    private val json: Json
) : BillRepository {

    override fun getAllBills(): Flow<List<Bill>> {
        return billDao.getAllBillsWithItems().map { list ->
            list.map { withItems ->
                Bill(
                    id = withItems.bill.id,
                    gstin = withItems.bill.gstin,
                    storeName = withItems.bill.storeName,
                    invoiceNumber = withItems.bill.invoiceNumber,
                    invoiceDate = withItems.bill.invoiceDate,
                    totalTax = withItems.bill.totalTax,
                    grandTotal = withItems.bill.grandTotal,
                    primaryCategory = ExpenseCategory.fromDisplayName(withItems.bill.primaryCategory),
                    items = withItems.items.map { it.toDomain() },
                    overallStatus = VerificationStatus.valueOf(withItems.bill.overallStatus),
                    totalPossibleOvercharge = withItems.bill.totalPossibleOvercharge,
                    createdAtTimestamp = withItems.bill.createdAtTimestamp
                )
            }
        }
    }

    override fun getBillById(id: String): Flow<Bill?> {
        return billDao.getBillWithItemsById(id).map { withItems ->
            withItems?.let {
                Bill(
                    id = it.bill.id,
                    gstin = it.bill.gstin,
                    storeName = it.bill.storeName,
                    invoiceNumber = it.bill.invoiceNumber,
                    invoiceDate = it.bill.invoiceDate,
                    totalTax = it.bill.totalTax,
                    grandTotal = it.bill.grandTotal,
                    primaryCategory = ExpenseCategory.fromDisplayName(it.bill.primaryCategory),
                    items = it.items.map { item -> item.toDomain() },
                    overallStatus = VerificationStatus.valueOf(it.bill.overallStatus),
                    totalPossibleOvercharge = it.bill.totalPossibleOvercharge,
                    createdAtTimestamp = it.bill.createdAtTimestamp
                )
            }
        }
    }

    override suspend fun saveBill(bill: Bill) {
        val entity = BillEntity(
            id = bill.id,
            gstin = bill.gstin,
            storeName = bill.storeName,
            invoiceNumber = bill.invoiceNumber,
            invoiceDate = bill.invoiceDate,
            totalTax = bill.totalTax,
            grandTotal = bill.grandTotal,
            primaryCategory = bill.primaryCategory.displayName,
            overallStatus = bill.overallStatus.name,
            totalPossibleOvercharge = bill.totalPossibleOvercharge,
            createdAtTimestamp = bill.createdAtTimestamp
        )
        billDao.insertBill(entity)
        val items = bill.items.map { item ->
            BillItemEntity(
                id = item.id,
                billId = bill.id,
                name = item.name,
                quantity = item.quantity,
                unitPrice = item.unitPrice,
                taxableValue = item.taxableValue,
                gstRateCharged = item.gstRateCharged,
                cgst = item.cgst,
                sgst = item.sgst,
                igst = item.igst,
                lineTotal = item.lineTotal,
                hsnCode = item.hsnCode,
                expectedGstRate = item.expectedGstRate,
                possibleOverchargeAmount = item.possibleOverchargeAmount,
                category = item.category.displayName,
                hasRateMismatch = item.hasRateMismatch
            )
        }
        billDao.deleteItemsForBill(bill.id)
        billDao.insertBillItems(items)
    }

    override suspend fun saveVerificationResult(result: VerificationResult) {
        val entity = VerificationResultEntity(
            billId = result.billId,
            gstin = result.gstin,
            overallStatus = result.overallStatus.name,
            isGstinValid = result.isGstinValid,
            gstinStatus = result.gstinStatus,
            isCompositionScheme = result.isCompositionScheme,
            storeNameMatchScore = result.storeNameMatchScore,
            totalPossibleOvercharge = result.totalPossibleOvercharge,
            calculationConsistent = result.calculationConsistent,
            notesJson = json.encodeToString(result.notes)
        )
        billDao.insertVerificationResult(entity)
    }

    override fun getVerificationResultByBillId(billId: String): Flow<VerificationResult?> {
        return billDao.getVerificationResultByBillId(billId).map { entity ->
            entity?.let {
                VerificationResult(
                    billId = it.billId,
                    gstin = it.gstin,
                    overallStatus = VerificationStatus.valueOf(it.overallStatus),
                    isGstinValid = it.isGstinValid,
                    gstinStatus = it.gstinStatus,
                    isCompositionScheme = it.isCompositionScheme,
                    storeNameMatchScore = it.storeNameMatchScore,
                    totalPossibleOvercharge = it.totalPossibleOvercharge,
                    calculationConsistent = it.calculationConsistent,
                    itemBreakdowns = emptyList(),
                    notes = try { json.decodeFromString(it.notesJson) } catch (_: Exception) { emptyList() }
                )
            }
        }
    }

    override suspend fun deleteBill(billId: String) {
        billDao.deleteBillById(billId)
    }

    override suspend fun deleteAllBills() {
        billDao.deleteAllBills()
    }

    private fun BillItemEntity.toDomain() = BillItem(
        id = id,
        billId = billId,
        name = name,
        quantity = quantity,
        unitPrice = unitPrice,
        taxableValue = taxableValue,
        gstRateCharged = gstRateCharged,
        cgst = cgst,
        sgst = sgst,
        igst = igst,
        lineTotal = lineTotal,
        hsnCode = hsnCode,
        expectedGstRate = expectedGstRate,
        possibleOverchargeAmount = possibleOverchargeAmount,
        category = ExpenseCategory.fromDisplayName(category),
        hasRateMismatch = hasRateMismatch
    )
}
