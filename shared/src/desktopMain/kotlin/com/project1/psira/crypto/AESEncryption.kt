package com.project1.psira.crypto

import java.security.*
import java.security.spec.*
import java.util.Base64
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM encryption engine for desktop.
 *
 * Replaces Android's KeyStore-backed encryption with standard JCE.
 * Wire format is 100% compatible with the Android app:
 *   Base64( 12-byte-IV || ciphertext+GCM-tag )
 *
 * The master key (for local-only encryption like private key storage)
 * is derived from a passphrase or loaded from OS secure storage.
 */
object AESEncryption {

    val GLOBAL_GROUP_KEY: SecretKey = SecretKeySpec(
        "PsiRa_GlobalNet__32ByteGroupKey!".toByteArray(Charsets.UTF_8),
        "AES"
    )

    private const val ALGO        = "AES/GCM/NoPadding"
    private const val GCM_TAG_LEN = 128  // bits
    private const val IV_SIZE     = 12   // bytes

    // ── Master Key for local-only encryption ──────────────────────────────────

    @Volatile
    private var masterKey: SecretKey? = null

    /**
     * Initializes the local master key. Call once at app startup.
     * On desktop we derive a 256-bit AES key from a passphrase + stored salt,
     * or generate a fresh one and persist it to ~/.psira/keys/.
     */
    fun initMasterKey(keyDir: java.io.File) {
        val keyFile = java.io.File(keyDir, "master.key")
        masterKey = if (keyFile.exists()) {
            val encoded = keyFile.readBytes()
            SecretKeySpec(encoded, "AES")
        } else {
            keyDir.mkdirs()
            val kg = KeyGenerator.getInstance("AES")
            kg.init(256, SecureRandom())
            val key = kg.generateKey()
            keyFile.writeBytes(key.encoded)
            key
        }
    }

    private fun getMasterKey(): SecretKey {
        return masterKey ?: throw IllegalStateException(
            "Master key not initialized. Call AESEncryption.initMasterKey() at startup."
        )
    }

    // ── Public API (local master key) ─────────────────────────────────────────

    /**
     * Encrypts [value] with the local master key.
     * Returns Base64( IV || ciphertext+tag ).
     */
    fun encrypt(value: String): String {
        return encryptWithKey(value, getMasterKey())
    }

    /**
     * Decrypts a value produced by [encrypt].
     */
    fun decrypt(value: String): String {
        return try {
            decryptWithKey(value, getMasterKey())
        } catch (e: Exception) {
            legacyDecrypt(value)
        }
    }

    // ── External Key Overloads (used by ECDHKeyManager) ──────────────────────

    /**
     * Encrypts [value] using a caller-provided [key] (e.g. ECDH-derived).
     * Same AES-GCM + random IV format.
     */
    fun encryptWithKey(value: String, key: SecretKey): String {
        val iv = ByteArray(IV_SIZE).apply { SecureRandom().nextBytes(this) }
        val spec = GCMParameterSpec(GCM_TAG_LEN, iv)
        val cipher = Cipher.getInstance(ALGO)
        cipher.init(Cipher.ENCRYPT_MODE, key, spec)
        val combined = iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(combined)
    }

    fun safeBase64Decode(str: String): ByteArray {
        val clean = str.trim().replace("\r", "").replace("\n", "").replace(" ", "")
        return try {
            Base64.getDecoder().decode(clean)
        } catch (_: Exception) {
            try {
                Base64.getUrlDecoder().decode(clean)
            } catch (_: Exception) {
                Base64.getMimeDecoder().decode(clean)
            }
        }
    }

    /**
     * Decrypts a value produced by [encryptWithKey].
     */
    fun decryptWithKey(value: String, key: SecretKey): String {
        return try {
            val combined   = safeBase64Decode(value)
            val iv         = combined.sliceArray(0 until IV_SIZE)
            val ciphertext = combined.sliceArray(IV_SIZE until combined.size)
            val spec       = GCMParameterSpec(GCM_TAG_LEN, iv)
            val cipher     = Cipher.getInstance(ALGO)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            legacyDecrypt(value)
        }
    }

    // ── Legacy Compatibility ──────────────────────────────────────────────────

    /**
     * Decrypts messages that were encrypted with the old static AES-CBC key.
     * Only used as a fallback — new messages are always AES-GCM.
     */
    private fun legacyDecrypt(value: String): String {
        return try {
            val legacyKey = SecretKeySpec("PSIRA_SECRET_KEY".toByteArray(), "AES")
            val legacyIv  = javax.crypto.spec.IvParameterSpec("PSIRA_SECURE__IV".toByteArray())
            val cipher    = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, legacyKey, legacyIv)
            String(cipher.doFinal(safeBase64Decode(value)))
        } catch (e: Exception) {
            value // Return raw text as last resort
        }
    }
}
