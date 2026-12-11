package com.project1.psira.state

import com.project1.psira.error.PsiRaError

/**
 * Connection & security posture indicator shown in the UI top bar.
 */
enum class SyncStatus {
    E2EE_VERIFIED,
    OFFLINE_P2P,
    SYNC_PAUSED
}

/**
 * Standard 4-state UI contract for all PsiRa screens (Android & Desktop).
 * Eliminates blank screens, silent failures, and ad-hoc loading flags.
 */
sealed class UiState<out T> {
    data object Loading : UiState<Nothing>()
    data class Empty(val message: String, val actionLabel: String? = null) : UiState<Nothing>()
    data class Ready<out T>(
        val data: T,
        val syncStatus: SyncStatus = SyncStatus.E2EE_VERIFIED
    ) : UiState<T>()
    data class Error(val error: PsiRaError) : UiState<Nothing>()
}
