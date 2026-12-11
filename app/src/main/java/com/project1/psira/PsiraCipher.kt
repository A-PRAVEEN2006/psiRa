package com.project1.psira

import com.project1.psira.crypto.PsiraCipher as SharedPsiraCipher

/**
 * Android-package facade delegating to the single-source-of-truth `:shared` [SharedPsiraCipher].
 */
object PsiraCipher {
    fun toAlien(base64: String): String = SharedPsiraCipher.toAlien(base64)
    fun toBase64(alien: String): String = SharedPsiraCipher.toBase64(alien)
    fun padPayload(alien: String, targetSize: Int = 512): String = SharedPsiraCipher.padPayload(alien, targetSize)
    fun unpadPayload(paddedAlien: String): String = SharedPsiraCipher.unpadPayload(paddedAlien)
}
