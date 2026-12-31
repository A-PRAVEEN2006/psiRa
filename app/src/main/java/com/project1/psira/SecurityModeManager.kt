package com.project1.psira

import android.content.Context
import androidx.core.content.edit

enum class SecurityMode(
    val id: String,
    val displayName: String,
    val description: String
) {
    STANDARD(
        id = "STANDARD",
        displayName = "Normal",
        description = "Direct launch, psiRa logo, full Hybrid PQC encryption, no guise"
    ),
    STEALTH(
        id = "STEALTH",
        displayName = "Stealth",
        description = "Disguised icon & app guise, masked notifications, screenshots blocked"
    ),
    FORTRESS(
        id = "FORTRESS",
        displayName = "Fortress",
        description = "Stealth guise + Tor proxy, instant background lock & blocked screenshots"
    );

    companion object {
        fun fromId(id: String?): SecurityMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: STANDARD
    }
}

object SecurityModeManager {

    private const val PREFS_NAME = "PsiRaPrefs"
    private const val KEY_SECURITY_MODE = "SECURITY_MODE"
    private const val KEY_AUTO_LOCK_BG = "AUTO_LOCK_ON_BACKGROUND"

    fun getMode(context: Context): SecurityMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SECURITY_MODE, null)
        if (saved != null) {
            return SecurityMode.fromId(saved)
        }
        // Existing users with CLOAK_TYPE default to STEALTH; fresh installs default to STANDARD
        return if (prefs.contains("CLOAK_TYPE")) SecurityMode.STEALTH else SecurityMode.STANDARD
    }

    fun ensureInitialized(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasSavedMode = prefs.contains(KEY_SECURITY_MODE)
        val mode = getMode(context)
        if (!hasSavedMode) {
            prefs.edit { putString(KEY_SECURITY_MODE, mode.id) }
        }
        if (mode == SecurityMode.STANDARD) {
            AliasManager.applyStandardLauncher(context)
            NotificationHelper.setCamouflageEnabled(context, false)
        } else {
            val cloak = prefs.getString("CLOAK_TYPE", "CLOCK") ?: "CLOCK"
            AliasManager.applyCloak(context, cloak)
        }
    }

    fun applyMode(context: Context, mode: SecurityMode) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_SECURITY_MODE, mode.id) }

        when (mode) {
            SecurityMode.STANDARD -> {
                AliasManager.applyStandardLauncher(context)
                NotificationHelper.setCamouflageEnabled(context, false)
                ScreenSecurityHelper.setScreenshotsAllowed(context, true)
                prefs.edit {
                    putBoolean("DOUBLE_LAYER", false)
                    putBoolean("TOR_MODE", false)
                    putBoolean(KEY_AUTO_LOCK_BG, false)
                }
            }
            SecurityMode.STEALTH -> {
                val cloak = prefs.getString("CLOAK_TYPE", "CLOCK") ?: "CLOCK"
                AliasManager.applyCloak(context, cloak)
                NotificationHelper.setCamouflageEnabled(context, true)
                ScreenSecurityHelper.setScreenshotsAllowed(context, false)
                prefs.edit {
                    putBoolean("DOUBLE_LAYER", true)
                    putBoolean(KEY_AUTO_LOCK_BG, false)
                }
            }
            SecurityMode.FORTRESS -> {
                val cloak = prefs.getString("CLOAK_TYPE", "CLOCK") ?: "CLOCK"
                AliasManager.applyCloak(context, cloak)
                NotificationHelper.setCamouflageEnabled(context, true)
                ScreenSecurityHelper.setScreenshotsAllowed(context, false)
                prefs.edit {
                    putBoolean("DOUBLE_LAYER", true)
                    putBoolean("TOR_MODE", true)
                    putBoolean(KEY_AUTO_LOCK_BG, true)
                }
            }
        }
    }

    fun isFortressAutoLockEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = getMode(context)
        return mode == SecurityMode.FORTRESS ||
            (mode == SecurityMode.STEALTH && prefs.getBoolean(KEY_AUTO_LOCK_BG, false))
    }
}
