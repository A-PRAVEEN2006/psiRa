package com.project1.psira

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class ChatsActivity : BaseActivity() {

    private lateinit var chatList: ArrayList<User>
    private val allChatsList = ArrayList<User>()
    private lateinit var chatAdapter: DirectChatAdapter

    private var activeFilter = "ALL"
    private var searchQuery = ""
    private var chipAll: TextView? = null
    private var chipUnread: TextView? = null
    private var chipDirect: TextView? = null

    private var userDirectChatsRef: DatabaseReference? = null
    private var chatsListener: ValueEventListener? = null
    private val listenersMap = mutableMapOf<String, ValueEventListener>()
    private val messageListenersMap = mutableMapOf<String, ValueEventListener>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_chats)

        chipAll = findViewById(R.id.chipAll)
        chipUnread = findViewById(R.id.chipUnread)
        chipDirect = findViewById(R.id.chipDirect)

        chipAll?.setOnClickListener {
            activeFilter = "ALL"
            updateFilterChipStyles()
            applyFilter()
        }

        chipUnread?.setOnClickListener {
            activeFilter = "UNREAD"
            updateFilterChipStyles()
            applyFilter()
        }

        chipDirect?.setOnClickListener {
            activeFilter = "DIRECT"
            updateFilterChipStyles()
            applyFilter()
        }

        val bottomNav = findViewById<BottomNavigationView>(R.id.bottomNavigationView)
        bottomNav.selectedItemId = R.id.nav_chats
        findViewById<android.view.View>(R.id.fabCenterDashboard)?.setOnClickListener {
            startActivity(Intent(this, NexusDashboardActivity::class.java))
            finish()
        }
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    startActivity(Intent(this, NexusDashboardActivity::class.java))
                    finish()
                    true
                }
                R.id.nav_death_note -> {
                    VaultAuthHelper.authenticateAndLaunch(this@ChatsActivity, bottomNav, R.id.nav_chats)
                    false
                }
                R.id.nav_chats -> true
                R.id.nav_groups -> {
                    startActivity(Intent(this, GroupsActivity::class.java))
                    finish()
                    true
                }
                R.id.nav_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    finish()
                    true
                }
                else -> false
            }
        }

        val rvChats: RecyclerView = findViewById(R.id.rvChats)
        rvChats.layoutManager = LinearLayoutManager(this)
        chatList = ArrayList()
        chatAdapter = DirectChatAdapter(chatList) { user -> deleteDirectChat(user) }
        rvChats.adapter = chatAdapter

        val btnSearchChats = findViewById<android.widget.ImageView>(R.id.btnSearchChats)
        val etSearchChats = findViewById<EditText>(R.id.etSearchChats)
        btnSearchChats?.setOnClickListener {
            if (etSearchChats.visibility == android.view.View.VISIBLE) {
                etSearchChats.setText("")
                searchQuery = ""
                etSearchChats.visibility = android.view.View.GONE
                applyFilter()
            } else {
                etSearchChats.visibility = android.view.View.VISIBLE
                etSearchChats.requestFocus()
            }
        }
        etSearchChats?.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        val currentUser = FirebaseAuth.getInstance().currentUser
        val db = FirebaseDatabase.getInstance()

        if (currentUser != null) {
            val myUid = currentUser.uid
            userDirectChatsRef = db.getReference("user_direct_chats").child(myUid)
            chatsListener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val newUids = snapshot.children.mapNotNull { it.key }
                    
                    // Remove items that are no longer in the list
                    val toRemove = listenersMap.keys.filter { it !in newUids }
                    for (uid in toRemove) {
                        val listener = listenersMap.remove(uid)
                        if (listener != null) {
                            db.getReference("users").child(uid).removeEventListener(listener)
                        }
                        val msgListener = messageListenersMap.remove(uid)
                        if (msgListener != null) {
                            val channelName = if (myUid < uid) "${myUid}_$uid" else "${uid}_${myUid}"
                            db.getReference("direct_messages").child(channelName).removeEventListener(msgListener)
                        }
                        allChatsList.removeAll { it.uid == uid }
                    }
                    applyFilter()
                    
                    for (targetUid in newUids) {
                        // Pre-warm ECDH key cache in background
                        ECDHKeyManager.deriveSharedKey(this@ChatsActivity, targetUid, onReady = {}, onError = {})

                        // User Profile listener
                        if (!listenersMap.containsKey(targetUid)) {
                            val listener = object : ValueEventListener {
                                override fun onDataChange(userSnap: DataSnapshot) {
                                    val user = userSnap.getValue(User::class.java)
                                    if (user != null) {
                                        val fullUser = User(uid = targetUid, email = user.email, name = user.name, agentId = user.agentId, banned = user.banned, online = user.online)
                                        val existingIndex = allChatsList.indexOfFirst { it.uid == targetUid }
                                        if (existingIndex >= 0) {
                                            allChatsList[existingIndex] = fullUser
                                        } else {
                                            allChatsList.add(fullUser)
                                        }
                                        applyFilter()
                                    }
                                }
                                override fun onCancelled(error: DatabaseError) {}
                            }
                            listenersMap[targetUid] = listener
                            db.getReference("users").child(targetUid).addValueEventListener(listener)
                        }

                        // WhatsApp-style Channel Message Listener (Unread counts & Last Message preview)
                        if (!messageListenersMap.containsKey(targetUid)) {
                            val channelName = if (myUid < targetUid) "${myUid}_$targetUid" else "${targetUid}_${myUid}"
                            val msgListener = object : ValueEventListener {
                                override fun onDataChange(msgSnapshot: DataSnapshot) {
                                    var unreadCount = 0
                                    var totalReceived = 0
                                    var lastMsg: Message? = null

                                    val myDisplayName = FirebaseAuth.getInstance().currentUser?.displayName?.trim().orEmpty()

                                    for (child in msgSnapshot.children) {
                                        val msg = child.getValue(Message::class.java) ?: continue
                                        val senderName = msg.sender?.trim().orEmpty()
                                        val isFromMe = myDisplayName.isNotEmpty() && senderName.equals(myDisplayName, ignoreCase = true)
                                        if (!isFromMe) {
                                            totalReceived++
                                            if (msg.status == "sent") {
                                                child.ref.child("status").setValue("delivered")
                                            }
                                            if (msg.status != "read") {
                                                unreadCount++
                                            }
                                        }
                                        lastMsg = msg
                                    }

                                    if (lastMsg != null) {
                                        val lastSenderName = lastMsg.sender?.trim().orEmpty()
                                        val isFromMe = myDisplayName.isNotEmpty() && lastSenderName.equals(myDisplayName, ignoreCase = true)
                                        var previewContent = ""
                                        if (lastMsg.type == "text") {
                                            val rawContent = lastMsg.content ?: ""
                                            val decrypted = try {
                                                ECDHKeyManager.decryptFromContact(this@ChatsActivity, targetUid, rawContent)
                                            } catch (e: Exception) {
                                                rawContent
                                            }
                                            val decoded = try {
                                                PsiRaConverter.decodeAny(decrypted)
                                            } catch (e: Exception) {
                                                decrypted
                                            }

                                            val looksEncrypted = (decoded == rawContent && rawContent.length > 20) ||
                                                decoded.startsWith("PQC1:") || decoded.startsWith("ENC:") ||
                                                (decoded.length > 48 && !decoded.contains(" "))

                                            if (looksEncrypted) {
                                                previewContent = "Encrypted message"
                                                ECDHKeyManager.deriveSharedKey(this@ChatsActivity, targetUid, onReady = {
                                                    val freshDecrypted = ECDHKeyManager.decryptFromContact(this@ChatsActivity, targetUid, rawContent)
                                                    val freshDecoded = try { PsiRaConverter.decodeAny(freshDecrypted) } catch (_: Exception) { freshDecrypted }
                                                    if (freshDecoded != rawContent && !freshDecoded.startsWith("PQC1:")) {
                                                        runOnUiThread {
                                                            val updatedPreview = if (freshDecoded.length > 35) freshDecoded.substring(0, 32) + "..." else freshDecoded
                                                            val updatedInfo = ChatPreviewInfo(
                                                                lastMessage = updatedPreview,
                                                                lastMessageType = lastMsg?.type ?: "text",
                                                                timestamp = if ((lastMsg?.timestamp ?: 0L) > 0) lastMsg!!.timestamp else 0L,
                                                                unreadCount = unreadCount,
                                                                totalReceived = totalReceived,
                                                                isLastFromMe = isFromMe,
                                                                lastStatus = lastMsg?.status ?: "sent"
                                                            )
                                                            chatAdapter.updatePreview(targetUid, updatedInfo)
                                                            applyFilter()
                                                        }
                                                    }
                                                }, onError = {})
                                            } else {
                                                previewContent = if (decoded.length > 35) decoded.substring(0, 32) + "..." else decoded
                                            }
                                        } else if (lastMsg.type == "image" || lastMsg.type == "steg") {
                                            previewContent = "Photo"
                                        } else if (lastMsg.type == "voice") {
                                            previewContent = "Voice note"
                                        } else if (lastMsg.type == "doc") {
                                            previewContent = "Document"
                                        }

                                        val info = ChatPreviewInfo(
                                            lastMessage = previewContent,
                                            lastMessageType = lastMsg.type,
                                            timestamp = if (lastMsg.timestamp > 0) lastMsg.timestamp else 0L,
                                            unreadCount = unreadCount,
                                            totalReceived = totalReceived,
                                            isLastFromMe = isFromMe,
                                            lastStatus = lastMsg.status
                                        )
                                        chatAdapter.updatePreview(targetUid, info)
                                        applyFilter()
                                    } else {
                                        val info = ChatPreviewInfo(
                                            lastMessage = "",
                                            lastMessageType = "text",
                                            timestamp = 0L,
                                            unreadCount = 0,
                                            totalReceived = 0,
                                            isLastFromMe = false,
                                            lastStatus = "sent"
                                        )
                                        chatAdapter.updatePreview(targetUid, info)
                                        applyFilter()
                                    }
                                }

                                override fun onCancelled(error: DatabaseError) {}
                            }
                            messageListenersMap[targetUid] = msgListener
                            db.getReference("direct_messages").child(channelName).addValueEventListener(msgListener)
                        }
                    }
                }
                override fun onCancelled(error: DatabaseError) {}
            }
            userDirectChatsRef?.addValueEventListener(chatsListener as ValueEventListener)
        }

        val fabNewChat: FloatingActionButton = findViewById(R.id.fabNewChat)
        fabNewChat.setOnClickListener {
            val input = EditText(this)
            input.hint = "User ID (5 or 7 Digits)"
            input.setTextColor(android.graphics.Color.WHITE)
            input.setHintTextColor(android.graphics.Color.GRAY)
            input.inputType = android.text.InputType.TYPE_CLASS_NUMBER

            PsiRaDialogs.showDeleteSheet(
                this,
                "ESTABLISH SECURE LINK",
                "Enter the 5-digit or 7-digit User ID of the node you wish to contact.",
                "CONNECT",
                input
            ) {
                val targetId = input.text.toString().trim().removePrefix("#")
                if (targetId.length in 5..7) {
                    findAgentAndChat(targetId)
                } else {
                    Toast.makeText(this, "Enter a valid 5 or 7-digit User ID.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        findViewById<android.view.View>(R.id.btnCallHistory).setOnClickListener {
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        CallManager.listenForIncomingCalls(this)
        CallManager.updateContext(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        val currentUser = FirebaseAuth.getInstance().currentUser
        val db = FirebaseDatabase.getInstance()
        if (currentUser != null) {
            chatsListener?.let { userDirectChatsRef?.removeEventListener(it) }
            for ((uid, listener) in listenersMap) {
                db.getReference("users").child(uid).removeEventListener(listener)
            }
            for ((uid, msgListener) in messageListenersMap) {
                val channelName = if (currentUser.uid < uid) "${currentUser.uid}_$uid" else "${uid}_${currentUser.uid}"
                db.getReference("direct_messages").child(channelName).removeEventListener(msgListener)
            }
        }
        listenersMap.clear()
        messageListenersMap.clear()
    }

    private fun findAgentAndChat(agentId: String) {
        val cleanId = agentId.trim().removePrefix("#")
        Toast.makeText(this, "Scanning frequency for Agent #$cleanId...", Toast.LENGTH_SHORT).show()
        val db = FirebaseDatabase.getInstance().getReference("users")
        
        // 1. Try searching as String
        db.orderByChild("agentId").equalTo(cleanId).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.exists()) {
                    handleSnapshot(snapshot)
                } else {
                    // 2. Try searching as numeric Double/Long if stored as number in Firebase
                    val numericId = cleanId.toLongOrNull()
                    if (numericId != null) {
                        db.orderByChild("agentId").equalTo(numericId.toDouble()).addListenerForSingleValueEvent(object : ValueEventListener {
                            override fun onDataChange(numSnap: DataSnapshot) {
                                if (numSnap.exists()) {
                                    handleSnapshot(numSnap)
                                } else {
                                    scanAllUsersForId(cleanId)
                                }
                            }
                            override fun onCancelled(error: DatabaseError) {
                                scanAllUsersForId(cleanId)
                            }
                        })
                    } else {
                        scanAllUsersForId(cleanId)
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {
                scanAllUsersForId(cleanId)
            }
        })
    }

    private fun scanAllUsersForId(targetId: String) {
        val db = FirebaseDatabase.getInstance().getReference("users")
        db.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                for (child in snapshot.children) {
                    val rawVal = child.child("agentId").value?.toString()?.trim()?.removePrefix("#")
                    if (rawVal == targetId) {
                        val targetUid = child.key
                        val targetName = child.child("name").getValue(String::class.java)
                        if (targetUid == FirebaseAuth.getInstance().currentUser?.uid) {
                            Toast.makeText(this@ChatsActivity, "You cannot chat with yourself.", Toast.LENGTH_SHORT).show()
                            return
                        }
                        val intent = Intent(this@ChatsActivity, DirectChatActivity::class.java)
                        intent.putExtra("TARGET_UID", targetUid)
                        intent.putExtra("TARGET_NAME", targetName)
                        startActivity(intent)
                        return
                    }
                }
                Toast.makeText(this@ChatsActivity, "Agent ID #$targetId not found in the matrix.", Toast.LENGTH_LONG).show()
            }
            override fun onCancelled(error: DatabaseError) {
                Toast.makeText(this@ChatsActivity, "Search Error: ${error.message}", Toast.LENGTH_SHORT).show()
            }
        })
    }

    private fun handleSnapshot(snapshot: DataSnapshot) {
        for (child in snapshot.children) {
            val targetUid = child.key
            val targetName = child.child("name").getValue(String::class.java)
            
            if (targetUid == FirebaseAuth.getInstance().currentUser?.uid) {
                Toast.makeText(this@ChatsActivity, "You cannot chat with yourself.", Toast.LENGTH_SHORT).show()
                return
            }
            
            val intent = Intent(this@ChatsActivity, DirectChatActivity::class.java)
            intent.putExtra("TARGET_UID", targetUid)
            intent.putExtra("TARGET_NAME", targetName)
            startActivity(intent)
            return
        }
    }

    private fun deleteDirectChat(user: User) {
        val myUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val targetUid = user.uid ?: return
        val db = FirebaseDatabase.getInstance()
        val channelName = if (myUid < targetUid) "${myUid}_$targetUid" else "${targetUid}_${myUid}"

        listenersMap.remove(targetUid)?.let {
            db.getReference("users").child(targetUid).removeEventListener(it)
        }
        messageListenersMap.remove(targetUid)?.let {
            db.getReference("direct_messages").child(channelName).removeEventListener(it)
        }

        allChatsList.removeAll { it.uid == targetUid }
        chatAdapter.removePreview(targetUid)
        applyFilter()
        getSharedPreferences("PsiRaCache_$targetUid", android.content.Context.MODE_PRIVATE).edit().clear().apply()

        db.getReference("user_direct_chats").child(myUid).child(targetUid).removeValue()
            .addOnSuccessListener {
                db.getReference("direct_messages").child(channelName).removeValue()
                    .addOnSuccessListener {
                        Toast.makeText(this, "Secure link & messages wiped.", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Chat removed, but message wipe failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to delete chat: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun applyFilter() {
        chatList.clear()
        val base = when (activeFilter) {
            "UNREAD" -> allChatsList.filter { (chatAdapter.getPreview(it.uid)?.unreadCount ?: 0) > 0 }
            "DIRECT" -> allChatsList.filter { chatAdapter.getTimestamp(it.uid) > 0 }
            else -> allChatsList
        }
        val filtered = if (searchQuery.isNotEmpty()) {
            val sharedPrefNick = getSharedPreferences("PsiRaNicknames", android.content.Context.MODE_PRIVATE)
            base.filter { user ->
                val name = (sharedPrefNick.getString(user.uid, null) ?: user.name ?: "")
                val idStr = user.agentId ?: ""
                name.contains(searchQuery, ignoreCase = true) || idStr.contains(searchQuery, ignoreCase = true)
            }
        } else {
            base
        }
        chatList.addAll(filtered)
        chatList.sortByDescending { chatAdapter.getTimestamp(it.uid) }
        chatAdapter.notifyDataSetChanged()
    }

    private fun updateFilterChipStyles() {
        chipAll?.setBackgroundResource(if (activeFilter == "ALL") R.drawable.bg_filter_chip_active else R.drawable.bg_filter_chip_inactive)
        chipAll?.setTextColor(if (activeFilter == "ALL") android.graphics.Color.parseColor("#00E5FF") else android.graphics.Color.parseColor("#888888"))

        chipUnread?.setBackgroundResource(if (activeFilter == "UNREAD") R.drawable.bg_filter_chip_active else R.drawable.bg_filter_chip_inactive)
        chipUnread?.setTextColor(if (activeFilter == "UNREAD") android.graphics.Color.parseColor("#00E5FF") else android.graphics.Color.parseColor("#888888"))

        chipDirect?.setBackgroundResource(if (activeFilter == "DIRECT") R.drawable.bg_filter_chip_active else R.drawable.bg_filter_chip_inactive)
        chipDirect?.setTextColor(if (activeFilter == "DIRECT") android.graphics.Color.parseColor("#00E5FF") else android.graphics.Color.parseColor("#888888"))
    }
}
