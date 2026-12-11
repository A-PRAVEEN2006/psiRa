package com.project1.psira

import com.project1.psira.converter.PsiRaConverter as SharedPsiRaConverter

/**
 * Android-package facade delegating to the single-source-of-truth `:shared` [SharedPsiRaConverter].
 */
object PsiRaConverter {
    fun encode(text: String): String = SharedPsiRaConverter.encode(text)
    fun decode(text: String): String = SharedPsiRaConverter.decode(text)
    fun decodeAny(text: String): String = SharedPsiRaConverter.decodeAny(text)
}
