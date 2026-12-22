package com.svanamsofts.kiranichiti.licensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class OfflineLicenseVerifierTest {
    private val keyPair: KeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val publicKey = Base64.getEncoder().encodeToString(keyPair.public.encoded.takeLast(32).toByteArray())
    private val installationId = "12345678-1234-1234-1234-123456789012"
    private val issuedAt = 1_800_000_000_000L

    @Test fun acceptsValidThirtyDayLicenceForMatchingInstallation() {
        val result = OfflineLicenseVerifier.verify(signedToken(LicenseTerm.DAYS_30), publicKey, installationId, issuedAt + 1_000L)
        assertTrue(result is LicenseVerification.Valid)
        assertEquals(LicenseTerm.DAYS_30, (result as LicenseVerification.Valid).license.term)
    }

    @Test fun rejectsLicenceBoundToAnotherInstallation() {
        val result = OfflineLicenseVerifier.verify(signedToken(LicenseTerm.DAYS_30), publicKey, "87654321-1234-1234-1234-123456789012", issuedAt)
        assertEquals(LicenseRejection.WRONG_INSTALLATION, (result as LicenseVerification.Rejected).reason)
    }

    @Test fun rejectsTamperedPayload() {
        val token = signedToken(LicenseTerm.DAYS_30)
        val tampered = "KKL1.${base64Url(payload(LicenseTerm.DAYS_90))}.${token.substringAfterLast('.')}"
        val result = OfflineLicenseVerifier.verify(tampered, publicKey, installationId, issuedAt)
        assertEquals(LicenseRejection.INVALID_SIGNATURE, (result as LicenseVerification.Rejected).reason)
    }

    @Test fun rejectsExpiredLicenceAtExpiryBoundary() {
        val expiry = issuedAt + requireNotNull(LicenseTerm.TRIAL_7_DAYS.durationMillis)
        val result = OfflineLicenseVerifier.verify(signedToken(LicenseTerm.TRIAL_7_DAYS), publicKey, installationId, expiry)
        assertEquals(LicenseRejection.EXPIRED, (result as LicenseVerification.Rejected).reason)
    }

    @Test fun acceptsLifetimeLicenceWithoutExpiry() {
        val result = OfflineLicenseVerifier.verify(signedToken(LicenseTerm.LIFETIME), publicKey, installationId, issuedAt)
        assertTrue(result is LicenseVerification.Valid)
    }

    @Test fun rejectsIncorrectTermDurationEvenWhenSigned() {
        val token = signPayload(payload(LicenseTerm.DAYS_30, expiryOverride = issuedAt + 1L))
        val result = OfflineLicenseVerifier.verify(token, publicKey, installationId, issuedAt)
        assertEquals(LicenseRejection.INVALID_TERM, (result as LicenseVerification.Rejected).reason)
    }

    @Test fun rejectsSignatureFromDifferentPublicKey() {
        val otherPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val otherPublicKey = Base64.getEncoder().encodeToString(otherPair.public.encoded.takeLast(32).toByteArray())
        val result = OfflineLicenseVerifier.verify(signedToken(LicenseTerm.DAYS_30), otherPublicKey, installationId, issuedAt)
        assertEquals(LicenseRejection.INVALID_SIGNATURE, (result as LicenseVerification.Rejected).reason)
    }

    @Test fun detectsClockRollbackBeyondTolerance() {
        assertTrue(
            !LicenseClockGuard.isClockAcceptable(
                issuedAt - LicenseClockGuard.DEFAULT_TOLERANCE_MILLIS - 1L,
                issuedAt
            )
        )
        assertTrue(LicenseClockGuard.isClockAcceptable(issuedAt - 60_000L, issuedAt, toleranceMillis = 60_000L))
        assertEquals(issuedAt, LicenseClockGuard.nextLastSeen(issuedAt - 1L, issuedAt))
    }

    private fun signedToken(term: LicenseTerm): String = signPayload(payload(term))

    private fun payload(term: LicenseTerm, expiryOverride: Long? = null): ByteArray {
        val expiry = expiryOverride ?: term.durationMillis?.let { issuedAt + it } ?: 0L
        return listOf(
            "KUBERR-KIRANA-LICENSE",
            "version=1",
            "licenseId=abcd1234-1234-1234-1234-123456789012",
            "installationId=$installationId",
            "term=${term.wireValue}",
            "issuedAtEpochMillis=$issuedAt",
            "expiresAtEpochMillis=$expiry",
        ).joinToString("\n").toByteArray(StandardCharsets.UTF_8)
    }

    private fun signPayload(payload: ByteArray): String {
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(keyPair.private)
        signer.update(payload)
        return "KKL1.${base64Url(payload)}.${base64Url(signer.sign())}"
    }

    private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
