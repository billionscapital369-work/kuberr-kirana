package com.svanamsofts.kiranichiti.database

import android.content.Context
import androidx.room.Room
import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.BillLine
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import com.svanamsofts.kiranichiti.billing.Payment
import com.svanamsofts.kiranichiti.billing.PaymentMode
import com.svanamsofts.kiranichiti.billing.PriceStatus
import com.svanamsofts.kiranichiti.billing.PriceBasis
import com.svanamsofts.kiranichiti.billing.RateUnitBasis
import com.svanamsofts.kiranichiti.billing.requireValidCompletedCheckout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class SavedBill(val header: BillEntity, val bill: Bill, val payments: List<Payment>, val history: List<BillHistoryEntity>)

class BillingRepository(private val dao: BillingDao) {
    private val saveMutex = Mutex()
    val unfinished: Flow<List<BillEntity>> get() = dao.unfinishedBills()
    val history: Flow<List<BillEntity>> get() = dao.billHistory()
    val catalogue: Flow<List<ProductEntity>> get() = dao.catalogue()

    suspend fun saveCatalogueProduct(name: String, unit: MeasureUnit, defaultRatePaise: Long, rateUnitBasis: RateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT) {
        val safeName = name.trim()
        require(safeName.isNotBlank()) { "Enter a product name." }
        require(defaultRatePaise >= 0) { "Product rate cannot be negative." }
        require(rateUnitBasis != RateUnitBasis.PER_KILOGRAM || unit == MeasureUnit.GRAM) {
            "Kilogram rate basis is only valid for gram products."
        }
        require(rateUnitBasis != RateUnitBasis.PER_LITRE || unit == MeasureUnit.MILLILITRE) {
            "Litre rate basis is only valid for millilitre products."
        }
        val now = System.currentTimeMillis()
        val existing = dao.productByName(safeName)
        dao.putProduct(ProductEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = safeName,
            unit = unit.name,
            defaultRatePaise = defaultRatePaise,
            defaultRateBasis = rateUnitBasis.name,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        ))
    }

    suspend fun save(
        bill: Bill,
        status: String = "OPEN",
        payments: List<Payment> = emptyList(),
        shopName: String = "KUBERR KIRANA",
        balanceDuePaise: Long = 0,
        eventType: String = "BILL_SAVED",
        details: String = "Bill saved",
        lineId: String? = null,
    ) {
        saveMutex.withLock {
        require(status in setOf("OPEN", "COMPLETED", "CANCELLED"))
        require(balanceDuePaise >= 0)
        if (status == "COMPLETED") {
            requireValidCompletedCheckout(bill, payments, balanceDuePaise)
        } else {
            require(payments.isEmpty() && balanceDuePaise == 0L) {
                "Only a completed bill can persist payments or a balance due"
            }
        }
        val now = System.currentTimeMillis()
        val previous = dao.bill(bill.id)
        val header = BillEntity(
            id = bill.id,
            billNumber = previous?.billNumber ?: "KC-${bill.id.take(8).uppercase()}",
            status = status,
            shopName = shopName,
            createdAt = previous?.createdAt ?: now,
            updatedAt = now,
            discountPaise = bill.discountPaise,
            adjustmentPaise = bill.adjustmentPaise,
            balanceDuePaise = balanceDuePaise,
        )
        val storedLines = bill.lines.mapIndexed { index, line -> Triple(true, index, line) } +
            bill.removedLines.mapIndexed { index, line -> Triple(false, index, line) }
        val items = storedLines.map { (active, position, line) ->
            BillItemEntity(
                storageId = "${bill.id}:${line.lineId}", lineId = line.lineId, billId = bill.id,
                originalSpokenText = line.originalSpokenText, displayName = line.name, quantity = line.quantity,
                unit = line.unit.name, unitPricePaise = line.unitPricePaise, priceStatus = line.priceStatus.name,
                active = active, createdAt = previous?.createdAt ?: now, updatedAt = now, position = position,
                lineTotalPaise = line.lineTotalPaise, priceBasis = line.priceBasis.name, rateUnitBasis = line.rateUnitBasis.name,
            )
        }
        val paymentRows = payments.map { PaymentEntity(UUID.randomUUID().toString(), bill.id, it.mode.name, it.amountPaise, null, now) }
        dao.saveSnapshot(header, items, paymentRows, BillHistoryEntity(billId = bill.id, lineId = lineId, eventType = eventType, details = details, occurredAt = now))
        }
    }

    suspend fun recordCreditCollection(
        billId: String,
        mode: PaymentMode,
        amountPaise: Long,
        details: String = "Balance payment received",
    ): Long {
        require(mode != PaymentMode.CREDIT) { "Select cash, UPI, or another received-payment mode." }
        val now = System.currentTimeMillis()
        return dao.recordCreditCollection(
            billId,
            PaymentEntity(UUID.randomUUID().toString(), billId, mode.name, amountPaise, null, now),
            BillHistoryEntity(billId = billId, lineId = null, eventType = "CREDIT_PAYMENT_RECEIVED", details = details, occurredAt = now),
        )
    }

    suspend fun load(id: String): SavedBill? {
        val header = dao.bill(id) ?: return null
        val lines = dao.allItems(id).map { row ->
            row.active to BillLine(
                lineId = row.lineId, name = row.displayName, originalSpokenText = row.originalSpokenText,
                quantity = row.quantity, unit = MeasureUnit.valueOf(row.unit), unitPricePaise = row.unitPricePaise,
                priceStatus = PriceStatus.valueOf(row.priceStatus), priceBasis = PriceBasis.valueOf(row.priceBasis), rateUnitBasis = RateUnitBasis.valueOf(row.rateUnitBasis),
                lineTotalPaise = row.lineTotalPaise,
            )
        }
        val bill = Bill(
            id = id,
            lines = lines.filter { it.first }.map { it.second },
            removedLines = lines.filterNot { it.first }.map { it.second },
            discountPaise = header.discountPaise,
            adjustmentPaise = header.adjustmentPaise,
        )
        val payments = dao.payments(id).map { Payment(PaymentMode.valueOf(it.mode), it.amountPaise) }
        return SavedBill(header, bill, payments, dao.events(id))
    }
}

object DatabaseProvider {
    @Volatile private var instance: KiraniDatabase? = null

    fun get(context: Context): KiraniDatabase = instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(context.applicationContext, KiraniDatabase::class.java, "kirani-chiti.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build().also { instance = it }
    }
}
