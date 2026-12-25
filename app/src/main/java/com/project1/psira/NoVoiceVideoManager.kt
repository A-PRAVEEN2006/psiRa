package com.project1.psira

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import org.webrtc.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages FaceFeed (video-only "No Voice Video Call") inside DirectChatActivity.
 *
 * Key guarantees:
 * - Strictly video-only (zero audio tracks, no RECORD_AUDIO permission).
 * - All heavy WebRTC / Camera2 init, start, and teardown run off the main thread
 *   on a dedicated single-thread executor so toggling FaceFeed never lags/freezes UI.
 * - Immediately displays local live self-preview while waiting for the peer's feed,
 *   then switches seamlessly to the peer's live stream as soon as their video arrives.
 */
class NoVoiceVideoManager(
    private val context: Context,
    private val myUid: String,
    private val targetUid: String,
    private val remoteRenderer: SurfaceViewRenderer,
    private val listener: Listener
) {
    interface Listener {
        fun onRemoteVideoStateChanged(active: Boolean, statusText: String)
        fun onLocalCameraStateChanged(active: Boolean)
        fun onError(message: String)
    }

    companion object {
        private const val TAG = "NoVoiceVideoManager"
        private val factoryInitialized = AtomicBoolean(false)
    }

    private val channelName = if (myUid < targetUid) "${myUid}_$targetUid" else "${targetUid}_$myUid"
    private val isOfferer = myUid < targetUid

    private val db = FirebaseDatabase.getInstance()
    private val nvvcRef = db.getReference("presence").child(channelName).child("nvvc")
    private val myStateRef = nvvcRef.child("state").child(myUid)
    private val targetStateRef = nvvcRef.child("state").child(targetUid)
    private val signalRef = nvvcRef.child("signal")

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile private var isDestroyed = false
    @Volatile private var rendererInitialized = false
    private var eglBase: EglBase? = null

    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var videoSource: VideoSource? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null

    private var isLocalDescriptionSet = false
    private var isRemoteDescriptionSet = false
    private val pendingRemoteIce = ArrayList<IceCandidate>()

    @Volatile private var myActive = false
    @Volatile private var targetActive = false
    @Volatile private var targetOnline = false
    private var showingRemoteStream = false
    private var currentSessionKey = ""
    private var isFrontCamera = true

    private var targetStateListener: ValueEventListener? = null
    private var targetPresenceListener: ValueEventListener? = null
    private var offerListener: ValueEventListener? = null
    private var answerListener: ValueEventListener? = null
    private var iceListener: ChildEventListener? = null

    private var currentLocalSessionId = ""
    private var lastHandledOfferId = ""
    private var lastHandledAnswerId = ""

    init {
        executor.execute {
            if (isDestroyed) return@execute
            initFactoryAndRenderer()
            mainHandler.post {
                if (!isDestroyed) attachPresenceListeners()
            }
        }
    }

    private fun initFactoryAndRenderer() {
        try {
            if (factoryInitialized.compareAndSet(false, true)) {
                val opts = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .setFieldTrials("WebRTC-H264HighProfile/Enabled/")
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(opts)
            }

            val egl = EglBase.create()
            eglBase = egl

            mainHandler.post {
                if (!isDestroyed && !rendererInitialized) {
                    try {
                        remoteRenderer.init(egl.eglBaseContext, null)
                        remoteRenderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                        remoteRenderer.setEnableHardwareScaler(true)
                        remoteRenderer.setMirror(true)
                        rendererInitialized = true
                    } catch (e: Exception) {
                        Log.w(TAG, "Renderer init error: ${e.message}")
                    }
                }
            }

            val eglCtx = egl.eglBaseContext
            peerConnectionFactory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglCtx, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglCtx))
                .setOptions(PeerConnectionFactory.Options())
                .createPeerConnectionFactory()
        } catch (e: Exception) {
            Log.e(TAG, "Factory init failed: ${e.message}", e)
            mainHandler.post { listener.onError("FaceFeed init failed") }
        }
    }

    private fun attachPresenceListeners() {
        val targetOnlineRef = db.getReference("presence").child(channelName).child(targetUid).child("online")
        targetPresenceListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (isDestroyed) return
                targetOnline = snapshot.getValue(Boolean::class.java) == true
                evaluateSessionState()
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        targetOnlineRef.addValueEventListener(targetPresenceListener!!)

        targetStateListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (isDestroyed) return
                targetActive = snapshot.child("active").getValue(Boolean::class.java) == true
                evaluateSessionState()
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        targetStateRef.addValueEventListener(targetStateListener!!)
    }

    fun setLocalEnabled(enabled: Boolean) {
        if (isDestroyed || myActive == enabled) return
        myActive = enabled
        publishMyState(enabled)
        listener.onLocalCameraStateChanged(enabled)
        evaluateSessionState()
    }

    fun isLocalEnabled(): Boolean = myActive

    fun flipCamera() {
        executor.execute {
            val capturer = videoCapturer ?: return@execute
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFront: Boolean) {
                    isFrontCamera = isFront
                    if (!showingRemoteStream && rendererInitialized) {
                        mainHandler.post {
                            try {
                                remoteRenderer.setMirror(isFront)
                            } catch (_: Exception) {}
                        }
                    }
                }

                override fun onCameraSwitchError(error: String?) {
                    Log.w(TAG, "Camera switch error: $error")
                }
            })
        }
    }

    fun disconnect(clearToggle: Boolean = true) {
        if (clearToggle && myActive) {
            myActive = false
            mainHandler.post { listener.onLocalCameraStateChanged(false) }
        }
        publishMyState(false)
        clearMySignaling()
        currentSessionKey = ""
        lastHandledOfferId = ""
        lastHandledAnswerId = ""
        showingRemoteStream = false
        executor.execute { tearDownPeerConnection() }
        val status = if (!targetOnline) "Left chat" else "Video Off"
        mainHandler.post { listener.onRemoteVideoStateChanged(false, status) }
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        myActive = false
        publishMyState(false)
        clearMySignaling()
        detachSignalListeners()
        targetStateListener?.let { targetStateRef.removeEventListener(it) }
        targetPresenceListener?.let {
            db.getReference("presence").child(channelName).child(targetUid).child("online")
                .removeEventListener(it)
        }
        mainHandler.post {
            try {
                if (rendererInitialized) {
                    remoteRenderer.release()
                    rendererInitialized = false
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing renderer: ${e.message}")
            }
        }
        executor.execute {
            tearDownPeerConnection()
            try {
                peerConnectionFactory?.dispose()
                peerConnectionFactory = null
            } catch (e: Exception) {
                Log.w(TAG, "Error disposing factory: ${e.message}")
            }
            try {
                eglBase?.release()
                eglBase = null
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing eglBase: ${e.message}")
            }
        }
        executor.shutdown()
    }

    private fun publishMyState(active: Boolean) {
        try {
            val data = mapOf("active" to active, "ts" to System.currentTimeMillis())
            myStateRef.onDisconnect().updateChildren(mapOf("active" to false))
            myStateRef.setValue(data)
        } catch (_: Exception) {}
    }

    private fun evaluateSessionState() {
        if (isDestroyed) return

        // Neither user active -> full teardown & hide window
        if (!myActive && !targetActive) {
            currentSessionKey = ""
            showingRemoteStream = false
            clearMySignaling()
            executor.execute { tearDownPeerConnection() }
            mainHandler.post {
                listener.onRemoteVideoStateChanged(false, if (!targetOnline) "Left chat" else "Video Off")
            }
            return
        }

        // Only I am ON while peer is offline/left chat -> show instant local self-preview without WebRTC deadlock
        if (myActive && !targetOnline) {
            val previewKey = "self_only"
            if (currentSessionKey == previewKey) return
            currentSessionKey = previewKey
            showingRemoteStream = false
            clearMySignaling()
            executor.execute {
                tearDownPeerConnection()
                startLocalPreviewOnly()
            }
            return
        }

        // Peer is online and at least one of us is active -> run full P2P video-only WebRTC
        val desiredKey = "me=$myActive|peer=$targetActive|online=$targetOnline"
        if (desiredKey == currentSessionKey && peerConnection != null) return
        currentSessionKey = desiredKey

        if (!targetActive) {
            showingRemoteStream = false
            if (!myActive) {
                mainHandler.post { listener.onRemoteVideoStateChanged(false, "Video Off") }
            }
        }

        executor.execute {
            if (!isDestroyed) startVideoOnlySession()
        }
    }

    private fun startLocalPreviewOnly() {
        val factory = peerConnectionFactory ?: return
        val egl = eglBase ?: return
        try {
            val capturer = createCameraCapturer() ?: return
            videoCapturer = capturer
            surfaceTextureHelper = SurfaceTextureHelper.create("NvvcPreviewThread", egl.eglBaseContext)
            videoSource = factory.createVideoSource(false)
            capturer.initialize(surfaceTextureHelper, context, videoSource!!.capturerObserver)
            capturer.startCapture(480, 640, 24)

            val track = factory.createVideoTrack("nvvc_preview_$myUid", videoSource)
            track.setEnabled(true)
            localVideoTrack = track

            mainHandler.post {
                if (!isDestroyed && rendererInitialized && !showingRemoteStream) {
                    remoteRenderer.setMirror(isFrontCamera)
                    track.addSink(remoteRenderer)
                    listener.onRemoteVideoStateChanged(true, "YOU • ON")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Self preview failed: ${e.message}", e)
            mainHandler.post { listener.onError("Camera error: ${e.message}") }
        }
    }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context)
        val deviceNames = enumerator.deviceNames
        val chosenName = deviceNames.firstOrNull {
            if (isFrontCamera) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
        } ?: deviceNames.firstOrNull() ?: run {
            mainHandler.post { listener.onError("No camera available") }
            return null
        }
        return enumerator.createCapturer(chosenName, null) ?: run {
            mainHandler.post { listener.onError("Unable to open camera") }
            null
        }
    }

    private fun startVideoOnlySession() {
        tearDownPeerConnection()
        detachSignalListeners()
        clearMySignaling()

        val factory = peerConnectionFactory ?: return
        isLocalDescriptionSet = false
        isRemoteDescriptionSet = false
        pendingRemoteIce.clear()
        showingRemoteStream = false

        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:132.226.120.167:3478").createIceServer(),
            PeerConnection.IceServer.builder("turn:132.226.120.167:3478")
                .setUsername("psira")
                .setPassword("94aa22dcea59f05adf0e9380fb663ee3")
                .createIceServer(),
            PeerConnection.IceServer.builder("turn:132.226.120.167:3478?transport=tcp")
                .setUsername("psira")
                .setPassword("94aa22dcea59f05adf0e9380fb663ee3")
                .createIceServer()
        )

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        currentLocalSessionId = System.currentTimeMillis().toString()

        val pc = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null || isDestroyed) return
                val payload = mapOf(
                    "sdpMid" to candidate.sdpMid,
                    "sdpMLineIndex" to candidate.sdpMLineIndex,
                    "sdp" to candidate.sdp,
                    "session" to currentLocalSessionId
                )
                signalRef.child("ice").child(myUid).push().setValue(payload)
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack && !isDestroyed && targetActive) {
                    attachRemoteVideoTrack(track)
                }
            }

            override fun onAddStream(stream: MediaStream?) {
                val track = stream?.videoTracks?.firstOrNull() ?: return
                if (!isDestroyed && targetActive) {
                    attachRemoteVideoTrack(track)
                }
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                if (isDestroyed) return
                if (newState == PeerConnection.PeerConnectionState.DISCONNECTED ||
                    newState == PeerConnection.PeerConnectionState.FAILED ||
                    newState == PeerConnection.PeerConnectionState.CLOSED
                ) {
                    mainHandler.post {
                        if (!targetActive || !targetOnline) {
                            showingRemoteStream = false
                            if (!myActive) {
                                listener.onRemoteVideoStateChanged(false, if (!targetOnline) "Left chat" else "Video Off")
                            }
                        }
                    }
                }
            }

            override fun onSignalingChange(s: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(arr: Array<out IceCandidate>?) {}
            override fun onRemoveStream(s: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
        }) ?: run {
            mainHandler.post { listener.onError("Failed to create video connection") }
            return
        }

        peerConnection = pc

        if (myActive) {
            startLocalCameraCapture(factory, pc)
        } else {
            pc.addTransceiver(
                MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
                RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY)
            )
        }

        attachSignalListeners()

        if (isOfferer) {
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
            }
            pc.createOffer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (desc == null || isDestroyed || peerConnection != pc) return
                    pc.setLocalDescription(object : SimpleSdpObserver() {
                        override fun onSetSuccess() {
                            isLocalDescriptionSet = true
                            val offerMap = mapOf(
                                "sdp" to desc.description,
                                "type" to desc.type.canonicalForm(),
                                "id" to currentLocalSessionId,
                                "from" to myUid
                            )
                            signalRef.child("offer").onDisconnect().removeValue()
                            signalRef.child("offer").setValue(offerMap)
                        }
                    }, desc)
                }
            }, constraints)
        }
    }

    private fun attachRemoteVideoTrack(track: VideoTrack) {
        mainHandler.post {
            if (isDestroyed || !rendererInitialized) return@post
            try {
                localVideoTrack?.removeSink(remoteRenderer)
                remoteVideoTrack?.removeSink(remoteRenderer)
            } catch (_: Exception) {}
            remoteVideoTrack = track
            showingRemoteStream = true
            remoteRenderer.setMirror(false)
            track.setEnabled(true)
            track.addSink(remoteRenderer)
            listener.onRemoteVideoStateChanged(true, "CAM ON")
        }
    }

    private fun startLocalCameraCapture(factory: PeerConnectionFactory, pc: PeerConnection) {
        val egl = eglBase ?: return
        try {
            val capturer = createCameraCapturer() ?: return
            videoCapturer = capturer
            surfaceTextureHelper = SurfaceTextureHelper.create("NvvcCaptureThread", egl.eglBaseContext)
            videoSource = factory.createVideoSource(false)
            capturer.initialize(surfaceTextureHelper, context, videoSource!!.capturerObserver)
            capturer.startCapture(480, 640, 24)

            val track = factory.createVideoTrack("nvvc_video_$myUid", videoSource)
            track.setEnabled(true)
            localVideoTrack = track
            pc.addTrack(track, listOf("nvvc_stream"))

            // Show live self-preview immediately until peer's video arrives!
            if (!targetActive) {
                mainHandler.post {
                    if (!isDestroyed && rendererInitialized && !showingRemoteStream) {
                        remoteRenderer.setMirror(isFrontCamera)
                        track.addSink(remoteRenderer)
                        listener.onRemoteVideoStateChanged(true, "YOU • ON")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start camera capture: ${e.message}", e)
            mainHandler.post { listener.onError("Camera error: ${e.message}") }
        }
    }

    private fun attachSignalListeners() {
        if (!isOfferer) {
            offerListener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (isDestroyed) return
                    val from = snapshot.child("from").getValue(String::class.java) ?: return
                    if (from != targetUid) return
                    val id = snapshot.child("id").getValue(String::class.java) ?: return
                    if (id == lastHandledOfferId) return
                    val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return
                    lastHandledOfferId = id

                    executor.execute {
                        val pc = peerConnection ?: return@execute
                        val offer = SessionDescription(SessionDescription.Type.OFFER, sdp)
                        pc.setRemoteDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                isRemoteDescriptionSet = true
                                drainPendingIce(pc)
                                val constraints = MediaConstraints().apply {
                                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
                                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                                }
                                pc.createAnswer(object : SimpleSdpObserver() {
                                    override fun onCreateSuccess(desc: SessionDescription?) {
                                        if (desc == null || isDestroyed || peerConnection != pc) return
                                        pc.setLocalDescription(object : SimpleSdpObserver() {
                                            override fun onSetSuccess() {
                                                isLocalDescriptionSet = true
                                                val ansMap = mapOf(
                                                    "sdp" to desc.description,
                                                    "type" to desc.type.canonicalForm(),
                                                    "id" to id,
                                                    "from" to myUid
                                                )
                                                signalRef.child("answer").onDisconnect().removeValue()
                                                signalRef.child("answer").setValue(ansMap)
                                            }
                                        }, desc)
                                    }
                                }, constraints)
                            }
                        }, offer)
                    }
                }

                override fun onCancelled(error: DatabaseError) {}
            }
            signalRef.child("offer").addValueEventListener(offerListener!!)
        } else {
            answerListener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (isDestroyed) return
                    val from = snapshot.child("from").getValue(String::class.java) ?: return
                    if (from != targetUid) return
                    val id = snapshot.child("id").getValue(String::class.java) ?: return
                    if (id != currentLocalSessionId || id == lastHandledAnswerId) return
                    val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return
                    lastHandledAnswerId = id

                    executor.execute {
                        val pc = peerConnection ?: return@execute
                        val ans = SessionDescription(SessionDescription.Type.ANSWER, sdp)
                        pc.setRemoteDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                isRemoteDescriptionSet = true
                                drainPendingIce(pc)
                            }
                        }, ans)
                    }
                }

                override fun onCancelled(error: DatabaseError) {}
            }
            signalRef.child("answer").addValueEventListener(answerListener!!)
        }

        iceListener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, prev: String?) {
                if (isDestroyed) return
                val sdpMid = snapshot.child("sdpMid").getValue(String::class.java) ?: return
                val sdpMLineIndex = snapshot.child("sdpMLineIndex").getValue(Int::class.java) ?: return
                val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return
                val candidate = IceCandidate(sdpMid, sdpMLineIndex, sdp)
                executor.execute {
                    val pc = peerConnection
                    if (pc != null && isRemoteDescriptionSet) {
                        pc.addIceCandidate(candidate)
                    } else {
                        pendingRemoteIce.add(candidate)
                    }
                }
            }

            override fun onChildChanged(s: DataSnapshot, p: String?) {}
            override fun onChildRemoved(s: DataSnapshot) {}
            override fun onChildMoved(s: DataSnapshot, p: String?) {}
            override fun onCancelled(e: DatabaseError) {}
        }
        signalRef.child("ice").child(targetUid).addChildEventListener(iceListener!!)
    }

    private fun drainPendingIce(pc: PeerConnection) {
        for (c in pendingRemoteIce) {
            pc.addIceCandidate(c)
        }
        pendingRemoteIce.clear()
    }

    private fun detachSignalListeners() {
        offerListener?.let { signalRef.child("offer").removeEventListener(it) }
        offerListener = null
        answerListener?.let { signalRef.child("answer").removeEventListener(it) }
        answerListener = null
        iceListener?.let { signalRef.child("ice").child(targetUid).removeEventListener(it) }
        iceListener = null
    }

    private fun clearMySignaling() {
        try {
            if (isOfferer) {
                signalRef.child("offer").removeValue()
            } else {
                signalRef.child("answer").removeValue()
            }
            signalRef.child("ice").child(myUid).removeValue()
        } catch (_: Exception) {}
    }

    private fun tearDownPeerConnection() {
        val rTrack = remoteVideoTrack
        val lTrack = localVideoTrack
        if (rTrack != null || lTrack != null) {
            mainHandler.post {
                try { rTrack?.removeSink(remoteRenderer) } catch (_: Exception) {}
                try { lTrack?.removeSink(remoteRenderer) } catch (_: Exception) {}
            }
        }
        remoteVideoTrack = null

        try { videoCapturer?.stopCapture() } catch (_: Exception) {}
        try { videoCapturer?.dispose() } catch (_: Exception) {}
        videoCapturer = null

        try { localVideoTrack?.dispose() } catch (_: Exception) {}
        localVideoTrack = null

        try { videoSource?.dispose() } catch (_: Exception) {}
        videoSource = null

        try { surfaceTextureHelper?.dispose() } catch (_: Exception) {}
        surfaceTextureHelper = null

        try {
            peerConnection?.close()
            peerConnection?.dispose()
        } catch (_: Exception) {}
        peerConnection = null

        isLocalDescriptionSet = false
        isRemoteDescriptionSet = false
        pendingRemoteIce.clear()
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
