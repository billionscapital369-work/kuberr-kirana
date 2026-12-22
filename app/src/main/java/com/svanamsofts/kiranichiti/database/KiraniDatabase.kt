package com.svanamsofts.kiranichiti.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
abstract class BillingDao {
    @Upsert
    abstract suspend fun putBill(bill: BillEntity)

    @Upsert
    abstract suspend fun putProduct(product: ProductEntity)

    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE")
    abstract fun catalogue(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE name = :name COLLATE NOCASE LIMIT 1")
    abstract suspend fun productByName(name: String): ProductEntity?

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
    @Transaction
    open suspend fun recordCreditCollection(
        billId: String,
        payment: PaymentEntity,
        event: BillHistoryEntity,
    ): Long {
        val current = bill(billId) ?: error("Bill was not found")
        check(current.status == "COMPLETED") { "Only a completed bill can receive a balance payment" }
        require(payment.billId == billId) { "Payment belongs to a different bill" }
        require(payment.amountPaise > 0) { "Payment must be positive" }
        require(payment.mode in setOf("CASH", "UPI", "OTHER")) { "Choose an actual payment mode, not credit" }
        val existingPayments = payments(billId)
        val existingCredit = existingPayments.filter { it.mode == "CREDIT" }
            .fold(0L) { total, row -> Math.addExact(total, row.amountPaise) }
        require(existingCredit == current.balanceDuePaise) { "Stored credit does not match the bill balance; reconcile before collecting payment" }
        require(payment.amountPaise <= current.balanceDuePaise) { "Payment exceeds the outstanding balance" }
        val remaining = current.balanceDuePaise - payment.amountPaise
        val updatedPayments = existingPayments.filterNot { it.mode == "CREDIT" } + payment +
            if (remaining > 0) listOf(PaymentEntity("credit:$billId", billId, "CREDIT", remaining, null, payment.createdAt)) else emptyList()
        putBill(current.copy(updatedAt = payment.createdAt, balanceDuePaise = remaining))
        clearPayments(billId)
        putPayments(updatedPayments)
        addHistory(event.copy(billId = billId))
        return remaining
    }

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
            require(activeItems.all { item ->
                item.priceStatus == "CONFIRMED" && when (item.priceBasis) {
                    "UNIT_RATE" -> item.unitPricePaise != null && item.lineTotalPaise == null
                    "LINE_TOTAL" -> item.unitPricePaise == null && item.lineTotalPaise != null
                    else -> false
                }
            }) {
                "Every completed bill item must have a confirmed price"
            }
            val subtotal = activeItems.fold(0L) { total, item ->
                require(item.quantity > 0)
                val amount = when (item.priceBasis) {
                    "UNIT_RATE" -> {
                        require(item.rateUnitBasis in setOf("PER_SELECTED_UNIT", "PER_KILOGRAM"))
                        require(item.rateUnitBasis != "PER_KILOGRAM" || item.unit == "GRAM") {
                            "Kilogram rate basis is only valid for gram quantities"
                        }
                        val rate = requireNotNull(item.unitPricePaise).also { require(it >= 0) }
                        if (item.unit == "GRAM" && item.rateUnitBasis == "PER_KILOGRAM")
                            java.math.BigDecimal.valueOf(item.quantity).multiply(java.math.BigDecimal.valueOf(rate))
                                .divide(java.math.BigDecimal.valueOf(1000), 0, java.math.RoundingMode.HALF_UP).longValueExact()
                        else Math.multiplyExact(item.quantity, rate)
                    }
                    "LINE_TOTAL" -> requireNotNull(item.lineTotalPaise).also { require(it >= 0) }
                    else -> error("Unknown price basis: ${item.priceBasis}")
                }
                Math.addExact(total, amount)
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

@Database(entities = [BillEntity::class, BillItemEntity::class, PaymentEntity::class, BillHistoryEntity::class, ProductEntity::class], version = 4, exportSchema = true)
abstract class KiraniDatabase : RoomDatabase() {
    abstract fun billingDao(): BillingDao
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS products (id TEXT NOT NULL, name TEXT NOT NULL, unit TEXT NOT NULL, defaultRatePaise INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_products_name ON products(name)")
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE bill_items ADD COLUMN lineTotalPaise INTEGER")
        db.execSQL("ALTER TABLE bill_items ADD COLUMN priceBasis TEXT NOT NULL DEFAULT 'UNIT_RATE'")
    }
}


val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE bill_items ADD COLUMN rateUnitBasis TEXT NOT NULL DEFAULT 'PER_SELECTED_UNIT'")
        db.execSQL("ALTER TABLE products ADD COLUMN defaultRateBasis TEXT NOT NULL DEFAULT 'PER_SELECTED_UNIT'")
    }
}
