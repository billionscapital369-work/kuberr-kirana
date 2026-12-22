package com.svanamsofts.kiranichiti.billing

import java.util.UUID

fun parseRupeesPaise(text: String): Long? {
    if (text.isBlank()) return null
    val value = text.trim().toBigDecimalOrNull() ?: throw IllegalArgumentException("Enter a valid amount")
    require(value >= java.math.BigDecimal.ZERO) { "Amount cannot be negative" }
    return value.movePointRight(2).setScale(0, java.math.RoundingMode.UNNECESSARY).longValueExact()
}

fun parseSignedRupeesPaise(text: String): Long {
    if (text.isBlank()) return 0
    val value = text.trim().toBigDecimalOrNull() ?: throw IllegalArgumentException("Enter a valid adjustment")
    return value.movePointRight(2).setScale(0, java.math.RoundingMode.UNNECESSARY).longValueExact()
}

enum class PriceStatus { PRICE_REQUIRED, CONFIRMED }
enum class PriceBasis { UNIT_RATE, LINE_TOTAL }
enum class RateUnitBasis { PER_SELECTED_UNIT, PER_KILOGRAM, PER_LITRE }

enum class MeasureUnit(val label: String) {
    PIECE("pc"), PACKET("packet"), DOZEN("dozen"), GRAM("g"), KILOGRAM("kg"), MILLILITRE("ml"), LITRE("L")
}

data class BillLine(
    val lineId: String = UUID.randomUUID().toString(),
    val name: String,
    val originalSpokenText: String? = null,
    val quantity: Long,
    val unit: MeasureUnit,
    val unitPricePaise: Long? = null,
    val priceStatus: PriceStatus = PriceStatus.PRICE_REQUIRED,
    val priceBasis: PriceBasis = PriceBasis.UNIT_RATE,
    val lineTotalPaise: Long? = null,
    val rateUnitBasis: RateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT,
) {
    init {
        require(name.isNotBlank()) { "Item name is required" }
        require(quantity > 0) { "Quantity must be positive" }
        require(unitPricePaise == null || unitPricePaise >= 0) { "Price cannot be negative" }
        require(lineTotalPaise == null || lineTotalPaise >= 0) { "Line total cannot be negative" }
        require(rateUnitBasis != RateUnitBasis.PER_KILOGRAM || unit == MeasureUnit.GRAM) {
            "Kilogram rate basis is only valid for gram quantities"
        }
        require(rateUnitBasis != RateUnitBasis.PER_LITRE || unit == MeasureUnit.MILLILITRE) {
            "Litre rate basis is only valid for millilitre quantities"
        }
        when (priceBasis) {
            PriceBasis.UNIT_RATE -> {
                require(lineTotalPaise == null) { "Unit-rate rows cannot also store a line total" }
                require((unitPricePaise == null) == (priceStatus == PriceStatus.PRICE_REQUIRED))
            }
            PriceBasis.LINE_TOTAL -> {
                require(unitPricePaise == null) { "Line-total rows cannot also store a unit rate" }
                require(lineTotalPaise != null) { "Line-total rows require an explicit total" }
            }
        }
    }

    val amountPaise: Long?
        get() = when (priceBasis) {
            PriceBasis.UNIT_RATE -> unitPricePaise?.let { rate ->
                if ((unit == MeasureUnit.GRAM && rateUnitBasis == RateUnitBasis.PER_KILOGRAM) ||
                    (unit == MeasureUnit.MILLILITRE && rateUnitBasis == RateUnitBasis.PER_LITRE)) {
                    java.math.BigDecimal.valueOf(quantity).multiply(java.math.BigDecimal.valueOf(rate))
                        .divide(java.math.BigDecimal.valueOf(1000), 0, java.math.RoundingMode.HALF_UP).longValueExact()
                } else Math.multiplyExact(quantity, rate)
            }
            PriceBasis.LINE_TOTAL -> lineTotalPaise
        }

    fun confirmPrice(pricePaise: Long): BillLine = copy(
        priceBasis = PriceBasis.UNIT_RATE,
        lineTotalPaise = null,
        unitPricePaise = pricePaise,
        priceStatus = PriceStatus.CONFIRMED,
    )

    fun confirmLineTotal(totalPaise: Long): BillLine = copy(
        unitPricePaise = null,
        priceBasis = PriceBasis.LINE_TOTAL,
        lineTotalPaise = totalPaise,
        priceStatus = PriceStatus.CONFIRMED,
    )
}

