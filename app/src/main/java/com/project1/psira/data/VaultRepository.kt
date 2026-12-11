package com.project1.psira.data

import android.content.Context
import android.net.Uri
import com.project1.psira.MediaVaultManager
import com.project1.psira.VaultMediaItem
import com.project1.psira.error.PsiRaError
import com.project1.psira.error.PsiRaResult

/**
 * Repository for encrypted Media Vault operations returning structured [PsiRaResult].
 */
class VaultRepository {

    fun importMedia(context: Context, uri: Uri, mimeType: String): PsiRaResult<VaultMediaItem> {
        if (!mimeType.startsWith("image/") && !mimeType.startsWith("video/")) {
            return PsiRaResult.Failure(
                PsiRaError.ValidationFailed("Media Type", "Only image and video files are supported in Vault.")
            )
        }
        return PsiRaResult.catching(mapper = { PsiRaError.VaultAccessFailed(it.message) }) {
            MediaVaultManager.importMedia(context, uri, mimeType)
        }
    }

    fun exportToGallery(context: Context, item: VaultMediaItem): PsiRaResult<Unit> {
        return try {
            val ok = MediaVaultManager.exportToGallery(context, item)
            if (ok) PsiRaResult.Success(Unit)
            else PsiRaResult.Failure(PsiRaError.VaultAccessFailed("MediaStore export returned false"))
        } catch (t: Throwable) {
            PsiRaResult.Failure(PsiRaError.VaultAccessFailed(t.message))
        }
    }
}
