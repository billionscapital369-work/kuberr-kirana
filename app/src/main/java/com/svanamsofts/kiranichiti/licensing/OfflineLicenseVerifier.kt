package com.svanamsofts.kiranichiti.licensing

import org.bouncycastle.math.ec.rfc8032.Ed25519
import java.nio.charset.StandardCharsets
import java.util.Base64

private const val LICENSE_DAY_MILLIS = 24L * 60L * 60L * 1000L

enum class LicenseTerm(val wireValue: String, val durationMillis: Long?) {
    TRIAL_7_DAYS("TRIAL_7_DAYS", 7L * LICENSE_DAY_MILLIS),
    DAYS_30("DAYS_30", 30L * LICENSE_DAY_MILLIS),
    DAYS_90("DAYS_90", 90L * LICENSE_DAY_MILLIS),
    DAYS_180("DAYS_180", 180L * LICENSE_DAY_MILLIS),
    DAYS_365("DAYS_365", 365L * LICENSE_DAY_MILLIS),
    LIFETIME("LIFETIME", null);

    companion object {
        fun fromWireValue(value: String): LicenseTerm? = entries.firstOrNull { it.wireValue == value }
    }
}

data class OfflineLicense(
    val licenseId: String,
    val installationId: String,
    val term: LicenseTerm,
    val issuedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
)

enum class LicenseRejection {
    MALFORMED_KEY, INVALID_PUBLIC_KEY, INVALID_SIGNATURE, WRONG_INSTALLATION,
    NOT_YET_VALID, EXPIRED, INVALID_TERM,
}

sealed interface LicenseVerification {
    data class Valid(val license: OfflineLicense) : LicenseVerification
    data class Rejected(val reason: LicenseRejection) : LicenseVerification
}

/** Offline verifier for KKL1.<base64url(payload)>.<base64url(Ed25519 signature)>. */
object OfflineLicenseVerifier {
    private const val TOKEN_PREFIX = "KKL1"
    private const val MAX_TOKEN_LENGTH = 4096
    private const val CLOCK_FUTURE_TOLERANCE_MILLIS = 5L * 60L * 1000L
    private val identifierPattern = Regex("[A-Za-z0-9-]{8,64}")

    fun verify(
        token: String,
        publicKeyBase64: String,
        expectedInstallationId: String,
        nowEpochMillis: Long,
    ): LicenseVerification {
        if (token.length > MAX_TOKEN_LENGTH || expectedInstallationId.isBlank() || nowEpochMillis < 0L) {
            return LicenseVerification.Rejected(LicenseRejection.MALFORMED_KEY)
        }
        val parts = token.trim().split('.')
        if (parts.size != 3 || parts[0] != TOKEN_PREFIX || parts.any { it.isEmpty() }) {
            return LicenseVerification.Rejected(LicenseRejection.MALFORMED_KEY)
        }
        val publicKey = try {
            Base64.getDecoder().decode(publicKeyBase64.trim())
        } catch (_: IllegalArgumentException) {
            return LicenseVerification.Rejected(LicenseRejection.INVALID_PUBLIC_KEY)
        }
        if (publicKey.size != Ed25519.PUBLIC_KEY_SIZE) {
            return LicenseVerification.Rejected(LicenseRejection.INVALID_PUBLIC_KEY)
        }
        val payloadBytes: ByteArray
        val signature: ByteArray
        try {
            payloadBytes = Base64.getUrlDecoder().decode(parts[1])
            signature = Base64.getUrlDecoder().decode(parts[2])
        } catch (_: IllegalArgumentException) {
            return LicenseVerification.Rejected(LicenseRejection.MALFORMED_KEY)
        }
        if (payloadBytes.isEmpty() || signature.size != Ed25519.SIGNATURE_SIZE) {
            return LicenseVerification.Rejected(LicenseRejection.MALFORMED_KEY)
        }
        val signatureValid = try {
            Ed25519.verify(signature, 0, publicKey, 0, payloadBytes, 0, payloadBytes.size)
        } catch (_: RuntimeException) {
            false
        }
        if (!signatureValid) return LicenseVerification.Rejected(LicenseRejection.INVALID_SIGNATURE)

        val license = parsePayload(payloadBytes)
            ?: return LicenseVerification.Rejected(LicenseRejection.MALFORMED_KEY)
        if (license.installationId != expectedInstallationId) {
            return LicenseVerification.Rejected(LicenseRejection.WRONG_INSTALLATION)
        }
        if (license.issuedAtEpochMillis > nowEpochMillis + CLOCK_FUTURE_TOLERANCE_MILLIS) {
            return LicenseVerification.Rejected(LicenseRejection.NOT_YET_VALID)
        }
        val expectedExpiry = license.term.durationMillis?.let {
            try {
                Math.addExact(license.issuedAtEpochMillis, it)
            } catch (_: ArithmeticException) {
                return LicenseVerification.Rejected(LicenseRejection.INVALID_TERM)
            }
        } ?: 0L
        if (license.expiresAtEpochMillis != expectedExpiry) {
            return LicenseVerification.Rejected(LicenseRejection.INVALID_TERM)
        }
        if (expectedExpiry != 0L && nowEpochMillis >= expectedExpiry) {
            return LicenseVerification.Rejected(LicenseRejection.EXPIRED)
        }
        return LicenseVerification.Valid(license)
    }

    private fun parsePayload(bytes: ByteArray): OfflineLicense? {
        val text = try {
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            return null
        }
        if (!text.all { it.code in 0x20..0x7E || it == '\n' }) return null
        val lines = text.split('\n')
        if (lines.size != 7 || lines[0] != "KUBERR-KIRANA-LICENSE" || lines[1] != "version=1") return null
        val values = linkedMapOf<String, String>()
        for (line in lines.drop(2)) {
            val separator = line.indexOf('=')
            if (separator <= 0) return null
            val key = line.substring(0, separator)
            if (values.put(key, line.substring(separator + 1)) != null) return null
        }
        if (values.keys != linkedSetOf("licenseId", "installationId", "term", "issuedAtEpochMillis", "expiresAtEpochMillis")) return null
        val licenseId = values["licenseId"] ?: return null
        val installationId = values["installationId"] ?: return null
        if (!identifierPattern.matches(licenseId) || !identifierPattern.matches(installationId)) return null
        val term = LicenseTerm.fromWireValue(values["term"] ?: return null) ?: return null
        val issuedAt = values["issuedAtEpochMillis"]?.toLongOrNull()?.takeIf { it > 0L } ?: return null
        val expiresAt = values["expiresAtEpochMillis"]?.toLongOrNull()?.takeIf { it >= 0L } ?: return null
        return OfflineLicense(licenseId, installationId, term, issuedAt, expiresAt)
    }
}

/** Best-effort detection of obvious wall-clock rollback using a persisted last-seen time. */
object LicenseClockGuard {
    const val DEFAULT_TOLERANCE_MILLIS = 5L * 60L * 1000L

    fun isClockAcceptable(
        nowEpochMillis: Long,
        lastSeenEpochMillis: Long,
        toleranceMillis: Long = DEFAULT_TOLERANCE_MILLIS,
    ): Boolean {
        if (nowEpochMillis < 0L || lastSeenEpochMillis < 0L || toleranceMillis < 0L) return false
        return nowEpochMillis >= lastSeenEpochMillis - toleranceMillis
    }

    fun nextLastSeen(nowEpochMillis: Long, lastSeenEpochMillis: Long): Long =
        maxOf(nowEpochMillis, lastSeenEpochMillis)
}
