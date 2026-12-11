package com.project1.psira.data

import android.content.Context
import com.project1.psira.AESEncryption
import com.project1.psira.ECDHKeyManager
import com.project1.psira.error.PsiRaError
import com.project1.psira.error.PsiRaResult

/**
 * Repository encapsulating encryption and decryption operations with typed [PsiRaResult] errors.
 */
class CryptoRepository {

    fun encryptGlobal(plainText: String): PsiRaResult<String> =
        PsiRaResult.catching(mapper = { AndroidErrorMapper.map(it) }) {
            AESEncryption.encrypt(plainText)
        }

    fun decryptGlobal(cipherText: String): PsiRaResult<String> =
        PsiRaResult.catching(mapper = { PsiRaError.DecryptionFailed(it.message) }) {
            AESEncryption.decrypt(cipherText)
        }

    fun decryptForPeer(context: Context, peerUid: String, cipherText: String): PsiRaResult<String> =
        PsiRaResult.catching(mapper = { AndroidErrorMapper.map(it) }) {
            ECDHKeyManager.decryptFromContact(context, peerUid, cipherText)
        }
}
