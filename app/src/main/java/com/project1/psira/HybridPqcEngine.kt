package com.project1.psira

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMExtractor
import org.bouncycastle.pqc.crypto.mlkem.MLKEMGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMKeyGenerationParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMKeyPairGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPrivateKeyParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPublicKeyParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM Hybrid Post-Quantum Cryptography engine implementing:
 * - ECDH P-256 (secp256r1)
 * - FIPS 203 ML-KEM-768 (via BouncyCastle bcprov-jdk18on)
 * - HKDF-SHA256 combiner: salt=32 zero bytes, ikm=ecdhSecret32||mlkemSecret32, info="psiRa-hybrid-pqc-v1"
 * - AES-256-GCM authenticated encryption
 *
 * Kept free of `android.*` dependencies so all cryptographic primitives and cross-platform
 * test vectors can be verified directly in standard JVM JUnit tests.
 */
object HybridPqcEngine {

    const val MLKEM_768_PUBLIC_KEY_BYTES = 1184
    const val MLKEM_768_CIPHERTEXT_BYTES = 1088
    const val MLKEM_768_SEED_BYTES = 64
    const val MLKEM_768_SHARED_SECRET_BYTES = 32
    const val AES_KEY_BYTES = 32
    const val GCM_IV_BYTES = 12
    const val GCM_TAG_BITS = 128

    val HKDF_INFO: ByteArray = "psiRa-hybrid-pqc-v1".toByteArray(Charsets.UTF_8)
    val HKDF_SALT: ByteArray = ByteArray(32) // 32 zero bytes

    data class MlKemKeyPairData(
        val publicKeyBytes: ByteArray, // 1184 bytes
        val seedBytes: ByteArray       // 64 bytes (d || z)
    )

    data class MlKemEncapsulation(
        val ciphertextBytes: ByteArray,   // 1088 bytes
        val sharedSecretBytes: ByteArray  // 32 bytes
    )

    // ── ML-KEM-768 (FIPS 203) ─────────────────────────────────────────────────

    /**
     * Generates a fresh FIPS 203 ML-KEM-768 key pair and returns its 1184-byte
     * encapsulation key and 64-byte seed (d || z).
     */
    fun generateMlKemKeyPair(random: SecureRandom = SecureRandom()): MlKemKeyPairData {
        val gen = MLKEMKeyPairGenerator()
        gen.init(MLKEMKeyGenerationParameters(random, MLKEMParameters.ml_kem_768))
        val kp = gen.generateKeyPair()
        val pub = kp.public as MLKEMPublicKeyParameters
        val priv = kp.private as MLKEMPrivateKeyParameters
        val pubBytes = pub.encoded
        val seedBytes = priv.seed
        require(pubBytes.size == MLKEM_768_PUBLIC_KEY_BYTES) {
            "Unexpected ML-KEM-768 public key size: ${pubBytes.size}"
        }
        require(seedBytes.size == MLKEM_768_SEED_BYTES) {
            "Unexpected ML-KEM-768 seed size: ${seedBytes.size}"
        }
        return MlKemKeyPairData(pubBytes, seedBytes)
    }

