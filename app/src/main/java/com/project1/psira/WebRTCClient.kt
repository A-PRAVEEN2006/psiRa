package com.project1.psira

import android.content.Context
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.ArrayList

class WebRTCClient(
    private val context: Context,
    private val myUid: String,
    private val targetUid: String,
    private val listener: WebRTCListener,
    private val isVideoCall: Boolean = false,
    private val localRenderer: SurfaceViewRenderer? = null,
    private val remoteRenderer: SurfaceViewRenderer? = null,
    initialMuted: Boolean = false,
    initialCameraOff: Boolean = false
) {
    interface WebRTCListener {
        fun onCallReady()
        fun onCallEnded()
        fun onCallError(error: com.project1.psira.error.PsiRaError) {}
    }

    companion object {
        private val factoryInitialized = java.util.concurrent.atomic.AtomicBoolean(false)
    }

    private val db = FirebaseDatabase.getInstance()
    private val signalingRef = db.getReference("calls").child(targetUid)
    private val mySignalingRef = db.getReference("calls").child(myUid)

    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var localAudioTrack: AudioTrack? = null
    private var audioSource: AudioSource? = null
    private var eglBase: EglBase? = null
    private var videoCapturer: VideoCapturer? = null
    private var videoSource: VideoSource? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null

    private var isLocalDescriptionSet = false
    private var isRemoteDescriptionSet = false
    private var currentMuted = initialMuted
    private var currentCameraOff = initialCameraOff
    private val iceCandidateQueue = ArrayList<IceCandidate>()
    private val isClosed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val disconnectGraceRunnable = Runnable {
        if (!isClosed.get()) {
            listener.onCallEnded()
        }
    }

    private fun showToast(msg: String) {
        (context as? android.app.Activity)?.runOnUiThread {
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    init {
        initPeerConnectionFactory(context)
        if (isVideoCall) {
            eglBase = EglBase.create()
            initVideoRenderers()
        }
        peerConnectionFactory = createPeerConnectionFactory()
        peerConnection = createPeerConnection()
    }

    private fun initVideoRenderers() {
        val eglContext = eglBase?.eglBaseContext ?: return
        remoteRenderer?.apply {
            init(eglContext, null)
            setEnableHardwareScaler(true)
        }
        localRenderer?.apply {
            init(eglContext, null)
            setMirror(true)
            setZOrderMediaOverlay(true)
            setEnableHardwareScaler(true)
        }
    }

    private fun initPeerConnectionFactory(context: Context) {
        if (factoryInitialized.compareAndSet(false, true)) {
            val options = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .setEnableInternalTracer(true)
                .setFieldTrials("WebRTC-H264HighProfile/Enabled/")
                .createInitializationOptions()
            PeerConnectionFactory.initialize(options)
        }
    }

    private fun createPeerConnectionFactory(): PeerConnectionFactory {
        val adm = JavaAudioDeviceModule.builder(context)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        audioDeviceModule = adm

        adm.setMicrophoneMute(currentMuted)
        adm.setSpeakerMute(false)

        val builder = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setOptions(PeerConnectionFactory.Options())

        if (isVideoCall && eglBase != null) {
            val eglContext = eglBase!!.eglBaseContext
            builder
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglContext, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglContext))
        }

        return builder.createPeerConnectionFactory()
    }

    private fun createPeerConnection(): PeerConnection? {
        val iceServers = ArrayList<PeerConnection.IceServer>()
        // Voice calls use Firebase signaling + Google STUN; Oracle STUN/TURN is reserved for Video calls
        iceServers.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        if (isVideoCall) {
            iceServers.add(PeerConnection.IceServer.builder("stun:132.226.120.167:3478").createIceServer())
            iceServers.add(
                PeerConnection.IceServer.builder("turn:132.226.120.167:3478")
                    .setUsername("psira")
                    .setPassword("94aa22dcea59f05adf0e9380fb663ee3")
                    .createIceServer()
            )
            iceServers.add(
                PeerConnection.IceServer.builder("turn:132.226.120.167:3478?transport=tcp")
                    .setUsername("psira")
                    .setPassword("94aa22dcea59f05adf0e9380fb663ee3")
                    .createIceServer()
            )
        }

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers)
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN

        return peerConnectionFactory?.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                val candidateMap = mapOf(
                    "sdpMid" to candidate.sdpMid,
                    "sdpMLineIndex" to candidate.sdpMLineIndex,
                    "sdp" to candidate.sdp
                )
                mySignalingRef.child("iceCandidates").push().setValue(candidateMap)
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                if (isClosed.get()) return
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        mainHandler.removeCallbacks(disconnectGraceRunnable)
                        listener.onCallReady()
                    }
                    PeerConnection.IceConnectionState.FAILED -> {
                        mainHandler.removeCallbacks(disconnectGraceRunnable)
                        listener.onCallError(
                            com.project1.psira.error.PsiRaError.CallSetupFailed("ICE connection failed")
                        )
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        // Allow transient ICE drops (e.g. Wi-Fi/5G handoff) 6s to recover before ending
                        mainHandler.removeCallbacks(disconnectGraceRunnable)
                        mainHandler.postDelayed(disconnectGraceRunnable, 6000L)
                    }
                    PeerConnection.IceConnectionState.CLOSED -> {
                        mainHandler.removeCallbacks(disconnectGraceRunnable)
                        listener.onCallEnded()
                    }
                    else -> Unit
                }
            }
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is AudioTrack) {
                    track.setEnabled(true)
                    track.setVolume(1.0)
                    (context as? android.app.Activity)?.runOnUiThread {
                        android.widget.Toast.makeText(
                            context,
                            if (isVideoCall) "Secure Video Stream Active" else "Secure Voice Stream Active",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                } else if (track is VideoTrack && isVideoCall) {
                    track.setEnabled(true)
                    remoteVideoTrack = track
                    (context as? android.app.Activity)?.runOnUiThread {
                        remoteRenderer?.let { track.addSink(it) }
                    }
                }
            }
        })
    }

    private fun createCameraCapturer(): VideoCapturer? {
        val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) {
            Camera2Enumerator(context)
        } else {
            Camera1Enumerator(false)
        }
        val deviceNames = enumerator.deviceNames
        // Prefer front camera first
        for (name in deviceNames) {
            if (enumerator.isFrontFacing(name)) {
                enumerator.createCapturer(name, null)?.let { return it }
            }
        }
        for (name in deviceNames) {
            if (!enumerator.isFrontFacing(name)) {
                enumerator.createCapturer(name, null)?.let { return it }
            }
        }
        return null
    }

    private fun startLocalVideo() {
        val eglContext = eglBase?.eglBaseContext ?: return
        val capturer = createCameraCapturer() ?: run {
            showToast("Camera unavailable")
            return
        }
        videoCapturer = capturer
        surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglContext)
        videoSource = peerConnectionFactory?.createVideoSource(capturer.isScreencast)
        capturer.initialize(surfaceTextureHelper, context, videoSource?.capturerObserver)
        try {
            capturer.startCapture(640, 480, 30)
        } catch (e: Exception) {
            showToast("Camera capture error: ${e.message}")
        }
        localVideoTrack = peerConnectionFactory?.createVideoTrack("102", videoSource)
        localVideoTrack?.setEnabled(!currentCameraOff)
        localRenderer?.let { localVideoTrack?.addSink(it) }
        peerConnection?.addTrack(localVideoTrack)
    }

    fun startCall() {
        audioSource = peerConnectionFactory?.createAudioSource(MediaConstraints())
        localAudioTrack = peerConnectionFactory?.createAudioTrack("101", audioSource)
        localAudioTrack?.setEnabled(!currentMuted)
        peerConnection?.addTrack(localAudioTrack)

        if (isVideoCall) {
            startLocalVideo()
        }

        val mediaConstraints = MediaConstraints()
        mediaConstraints.mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        if (isVideoCall) {
            mediaConstraints.mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }

        peerConnection?.createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {
                peerConnection?.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        isLocalDescriptionSet = true
                        signalingRef.child("offer").setValue(sdp.description)
                    }
                    override fun onCreateFailure(p0: String?) { showToast("Offer Set Failed: $p0") }
                    override fun onSetFailure(p0: String?) { showToast("Offer Set Failure: $p0") }
                }, sdp)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(p0: String?) { showToast("Offer Create Failed: $p0") }
            override fun onSetFailure(p0: String?) {}
        }, mediaConstraints)

        listenForAnswer()
        listenForIceCandidates(targetUid)
    }

    fun acceptCall() {
        audioSource = peerConnectionFactory?.createAudioSource(MediaConstraints())
        localAudioTrack = peerConnectionFactory?.createAudioTrack("101", audioSource)
        localAudioTrack?.setEnabled(!currentMuted)
        peerConnection?.addTrack(localAudioTrack)

        if (isVideoCall) {
            startLocalVideo()
        }

        listenForOffer()
        listenForIceCandidates(targetUid)
    }

    private fun listenForOffer() {
        offerListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (isRemoteDescriptionSet) return
                val sdpDescription = snapshot.getValue(String::class.java) ?: return
                val sdp = SessionDescription(SessionDescription.Type.OFFER, sdpDescription)
                peerConnection?.setRemoteDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        isRemoteDescriptionSet = true
                        drainIceCandidates()
                        createAnswer()
                    }
                    override fun onCreateFailure(p0: String?) { showToast("Offer Processing Failed: $p0") }
                    override fun onSetFailure(p0: String?) { showToast("Offer Processing Failure: $p0") }
                }, sdp)
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        mySignalingRef.child("offer").addValueEventListener(offerListener!!)
    }

    private fun createAnswer() {
        val mediaConstraints = MediaConstraints()
        mediaConstraints.mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        if (isVideoCall) {
            mediaConstraints.mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }

        peerConnection?.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {
                peerConnection?.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        isLocalDescriptionSet = true
                        mySignalingRef.child("answer").setValue(sdp.description)
                    }
                    override fun onCreateFailure(p0: String?) { showToast("Answer set local failed: $p0") }
                    override fun onSetFailure(p0: String?) { showToast("Answer set local failure: $p0") }
                }, sdp)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(p0: String?) { showToast("Answer create failed: $p0") }
            override fun onSetFailure(p0: String?) {}
        }, mediaConstraints)
    }

    private fun listenForAnswer() {
        answerListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isLocalDescriptionSet) return // Signaling Guard: Wait for local offer to be set
                if (isRemoteDescriptionSet) return // Guard: Only set answer once
                val sdpDescription = snapshot.getValue(String::class.java) ?: return
                val sdp = SessionDescription(SessionDescription.Type.ANSWER, sdpDescription)
                peerConnection?.setRemoteDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        isRemoteDescriptionSet = true
                        drainIceCandidates()
                    }
                    override fun onCreateFailure(p0: String?) { showToast("Answer Set Failed: $p0") }
                    override fun onSetFailure(p0: String?) { showToast("Answer Set Failure: $p0") }
                }, sdp)
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        signalingRef.child("answer").addValueEventListener(answerListener!!)
    }

    private fun listenForIceCandidates(remoteUid: String) {
        iceListener = object : com.google.firebase.database.ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val sdpMid = snapshot.child("sdpMid").getValue(String::class.java) ?: return
                val sdpMLineIndex = snapshot.child("sdpMLineIndex").getValue(Int::class.java) ?: return
                val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return
                
                val candidate = IceCandidate(sdpMid, sdpMLineIndex, sdp)
                synchronized(iceCandidateQueue) {
                    if (isRemoteDescriptionSet) {
                        peerConnection?.addIceCandidate(candidate)
                    } else {
                        iceCandidateQueue.add(candidate)
                    }
                }
            }
            override fun onChildChanged(p0: DataSnapshot, p1: String?) {}
            override fun onChildRemoved(p0: DataSnapshot) {}
            override fun onChildMoved(p0: DataSnapshot, p1: String?) {}
            override fun onCancelled(p0: DatabaseError) {
                listener.onCallError(
                    com.project1.psira.error.PsiRaError.CallSetupFailed("ICE signaling cancelled: ${p0.message}")
                )
            }
        }
        db.getReference("calls").child(remoteUid).child("iceCandidates").addChildEventListener(iceListener!!)
    }


    private fun drainIceCandidates() {
        synchronized(iceCandidateQueue) {
            for (candidate in iceCandidateQueue) {
                peerConnection?.addIceCandidate(candidate)
            }
            iceCandidateQueue.clear()
        }
    }

    fun toggleMute(isMuted: Boolean) {
        currentMuted = isMuted
        localAudioTrack?.setEnabled(!isMuted)
        try {
            audioDeviceModule?.setMicrophoneMute(isMuted)
        } catch (_: Exception) {}
    }

    fun toggleVideo(isCameraOff: Boolean) {
        currentCameraOff = isCameraOff
        localVideoTrack?.setEnabled(!isCameraOff)
    }

    fun switchCamera() {
        (videoCapturer as? CameraVideoCapturer)?.switchCamera(null)
    }

    private var offerListener: ValueEventListener? = null
    private var answerListener: ValueEventListener? = null
    private var iceListener: com.google.firebase.database.ChildEventListener? = null

    fun close() {
        if (!isClosed.compareAndSet(false, true)) return

        mainHandler.removeCallbacks(disconnectGraceRunnable)
        offerListener?.let { mySignalingRef.child("offer").removeEventListener(it) }
        answerListener?.let { signalingRef.child("answer").removeEventListener(it) }
        iceListener?.let { db.getReference("calls").child(targetUid).child("iceCandidates").removeEventListener(it) }
        offerListener = null
        answerListener = null
        iceListener = null

        val capturer = videoCapturer; videoCapturer = null
        val vSource = videoSource; videoSource = null
        val texHelper = surfaceTextureHelper; surfaceTextureHelper = null
        val lTrack = localVideoTrack; localVideoTrack = null
        val rTrack = remoteVideoTrack; remoteVideoTrack = null
        val lAudio = localAudioTrack; localAudioTrack = null
        val aSource = audioSource; audioSource = null
        val pc = peerConnection; peerConnection = null
        val adm = audioDeviceModule; audioDeviceModule = null
        val pcf = peerConnectionFactory; peerConnectionFactory = null
        val egl = eglBase; eglBase = null

        // Detach and release SurfaceViewRenderers cleanly on UI thread without blocking on native teardown
        mainHandler.post {
            try { localRenderer?.let { lTrack?.removeSink(it) } } catch (_: Exception) {}
            try { remoteRenderer?.let { rTrack?.removeSink(it) } } catch (_: Exception) {}
            try { localRenderer?.release() } catch (_: Exception) {}
            try { remoteRenderer?.release() } catch (_: Exception) {}
        }

        isLocalDescriptionSet = false
        isRemoteDescriptionSet = false
        synchronized(iceCandidateQueue) { iceCandidateQueue.clear() }

        // Offload blocking Camera2/WebRTC/EGL native disposal off the main thread so the app stays responsive
        val teardownExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
        teardownExecutor.execute {
            try { capturer?.stopCapture() } catch (_: Exception) {}
            try { capturer?.dispose() } catch (_: Exception) {}
            try { lTrack?.setEnabled(false) } catch (_: Exception) {}
            try { rTrack?.setEnabled(false) } catch (_: Exception) {}
            try { lAudio?.setEnabled(false) } catch (_: Exception) {}
            try { vSource?.dispose() } catch (_: Exception) {}
            try { texHelper?.dispose() } catch (_: Exception) {}
            try { aSource?.dispose() } catch (_: Exception) {}
            try { pc?.close() } catch (_: Exception) {}
            try { pc?.dispose() } catch (_: Exception) {}
            try { adm?.release() } catch (_: Exception) {}
            try { pcf?.dispose() } catch (_: Exception) {}
            try { egl?.release() } catch (_: Exception) {}
            teardownExecutor.shutdown()
        }
    }

}
