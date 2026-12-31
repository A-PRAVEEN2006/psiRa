# psiRa v4.2.0 | Secure Communication Network

psiRa is a cross-platform privacy-focused communication suite featuring **Hybrid Post-Quantum Encryption (ECDH P-256 + FIPS 203 ML-KEM-768)**, stealth/disguise modes, offline mesh messaging, encrypted WebRTC calls, and private local vaults across **Android** and **Web**.

## Architecture

| Module | Stack | Purpose |
| :--- | :--- | :--- |
| `:app` | Kotlin, Android (API 26–34, JVM 17), Material, WebRTC, BouncyCastle | Android app (chat, calls, stealth disguises, media/notes vaults, Spectre mesh, FaceFeed) |
| `:shared` | Kotlin Multiplatform (JVM 17) | Single source of truth for `PsiraCipher`, `PsiRaConverter`, `SymmetricRatchet`, models, `StealthUnlockEvaluator`, `UiState`, and `PsiRaError` (`PSI-*-*`) taxonomy |
| `web/` | React, TypeScript, Vite, `@noble/post-quantum` | Companion psiRa Web App with QR device pairing, Hybrid PQC chat, WebRTC calls, and Zolio-style Notes Vault |
| `functions/` | Firebase Cloud Functions v2 (Node.js) | `approveWebLogin` custom-token pairing & `getTurnCredentials` short-lived TURN REST credentials |
| `admin/` | HTML/JS | Overwatch C2 & moderation console |

## Key Features

- **Hybrid Post-Quantum E2EE**: ECDH P-256 + ML-KEM-768 (FIPS 203) combined via HKDF-SHA256 (`psiRa-hybrid-pqc-v1`) with AES-256-GCM.
- **Safety Numbers & TOFU Key-Change Detection**: Canonical 60-digit fingerprints & QR verification payloads matching across Android and Web.
- **Per-Group PQC Key Wrapping & Rotation**: `GroupKeyManager.rotateGroupKey()` rotates 256-bit group keys and clears removed members.
- **Stealth & Disguise Modes**: Normal and Stealth modes, app icon cloaks (Clock, Calculator, Pulse Games), panic wipe, exponential lockout, and face-down flip lock.
- **Offline P2P & Spectre Mesh**: Bluetooth/Nearby/Wi-Fi Direct chat and ordered store-and-forward Dead Drop relay with TTL expiration, SHA-256 deduplication, and hop limits.
- **Encrypted WebRTC Calls**: Voice and video calls with Firebase signaling, STUN/TURN support, and short-lived TURN credential endpoint.
- **Private Media & Notes Vaults**: Keystore-backed encrypted local media viewer (Media3 ExoPlayer) and encrypted paper-style Notes Vault.
- **Steganography & FaceFeed**: Carrier PNG/BMP steganography, expanding comms capsule, Secure Terminal UI, and per-message PsiRa encoding toggle.

## Development & Testing

```bash
# Run shared KMP unit tests
./gradlew :shared:jvmTest --console=plain

# Run Android unit tests
./gradlew :app:testDebugUnitTest --console=plain

# Build Android debug APK (requires app/google-services.json)
./gradlew :app:assembleDebug --console=plain

# Run Web tests and build
cd web && npm test && npm run build
```

See [docs/FEATURE_REGISTRY.md](docs/FEATURE_REGISTRY.md) and [docs/SECURITY_HARDENING_CHECKLIST.md](docs/SECURITY_HARDENING_CHECKLIST.md) for invariants and live deployment hardening steps.

## License

Proprietary — **All Rights Reserved**. See [LICENSE](LICENSE) for details.

---
© 2026 PRIME X Stealth Security Division. All rights reserved.
