package com.project1.psira.crypto

import java.security.*
import java.security.spec.*
import java.util.Base64
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Manages per-contact End-to-End Encryption using ECDH key exchange.
 *
 * Desktop port of the Android ECDHKeyManager.
 * - P-256 key pair generated locally
 * - Private key encrypted with master AES key and stored to disk
 * - Public key uploaded to Firebase via REST
 * - Shared secret derived via ECDH + SHA-256 → AES-256 key
 *
 * Wire-compatible with the Android app: same curve, same KDF, same AES-GCM format.
 */
object ECDHKeyManager {

    private lateinit var keyDir: java.io.File

    // Fallback keys (identical to Android — required for cross-device compat)
    private val SHARED_FALLBACK_KEY = SecretKeySpec(
        "PsiRa_SharedNet__32ByteSecureKey".toByteArray(Charsets.UTF_8), "AES"
    )
    private val SHARED_FALLBACK_KEY_V1 = SecretKeySpec(
        "PsiRa_SharedNet_32ByteSecureKey!".toByteArray(Charsets.UTF_8), "AES"
    )

    // Cache: contactUid → Pair(theirPublicKeyB64, derivedSecretKey)
    private val sharedKeyCache = HashMap<String, Pair<String, SecretKey>>()

    fun initialize(dataDir: java.io.File) {
        keyDir = java.io.File(dataDir, "keys").apply { mkdirs() }
    }

    // ── Key Pair Lifecycle ────────────────────────────────────────────────────

    /**
     * Ensures this device has an EC key pair. Call once after login.
     * Returns the public key Base64 for uploading to Firebase.
     */
    fun initializeKeys(): String {
        val privFile = java.io.File(keyDir, "ec_private.enc")
        val pubFile  = java.io.File(keyDir, "ec_public.b64")

        if (privFile.exists() && pubFile.exists()) {
            // Verify keys are still valid
            try {
                loadPrivateKey()
                return pubFile.readText()
            } catch (e: Exception) {
                // Corrupted — regenerate
            }
        }

        // Generate new P-256 EC key pair
        val keyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

        // Encrypt private key with master AES, store to disk
        val privB64 = Base64.getEncoder().encodeToString(keyPair.private.encoded)
        val privEnc = AESEncryption.encrypt(privB64)
        privFile.writeText(privEnc)

        val pubB64 = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        pubFile.writeText(pubB64)

        return pubB64
    }

    fun getOwnPublicKeyB64(): String? {
        val pubFile = java.io.File(keyDir, "ec_public.b64")
        return if (pubFile.exists()) pubFile.readText() else null
    }

    // ── Key Derivation ────────────────────────────────────────────────────────

    /**
     * Derives a unique AES-256 key for a conversation with [contactUid].
     * Uses cached result if available.
     */
    fun deriveSharedKey(contactUid: String, theirPubB64: String): SecretKey {
        val cleanPub = theirPubB64.trim().removeSurrounding("\"").trim()
        val cached = sharedKeyCache[contactUid]
        if (cached != null && cached.first == cleanPub) {
            return cached.second
        }

        val key = computeSharedKey(cleanPub)
        sharedKeyCache[contactUid] = Pair(cleanPub, key)

        // Persist derived key
        val derivedFile = java.io.File(keyDir, "derived_$contactUid.key")
        derivedFile.writeBytes(key.encoded)

        return key
    }

    fun getOrLoadSharedKey(contactUid: String): SecretKey? {
        sharedKeyCache[contactUid]?.let { return it.second }

        val derivedFile = java.io.File(keyDir, "derived_$contactUid.key")
        if (derivedFile.exists()) {
            val key = SecretKeySpec(derivedFile.readBytes(), "AES")
            // We don't have the pubB64 cached, use empty string as placeholder
            sharedKeyCache[contactUid] = Pair("", key)
            return key
        }
        return null
    }

    // ── Encrypt / Decrypt for Contacts ────────────────────────────────────────

    fun encryptForContact(contactUid: String, plaintext: String, theirPubB64: String?): String {
        return try {
            if (theirPubB64 != null) {
                val sharedKey = deriveSharedKey(contactUid, theirPubB64)
                AESEncryption.encryptWithKey(plaintext, sharedKey)
            } else {
                val cached = getOrLoadSharedKey(contactUid)
                if (cached != null) {
                    AESEncryption.encryptWithKey(plaintext, cached)
                } else {
                    // Fallback: use shared static key
                    AESEncryption.encryptWithKey(plaintext, SHARED_FALLBACK_KEY)
                }
            }
        } catch (e: Exception) {
            AESEncryption.encryptWithKey(plaintext, SHARED_FALLBACK_KEY)
        }
    }

    fun decryptFromContact(contactUid: String, ciphertext: String): String {
        if (ciphertext.isEmpty()) return ""

        // 1. Try ECDH-derived key
        val ecdhKey = getOrLoadSharedKey(contactUid)
        if (ecdhKey != null) {
            try {
                val res = AESEncryption.decryptWithKey(ciphertext, ecdhKey)
                if (res.isNotEmpty() && res != ciphertext) {
                    return try { com.project1.psira.converter.PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
                }
            } catch (_: Exception) {}
        }

        // 2. Try shared static fallback key (v2)
        try {
            val res = AESEncryption.decryptWithKey(ciphertext, SHARED_FALLBACK_KEY)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { com.project1.psira.converter.PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 3. Try shared static fallback key (v1 legacy)
        try {
            val res = AESEncryption.decryptWithKey(ciphertext, SHARED_FALLBACK_KEY_V1)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { com.project1.psira.converter.PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 4. Try global group key
        try {
            val res = AESEncryption.decryptWithKey(ciphertext, AESEncryption.GLOBAL_GROUP_KEY)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { com.project1.psira.converter.PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 5. Try master key decrypt
        try {
            val res = AESEncryption.decrypt(ciphertext)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { com.project1.psira.converter.PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 6. Last resort: check if plaintext in PsiRa cipher
        return try { com.project1.psira.converter.PsiRaConverter.decodeAny(ciphertext) } catch (_: Exception) { ciphertext }
    }

    // ── Internal ──────────────────────────────────────────────────────────────

    private fun computeSharedKey(theirPubB64: String): SecretKey {
        val myPrivKey   = loadPrivateKey()
        val theirPubKey = decodePublicKey(theirPubB64)

        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPrivKey)
        agreement.doPhase(theirPubKey, true)
        val rawSecret = agreement.generateSecret()

        // SHA-256 of the raw ECDH output → 32 bytes → AES-256 key
        val aesBytes = MessageDigest.getInstance("SHA-256").digest(rawSecret)
        return SecretKeySpec(aesBytes, "AES")
    }

    private fun loadPrivateKey(): PrivateKey {
        val privFile = java.io.File(keyDir, "ec_private.enc")
        val privEnc  = privFile.readText()
        val privB64  = AESEncryption.decrypt(privEnc)
        val privBytes = AESEncryption.safeBase64Decode(privB64)
        return KeyFactory.getInstance("EC")
            .generatePrivate(PKCS8EncodedKeySpec(privBytes))
    }

    private fun decodePublicKey(b64: String): PublicKey {
        val bytes = AESEncryption.safeBase64Decode(b64)
        return KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(bytes))
    }

    fun clearCache() {
        sharedKeyCache.clear()
    }
}
