package com.project1.psira

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import org.webrtc.SurfaceViewRenderer
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.*
import kotlin.collections.ArrayList

class DirectChatActivity : BaseActivity() {
    private lateinit var db: DatabaseReference
    private lateinit var messageAdapter: MessageAdapter
    private lateinit var messageList: ArrayList<Message>
    private lateinit var recyclerView: RecyclerView
    private var targetUid: String? = null
    private var targetName: String? = null

    private var activeReplyMessage: Message? = null
    private lateinit var layoutReplyPreview: View
    private lateinit var tvReplySender: TextView
    private lateinit var tvReplyText: TextView
    private lateinit var btnCancelReply: ImageButton

    private var mediaRecorder: MediaRecorder? = null
    private var voiceOutputFile: File? = null
    private var isRecording = false

    private var presenceRef: DatabaseReference? = null
    private var targetPresenceListener: ValueEventListener? = null

    // --- FACEFEED (NO VOICE VIDEO CALL) & EXPANDING COMMS CAPSULE ---
    private var nvvcManager: NoVoiceVideoManager? = null
    private var btnFaceFeed: ImageButton? = null
    private var btnCommsHub: ImageButton? = null
    private var isCommsExpanded = false
    private var cardNvvcFloating: View? = null
    private var screenOffReceiver: BroadcastReceiver? = null