    /**
     * Deterministically derives the 1184-byte ML-KEM-768 public key from a 64-byte seed.
     */
    fun deriveMlKemPublicKeyFromSeed(seedBytes: ByteArray): ByteArray {
        require(seedBytes.size == MLKEM_768_SEED_BYTES) {
            "ML-KEM-768 seed must be 64 bytes, got ${seedBytes.size}"
        }
        val priv = MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, seedBytes)
        val pubBytes = priv.publicKey
        require(pubBytes.size == MLKEM_768_PUBLIC_KEY_BYTES) {
            "Unexpected ML-KEM-768 public key size: ${pubBytes.size}"
        }
        return pubBytes
    }

    /**
     * Encapsulates a 32-byte shared secret against a recipient's 1184-byte ML-KEM-768 public key.
     */
    fun encapsulate(
        recipientPublicKeyBytes: ByteArray,
        random: SecureRandom = SecureRandom()
    ): MlKemEncapsulation {
        require(recipientPublicKeyBytes.size == MLKEM_768_PUBLIC_KEY_BYTES) {
            "ML-KEM-768 public key must be 1184 bytes, got ${recipientPublicKeyBytes.size}"
        }
        val pubParams = MLKEMPublicKeyParameters(MLKEMParameters.ml_kem_768, recipientPublicKeyBytes)
        val kemGen = MLKEMGenerator(random)
        val secretWithEnc = kemGen.generateEncapsulated(pubParams)
        val ciphertext = secretWithEnc.encapsulation
        val sharedSecret = secretWithEnc.secret
        require(ciphertext.size == MLKEM_768_CIPHERTEXT_BYTES) {
            "Unexpected ML-KEM-768 ciphertext size: ${ciphertext.size}"
        }
        require(sharedSecret.size == MLKEM_768_SHARED_SECRET_BYTES) {
            "Unexpected ML-KEM-768 shared secret size: ${sharedSecret.size}"
        }
        return MlKemEncapsulation(ciphertext, sharedSecret)
    }

    /**
     * Decapsulates a 1088-byte ML-KEM-768 ciphertext using the recipient's 64-byte seed.
     */
    fun decapsulate(seedBytes: ByteArray, ciphertextBytes: ByteArray): ByteArray {
        require(seedBytes.size == MLKEM_768_SEED_BYTES) {
            "ML-KEM-768 seed must be 64 bytes, got ${seedBytes.size}"
        }
        require(ciphertextBytes.size == MLKEM_768_CIPHERTEXT_BYTES) {
            "ML-KEM-768 ciphertext must be 1088 bytes, got ${ciphertextBytes.size}"
        }
        val privParams = MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, seedBytes)
        val extractor = MLKEMExtractor(privParams)
        val secret = extractor.extractSecret(ciphertextBytes)
        require(secret.size == MLKEM_768_SHARED_SECRET_BYTES) {
            "Unexpected ML-KEM-768 shared secret size: ${secret.size}"
        }
        return secret
    }

    // ── ECDH P-256 ────────────────────────────────────────────────────────────

    fun generateEcKeyPair(): KeyPair {
        return KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
    }

    fun decodeEcPublicKey(spkiBytes: ByteArray): PublicKey {
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spkiBytes))
    }

    fun decodeEcPrivateKey(pkcs8Bytes: ByteArray): PrivateKey {
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))
    }

    fun computeEcdhRawSecret(myPrivateKey: PrivateKey, theirPublicKey: PublicKey): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPrivateKey)
        agreement.doPhase(theirPublicKey, true)
        val raw = agreement.generateSecret()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
            else -> ByteArray(32).also { System.arraycopy(raw, 0, it, 32 - raw.size, raw.size) }
        }
    }

    // ── HKDF-SHA256 Hybrid Combiner ───────────────────────────────────────────

    /**
     * Combines the 32-byte ECDH P-256 secret and 32-byte ML-KEM-768 secret via HKDF-SHA256:
     * - salt: 32 zero bytes
     * - ikm: ecdhSecret32 || mlkemSecret32 (64 bytes)
     * - info: "psiRa-hybrid-pqc-v1" (UTF-8)
     * - output: 32-byte AES-256-GCM key
     */
    fun deriveHybridAesKeyBytes(ecdhSecret32: ByteArray, mlkemSecret32: ByteArray): ByteArray {
        require(ecdhSecret32.size == 32) {
            "ECDH secret must be 32 bytes, got ${ecdhSecret32.size}"
        }
        require(mlkemSecret32.size == 32) {
            "ML-KEM secret must be 32 bytes, got ${mlkemSecret32.size}"
        }
        val ikm = ByteArray(64)
        System.arraycopy(ecdhSecret32, 0, ikm, 0, 32)
        System.arraycopy(mlkemSecret32, 0, ikm, 32, 32)

        val hkdf = HKDFBytesGenerator(SHA256Digest())
        hkdf.init(HKDFParameters(ikm, HKDF_SALT, HKDF_INFO))
        val out = ByteArray(AES_KEY_BYTES)
        hkdf.generateBytes(out, 0, AES_KEY_BYTES)
        return out
    }

    fun deriveHybridAesKey(ecdhSecret32: ByteArray, mlkemSecret32: ByteArray): SecretKey {
        return SecretKeySpec(deriveHybridAesKeyBytes(ecdhSecret32, mlkemSecret32), "AES")
    }

    // ── AES-256-GCM Helpers ───────────────────────────────────────────────────

    fun encryptAesGcm(
        plaintext: ByteArray,
        keyBytes: ByteArray,
        random: SecureRandom = SecureRandom()
    ): ByteArray {
        require(keyBytes.size == AES_KEY_BYTES) { "AES-256 key must be 32 bytes" }
        val iv = ByteArray(GCM_IV_BYTES).apply { random.nextBytes(this) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plaintext)
        return iv + ct
    }

    fun decryptAesGcm(ivAndCiphertext: ByteArray, keyBytes: ByteArray): ByteArray {
        require(keyBytes.size == AES_KEY_BYTES) { "AES-256 key must be 32 bytes" }
        require(ivAndCiphertext.size > GCM_IV_BYTES) { "Ciphertext too short" }
        val iv = ivAndCiphertext.copyOfRange(0, GCM_IV_BYTES)
        val ct = ivAndCiphertext.copyOfRange(GCM_IV_BYTES, ivAndCiphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }
}
