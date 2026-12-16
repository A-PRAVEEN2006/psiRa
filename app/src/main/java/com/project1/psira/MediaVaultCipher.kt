package com.project1.psira

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object MediaVaultCipher {

    private const val KEY_ALIAS   = "PsiRaMediaVault_v1"
    private const val KEYSTORE    = "AndroidKeyStore"
    private const val ALGO        = "AES/GCM/NoPadding"
    private const val GCM_TAG_LEN = 128  // bits
    private const val IV_SIZE     = 12   // bytes

    private const val PREFS_NAME = "PsiRaVaultPqcPrefs"
    private const val PREF_VAULT_SEED_ENC = "vault_mlkem_seed_enc"
    private const val PREF_VAULT_PUB = "vault_mlkem_pub_b64"
    private const val PREF_VAULT_MASTER_ENC = "vault_master_secret_enc"
    private val MAGIC_PQC1 = byteArrayOf('P'.code.toByte(), 'Q'.code.toByte(), 'C'.code.toByte(), '1'.code.toByte())

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).also { it.load(null) }
        try {
            keyStore.getKey(KEY_ALIAS, null)?.let { return it as SecretKey }
        } catch (e: Exception) {
            try { keyStore.deleteEntry(KEY_ALIAS) } catch (_: Exception) {}
        }

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private fun getOrCreateVaultPqcKeys(context: Context): Pair<ByteArray, ByteArray> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seedEnc = prefs.getString(PREF_VAULT_SEED_ENC, null)
        val pubB64 = prefs.getString(PREF_VAULT_PUB, null)
        val masterEnc = prefs.getString(PREF_VAULT_MASTER_ENC, null)
        if (seedEnc != null && pubB64 != null && masterEnc != null) {
            try {
                val seedBytes = Base64.decode(String(decryptBytes(Base64.decode(seedEnc, Base64.NO_WRAP)), Charsets.UTF_8), Base64.NO_WRAP)
                val masterBytes = Base64.decode(String(decryptBytes(Base64.decode(masterEnc, Base64.NO_WRAP)), Charsets.UTF_8), Base64.NO_WRAP)
                val pubBytes = Base64.decode(pubB64, Base64.NO_WRAP)
                if (seedBytes.size == HybridPqcEngine.MLKEM_768_SEED_BYTES &&
                    masterBytes.size == 32 &&
                    pubBytes.size == HybridPqcEngine.MLKEM_768_PUBLIC_KEY_BYTES
                ) {
                    return Pair(pubBytes, masterBytes)
                }
            } catch (_: Exception) {}
        }

        val mlkem = HybridPqcEngine.generateMlKemKeyPair()
        val master = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        val newSeedEnc = Base64.encodeToString(
            encryptBytes(Base64.encodeToString(mlkem.seedBytes, Base64.NO_WRAP).toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        )
        val newMasterEnc = Base64.encodeToString(
            encryptBytes(Base64.encodeToString(master, Base64.NO_WRAP).toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        )
        val newPubB64 = Base64.encodeToString(mlkem.publicKeyBytes, Base64.NO_WRAP)
        prefs.edit()
            .putString(PREF_VAULT_SEED_ENC, newSeedEnc)
            .putString(PREF_VAULT_PUB, newPubB64)
            .putString(PREF_VAULT_MASTER_ENC, newMasterEnc)
            .apply()
        return Pair(mlkem.publicKeyBytes, master)
    }

    private fun loadVaultSeedAndMaster(context: Context): Pair<ByteArray, ByteArray> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seedEnc = prefs.getString(PREF_VAULT_SEED_ENC, null)
            ?: throw IllegalStateException("Vault PQC seed not initialized")
        val masterEnc = prefs.getString(PREF_VAULT_MASTER_ENC, null)
            ?: throw IllegalStateException("Vault master secret not initialized")
        val seedBytes = Base64.decode(String(decryptBytes(Base64.decode(seedEnc, Base64.NO_WRAP)), Charsets.UTF_8), Base64.NO_WRAP)
        val masterBytes = Base64.decode(String(decryptBytes(Base64.decode(masterEnc, Base64.NO_WRAP)), Charsets.UTF_8), Base64.NO_WRAP)
        return Pair(seedBytes, masterBytes)
    }

    /**
     * Encrypts raw bytes using Hybrid PQC (ML-KEM-768 + Keystore-wrapped 32-byte master secret
     * combined via HKDF-SHA256) -> "PQC1"(4) || kemCiphertext(1088) || IV(12) || ciphertext+GCM_tag.
     */
    fun encryptBytes(context: Context, plain: ByteArray): ByteArray {
        val (pubBytes, masterBytes) = getOrCreateVaultPqcKeys(context)
        val encap = HybridPqcEngine.encapsulate(pubBytes)
        val aesKeyBytes = HybridPqcEngine.deriveHybridAesKeyBytes(masterBytes, encap.sharedSecretBytes)
        val ivAndCt = HybridPqcEngine.encryptAesGcm(plain, aesKeyBytes)
        return MAGIC_PQC1 + encap.ciphertextBytes + ivAndCt
    }

    /**
     * Dual-stack decrypt: handles "PQC1" Hybrid PQC blobs and falls back to legacy
     * AndroidKeyStore AES-GCM blobs.
     */
    fun decryptBytes(context: Context, enc: ByteArray): ByteArray {
        val minPqcLen = 4 + HybridPqcEngine.MLKEM_768_CIPHERTEXT_BYTES + IV_SIZE + 16
        if (enc.size >= minPqcLen && enc.copyOfRange(0, 4).contentEquals(MAGIC_PQC1)) {
            val kemCt = enc.copyOfRange(4, 4 + HybridPqcEngine.MLKEM_768_CIPHERTEXT_BYTES)
            val ivAndCt = enc.copyOfRange(4 + HybridPqcEngine.MLKEM_768_CIPHERTEXT_BYTES, enc.size)
            val (seedBytes, masterBytes) = loadVaultSeedAndMaster(context)
            val mlkemSecret = HybridPqcEngine.decapsulate(seedBytes, kemCt)
            val aesKeyBytes = HybridPqcEngine.deriveHybridAesKeyBytes(masterBytes, mlkemSecret)
            return HybridPqcEngine.decryptAesGcm(ivAndCt, aesKeyBytes)
        }
        return decryptBytes(enc)
    }

    /** Legacy: Encrypts raw bytes → IV(12) + ciphertext+GCM_tag */
    fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(ALGO)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain)
        return iv + ciphertext
    }

    /** Legacy: Decrypts bytes produced by encryptBytes */
    fun decryptBytes(enc: ByteArray): ByteArray {
        val iv = enc.sliceArray(0 until IV_SIZE)
        val ciphertext = enc.sliceArray(IV_SIZE until enc.size)
        val spec = GCMParameterSpec(GCM_TAG_LEN, iv)
        val cipher = Cipher.getInstance(ALGO)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
        return cipher.doFinal(ciphertext)
    }
}
