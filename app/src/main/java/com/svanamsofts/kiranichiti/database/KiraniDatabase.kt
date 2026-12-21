package com.svanamsofts.kiranichiti.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class BillingDao {
    @Upsert
    abstract suspend fun putBill(bill: BillEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putItems(items: List<BillItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putPayments(payments: List<PaymentEntity>)

    @Insert
    abstract suspend fun addHistory(event: BillHistoryEntity)

    @Query("DELETE FROM bill_items WHERE billId = :billId")
    abstract suspend fun clearItems(billId: String)

    @Query("DELETE FROM payments WHERE billId = :billId")
    abstract suspend fun clearPayments(billId: String)

    @Query("SELECT * FROM bills WHERE id = :billId LIMIT 1")
    abstract suspend fun bill(billId: String): BillEntity?

    @Query("SELECT * FROM bills WHERE status = 'OPEN' ORDER BY updatedAt DESC")
    abstract fun unfinishedBills(): Flow<List<BillEntity>>

    @Query("SELECT * FROM bills ORDER BY createdAt DESC")
    abstract fun billHistory(): Flow<List<BillEntity>>

    @Query("SELECT * FROM bill_items WHERE billId = :billId AND active = 1 ORDER BY position, createdAt")
    abstract suspend fun activeItems(billId: String): List<BillItemEntity>

    @Query("SELECT * FROM bill_items WHERE billId = :billId ORDER BY active DESC, position, createdAt")
    abstract suspend fun allItems(billId: String): List<BillItemEntity>

    @Query("SELECT * FROM payments WHERE billId = :billId ORDER BY createdAt")
    abstract suspend fun payments(billId: String): List<PaymentEntity>

    @Query("SELECT * FROM bill_history WHERE billId = :billId ORDER BY occurredAt, eventId")
    abstract suspend fun events(billId: String): List<BillHistoryEntity>

    @Transaction
    open suspend fun saveSnapshot(
        bill: BillEntity,
        items: List<BillItemEntity>,
        payments: List<PaymentEntity>,
        event: BillHistoryEntity,
    ) {
        require(bill.status in setOf("OPEN", "COMPLETED", "CANCELLED"))
        require(bill.balanceDuePaise >= 0)
        if (bill.status == "COMPLETED") {
            val activeItems = items.filter { it.active }
            require(activeItems.isNotEmpty()) { "A completed bill must contain at least one item" }
            require(activeItems.all { it.priceStatus == "CONFIRMED" && it.unitPricePaise != null }) {
                "Every completed bill item must have a confirmed price"
            }
            val subtotal = activeItems.fold(0L) { total, item ->
                val unitPrice = requireNotNull(item.unitPricePaise)
                require(item.quantity > 0 && unitPrice >= 0)
                Math.addExact(total, Math.multiplyExact(item.quantity, unitPrice))
            }
            require(bill.discountPaise in 0..subtotal) { "Discount cannot exceed the item subtotal" }
            val payable = Math.addExact(subtotal - bill.discountPaise, bill.adjustmentPaise)
            require(payable >= 0) { "Adjustment cannot make the completed bill total negative" }
            require(bill.balanceDuePaise <= payable) { "Balance due must be within the payable amount" }
            require(payments.all { it.amountPaise > 0 }) { "Payment amounts must be positive" }
            val recordedTotal = payments.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
            require(recordedTotal == payable) { "Recorded payments and credit must equal the payable amount" }
            val recordedCredit = payments.filter { it.mode == "CREDIT" }
                .fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
            require(recordedCredit == bill.balanceDuePaise) { "Credit payments must equal the balance due" }
        } else {
            require(payments.isEmpty() && bill.balanceDuePaise == 0L) {
                "Only a completed bill can persist payments or a balance due"
            }
        }
        val existing = bill(bill.id)
        check(existing?.status !in setOf("COMPLETED", "CANCELLED")) {
            "A completed or cancelled bill is immutable"
        }
        putBill(bill)
        clearItems(bill.id)
        if (items.isNotEmpty()) putItems(items)
        clearPayments(bill.id)
        if (payments.isNotEmpty()) putPayments(payments)
        addHistory(event)
    }
}

@Database(entities = [BillEntity::class, BillItemEntity::class, PaymentEntity::class, BillHistoryEntity::class], version = 1, exportSchema = true)
abstract class KiraniDatabase : RoomDatabase() {
    abstract fun billingDao(): BillingDao
}
