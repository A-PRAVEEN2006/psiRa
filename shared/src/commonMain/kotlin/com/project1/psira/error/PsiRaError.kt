package com.project1.psira.error

/**
 * Standardized error taxonomy for PsiRa across Android, Desktop, and Shared modules.
 * Every failure produces a unique [code], a human-readable [userMessage], and an
 * actionable [recoveryHint] so users never see silent failures or raw stack traces.
 */
sealed class PsiRaError(
    val code: String,
    val title: String,
    val userMessage: String,
    val recoveryHint: String,
    val recoverable: Boolean = true,
    val causeMessage: String? = null
) {
    // --- Authentication & Access ---
    class SessionExpired(cause: String? = null) : PsiRaError(
        code = "PSI-AUTH-001",
        title = "Session Expired",
        userMessage = "Your session has expired or your credentials are no longer valid.",
        recoveryHint = "Sign in again to resume encrypted messaging.",
        recoverable = true,
        causeMessage = cause
    )

    class BiometricFailed(cause: String? = null) : PsiRaError(
        code = "PSI-AUTH-002",
        title = "Biometric Unlock Failed",
        userMessage = "Biometric authentication was cancelled or is unavailable on this device.",
        recoveryHint = "Use your backup PIN or passphrase to unlock.",
        recoverable = true,
        causeMessage = cause
    )

    class AccountRestricted(cause: String? = null) : PsiRaError(
        code = "PSI-AUTH-003",
        title = "Account Restricted",
        userMessage = "This account has been restricted by your network administrator.",
        recoveryHint = "Contact your administrator if you believe this is a mistake.",
        recoverable = false,
        causeMessage = cause
    )

    // --- Cryptography & Key Management ---
    class PeerKeyMissing(peerId: String? = null, cause: String? = null) : PsiRaError(
        code = "PSI-CRYPTO-001",
        title = "Encryption Key Pending",
        userMessage = "Waiting for this contact's public encryption key${if (peerId != null) " ($peerId)" else ""}.",
        recoveryHint = "Ask your contact to open PsiRa once, then tap Retry.",
        recoverable = true,
        causeMessage = cause
    )

    class DecryptionFailed(cause: String? = null) : PsiRaError(
        code = "PSI-CRYPTO-002",
        title = "Message Decryption Failed",
        userMessage = "Unable to decrypt this payload due to a key mismatch or corrupted data.",
        recoveryHint = "Tap Re-sync Keys to refresh your ECDH session key.",
        recoverable = true,
        causeMessage = cause
    )

    class KeystoreInvalidated(cause: String? = null) : PsiRaError(
        code = "PSI-CRYPTO-003",
        title = "Device Security Key Changed",
        userMessage = "Your device's hardware keystore key was invalidated.",
        recoveryHint = "Re-authenticate to regenerate your local vault encryption key.",
        recoverable = true,
        causeMessage = cause
    )

    class StegoFailed(cause: String? = null) : PsiRaError(
        code = "PSI-CRYPTO-004",
        title = "Steganography Error",
        userMessage = "Could not embed or extract hidden data from the selected image.",
        recoveryHint = "Ensure the image is an uncompressed PNG/BMP and the passphrase is correct.",
        recoverable = true,
        causeMessage = cause
    )

    // --- Network & Relays ---
    class NetworkOffline(cause: String? = null) : PsiRaError(
        code = "PSI-NET-001",
        title = "Connection Offline",
        userMessage = "No internet connection detected. Cloud sync is paused.",
        recoveryHint = "Messages will send when reconnected, or switch to Spectre Offline P2P.",
        recoverable = true,
        causeMessage = cause
    )

    class RelayTimeout(cause: String? = null) : PsiRaError(
        code = "PSI-NET-002",
        title = "Relay Node Timeout",
        userMessage = "The PocketBase or Tor relay did not respond in time.",
        recoveryHint = "Check your relay/Tor settings and try again.",
        recoverable = true,
        causeMessage = cause
    )

    class ServerSyncFailed(cause: String? = null) : PsiRaError(
        code = "PSI-NET-003",
        title = "Sync Failed",
        userMessage = "Could not synchronize data with the server.",
        recoveryHint = "Check your connection and tap Retry.",
        recoverable = true,
        causeMessage = cause
    )

    // --- Offline P2P (Bluetooth / Wi-Fi Direct / Spectre) ---
    class P2PPermissionDenied(cause: String? = null) : PsiRaError(
        code = "PSI-P2P-001",
        title = "Nearby Permission Required",
        userMessage = "Bluetooth or Nearby Devices permission is required for offline P2P chat.",
        recoveryHint = "Grant Nearby Devices permission in App Settings.",
        recoverable = true,
        causeMessage = cause
    )

    class P2PTransportFailed(cause: String? = null) : PsiRaError(
        code = "PSI-P2P-002",
        title = "P2P Link Interrupted",
        userMessage = "Lost direct connection with the nearby peer.",
        recoveryHint = "Move closer to the peer and tap Reconnect.",
        recoverable = true,
        causeMessage = cause
    )

    // --- Media Vault & Storage ---
    class VaultAccessFailed(cause: String? = null) : PsiRaError(
        code = "PSI-VAULT-001",
        title = "Vault Error",
        userMessage = "Could not read or decrypt the selected vault item.",
        recoveryHint = "Verify available device storage and try unlocking the vault again.",
        recoverable = true,
        causeMessage = cause
    )

    // --- WebRTC Calls ---
    class CallSetupFailed(cause: String? = null) : PsiRaError(
        code = "PSI-CALL-001",
        title = "Call Connection Failed",
        userMessage = "Could not establish an encrypted peer-to-peer call.",
        recoveryHint = "Check your network/firewall and try calling again.",
        recoverable = true,
        causeMessage = cause
    )

    // --- Background Services & OS Restrictions ---
    class BackgroundServiceRestricted(cause: String? = null) : PsiRaError(
        code = "PSI-SVC-001",
        title = "Background Sync Restricted",
        userMessage = "Android battery optimization paused background message sync.",
        recoveryHint = "Allow unrestricted battery usage in Settings for instant notifications.",
        recoverable = true,
        causeMessage = cause
    )

    // --- Input Validation ---
    class ValidationFailed(field: String, reason: String) : PsiRaError(
        code = "PSI-VAL-001",
        title = "Invalid Input",
        userMessage = "$field: $reason",
        recoveryHint = "Correct the highlighted field and try again.",
        recoverable = true
    )

    // --- Rate Limiting ---
    class RateLimited(cause: String? = null) : PsiRaError(
        code = "PSI-SEC-001",
        title = "Too Many Requests",
        userMessage = "Action temporarily throttled for your security.",
        recoveryHint = "Wait a few seconds before trying again.",
        recoverable = true,
        causeMessage = cause
    )

    // --- Fallback ---
    class Unknown(cause: String? = null) : PsiRaError(
        code = "PSI-UNKNOWN-001",
        title = "Unexpected Error",
        userMessage = "An unexpected error occurred while processing your request.",
        recoveryHint = "Please retry. If the issue persists, share code PSI-UNKNOWN-001.",
        recoverable = true,
        causeMessage = cause
    )

    fun formatForUser(): String = "[$code] $userMessage\n$recoveryHint"
}
