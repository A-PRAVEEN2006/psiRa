package com.project1.psira

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class LinkWebActivity : BaseActivity() {

    private lateinit var tvLinkStatus: TextView
    private lateinit var etQrJson: EditText
    private lateinit var btnScanQr: Button
    private lateinit var btnLinkManual: Button

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchQrScanner()
        } else {
            updateStatus("Camera permission denied. Use the paste JSON fallback below.", isError = true)
        }
    }

    private val qrScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents.isNullOrBlank()) {
            updateStatus("QR scan cancelled.", isError = false)
        } else {
            etQrJson.setText(contents)
            processQrPayload(contents)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_link_web)

        tvLinkStatus = findViewById(R.id.tvLinkStatus)
        etQrJson = findViewById(R.id.etQrJson)
        btnScanQr = findViewById(R.id.btnScanQr)
        btnLinkManual = findViewById(R.id.btnLinkManual)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        btnScanQr.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) {
                launchQrScanner()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        btnLinkManual.setOnClickListener {
            val raw = etQrJson.text.toString().trim()
            if (raw.isEmpty()) {
                updateStatus("Paste the QR JSON payload first.", isError = true)
                return@setOnClickListener
            }
            processQrPayload(raw)
        }
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Scan the QR code on PsiRa Web")
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        qrScanLauncher.launch(options)
    }

    private fun processQrPayload(rawJson: String) {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val currentUid = currentUser?.uid
        if (currentUser == null || currentUid == null) {
            updateStatus("You must be signed in on Android to link a Web device.", isError = true)
            return
        }

        val sessionId: String
        val qrUid: String
        val webEphPubB64: String
        val qrType: String
        val qrEndpoint: String
        try {
            val json = JSONObject(rawJson)
            sessionId = json.optString("sessionId", "").trim()
            qrUid = json.optString("uid", "").trim()
            webEphPubB64 = json.optString("ephPubKey", "").trim()
            qrType = json.optString("type", "").trim()
            qrEndpoint = json.optString("endpoint", "").trim()

            if (sessionId.isEmpty() || webEphPubB64.isEmpty()) {
                updateStatus("Invalid QR payload: missing sessionId or ephPubKey.", isError = true)
                return
            }
        } catch (e: Exception) {
            updateStatus("Invalid QR JSON format: ${e.message}", isError = true)
            return
        }

        val isWebLogin = qrType == "psira_web_login" || qrUid.isEmpty()
        if (!isWebLogin && qrUid != currentUid) {
            updateStatus("Account mismatch: Web QR belongs to a different user.", isError = true)
            return
        }

        setBusy(true)
        updateStatus("Deriving ephemeral key & encrypting identity key...", isError = false)

        if (isWebLogin) {
            currentUser.getIdToken(false)
                .addOnSuccessListener { tokenResult ->
                    val idToken = tokenResult.token
                    if (idToken.isNullOrBlank()) {
                        setBusy(false)
                        updateStatus("Failed to obtain Firebase ID token.", isError = true)
                        return@addOnSuccessListener
                    }
                    Thread {
                        try {
                            val (androidEphPubB64, encryptedKeyB64) =
                                ECDHKeyManager.encryptPrivateKeyForWebPairing(this, webEphPubB64)
                            val bodyJson = JSONObject().apply {
                                put("sessionId", sessionId)
                                put("ephPubKey", androidEphPubB64)
                                put("encryptedKey", encryptedKeyB64)
                            }
                            val targetEndpoint = if (
                                qrEndpoint.startsWith("https://") ||
                                qrEndpoint.startsWith("http://localhost") ||
                                qrEndpoint.startsWith("http://10.0.2.2")
                            ) {
                                qrEndpoint
                            } else {
                                "https://us-central1-psira-4c983.cloudfunctions.net/approveWebLogin"
                            }
                            val url = URL(targetEndpoint)
                            val conn = (url.openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"
                                connectTimeout = 15_000
                                readTimeout = 15_000
                                doOutput = true
                                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                                setRequestProperty("Authorization", "Bearer $idToken")
                            }
                            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                                writer.write(bodyJson.toString())
                                writer.flush()
                            }
                            val code = conn.responseCode
                            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                            val responseText = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                            conn.disconnect()

                            runOnUiThread {
                                setBusy(false)
                                if (code in 200..299) {
                                    updateStatus("✓ Web browser signed in & keys synced!", isError = false, isSuccess = true)
                                    Toast.makeText(this, "Web login approved!", Toast.LENGTH_LONG).show()
                                } else {
                                    updateStatus("Web login failed ($code): $responseText", isError = true)
                                }
                            }
                        } catch (e: Exception) {
                            runOnUiThread {
                                setBusy(false)
                                updateStatus("Web login failed: ${e.message}", isError = true)
                            }
                        }
                    }.start()
                }
                .addOnFailureListener { e ->
                    setBusy(false)
                    updateStatus("Auth token error: ${e.message}", isError = true)
                }
            return
        }

        Thread {
            try {
                val (androidEphPubB64, encryptedKeyB64) =
                    ECDHKeyManager.encryptPrivateKeyForWebPairing(this, webEphPubB64)

                val payload = mapOf(
                    "ephPubKey" to androidEphPubB64,
                    "encryptedKey" to encryptedKeyB64,
                    "uid" to currentUid,
                    "createdAt" to ServerValue.TIMESTAMP
                )

                FirebaseDatabase.getInstance()
                    .getReference("qr_pairing")
                    .child(sessionId)
                    .setValue(payload)
                    .addOnSuccessListener {
                        runOnUiThread {
                            setBusy(false)
                            updateStatus("✓ Web device linked! Key transferred securely.", isError = false, isSuccess = true)
                            Toast.makeText(this, "Web device linked successfully", Toast.LENGTH_LONG).show()
                        }
                    }
                    .addOnFailureListener { e ->
                        runOnUiThread {
                            setBusy(false)
                            updateStatus("Firebase write failed: ${e.message}", isError = true)
                        }
                    }
            } catch (e: Exception) {
                runOnUiThread {
                    setBusy(false)
                    updateStatus("Key transfer failed: ${e.message}", isError = true)
                }
            }
        }.start()
    }

    private fun setBusy(busy: Boolean) {
        btnScanQr.isEnabled = !busy
        btnLinkManual.isEnabled = !busy
    }

    private fun updateStatus(message: String, isError: Boolean, isSuccess: Boolean = false) {
        tvLinkStatus.text = message
        tvLinkStatus.setTextColor(
            when {
                isError -> Color.parseColor("#FF5252")
                isSuccess -> Color.parseColor("#4CD964")
                else -> Color.parseColor("#B0B0B0")
            }
        )
    }
}
