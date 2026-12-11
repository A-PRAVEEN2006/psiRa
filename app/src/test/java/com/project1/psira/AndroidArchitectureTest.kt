package com.project1.psira

import com.project1.psira.data.AndroidErrorMapper
import com.project1.psira.error.PsiRaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidArchitectureTest {

    @Test
    fun `AndroidErrorMapper maps unknown and security exceptions to particular codes`() {
        val permErr = AndroidErrorMapper.map(SecurityException("Nearby permission missing"))
        assertEquals("PSI-P2P-001", permErr.code)

        val unknownErr = AndroidErrorMapper.map(IllegalStateException("Unexpected state"))
        assertEquals("PSI-UNKNOWN-001", unknownErr.code)
        assertTrue(unknownErr.formatForUser().contains("PSI-UNKNOWN-001"))
    }

    @Test
    fun `PsiRaError classes have unique non-empty codes`() {
        val errors = listOf(
            PsiRaError.SessionExpired(),
            PsiRaError.BiometricFailed(),
            PsiRaError.AccountRestricted(),
            PsiRaError.PeerKeyMissing(),
            PsiRaError.DecryptionFailed(),
            PsiRaError.KeystoreInvalidated(),
            PsiRaError.StegoFailed(),
            PsiRaError.NetworkOffline(),
            PsiRaError.RelayTimeout(),
            PsiRaError.ServerSyncFailed(),
            PsiRaError.P2PPermissionDenied(),
            PsiRaError.P2PTransportFailed(),
            PsiRaError.VaultAccessFailed(),
            PsiRaError.CallSetupFailed(),
            PsiRaError.BackgroundServiceRestricted(),
            PsiRaError.ValidationFailed("PIN", "Too short"),
            PsiRaError.RateLimited(),
            PsiRaError.Unknown()
        )
        val codes = errors.map { it.code }.toSet()
        assertEquals(errors.size, codes.size)
        assertTrue(codes.all { it.startsWith("PSI-") })
    }
}
