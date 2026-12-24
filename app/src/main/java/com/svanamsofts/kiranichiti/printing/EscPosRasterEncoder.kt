package com.svanamsofts.kiranichiti.printing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.icu.text.BreakIterator
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Shared ESC/POS Unicode raster encoder used identically by Bluetooth and LAN/Wi-Fi printers.
 * Supports 384 dots (58 mm, 32 columns) and 576 dots (80 mm, 48 columns).
 */
object EscPosRasterEncoder {
    const val WIDTH_58MM_DOTS = 384
    const val WIDTH_80MM_DOTS = 576

    fun columnsForWidth(widthDots: Int): Int {
        require(widthDots == WIDTH_58MM_DOTS || widthDots == WIDTH_80MM_DOTS) {
            "Use 384 dots for 58 mm or 576 dots for 80 mm"
        }
        return if (widthDots == WIDTH_58MM_DOTS) 32 else 48
    }

    fun writeReceipt(output: OutputStream, receipt: Receipt, widthDots: Int) {
        val columns = columnsForWidth(widthDots)
        val lines = receipt.toText(columns).lineSequence().toList()
        // ESC @ (initialize printer)
        output.write(byteArrayOf(0x1b, 0x40))
        lines.chunked(180).forEach { chunk ->
            val bitmap = rasterize(chunk, widthDots)
            try {
                output.write(rasterCommand(bitmap))
            } finally {
                bitmap.recycle()
            }
        }
        // ESC d 4 (feed 4 lines past tear bar)
        output.write(byteArrayOf(0x1b, 0x64, 0x04))
        output.flush()
    }

    private fun rasterize(lines: List<String>, widthDots: Int): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 24f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val fittedLines = lines.flatMap { wrapToPrinterWidth(it, paint, widthDots - 4) }
        val height = (fittedLines.size * 32 + 12).coerceAtLeast(32)
        return Bitmap.createBitmap(widthDots, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).apply {
                drawColor(Color.WHITE)
                fittedLines.forEachIndexed { index, line ->
                    drawText(line, 2f, index * 32f + 25f, paint)
                }
            }
        }
    }

    private fun wrapToPrinterWidth(text: String, paint: Paint, maxWidth: Int): List<String> {
        if (text.isEmpty()) return listOf("")
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        val output = mutableListOf<String>()
        var line = StringBuilder()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val cluster = text.substring(start, end)
            val candidate = line.toString() + cluster
            if (line.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                output += line.toString()
                line = StringBuilder(cluster)
            } else {
                line.append(cluster)
            }
            start = end
            end = iterator.next()
        }
        if (line.isNotEmpty()) output += line.toString()
        return output.ifEmpty { listOf("") }
    }

    /** Encodes a grayscale/monochrome bitmap as ESC/POS GS v 0 raster bytes. */
    fun rasterCommand(bitmap: Bitmap): ByteArray {
        val bytesPerRow = (bitmap.width + 7) / 8
        val xL = bytesPerRow and 0xff
        val xH = (bytesPerRow shr 8) and 0xff
        val yL = bitmap.height and 0xff
        val yH = (bitmap.height shr 8) and 0xff
        val output = ByteArrayOutputStream(8 + bytesPerRow * bitmap.height)
        output.write(byteArrayOf(0x1d, 0x76, 0x30, 0, xL.toByte(), xH.toByte(), yL.toByte(), yH.toByte()))
        for (y in 0 until bitmap.height) {
            for (byteX in 0 until bytesPerRow) {
                var value = 0
                for (bit in 0..7) {
                    val x = byteX * 8 + bit
                    if (x < bitmap.width && Color.red(bitmap.getPixel(x, y)) < 128) {
                        value = value or (1 shl (7 - bit))
                    }
                }
                output.write(value)
            }
        }
        return output.toByteArray()
    }
}
