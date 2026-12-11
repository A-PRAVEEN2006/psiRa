package com.project1.psira.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project1.psira.converter.PsiRaConverter
import com.project1.psira.crypto.AESEncryption
import com.project1.psira.crypto.ECDHKeyManager
import com.project1.psira.model.Message
import com.project1.psira.network.FirebaseClient
import com.project1.psira.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.text.SimpleDateFormat
import java.util.*

/**
 * Authentic PsiRa Chat Screen with Firebase Realtime Database Sync
 */
@Composable
fun ChatScreen(
    channel: String,
    title: String,
    isDirect: Boolean = false,
    targetUid: String? = null,
    myUid: String,
    myName: String,
    onBack: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var isCipherMode by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<Message>() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Realtime Listener for Firebase RTDB
    LaunchedEffect(channel) {
        messages.clear()
        messages.add(
            Message(
                id = "sys_welcome",
                sender = "COMMAND",
                content = "ENCLAVE LINK ESTABLISHED [${title.uppercase()}]. AES-256-GCM SECURE.",
                timestamp = System.currentTimeMillis()
            )
        )

        // Fetch initial messages from Firebase
        scope.launch(Dispatchers.IO) {
            try {
                val data = FirebaseClient.get(channel)
                if (data.isNotBlank() && data != "null") {
                    val jsonObj = Json.parseToJsonElement(data).jsonObject
                    val loaded = mutableListOf<Message>()
                    for ((key, element) in jsonObj) {
                        try {
                            val rawMsg = Json.decodeFromJsonElement(Message.serializer(), element)
                            rawMsg.id = key

                            // Decrypt content
                            val decrypted = if (isDirect && targetUid != null) {
                                ECDHKeyManager.decryptFromContact(targetUid, rawMsg.content ?: "")
                            } else {
                                try {
                                    AESEncryption.decryptWithKey(rawMsg.content ?: "", AESEncryption.GLOBAL_GROUP_KEY)
                                } catch (_: Exception) {
                                    rawMsg.content ?: ""
                                }
                            }
                            val finalContent = try { PsiRaConverter.decodeAny(decrypted) } catch (_: Exception) { decrypted }
                            loaded.add(rawMsg.copy(content = finalContent))
                        } catch (_: Exception) {}
                    }
                    loaded.sortBy { it.timestamp }
                    withContext(Dispatchers.Main) {
                        messages.clear()
                        messages.addAll(loaded)
                        if (messages.isNotEmpty()) {
                            listState.scrollToItem(messages.size - 1)
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        // Listen for new incoming messages via SSE
        val job = FirebaseClient.listenSSE(channel, scope) { event, data ->
            if (event == "put" && data.isNotBlank() && data != "null") {
                scope.launch(Dispatchers.IO) {
                    try {
                        val element = Json.parseToJsonElement(data)
                        if (element is kotlinx.serialization.json.JsonObject && element.containsKey("data")) {
                            val msgData = element["data"]
                            if (msgData is kotlinx.serialization.json.JsonObject && msgData.containsKey("content")) {
                                val rawMsg = Json.decodeFromJsonElement(Message.serializer(), msgData)
                                val decrypted = if (isDirect && targetUid != null) {
                                    ECDHKeyManager.decryptFromContact(targetUid, rawMsg.content ?: "")
                                } else {
                                    try {
                                        AESEncryption.decryptWithKey(rawMsg.content ?: "", AESEncryption.GLOBAL_GROUP_KEY)
                                    } catch (_: Exception) {
                                        rawMsg.content ?: ""
                                    }
                                }
                                val finalContent = try { PsiRaConverter.decodeAny(decrypted) } catch (_: Exception) { decrypted }
                                withContext(Dispatchers.Main) {
                                    if (messages.none { it.timestamp == rawMsg.timestamp && it.sender == rawMsg.sender }) {
                                        messages.add(rawMsg.copy(content = finalContent))
                                        listState.animateScrollToItem(messages.size - 1)
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
            }
        }
    }

    fun sendMessage() {
        val text = inputText.trim()
        if (text.isEmpty()) return

        val textToSend = if (isCipherMode) PsiRaConverter.encode(text) else text
        val encryptedContent = if (isDirect && targetUid != null) {
            ECDHKeyManager.encryptForContact(targetUid, textToSend, null)
        } else {
            AESEncryption.encryptWithKey(textToSend, AESEncryption.GLOBAL_GROUP_KEY)
        }

        val newMsg = Message(
            id = "msg_${System.currentTimeMillis()}",
            sender = myName,
            content = text,
            timestamp = System.currentTimeMillis()
        )
        messages.add(newMsg)
        inputText = ""

        scope.launch {
            listState.animateScrollToItem(messages.size - 1)
            try {
                val jsonPayload = Json.encodeToString(Message.serializer(), newMsg.copy(content = encryptedContent))
                FirebaseClient.post(channel, jsonPayload)
            } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PsiRaChatBg)
    ) {
        // Top Action Bar matching activity_chat.xml
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PsiRaChatBg)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Back button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF202038))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PsiRaAccentLight, modifier = Modifier.size(20.dp))
            }

            Spacer(Modifier.width(10.dp))

            // Cipher Orb toggle button (btnCipherOrb: tint #A78BFA)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isCipherMode) PsiRaRed.copy(alpha = 0.25f) else Color(0xFF202038))
                    .clickable { isCipherMode = !isCipherMode },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Visibility,
                    contentDescription = "PsiRa Cipher Toggle",
                    tint = if (isCipherMode) PsiRaRed else PsiRaAccentLight,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.width(10.dp))

            // Status Text (secureStatusText: "● PSIRA SECURE MODE ACTIVE")
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isCipherMode) "⚠ PSIRA CIPHER MODE" else "● PSIRA SECURE MODE ACTIVE",
                    color = if (isCipherMode) PsiRaRed else PsiRaAccentLight,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            // Wipe Chat button (btnWipeChat: tint #FF4757)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF202038))
                    .clickable { messages.clear() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Delete, contentDescription = "Wipe", tint = Color(0xFFFF4757), modifier = Modifier.size(20.dp))
            }
        }

        // Chat Messages Recycler List
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item { Spacer(Modifier.height(8.dp)) }

            items(messages) { msg ->
                val isMe = msg.sender == myName
                val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                val timeStr = timeFormat.format(Date(msg.timestamp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isMe) PsiRaBubbleSent else PsiRaBubbleReceived)
                            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 6.dp)
                    ) {
                        Column {
                            if (!isMe) {
                                Text(
                                    text = msg.sender ?: "Agent",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PsiRaAccentLight,
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }
                            Text(
                                text = msg.content ?: "",
                                fontSize = 15.sp,
                                color = Color.White
                            )
                            Row(
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .padding(top = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = timeStr,
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                                if (isMe) {
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "✓✓",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PsiRaTicks
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }

        // Sleek Bottom Input Bar matching activity_chat.xml (#1A1A2E)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PsiRaChatInputBar)
                .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF262642)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Add, contentDescription = "Attach", tint = PsiRaAccentLight, modifier = Modifier.size(22.dp))
            }

            Spacer(Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF262642)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Mic, contentDescription = "Voice", tint = PsiRaAccentLight, modifier = Modifier.size(20.dp))
            }

            Spacer(Modifier.width(8.dp))

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = if (isCipherMode) "Type cipher message..." else "Type a secure message...",
                        color = Color(0xFF606085),
                        fontSize = 14.sp
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF131326),
                    unfocusedContainerColor = Color(0xFF131326),
                    focusedBorderColor = PsiRaAccentDark,
                    unfocusedBorderColor = Color(0xFF2C2C4A)
                ),
                maxLines = 4
            )

            Spacer(Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(PsiRaAccentDark)
                    .clickable { sendMessage() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "➤",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
