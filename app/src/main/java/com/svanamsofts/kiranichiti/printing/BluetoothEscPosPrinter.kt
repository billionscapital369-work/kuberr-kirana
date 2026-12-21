package com.svanamsofts.kiranichiti.printing

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import java.io.IOException
import java.util.UUID
import java.util.Locale

/** Classic Bluetooth ESC/POS transport. Permission checks and device choice belong to the UI. */
class BluetoothEscPosPrinter(private val adapter: BluetoothAdapter, private val widthDots: Int) {
    init { require(widthDots == 384 || widthDots == 576) { "Use 384 dots for 58 mm or 576 dots for 80 mm" } }

    private var socket: android.bluetooth.BluetoothSocket? = null
    private val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @Synchronized
    @Throws(IOException::class)
    fun connect(device: BluetoothDevice) {
        disconnect()
        socket = device.createRfcommSocketToServiceRecord(spp).also { it.connect() }
    }

    @Synchronized
    @Throws(IOException::class)
    fun print(receipt: Receipt) {
        val active = socket?.takeIf { it.isConnected } ?: throw IOException("Printer is disconnected. Reconnect and retry.")
        val lines = receipt.toText(if (widthDots == 384) 32 else 48).lineSequence().toList()
        try {
            active.outputStream.write(byteArrayOf(0x1b, 0x40))
            lines.chunked(180).forEach { chunk ->
                val bitmap = rasterize(chunk)
                try { active.outputStream.write(rasterCommand(bitmap)) } finally { bitmap.recycle() }
            }
            active.outputStream.write(byteArrayOf(0x1b, 0x64, 0x04))
            active.outputStream.flush()
        } catch (error: IOException) {
            disconnect()
            throw IOException("Printing failed; reconnect the printer and retry the saved bill.", error)
        }
    }

    @Synchronized fun disconnect() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun rasterize(lines: List<String>): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; textSize = 24f; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
        val fittedLines = lines.flatMap { wrapToPrinterWidth(it, paint, widthDots - 4) }
        val height = (fittedLines.size * 32 + 12).coerceAtLeast(32)
        return Bitmap.createBitmap(widthDots, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).apply {
                drawColor(android.graphics.Color.WHITE)
                fittedLines.forEachIndexed { index, line -> drawText(line, 2f, index * 32f + 25f, paint) }
            }
        }
    }

    private fun wrapToPrinterWidth(text: String, paint: Paint, maxWidth: Int): List<String> {
        if (text.isEmpty()) return listOf("")
        val iterator = android.icu.text.BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        val output = mutableListOf<String>()
        var line = StringBuilder()
        var start = iterator.first()
        var end = iterator.next()
        while (end != android.icu.text.BreakIterator.DONE) {
            val cluster = text.substring(start, end)
            val candidate = line.toString() + cluster
            if (line.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                output += line.toString()
                line = StringBuilder(cluster)
            } else line.append(cluster)
            start = end
            end = iterator.next()
        }
        if (line.isNotEmpty()) output += line.toString()
        return output.ifEmpty { listOf("") }
    }

    private fun rasterCommand(bitmap: Bitmap): ByteArray {
        val bytesPerRow = (bitmap.width + 7) / 8
        val xL = bytesPerRow and 0xff
        val xH = (bytesPerRow shr 8) and 0xff
        val yL = bitmap.height and 0xff
        val yH = (bitmap.height shr 8) and 0xff
        val output = java.io.ByteArrayOutputStream(8 + bytesPerRow * bitmap.height)
        output.write(byteArrayOf(0x1d, 0x76, 0x30, 0, xL.toByte(), xH.toByte(), yL.toByte(), yH.toByte()))
        for (y in 0 until bitmap.height) for (byteX in 0 until bytesPerRow) {
            var value = 0
            for (bit in 0..7) {
                val x = byteX * 8 + bit
                if (x < bitmap.width && android.graphics.Color.red(bitmap.getPixel(x, y)) < 128) value = value or (1 shl (7 - bit))
            }
            output.write(value)
        }
        return output.toByteArray()
    }
}
