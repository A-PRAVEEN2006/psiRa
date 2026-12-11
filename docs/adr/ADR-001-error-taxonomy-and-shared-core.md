# ADR-001: Shared Core Unification, Standardized Error Taxonomy, and R8 Hardening

- **Status:** Accepted (Implemented in Phases 1–4)
- **Context:** Previously, `:app` did not depend on `:shared`, causing duplicated crypto/converter/model code, silent `catch (_: Exception) {}` blocks, raw exception Toasts, and `isMinifyEnabled = false` in release builds.
- **Decision:**
  1. Wire `:app` to depend on `project(":shared")` and align `:app` to JVM 17.
  2. Delegate `app`'s `PsiraCipher` and `PsiRaConverter` to `:shared` as the single source of truth.
  3. Introduce `PsiRaError` (`PSI-*-*` codes), `PsiRaResult`, `PsiRaLogger` (with redaction), `ErrorMapper` / `AndroidErrorMapper`, and `PsiRaErrorDialogs`.
  4. Extract `StealthUnlockEvaluator` and `UiState` into `:shared` so unlock and 4-state UI rules are unit-tested on JVM.
  5. Re-enable `isMinifyEnabled = true` and `isShrinkResources = true` in `app/build.gradle.kts` with explicit keep rules in `app/proguard-rules.pro`.
- **Consequences:** All modules share one error taxonomy and cipher/converter implementation, protected by automated CI (`.github/workflows/ci.yml`).
