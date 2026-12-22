package com.svanamsofts.kiranichiti.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.BillLine
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import com.svanamsofts.kiranichiti.billing.Payment
import com.svanamsofts.kiranichiti.billing.PaymentMode
import com.svanamsofts.kiranichiti.billing.PriceBasis
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BillingDaoTest {
    private lateinit var db: KiraniDatabase
    private lateinit var dao: BillingDao

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KiraniDatabase::class.java).build()
        dao = db.billingDao()
    }

    @After fun close() = db.close()

    @Test fun snapshotPersistsBillItemsPaymentsAndHistoryTogether() = runBlocking {
        val bill = header()
        dao.saveSnapshot(
            bill,
            listOf(item("line-1", "bill-1")),
            listOf(PaymentEntity("pay-1", "bill-1", "CASH", 1500, null, 10)),
            BillHistoryEntity(billId = "bill-1", lineId = "line-1", eventType = "ADD", details = "Tea", occurredAt = 11),
        )
        assertEquals("bill-1", dao.bill("bill-1")?.id)
        assertEquals("Tea", dao.activeItems("bill-1").single().displayName)
        assertEquals(1500L, dao.payments("bill-1").single().amountPaise)
        assertEquals("ADD", dao.events("bill-1").single().eventType)
    }

    @Test fun failedSnapshotRollsBackAllWrites() = runBlocking {
        val badItem = item("line-1", "missing-bill")
        runCatching {
            dao.saveSnapshot(
                header(), listOf(badItem), emptyList(),
                BillHistoryEntity(billId = "bill-1", lineId = "line-1", eventType = "ADD", details = "Tea", occurredAt = 11),
            )
        }
        assertNull(dao.bill("bill-1"))
        assertEquals(emptyList<BillItemEntity>(), dao.activeItemsOrEmpty("bill-1"))
        assertEquals(emptyList<BillHistoryEntity>(), dao.events("bill-1"))
    }

    @Test fun completedBillCannotBeOverwrittenByAnotherSnapshot() = runBlocking {
        val completed = header().copy(status = "COMPLETED")
        dao.saveSnapshot(
            completed,
            listOf(item("line-1", "bill-1")),
            listOf(PaymentEntity("pay-1", "bill-1", "CASH", 100, null, 10)),
            BillHistoryEntity(billId = "bill-1", lineId = "line-1", eventType = "CHECKOUT", details = "Original", occurredAt = 11),
        )

        val overwritten = runCatching {
            dao.saveSnapshot(
                completed.copy(updatedAt = 20),
                listOf(item("line-1", "bill-1").copy(displayName = "Changed")),
                listOf(PaymentEntity("pay-2", "bill-1", "UPI", 100, null, 20)),
                BillHistoryEntity(billId = "bill-1", lineId = "line-1", eventType = "EDIT", details = "Changed", occurredAt = 20),
            )
        }

        assertTrue(overwritten.isFailure)
        assertEquals("Tea", dao.activeItems("bill-1").single().displayName)
        assertEquals("pay-1", dao.payments("bill-1").single().id)
        assertEquals("Original", dao.events("bill-1").single().details)
    }

    @Test fun completedSnapshotRejectsUnpricedOrUnreconciledCheckoutAtomically() = runBlocking {
        val completed = header().copy(status = "COMPLETED")
        val unpriced = item("line-1", "bill-1").copy(unitPricePaise = null, priceStatus = "PRICE_REQUIRED")
        val unpricedResult = runCatching {
            dao.saveSnapshot(completed, listOf(unpriced), emptyList(), event("bill-1", "CHECKOUT"))
        }
        assertTrue(unpricedResult.isFailure)
        assertNull(dao.bill("bill-1"))
        assertTrue(dao.events("bill-1").isEmpty())

        val mismatchedPayment = runCatching {
            dao.saveSnapshot(
                completed, listOf(item("line-1", "bill-1")),
                listOf(PaymentEntity("pay-bad", "bill-1", "CASH", 99, null, 10)),
                event("bill-1", "CHECKOUT"),
            )
        }
        assertTrue(mismatchedPayment.isFailure)
        assertNull(dao.bill("bill-1"))
        assertTrue(dao.payments("bill-1").isEmpty())
    }

    @Test fun completedBillAcceptsPartialBalanceCollectionAndKeepsLedgerReconciled() = runBlocking {
        dao.saveSnapshot(
            header().copy(status = "COMPLETED", balanceDuePaise = 5_000),
            listOf(item("line-1", "bill-1").copy(unitPricePaise = 10_000)),
            listOf(
                PaymentEntity("cash-1", "bill-1", "CASH", 5_000, null, 10),
                PaymentEntity("credit:bill-1", "bill-1", "CREDIT", 5_000, null, 10),
            ),
            event("bill-1", "CHECKOUT"),
        )
        val remaining = dao.recordCreditCollection(
            "bill-1",
            PaymentEntity("upi-1", "bill-1", "UPI", 2_000, null, 20),
            BillHistoryEntity(billId = "bill-1", lineId = null, eventType = "CREDIT_PAYMENT_RECEIVED", details = "UPI received", occurredAt = 20),
        )
        assertEquals(3_000L, remaining)
        assertEquals(3_000L, dao.bill("bill-1")?.balanceDuePaise)
        val payments = dao.payments("bill-1")
        assertEquals(10_000L, payments.sumOf { it.amountPaise })
        assertEquals(3_000L, payments.filter { it.mode == "CREDIT" }.sumOf { it.amountPaise })
        assertEquals(setOf("CASH", "UPI", "CREDIT"), payments.map { it.mode }.toSet())
        assertEquals("CREDIT_PAYMENT_RECEIVED", dao.events("bill-1").last().eventType)
        assertEquals("Tea", dao.activeItems("bill-1").single().displayName)
    }

    @Test fun balanceCollectionRejectsOverpaymentAndLeavesBillUntouched() = runBlocking {
        dao.saveSnapshot(
            header().copy(status = "COMPLETED", balanceDuePaise = 5_000),
            listOf(item("line-1", "bill-1").copy(unitPricePaise = 10_000)),
            listOf(
                PaymentEntity("cash-1", "bill-1", "CASH", 5_000, null, 10),
                PaymentEntity("credit:bill-1", "bill-1", "CREDIT", 5_000, null, 10),
            ),
            event("bill-1", "CHECKOUT"),
        )
        val result = runCatching {
            dao.recordCreditCollection(
                "bill-1",
                PaymentEntity("upi-too-much", "bill-1", "UPI", 5_001, null, 20),
                BillHistoryEntity(billId = "bill-1", lineId = null, eventType = "CREDIT_PAYMENT_RECEIVED", details = "Invalid", occurredAt = 20),
            )
        }
        assertTrue(result.isFailure)
        assertEquals(5_000L, dao.bill("bill-1")?.balanceDuePaise)
        assertEquals(2, dao.payments("bill-1").size)
        assertEquals(1, dao.events("bill-1").size)
    }

    @Test fun removedAndRestoredLinesRemainInSnapshotAndAppendHistory() = runBlocking {
        val repository = BillingRepository(dao)
        val line = BillLine(name = "Free text tea", quantity = 2, unit = MeasureUnit.PACKET)
        val withLine = Bill(id = "audit-1").add(line)
        repository.save(withLine, eventType = "ITEM_ADDED", details = "Added ${line.name}", lineId = line.lineId)

        val removed = withLine.remove(line.lineId)
        repository.save(removed, eventType = "ITEM_REMOVED", details = "Removed ${line.name}")
        val afterRemoval = requireNotNull(repository.load("audit-1"))
        assertTrue(afterRemoval.bill.lines.isEmpty())
        assertEquals(line, afterRemoval.bill.removedLines.single())
        assertEquals(listOf("ITEM_ADDED", "ITEM_REMOVED"), afterRemoval.history.map { it.eventType })
        assertEquals(line.lineId, afterRemoval.history.last().lineId)

        repository.save(removed.restore(line.lineId), eventType = "ITEM_RESTORED", details = "Restored ${line.name}")
        val afterRestore = requireNotNull(repository.load("audit-1"))
        assertEquals(line, afterRestore.bill.lines.single())
        assertTrue(afterRestore.bill.removedLines.isEmpty())
        assertEquals(listOf("ITEM_ADDED", "ITEM_REMOVED", "ITEM_RESTORED"), afterRestore.history.map { it.eventType })
        assertEquals(line.lineId, afterRestore.history.last().lineId)
    }

    @Test fun unfinishedBillCanBeLoadedAfterRepositoryRecreation() = runBlocking {
        val firstRepository = BillingRepository(dao)
        val active = BillLine(name = "Unknown local name", quantity = 500, unit = MeasureUnit.GRAM)
        val secondActive = BillLine(name = "Second line", quantity = 1, unit = MeasureUnit.PIECE)
        val removed = BillLine(name = "Removed free text", quantity = 2, unit = MeasureUnit.PIECE)
        val bill = Bill(id = "resume-1").add(active).add(secondActive).add(removed).remove(removed.lineId)
        firstRepository.save(bill, details = "Interrupted while adding items")
        val restartedRepository = BillingRepository(db.billingDao())
        val restored = restartedRepository.load("resume-1")
        assertEquals("OPEN", restored?.header?.status)
        assertEquals(listOf("Unknown local name", "Second line"), restored?.bill?.lines?.map { it.name })
        assertEquals(500L, restored?.bill?.lines?.single()?.quantity)
        assertEquals("Removed free text", restored?.bill?.removedLines?.single()?.name)
        assertEquals(removed.lineId, restored?.bill?.removedLines?.single()?.lineId)
        assertEquals(null, restored?.bill?.payablePaise)
    }

    @Test fun openDraftKeepsUnpricedDozenItemAndUnitAfterReload() = runBlocking {
        val repository = BillingRepository(dao)
        val line = BillLine(name = "Soap", quantity = 2, unit = MeasureUnit.DOZEN)
        val draft = Bill(id = "unpriced-dozen-draft").add(line)

        repository.save(draft, details = "Draft saved")
        val loaded = requireNotNull(repository.load(draft.id)).bill

        assertEquals(MeasureUnit.DOZEN, loaded.lines.single().unit)
        assertNull(loaded.lines.single().unitPricePaise)
        assertEquals("PRICE_REQUIRED", dao.activeItems(draft.id).single().priceStatus)
    }

    @Test fun confirmedIndependentLineTotalSurvivesRoomAndCheckoutValidation() = runBlocking {
        val repository = BillingRepository(dao)
        val line = BillLine(name = "Oil", quantity = 3, unit = MeasureUnit.LITRE).confirmLineTotal(10_001)
        val bill = Bill(id = "line-total-room").add(line)

        repository.save(
            bill = bill,
            status = "COMPLETED",
            payments = listOf(Payment(PaymentMode.CASH, 10_001)),
            eventType = "CHECKOUT_COMPLETED",
        )
        val restored = requireNotNull(repository.load(bill.id)).bill.lines.single()

        assertEquals(PriceBasis.LINE_TOTAL, restored.priceBasis)
        assertNull(restored.unitPricePaise)
        assertEquals(10_001L, restored.lineTotalPaise)
        assertEquals(10_001L, restored.amountPaise)
    }

    @Test fun versionOneBillMigratesAndKeepsItsConfirmedUnitRate() = runBlocking {
        db.close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-v1-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
            legacy.execSQL("CREATE TABLE bills (id TEXT NOT NULL, billNumber TEXT NOT NULL, status TEXT NOT NULL, shopName TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, discountPaise INTEGER NOT NULL, adjustmentPaise INTEGER NOT NULL, balanceDuePaise INTEGER NOT NULL, PRIMARY KEY(id))")
            legacy.execSQL("CREATE TABLE bill_items (storageId TEXT NOT NULL, lineId TEXT NOT NULL, billId TEXT NOT NULL, originalSpokenText TEXT, displayName TEXT NOT NULL, quantity INTEGER NOT NULL, unit TEXT NOT NULL, unitPricePaise INTEGER, priceStatus TEXT NOT NULL, active INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(storageId), FOREIGN KEY(billId) REFERENCES bills(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            legacy.execSQL("CREATE TABLE payments (id TEXT NOT NULL, billId TEXT NOT NULL, mode TEXT NOT NULL, amountPaise INTEGER NOT NULL, reference TEXT, createdAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(billId) REFERENCES bills(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            legacy.execSQL("CREATE TABLE bill_history (eventId INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, billId TEXT NOT NULL, lineId TEXT, eventType TEXT NOT NULL, details TEXT NOT NULL, occurredAt INTEGER NOT NULL, FOREIGN KEY(billId) REFERENCES bills(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            legacy.execSQL("CREATE INDEX index_bills_status ON bills(status)")
            legacy.execSQL("CREATE INDEX index_bills_createdAt ON bills(createdAt)")
            legacy.execSQL("CREATE INDEX index_bill_items_billId ON bill_items(billId)")
            legacy.execSQL("CREATE UNIQUE INDEX index_bill_items_lineId ON bill_items(lineId)")
            legacy.execSQL("CREATE INDEX index_payments_billId ON payments(billId)")
            legacy.execSQL("CREATE INDEX index_payments_createdAt ON payments(createdAt)")
            legacy.execSQL("CREATE INDEX index_bill_history_billId ON bill_history(billId)")
            legacy.execSQL("CREATE INDEX index_bill_history_occurredAt ON bill_history(occurredAt)")
            legacy.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            legacy.execSQL("INSERT INTO room_master_table (id, identity_hash) VALUES (42, '5a2cf1dca89d996e59bc4c97c2f9f98c')")
            legacy.execSQL("INSERT INTO bills VALUES ('legacy', 'KC-LEGACY', 'OPEN', 'Shop', 1, 1, 0, 0, 0)")
            legacy.execSQL("INSERT INTO bill_items VALUES ('legacy:line', 'line', 'legacy', 'Rice 2 kg rate 10', 'Rice', 2, 'KILOGRAM', 1000, 'CONFIRMED', 1, 1, 1, 0)")
            legacy.version = 1
        }

        val migrated = Room.databaseBuilder(context, KiraniDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .build()
        try {
            val loaded = requireNotNull(BillingRepository(migrated.billingDao()).load("legacy"))
            assertEquals("Rice", loaded.bill.lines.single().name)
            assertEquals(2_000L, loaded.bill.payablePaise)
            assertEquals(PriceBasis.UNIT_RATE, loaded.bill.lines.single().priceBasis)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun sellerCatalogueProductCanBeCreatedAndUpdatedWithoutInventoryFields() = runBlocking {
        val repository = BillingRepository(dao)
        repository.saveCatalogueProduct("ಸಕ್ಕರೆ Sugar", MeasureUnit.KILOGRAM, 5_500)
        val first = requireNotNull(dao.productByName("ಸಕ್ಕರೆ sugar"))

        repository.saveCatalogueProduct("ಸಕ್ಕರೆ Sugar", MeasureUnit.GRAM, 55)
        val updated = requireNotNull(dao.productByName("ಸಕ್ಕರೆ SUGAR"))

        assertEquals(first.id, updated.id)
        assertEquals(MeasureUnit.GRAM.name, updated.unit)
        assertEquals(55L, updated.defaultRatePaise)
        assertEquals(first.createdAt, updated.createdAt)
    }

    private suspend fun BillingDao.activeItemsOrEmpty(id: String): List<BillItemEntity> = runCatching { activeItems(id) }.getOrDefault(emptyList())
    private fun header() = BillEntity("bill-1", "KC-1", "OPEN", "Shop", 1, 1, 0, 0, 0)
    private fun item(line: String, bill: String) = BillItemEntity("$bill:$line", line, bill, null, "Tea", 1, "PIECE", 100, "CONFIRMED", true, 1, 1)
    private fun event(bill: String, type: String) = BillHistoryEntity(billId = bill, lineId = "line-1", eventType = type, details = type, occurredAt = 10)
}
