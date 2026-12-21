package com.svanamsofts.kiranichiti.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.BillLine
import com.svanamsofts.kiranichiti.billing.MeasureUnit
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

    private suspend fun BillingDao.activeItemsOrEmpty(id: String): List<BillItemEntity> = runCatching { activeItems(id) }.getOrDefault(emptyList())
    private fun header() = BillEntity("bill-1", "KC-1", "OPEN", "Shop", 1, 1, 0, 0, 0)
    private fun item(line: String, bill: String) = BillItemEntity("$bill:$line", line, bill, null, "Tea", 1, "PIECE", 100, "CONFIRMED", true, 1, 1)
    private fun event(bill: String, type: String) = BillHistoryEntity(billId = bill, lineId = "line-1", eventType = type, details = type, occurredAt = 10)
}