    private val nvvcCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            if (isScreenUnlocked()) {
                nvvcManager?.setLocalEnabled(true)
            } else {
                resetNvvcSwitchOff()
            }
        } else {
            Toast.makeText(this, "Camera permission required for FaceFeed", Toast.LENGTH_SHORT).show()
            resetNvvcSwitchOff()
        }
    }

    private val decryptedCache = HashMap<String, String>()
    private val rawContentMap = HashMap<String, String>()

    private val pickMediaLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val type = if (contentResolver.getType(uri)?.startsWith("image/") == true) "image" else "doc"
            encodeAndSendBase64(uri, type)
        }
    }

    private val pickStegoImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            promptAndSendStegoImage(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_chat)

        targetUid = intent.getStringExtra("TARGET_UID")
        targetName = intent.getStringExtra("TARGET_NAME")

        if (targetUid.isNullOrEmpty()) {
            Toast.makeText(this, "⚠ Secure link corrupted. Re-establish contact.", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null) {
            Toast.makeText(this, "⚠ Session expired. Please log in again.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val myUid = currentUser.uid
        val sharedPrefNick = getSharedPreferences("PsiRaNicknames", android.content.Context.MODE_PRIVATE)
        val personalNickname = sharedPrefNick.getString(targetUid, null)
        val displayName = personalNickname ?: targetName ?: "Unknown Agent"

        NotificationHelper.setActiveChat(targetUid)
        NotificationHelper.clearNotificationsForContact(this, targetUid!!)

        recyclerView = findViewById(R.id.recyclerView)
        val btnSend = findViewById<Button>(R.id.btnSend)
        val editMessage = findViewById<EditText>(R.id.editMessage)
        val secureStatusText = findViewById<TextView>(R.id.secureStatusText)
        val tvTypingIndicator = findViewById<TextView>(R.id.tvTypingIndicator)

        findViewById<View>(R.id.chatBg).setBackgroundColor(android.graphics.Color.parseColor("#0D1117"))
        findViewById<View>(R.id.bottomInputBar).setBackgroundColor(android.graphics.Color.parseColor("#0D1117"))
        findViewById<ImageButton>(R.id.btnSettings).visibility = View.GONE

        val btnAttachMedia = findViewById<ImageButton>(R.id.btnAttachMedia)
        val btnRecordVoice = findViewById<ImageButton>(R.id.btnRecordVoice)

        btnAttachMedia.setOnClickListener {
            PsiRaDialogs.showOptionsSheet(
                this,
                "ATTACH FILE",
                listOf("📸 Image", "🕵️ Hide Message in Image (Stego)", "📄 Document")
            ) { index ->
                when (index) {
                    0 -> pickMediaLauncher.launch("image/*")
                    1 -> pickStegoImageLauncher.launch("image/*")
                    2 -> pickMediaLauncher.launch("*/*")
                }
            }
        }

        btnRecordVoice.setOnClickListener {
            if (isRecording) {
                stopRecording(true)
            } else {
                startRecording()
            }
        }

        secureStatusText.text = "🔒 DIRECT LINK: $displayName"
        secureStatusText.setTextColor(android.graphics.Color.parseColor("#7B61FF"))

        val sharedPref = getSharedPreferences("PsiRaPrefs", android.content.Context.MODE_PRIVATE)
        var isCipherMode = sharedPref.getBoolean("PSIRA_LANGUAGE_MODE", false)
        val orbView = findViewById<ImageView>(R.id.btnCipherOrb)
        fun updateCipherOrbUI() {
            if (isCipherMode) {
                orbView.setColorFilter(android.graphics.Color.parseColor("#FF3B30"))
            } else {
                orbView.clearColorFilter()
            }
        }
        updateCipherOrbUI()
        orbView.setOnClickListener {
            isCipherMode = !isCipherMode
            sharedPref.edit().putBoolean("PSIRA_LANGUAGE_MODE", isCipherMode).apply()
            updateCipherOrbUI()
            if (isCipherMode) {
                Toast.makeText(this, "PsiRa Mode: Only new messages encode • Tap any message to toggle", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "English Mode", Toast.LENGTH_SHORT).show()
            }
        }

        val layoutManager = LinearLayoutManager(this)
        layoutManager.stackFromEnd = true
        recyclerView.layoutManager = layoutManager

        messageList = ArrayList()
        messageAdapter = MessageAdapter(messageList, alreadyDecrypted = true)
        // Do NOT force entire conversation into PsiRa mode — tap any single message to toggle it
        messageAdapter.displayInPsiRa = false
        messageAdapter.onMessageDeleted = { deleted ->
            deleted.id?.let { id ->
                rawContentMap.remove(id)
                decryptedCache.remove(id)
            }
            saveLocalCache()
        }
        recyclerView.adapter = messageAdapter

        // Swipe-to-reply gesture & quoted navigation
        layoutReplyPreview = findViewById(R.id.layoutReplyPreview)
        tvReplySender = findViewById(R.id.tvReplySender)
        tvReplyText = findViewById(R.id.tvReplyText)
        btnCancelReply = findViewById(R.id.btnCancelReply)

        btnCancelReply.setOnClickListener {
            clearReply()
        }

        val swipeHelper = SwipeToReplyHelper(
            this,
            { pos -> messageList.getOrNull(pos) },
            { msg -> startReply(msg) }
        )
        androidx.recyclerview.widget.ItemTouchHelper(swipeHelper).attachToRecyclerView(recyclerView)

        messageAdapter.onQuoteClicked = { targetId ->
            if (!targetId.isNullOrEmpty()) {
                val index = messageList.indexOfFirst { it.id == targetId }
                if (index != -1) {
                    recyclerView.smoothScrollToPosition(index)
                    messageAdapter.highlightMessage(targetId)
                }
            }
        }

        loadLocalCache()

        // 🔐 Pre-derive ECDH shared key
        secureStatusText.text = "🔒 ESTABLISHING E2EE..."
        ECDHKeyManager.deriveSharedKey(
            this, targetUid!!,
            onReady = { _ ->
                runOnUiThread {
                    secureStatusText.text = "🔒 E2EE DIRECT LINK: $displayName"
                    reDecryptMessages()
                }
            },
            onError = { err ->
                runOnUiThread {
                    secureStatusText.text = "🔒 DIRECT LINK: $displayName"
                    Toast.makeText(this, "E2EE notice: $err", Toast.LENGTH_LONG).show()
                }
            }
        )

        val startOutgoingCall = { callType: String ->
            val callRef = FirebaseDatabase.getInstance().getReference("calls").child(targetUid!!)
            val callData = mapOf(
                "callerUid" to myUid,
                "callerName" to (FirebaseAuth.getInstance().currentUser?.displayName ?: "Unknown Agent"),
                "status" to "calling",
                "callType" to callType
            )
            callRef.setValue(callData)
                .addOnSuccessListener {
                    val intent = Intent(this, CallActivity::class.java)
                    intent.putExtra("TARGET_NAME", displayName)
                    intent.putExtra("TARGET_UID", targetUid)
                    intent.putExtra("CALL_MODE", "OUTGOING")
                    intent.putExtra("CALL_TYPE", callType)
                    startActivity(intent)
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Call setup failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }

        findViewById<ImageButton>(R.id.btnVoiceCall).setOnClickListener {
            toggleCommsCapsule(forceCollapse = true)
            nvvcManager?.disconnect(clearToggle = true)
            resetNvvcSwitchOff()
            startOutgoingCall("voice")
        }
        findViewById<ImageButton>(R.id.btnVideoCall).setOnClickListener {
            toggleCommsCapsule(forceCollapse = true)
            nvvcManager?.disconnect(clearToggle = true)
            resetNvvcSwitchOff()
            startOutgoingCall("video")
        }

        // --- FACEFEED & EXPANDING COMMS CAPSULE SETUP (Direct 1:1 Chat Only) ---
        setupNoVoiceVideoCall(myUid, targetUid!!, displayName)

        val channelName = if (myUid < targetUid!!) "${myUid}_$targetUid" else "${targetUid}_${myUid}"

        db = FirebaseDatabase.getInstance().getReference("direct_messages/$channelName")
        db.keepSynced(true)
        messageAdapter.chatDbRef = db

        // --- PRESENCE & REALTIME TYPING INDICATORS ---
        presenceRef = FirebaseDatabase.getInstance().getReference("presence/$channelName")
        val myPresence = presenceRef!!.child(myUid)
        myPresence.child("online").setValue(true)
        myPresence.child("online").onDisconnect().setValue(false)
        myPresence.child("typing").setValue(false)
        myPresence.child("typing").onDisconnect().setValue(false)

        targetPresenceListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val isTyping = snapshot.child("typing").getValue(Boolean::class.java) ?: false
                val isOnline = snapshot.child("online").getValue(Boolean::class.java) ?: false

                if (isTyping) {
                    tvTypingIndicator.visibility = View.VISIBLE
                    tvTypingIndicator.text = "$displayName is typing..."
                    secureStatusText.text = "✏️ typing..."
                } else {
                    tvTypingIndicator.visibility = View.GONE
                    val statusPrefix = if (isOnline) "🟢 ONLINE" else "⚪ OFFLINE"
                    secureStatusText.text = "$statusPrefix • $displayName"
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        presenceRef!!.child(targetUid!!).addValueEventListener(targetPresenceListener!!)

        val typingHandler = Handler(Looper.getMainLooper())
        val stopTypingRunnable = Runnable {
            myPresence.child("typing").setValue(false)
        }

        editMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = (s?.length ?: 0) > 0
                myPresence.child("typing").setValue(hasText)
                typingHandler.removeCallbacks(stopTypingRunnable)
                if (hasText) {
                    typingHandler.postDelayed(stopTypingRunnable, 2500)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        val btnWipe = findViewById<ImageButton>(R.id.btnWipeChat)
        btnWipe?.setOnClickListener {
            PsiRaDialogs.showDeleteSheet(
                this,
                "SHRED CHANNEL?",
                "This will permanently obliterate all messages in this link. The signal cannot be recovered.",
                "SHRED"
            ) {
                messageList.clear()
                decryptedCache.clear()
                rawContentMap.clear()
                messageAdapter.notifyDataSetChanged()
                getSharedPreferences("PsiRaCache_$targetUid", android.content.Context.MODE_PRIVATE).edit().clear().apply()
                db.removeValue().addOnSuccessListener {
                    Toast.makeText(this, "Channel Eradicated.", Toast.LENGTH_SHORT).show()
                }.addOnFailureListener { e ->
                    Toast.makeText(this, "Local wiped; server wipe failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        decryptedCache.clear()
        rawContentMap.clear()
        val myDisplayName = FirebaseAuth.getInstance().currentUser?.displayName

        db.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                var listModified = false
                val currentTime = System.currentTimeMillis()

                for (postSnapshot in snapshot.children) {
                    val raw = postSnapshot.getValue(Message::class.java) ?: continue
                    val msgKey = postSnapshot.key ?: ""

                    // Mark as read if sent by other party
                    if (raw.sender != myDisplayName && raw.status != "read") {
                        db.child(msgKey).child("status").setValue("read")
                    }

                    // Ephemeral server auto-purge: If message has been read and confirmed, purge from server
                    // The message is already stored locally on both devices
                    if (raw.status == "read" && (currentTime - raw.timestamp > 30_000L)) {
                        postSnapshot.ref.removeValue()
                    } else if (raw.isBurnable && raw.status == "read" && (currentTime - raw.timestamp > 10_000L)) {
                        postSnapshot.ref.removeValue()
                    }

                    val rawContent = raw.content ?: ""
                    if (msgKey.isNotEmpty()) rawContentMap[msgKey] = rawContent

                    // Check if already in local messageList
                    val existingIndex = messageList.indexOfFirst { it.id == msgKey }
                    if (existingIndex != -1) {
                        if (messageList[existingIndex].status != raw.status) {
                            messageList[existingIndex] = messageList[existingIndex].copy(status = raw.status)
                            listModified = true
                        }
                        continue
                    }

                    val cached = decryptedCache[msgKey]
                    val decryptedContent = if (cached != null && !looksLikeCiphertext(cached)) {
                        cached
                    } else {
                        val dec = ECDHKeyManager.decryptFromContact(
                            this@DirectChatActivity, targetUid!!, rawContent
                        )
                        val decoded = try { PsiRaConverter.decodeAny(dec) } catch (e: Exception) { dec }
                        if (!looksLikeCiphertext(decoded) && decoded != rawContent) {
                            decryptedCache[msgKey] = decoded
                        }
                        decoded
                    }

                    // Save local media file if base64 to prevent storage overhead
                    val localContent = if (raw.type in listOf("image", "steg", "voice", "doc") && decryptedContent.startsWith("data:")) {
                        saveMediaLocally(msgKey, decryptedContent, raw.type)
                    } else {
                        decryptedContent
                    }

                    val msg = Message(
                        id = msgKey,
                        sender = raw.sender,
                        content = localContent,
                        isBurnable = raw.isBurnable,
                        type = raw.type,
                        timestamp = if (raw.timestamp > 0) raw.timestamp else System.currentTimeMillis(),
                        status = raw.status,
                        replyToId = raw.replyToId,
                        replyToSender = raw.replyToSender,
                        replyToText = raw.replyToText
                    )
                    messageList.add(msg)
                    listModified = true
                }

                if (listModified) {
                    messageAdapter.notifyDataSetChanged()
                    if (messageList.isNotEmpty()) {
                        recyclerView.scrollToPosition(messageList.size - 1)
                        saveLocalCache()
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        var isBurnMode = false
        btnSend.setOnLongClickListener {
            isBurnMode = !isBurnMode
            vibrate(80)
            if (isBurnMode) {
                btnSend.setTextColor(android.graphics.Color.parseColor("#FF3B30"))
                btnSend.text = "🔥"
                Toast.makeText(this, "🔥 Burn-on-Read Active: Messages burn 10s after viewing", Toast.LENGTH_SHORT).show()
            } else {
                btnSend.setTextColor(android.graphics.Color.WHITE)
                btnSend.text = "➤"
                Toast.makeText(this, "Standard Signal Mode", Toast.LENGTH_SHORT).show()
            }
            true
        }

        btnSend.setOnClickListener {
            val text = editMessage.text.toString().trim()
            if (text.isNotEmpty()) {
                val user = FirebaseAuth.getInstance().currentUser
                val senderName = user?.displayName ?: "Unknown Agent"
                sendMessage(text, "text", isBurnMode, senderName, myUid, isCipherMode)
                editMessage.setText("")
                myPresence.child("typing").setValue(false)
            } else {
                Toast.makeText(this, "Empty signals are not broadcasted.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun promptAndSendStegoImage(uri: Uri) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 30, 50, 10)
        }
        val etSecret = EditText(this).apply {
            hint = "Secret message to conceal"
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
        }
        val etKey = EditText(this).apply {
            hint = "Optional encryption password"
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
        }
        layout.addView(etSecret)
        layout.addView(etKey)

        MaterialAlertDialogBuilder(this)
            .setTitle("🕵️ Conceal Secret in Image")
            .setMessage("Select text to embed into this carrier image:")
            .setView(layout)
            .setPositiveButton("Conceal & Send") { _, _ ->
                val secret = etSecret.text.toString().trim()
                if (secret.isEmpty()) {
                    Toast.makeText(this, "Secret message cannot be empty", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val password = etKey.text.toString().trim()
                encodeAndSendStegoImage(uri, secret, password)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun encodeAndSendStegoImage(uri: Uri, secret: String, password: String) {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("Steganography Encoding")
            .setMessage("Embedding secret message into lossless carrier...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        Thread {
            try {
                val inputStream = contentResolver.openInputStream(uri)
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inPremultiplied = false
                    inDither = false
                    inScaled = false
                }
                val bitmap = BitmapFactory.decodeStream(inputStream, null, opts)
                inputStream?.close()

                if (bitmap == null) {
                    runOnUiThread {
                        progressDialog.dismiss()
                        Toast.makeText(this, "Failed to load image carrier", Toast.LENGTH_SHORT).show()
                    }
                    return@Thread
                }

                val encryptedData: ByteArray = if (password.isNotEmpty()) {
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    val keyBytes = digest.digest(password.toByteArray(Charsets.UTF_8))
                    val key = javax.crypto.spec.SecretKeySpec(keyBytes, "AES")
                    AESEncryption.encryptWithKey(secret, key).toByteArray(Charsets.UTF_8)
                } else {
                    AESEncryption.encryptWithKey(secret, AESEncryption.GLOBAL_GROUP_KEY).toByteArray(Charsets.UTF_8)
                }

                val stegoBitmap = StegoHelper.conceal(bitmap, encryptedData)
                if (stegoBitmap == null) {
                    runOnUiThread {
                        progressDialog.dismiss()
                        Toast.makeText(this, "Image too small to hold this message!", Toast.LENGTH_LONG).show()
                    }
                    return@Thread
                }

                val baos = ByteArrayOutputStream()
                stegoBitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
                val pngBytes = baos.toByteArray()
                val base64String = "data:image/png;base64," + android.util.Base64.encodeToString(pngBytes, android.util.Base64.DEFAULT)

                runOnUiThread {
                    progressDialog.dismiss()
                    val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return@runOnUiThread
                    val senderName = FirebaseAuth.getInstance().currentUser?.displayName ?: "Unknown Agent"
                    sendMessage(base64String, "steg", false, senderName, myUid, false)
                    Toast.makeText(this@DirectChatActivity, "🕵️ Stego carrier transmitted!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    progressDialog.dismiss()
                    Toast.makeText(this, "Steganography failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun startReply(message: Message) {
        activeReplyMessage = message
        val snippet = when (message.type) {
            "image" -> "📷 Photo"
            "voice" -> "🎙️ Voice note"
            "doc" -> "📄 Document"
            "steg" -> "🕵️ Hidden Image"
            else -> {
                val raw = message.content ?: ""
                val dec = ECDHKeyManager.decryptFromContact(this, targetUid!!, raw)
                try { PsiRaConverter.decodeAny(dec) } catch (e: Exception) { dec }
            }
        }
        tvReplySender.text = message.sender ?: "Agent"
        tvReplyText.text = if (snippet.length > 80) snippet.take(80) + "..." else snippet
        layoutReplyPreview.visibility = View.VISIBLE

        val editMessage = findViewById<EditText>(R.id.editMessage)
        editMessage.requestFocus()
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        imm?.showSoftInput(editMessage, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    private fun clearReply() {
        activeReplyMessage = null
        layoutReplyPreview.visibility = View.GONE
    }

    private fun sendMessage(content: String, type: String, isBurnable: Boolean, senderName: String, myUid: String, encodeCipher: Boolean = false) {
        val payloadToSend = if (type == "text" && encodeCipher) PsiRaConverter.encode(content) else content
        val channelName = if (myUid < targetUid!!) "${myUid}_$targetUid" else "${targetUid}_${myUid}"

        val replySnippet = if (activeReplyMessage != null) tvReplyText.text.toString() else null
        val replySender = activeReplyMessage?.sender
        val replyId = activeReplyMessage?.id
        clearReply()

        ECDHKeyManager.encryptForContact(
            this, targetUid!!, payloadToSend,
            onResult = { encrypted ->
                val newMsg = Message(
                    id = null,
                    sender = senderName,
                    content = encrypted,
                    isBurnable = isBurnable,
                    type = type,
                    timestamp = System.currentTimeMillis(),
                    status = "sent",
                    replyToId = replyId,
                    replyToSender = replySender,
                    replyToText = replySnippet
                )
                db.push().setValue(newMsg)
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Signal sync failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                registerContactLink(myUid)
                NotificationHelper.dispatchNotificationSignal(
                    this, targetUid!!, myUid, senderName, content, channelName
                )
            },
            onError = { _ ->
                val newMsg = Message(
                    id = null,
                    sender = senderName,
                    content = payloadToSend,
                    isBurnable = isBurnable,
                    type = type,
                    timestamp = System.currentTimeMillis(),
                    status = "sent",
                    replyToId = replyId,
                    replyToSender = replySender,
                    replyToText = replySnippet
                )
                db.push().setValue(newMsg)
                registerContactLink(myUid)
                NotificationHelper.dispatchNotificationSignal(
                    this, targetUid!!, myUid, senderName, content, channelName
                )
            }
        )
    }

    private fun saveMediaLocally(msgKey: String, base64Data: String, type: String): String {
        return try {
            val mediaDir = File(filesDir, "chat_media").apply { if (!exists()) mkdirs() }
            val ext = when (type) {
                "voice" -> ".m4a"
                "image", "steg" -> ".png"
                "doc" -> ".pdf"
                else -> ".dat"
            }
            val file = File(mediaDir, "media_${msgKey}$ext")
            if (!file.exists()) {
                val pureBase64 = if (base64Data.contains(",")) base64Data.substringAfter(",") else base64Data
                val bytes = android.util.Base64.decode(pureBase64, android.util.Base64.DEFAULT)
                file.writeBytes(bytes)
            }
            Uri.fromFile(file).toString()
        } catch (e: Exception) {
            base64Data
        }
    }

    private fun registerContactLink(myUid: String) {
        FirebaseDatabase.getInstance().getReference("user_direct_chats").child(myUid).child(targetUid!!).setValue(true)
        FirebaseDatabase.getInstance().getReference("user_direct_chats").child(targetUid!!).child(myUid).setValue(true)
    }

    private fun looksLikeCiphertext(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 28 || trimmed.contains(' ') || trimmed.contains('\n')) return false
        if (trimmed.startsWith("data:")) return false
        return trimmed.matches(Regex("^[A-Za-z0-9+/=]+$"))
    }

    private fun saveLocalCache() {
        val sharedPref = getSharedPreferences("PsiRaCache_$targetUid", android.content.Context.MODE_PRIVATE)
        val arr = org.json.JSONArray()
        for (m in messageList) {
            val obj = org.json.JSONObject().apply {
                put("id", m.id ?: "")
                put("sender", m.sender ?: "")
                put("content", m.content ?: "")
                put("isBurnable", m.isBurnable)
                put("type", m.type ?: "text")
                put("timestamp", m.timestamp)
                put("status", m.status ?: "sent")
                put("replyToId", m.replyToId ?: org.json.JSONObject.NULL)
                put("replyToSender", m.replyToSender ?: org.json.JSONObject.NULL)
                put("replyToText", m.replyToText ?: org.json.JSONObject.NULL)
            }
            arr.put(obj)
        }
        sharedPref.edit().putString("history_json", arr.toString()).apply()
    }

    private fun loadLocalCache() {
        val sharedPref = getSharedPreferences("PsiRaCache_$targetUid", android.content.Context.MODE_PRIVATE)
        val jsonRaw = sharedPref.getString("history_json", null)
        if (!jsonRaw.isNullOrBlank()) {
            try {
                val arr = org.json.JSONArray(jsonRaw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").ifEmpty { null }
                    val sender = obj.optString("sender", "")
                    val rawContent = obj.optString("content", "")
                    val type = obj.optString("type", "text")
                    val content = if (type == "text" && looksLikeCiphertext(rawContent)) {
                        val dec = ECDHKeyManager.decryptFromContact(this, targetUid!!, rawContent)
                        try { PsiRaConverter.decodeAny(dec) } catch (_: Exception) { dec }
                    } else {
                        rawContent
                    }
                    if (!id.isNullOrEmpty() && !looksLikeCiphertext(content)) {
                        decryptedCache[id] = content
                    }
                    messageList.add(
                        Message(
                            id = id,
                            sender = sender,
                            content = content,
                            isBurnable = obj.optBoolean("isBurnable", false),
                            type = type,
                            timestamp = obj.optLong("timestamp", 0L),
                            status = obj.optString("status", "sent"),
                            replyToId = optCleanString(obj, "replyToId"),
                            replyToSender = optCleanString(obj, "replyToSender"),
                            replyToText = optCleanString(obj, "replyToText")
                        )
                    )
                }
                if (messageList.isNotEmpty()) {
                    messageAdapter.notifyDataSetChanged()
                    recyclerView.scrollToPosition(messageList.size - 1)
                }
                return
            } catch (_: Exception) {}
        }

        // Legacy migration from pipe-delimited format
        val raw = sharedPref.getString("history", "") ?: ""
        if (raw.isNotEmpty()) {
            val items = raw.split("[MSG_SEP]")
            for (item in items) {
                val f = item.split("|")
                if (f.size >= 5) {
                    val id = if (f[0].isNotEmpty()) f[0] else null
                    val sender = f[1]
                    val rawContent = f[2]
                    val dec = ECDHKeyManager.decryptFromContact(this, targetUid!!, rawContent)
                    val decoded = try { PsiRaConverter.decodeAny(dec) } catch (e: Exception) { dec }
                    if (!id.isNullOrEmpty() && !looksLikeCiphertext(decoded)) {
                        decryptedCache[id] = decoded
                    }
                    messageList.add(Message(id, sender, decoded, f[3] == "true", f[4]))
                } else if (f.size >= 4) {
                    val rawContent = f[1]
                    val dec = ECDHKeyManager.decryptFromContact(this, targetUid!!, rawContent)
                    val decoded = try { PsiRaConverter.decodeAny(dec) } catch (e: Exception) { dec }
                    messageList.add(Message(null, f[0], decoded, f[2] == "true", f[3]))
                }
            }
            if (messageList.isNotEmpty()) {
                saveLocalCache()
                messageAdapter.notifyDataSetChanged()
                recyclerView.scrollToPosition(messageList.size - 1)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        CallManager.listenForIncomingCalls(this)
        CallManager.updateContext(this)
        targetUid?.let {
            NotificationHelper.setActiveChat(it)
            NotificationHelper.clearNotificationsForContact(this, it)
            val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return@let
            val channelName = if (myUid < it) "${myUid}_$it" else "${it}_${myUid}"
            FirebaseDatabase.getInstance().getReference("presence/$channelName/$myUid/online").setValue(true)
        }
        if (!isScreenUnlocked()) {
            nvvcManager?.disconnect(clearToggle = true)
            resetNvvcSwitchOff()
        }
    }

    override fun onPause() {
        super.onPause()
        NotificationHelper.setActiveChat(null)
        nvvcManager?.disconnect(clearToggle = true)
        resetNvvcSwitchOff()
    }

    override fun onStop() {
        super.onStop()
        if (isRecording) {
            stopRecording(false)
        }
        nvvcManager?.disconnect(clearToggle = true)
        resetNvvcSwitchOff()
        targetUid?.let {
            val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return@let
            val channelName = if (myUid < it) "${myUid}_$it" else "${it}_${myUid}"
            FirebaseDatabase.getInstance().getReference("presence/$channelName/$myUid/typing").setValue(false)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        NotificationHelper.setActiveChat(null)
        screenOffReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
        }
        screenOffReceiver = null
        nvvcManager?.destroy()
        nvvcManager = null
        targetUid?.let {
            val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return@let
            val channelName = if (myUid < it) "${myUid}_$it" else "${it}_${myUid}"
            val pRef = FirebaseDatabase.getInstance().getReference("presence/$channelName")
            pRef.child(myUid).child("online").setValue(false)
            pRef.child(myUid).child("typing").setValue(false)
            targetPresenceListener?.let { l -> pRef.child(it).removeEventListener(l) }
        }
    }

    private fun isScreenUnlocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return true
        return !km.isKeyguardLocked
    }

    private fun optCleanString(obj: org.json.JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optString(key, "").trim()
        return if (value.isEmpty() || value.equals("null", ignoreCase = true)) null else value
    }

    private fun resetNvvcSwitchOff() {
        btnFaceFeed?.setColorFilter(android.graphics.Color.parseColor("#E2E8F0"))
        findViewById<View>(R.id.btnNvvcFlipCam)?.visibility = View.GONE
    }

    private fun toggleCommsCapsule(forceCollapse: Boolean = false) {
        val parent = findViewById<ViewGroup>(R.id.chatBg) ?: return
        val btnVoice = findViewById<ImageButton>(R.id.btnVoiceCall) ?: return
        val btnVideo = findViewById<ImageButton>(R.id.btnVideoCall) ?: return
        val btnFeed = findViewById<ImageButton>(R.id.btnFaceFeed) ?: return
        val hub = btnCommsHub ?: findViewById<ImageButton>(R.id.btnCommsHub) ?: return

        val nextExpanded = if (forceCollapse) false else !isCommsExpanded
        if (nextExpanded == isCommsExpanded) return
        isCommsExpanded = nextExpanded

        val transition = AutoTransition().apply {
            duration = 260
            interpolator = OvershootInterpolator(0.9f)
        }
        TransitionManager.beginDelayedTransition(parent, transition)

        val targetVis = if (isCommsExpanded) View.VISIBLE else View.GONE
        btnVoice.visibility = targetVis
        btnVideo.visibility = targetVis
        btnFeed.visibility = targetVis

        hub.animate()
            .rotation(if (isCommsExpanded) 90f else 0f)
            .setDuration(240)
            .start()
        hub.setColorFilter(
            android.graphics.Color.parseColor(
                if (isCommsExpanded || (nvvcManager?.isLocalEnabled() == true)) "#00E5FF" else "#94A3B8"
            )
        )
    }

    private fun setupNoVoiceVideoCall(myUid: String, peerUid: String, displayName: String) {
        val floatingCard = findViewById<View>(R.id.cardNvvcFloating)
        val feedBtn = findViewById<ImageButton>(R.id.btnFaceFeed)
        val hubBtn = findViewById<ImageButton>(R.id.btnCommsHub)
        val remoteRenderer = findViewById<SurfaceViewRenderer>(R.id.nvvcRemoteRenderer)
        val topScrim = findViewById<View>(R.id.nvvcTopScrim)
        val layoutInactive = findViewById<View>(R.id.layoutNvvcInactive)
        val tvInactiveName = findViewById<TextView>(R.id.tvNvvcInactiveName)
        val tvInactiveStatus = findViewById<TextView>(R.id.tvNvvcInactiveStatus)
        val ivCamOff = findViewById<View>(R.id.ivNvvcCamOffIcon)
        val tvName = findViewById<TextView>(R.id.tvNvvcName)
        val badgeCamOn = findViewById<View>(R.id.badgeNvvcCamOn)
        val btnFlipCam = findViewById<ImageButton>(R.id.btnNvvcFlipCam)

        // Hidden by default: appears ONLY when FaceFeed is turned ON by either user
        floatingCard.visibility = View.GONE
        btnFaceFeed = feedBtn
        btnCommsHub = hubBtn
        cardNvvcFloating = floatingCard

        hubBtn.setOnClickListener {
            toggleCommsCapsule()
        }

        val shortName = displayName.trim().split(" ").firstOrNull().orEmpty().ifEmpty { "Agent" }
        tvName.text = shortName
        tvInactiveName.text = shortName
        tvInactiveStatus.text = "Video Off"

        nvvcManager = NoVoiceVideoManager(
            context = this,
            myUid = myUid,
            targetUid = peerUid,
            remoteRenderer = remoteRenderer,
            listener = object : NoVoiceVideoManager.Listener {
                override fun onRemoteVideoStateChanged(active: Boolean, statusText: String) {
                    runOnUiThread {
                        val localOn = nvvcManager?.isLocalEnabled() == true
                        val shouldShowWindow = active || localOn
                        floatingCard.visibility = if (shouldShowWindow) View.VISIBLE else View.GONE
                        if (active) {
                            floatingCard.setBackgroundResource(R.drawable.bg_nvvc_glass_card)
                            remoteRenderer.visibility = View.VISIBLE
                            topScrim.visibility = View.VISIBLE
                            tvName.visibility = View.VISIBLE
                            badgeCamOn.visibility = View.VISIBLE
                            layoutInactive.visibility = View.GONE
                            ivCamOff.visibility = View.GONE
                        } else {
                            floatingCard.setBackgroundResource(R.drawable.bg_nvvc_glass_inactive)
                            remoteRenderer.visibility = View.GONE
                            topScrim.visibility = View.GONE
                            tvName.visibility = View.GONE
                            badgeCamOn.visibility = View.GONE
                            layoutInactive.visibility = View.VISIBLE
                            ivCamOff.visibility = View.VISIBLE
                            tvInactiveStatus.text = statusText
                        }
                    }
                }

                override fun onLocalCameraStateChanged(active: Boolean) {
                    runOnUiThread {
                        val activeColor = android.graphics.Color.parseColor(if (active) "#00E5FF" else "#E2E8F0")
                        feedBtn.setColorFilter(activeColor)
                        hubBtn.setColorFilter(
                            android.graphics.Color.parseColor(
                                if (active || isCommsExpanded) "#00E5FF" else "#94A3B8"
                            )
                        )
                        btnFlipCam.visibility = if (active) View.VISIBLE else View.GONE
                        // Show window when local FaceFeed is turned ON; hide when both local & remote are OFF
                        if (active) {
                            floatingCard.visibility = View.VISIBLE
                        } else if (remoteRenderer.visibility != View.VISIBLE) {
                            floatingCard.visibility = View.GONE
                        }
                    }
                }

                override fun onError(message: String) {
                    runOnUiThread {
                        Toast.makeText(this@DirectChatActivity, message, Toast.LENGTH_SHORT).show()
                        resetNvvcSwitchOff()
                    }
                }
            }
        )

        btnFlipCam.setOnClickListener {
            nvvcManager?.flipCamera()
        }

        feedBtn.setOnClickListener {
            val currentlyEnabled = nvvcManager?.isLocalEnabled() == true
            if (!currentlyEnabled) {
                if (!isScreenUnlocked()) {
                    resetNvvcSwitchOff()
                    return@setOnClickListener
                }
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    nvvcCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                } else {
                    nvvcManager?.setLocalEnabled(true)
                }
            } else {
                nvvcManager?.setLocalEnabled(false)
            }
        }

        // Draggable floating glass window with smooth snap-to-edge
        makeFloatingWindowDraggable(floatingCard)

        // Immediately disconnect No Voice Video Call when user locks the screen
        screenOffReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    nvvcManager?.disconnect(clearToggle = true)
                    resetNvvcSwitchOff()
                }
            }
        }
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun makeFloatingWindowDraggable(view: View) {
        var dX = 0f
        var dY = 0f
        var downX = 0f
        var downY = 0f
        var isDragging = false
        val touchSlop = android.view.ViewConfiguration.get(this).scaledTouchSlop

        view.setOnTouchListener { v, event ->
            val parent = v.parent as? View ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dX = v.x - event.rawX
                    dY = v.y - event.rawY
                    downX = event.rawX
                    downY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val moveDist = Math.hypot((event.rawX - downX).toDouble(), (event.rawY - downY).toDouble())
                    if (moveDist > touchSlop) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val headerBottom = (findViewById<View>(R.id.btnCipherOrb)?.bottom ?: 0).toFloat()
                        val inputTop = (findViewById<View>(R.id.bottomInputBar)?.top ?: parent.height).toFloat()
                        val minX = 0f
                        val maxX = (parent.width - v.width).coerceAtLeast(0).toFloat()
                        val minY = headerBottom + (6 * resources.displayMetrics.density)
                        val maxY = (inputTop - v.height - (6 * resources.displayMetrics.density)).coerceAtLeast(minY)
                        v.x = (event.rawX + dX).coerceIn(minX, maxX)
                        v.y = (event.rawY + dY).coerceIn(minY, maxY)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isDragging) {
                        // Snap horizontally to nearest edge with crisp margin
                        val margin = 12 * resources.displayMetrics.density
                        val centerX = v.x + v.width / 2f
                        val targetX = if (centerX < parent.width / 2f) {
                            margin
                        } else {
                            (parent.width - v.width - margin).coerceAtLeast(margin)
                        }
                        v.animate().x(targetX).setDuration(180).start()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun checkRecordAudioPermission(): Boolean {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 200)
            return false
        }
        return true
    }

    private fun startRecording() {
        if (!checkRecordAudioPermission()) return

        val recDir = getExternalFilesDir(null) ?: filesDir
        val file = File(recDir, "voice_msg_${System.currentTimeMillis()}.m4a")
        voiceOutputFile = file

        try {
            @Suppress("DEPRECATION")
            mediaRecorder = if (android.os.Build.VERSION.SDK_INT >= 31)
                MediaRecorder(this)
            else MediaRecorder()

            mediaRecorder!!.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            isRecording = true
            findViewById<ImageButton>(R.id.btnRecordVoice).setColorFilter(android.graphics.Color.parseColor("#FF3B30"))
            Toast.makeText(this, "Recording audio...", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Failed to start recording", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopRecording(send: Boolean) {
        if (!isRecording) return

        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            mediaRecorder = null
            isRecording = false
            findViewById<ImageButton>(R.id.btnRecordVoice).clearColorFilter()
        }

        if (send && voiceOutputFile != null && voiceOutputFile!!.exists()) {
            val uri = Uri.fromFile(voiceOutputFile)
            encodeAndSendBase64(uri, "voice")
        } else {
            voiceOutputFile?.delete()
        }
    }

    private fun encodeAndSendBase64(uri: Uri, type: String) {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("Uploading...")
            .setMessage("Encrypting asset...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        Thread {
            try {
                var base64String = ""
                if (type == "image") {
                    val inputStream = contentResolver.openInputStream(uri)
                    val bitmap = BitmapFactory.decodeStream(inputStream)
                    inputStream?.close()

                    if (bitmap != null) {
                        val maxDim = 1200
                        val width = bitmap.width
                        val height = bitmap.height
                        val scaledBitmap = if (width > maxDim || height > maxDim) {
                            val ratio = width.toFloat() / height.toFloat()
                            val newWidth = if (ratio > 1) maxDim else (maxDim * ratio).toInt()
                            val newHeight = if (ratio > 1) (maxDim / ratio).toInt() else maxDim
                            Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
                        } else bitmap

                        val baos = ByteArrayOutputStream()
                        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 75, baos)
                        val b = baos.toByteArray()
                        base64String = "data:image/jpeg;base64," + android.util.Base64.encodeToString(b, android.util.Base64.DEFAULT)
                    }
                } else if (type == "voice") {
                    val inputStream = contentResolver.openInputStream(uri)
                    val bytes = inputStream?.readBytes() ?: ByteArray(0)
                    inputStream?.close()
                    base64String = "data:audio/mp4;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.DEFAULT)
                } else {
                    val inputStream = contentResolver.openInputStream(uri)
                    val bytes = inputStream?.readBytes() ?: ByteArray(0)
                    inputStream?.close()
                    base64String = "data:application/pdf;base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.DEFAULT)
                }

                runOnUiThread {
                    progressDialog.dismiss()
                    val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return@runOnUiThread
                    val user = FirebaseAuth.getInstance().currentUser
                    val senderName = user?.displayName ?: "Unknown Agent"
                    sendMessage(base64String, type, false, senderName, myUid, false)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    progressDialog.dismiss()
                    Toast.makeText(this@DirectChatActivity, "Encryption failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun reDecryptMessages() {
        val target = targetUid ?: return
        var updated = false
        for (i in 0 until messageList.size) {
            val msg = messageList[i]
            if (msg.type != "text") continue
            val currentContent = msg.content ?: ""
            // Never overwrite an already-decrypted message
            if (!looksLikeCiphertext(currentContent)) continue
            val originalRaw = rawContentMap[msg.id] ?: currentContent
            val decrypted = ECDHKeyManager.decryptFromContact(this, target, originalRaw)
            val decoded = try { PsiRaConverter.decodeAny(decrypted) } catch (_: Exception) { decrypted }
            if (!looksLikeCiphertext(decoded) && decoded != currentContent) {
                if (!msg.id.isNullOrEmpty()) {
                    decryptedCache[msg.id!!] = decoded
                }
                messageList[i] = msg.copy(content = decoded)
                updated = true
            }
        }
        if (updated) {
            messageAdapter.notifyDataSetChanged()
            saveLocalCache()
        }
    }
}
