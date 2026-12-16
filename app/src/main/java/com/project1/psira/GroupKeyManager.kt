package com.project1.psira

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Manages per-group 256-bit AES-GCM keys wrapped per member using Hybrid PQC
 * (ECDH P-256 + ML-KEM-768 + HKDF-SHA256) at `groups/$groupId/keys/$memberUid`,
 * with automatic fallback to legacy ECDH wrapping and [AESEncryption.GLOBAL_GROUP_KEY].
 */
object GroupKeyManager {

    private const val PREFS_NAME = "PsiRaE2EEPrefs"
    private val groupKeyCache = HashMap<String, SecretKey>()

    fun getCachedGroupKey(context: Context, groupId: String): SecretKey? {
        groupKeyCache[groupId]?.let { return it }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encB64 = prefs.getString("group_key_enc_$groupId", null) ?: return null
        return try {
            val rawB64 = AESEncryption.decrypt(encB64)
            val rawBytes = Base64.decode(rawB64, Base64.NO_WRAP)
            if (rawBytes.size == 32) {
                SecretKeySpec(rawBytes, "AES").also { groupKeyCache[groupId] = it }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun saveGroupKey(context: Context, groupId: String, keyBytes: ByteArray): SecretKey {
        val key = SecretKeySpec(keyBytes, "AES")
        groupKeyCache[groupId] = key
        val rawB64 = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val encB64 = AESEncryption.encrypt(rawB64)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("group_key_enc_$groupId", encB64)
            .apply()
        return key
    }

    /**
     * Fetches and unwraps the per-group 256-bit key for [groupId] from
     * `groups/$groupId/keys/$myUid`. If no key exists yet for the group,
     * generates a fresh 32-byte key and wraps it for the current user.
     */
    fun getOrFetchGroupKey(
        context: Context,
        groupId: String,
        onReady: (SecretKey) -> Unit
    ) {
        getCachedGroupKey(context, groupId)?.let { onReady(it) }

        val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val keysRef = FirebaseDatabase.getInstance()
            .getReference("groups").child(groupId).child("keys")

        keysRef.child(myUid).get().addOnSuccessListener { snap ->
            if (snap.exists()) {
                Thread {
                    try {
                        val wrappedKeyB64 = snap.child("wrappedKeyB64").getValue(String::class.java)
                            ?: return@Thread
                        val senderEcPubB64 = snap.child("senderEcPubB64").getValue(String::class.java)
                            ?: return@Thread
                        val kemCtB64 = snap.child("kemCiphertextB64").getValue(String::class.java)
                        val version = snap.child("version").getValue(String::class.java) ?: "ecdh-v1"

                        val ecdhSecret = ECDHKeyManager.computeRawEcdhSecret(context, senderEcPubB64)
                        val wrappingKeyBytes = if (version == "pqc-v1" && !kemCtB64.isNullOrBlank()) {
                            val mySeed = ECDHKeyManager.loadPqcSeed(context)
                            val mlkemSecret = HybridPqcEngine.decapsulate(
                                mySeed,
                                Base64.decode(kemCtB64, Base64.NO_WRAP)
                            )
                            HybridPqcEngine.deriveHybridAesKeyBytes(ecdhSecret, mlkemSecret)
                        } else {
                            MessageDigest.getInstance("SHA-256").digest(ecdhSecret)
                        }

                        val rawGroupKey = HybridPqcEngine.decryptAesGcm(
                            Base64.decode(wrappedKeyB64, Base64.NO_WRAP),
                            wrappingKeyBytes
                        )
                        if (rawGroupKey.size == 32) {
                            val key = saveGroupKey(context, groupId, rawGroupKey)
                            Handler(Looper.getMainLooper()).post { onReady(key) }
                        }
                    } catch (_: Exception) {
                        // Fall back to cached or legacy GLOBAL_GROUP_KEY
                    }
                }.start()
            } else {
                // Check if group already has keys for other members; only initialize if empty
                keysRef.get().addOnSuccessListener { allKeysSnap ->
                    if (!allKeysSnap.exists()) {
                        Thread {
                            try {
                                val newGroupKey = ByteArray(32).apply { SecureRandom().nextBytes(this) }
                                val key = saveGroupKey(context, groupId, newGroupKey)
                                wrapGroupKeyForMemberSync(context, groupId, myUid, newGroupKey)
                                Handler(Looper.getMainLooper()).post { onReady(key) }
                            } catch (_: Exception) {}
                        }.start()
                    }
                }
            }
        }
    }

    /**
     * Wraps the group's 256-bit key for [memberUid] at `groups/$groupId/keys/$memberUid`
     * using Hybrid PQC if the member has `pqcPublicKey`, or legacy ECDH otherwise.
     */
    fun wrapGroupKeyForMember(
        context: Context,
        groupId: String,
        memberUid: String
    ) {
        val cached = getCachedGroupKey(context, groupId)
        if (cached != null) {
            Thread {
                try {
                    wrapGroupKeyForMemberSync(context, groupId, memberUid, cached.encoded)
                } catch (_: Exception) {}
            }.start()
        } else {
            getOrFetchGroupKey(context, groupId) { key ->
                Thread {
                    try {
                        wrapGroupKeyForMemberSync(context, groupId, memberUid, key.encoded)
                    } catch (_: Exception) {}
                }.start()
            }
        }
    }

    private fun wrapGroupKeyForMemberSync(
        context: Context,
        groupId: String,
        memberUid: String,
        rawGroupKey32: ByteArray
    ) {
        val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val myEcPubB64 = ECDHKeyManager.getOwnPublicKeyB64(context) ?: return

        val userRef = FirebaseDatabase.getInstance().getReference("users").child(memberUid)
        userRef.get().addOnSuccessListener { userSnap ->
            val theirEcPubB64 = userSnap.child("publicKey").getValue(String::class.java) ?: return@addOnSuccessListener
            val theirPqcPubB64 = userSnap.child("pqcPublicKey").getValue(String::class.java)

            Thread {
                try {
                    val ecdhSecret = ECDHKeyManager.computeRawEcdhSecret(context, theirEcPubB64)
                    val payload = HashMap<String, Any>()
                    payload["senderUid"] = myUid
                    payload["senderEcPubB64"] = myEcPubB64
                    payload["createdAt"] = ServerValue.TIMESTAMP

                    val wrappingKeyBytes: ByteArray
                    if (!theirPqcPubB64.isNullOrBlank()) {
                        val encap = HybridPqcEngine.encapsulate(
                            Base64.decode(theirPqcPubB64, Base64.NO_WRAP)
                        )
                        wrappingKeyBytes = HybridPqcEngine.deriveHybridAesKeyBytes(
                            ecdhSecret,
                            encap.sharedSecretBytes
                        )
                        payload["kemCiphertextB64"] = Base64.encodeToString(encap.ciphertextBytes, Base64.NO_WRAP)
                        payload["version"] = "pqc-v1"
                    } else {
                        wrappingKeyBytes = MessageDigest.getInstance("SHA-256").digest(ecdhSecret)
                        payload["version"] = "ecdh-v1"
                    }

                    val wrapped = HybridPqcEngine.encryptAesGcm(rawGroupKey32, wrappingKeyBytes)
                    payload["wrappedKeyB64"] = Base64.encodeToString(wrapped, Base64.NO_WRAP)

                    FirebaseDatabase.getInstance()
                        .getReference("groups").child(groupId).child("keys").child(memberUid)
                        .setValue(payload)
                } catch (_: Exception) {}
            }.start()
        }
    }

    fun clearCache() {
        groupKeyCache.clear()
    }
}
