package com.project1.psira

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate

class SplashActivity : AppCompatActivity() {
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
        if (isDark) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        } else {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        }

        setContentView(R.layout.activity_splash)

        val splashLogo = findViewById<ImageView>(R.id.splashLogo)
        val animator = android.animation.ObjectAnimator.ofPropertyValuesHolder(
            splashLogo,
            android.animation.PropertyValuesHolder.ofFloat("alpha", 0f, 1f),
            android.animation.PropertyValuesHolder.ofFloat("scaleX", 0.85f, 1f),
            android.animation.PropertyValuesHolder.ofFloat("scaleY", 0.85f, 1f)
        )
        animator.duration = 900
        animator.interpolator = android.view.animation.DecelerateInterpolator()
        animator.start()

        // In Normal (STANDARD) mode, bypass the calculator guise and route straight into psiRa
        Handler(Looper.getMainLooper()).postDelayed({
            val destination = BaseActivity.resolveSmartDestination(this)
            startActivity(Intent(this, destination))
            finish()
        }, 1600)
    }
}
