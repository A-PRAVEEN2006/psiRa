package com.project1.psira.error

/**
 * Maps generic runtime exceptions to typed [PsiRaError] instances in `:shared`.
 */
object ErrorMapper {
    fun map(throwable: Throwable): PsiRaError {
        val name = throwable::class.simpleName ?: ""
        val msg = throwable.message ?: ""

        return when {
            name.contains("AEADBadTag", ignoreCase = true) ||
                msg.contains("decrypt", ignoreCase = true) ||
                msg.contains("bad tag", ignoreCase = true) ->
                PsiRaError.DecryptionFailed(msg)

            name.contains("KeyPermanentlyInvalidated", ignoreCase = true) ->
                PsiRaError.KeystoreInvalidated(msg)

            name.contains("UnknownHost", ignoreCase = true) ||
                msg.contains("network", ignoreCase = true) ||
                msg.contains("offline", ignoreCase = true) ->
                PsiRaError.NetworkOffline(msg)

            name.contains("Timeout", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) ->
                PsiRaError.RelayTimeout(msg)

            name.contains("Security", ignoreCase = true) ||
                msg.contains("permission", ignoreCase = true) ->
                PsiRaError.P2PPermissionDenied(msg)

            else -> PsiRaError.Unknown(msg.ifBlank { name })
        }
    }
}
