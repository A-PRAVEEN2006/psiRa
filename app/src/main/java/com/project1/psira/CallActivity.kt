package com.project1.psira

import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import org.webrtc.SurfaceViewRenderer

class CallActivity : AppCompatActivity() {

    private val db = FirebaseDatabase.getInstance()
    private val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: ""
    private var targetUid = ""
    private var callerUid = ""
    private var callMode = "OUTGOING"
    private var callType = "voice"
    private var isVideoCall = false
    private var isCallActive = false   // starts false; true only after permission + init
    private var isMuted = false
    private var isSpeakerOn = false
    private var isCameraOff = false
    private var isOverlayVisible = true
    private var isVideoConnected = false
    private var targetName = "Agent"
    private var callConnectedTime = 0L

    private var rtcClient: WebRTCClient? = null
    private lateinit var rootCallLayout: View
    private lateinit var cardLocalPip: View
    private lateinit var layoutCallSecurity: View
    private lateinit var layoutControlDock: View
    private lateinit var tvStatus: TextView
    private lateinit var tvCallTimer: TextView
    private lateinit var tvMuteLabel: TextView
    private lateinit var tvSpeakerLabel: TextView
    private lateinit var tvVideoLabel: TextView
    private lateinit var layoutAcceptCall: View
    private lateinit var layoutCallerCenter: View
    private lateinit var viewAvatarPulse: View
    private lateinit var audioManager: android.media.AudioManager
    private lateinit var btnAccept: ImageButton
    private lateinit var btnEnd: ImageButton
    private lateinit var btnMute: ImageButton
    private lateinit var btnSpeaker: ImageButton
    private lateinit var btnToggleVideo: ImageButton
    private lateinit var btnSwitchCamera: ImageButton
    private lateinit var remoteVideoView: SurfaceViewRenderer
    private lateinit var localVideoView: SurfaceViewRenderer

