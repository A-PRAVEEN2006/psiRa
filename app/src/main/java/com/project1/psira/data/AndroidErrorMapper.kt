package com.project1.psira.data

import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.database.DatabaseException
import com.project1.psira.error.ErrorMapper
import com.project1.psira.error.PsiRaError

/**
 * Android-specific exception mapper extending `:shared` [ErrorMapper] with
 * Firebase and Android Keystore/Service exception handling.
 */
object AndroidErrorMapper {
    fun map(throwable: Throwable): PsiRaError {
        return when (throwable) {
            is FirebaseAuthException -> PsiRaError.SessionExpired(throwable.message)
            is DatabaseException -> PsiRaError.ServerSyncFailed(throwable.message)
            else -> {
                val cls = throwable.javaClass.name
                if (cls.contains("ForegroundServiceStartNotAllowedException") ||
                    cls.contains("BackgroundServiceStartNotAllowedException")
                ) {
                    PsiRaError.BackgroundServiceRestricted(throwable.message)
                } else {
                    ErrorMapper.map(throwable)
                }
            }
        }
    }
}
