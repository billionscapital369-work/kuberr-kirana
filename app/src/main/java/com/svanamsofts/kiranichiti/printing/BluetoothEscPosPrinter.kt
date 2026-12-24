package com.svanamsofts.kiranichiti.printing

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import java.io.IOException
import java.util.UUID

/**
 * Classic Bluetooth SPP ESC/POS transport.
 * Permission checks (BLUETOOTH_CONNECT on API 31+) and device selection belong to the UI.
 * Reuses [EscPosRasterEncoder] so Bluetooth and LAN/Wi-Fi output match identically.
 */
class BluetoothEscPosPrinter(private val widthDots: Int) {
    constructor(@Suppress("UNUSED_PARAMETER") adapter: BluetoothAdapter, widthDots: Int) : this(widthDots)

    init {
        EscPosRasterEncoder.columnsForWidth(widthDots)
    }

    private var socket: BluetoothSocket? = null
    private val spp = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @Synchronized
    @Throws(IOException::class)
    fun connect(device: BluetoothDevice) {
        disconnect()
        socket = try {
            device.createRfcommSocketToServiceRecord(spp).also { it.connect() }
        } catch (error: IOException) {
            disconnect()
            throw IOException("Could not connect to Bluetooth printer. Check power, paper, pairing, and range.", error)
        }
    }

    @Synchronized
    @Throws(IOException::class)
    fun print(receipt: Receipt) {
        val active = socket?.takeIf { it.isConnected }
            ?: throw IOException("Printer is disconnected. Reconnect and retry; your bill is safely saved.")
        try {
            EscPosRasterEncoder.writeReceipt(active.outputStream, receipt, widthDots)
        } catch (error: IOException) {
            disconnect()
            throw IOException("Bluetooth print interrupted (possible disconnect or paper error). Check printer and retry; saved bill is unchanged.", error)
        }
    }

    @Synchronized
    fun disconnect() {
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        fun defaultAdapter(context: Context): BluetoothAdapter? =
            context.getSystemService(BluetoothManager::class.java)?.adapter
    }
}
