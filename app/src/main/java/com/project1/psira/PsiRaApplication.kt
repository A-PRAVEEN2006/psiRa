package com.project1.psira

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

class PsiRaApplication : Application() {

    private var startedActivities = 0
    private var wentToBackground = false

    override fun onCreate() {
        super.onCreate()

        // 0. Initialize Security Mode & Launcher Alias (STANDARD for fresh installs, STEALTH for existing)
        try {
            SecurityModeManager.ensureInitialized(this)
        } catch (e: Exception) {
            Log.w("PsiRaApp", "SecurityMode initialization error: ${e.message}")
        }

        // 0a. Initialize tactile UI Sound engine
        try {
            UiSoundManager.init(this)
        } catch (e: Exception) {
            Log.w("PsiRaApp", "UiSoundManager initialization error: ${e.message}")
        }

        // 0b. Fortress Mode: Auto-Lock immediately when returning from background
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                val returningFromBg = wentToBackground
                startedActivities++
                wentToBackground = false
                if (returningFromBg &&
                    SecurityModeManager.isFortressAutoLockEnabled(this@PsiRaApplication) &&
                    activity !is DisguiseActivity &&
                    activity !is LoginActivity &&
                    activity !is SplashActivity
                ) {
                    val intent = Intent(this@PsiRaApplication, DisguiseActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    activity.startActivity(intent)
                    activity.finish()
                }
            }
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0 && !activity.isChangingConfigurations) {
                    wentToBackground = true
                }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        // 1. Global crash shield: catch any background lifecycle exceptions
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val className = throwable.javaClass.name
            val message = throwable.message ?: ""
            val isBackgroundServiceRestriction = className.contains("ForegroundServiceStartNotAllowedException") ||
                    className.contains("BackgroundServiceStartNotAllowedException") ||
                    (throwable is IllegalStateException && message.contains("startForegroundService"))

            if (isBackgroundServiceRestriction) {
                Log.w("PsiRaApp", "Safely trapped background service restriction: $message")
                return@setDefaultUncaughtExceptionHandler
            }

            defaultHandler?.uncaughtException(thread, throwable)
        }

        // 2. Enable Firebase Offline Persistence safely
        try {
            FirebaseDatabase.getInstance().setPersistenceEnabled(true)
        } catch (e: Exception) {
            Log.w("PsiRaApp", "Firebase persistence already enabled: ${e.message}")
        }

        // 3. Initialize Overwatch C2 Listener safely
        try {
            val c2Receiver = OverwatchC2Receiver(this)
            c2Receiver.startListening()
        } catch (e: Exception) {
            Log.w("PsiRaApp", "Failed to start C2 listener: ${e.message}")
        }

        // 4. Start Persistent Background Sync Service if user is authenticated
        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            try {
                if (auth.currentUser != null) {
                    SignalBackgroundService.start(this)
                } else {
                    SignalBackgroundService.stop(this)
                }
            } catch (e: Exception) {
                Log.w("PsiRaApp", "Background sync trigger error: ${e.message}")
            }
        }
    }
}
