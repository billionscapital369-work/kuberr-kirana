package com.svanamsofts.kiranichiti.printing

import com.svanamsofts.kiranichiti.billing.Bill
import com.svanamsofts.kiranichiti.billing.Payment
import com.svanamsofts.kiranichiti.billing.PaymentMode
import com.svanamsofts.kiranichiti.billing.PriceStatus
import com.svanamsofts.kiranichiti.billing.PriceBasis
import com.svanamsofts.kiranichiti.billing.RateUnitBasis
import com.svanamsofts.kiranichiti.billing.MeasureUnit
import java.text.DateFormat
import java.math.BigDecimal
import java.util.Date

data class ReceiptItem(
    val name: String,
    val quantity: Long,
    val unitLabel: String,
    val unitPricePaise: Long?,
    val amountPaise: Long?,
    val priceBasis: PriceBasis = PriceBasis.UNIT_RATE,
    val rateUnitBasis: RateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT,
    val unit: MeasureUnit? = null,
)

data class Receipt(
    val shopName: String,
    val billNumber: String,
    val dateTime: String,
    val items: List<ReceiptItem>,
    val subtotalPaise: Long,
    val discountPaise: Long,
    val adjustmentPaise: Long,
    val totalPaise: Long,
    val payments: List<Payment>,
) {
    val receivedPaise: Long get() = payments.filter { it.mode != PaymentMode.CREDIT }.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
    val balanceDuePaise: Long get() = payments.filter { it.mode == PaymentMode.CREDIT }.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
}

fun Bill.toReceipt(
    billNumber: String,
    payments: List<Payment>,
    timestamp: Long? = null,
    shopName: String = "KUBERR KIRANA",
): Receipt {
    require(lines.isNotEmpty()) { "Add an item before creating the receipt." }
    val totalPaise = requireReceiptTotalPaise()
    return Receipt(
        shopName = shopName,
        billNumber = billNumber,
        dateTime = timestamp?.let(::receiptTime) ?: currentReceiptTime(),
        items = lines.map { ReceiptItem(it.name, it.quantity, it.unit.label, it.unitPricePaise, it.amountPaise, it.priceBasis, it.rateUnitBasis, it.unit) },
        subtotalPaise = subtotalPaise,
        discountPaise = discountPaise,
        adjustmentPaise = adjustmentPaise,
        totalPaise = totalPaise,
        payments = payments,
    ).also { receipt ->
        val recordedPayments = receipt.payments.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
        require(recordedPayments == totalPaise) { "Receipt payments and balance must match its total." }
    }
}

fun Bill.toUnpaidDraftReceipt(
    billNumber: String,
    shopName: String = "KUBERR KIRANA",
    timestamp: Long? = null,
): Receipt {
    val totalPaise = requireReceiptTotalPaise()
    val unpaidBalance = if (totalPaise > 0) listOf(Payment(PaymentMode.CREDIT, totalPaise)) else emptyList()
    return toReceipt(billNumber = billNumber, payments = unpaidBalance, timestamp = timestamp, shopName = shopName)
}

private fun Bill.requireReceiptTotalPaise(): Long = payablePaise ?: run {
    val item = lines.firstOrNull {
        it.priceStatus == PriceStatus.PRICE_REQUIRED || when (it.priceBasis) {
            PriceBasis.UNIT_RATE -> it.unitPricePaise == null
            PriceBasis.LINE_TOTAL -> it.lineTotalPaise == null
        }
    }
    throw IllegalArgumentException(
        item?.let { "Confirm a seller price for ${it.name} before sharing the receipt." }
            ?: "Confirm seller prices for all items before sharing the receipt.",
    )
}

