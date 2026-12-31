package com.project1.psira

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import com.google.firebase.database.FirebaseDatabase

class SettingsActivity : BaseActivity() {

    private var tvCloakActiveValue: TextView? = null
    private var tvLogicConfigValue: TextView? = null
    private var tvPanicCodeValue: TextView? = null
    private var tvDoubleLayerValue: TextView? = null
    private var tvThemeActiveValue: TextView? = null
    private var tvScreenshotValue: TextView? = null
    private var tvBackgroundSyncValue: TextView? = null
    private var tvBackgroundSyncStatus: TextView? = null
    private var tvTorModeValue: TextView? = null
    private var tvTorModeStatus: TextView? = null
    private var tvSecurityModeValue: TextView? = null
    private var tvSecurityModeStatus: TextView? = null
    private var tvNotifCamouflageValue: TextView? = null
    private var tvUiSoundsValue: TextView? = null
    private var tvUiSoundsVolumeValue: TextView? = null
    private var seekUiSoundsVolume: android.widget.SeekBar? = null
    private var layoutUiSoundsVolume: View? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_settings)

        val btnChangeName     = findViewById<View>(R.id.btnChangeName)
        val btnChangePassword = findViewById<View>(R.id.btnChangePassword)
        val btnConfigureCloak = findViewById<View>(R.id.btnConfigureCloak)
        val btnLogicConfig    = findViewById<View>(R.id.btnLogicConfig)
        val btnPanicCode      = findViewById<View>(R.id.btnPanicCode)
        val btnDoubleLayer    = findViewById<View>(R.id.btnDoubleLayer)
        val btnScreenshotControl = findViewById<View>(R.id.btnScreenshotControl)
        val btnThemeSelection = findViewById<View>(R.id.btnThemeSelection)
        val btnSecurityMode   = findViewById<View>(R.id.btnSecurityMode)
        val btnToggleTor      = findViewById<View>(R.id.btnToggleTor)
        val btnVerifyTor      = findViewById<View>(R.id.btnVerifyTor)
        val btnWipeCache      = findViewById<View>(R.id.btnWipeCache)
        val btnDeleteAccount  = findViewById<View>(R.id.btnDeleteAccount)
        val btnDecoyBriefing  = findViewById<View>(R.id.btnDecoyBriefing)
        val btnReportAgent    = findViewById<View>(R.id.btnReportAgent)
        val btnAbout          = findViewById<View>(R.id.btnAbout)
        val btnCheckUpdates   = findViewById<View>(R.id.btnCheckUpdates)
        val btnPrivateVault   = findViewById<View>(R.id.btnPrivateVault)
        val btnLinkWebDevice  = findViewById<View>(R.id.btnLinkWebDevice)
        val btnNotifCamouflage= findViewById<View>(R.id.btnNotifCamouflage)

        tvCloakActiveValue = findViewById(R.id.tvCloakActiveValue)
        tvLogicConfigValue = findViewById(R.id.tvLogicConfigValue)
        tvPanicCodeValue = findViewById(R.id.tvPanicCodeValue)
        tvDoubleLayerValue = findViewById(R.id.tvDoubleLayerValue)
        tvScreenshotValue = findViewById(R.id.tvScreenshotValue)
        tvThemeActiveValue = findViewById(R.id.tvThemeActiveValue)
        tvBackgroundSyncValue = findViewById(R.id.tvBackgroundSyncValue)
        tvBackgroundSyncStatus = findViewById(R.id.tvBackgroundSyncStatus)
        tvTorModeValue = findViewById(R.id.tvTorModeValue)
        tvTorModeStatus = findViewById(R.id.tvTorModeStatus)
        tvSecurityModeValue = findViewById(R.id.tvSecurityModeValue)
        tvSecurityModeStatus = findViewById(R.id.tvSecurityModeStatus)
        tvNotifCamouflageValue = findViewById(R.id.tvNotifCamouflageValue)
        tvUiSoundsValue = findViewById(R.id.tvUiSoundsValue)
        tvUiSoundsVolumeValue = findViewById(R.id.tvUiSoundsVolumeValue)
        seekUiSoundsVolume = findViewById(R.id.seekUiSoundsVolume)
        layoutUiSoundsVolume = findViewById(R.id.layoutUiSoundsVolume)

        val btnUiSounds = findViewById<View>(R.id.btnUiSounds)
        btnUiSounds?.setOnClickListener {
            val newEnabled = !UiSoundManager.isEnabled(this)
            UiSoundManager.setEnabled(this, newEnabled)
            updateUiSoundsControls()
            UiSoundManager.playToggle(this, newEnabled)
        }

        seekUiSoundsVolume?.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                tvUiSoundsVolumeValue?.text = "$progress%"
                if (fromUser) {
                    UiSoundManager.setVolume(this@SettingsActivity, progress / 100f)
                }
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                UiSoundManager.play(this@SettingsActivity, UiSoundManager.UiSound.TAP)
            }
        })

        updateSettingBadges()

        btnNotifCamouflage?.setOnClickListener {
            val current = NotificationHelper.isCamouflageEnabled(this)
            val newSetting = !current
            NotificationHelper.setCamouflageEnabled(this, newSetting)
            UiSoundManager.playToggle(this, newSetting)
            tvNotifCamouflageValue?.text = if (newSetting) "ON" else "OFF"
            tvNotifCamouflageValue?.setTextColor(if (newSetting) android.graphics.Color.parseColor("#4CD964") else android.graphics.Color.parseColor("#808080"))
            val msg = if (newSetting) {
                "🛡️ Camouflage Active: Lock-screen notifications masked as routine system sync."
            } else {
                "✓ Standard Notifications: Shows sender name and message alerts."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }

        val btnBackgroundSync = findViewById<View>(R.id.btnBackgroundSync)

        btnBackgroundSync?.setOnClickListener {
            SignalBackgroundService.start(this)
            if (!BatteryOptimizationHelper.isIgnoringBatteryOptimizations(this)) {
                BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(this)
            } else {
                Toast.makeText(this, "⚡ Background Signal Keeper is active and unrestricted.", Toast.LENGTH_SHORT).show()
            }
        }

        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)

        btnChangeName.setOnClickListener {
            val pad = (16 * resources.displayMetrics.density).toInt()
            val padV = (14 * resources.displayMetrics.density).toInt()
            val input = EditText(this).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                )
                val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                setText(user?.displayName ?: "")
                hint = "Your Name"
                setTextColor(android.graphics.Color.WHITE)
                setHintTextColor(android.graphics.Color.GRAY)
                setBackgroundResource(R.drawable.bg_rounded_input)
                setPadding(pad, padV, pad, padV)
                setSingleLine(true)
            }
            val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            PsiRaDialogs.showDeleteSheet(this, "PROFILE SETTINGS", "Change your public name in the chat.", "SAVE", input) {
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    val profileUpdates = com.google.firebase.auth.userProfileChangeRequest { displayName = newName }
                    user?.updateProfile(profileUpdates)?.addOnCompleteListener {
                        FirebaseDatabase.getInstance().getReference("users").child(user!!.uid).child("name").setValue(newName)
                        Toast.makeText(this, "Name Updated", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        btnChangePassword.setOnClickListener { showStealthPasscodeEditor() }
        btnConfigureCloak.setOnClickListener { 
            DisguiseStudioHelper.showStudio(this) { updateSettingBadges() }
        }
        btnLogicConfig.setOnClickListener { 
            val activeCloak = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
                .getString("CLOAK_TYPE", "CLOCK")?.uppercase() ?: "CLOCK"
            val intent = Intent(this, StealthDetailActivity::class.java)
            intent.putExtra("LOGIC_ID", activeCloak)
            startActivity(intent)
        }
        btnPanicCode.setOnClickListener { showPanicCodeEditor() }
        btnDoubleLayer.setOnClickListener { toggleDoubleLayer() }
        btnScreenshotControl?.setOnClickListener { toggleScreenshotControl() }
        btnSecurityMode?.setOnClickListener { showSecurityModeSelector() }
        btnThemeSelection.setOnClickListener {
            startActivity(Intent(this, VisualThemesActivity::class.java))
        }

        btnToggleTor.setOnClickListener {
            val isTorOnNow = sharedPref.getBoolean("TOR_MODE", false)
            val newTorMode = !isTorOnNow
            sharedPref.edit().putBoolean("TOR_MODE", newTorMode).apply()
            applyTorProxy(newTorMode)
            if (newTorMode) {
                tvTorModeValue?.text = "CHECKING"
                tvTorModeValue?.setTextColor(android.graphics.Color.parseColor("#FF9F43"))
                tvTorModeStatus?.text = "Checking Orbot SOCKS5 at 127.0.0.1:9050..."
                checkTorDaemonAsync(promptIfMissing = true)
            } else {
                updateTorBadge(isTorOn = false, isDaemonRunning = false)
                Toast.makeText(this, "⚡ Direct Mode ON — Full speed. Post-Quantum encryption still active.", Toast.LENGTH_LONG).show()
            }
        }

        btnVerifyTor.setOnClickListener {
            Toast.makeText(this, "Verifying Tor routing...", Toast.LENGTH_SHORT).show()
            verifyTorConnection { result ->
                runOnUiThread {
                    showTorVerifyResult(result)
                }
            }
        }

        btnWipeCache.setOnClickListener { wipeCache() }
        btnDeleteAccount.setOnClickListener { deleteAccount() }
        btnDecoyBriefing.setOnClickListener { showDecoyBriefing() }
        btnReportAgent.setOnClickListener { showReportAgentDialog() }
        btnAbout.setOnClickListener { showAbout() }
        btnAbout.setOnLongClickListener {
            showDeepSpaceTelemetry()
            true
        }
        btnCheckUpdates.setOnClickListener {
            val updateManager = UpdateManager(this)
            updateManager.checkUpdate(isManual = true)
        }
        btnPrivateVault.setOnClickListener {
            VaultAuthHelper.authenticateAndLaunch(
                activity    = this,
                targetClass = MediaVaultActivity::class.java,
                title       = "Private Media Vault",
                subtitle    = "Authenticate to access your encrypted media"
            )
        }
        btnLinkWebDevice?.setOnClickListener {
            startActivity(Intent(this, LinkWebActivity::class.java))
        }
    }

    private fun isTorDaemonReachable(): Boolean {
        return try {
            val sock = java.net.Socket()
            sock.connect(java.net.InetSocketAddress("127.0.0.1", 9050), 2_000)
            sock.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun checkTorDaemonAsync(promptIfMissing: Boolean) {
        Thread {
            val reachable = isTorDaemonReachable()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val isTorStillOn = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
                    .getBoolean("TOR_MODE", false)
                updateTorBadge(isTorOn = isTorStillOn, isDaemonRunning = reachable)
                if (promptIfMissing && isTorStillOn) {
                    if (reachable) {
                        Toast.makeText(
                            this,
                            "🧅 TOR Mode ON — Orbot proxy active (127.0.0.1:9050). Speed reduced ~3×.",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        showTorVerifyResult(
                            TorVerifyResult(
                                isTor = false,
                                ip = "N/A",
                                country = "??",
                                error = "NO_DAEMON"
                            )
                        )
                    }
                }
            }
        }.start()
    }

    private fun updateTorBadge(isTorOn: Boolean, isDaemonRunning: Boolean) {
        if (!isTorOn) {
            tvTorModeValue?.text = "OFF"
            tvTorModeValue?.setTextColor(android.graphics.Color.parseColor("#808080"))
            tvTorModeStatus?.text = "Direct connection (Hybrid PQC active)"
        } else if (isDaemonRunning) {
            tvTorModeValue?.text = "ACTIVE"
            tvTorModeValue?.setTextColor(android.graphics.Color.parseColor("#4CD964"))
            tvTorModeStatus?.text = "Orbot SOCKS5 reachable at 127.0.0.1:9050"
        } else {
            tvTorModeValue?.text = "NO ORBOT"
            tvTorModeValue?.setTextColor(android.graphics.Color.parseColor("#FF9F43"))
            tvTorModeStatus?.text = "Orbot not running at 127.0.0.1:9050 — start Orbot"
        }
    }

    /**
     * Checks if a SOCKS5 proxy is reachable at 127.0.0.1:9050, then connects through
     * it to check.torproject.org using an EXPLICIT proxy (Android ignores system properties).
     */
    private fun verifyTorConnection(callback: (TorVerifyResult) -> Unit) {
        val isTorModeOn = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
            .getBoolean("TOR_MODE", false)

        Thread {
            // Step 1: Check if a SOCKS5 server is actually running at 127.0.0.1:9050
            val isDaemonRunning = isTorDaemonReachable()

            if (isTorModeOn && !isDaemonRunning) {
                // TOR mode is ON but no daemon is running
                callback(TorVerifyResult(
                    isTor    = false,
                    ip       = "N/A",
                    country  = "??",
                    error    = "NO_DAEMON"
                ))
                return@Thread
            }

            // Step 2: Make the request — through explicit SOCKS5 proxy if TOR is ON
            try {
                val torProxy = java.net.Proxy(
                    java.net.Proxy.Type.SOCKS,
                    java.net.InetSocketAddress("127.0.0.1", 9050)
                )
                val url  = java.net.URL("https://check.torproject.org/api/ip")
                // IMPORTANT: openConnection(proxy) — Android ignores System.setProperty for proxy
                val conn = (if (isTorModeOn && isDaemonRunning)
                    url.openConnection(torProxy)
                else
                    url.openConnection()) as java.net.HttpURLConnection

                conn.connectTimeout = 20_000
                conn.readTimeout    = 20_000
                conn.requestMethod  = "GET"

                val response = conn.inputStream.bufferedReader().readText()
                conn.disconnect()

                // Response: {"IsTor":true,"IP":"185.220.101.x"}
                val isTor = response.contains("\"IsTor\":true")
                val ip    = Regex("\"IP\":\"([^\"]+)\"").find(response)
                    ?.groupValues?.get(1) ?: "Unknown"

                // Step 3: Get country for the exit node IP
                val countryUrl  = java.net.URL("https://ipinfo.io/$ip/country")
                val countryConn = (if (isTorModeOn && isDaemonRunning)
                    countryUrl.openConnection(torProxy)
                else
                    countryUrl.openConnection()) as java.net.HttpURLConnection
                countryConn.connectTimeout = 5_000
                countryConn.readTimeout    = 5_000
                val country = try {
                    countryConn.inputStream.bufferedReader().readText().trim()
                } catch (_: Exception) { "??" }
                countryConn.disconnect()

                callback(TorVerifyResult(isTor = isTor, ip = ip, country = country, error = null))
            } catch (e: Exception) {
                callback(TorVerifyResult(isTor = false, ip = "N/A", country = "??", error = e.message))
            }
        }.start()
    }

    data class TorVerifyResult(
        val isTor: Boolean,
        val ip: String,
        val country: String,
        val error: String?
    )

    private fun showTorVerifyResult(result: TorVerifyResult) {
        val (title, message, color) = when {
            result.error == "NO_DAEMON" -> Triple(
                "🧅 TOR MODE ON — DAEMON MISSING",
                "TOR mode is enabled but no TOR service is running on this device.\n\n" +
                "To activate TOR anonymization:\n" +
                "1. Install Orbot (from GitHub or F-Droid)\n" +
                "2. Open Orbot and tap START\n" +
                "3. Return here and tap VERIFY again\n\n" +
                "✅ Your Post-Quantum encryption is still fully active.\n" +
                "❌ Your IP address is currently visible.",
                "#FF9800"
            )
            result.error != null -> Triple(
                "⚠ CHECK FAILED",
                "Could not reach check.torproject.org.\n\nError: ${result.error}\n\n" +
                "Check your internet connection and try again.",
                "#FF9800"
            )
            result.isTor -> Triple(
                "✅ TOR CONFIRMED — YOU ARE ANONYMOUS",
                "🧅 Your traffic is routed through TOR.\n\n" +
                "Exit Node IP :  ${result.ip}\n" +
                "Exit Country :  ${result.country}\n\n" +
                "This IP is NOT your real address.\n" +
                "Network observers cannot trace you back.\n" +
                "Messages are protected by Hybrid PQC on top of TOR.",
                "#44FF88"
            )
            else -> Triple(
                "⚡ DIRECT CONNECTION",
                "Your traffic is going directly to the internet.\n\n" +
                "Current IP :  ${result.ip}\n" +
                "Country    :  ${result.country}\n\n" +
                "Enable TOR mode in the toggle above to hide your IP.\n" +
                "Your messages are still protected by Hybrid PQC.",
                "#CE93D8"
            )
        }

        val pad = (16 * resources.displayMetrics.density).toInt()
        val padTop = (12 * resources.displayMetrics.density).toInt()
        val tv = android.widget.TextView(this).apply {
            text     = message
            setPadding(pad, padTop, pad, pad)
            setTextColor(android.graphics.Color.parseColor(color))
            textSize = 14f
            setLineSpacing(4f, 1f)
        }

        PsiRaDialogs.showDeleteSheet(this, title, "", "CLOSE", tv) {}
    }

    private fun showSecurityModeSelector() {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_security_modes, null)
        dialog.setContentView(view)

        val current = SecurityModeManager.getMode(this)
        val cardNormal = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardModeNormal)
        val cardStealth = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardModeStealth)
        val cardFortress = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardModeFortress)

        val badgeNormal = view.findViewById<TextView>(R.id.badgeModeNormal)
        val badgeStealth = view.findViewById<TextView>(R.id.badgeModeStealth)
        val badgeFortress = view.findViewById<TextView>(R.id.badgeModeFortress)

        val inactiveStroke = android.graphics.Color.parseColor("#2A3142")
        fun styleCard(
            card: com.google.android.material.card.MaterialCardView,
            badge: TextView,
            isActive: Boolean,
            accentHex: String
        ) {
            card.strokeColor = if (isActive) android.graphics.Color.parseColor(accentHex) else inactiveStroke
            card.strokeWidth = if (isActive) (2 * resources.displayMetrics.density).toInt() else (1 * resources.displayMetrics.density).toInt()
            badge.visibility = if (isActive) View.VISIBLE else View.GONE
        }

        styleCard(cardNormal, badgeNormal, current == SecurityMode.STANDARD, "#4CD964")
        styleCard(cardStealth, badgeStealth, current == SecurityMode.STEALTH, "#7C3AED")
        styleCard(cardFortress, badgeFortress, current == SecurityMode.FORTRESS, "#FF1744")

        fun applySelectedMode(selected: SecurityMode) {
            SecurityModeManager.applyMode(this, selected)
            applyTorProxy(selected == SecurityMode.FORTRESS)
            ScreenSecurityHelper.apply(this)
            updateSettingBadges()
            val msg = when (selected) {
                SecurityMode.STANDARD -> "Normal Mode active — direct launch with psiRa logo."
                SecurityMode.STEALTH -> "Stealth Mode active — disguised icon & decoy app enabled."
                SecurityMode.FORTRESS -> "Fortress Mode active — Stealth + Tor + instant background lock."
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            dialog.dismiss()
        }

        fun confirmAndApply(selected: SecurityMode) {
            if (selected == current) {
                dialog.dismiss()
                return
            }
            if (selected == SecurityMode.STANDARD) {
                applySelectedMode(selected)
                return
            }
            val title = if (selected == SecurityMode.FORTRESS) "ENABLE FORTRESS MODE?" else "ENABLE STEALTH MODE?"
            val body = if (selected == SecurityMode.FORTRESS) {
                "Your home-screen icon and launch screen will change to your disguise app, Tor proxy will turn ON, screenshots will be blocked, and psiRa will lock immediately in the background."
            } else {
                "Your home-screen icon and launch screen will change to your disguise app, notifications will be masked, and screenshots will be blocked."
            }
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(body)
                .setPositiveButton("ENABLE") { _, _ -> applySelectedMode(selected) }
                .setNegativeButton("CANCEL", null)
                .show()
        }

        cardNormal.setOnClickListener { confirmAndApply(SecurityMode.STANDARD) }
        cardStealth.setOnClickListener { confirmAndApply(SecurityMode.STEALTH) }
        cardFortress.setOnClickListener { confirmAndApply(SecurityMode.FORTRESS) }

        dialog.show()
    }

    private fun showMaskSelector() {
        val options = StealthManager.LOGICS.map { it.name }
        PsiRaDialogs.showOptionsSheet(this, "SELECT DISGUISE", options) { index ->
            val logic = StealthManager.LOGICS[index]
            AliasManager.applyCloak(this, logic.id)
            Toast.makeText(this, "App Disguise set to: ${logic.name}. Icon will update on home screen.", Toast.LENGTH_LONG).show()
        }
    }

    private fun showLogicConfigSelector() {
        val options = StealthManager.LOGICS.map { "Config: ${it.name}" }
        PsiRaDialogs.showOptionsSheet(this, "CONFIGURE LOGIC", options) { index ->
            val intent = Intent(this, StealthDetailActivity::class.java)
            intent.putExtra("LOGIC_ID", StealthManager.LOGICS[index].id)
            startActivity(intent)
        }
    }

    private fun showStealthPasscodeEditor() {
        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        val activeCloak = sharedPref.getString("CLOAK_TYPE", "CLOCK")?.uppercase() ?: "CLOCK"
        val logic = StealthManager.getLogic(activeCloak)
        val currentPass = StealthManager.getPass(this, activeCloak)
        val cloakLabel = logic?.name ?: activeCloak

        val pad = (16 * resources.displayMetrics.density).toInt()
        val padV = (14 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            hint = "New Passcode"
            setText(currentPass)
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
            setBackgroundResource(R.drawable.bg_rounded_input)
            setPadding(pad, padV, pad, padV)
            setSingleLine(true)
        }
        PsiRaDialogs.showDeleteSheet(
            this,
            "APP PASSWORD ($activeCloak)",
            "Set the unlock code for $cloakLabel (${logic?.hint ?: "Passcode"}).",
            "SAVE",
            input
        ) {
            val v = input.text.toString().trim()
            if (v.isNotEmpty()) {
                sharedPref.edit {
                    putString("PASS_$activeCloak", v)
                    if (activeCloak == "CALCULATOR") {
                        putString("VAULT_PASS", v)
                        putBoolean("CALC_PASS_SET", true)
                    }
                }
                Toast.makeText(this, "$cloakLabel passcode saved.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showPanicCodeEditor() {
        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val padV = (14 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            hint = "4-Digit PIN"
            setText(sharedPref.getString("PANIC_PASSCODE", ""))
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
            setBackgroundResource(R.drawable.bg_rounded_input)
            setPadding(pad, padV, pad, padV)
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        PsiRaDialogs.showDeleteSheet(this, "SELF-DESTRUCT CODE", "If you enter this code into any disguise, all your local data will be deleted.", "SAVE", input) {
            val v = input.text.toString().trim()
            if (v.isNotEmpty()) { sharedPref.edit { putString("PANIC_PASSCODE", v) }; Toast.makeText(this, "Self-Destruct PIN set!", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun toggleDoubleLayer() {
        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        val current = sharedPref.getBoolean("DOUBLE_LAYER", false)
        sharedPref.edit { putBoolean("DOUBLE_LAYER", !current) }
        Toast.makeText(this, "Double Layer Logic: ${if (!current) "Armed" else "Standby"}", Toast.LENGTH_SHORT).show()
        updateSettingBadges()
    }

    private fun toggleScreenshotControl() {
        val current = ScreenSecurityHelper.isScreenshotsAllowed(this)
        val newState = !current
        ScreenSecurityHelper.setScreenshotsAllowed(this, newState)
        ScreenSecurityHelper.apply(this)
        updateSettingBadges()
        val msg = if (newState) "📸 Screenshots & Screen Recording Allowed" else "🔒 Screenshots Blocked (Security Active)"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun wipeCache() {
        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)
        PsiRaDialogs.showDeleteSheet(this, "DELETE DATA?", "This will delete all your local secrets. Your chat history in the cloud will be safe.", "DELETE") {
            sharedPref.edit().clear().commit()
            applyTorProxy(false)
            SecurityModeManager.applyMode(this, SecurityMode.STANDARD)
            Toast.makeText(this, "Local data reset to defaults.", Toast.LENGTH_SHORT).show()
            recreate()
        }
    }

    private fun deleteAccount() {
        PsiRaDialogs.showDeleteSheet(
            this,
            "DELETE ACCOUNT?",
            "Permanently erase your identity, encrypted vault, and account profile? This action is irreversible.",
            "DELETE PERMANENTLY"
        ) {
            val user = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            if (user != null) {
                val uid = user.uid
                user.delete().addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val db = com.google.firebase.database.FirebaseDatabase.getInstance()
                        db.getReference("users").child(uid).removeValue()
                        db.getReference("user_vault").child(uid).removeValue()
                        VaultAuthHelper.wipeLocalVault(this)
                        getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE).edit().clear().apply()
                        getSharedPreferences("PsiRa_Presence", Context.MODE_PRIVATE).edit().clear().apply()
                        try {
                            com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
                        } catch (_: Exception) {}
                        Toast.makeText(this, "Account successfully deleted.", Toast.LENGTH_LONG).show()
                        val intent = Intent(this, LoginActivity::class.java).apply {
                            putExtra("FORCE_LOGOUT_REASON", "Your account was successfully deleted.")
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                        startActivity(intent)
                        finishAffinity()
                    } else {
                        val ex = task.exception
                        if (ex is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException) {
                            PsiRaDialogs.showDeleteSheet(
                                this,
                                "RE-AUTHENTICATION REQUIRED",
                                "For your security, deleting your account requires a recent sign-in.\n\nPlease sign out, log back in, and try deleting your account again.",
                                "OK"
                            ) {}
                        } else {
                            val reason = ex?.localizedMessage ?: "Unknown error"
                            Toast.makeText(this, "Account deletion failed: $reason", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun showReportAgentDialog() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val padV = (14 * resources.displayMetrics.density).toInt()
        val input = EditText(this).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            hint = "Agent ID (e.g. 1234567)"
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
            setBackgroundResource(R.drawable.bg_rounded_input)
            setPadding(pad, padV, pad, padV)
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        PsiRaDialogs.showDeleteSheet(this, "REPORT AGENT", "Enter the Agent ID of the user breaking rules.", "NEXT", input) {
            val agentId = input.text.toString().trim()
            if (agentId.isNotEmpty()) {
                val reasonInput = EditText(this).apply {
                    layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    hint = "Reason"
                    setTextColor(android.graphics.Color.WHITE)
                    setHintTextColor(android.graphics.Color.GRAY)
                    setBackgroundResource(R.drawable.bg_rounded_input)
                    setPadding(pad, padV, pad, padV)
                    setSingleLine(true)
                }
                PsiRaDialogs.showDeleteSheet(this, "REPORT REASON", "Why are you reporting User $agentId?", "SUBMIT", reasonInput) {
                    val reason = reasonInput.text.toString().trim()
                    
                    // Fetch last 5 messages for context
                    FirebaseDatabase.getInstance().getReference("global_protocol")
                        .limitToLast(5).get().addOnSuccessListener { snapshot ->
                            val messages = snapshot.children.mapNotNull { 
                                it.child("sender").getValue(String::class.java) + ": " + it.child("content").getValue(String::class.java)
                            }
                            
                            val repMap = mapOf(
                                "reportedUserId" to agentId, 
                                "reason" to reason, 
                                "timestamp" to System.currentTimeMillis(),
                                "lastMessages" to messages
                            )
                            
                            FirebaseDatabase.getInstance().getReference("reports").push().setValue(repMap).addOnSuccessListener {
                                Toast.makeText(this, "Report sent to the Admin Panel.", Toast.LENGTH_LONG).show()
                            }
                        }
                }
            }
        }
    }

    private fun showStealthGuide() {
        val intent = Intent(this, LearningActivity::class.java)
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        updateSettingBadges()
    }

    private fun updateUiSoundsControls() {
        val enabled = UiSoundManager.isEnabled(this)
        val volPercent = (UiSoundManager.getVolume(this) * 100f).toInt().coerceIn(0, 100)
        tvUiSoundsValue?.text = if (enabled) "ON" else "OFF"
        tvUiSoundsValue?.setTextColor(
            if (enabled) android.graphics.Color.parseColor("#4CD964") else android.graphics.Color.parseColor("#808080")
        )
        seekUiSoundsVolume?.progress = volPercent
        tvUiSoundsVolumeValue?.text = "$volPercent%"
        layoutUiSoundsVolume?.alpha = if (enabled) 1.0f else 0.4f
        seekUiSoundsVolume?.isEnabled = enabled
    }

    private fun updateSettingBadges() {
        val sharedPref = getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE)

        // 1. Cloak Disguise Badge
        val currentCloak = sharedPref.getString("CLOAK_TYPE", "CLOCK")?.uppercase() ?: "CLOCK"
        tvCloakActiveValue?.text = currentCloak

        // 2. Logic Config Badge
        tvLogicConfigValue?.text = "CONFIGURED"

        // 3. Panic PIN Badge
        val panicSet = !sharedPref.getString("PANIC_PASSCODE", "").isNullOrEmpty()
        tvPanicCodeValue?.text = if (panicSet) "ARMED" else "NOT SET"
        tvPanicCodeValue?.setTextColor(if (panicSet) android.graphics.Color.parseColor("#FF3B30") else android.graphics.Color.parseColor("#808080"))

        // 4. Double Layer Badge
        val doubleLayer = sharedPref.getBoolean("DOUBLE_LAYER", false)
        tvDoubleLayerValue?.text = if (doubleLayer) "ACTIVE" else "OFF"
        tvDoubleLayerValue?.setTextColor(if (doubleLayer) android.graphics.Color.parseColor("#4CD964") else android.graphics.Color.parseColor("#808080"))

        // 5. Screenshot Controller Badge
        val allowScreenshots = ScreenSecurityHelper.isScreenshotsAllowed(this)
        tvScreenshotValue?.text = if (allowScreenshots) "ALLOWED" else "BLOCKED"
        tvScreenshotValue?.setTextColor(if (allowScreenshots) android.graphics.Color.parseColor("#4CD964") else android.graphics.Color.parseColor("#FF3B30"))

        // 6. Theme Badge
        val theme = sharedPref.getString("APP_THEME", "MIDNIGHT") ?: "MIDNIGHT"
        val customHex = sharedPref.getString("CUSTOM_ACCENT_HEX", "#FFB300") ?: "#FFB300"
        tvThemeActiveValue?.text = if (theme.equals("CUSTOM", ignoreCase = true)) "CUSTOM ($customHex)" else theme

        // 7. Security Mode Badge
        val secMode = SecurityModeManager.getMode(this)
        tvSecurityModeValue?.text = secMode.displayName.uppercase()
        tvSecurityModeValue?.setTextColor(
            when (secMode) {
                SecurityMode.STANDARD -> android.graphics.Color.parseColor("#4CD964")
                SecurityMode.STEALTH -> android.graphics.Color.parseColor("#7C3AED")
                SecurityMode.FORTRESS -> android.graphics.Color.parseColor("#FF1744")
            }
        )
        tvSecurityModeStatus?.text = secMode.description

        // 7b. Notification Camouflage Badge
        val isCamouflage = NotificationHelper.isCamouflageEnabled(this)
        tvNotifCamouflageValue?.text = if (isCamouflage) "ON" else "OFF"
        tvNotifCamouflageValue?.setTextColor(
            if (isCamouflage) android.graphics.Color.parseColor("#4CD964") else android.graphics.Color.parseColor("#808080")
        )

        // 7c. UI Sounds Controls
        updateUiSoundsControls()

        // 8. Background Sync / Battery Optimization Badge
        val isBatteryIgnored = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(this)
        if (isBatteryIgnored) {
            tvBackgroundSyncValue?.text = "UNRESTRICTED"
            tvBackgroundSyncValue?.setTextColor(android.graphics.Color.parseColor("#4CD964"))
            tvBackgroundSyncStatus?.text = "Real-time alerts active even when app is closed"
        } else {
            tvBackgroundSyncValue?.text = "RESTRICTED"
            tvBackgroundSyncValue?.setTextColor(android.graphics.Color.parseColor("#FF9F43"))
            tvBackgroundSyncStatus?.text = "Tap to allow background alerts without sleep delay"
        }

        // 9. TOR Mode Badge & Daemon Reachability
        val isTorOn = sharedPref.getBoolean("TOR_MODE", false)
        if (isTorOn) {
            tvTorModeValue?.text = "CHECKING"
            tvTorModeValue?.setTextColor(android.graphics.Color.parseColor("#FF9F43"))
            tvTorModeStatus?.text = "Checking Orbot SOCKS5 at 127.0.0.1:9050..."
            checkTorDaemonAsync(promptIfMissing = false)
        } else {
            updateTorBadge(isTorOn = false, isDaemonRunning = false)
        }

        // 10. Apply dynamic accent color to Settings badges & section headers
        val accentColor = DynamicThemeEngine.getAccentColor(this)
        tvThemeActiveValue?.setTextColor(accentColor)
        tvCloakActiveValue?.setTextColor(accentColor)
        tvLogicConfigValue?.setTextColor(accentColor)
        applyAccentToSettingsHeaders(accentColor)
    }

    private fun applyAccentToSettingsHeaders(accentColor: Int) {
        val root = findViewById<android.view.ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return
        val headers = setOf("PROFILE", "PRIVACY & DISGUISE", "APPEARANCE", "NETWORK & SECURITY", "DANGER ZONE", "INFO")
        fun walk(v: View) {
            if (v is TextView && v.text?.toString() in headers) {
                v.setTextColor(accentColor)
            } else if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
    }

    private fun showAbout() {
        val about = """
            PsiRa | Enclave Build v4.0.1
            ----------------------------
            POST-QUANTUM ENCRYPTED MESSENGER:
            Zero-trace Hybrid Post-Quantum encrypted chats, plus encrypted voice and video calls.
            
            TWO SECURITY MODES:
            • Normal: Direct WhatsApp-style messenger with full Hybrid PQC.
            • Stealth: 8-module EveryApp disguise engine (Clock, Calculator, Diary, Voice Memos, Day Planner, Currency, Converter, Pulse Games) + high-security lock.
            
            SECURITY & PRIVACY:
            • Hybrid Post-Quantum Cryptography (ECDH P-256 + ML-KEM-768, FIPS 203)
            • HKDF-SHA256 + AES-256-GCM Message & Media Encryption
            • WebRTC DTLS-SRTP Encrypted Voice & Video Calls
            • Double-Tick Realtime Delivery & Read Receipts
            • Ephemeral Local Encrypted Persistence
            
            Website: https://primextech.me
        """.trimIndent()
        PsiRaDialogs.showDeleteSheet(this, "ABOUT THIS APP", about, "CLOSE") {}
    }

    private fun showDeepSpaceTelemetry() {
        val telemetry = """
            🛡️ ENCLAVE SECURITY DIAGNOSTICS
            --------------------------------
            • Key Exchange: Hybrid PQC (ECDH P-256 + ML-KEM-768, FIPS 203)
            • Cipher Suite: AES-256-GCM
            • Voice/Video Transport: WebRTC DTLS-SRTP
            • Security Mode: ${SecurityModeManager.getMode(this).displayName}
            • Screenshot Guard: ${if (ScreenSecurityHelper.isScreenshotsAllowed(this)) "Allowed" else "Blocked"}
            
            Status: ALL SYSTEMS NOMINAL
        """.trimIndent()
        PsiRaDialogs.showDeleteSheet(this, "ENCLAVE DIAGNOSTICS", telemetry, "CLOSE") {}
    }

    private fun showDecoyBriefing() {
        val guide = """
            DECOY TRIGGER LOGICS:
            
            1. CLOCK: Set the hands exactly to your secret time (or view customizable focus motto).
            2. CALCULATOR: Enter your secret equation and press [ = ].
            3. DIARY: Type your secret password and tap 'Save'.
            4. VOICE MEMOS: Tap the RED record button your secret number of times.
            5. DAY PLANNER: Tap your secret date on the planner calendar.
            6. CURRENCY: Tap the refresh icon your secret number of times.
            7. UNIT CONVERTER: Enter your secret number and tap the convert button.
            8. PULSE GAMES: Tap the studio header title 4 times to unlock verification.
            
            BYPASS LIMIT: After 10 auto-entries, the disguise forces manual verification.
        """.trimIndent()
        PsiRaDialogs.showDeleteSheet(this, "DECOY BRIEFING", guide, "UNDERSTOOD") {}
    }

    private fun showThemeSelector() {
        val options = listOf(
            "Midnight & Gold", 
            "Emerald Shadow", 
            "Ruby Protocol", 
            "Cobalt Sky", 
            "Obsidian Pulse", 
            "Desert Storm", 
            "Ghost Protocol", 
            "Deep Sea (Aqua)", 
            "Nova Flare", 
            "Classic Light"
        )
        PsiRaDialogs.showOptionsSheet(this, "COLOR THEMES", options) { index ->
            val themeName = when (index) {
                0 -> "MIDNIGHT"
                1 -> "EMERALD"
                2 -> "RUBY"
                3 -> "COBALT"
                4 -> "OBSIDIAN"
                5 -> "DESERT"
                6 -> "GHOST"
                7 -> "DEEPSEA"
                8 -> "NOVA"
                9 -> "LIGHT"
                else -> "MIDNIGHT"
            }
            getSharedPreferences("PsiRaPrefs", Context.MODE_PRIVATE).edit {
                putString("APP_THEME", themeName)
                putBoolean("IS_DARK_MODE", themeName != "LIGHT")
            }
            Toast.makeText(this, "Theme set to: $themeName", Toast.LENGTH_SHORT).show()
            recreate()
        }
    }
}