data class Bill(
    val id: String = UUID.randomUUID().toString(),
    val lines: List<BillLine> = emptyList(),
    val removedLines: List<BillLine> = emptyList(),
    val discountPaise: Long = 0,
    val adjustmentPaise: Long = 0,
) {
    init {
        require((lines + removedLines).map { it.lineId }.distinct().size == lines.size + removedLines.size) {
            "Bill line IDs must be unique, including removed items"
        }
        require(discountPaise >= 0)
        require(discountPaise <= subtotalPaise) { "Discount cannot exceed currently priced subtotal" }
        require(Math.addExact(subtotalPaise - discountPaise, adjustmentPaise) >= 0) { "Adjustment cannot make total negative" }
    }

    val subtotalPaise: Long
        get() = lines.fold(0L) { total, line -> Math.addExact(total, line.amountPaise ?: 0L) }

    val hasRequiredPrices: Boolean
        get() = lines.all { it.priceStatus == PriceStatus.CONFIRMED }

    val payablePaise: Long?
        get() = if (hasRequiredPrices) (Math.addExact(subtotalPaise - discountPaise, adjustmentPaise)).also {
            require(it >= 0) { "Discount cannot exceed subtotal" }
        } else null

    fun add(line: BillLine): Bill {
        require((lines + removedLines).none { it.lineId == line.lineId }) { "Bill line already exists" }
        return copy(lines = lines + line)
    }

    fun replace(line: BillLine): Bill = copy(
        lines = lines.map { if (it.lineId == line.lineId) line else it },
    ).also { require(it.lines.any { existing -> existing.lineId == line.lineId }) }

    fun remove(lineId: String): Bill {
        val removed = lines.singleOrNull { it.lineId == lineId }
            ?: throw IllegalArgumentException("Active bill item was not found")
        return copy(lines = lines.filterNot { it.lineId == lineId }, removedLines = removedLines + removed)
    }

    fun restore(lineId: String): Bill {
        val restored = removedLines.singleOrNull { it.lineId == lineId }
            ?: throw IllegalArgumentException("Removed bill item was not found")
        return copy(lines = lines + restored, removedLines = removedLines.filterNot { it.lineId == lineId })
    }

    fun applyDiscount(amountPaise: Long): Bill {
        require(amountPaise >= 0)
        require(hasRequiredPrices) { "Prices must be confirmed before discount" }
        require(amountPaise <= subtotalPaise) { "Discount cannot exceed subtotal" }
        return copy(discountPaise = amountPaise)
    }
}

enum class PaymentMode { CASH, UPI, CREDIT, OTHER }

data class Payment(val mode: PaymentMode, val amountPaise: Long) {
    init { require(amountPaise > 0) }
}

fun validateCheckout(bill: Bill, payments: List<Payment>): Boolean {
    val payable = bill.payablePaise ?: return false
    return payments.isNotEmpty() && payments.fold(0L) { total, payment ->
        Math.addExact(total, payment.amountPaise)
    } == payable
}

data class CheckoutSummary(
    val payablePaise: Long,
    val receivedPaise: Long,
    val balanceDuePaise: Long,
    val paymentsToSave: List<Payment>,
)

fun prepareCheckout(bill: Bill, receivedPayments: List<Payment>, allowCredit: Boolean): CheckoutSummary {
    val payable = requireNotNull(bill.payablePaise) { "Every item needs a confirmed price" }
    require(receivedPayments.none { it.mode == PaymentMode.CREDIT }) { "Credit is the unpaid balance, not money received" }
    val received = receivedPayments.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
    require(received <= payable) { "Amount received exceeds the bill total" }
    val due = payable - received
    require(due == 0L || allowCredit) { "Record the remaining balance as credit or receive full payment" }
    val allPayments = receivedPayments + if (due > 0) listOf(Payment(PaymentMode.CREDIT, due)) else emptyList()
    return CheckoutSummary(payable, received, due, allPayments)
}

/** Final guard for the persistence boundary; UI checkout validation is not sufficient. */
fun requireValidCompletedCheckout(bill: Bill, payments: List<Payment>, balanceDuePaise: Long) {
    require(bill.lines.isNotEmpty()) { "A completed bill must contain at least one item" }
    val payable = requireNotNull(bill.payablePaise) { "Every item needs a confirmed price" }
    require(balanceDuePaise in 0..payable) { "Balance due must be within the payable amount" }
    val recordedTotal = payments.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
    require(recordedTotal == payable) { "Recorded payments and credit must equal the payable amount" }
    val recordedCredit = payments.filter { it.mode == PaymentMode.CREDIT }
        .fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
    require(recordedCredit == balanceDuePaise) { "Credit payments must equal the balance due" }
}
