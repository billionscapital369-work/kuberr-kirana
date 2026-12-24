package com.svanamsofts.kiranichiti.speech

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/** Extracts only the pinned Shruti artifact bundled in the APK; no runtime network access. */
object ShrutiModelStore {
    const val MODEL_FILE_NAME = "shruti-kannada.cact"
    const val MODEL_ASSET_PATH = "models/shruti-kannada.cact"
    const val MODEL_HF_REVISION = "be571b8edb6f565934c83277b4ee2c5d491a8f75"
    const val MODEL_EXPECTED_SHA256 = "492cdfdea934061edfefd14f2bd1e0255468adc8d0f0e3e9c2847cee69d5d5d8"
    const val MODEL_EXPECTED_BYTES = 29_742_447L
    const val NEEDLE_HF_REVISION = "80896a6582ec288abc3f39d0026e931975926c60"
    const val NEEDLE_LIB_SHA256 = "4522a16eebaaf569ebacd0ac682712a8d91acc88a2a50a44fd65f332c8ebfdbb"
    const val NEEDLE_HEADER_SHA256 = "914bbd00423939b02fc349f91cdb7c12531b3f5bb7105b743e0e93c7e409d7b1"

    private val magic = byteArrayOf(0x84.toByte(), 0x2a, 0xe1.toByte(), 0x05)

    fun modelsDir(context: Context): File = File(context.filesDir, "models").apply { mkdirs() }
    fun modelFile(context: Context): File = File(modelsDir(context), MODEL_FILE_NAME)
    fun hasVerifiedLocalModel(context: Context): Boolean = isVerified(modelFile(context))

    /** Returns a verified app-private file, extracting the bundled asset atomically if needed. */
    fun resolveInstalledModelFile(context: Context): File? {
        val target = modelFile(context)
        if (isVerified(target)) return target
        val temporary = File(target.parentFile, "$MODEL_FILE_NAME.installing")
        temporary.delete()
        return try {
            context.assets.open(MODEL_ASSET_PATH).use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output) }
            }
            check(isVerified(temporary)) { "Bundled Shruti model failed its pinned size/SHA-256 verification." }
            if (target.exists()) check(target.delete()) { "Could not replace an invalid local Shruti model." }
            if (!temporary.renameTo(target)) {
                temporary.copyTo(target, overwrite = true)
                temporary.delete()
            }
            target.takeIf(::isVerified)
        } catch (_: Exception) {
            temporary.delete()
            null
        }
    }

    private fun isVerified(file: File): Boolean {
        if (!file.isFile || file.length() != MODEL_EXPECTED_BYTES) return false
        val header = ByteArray(4)
        FileInputStream(file).use { if (it.read(header) != 4) return false }
        if (!header.contentEquals(magic)) return false
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == MODEL_EXPECTED_SHA256
    }
}