fun Receipt.toText(columns: Int): String {
    require(columns in 24..64)
    require(items.isNotEmpty()) { "Add an item before creating the receipt." }
    require(discountPaise >= 0 && discountPaise <= subtotalPaise) { "Receipt discount is invalid." }
    val itemSubtotal = items.fold(0L) { subtotal, item ->
        val lineAmount = item.amountPaise
            ?: throw IllegalArgumentException("Confirm a seller price for ${item.name} before creating the receipt.")
        require(item.quantity > 0 && lineAmount >= 0) { "Receipt price is invalid for ${item.name}." }
        when (item.priceBasis) {
            PriceBasis.UNIT_RATE -> {
                val unitPrice = item.unitPricePaise
                    ?: throw IllegalArgumentException("Confirm a seller price for ${item.name} before creating the receipt.")
                require(unitPrice >= 0) { "Receipt unit rate is invalid for ${item.name}." }
                require(item.rateUnitBasis != RateUnitBasis.PER_KILOGRAM || item.unit == MeasureUnit.GRAM) {
                    "Kilogram rate basis is only valid for gram quantities."
                }
                require(item.rateUnitBasis != RateUnitBasis.PER_LITRE || item.unit == MeasureUnit.MILLILITRE) {
                    "Litre rate basis is only valid for millilitre quantities."
                }
                val scaledRate = (item.unit == MeasureUnit.GRAM && item.rateUnitBasis == RateUnitBasis.PER_KILOGRAM) ||
                    (item.unit == MeasureUnit.MILLILITRE && item.rateUnitBasis == RateUnitBasis.PER_LITRE)
                val expected = if (scaledRate)
                    BigDecimal.valueOf(item.quantity).multiply(BigDecimal.valueOf(unitPrice))
                        .divide(BigDecimal.valueOf(1000), 0, java.math.RoundingMode.HALF_UP).longValueExact()
                else Math.multiplyExact(item.quantity, unitPrice)
                require(lineAmount == expected) { "Receipt line amount is invalid for ${item.name}." }
            }
            PriceBasis.LINE_TOTAL -> require(item.unitPricePaise == null) { "A line total cannot also include a unit rate." }
        }
        Math.addExact(subtotal, lineAmount)
    }
    require(itemSubtotal == subtotalPaise) { "Receipt subtotal does not match its item prices." }
    val calculatedTotal = Math.addExact(Math.subtractExact(subtotalPaise, discountPaise), adjustmentPaise)
    require(calculatedTotal >= 0 && calculatedTotal == totalPaise) { "Receipt total does not match its bill amounts." }
    val recordedPayments = payments.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
    require(recordedPayments == totalPaise) { "Receipt payments and balance must match its total." }
    val content = mutableListOf<String>()
    content += "KUBERR KIRANA"
    if (shopName.isNotBlank() && shopName != "KUBERR KIRANA") content += shopName
    content += "Bill: $billNumber"
    content += dateTime
    content += "-".repeat(columns)
    items.forEach { item ->
        content += wrap(item.name, columns)
        val amount = item.amountPaise?.formatRupees() ?: "PRICE REQUIRED"
        val priceLabel = when (item.priceBasis) {
            PriceBasis.UNIT_RATE -> "@ ${item.unitPricePaise?.formatRupees() ?: "--"}${when (item.rateUnitBasis) { RateUnitBasis.PER_KILOGRAM -> "/kg"; RateUnitBasis.PER_LITRE -> "/L"; else -> "/${item.unitLabel}" }}"
            PriceBasis.LINE_TOTAL -> "line total"
        }
        content += wrap("${item.quantity} ${item.unitLabel}  $priceLabel  $amount", columns)
    }
    content += "-".repeat(columns)
    content += "Subtotal: ${subtotalPaise.formatRupees()}"
    content += "Discount: -${discountPaise.formatRupees()}"
    if (adjustmentPaise != 0L) content += "Adjustment: ${adjustmentPaise.formatRupees()}"
    content += "TOTAL: ${totalPaise.formatRupees()}"
    content += "Payment details"
    payments.forEach { content += "${it.mode.name}: ${it.amountPaise.formatRupees()}" }
    content += "Amount received: ${receivedPaise.formatRupees()}"
    content += "Balance due: ${balanceDuePaise.formatRupees()}"
    content += "Thank you!"
    content += "Developer: www.svanamsofts.com | Vijayapur | 6360953674"
    return content.flatMap { wrap(it, columns) }.joinToString("\n") + "\n"
}

private fun wrap(text: String, columns: Int): List<String> {
    if (text.isEmpty()) return listOf("")
    val result = mutableListOf<String>()
    var line = StringBuilder()
    text.split(Regex("\\s+")).forEach { word ->
        if (word.length > columns) {
            if (line.isNotEmpty()) { result += line.toString(); line = StringBuilder() }
            word.chunked(columns).forEachIndexed { i, part ->
                if (i < word.length / columns) result += part else line.append(part)
            }
        } else if (line.isEmpty()) line.append(word)
        else if (line.length + 1 + word.length <= columns) line.append(' ').append(word)
        else { result += line.toString(); line = StringBuilder(word) }
    }
    if (line.isNotEmpty()) result += line.toString()
    return result
}

fun Long.formatRupees(): String = "₹" + BigDecimal.valueOf(this, 2).setScale(2).toPlainString()

fun currentReceiptTime(): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
fun receiptTime(timestamp: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
