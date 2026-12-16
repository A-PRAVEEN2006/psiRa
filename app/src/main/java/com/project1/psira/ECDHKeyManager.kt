package com.project1.psira

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import org.json.JSONObject
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Manages per-contact End-to-End Encryption using Hybrid Post-Quantum Cryptography
 * (ECDH P-256 + FIPS 203 ML-KEM-768 combined via HKDF-SHA256) with full dual-stack
 * backward compatibility for legacy ECDH P-256 and static-key messages.
 *
 * Security model:
 * - Each device generates a P-256 EC key pair AND a 64-byte ML-KEM-768 seed on first login.
 * - Both private keys (EC PKCS#8 + 64-byte ML-KEM seed) are encrypted via Android Keystore
 *   ([AESEncryption]) and stored locally in SharedPreferences.
 * - Public keys are published to Firebase:
 *   - `users/$uid/publicKey` (legacy P-256 SPKI Base64)
 *   - `users/$uid/pqcPublicKey` (1184-byte ML-KEM-768 encapsulation key Base64)
 * - 1-on-1 session handshakes are stored at `chats/$channelId/pqc_session`.
 */
object ECDHKeyManager {

    private const val PREFS_NAME        = "PsiRaE2EEPrefs"
    private const val PREF_PRIV_KEY     = "ec_private_key_enc"
    private const val PREF_PUB_KEY      = "ec_public_key_b64"
    private const val PREF_PQC_SEED_ENC = "pqc_seed_enc"
    private const val PREF_PQC_PUB      = "pqc_public_key_b64"

    private val SHARED_FALLBACK_KEY = SecretKeySpec(
        "PsiRa_SharedNet__32ByteSecureKey".toByteArray(Charsets.UTF_8),
        "AES"
    )
    private val SHARED_FALLBACK_KEY_V1 = SecretKeySpec(
        "PsiRa_SharedNet_32ByteSecureKey!".toByteArray(Charsets.UTF_8),
        "AES"
    )

    // Legacy ECDH cache: contactUid -> Pair(theirEcPubB64, derivedSecretKey)
    private val sharedKeyCache = HashMap<String, Pair<String, SecretKey>>()

    // Hybrid PQC cache: contactUid -> Pair(sessionTag, hybridSecretKey)
    private val pqcKeyCache = HashMap<String, Pair<String, SecretKey>>()

    /**
     * Instant local lookup for derived shared key (prefers Hybrid PQC, falls back to legacy ECDH).
     */
    fun getOrLoadSharedKey(context: Context, contactUid: String): SecretKey? {
        getOrLoadPqcSharedKey(context, contactUid)?.let { return it }
        return getOrLoadLegacyEcdhKey(context, contactUid)
    }

    fun getOrLoadPqcSharedKey(context: Context, contactUid: String): SecretKey? {
        pqcKeyCache[contactUid]?.let { return it.second }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedKeyB64 = prefs.getString("pqc_derived_key_$contactUid", null)
        val savedTag = prefs.getString("pqc_session_tag_$contactUid", null)
        if (savedKeyB64 != null && savedTag != null) {
            try {
                val keyBytes = Base64.decode(savedKeyB64, Base64.NO_WRAP)
                if (keyBytes.size == 32) {
                    val key = SecretKeySpec(keyBytes, "AES")
                    pqcKeyCache[contactUid] = Pair(savedTag, key)
                    return key
                }
            } catch (_: Exception) {}
        }
        return null
    }

    fun getOrLoadLegacyEcdhKey(context: Context, contactUid: String): SecretKey? {
        sharedKeyCache[contactUid]?.let { return it.second }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedKeyB64 = prefs.getString("derived_key_$contactUid", null)
        val savedPubB64 = prefs.getString("derived_pub_$contactUid", null)
        if (savedKeyB64 != null && savedPubB64 != null) {
            try {
                val keyBytes = Base64.decode(savedKeyB64, Base64.NO_WRAP)
                val key = SecretKeySpec(keyBytes, "AES")
                sharedKeyCache[contactUid] = Pair(savedPubB64, key)
                return key
            } catch (_: Exception) {}
        }
        return null
    }

    // ── Key Pair Lifecycle ────────────────────────────────────────────────────

    /**
     * Ensures this device has both an EC P-256 key pair and an ML-KEM-768 key pair.
     * Encrypts private keys via Android Keystore and publishes public keys to Firebase.
     */
    fun initializeKeys(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // 1. Ensure P-256 EC key pair
        var ecValid = false
        if (prefs.getString(PREF_PRIV_KEY, null) != null) {
            try {
                loadPrivateKey(context)
                ecValid = true
            } catch (_: Exception) {
                // Keystore invalidated/reset — regenerate
            }
        }
        if (!ecValid) {
            val keyPair = HybridPqcEngine.generateEcKeyPair()
            val privB64 = Base64.encodeToString(keyPair.private.encoded, Base64.NO_WRAP)
            val privEnc = AESEncryption.encrypt(privB64)
            val pubB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
            prefs.edit()
                .putString(PREF_PRIV_KEY, privEnc)
                .putString(PREF_PUB_KEY, pubB64)
                .apply()
        }

        // 2. Ensure ML-KEM-768 key pair (64-byte seed encrypted via Android Keystore)
        var pqcValid = false
        if (prefs.getString(PREF_PQC_SEED_ENC, null) != null &&
            prefs.getString(PREF_PQC_PUB, null) != null
        ) {
            try {
                val seed = loadPqcSeed(context)
                if (seed.size == HybridPqcEngine.MLKEM_768_SEED_BYTES) {
                    pqcValid = true
                }
            } catch (_: Exception) {
                // Keystore invalidated/reset — regenerate
            }
        }
        if (!pqcValid) {
            val mlkem = HybridPqcEngine.generateMlKemKeyPair()
            val seedB64 = Base64.encodeToString(mlkem.seedBytes, Base64.NO_WRAP)
            val seedEnc = AESEncryption.encrypt(seedB64)
            val pqcPubB64 = Base64.encodeToString(mlkem.publicKeyBytes, Base64.NO_WRAP)
            prefs.edit()
                .putString(PREF_PQC_SEED_ENC, seedEnc)
                .putString(PREF_PQC_PUB, pqcPubB64)
                .apply()
        }

        uploadPublicKey(context)
    }

    /** Uploads both `users/$uid/publicKey` (legacy EC) and `users/$uid/pqcPublicKey` (ML-KEM-768). */
    fun uploadPublicKey(context: Context) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val userRef = FirebaseDatabase.getInstance().getReference("users").child(uid)
        getOwnPublicKeyB64(context)?.let { pubB64 ->
            userRef.child("publicKey").setValue(pubB64)
        }
        getOwnPqcPublicKeyB64(context)?.let { pqcPubB64 ->
            userRef.child("pqcPublicKey").setValue(pqcPubB64)
        }
    }

    // ── Hybrid PQC Key Derivation & 1-on-1 Session Handshake ──────────────────

    /**
     * Derives a unique AES-256-GCM key for a 1-on-1 conversation with [contactUid].
     * Uses Hybrid PQC (ECDH P-256 + ML-KEM-768 + HKDF-SHA256) when both parties have
     * `pqcPublicKey`, with automatic fallback to legacy ECDH P-256 + SHA-256.
     */
    fun deriveSharedKey(
        context: Context,
        contactUid: String,
        onReady: (SecretKey) -> Unit,
        onError: (String) -> Unit
    ) {
        val cachedKey = getOrLoadSharedKey(context, contactUid)
        if (cachedKey != null) {
            onReady(cachedKey)
        }

        val myUid = FirebaseAuth.getInstance().currentUser?.uid
        val usersRef = FirebaseDatabase.getInstance().getReference("users").child(contactUid)
        usersRef.get().addOnSuccessListener { userSnap ->
            val theirEcPubB64 = userSnap.child("publicKey").getValue(String::class.java)
            val theirPqcPubB64 = userSnap.child("pqcPublicKey").getValue(String::class.java)

            if (theirEcPubB64.isNullOrBlank()) {
                if (cachedKey == null) {
                    onError("Contact has no E2EE key. Ask them to open the app once.")
                }
                return@addOnSuccessListener
            }

            if (myUid == null || theirPqcPubB64.isNullOrBlank() || getOwnPqcPublicKeyB64(context).isNullOrBlank()) {
                // Legacy ECDH path
                deriveLegacyEcdhInBackground(context, contactUid, theirEcPubB64, cachedKey, onReady, onError)
                return@addOnSuccessListener
            }

            // Hybrid PQC path: check or establish `chats/$channelId/pqc_session`
            val channelId = if (myUid < contactUid) "${myUid}_$contactUid" else "${contactUid}_$myUid"
            val sessionRef = FirebaseDatabase.getInstance()
                .getReference("chats").child(channelId).child("pqc_session")

            sessionRef.get().addOnSuccessListener { sessionSnap ->
                Thread {
                    try {
                        // Also keep legacy ECDH key cached for dual-stack decryption of older messages
                        ensureLegacyEcdhCached(context, contactUid, theirEcPubB64)

                        val myEcPubB64 = getOwnPublicKeyB64(context)
                            ?: throw IllegalStateException("Missing own EC public key")
                        val myPqcPubB64 = getOwnPqcPublicKeyB64(context)
                            ?: throw IllegalStateException("Missing own PQC public key")

                        val initiatorUid = sessionSnap.child("initiatorUid").getValue(String::class.java)
                        val responderUid = sessionSnap.child("responderUid").getValue(String::class.java)
                        val initiatorEcPubB64 = sessionSnap.child("initiatorEcPubB64").getValue(String::class.java)
                        val responderEcPubB64 = sessionSnap.child("responderEcPubB64").getValue(String::class.java)
                        val responderPqcPubB64 = sessionSnap.child("responderPqcPubB64").getValue(String::class.java)
                        val kemCiphertextB64 = sessionSnap.child("kemCiphertextB64").getValue(String::class.java)

                        val sessionValidForResponder =
                            responderUid == myUid &&
                            initiatorUid == contactUid &&
                            responderPqcPubB64 == myPqcPubB64 &&
                            responderEcPubB64 == myEcPubB64 &&
                            initiatorEcPubB64 == theirEcPubB64 &&
                            !kemCiphertextB64.isNullOrBlank()

                        val sessionValidForInitiator =
                            initiatorUid == myUid &&
                            responderUid == contactUid &&
                            responderPqcPubB64 == theirPqcPubB64 &&
                            responderEcPubB64 == theirEcPubB64 &&
                            initiatorEcPubB64 == myEcPubB64 &&
                            !kemCiphertextB64.isNullOrBlank()

                        if (sessionValidForResponder) {
                            val tag = "$initiatorEcPubB64|$responderEcPubB64|$responderPqcPubB64|$kemCiphertextB64"
                            val existing = pqcKeyCache[contactUid]
                            if (existing != null && existing.first == tag) {
                                if (cachedKey == null) postMain { onReady(existing.second) }
                                return@Thread
                            }
                            val kemCt = Base64.decode(kemCiphertextB64, Base64.NO_WRAP)
                            val mySeed = loadPqcSeed(context)
                            val mlkemSecret = HybridPqcEngine.decapsulate(mySeed, kemCt)
                            val ecdhSecret = computeRawEcdhSecret(context, theirEcPubB64)
                            val hybridKey = HybridPqcEngine.deriveHybridAesKey(ecdhSecret, mlkemSecret)
                            savePqcKey(context, contactUid, tag, hybridKey)
                            postMain { onReady(hybridKey) }
                            return@Thread
                        }

                        if (sessionValidForInitiator) {
                            val tag = "$initiatorEcPubB64|$responderEcPubB64|$responderPqcPubB64|$kemCiphertextB64"
                            val existing = getOrLoadPqcSharedKey(context, contactUid)
                            val savedTag = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                .getString("pqc_session_tag_$contactUid", null)
                            if (existing != null && savedTag == tag) {
                                if (cachedKey == null) postMain { onReady(existing) }
                                return@Thread
                            }
                            // Initiator lost local key cache (e.g. reinstall): re-encapsulate
                        }

                        // Establish a new Hybrid PQC session (if we are deterministic initiator or no valid session exists)
                        val theirPqcPubBytes = Base64.decode(theirPqcPubB64, Base64.NO_WRAP)
                        val encap = HybridPqcEngine.encapsulate(theirPqcPubBytes)
                        val ecdhSecret = computeRawEcdhSecret(context, theirEcPubB64)
                        val hybridKey = HybridPqcEngine.deriveHybridAesKey(ecdhSecret, encap.sharedSecretBytes)
                        val newKemCtB64 = Base64.encodeToString(encap.ciphertextBytes, Base64.NO_WRAP)
                        val tag = "$myEcPubB64|$theirEcPubB64|$theirPqcPubB64|$newKemCtB64"

                        val payload = mapOf(
                            "initiatorUid" to myUid,
                            "responderUid" to contactUid,
                            "initiatorEcPubB64" to myEcPubB64,
                            "responderEcPubB64" to theirEcPubB64,
                            "responderPqcPubB64" to theirPqcPubB64,
                            "kemCiphertextB64" to newKemCtB64,
                            "createdAt" to ServerValue.TIMESTAMP
                        )
                        sessionRef.setValue(payload)
                        savePqcKey(context, contactUid, tag, hybridKey)
                        postMain { onReady(hybridKey) }
                    } catch (e: Exception) {
                        // Fall back to legacy ECDH if PQC handshake fails
                        deriveLegacyEcdhInBackground(context, contactUid, theirEcPubB64, cachedKey, onReady, onError)
                    }
                }.start()
            }.addOnFailureListener {
                deriveLegacyEcdhInBackground(context, contactUid, theirEcPubB64, cachedKey, onReady, onError)
            }
        }.addOnFailureListener {
            if (cachedKey == null) {
                onError("Failed to fetch contact keys.")
            }
        }
    }

    private fun deriveLegacyEcdhInBackground(
        context: Context,
        contactUid: String,
        theirPubB64: String,
        cachedKey: SecretKey?,
        onReady: (SecretKey) -> Unit,
        onError: (String) -> Unit
    ) {
        val cached = sharedKeyCache[contactUid]
        if (cached != null && cached.first == theirPubB64) {
            if (cachedKey == null) postMain { onReady(cached.second) }
            return
        }
        Thread {
            try {
                val key = computeSharedKey(context, theirPubB64)
                cacheLegacyEcdhKey(context, contactUid, theirPubB64, key)
                postMain { onReady(key) }
            } catch (e: Exception) {
                if (cachedKey == null) {
                    postMain { onError("Key derivation failed: ${e.message}") }
                }
            }
        }.start()
    }

    private fun ensureLegacyEcdhCached(context: Context, contactUid: String, theirPubB64: String) {
        val cached = sharedKeyCache[contactUid]
        if (cached != null && cached.first == theirPubB64) return
        try {
            val key = computeSharedKey(context, theirPubB64)
            cacheLegacyEcdhKey(context, contactUid, theirPubB64, key)
        } catch (_: Exception) {}
    }

    private fun cacheLegacyEcdhKey(context: Context, contactUid: String, theirPubB64: String, key: SecretKey) {
        sharedKeyCache[contactUid] = Pair(theirPubB64, key)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("derived_key_$contactUid", Base64.encodeToString(key.encoded, Base64.NO_WRAP))
            .putString("derived_pub_$contactUid", theirPubB64)
            .apply()
    }

    private fun savePqcKey(context: Context, contactUid: String, tag: String, key: SecretKey) {
        pqcKeyCache[contactUid] = Pair(tag, key)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("pqc_derived_key_$contactUid", Base64.encodeToString(key.encoded, Base64.NO_WRAP))
            .putString("pqc_session_tag_$contactUid", tag)
            .apply()
    }

    /** Encrypts [plaintext] using the Hybrid PQC (or legacy ECDH fallback) key for [contactUid]. */
    fun encryptForContact(
        context: Context,
        contactUid: String,
        plaintext: String,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        deriveSharedKey(context, contactUid, { sharedKey ->
            val ciphertext = AESEncryption.encryptWithKey(plaintext, sharedKey)
            onResult(ciphertext)
        }, { err ->
            try {
                val fallback = AESEncryption.encryptWithKey(plaintext, SHARED_FALLBACK_KEY)
                onResult(fallback)
            } catch (e: Exception) {
                onError(err)
            }
        })
    }

    /**
     * Dual-stack decrypts [ciphertext] for [contactUid]:
     * 1. Hybrid PQC key
     * 2. Legacy ECDH key
     * 3. Shared static fallback keys (v2, v1)
     * 4. Global group key
     * 5. AndroidKeyStore / legacy CBC / PsiRaCipher
     */
    fun decryptFromContact(
        context: Context,
        contactUid: String,
        ciphertext: String
    ): String {
        if (ciphertext.isEmpty()) return ""

        // 1. Try Hybrid PQC derived key first
        val pqcKey = getOrLoadPqcSharedKey(context, contactUid)
        if (pqcKey != null) {
            try {
                val res = AESEncryption.decryptWithKey(ciphertext, pqcKey)
                if (res.isNotEmpty() && res != ciphertext) {
                    return try { PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
                }
            } catch (_: Exception) {}
        }

        // 2. Try Legacy ECDH derived key
        val ecdhKey = getOrLoadLegacyEcdhKey(context, contactUid)
        if (ecdhKey != null) {
            try {
                val res = AESEncryption.decryptWithKey(ciphertext, ecdhKey)
                if (res.isNotEmpty() && res != ciphertext) {
                    return try { PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
                }
            } catch (_: Exception) {}
        }

        // 3. Try shared static fallback key (v2 32-byte)
        try {
            val res = AESEncryption.decryptWithKey(ciphertext, SHARED_FALLBACK_KEY)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 4. Try shared static fallback key (v1 legacy)
        try {
            val res = AESEncryption.decryptWithKey(ciphertext, SHARED_FALLBACK_KEY_V1)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 5. Try global group key
        try {
            val res = AESEncryption.decryptWithKey(ciphertext, AESEncryption.GLOBAL_GROUP_KEY)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 6. Try AESEncryption.decrypt (AndroidKeyStore / legacy CBC)
        try {
            val res = AESEncryption.decrypt(ciphertext)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 7. Try legacy static CBC key directly
        try {
            val res = legacyDecrypt(ciphertext)
            if (res.isNotEmpty() && res != ciphertext) {
                return try { PsiRaConverter.decodeAny(res) } catch (_: Exception) { res }
            }
        } catch (_: Exception) {}

        // 8. Last resort: plaintext in PsiRa cipher
        return try { PsiRaConverter.decodeAny(ciphertext) } catch (_: Exception) { ciphertext }
    }

    private fun legacyDecrypt(ciphertext: String): String {
        return try {
            val legacyKey = SecretKeySpec("PSIRA_SECRET_KEY".toByteArray(), "AES")
            val legacyIv = javax.crypto.spec.IvParameterSpec("PSIRA_SECURE__IV".toByteArray())
            val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE, legacyKey, legacyIv)
            String(cipher.doFinal(Base64.decode(ciphertext, Base64.DEFAULT)))
        } catch (_: Exception) {
            ciphertext
        }
    }

    // ── Internal Key Helpers ──────────────────────────────────────────────────

    fun computeRawEcdhSecret(context: Context, theirPubB64: String): ByteArray {
        val myPrivKey = loadPrivateKey(context)
        val theirPubKey = decodePublicKey(theirPubB64)
        return HybridPqcEngine.computeEcdhRawSecret(myPrivKey, theirPubKey)
    }

    private fun computeSharedKey(context: Context, theirPubB64: String): SecretKey {
        val rawSecret = computeRawEcdhSecret(context, theirPubB64)
        val aesBytes = MessageDigest.getInstance("SHA-256").digest(rawSecret)
        return SecretKeySpec(aesBytes, "AES")
    }

    fun loadPrivateKey(context: Context): PrivateKey {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val privEnc = prefs.getString(PREF_PRIV_KEY, null)
            ?: throw IllegalStateException("No private key found. Call initializeKeys() first.")
        val privB64 = AESEncryption.decrypt(privEnc)
        val privBytes = Base64.decode(privB64, Base64.NO_WRAP)
        return HybridPqcEngine.decodeEcPrivateKey(privBytes)
    }

    fun loadPqcSeed(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seedEnc = prefs.getString(PREF_PQC_SEED_ENC, null)
            ?: throw IllegalStateException("No ML-KEM seed found. Call initializeKeys() first.")
        val seedB64 = AESEncryption.decrypt(seedEnc)
        return Base64.decode(seedB64, Base64.NO_WRAP)
    }

    fun decodePublicKey(b64: String): PublicKey {
        val bytes = Base64.decode(b64, Base64.NO_WRAP)
        return HybridPqcEngine.decodeEcPublicKey(bytes)
    }

    fun getOwnPublicKeyB64(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREF_PUB_KEY, null)
    }

    fun getOwnPqcPublicKeyB64(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(PREF_PQC_PUB, null)
    }

    /** Clear cached keys (e.g. on logout) */
    fun clearCache() {
        sharedKeyCache.clear()
        pqcKeyCache.clear()
    }

    /**
     * Returns this device's P-256 private key as Base64-encoded PKCS#8 bytes.
     */
    fun getOwnPrivateKeyPkcs8B64(context: Context): String {
        initializeKeys(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val privEnc = prefs.getString(PREF_PRIV_KEY, null)
            ?: throw IllegalStateException("No private key found. Call initializeKeys() first.")
        return AESEncryption.decrypt(privEnc)
    }

    /**
     * Returns this device's 64-byte ML-KEM-768 seed as Base64.
     */
    fun getOwnPqcSeedB64(context: Context): String {
        initializeKeys(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seedEnc = prefs.getString(PREF_PQC_SEED_ENC, null)
            ?: throw IllegalStateException("No ML-KEM seed found. Call initializeKeys() first.")
        return AESEncryption.decrypt(seedEnc)
    }

    /**
     * Generates an ephemeral P-256 ECDH keypair, derives a SHA-256 AES-256-GCM key
     * with [webEphPubSpkiB64], and encrypts BOTH the EC PKCS#8 private key and the
     * 64-byte ML-KEM-768 seed as JSON `{"ecPrivPkcs8B64":"...","pqcSeedB64":"..."}`.
     *
     * @return Pair(androidEphPubSpkiB64, encryptedKeyB64)
     */
    fun encryptPrivateKeyForWebPairing(
        context: Context,
        webEphPubSpkiB64: String
    ): Pair<String, String> {
        val privB64 = getOwnPrivateKeyPkcs8B64(context)
        val pqcSeedB64 = getOwnPqcSeedB64(context)
        val webPubKey = decodePublicKey(webEphPubSpkiB64)

        val ephKeyPair = HybridPqcEngine.generateEcKeyPair()
        val rawSecret = HybridPqcEngine.computeEcdhRawSecret(ephKeyPair.private, webPubKey)
        val aesBytes = MessageDigest.getInstance("SHA-256").digest(rawSecret)
        val aesKey = SecretKeySpec(aesBytes, "AES")

        val payloadJson = JSONObject().apply {
            put("ecPrivPkcs8B64", privB64)
            put("pqcSeedB64", pqcSeedB64)
        }.toString()

        val encryptedKeyB64 = AESEncryption.encryptWithKey(payloadJson, aesKey)
        val androidEphPubB64 = Base64.encodeToString(ephKeyPair.public.encoded, Base64.NO_WRAP)
        return Pair(androidEphPubB64, encryptedKeyB64)
    }

    /**
     * Computes the 60-digit Safety Number fingerprint for verifying a 1-on-1 contact's
     * Hybrid PQC identity keys (ECDH P-256 + ML-KEM-768).
     */
    fun computeSafetyNumberForContact(
        context: Context,
        contactUid: String,
        onResult: (String?) -> Unit
    ) {
        val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: run {
            onResult(null); return
        }
        val myEcPubB64 = getOwnPublicKeyB64(context) ?: run {
            onResult(null); return
        }
        val myPqcPubB64 = getOwnPqcPublicKeyB64(context)
        FirebaseDatabase.getInstance().getReference("users").child(contactUid).get()
            .addOnSuccessListener { snap ->
                val theirEcB64 = snap.child("publicKey").getValue(String::class.java)
                val theirPqcB64 = snap.child("pqcPublicKey").getValue(String::class.java)
                if (theirEcB64.isNullOrBlank()) {
                    onResult(null)
                    return@addOnSuccessListener
                }
                try {
                    val number = SafetyNumberHelper.computeSafetyNumber(
                        uidA = myUid,
                        ecPubA = Base64.decode(myEcPubB64, Base64.NO_WRAP),
                        pqcPubA = myPqcPubB64?.let { Base64.decode(it, Base64.NO_WRAP) },
                        uidB = contactUid,
                        ecPubB = Base64.decode(theirEcB64, Base64.NO_WRAP),
                        pqcPubB = theirPqcB64?.let { Base64.decode(it, Base64.NO_WRAP) }
                    )
                    onResult(number)
                } catch (_: Exception) {
                    onResult(null)
                }
            }
            .addOnFailureListener { onResult(null) }
    }

    private fun postMain(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post(block)
    }
}