    private var pulseAnimatorSet: android.animation.AnimatorSet? = null
    private var outgoingCallListener: ValueEventListener? = null
    private var incomingCallListener: ValueEventListener? = null
    private val timerHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (isCallActive && callConnectedTime > 0L) {
                val elapsedSeconds = (System.currentTimeMillis() - callConnectedTime) / 1000
                val minutes = elapsedSeconds / 60
                val seconds = elapsedSeconds % 60
                tvCallTimer.text = String.format("%02d:%02d", minutes, seconds)
                timerHandler.postDelayed(this, 1000)
            }
        }
    }

    companion object {
        private const val REQUEST_MICROPHONE = 101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_call)

        targetName = intent.getStringExtra("TARGET_NAME") ?: "Unknown Agent"
        targetUid = intent.getStringExtra("TARGET_UID") ?: ""
        callerUid = intent.getStringExtra("CALLER_UID") ?: ""
        callMode = intent.getStringExtra("CALL_MODE") ?: "OUTGOING"
        callType = intent.getStringExtra("CALL_TYPE") ?: "voice"
        isVideoCall = callType == "video"

        // Bind UI
        rootCallLayout = findViewById(R.id.rootCallLayout)
        cardLocalPip = findViewById(R.id.cardLocalPip)
        layoutCallSecurity = findViewById(R.id.layoutCallSecurity)
        layoutControlDock = findViewById(R.id.layoutControlDock)
        findViewById<TextView>(R.id.tvCallerName).text = targetName
        findViewById<TextView>(R.id.tvCallerInitial).text = targetName.take(1).uppercase()
        btnAccept = findViewById(R.id.btnAcceptCall)
        layoutAcceptCall = findViewById(R.id.layoutAcceptCall)
        layoutCallerCenter = findViewById(R.id.layoutCallerCenter)
        btnEnd = findViewById(R.id.btnEndCall)
        tvStatus = findViewById(R.id.tvCallStatus)
        tvCallTimer = findViewById(R.id.tvCallTimer)
        tvMuteLabel = findViewById(R.id.tvMuteLabel)
        tvSpeakerLabel = findViewById(R.id.tvSpeakerLabel)
        tvVideoLabel = findViewById(R.id.tvVideoLabel)
        viewAvatarPulse = findViewById(R.id.viewAvatarPulse)
        btnMute = findViewById(R.id.btnMute)
        btnSpeaker = findViewById(R.id.btnSpeaker)
        btnToggleVideo = findViewById(R.id.btnToggleVideo)
        btnSwitchCamera = findViewById(R.id.btnSwitchCamera)
        remoteVideoView = findViewById(R.id.remoteVideoView)
        localVideoView = findViewById(R.id.localVideoView)

        if (isVideoCall) {
            remoteVideoView.visibility = View.VISIBLE
            cardLocalPip.visibility = View.VISIBLE
            localVideoView.visibility = View.VISIBLE
            findViewById<View>(R.id.layoutToggleVideo).visibility = View.VISIBLE
            findViewById<View>(R.id.layoutSwitchCamera).visibility = View.VISIBLE
        }

        startPulseAnimation()

        audioManager = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        isSpeakerOn = isVideoCall

        bindControlListeners()
        setupDraggablePip()
        setupOverlayTapToggle()
        applyMuteState()
        applySpeakerState()
        if (isVideoCall) applyVideoState()

        // ── Step 1: Check permission BEFORE starting anything ──
        val hasAudio = ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val hasCamera = !isVideoCall || ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasAudio && hasCamera) {
            // Permission already granted — start call immediately
            initCallSession()
        } else {
            // Show a waiting state and request permission
            tvStatus.text = if (isVideoCall) "Requesting Camera & Microphone Access..." else "Requesting Microphone Access..."
            layoutAcceptCall.visibility = View.GONE
            val perms = if (isVideoCall) {
                arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.CAMERA)
            } else {
                arrayOf(android.Manifest.permission.RECORD_AUDIO)
            }
            ActivityCompat.requestPermissions(this, perms, REQUEST_MICROPHONE)
        }
    }

    private fun startPulseAnimation() {
        val scaleX = android.animation.ObjectAnimator.ofFloat(viewAvatarPulse, "scaleX", 1.0f, 1.25f, 1.0f)
        val scaleY = android.animation.ObjectAnimator.ofFloat(viewAvatarPulse, "scaleY", 1.0f, 1.25f, 1.0f)
        val alpha = android.animation.ObjectAnimator.ofFloat(viewAvatarPulse, "alpha", 0.4f, 0.8f, 0.4f)
        pulseAnimatorSet?.cancel()
        pulseAnimatorSet = android.animation.AnimatorSet().apply {
            playTogether(scaleX, scaleY, alpha)
            duration = 2000
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (isCallActive && !isFinishing && !isDestroyed) {
                        start()
                    }
                }
            })
            start()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MICROPHONE) {
            val allGranted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (allGranted) {
                // Permission just granted — now safe to start
                initCallSession()
            } else {
                Toast.makeText(
                    this,
                    if (isVideoCall) "Camera & Microphone permissions required for video call." else "Microphone permission required for secure voice.",
                    Toast.LENGTH_LONG
                ).show()
                finish()
            }
        }
    }

    /**
     * Called only after microphone permission is confirmed.
     * Starts the foreground service and WebRTC safely.
     */
    private fun initCallSession() {
        isCallActive = true

        // Audio routing (preserve user's idle/ringing toggles)
        audioManager.mode = android.media.AudioManager.MODE_IN_COMMUNICATION
        applyMuteState()
        applySpeakerState()

        // Wire notification controls → activity
        CallServiceBridge.endCallCallback = { runOnUiThread { terminateCall() } }
        CallServiceBridge.muteCallback = { muted ->
            runOnUiThread {
                isMuted = muted
                applyMuteState()
            }
        }

        // Start foreground service — safe because permission is now granted
        CallService.start(this, targetName)

        // WebRTC client
        rtcClient = WebRTCClient(
            this, myUid,
            if (callMode == "OUTGOING") targetUid else callerUid,
            object : WebRTCClient.WebRTCListener {
                override fun onCallReady() {
                    runOnUiThread {
                        if (isVideoCall) {
                            isVideoConnected = true
                            layoutCallerCenter.visibility = View.GONE
                        }
                        tvStatus.text = "SECURE CHANNEL ESTABLISHED"
                        tvStatus.setTextColor(android.graphics.Color.parseColor("#4CD964"))
                        callConnectedTime = System.currentTimeMillis()
                        tvCallTimer.visibility = View.VISIBLE
                        timerHandler.post(timerRunnable)
                        UiSoundManager.play(this@CallActivity, UiSoundManager.UiSound.CALL_CONNECT)
                        applyMuteState()
                        applySpeakerState()
                    }
                }
                override fun onCallEnded() {
                    runOnUiThread {
                        if (!isCallActive) return@runOnUiThread
                        tvStatus.text = "Connection Terminated"
                        tvStatus.setTextColor(android.graphics.Color.parseColor("#FF5252"))
                        timerHandler.postDelayed({ terminateCall() }, 800)
                    }
                }
                override fun onCallError(error: com.project1.psira.error.PsiRaError) {
                    runOnUiThread {
                        tvStatus.text = "${error.title} (${error.code})"
                        tvStatus.setTextColor(android.graphics.Color.parseColor("#FF5252"))
                        PsiRaErrorDialogs.showDialog(
                            this@CallActivity,
                            error,
                            actionLabel = "End Call",
                            onAction = { terminateCall() }
                        )
                    }
                }
            },
            isVideoCall = isVideoCall,
            localRenderer = if (isVideoCall) localVideoView else null,
            remoteRenderer = if (isVideoCall) remoteVideoView else null,
            initialMuted = isMuted,
            initialCameraOff = isCameraOff
        )

        if (callMode == "OUTGOING") {
            tvStatus.text = "Initiating Secure Uplink..."
            layoutAcceptCall.visibility = View.GONE
            UiSoundManager.play(this, UiSoundManager.UiSound.CALL_DIAL)

            var hasStarted = false
            var sawCallNode = false
            outgoingCallListener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!isCallActive) return
                    if (snapshot.exists()) {
                        sawCallNode = true
                    }
                    val status = snapshot.child("status").getValue(String::class.java)
                    when {
                        status == "accepted" && !hasStarted -> {
                            hasStarted = true
                            tvStatus.text = "Syncing Node..."
                            rtcClient?.startCall()
                        }
                        status == "rejected" || (sawCallNode && !snapshot.exists()) -> {
                            tvStatus.text = "Call Rejected / Unavailable"
                            timerHandler.postDelayed({ terminateCall() }, 1200)
                        }
                    }
                }
                override fun onCancelled(error: DatabaseError) {
                    com.project1.psira.error.PsiRaLogger.warn(
                        "CallActivity",
                        "Outgoing call listener cancelled: ${error.message}"
                    )
                }
            }
            db.getReference("calls").child(targetUid).addValueEventListener(outgoingCallListener!!)

        } else {
            // INCOMING
            val alreadyAccepted = intent.getBooleanExtra("ALREADY_ACCEPTED", false)
            val myCallRef = db.getReference("calls").child(myUid)

            if (alreadyAccepted) {
                // User already tapped Accept in the BottomSheet — go straight to connecting
                tvStatus.text = "Establishing Secure Link..."
                layoutAcceptCall.visibility = View.GONE
                rtcClient?.acceptCall()
            } else {
                // User arrived here without accepting (e.g. direct call)
                tvStatus.text = "Secure Signal Incoming..."
                layoutAcceptCall.visibility = View.VISIBLE
                btnAccept.setOnClickListener {
                    myCallRef.child("status").setValue("accepted")
                    tvStatus.text = "Connecting..."
                    layoutAcceptCall.visibility = View.GONE
                    rtcClient?.acceptCall()
                }
            }

            // If caller cancels or call node disappears — auto-close
            incomingCallListener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!isCallActive) return
                    if (!snapshot.exists()) terminateCall()
                }
                override fun onCancelled(error: DatabaseError) {
                    com.project1.psira.error.PsiRaLogger.warn(
                        "CallActivity",
                        "Incoming call listener cancelled: ${error.message}"
                    )
                }
            }
            myCallRef.addValueEventListener(incomingCallListener!!)
        }
    }

    private fun bindControlListeners() {
        btnEnd.setOnClickListener {
            if (isCallActive) terminateCall() else finish()
        }

        btnMute.setOnClickListener {
            isMuted = !isMuted
            applyMuteState()
            UiSoundManager.play(this, UiSoundManager.UiSound.CALL_MUTE)
            Toast.makeText(this, if (isMuted) "Mic Muted" else "Mic Active", Toast.LENGTH_SHORT).show()
        }

        btnSpeaker.setOnClickListener {
            isSpeakerOn = !isSpeakerOn
            applySpeakerState()
            UiSoundManager.playToggle(this, isSpeakerOn)
            Toast.makeText(this, if (isSpeakerOn) "Speaker ON" else "Handset Mode", Toast.LENGTH_SHORT).show()
        }

        btnToggleVideo.setOnClickListener {
            isCameraOff = !isCameraOff
            applyVideoState()
            UiSoundManager.playToggle(this, !isCameraOff)
            Toast.makeText(this, if (isCameraOff) "Camera Off" else "Camera On", Toast.LENGTH_SHORT).show()
        }

        btnSwitchCamera.setOnClickListener {
            rtcClient?.switchCamera()
        }
    }

    private fun applyMuteState() {
        try {
            audioManager.isMicrophoneMute = isMuted
        } catch (_: Exception) {}
        rtcClient?.toggleMute(isMuted)
        if (isMuted) {
            btnMute.setImageResource(R.drawable.ic_vec_mic_off)
            btnMute.setColorFilter(android.graphics.Color.parseColor("#FF5252"))
            tvMuteLabel.text = "Unmute"
            tvMuteLabel.setTextColor(android.graphics.Color.parseColor("#FF5252"))
        } else {
            btnMute.setImageResource(R.drawable.ic_vec_mic)
            btnMute.clearColorFilter()
            tvMuteLabel.text = "Mute"
            tvMuteLabel.setTextColor(android.graphics.Color.parseColor("#B0BEC5"))
        }
    }

    private fun applySpeakerState() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val speaker = devices.find { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (isSpeakerOn && speaker != null) audioManager.setCommunicationDevice(speaker)
                else audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = isSpeakerOn
            }
        } catch (_: Exception) {}
        if (isSpeakerOn) {
            btnSpeaker.setColorFilter(android.graphics.Color.parseColor("#4CD964"))
            tvSpeakerLabel.text = "Speaker On"
            tvSpeakerLabel.setTextColor(android.graphics.Color.parseColor("#4CD964"))
        } else {
            btnSpeaker.clearColorFilter()
            tvSpeakerLabel.text = "Speaker"
            tvSpeakerLabel.setTextColor(android.graphics.Color.parseColor("#B0BEC5"))
        }
    }

    private fun applyVideoState() {
        rtcClient?.toggleVideo(isCameraOff)
        if (isCameraOff) {
            btnToggleVideo.setColorFilter(android.graphics.Color.parseColor("#FF5252"))
            tvVideoLabel.text = "Cam Off"
            tvVideoLabel.setTextColor(android.graphics.Color.parseColor("#FF5252"))
            cardLocalPip.visibility = View.GONE
        } else {
            btnToggleVideo.clearColorFilter()
            tvVideoLabel.text = "Camera"
            tvVideoLabel.setTextColor(android.graphics.Color.parseColor("#B0BEC5"))
            if (isVideoCall) {
                cardLocalPip.visibility = View.VISIBLE
                localVideoView.visibility = View.VISIBLE
            }
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun setupDraggablePip() {
        var dX = 0f
        var dY = 0f
        cardLocalPip.setOnTouchListener { view, event ->
            val parent = view.parent as? View ?: return@setOnTouchListener false
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    dX = view.x - event.rawX
                    dY = view.y - event.rawY
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val maxX = (parent.width - view.width).coerceAtLeast(0).toFloat()
                    val maxY = (parent.height - view.height).coerceAtLeast(0).toFloat()
                    view.x = (event.rawX + dX).coerceIn(0f, maxX)
                    view.y = (event.rawY + dY).coerceIn(0f, maxY)
                    true
                }
                else -> false
            }
        }
    }

    private fun setupOverlayTapToggle() {
        val toggleOverlay = View.OnClickListener {
            if (!isVideoCall || !isVideoConnected) return@OnClickListener
            isOverlayVisible = !isOverlayVisible
            val targetAlpha = if (isOverlayVisible) 1f else 0f
            val targetVisibility = if (isOverlayVisible) View.VISIBLE else View.GONE

            if (isOverlayVisible) {
                layoutCallSecurity.visibility = View.VISIBLE
                layoutControlDock.visibility = View.VISIBLE
            }
            layoutCallSecurity.animate()
                .alpha(targetAlpha)
                .setDuration(200)
                .withEndAction {
                    if (!isOverlayVisible) layoutCallSecurity.visibility = targetVisibility
                }
                .start()
            layoutControlDock.animate()
                .alpha(targetAlpha)
                .setDuration(200)
                .withEndAction {
                    if (!isOverlayVisible) layoutControlDock.visibility = targetVisibility
                }
                .start()
        }
        remoteVideoView.setOnClickListener(toggleOverlay)
        rootCallLayout.setOnClickListener(toggleOverlay)
    }

    private fun terminateCall() {
        if (!isCallActive) return
        isCallActive = false
        timerHandler.removeCallbacksAndMessages(null)
        pulseAnimatorSet?.cancel()
        pulseAnimatorSet = null

        outgoingCallListener?.let { db.getReference("calls").child(targetUid).removeEventListener(it) }
        outgoingCallListener = null
        incomingCallListener?.let { db.getReference("calls").child(myUid).removeEventListener(it) }
        incomingCallListener = null

        val timestamp = System.currentTimeMillis()
        val duration = if (callConnectedTime > 0L) {
            (System.currentTimeMillis() - callConnectedTime) / 1000
        } else {
            0L
        }
        val type = if (callConnectedTime > 0L) {
            callMode
        } else {
            if (callMode == "OUTGOING") "OUTGOING" else "MISSED"
        }
        val logUid = if (callMode == "OUTGOING") targetUid else callerUid
        CallHistoryActivity.saveCallLog(this, targetName, logUid, timestamp, duration, type)

        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.isMicrophoneMute = false
            audioManager.mode = android.media.AudioManager.MODE_NORMAL
        } catch (_: Exception) {}

        val nodeUid = if (callMode == "OUTGOING") targetUid else myUid
        db.getReference("calls").child(nodeUid).removeValue()
        UiSoundManager.play(this, UiSoundManager.UiSound.CALL_END)
        rtcClient?.close()
        rtcClient = null
        CallService.stop(this)
        CallServiceBridge.endCallCallback = null
        CallServiceBridge.muteCallback = null
        finish()
    }

    override fun onDestroy() {
        timerHandler.removeCallbacksAndMessages(null)
        pulseAnimatorSet?.cancel()
        pulseAnimatorSet = null
        super.onDestroy()
        if (isCallActive) {
            terminateCall()
        } else {
            rtcClient?.close()
            rtcClient = null
        }
    }
}
