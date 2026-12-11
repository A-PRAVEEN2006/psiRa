package com.project1.psira

import com.project1.psira.converter.PsiRaConverter
import com.project1.psira.crypto.PsiraCipher
import com.project1.psira.error.ErrorMapper
import com.project1.psira.error.PsiRaError
import com.project1.psira.error.PsiRaLogger
import com.project1.psira.error.PsiRaResult
import com.project1.psira.state.SyncStatus
import com.project1.psira.state.UiState
import com.project1.psira.stealth.StealthUnlockEvaluator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedCoreTest {

    @Test
    fun `PsiraCipher alien round-trip preserves base64`() {
        val sample = "SGVsbG8sIFBzaVJhIQ=="
        val alien = PsiraCipher.toAlien(sample)
        assertFalse(alien.contains('S'))
        assertEquals(sample, PsiraCipher.toBase64(alien))
    }

    @Test
    fun `PsiraCipher padPayload and unpadPayload round-trip`() {
        val alien = PsiraCipher.toAlien("QUJDREVGRw==")
        val padded = PsiraCipher.padPayload(alien, targetSize = 128)
        assertEquals(128, padded.length)
        assertEquals(alien, PsiraCipher.unpadPayload(padded))
    }

    @Test
    fun `PsiRaConverter encodes and decodes current era`() {
        val plain = "hello psira 2026"
        val encoded = PsiRaConverter.encode(plain)
        assertEquals(plain, PsiRaConverter.decode(encoded))
        assertEquals(plain, PsiRaConverter.decodeAny(encoded))
    }

    @Test
    fun `PsiRaConverter decodeAny decodes legacy Runic and APL eras`() {
        val runicSample = "ᚹᚱᛄᛄᛉ" // hello in legacyMapRunic
        assertEquals("hello", PsiRaConverter.decodeAny(runicSample))

        val aplSample = "⍰⍳⍩⍲⍙" // psira in legacyMapAPL
        assertEquals("psira", PsiRaConverter.decodeAny(aplSample))
    }

    @Test
    fun `PsiRaResult catching maps exceptions to typed PsiRaError`() {
        val result = PsiRaResult.catching(
            mapper = { PsiRaError.DecryptionFailed(it.message) }
        ) {
            throw IllegalStateException("bad tag")
        }
        assertTrue(result.isFailure)
        val err = result.errorOrNull()!!
        assertEquals("PSI-CRYPTO-002", err.code)
        assertTrue(err.formatForUser().contains("PSI-CRYPTO-002"))
    }

    @Test
    fun `PsiRaLogger redacts sensitive keys and tokens`() {
        val redacted = PsiRaLogger.redact("Auth failed token=abc123xyz secret:myPass99")
        assertFalse(redacted.contains("abc123xyz"))
        assertFalse(redacted.contains("myPass99"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun `ErrorMapper maps network and timeout exceptions to particular codes`() {
        val offline = ErrorMapper.map(RuntimeException("network unreachable"))
        assertEquals("PSI-NET-001", offline.code)

        val timeout = ErrorMapper.map(RuntimeException("Relay timed out"))
        assertEquals("PSI-NET-002", timeout.code)

        val decrypt = ErrorMapper.map(RuntimeException("AEADBadTagException: bad tag"))
        assertEquals("PSI-CRYPTO-002", decrypt.code)
    }

    @Test
    fun `StealthUnlockEvaluator handles unlock, gate secret, and lockout`() {
        var resetCalled = false
        val appOutcome = StealthUnlockEvaluator.evaluate(
            rawInput = "1234",
            appSecret = "1234",
            gateSecret = "9999",
            isLockedOut = false,
            remainingLockoutSeconds = 0L,
            onResetAttempts = { resetCalled = true },
            onRecordFailedAttempt = { false },
            getRemainingAfterLock = { 0L }
        )
        assertEquals(StealthUnlockEvaluator.UnlockOutcome.UnlockApp, appOutcome)
        assertTrue(resetCalled)

        val lockedOutcome = StealthUnlockEvaluator.evaluate(
            rawInput = "1234",
            appSecret = "1234",
            gateSecret = "9999",
            isLockedOut = true,
            remainingLockoutSeconds = 45L,
            onResetAttempts = {},
            onRecordFailedAttempt = { false },
            getRemainingAfterLock = { 0L }
        )
        assertEquals(StealthUnlockEvaluator.UnlockOutcome.LockedOut(45L), lockedOutcome)
    }

    @Test
    fun `UiState holds Ready and Error states cleanly`() {
        val ready = UiState.Ready(listOf("msg1"), SyncStatus.E2EE_VERIFIED)
        assertEquals(SyncStatus.E2EE_VERIFIED, ready.syncStatus)

        val err = UiState.Error(PsiRaError.NetworkOffline())
        assertEquals("PSI-NET-001", err.error.code)
    }
}
