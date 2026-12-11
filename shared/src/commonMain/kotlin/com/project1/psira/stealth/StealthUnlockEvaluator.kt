package com.project1.psira.stealth

/**
 * Pure KMP state machine evaluating disguise unlock inputs against app/gate secrets
 * and rate-limiter constraints. Keeps unlock rules identical across Android & Desktop.
 */
object StealthUnlockEvaluator {

    sealed class UnlockOutcome {
        data object UnlockApp : UnlockOutcome()
        data object UnlockGateSettings : UnlockOutcome()
        data class LockedOut(val remainingSeconds: Long) : UnlockOutcome()
        data class FailedAttempt(val justLocked: Boolean, val remainingSeconds: Long) : UnlockOutcome()
        data object Ignored : UnlockOutcome()
    }

    fun evaluate(
        rawInput: String,
        appSecret: String,
        gateSecret: String,
        isLockedOut: Boolean,
        remainingLockoutSeconds: Long,
        onResetAttempts: () -> Unit,
        onRecordFailedAttempt: () -> Boolean,
        getRemainingAfterLock: () -> Long
    ): UnlockOutcome {
        if (isLockedOut) {
            return UnlockOutcome.LockedOut(remainingLockoutSeconds)
        }

        val normalized = rawInput.trim()
        return when {
            appSecret.isNotEmpty() && normalized == appSecret -> {
                onResetAttempts()
                UnlockOutcome.UnlockApp
            }
            gateSecret.isNotEmpty() && normalized == gateSecret -> {
                onResetAttempts()
                UnlockOutcome.UnlockGateSettings
            }
            normalized.isNotEmpty() && rawInput.length <= 30 -> {
                val justLocked = onRecordFailedAttempt()
                val remaining = if (justLocked) getRemainingAfterLock() else 0L
                UnlockOutcome.FailedAttempt(justLocked = justLocked, remainingSeconds = remaining)
            }
            else -> UnlockOutcome.Ignored
        }
    }
}
