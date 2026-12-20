package com.svanamsofts.kiranichiti.printing

import com.svanamsofts.kiranichiti.billing.Payment
import com.svanamsofts.kiranichiti.billing.PaymentMode
import java.text.DateFormat
import java.math.BigDecimal
import java.util.Date

data class ReceiptItem(
    val name: String,
    val quantity: Long,
    val unitLabel: String,
    val unitPricePaise: Long?,
    val amountPaise: Long?,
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

fun Receipt.toText(columns: Int): String {
    require(columns in 24..64)
    val content = mutableListOf<String>()
    content += "KUBERR KIRANA"
    if (shopName.isNotBlank() && shopName != "KUBERR KIRANA") content += shopName
    content += "Bill: $billNumber"
    content += dateTime
    content += "-".repeat(columns)
    items.forEach { item ->
        content += wrap(item.name, columns)
        val amount = item.amountPaise?.formatRupees() ?: "PRICE REQUIRED"
        content += wrap("${item.quantity} ${item.unitLabel}  @ ${item.unitPricePaise?.formatRupees() ?: "--"}  $amount", columns)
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
