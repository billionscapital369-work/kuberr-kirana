package com.svanamsofts.kiranichiti.printing

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object ReceiptPdf {
    fun create(context: Context, receipt: Receipt): File {
        val lines = receipt.toText(32).lineSequence().toList()
        val width = 576
        val rowHeight = 24
        val document = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL) }
            lines.chunked(60).forEachIndexed { pageIndex, pageLines ->
                val height = (80 + rowHeight * pageLines.size).coerceAtLeast(320)
                val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, pageIndex + 1).create())
                pageLines.forEachIndexed { index, line -> page.canvas.drawText(line, 20f, 36f + rowHeight * index, paint) }
                document.finishPage(page)
            }
            val directory = File(context.cacheDir, "receipts").apply { mkdirs() }
            val target = File(directory, "${receipt.billNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")}.pdf")
            FileOutputStream(target).use(document::writeTo)
            return target
        } finally {
            document.close()
        }
    }

    fun shareUri(context: Context, file: File) = FileProvider.getUriForFile(
        context,
        "${context.packageName}.files",
        file,
    )
}
