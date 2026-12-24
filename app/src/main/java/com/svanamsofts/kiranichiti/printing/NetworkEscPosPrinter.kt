package com.svanamsofts.kiranichiti.printing

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

data class NetworkPrinterConfig(
    val host: String = "",
    val port: Int = DEFAULT_PORT,
    val widthDots: Int = EscPosRasterEncoder.WIDTH_58MM_DOTS,
    val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    val readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
) {
    fun validate(): Result<NetworkPrinterConfig> = runCatching {
        val cleanHost = host.trim()
        require(cleanHost.isNotEmpty()) { "Enter the printer IP address or LAN hostname." }
        require(!cleanHost.contains(" ") && !cleanHost.contains("/")) {
            "Enter only the IP or hostname (no http:// or spaces)."
        }
        require(port in 1..65535) { "Printer port must be between 1 and 65535 (standard raw ESC/POS is 9100)." }
        EscPosRasterEncoder.columnsForWidth(widthDots)
        require(connectTimeoutMs in 500..30_000) { "Connect timeout must be between 500 ms and 30000 ms." }
        require(readTimeoutMs in 500..60_000) { "Read timeout must be between 500 ms and 60000 ms." }
        copy(host = cleanHost)
    }

    companion object {
        const val DEFAULT_PORT = 9100
        const val DEFAULT_CONNECT_TIMEOUT_MS = 4_000
        const val DEFAULT_READ_TIMEOUT_MS = 8_000
    }
}

/**
 * Optional LAN/Wi-Fi raw TCP/IP ESC/POS printer module (JetDirect-style port 9100).
 *
 * Supported protocol: Raw TCP ESC/POS raster stream (GS v 0).
 * NOT universal: does NOT support IPP, AirPrint, Mopria, or proprietary cloud/Wi-Fi Direct apps.
 * Requires local LAN/Wi-Fi only — zero internet or cloud service dependency.
 * Keeps Bluetooth printing completely separate.
 */
class NetworkEscPosPrinter(
    private val config: NetworkPrinterConfig,
) {
    init {
        config.validate().getOrThrow()
    }

    suspend fun print(receipt: Receipt): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val valid = config.validate().getOrThrow()
            var socket: Socket? = null
            try {
                socket = Socket().apply {
                    soTimeout = valid.readTimeoutMs
                    connect(InetSocketAddress(valid.host, valid.port), valid.connectTimeoutMs)
                }
                EscPosRasterEncoder.writeReceipt(socket.getOutputStream(), receipt, valid.widthDots)
            } catch (e: IOException) {
                throw IOException(
                    "Wi-Fi print failed for ${valid.host}:${valid.port} (${e.message ?: "connection error"}). " +
                        "Check same Wi-Fi/LAN, printer power, paper, and port 9100. Your bill is safely saved.",
                    e,
                )
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "kuberr_kirana_network_printer"
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_WIDTH_DOTS = "width_dots"

        fun loadConfig(context: Context): NetworkPrinterConfig {
            val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return NetworkPrinterConfig(
                host = prefs.getString(KEY_HOST, "") ?: "",
                port = prefs.getInt(KEY_PORT, NetworkPrinterConfig.DEFAULT_PORT),
                widthDots = prefs.getInt(KEY_WIDTH_DOTS, EscPosRasterEncoder.WIDTH_58MM_DOTS),
            )
        }

        fun saveConfig(context: Context, config: NetworkPrinterConfig) {
            val valid = config.validate().getOrThrow()
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_HOST, valid.host)
                .putInt(KEY_PORT, valid.port)
                .putInt(KEY_WIDTH_DOTS, valid.widthDots)
                .apply()
        }
    }
}
