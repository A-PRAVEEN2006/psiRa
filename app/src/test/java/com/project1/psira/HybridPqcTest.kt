package com.project1.psira

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class HybridPqcTest {

    @Test
    fun mlKem768KeySizesAndRoundTrip() {
        val kp = HybridPqcEngine.generateMlKemKeyPair()
        assertEquals(1184, kp.publicKeyBytes.size)
        assertEquals(64, kp.seedBytes.size)

        // Public key derived from 64-byte seed must match generated public key
        val derivedPub = HybridPqcEngine.deriveMlKemPublicKeyFromSeed(kp.seedBytes)
        assertArrayEquals(kp.publicKeyBytes, derivedPub)

        // Encapsulate + Decapsulate
        val encap = HybridPqcEngine.encapsulate(kp.publicKeyBytes)
        assertEquals(1088, encap.ciphertextBytes.size)
        assertEquals(32, encap.sharedSecretBytes.size)

        val decapSecret = HybridPqcEngine.decapsulate(kp.seedBytes, encap.ciphertextBytes)
        assertArrayEquals(encap.sharedSecretBytes, decapSecret)
    }

    @Test
    fun mlKem768ImplicitRejectionOnTamperedCiphertext() {
        val kp = HybridPqcEngine.generateMlKemKeyPair()
        val encap = HybridPqcEngine.encapsulate(kp.publicKeyBytes)
        val tampered = encap.ciphertextBytes.copyOf()
        tampered[0] = (tampered[0].toInt() xor 0xFF).toByte()

        val rejectedSecret = HybridPqcEngine.decapsulate(kp.seedBytes, tampered)
        assertFalse(encap.sharedSecretBytes.contentEquals(rejectedSecret))
    }

    @Test
    fun hkdfSha256MatchesReferenceImplementation() {
        val ecdhSecret = ByteArray(32) { i -> (i + 1).toByte() }
        val mlkemSecret = ByteArray(32) { i -> (0xA0 + i).toByte() }

        val derived = HybridPqcEngine.deriveHybridAesKeyBytes(ecdhSecret, mlkemSecret)
        assertEquals(32, derived.size)

        // Independent RFC 5869 HKDF-SHA256 calculation using javax.crypto.Mac
        val ikm = ecdhSecret + mlkemSecret
        val salt = ByteArray(32)
        val info = "psiRa-hybrid-pqc-v1".toByteArray(Charsets.UTF_8)

        val prkMac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(salt, "HmacSHA256"))
        }
        val prk = prkMac.doFinal(ikm)

        val expandMac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(prk, "HmacSHA256"))
        }
        expandMac.update(info)
        expandMac.update(0x01.toByte())
        val expected = expandMac.doFinal().copyOfRange(0, 32)

        assertArrayEquals(expected, derived)
    }

    @Test
    fun fullHybridPqcHandshakeAndAesGcmRoundTrip() {
        // Alice & Bob identity keys
        val aliceEc = HybridPqcEngine.generateEcKeyPair()
        val bobEc = HybridPqcEngine.generateEcKeyPair()
        val bobMlKem = HybridPqcEngine.generateMlKemKeyPair()

        // Alice encapsulates against Bob's ML-KEM-768 public key + computes ECDH
        val aliceEncap = HybridPqcEngine.encapsulate(bobMlKem.publicKeyBytes)
        val aliceEcdh = HybridPqcEngine.computeEcdhRawSecret(aliceEc.private, bobEc.public)
        val aliceAesKey = HybridPqcEngine.deriveHybridAesKeyBytes(aliceEcdh, aliceEncap.sharedSecretBytes)

        // Bob decapsulates using 64-byte seed + computes ECDH
        val bobMlkemSecret = HybridPqcEngine.decapsulate(bobMlKem.seedBytes, aliceEncap.ciphertextBytes)
        val bobEcdh = HybridPqcEngine.computeEcdhRawSecret(bobEc.private, aliceEc.public)
        val bobAesKey = HybridPqcEngine.deriveHybridAesKeyBytes(bobEcdh, bobMlkemSecret)

        assertArrayEquals(aliceAesKey, bobAesKey)

        // AES-256-GCM encrypt by Alice, decrypt by Bob
        val plaintext = "psiRa Hybrid PQC message payload 🚀".toByteArray(Charsets.UTF_8)
        val encrypted = HybridPqcEngine.encryptAesGcm(plaintext, aliceAesKey)
        val decrypted = HybridPqcEngine.decryptAesGcm(encrypted, bobAesKey)
        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun groupKeyWrappingRoundTrip() {
        val aliceEc = HybridPqcEngine.generateEcKeyPair()
        val bobEc = HybridPqcEngine.generateEcKeyPair()
        val bobMlKem = HybridPqcEngine.generateMlKemKeyPair()

        val rawGroupKey = ByteArray(32).apply { SecureRandom().nextBytes(this) }

        // Wrap for Bob
        val encap = HybridPqcEngine.encapsulate(bobMlKem.publicKeyBytes)
        val ecdhA = HybridPqcEngine.computeEcdhRawSecret(aliceEc.private, bobEc.public)
        val wrapKeyA = HybridPqcEngine.deriveHybridAesKeyBytes(ecdhA, encap.sharedSecretBytes)
        val wrapped = HybridPqcEngine.encryptAesGcm(rawGroupKey, wrapKeyA)
        assertEquals(12 + 32 + 16, wrapped.size)

        // Unwrap by Bob
        val mlkemB = HybridPqcEngine.decapsulate(bobMlKem.seedBytes, encap.ciphertextBytes)
        val ecdhB = HybridPqcEngine.computeEcdhRawSecret(bobEc.private, aliceEc.public)
        val wrapKeyB = HybridPqcEngine.deriveHybridAesKeyBytes(ecdhB, mlkemB)
        val unwrapped = HybridPqcEngine.decryptAesGcm(wrapped, wrapKeyB)

        assertArrayEquals(rawGroupKey, unwrapped)
    }

    @Test
    fun safetyNumberIsSymmetricAndFormatted() {
        val ecA = HybridPqcEngine.generateEcKeyPair().public.encoded
        val ecB = HybridPqcEngine.generateEcKeyPair().public.encoded
        val pqcA = HybridPqcEngine.generateMlKemKeyPair().publicKeyBytes
        val pqcB = HybridPqcEngine.generateMlKemKeyPair().publicKeyBytes

        val sn1 = SafetyNumberHelper.computeSafetyNumber("uid_alice", ecA, pqcA, "uid_bob", ecB, pqcB)
        val sn2 = SafetyNumberHelper.computeSafetyNumber("uid_bob", ecB, pqcB, "uid_alice", ecA, pqcA)
        val sn3Order = SafetyNumberHelper.computeSafetyNumber("uid_zzz", ecA, pqcA, "uid_aaa", ecB, pqcB)

        assertEquals(sn1, sn2)
        assertEquals(sn1, sn3Order)
        val parts = sn1.split(" ")
        assertEquals(12, parts.size)
        assertTrue(parts.all { it.length == 5 && it.all(Char::isDigit) })

        // Changing a key changes the safety number
        val pqcB2 = pqcB.copyOf().also { it[10] = (it[10].toInt() xor 0x01).toByte() }
        val sn3 = SafetyNumberHelper.computeSafetyNumber("uid_alice", ecA, pqcA, "uid_bob", ecB, pqcB2)
        assertNotEquals(sn1, sn3)
    }

    @Test
    fun crossPlatformVectorMatchesWebCrypto() {
        val decoder = Base64.getDecoder()
        val encoder = Base64.getEncoder()

        val mlkemSeed = decoder.decode(
            "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8gISIjJCUmJygpKissLS4vMDEyMzQ1Njc4OTo7PD0+Pw=="
        )
        val msgRand = decoder.decode("EBESExQVFhcYGRobHB0eHyAhIiMkJSYnKCkqKywtLi8=")
        val ecdhSecret32 = decoder.decode("oKGio6SlpqeoqaqrrK2ur7CxsrO0tba3uLm6u7y9vr8=")

        // 1. Public key from 64-byte seed must match Web (@noble/post-quantum) SHA-256
        val mlkemPub = HybridPqcEngine.deriveMlKemPublicKeyFromSeed(mlkemSeed)
        val pubSha256Hex = MessageDigest.getInstance("SHA-256").digest(mlkemPub)
            .joinToString("") { "%02x".format(it) }
        assertEquals(
            "0b7934c83125c788995e2ba6bd761e33046b3e40571be53e023309a29f398cc9",
            pubSha256Hex
        )

        // 2. Deterministic encapsulation with fixed msgRand must match Web ciphertext & shared secret
        val fixedRandom = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) {
                require(bytes.size == msgRand.size) { "Expected ${msgRand.size} bytes, got ${bytes.size}" }
                System.arraycopy(msgRand, 0, bytes, 0, msgRand.size)
            }
        }
        val encap = HybridPqcEngine.encapsulate(mlkemPub, fixedRandom)
        val ctSha256Hex = MessageDigest.getInstance("SHA-256").digest(encap.ciphertextBytes)
            .joinToString("") { "%02x".format(it) }
        assertEquals(
            "bb08c3d05430d233374eebb7e20c866eee0a0092b598e13dc5d9f1b05c51fafb",
            ctSha256Hex
        )
        assertEquals(
            "f2xSTgVEjPsn/B/Wr1GNRbefUhZgiNGcRANe8ztr0K0=",
            encoder.encodeToString(encap.sharedSecretBytes)
        )

        // 3. Decapsulation must recover the same 32-byte ML-KEM shared secret
        val decapSecret = HybridPqcEngine.decapsulate(mlkemSeed, encap.ciphertextBytes)
        assertArrayEquals(encap.sharedSecretBytes, decapSecret)

        // 4. HKDF-SHA256 hybrid key must match Web byte-for-byte
        val aesKey = HybridPqcEngine.deriveHybridAesKeyBytes(ecdhSecret32, decapSecret)
        assertEquals(
            "sTlV8TOgjG0QBIrbITdp9FwSU1108fgl+VptqOSJSro=",
            encoder.encodeToString(aesKey)
        )
        val aesKeyHex = aesKey.joinToString("") { "%02x".format(it) }
        assertEquals(
            "b13955f133a08c6d10048adb213769f45c12535d74f1f825f95a6da8e4894aba",
            aesKeyHex
        )
    }
}
