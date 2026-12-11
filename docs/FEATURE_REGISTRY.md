# PsiRa Feature Registry (Anti-Amnesia Matrix)

> **Rule for Developers & AI Agents:** Before modifying any feature below, read its entry points and invariants. After modifying, run the required test & build gates.

| ID | Feature | Android Entry Points | Shared / Desktop Modules | Key Invariants (Must Not Break) |
| :--- | :--- | :--- | :--- | :--- |
| **FEAT-01** | Cloud E2EE Chat & Groups | `ChatsActivity`, `ChatActivity`, `DirectChatActivity`, `GroupsActivity` | `:shared` (`PsiraCipher`, `PsiRaConverter`, `Message`, `Group`), `:desktop` (`ChatScreen`) | Multi-era decoding (`decodeAny`), ECDH + AES-GCM encryption, burn-on-read, swipe reply |
| **FEAT-02** | Offline P2P & Spectre Mesh | `SpectreNodeService`, `DirectChatActivity`, `NexusLinkActivity` | `:shared` (`SpectreMessage`), `jmdns` | Nearby/BT permissions mapped to `PSI-P2P-001` |
| **FEAT-03** | Encrypted WebRTC Calls | `CallActivity`, `CallManager`, `CallService`, `CallHistoryActivity`, `WebRTCClient` | — | Voice: Firebase signaling + Google STUN; Video: Firebase signaling + Oracle STUN/TURN (`132.226.120.167:3478`); `PSI-CALL-001` on ICE/signaling failure; Stream-WebRTC ProGuard rules preserved |
| **FEAT-04** | Private Media Vault | `VaultActivity`, `MediaVaultActivity`, `MediaVaultViewerActivity`, `VaultRepository` | `:shared` (`VaultMediaItem`) | Encrypted import/export via `MediaVaultCipher`, errors via `PSI-VAULT-001` |
| **FEAT-05** | Disguise / Cloak Modes | `DisguiseActivity`, `LauncherClock`, `DisguiseStudioHelper` | `:shared` (`StealthUnlockEvaluator`, `StealthManager`, `RateLimiter`) | Panic code wipe, 5-attempt exponential lockout, face-down flip lock |
| **FEAT-06** | Steganography | `StegActivity`, `StegoHelper` | `:shared` (`desktopMain/crypto/StegoHelper`) | Carrier capacity & PNG/BMP validation |
| **FEAT-07** | Overwatch C2 & Banning | `OverwatchC2Receiver`, `AccountBannedActivity`, `BaseActivity` | `admin/index.html` | Restricted accounts map to `PSI-AUTH-003` |
| **FEAT-08** | Dynamic Themes & Styles | `VisualThemesActivity`, `ThemeStudioHelper`, `DynamicThemeEngine` | `:desktop` (`Theme.kt`) | Theme changes propagate without losing active session state |
| **FEAT-09** | Secure Notes & Diary | `SecureNotesActivity`, `NoteEditorActivity` | `:shared` (`Note`), `:desktop` (`NotesVaultScreen`) | Local encrypted persistence |
| **FEAT-10** | Standardized Error UX | `PsiRaErrorDialogs`, `AndroidErrorMapper` | `:shared` (`PsiRaError`, `PsiRaResult`, `PsiRaLogger`, `ErrorMapper`) | All user-facing errors display `[PSI-*-*]` code + recovery hint |
