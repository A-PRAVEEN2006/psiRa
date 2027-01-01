package com.project1.psira

import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import java.util.concurrent.atomic.AtomicBoolean

class SplashActivity : AppCompatActivity() {

    companion object {
        // Prevent the intro from replaying unnecessarily within the same process session
        private val hasPlayedThisProcess = AtomicBoolean(false)
    }

    private var splashVideo: VideoView? = null
    private var hasNavigated = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val safetyTimeoutRunnable = Runnable { navigateNext() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.TETHER_BUILD && !isTaskRoot) {
            finish()
            return
        }
        SecurityModeManager.ensureInitialized(this)
        if (SecurityModeManager.getMode(this) != SecurityMode.STANDARD) {
            startActivity(Intent(this, DisguiseActivity::class.java))
            finish()
            return
        }
        ScreenSecurityHelper.apply(this)

        // Ensure Dark Mode is restored before any UI renders
        val sharedPref = getSharedPreferences("PsiRaPrefs", android.content.Context.MODE_PRIVATE)
        val isDark = sharedPref.getBoolean("IS_DARK_MODE", true)
        AppCompatDelegate.setDefaultNightMode(
            if (isDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )

        // Skip replaying if restored from config change or already played in this process
        if (savedInstanceState != null || hasPlayedThisProcess.get()) {
            navigateNext()
            return
        }

        setContentView(R.layout.activity_splash)
        hasPlayedThisProcess.set(true)

        val videoView = findViewById<VideoView>(R.id.splashVideo)
        val fallbackLogo = findViewById<ImageView>(R.id.splashLogoFallback)
        splashVideo = videoView

        // Never interrupt the user's background music/calls
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            videoView.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE)
        }

        val videoUri = Uri.parse("android.resource://$packageName/${R.raw.psira_intro}")

        videoView.setOnPreparedListener { mp ->
            mp.isLooping = false
            // Respect system silent/vibrate mode automatically
            val audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager
            val isSilent = audioManager?.ringerMode != AudioManager.RINGER_MODE_NORMAL
            if (isSilent) {
                mp.setVolume(0f, 0f)
            }
            videoView.start()
        }

        videoView.setOnCompletionListener {
            mainHandler.removeCallbacks(safetyTimeoutRunnable)
            navigateNext()
        }

        videoView.setOnErrorListener { _, _, _ ->
            mainHandler.removeCallbacks(safetyTimeoutRunnable)
            videoView.visibility = View.GONE
            fallbackLogo.visibility = View.VISIBLE
            fallbackLogo.alpha = 0f
            fallbackLogo.animate().alpha(1f).setDuration(450L).start()
            mainHandler.postDelayed({ navigateNext() }, 1000L)
            true
        }

        videoView.setVideoURI(videoUri)

        // Safety fallback in case a device media codec stalls
        mainHandler.postDelayed(safetyTimeoutRunnable, 4200L)
    }

    private fun navigateNext() {
        if (hasNavigated || isFinishing || isDestroyed) return
        hasNavigated = true
        mainHandler.removeCallbacks(safetyTimeoutRunnable)

        val destination = BaseActivity.resolveSmartDestination(this)
        startActivity(Intent(this, destination))
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_OPEN,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
        finish()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(safetyTimeoutRunnable)
        try {
            splashVideo?.stopPlayback()
        } catch (_: Exception) {
        }
        splashVideo = null
        super.onDestroy()
    }
}
