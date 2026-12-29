package com.billguard.app.data.local.dao

import androidx.room.*
import com.billguard.app.data.local.entity.BillEntity
import com.billguard.app.data.local.entity.BillItemEntity
import com.billguard.app.data.local.entity.VerificationResultEntity
import kotlinx.coroutines.flow.Flow

data class BillWithItems(
    @Embedded val bill: BillEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "billId"
    )
    val items: List<BillItemEntity>
)

@Dao
interface BillDao {
    @Transaction
    @Query("SELECT * FROM bills ORDER BY createdAtTimestamp DESC")
    fun getAllBillsWithItems(): Flow<List<BillWithItems>>

    @Transaction
    @Query("SELECT * FROM bills WHERE id = :id")
    fun getBillWithItemsById(id: String): Flow<BillWithItems?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBill(bill: BillEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBillItems(items: List<BillItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVerificationResult(result: VerificationResultEntity)

    @Query("SELECT * FROM verification_results WHERE billId = :billId")
    fun getVerificationResultByBillId(billId: String): Flow<VerificationResultEntity?>

    @Query("DELETE FROM bills WHERE id = :id")
    suspend fun deleteBillById(id: String)

    @Query("DELETE FROM bills")
    suspend fun deleteAllBills()

    @Query("DELETE FROM bill_items WHERE billId = :billId")
    suspend fun deleteItemsForBill(billId: String)
}
