package com.project1.psira.util

/**
 * Global brute-force rate limiter for all disguise unlock attempts.
 *
 * Desktop port: uses System.currentTimeMillis() instead of Android's
 * SystemClock.elapsedRealtime(), and stores state in a properties file
 * instead of SharedPreferences.
 */
object RateLimiter {

    /** Maximum consecutive failed attempts before a cooldown is triggered. */
    const val MAX_ATTEMPTS = 5

    /** Base lockout duration in ms (30 seconds). Doubles per escalation tier. */
    private const val BASE_LOCKOUT_MS = 30_000L

    /** Maximum backoff tier — gives: 30s → 60s → 120s → 240s (4 minutes cap). */
    private const val MAX_TIER = 3

    // In-memory state (persisted to disk on change)
    private var failCount = 0
    private var lastFailTime = 0L
    private var tier = 0
    private var stateFile: java.io.File? = null

    fun initialize(dataDir: java.io.File) {
        stateFile = java.io.File(dataDir, "rate_limiter.dat")
        loadState()
    }

    fun isLockedOut(): Boolean {
        if (failCount < MAX_ATTEMPTS) return false

        val now = System.currentTimeMillis()
        val lockoutMs = lockoutDurationMs(tier)
        val elapsed = now - lastFailTime

        return if (elapsed in 0 until lockoutMs) {
            true
        } else {
            failCount = 0
            saveState()
            false
        }
    }

    fun getRemainingLockoutSeconds(): Long {
        val now = System.currentTimeMillis()
        val elapsed = now - lastFailTime
        val duration = lockoutDurationMs(tier)
        return if (elapsed in 0 until duration) {
            maxOf(0L, (duration - elapsed) / 1000L)
        } else {
            0L
        }
    }

    fun recordFailedAttempt(): Boolean {
        failCount++
        lastFailTime = System.currentTimeMillis()
        saveState()

        return if (failCount >= MAX_ATTEMPTS) {
            tier = minOf(tier + 1, MAX_TIER)
            saveState()
            true
        } else {
            false
        }
    }

    fun remainingAttempts(): Int {
        return maxOf(0, MAX_ATTEMPTS - failCount)
    }

    fun resetAttempts() {
        failCount = 0
        tier = 0
        lastFailTime = 0L
        saveState()
    }

    private fun lockoutDurationMs(tier: Int): Long =
        BASE_LOCKOUT_MS * (1L shl tier.coerceIn(0, MAX_TIER))

    private fun loadState() {
        val file = stateFile ?: return
        if (!file.exists()) return
        try {
            val lines = file.readLines()
            if (lines.size >= 3) {
                failCount = lines[0].toIntOrNull() ?: 0
                lastFailTime = lines[1].toLongOrNull() ?: 0L
                tier = lines[2].toIntOrNull() ?: 0
            }
        } catch (_: Exception) {}
    }

    private fun saveState() {
        val file = stateFile ?: return
        try {
            file.parentFile?.mkdirs()
            file.writeText("$failCount\n$lastFailTime\n$tier\n")
        } catch (_: Exception) {}
    }
}
