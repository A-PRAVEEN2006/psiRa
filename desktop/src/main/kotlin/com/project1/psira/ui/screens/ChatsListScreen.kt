package com.project1.psira.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project1.psira.converter.PsiRaConverter
import com.project1.psira.crypto.ECDHKeyManager
import com.project1.psira.model.Message
import com.project1.psira.network.FirebaseClient
import com.project1.psira.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.text.SimpleDateFormat
import java.util.*

data class ChatItem(
    val uid: String,
    val name: String,
    val agentId: String,
    val online: Boolean,
    val lastMessage: String,
    val timestamp: Long,
    val unreadCount: Int,
    val lastStatus: String
)

/**
 * Authentic PsiRa Chats Activity Screen (Port of ChatsActivity.kt)
 * - Queries `user_direct_chats/{myUid}` from Firebase
 * - Resolves contact profiles from `users/{targetUid}`
 * - Decrypts last message snippet using contact's ECDH key
 * - Filter chips: ALL, UNREAD, DIRECT
 * - "ESTABLISH SECURE LINK" modal to search and chat with any agent by 5 or 7-digit User ID
 */
@Composable
fun ChatsListScreen(
    myUid: String,
    onOpenDirectChat: (targetUid: String, targetName: String) -> Unit,
    onBack: () -> Unit
) {
    val allChats = remember { mutableStateListOf<ChatItem>() }
    var activeFilter by remember { mutableStateOf("ALL") }
    var showNewChatDialog by remember { mutableStateOf(false) }
    var searchIdInput by remember { mutableStateOf("") }
    var searchStatus by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Realtime Load of user_direct_chats
    LaunchedEffect(myUid) {
        if (myUid.isBlank()) return@LaunchedEffect

        scope.launch(Dispatchers.IO) {
            try {
                val directChatsJson = FirebaseClient.get("user_direct_chats/$myUid")
                if (directChatsJson.isNotBlank() && directChatsJson != "null") {
                    val contactUids = Json.parseToJsonElement(directChatsJson).jsonObject.keys

                    for (targetUid in contactUids) {
                        try {
                            // 1. Fetch user profile
                            val userJson = FirebaseClient.get("users/$targetUid")
                            if (userJson.isNotBlank() && userJson != "null") {
                                val userObj = Json.parseToJsonElement(userJson).jsonObject
                                val name = userObj["name"]?.jsonPrimitive?.contentOrNull ?: "Agent"
                                val agentId = userObj["agentId"]?.jsonPrimitive?.contentOrNull ?: "0000000"
                                val isOnline = userObj["online"]?.jsonPrimitive?.booleanOrNull ?: false
                                val theirPub = userObj["publicKey"]?.jsonPrimitive?.contentOrNull

                                // Pre-warm ECDH key
                                if (theirPub != null) {
                                    try { ECDHKeyManager.deriveSharedKey(targetUid, theirPub) } catch (_: Exception) {}
                                }

                                // 2. Fetch last message from channel
                                val channelName = if (myUid < targetUid) "${myUid}_$targetUid" else "${targetUid}_${myUid}"
                                val msgsJson = FirebaseClient.get("direct_messages/$channelName")
                                var lastPreview = ""
                                var lastTime = 0L
                                var unread = 0

                                if (msgsJson.isNotBlank() && msgsJson != "null") {
                                    val msgsObj = Json.parseToJsonElement(msgsJson).jsonObject
                                    val parsedMsgs = mutableListOf<Message>()
                                    for ((k, el) in msgsObj) {
                                        try {
                                            val m = Json.decodeFromJsonElement(Message.serializer(), el)
                                            m.id = k
                                            parsedMsgs.add(m)
                                        } catch (_: Exception) {}
                                    }
                                    parsedMsgs.sortBy { it.timestamp }
                                    val lastMsg = parsedMsgs.lastOrNull()

                                    if (lastMsg != null) {
                                        lastTime = lastMsg.timestamp
                                        val raw = lastMsg.content ?: ""
                                        val decrypted = try {
                                            ECDHKeyManager.decryptFromContact(targetUid, raw)
                                        } catch (_: Exception) { raw }
                                        val decoded = try { PsiRaConverter.decodeAny(decrypted) } catch (_: Exception) { decrypted }
                                        lastPreview = if (decoded.length > 35) decoded.take(32) + "..." else decoded
                                    }

                                    unread = parsedMsgs.count { it.sender != name && it.status != "read" }
                                }

                                val item = ChatItem(
                                    uid = targetUid,
                                    name = name,
                                    agentId = agentId,
                                    online = isOnline,
                                    lastMessage = lastPreview,
                                    timestamp = lastTime,
                                    unreadCount = unread,
                                    lastStatus = "sent"
                                )

                                withContext(Dispatchers.Main) {
                                    allChats.removeAll { it.uid == targetUid }
                                    allChats.add(item)
                                    allChats.sortByDescending { it.timestamp }
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
            } catch (_: Exception) {}
        }
    }

    // Modal to establish link by User ID
    if (showNewChatDialog) {
        AlertDialog(
            onDismissRequest = {
                showNewChatDialog = false
                searchStatus = null
            },
            title = {
                Text(
                    text = "ESTABLISH SECURE LINK",
                    color = PsiRaAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "Enter the 5-digit or 7-digit User ID of the node you wish to contact.",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = searchIdInput,
                        onValueChange = {
                            if (it.length <= 8 && it.all { c -> c.isDigit() || c == '#' }) {
                                searchIdInput = it
                            }
                        },
                        singleLine = true,
                        placeholder = { Text("User ID (e.g. 7482910)", color = Color.Gray) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (searchStatus != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = searchStatus ?: "",
                            color = if (searchStatus?.contains("found", true) == true) PsiRaSuccess else PsiRaRed,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanId = searchIdInput.trim().removePrefix("#")
                        if (cleanId.length in 5..7) {
                            isSearching = true
                            searchStatus = "Scanning frequency for Agent #$cleanId..."
                            scope.launch(Dispatchers.IO) {
                                try {
                                    val usersData = FirebaseClient.get("users")
                                    val usersObj = Json.parseToJsonElement(usersData).jsonObject
                                    var foundUid: String? = null
                                    var foundName: String? = null

                                    for ((uid, uElement) in usersObj) {
                                        val uObj = uElement.jsonObject
                                        val agentId = uObj["agentId"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("#")
                                        if (agentId == cleanId) {
                                            foundUid = uid
                                            foundName = uObj["name"]?.jsonPrimitive?.contentOrNull ?: "Agent"
                                            break
                                        }
                                    }

                                    withContext(Dispatchers.Main) {
                                        isSearching = false
                                        if (foundUid != null) {
                                            if (foundUid == myUid) {
                                                searchStatus = "⚠ You cannot chat with your own node."
                                            } else {
                                                showNewChatDialog = false
                                                searchStatus = null
                                                searchIdInput = ""
                                                onOpenDirectChat(foundUid, foundName ?: "Agent")
                                            }
                                        } else {
                                            searchStatus = "Agent ID #$cleanId not found in the matrix."
                                        }
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        isSearching = false
                                        searchStatus = "Search Error: ${e.message}"
                                    }
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent),
                    enabled = !isSearching && searchIdInput.trim().removePrefix("#").length in 5..7
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(18.dp))
                    } else {
                        Text("CONNECT", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNewChatDialog = false
                    searchStatus = null
                }) {
                    Text("CANCEL", color = Color.Gray)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PsiRaBackground)
    ) {
        // Top Action Bar
        Surface(color = PsiRaSurface, shadowElevation = 4.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "DIRECT SECURE CHATS",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = PsiRaAccent,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showNewChatDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "New Chat", tint = PsiRaAccent)
                }
            }
        }

        // WhatsApp/Signal-style Filter Chips (ALL, UNREAD, DIRECT)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                text = "ALL",
                selected = activeFilter == "ALL",
                onClick = { activeFilter = "ALL" }
            )
            FilterChip(
                text = "UNREAD",
                selected = activeFilter == "UNREAD",
                onClick = { activeFilter = "UNREAD" }
            )
            FilterChip(
                text = "DIRECT",
                selected = activeFilter == "DIRECT",
                onClick = { activeFilter = "DIRECT" }
            )
        }

        val filteredChats = remember(activeFilter, allChats.toList()) {
            when (activeFilter) {
                "UNREAD" -> allChats.filter { it.unreadCount > 0 }
                "DIRECT" -> allChats.filter { it.timestamp > 0 }
                else -> allChats
            }
        }

        if (filteredChats.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No secure links established.",
                        color = PsiRaTextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { showNewChatDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, tint = Color.Black)
                        Spacer(Modifier.width(8.dp))
                        Text("Search Agent ID", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(filteredChats) { chat ->
                    ChatRowItem(
                        chat = chat,
                        onClick = { onOpenDirectChat(chat.uid, chat.name) }
                    )
                    HorizontalDivider(color = Color(0xFF1E1E2E), thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun FilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) PsiRaAccent.copy(alpha = 0.2f) else PsiRaSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) PsiRaAccentCyan else PsiRaTextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun ChatRowItem(
    chat: ChatItem,
    onClick: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val timeStr = if (chat.timestamp > 0) timeFormat.format(Date(chat.timestamp)) else ""

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Avatar circle
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color(0xFF23233E)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = chat.name.take(1).uppercase(),
                color = PsiRaAccent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            if (chat.online) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(PsiRaGreen)
                        .align(Alignment.BottomEnd)
                )
            }
        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = chat.name,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = timeStr,
                    color = PsiRaTextSecondary,
                    fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(3.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (chat.lastMessage.isNotBlank()) chat.lastMessage else "Node linked: #${chat.agentId}",
                    color = if (chat.unreadCount > 0) Color.White else PsiRaTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (chat.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                if (chat.unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(PsiRaAccent)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = chat.unreadCount.toString(),
                            color = Color.Black,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
