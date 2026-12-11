package com.project1.psira.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project1.psira.converter.PsiRaConverter
import com.project1.psira.crypto.AESEncryption
import com.project1.psira.crypto.ECDHKeyManager
import com.project1.psira.model.Message
import com.project1.psira.network.FirebaseClient
import com.project1.psira.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

enum class NavTab {
    DASHBOARD,
    CHATS,
    GLOBAL,
    WALKIE,
    VAULT,
    SETTINGS
}

/**
 * Authentic PsiRa Desktop Enclave Shell (v3.5.0)
 * Dual-pane desktop layout replicating full Android PsiRa architecture:
 * - Left Navigation Rail with agent credentials & live presence
 * - Nexus Dashboard, Direct E2EE Chats (dual pane with real-time ECDH), Global Enclave, Walkie, Vault, and Settings
 */
@Composable
fun MainShellScreen(
    dataDir: File,
    myUid: String,
    myName: String,
    myAgentId: String,
    onLockEnclave: () -> Unit,
    onSignOut: () -> Unit
) {
    var activeTab by remember { mutableStateOf(NavTab.DASHBOARD) }
    var selectedContactUid by remember { mutableStateOf<String?>(null) }
    var selectedContactName by remember { mutableStateOf<String?>(null) }
    var selectedContactAgentId by remember { mutableStateOf<String?>(null) }
    var walkieFrequency by remember { mutableStateOf("7777777") }
    val scope = rememberCoroutineScope()

    // ── Update presence on startup ──
    LaunchedEffect(myUid) {
        if (myUid.isNotBlank()) {
            try {
                FirebaseClient.put("users/$myUid/online", "true")
            } catch (_: Exception) {}
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(PsiRaBackground)
    ) {
        // ════════════════════════════════════════════════════════════════════════
        // ── 1. LEFT NAVIGATION RAIL (240dp) ──────────────────────────────────────
        // ════════════════════════════════════════════════════════════════════════
        Surface(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight(),
            color = Color(0xFF0D0D18),
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top: Branding & Identity
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 16.dp)
                    ) {
                        Text(
                            text = "PsiRa",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = PsiRaAccent,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0x3300E5FF)
                        ) {
                            Text(
                                text = "ENCLAVE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = PsiRaAccentCyan,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                letterSpacing = 2.sp
                            )
                        }
                    }

                    // Agent Identity Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp)),
                        color = Color(0xFF141424)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(PsiRaAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = myName.take(1).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = Color.Black
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = myName.uppercase(),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "ID: #$myAgentId",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = PsiRaAccent
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "●",
                                        color = Color(0xFF00E676),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // Navigation Items
                    NavRailButton(
                        label = "Nexus Dashboard",
                        icon = "⚡",
                        isSelected = activeTab == NavTab.DASHBOARD,
                        onClick = { activeTab = NavTab.DASHBOARD }
                    )
                    Spacer(Modifier.height(4.dp))
                    NavRailButton(
                        label = "Direct E2EE Chats",
                        icon = "💬",
                        isSelected = activeTab == NavTab.CHATS,
                        onClick = { activeTab = NavTab.CHATS }
                    )
                    Spacer(Modifier.height(4.dp))
                    NavRailButton(
                        label = "Global Enclave",
                        icon = "📡",
                        isSelected = activeTab == NavTab.GLOBAL,
                        onClick = { activeTab = NavTab.GLOBAL }
                    )
                    Spacer(Modifier.height(4.dp))
                    NavRailButton(
                        label = "Private Mesh",
                        icon = "📻",
                        isSelected = activeTab == NavTab.WALKIE,
                        onClick = { activeTab = NavTab.WALKIE }
                    )
                    Spacer(Modifier.height(4.dp))
                    NavRailButton(
                        label = "Secure Vault",
                        icon = "📓",
                        isSelected = activeTab == NavTab.VAULT,
                        onClick = { activeTab = NavTab.VAULT }
                    )
                    Spacer(Modifier.height(4.dp))
                    NavRailButton(
                        label = "Settings & Themes",
                        icon = "⚙️",
                        isSelected = activeTab == NavTab.SETTINGS,
                        onClick = { activeTab = NavTab.SETTINGS }
                    )
                }

                // Bottom: Lock & Sign Out
                Column {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onLockEnclave),
                        color = Color(0x11FFFFFF)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🔒", fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            Text("Lock Enclave", color = Color(0xFFE0E0E0), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onSignOut),
                        color = Color(0x1FFF1744)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🚪", fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out", color = PsiRaError, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ════════════════════════════════════════════════════════════════════════
        // ── 2. MAIN CONTENT AREA ────────────────────────────────────────────────
        // ════════════════════════════════════════════════════════════════════════
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(PsiRaBackground)
        ) {
            when (activeTab) {
                NavTab.DASHBOARD -> {
                    DashboardTabContent(
                        displayName = myName,
                        agentId = myAgentId,
                        onOpenGlobal = { activeTab = NavTab.GLOBAL },
                        onOpenWalkie = { activeTab = NavTab.WALKIE },
                        onOpenChats = { activeTab = NavTab.CHATS }
                    )
                }
                NavTab.CHATS -> {
                    DirectChatsDualPane(
                        myUid = myUid,
                        myName = myName,
                        selectedContactUid = selectedContactUid,
                        selectedContactName = selectedContactName,
                        selectedContactAgentId = selectedContactAgentId,
                        onSelectContact = { uid, name, aid ->
                            selectedContactUid = uid
                            selectedContactName = name
                            selectedContactAgentId = aid
                        }
                    )
                }
                NavTab.GLOBAL -> {
                    ChatConversationPane(
                        channel = "global_protocol",
                        title = "Global Enclave Channel",
                        isDirect = false,
                        targetUid = null,
                        myUid = myUid,
                        myName = myName
                    )
                }
                NavTab.WALKIE -> {
                    WalkieTabContent(
                        frequency = walkieFrequency,
                        myUid = myUid,
                        myName = myName,
                        onChangeFrequency = { walkieFrequency = it }
                    )
                }
                NavTab.VAULT -> {
                    NotesVaultScreen(
                        myUid = myUid,
                        onBack = { activeTab = NavTab.DASHBOARD }
                    )
                }
                NavTab.SETTINGS -> {
                    SettingsScreen(
                        dataDir = dataDir,
                        onBack = { activeTab = NavTab.DASHBOARD }
                    )
                }
            }
        }
    }
}

// ── Sidebar Nav Item ──
@Composable
private fun NavRailButton(
    label: String,
    icon: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = if (isSelected) PsiRaAccent.copy(alpha = 0.2f) else Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(icon, fontSize = 16.sp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) PsiRaAccent else Color(0xFFC0C0D0)
            )
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════════
// ── DASHBOARD TAB (Authentic activity_nexus_dashboard.xml) ─────────────────────
// ════════════════════════════════════════════════════════════════════════════════
@Composable
private fun DashboardTabContent(
    displayName: String,
    agentId: String,
    onOpenGlobal: () -> Unit,
    onOpenWalkie: () -> Unit,
    onOpenChats: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Status Pill
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF132219),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x4400E676))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("●", color = Color(0xFF00E676), fontSize = 12.sp)
                Spacer(Modifier.width(8.dp))
                Text("STATUS: ONLINE • SPECTRE NETWORK SECURE", color = Color(0xFF00E676), fontWeight = FontWeight.Bold, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Spacer(Modifier.height(28.dp))

        Text(
            text = "PsiRa",
            fontSize = 54.sp,
            fontWeight = FontWeight.Bold,
            color = PsiRaAccent,
            letterSpacing = 2.sp
        )
        Text(
            text = "MILITARY-GRADE ZERO-TRACE ENCLAVE",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = PsiRaAccentCyan,
            letterSpacing = 4.sp,
            modifier = Modifier.padding(bottom = 36.dp)
        )

        // 3 Big Action Buttons (75dp Stadium Cards)
        Column(
            modifier = Modifier.widthIn(max = 480.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            BigNexusCard(
                text = "📡 Global Chat",
                bgColor = PsiRaAccent,
                textColor = Color.White,
                onClick = onOpenGlobal
            )
            BigNexusCard(
                text = "📻 Private Channel",
                bgColor = Color(0xFF16213E),
                textColor = PsiRaAccent,
                onClick = onOpenWalkie
            )
            BigNexusCard(
                text = "💠 DIRECT E2EE CHATS",
                bgColor = Color(0xFF006064),
                textColor = Color.White,
                onClick = onOpenChats
            )
        }

        Spacer(Modifier.height(36.dp))

        Text(
            text = "Your messages are safe and fully encrypted.",
            color = Color(0x99FFFFFF),
            fontSize = 13.sp
        )
    }
}

@Composable
private fun BigNexusCard(
    text: String,
    bgColor: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = bgColor,
        shadowElevation = 6.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                color = textColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════════
// ── DIRECT CHATS DUAL PANE (Left: Contacts, Right: Conversation) ───────────────
// ════════════════════════════════════════════════════════════════════════════════
@Composable
private fun DirectChatsDualPane(
    myUid: String,
    myName: String,
    selectedContactUid: String?,
    selectedContactName: String?,
    selectedContactAgentId: String?,
    onSelectContact: (uid: String, name: String, agentId: String) -> Unit
) {
    val contacts = remember { mutableStateListOf<ChatItem>() }
    var activeFilter by remember { mutableStateOf("ALL") }
    var showAddDialog by remember { mutableStateOf(false) }
    var searchId by remember { mutableStateOf("") }
    var searchError by remember { mutableStateOf<String?>(null) }
    var isSearching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Realtime Contact Loader (every 2.5s)
    LaunchedEffect(myUid) {
        while (true) {
            try {
                val foundUids = mutableSetOf<String>()

                // 1. Check user_direct_chats/$myUid
                val directChatsJson = FirebaseClient.get("user_direct_chats/$myUid")
                if (directChatsJson.isNotBlank() && directChatsJson != "null") {
                    try {
                        foundUids.addAll(Json.parseToJsonElement(directChatsJson).jsonObject.keys)
                    } catch (_: Exception) {}
                }

                // 2. Scan all user_direct_chats where another user added myUid
                try {
                    val allDirectChatsJson = FirebaseClient.get("user_direct_chats")
                    if (allDirectChatsJson.isNotBlank() && allDirectChatsJson != "null") {
                        val allObj = Json.parseToJsonElement(allDirectChatsJson).jsonObject
                        for ((otherUid, targetObj) in allObj) {
                            if (otherUid != myUid && targetObj is JsonObject && targetObj.containsKey(myUid)) {
                                foundUids.add(otherUid)
                                try { FirebaseClient.put("user_direct_chats/$myUid/$otherUid", "true") } catch (_: Exception) {}
                            }
                        }
                    }
                } catch (_: Exception) {}

                // 3. Scan direct_messages keys to find channels involving myUid
                try {
                    val dmsJson = FirebaseClient.get("direct_messages")
                    if (dmsJson.isNotBlank() && dmsJson != "null") {
                        val dmsObj = Json.parseToJsonElement(dmsJson).jsonObject
                        for (channelKey in dmsObj.keys) {
                            if (channelKey.contains(myUid)) {
                                val parts = channelKey.split("_")
                                if (parts.size == 2) {
                                    val partner = if (parts[0] == myUid) parts[1] else parts[0]
                                    if (partner.isNotEmpty() && partner != myUid) {
                                        foundUids.add(partner)
                                        try {
                                            FirebaseClient.put("user_direct_chats/$myUid/$partner", "true")
                                            FirebaseClient.put("user_direct_chats/$partner/$myUid", "true")
                                        } catch (_: Exception) {}
                                    }
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}

                if (foundUids.isNotEmpty()) {
                    val loaded = mutableListOf<ChatItem>()
                    for (targetUid in foundUids) {
                        try {
                            val userJson = FirebaseClient.get("users/$targetUid")
                            if (userJson.isNotBlank() && userJson != "null") {
                                val userObj = Json.parseToJsonElement(userJson).jsonObject
                                val name = userObj["name"]?.jsonPrimitive?.contentOrNull ?: "Agent"
                                val aid = userObj["agentId"]?.jsonPrimitive?.contentOrNull ?: "00000"
                                val isOnline = userObj["online"]?.jsonPrimitive?.booleanOrNull ?: false
                                val pubKey = userObj["publicKey"]?.jsonPrimitive?.contentOrNull

                                // Pre-warm ECDH key
                                if (pubKey != null) {
                                    try { ECDHKeyManager.deriveSharedKey(targetUid, pubKey) } catch (_: Exception) {}
                                }

                                // Get last message
                                val chName = if (myUid < targetUid) "${myUid}_$targetUid" else "${targetUid}_${myUid}"
                                val msgsData = FirebaseClient.get("direct_messages/$chName")
                                var snippet = "No messages yet"
                                var lastTime = 0L

                                if (msgsData.isNotBlank() && msgsData != "null") {
                                    val msgsObj = Json.parseToJsonElement(msgsData).jsonObject
                                    val lastEntry = msgsObj.entries.lastOrNull()?.value?.jsonObject
                                    if (lastEntry != null) {
                                        val raw = lastEntry["content"]?.jsonPrimitive?.contentOrNull ?: ""
                                        lastTime = lastEntry["timestamp"]?.jsonPrimitive?.longOrNull ?: 0L
                                        val dec = ECDHKeyManager.decryptFromContact(targetUid, raw)
                                        snippet = try { PsiRaConverter.decodeAny(dec) } catch (_: Exception) { dec }
                                    }
                                }

                                loaded.add(ChatItem(targetUid, name, aid, isOnline, snippet, lastTime, 0, ""))
                            }
                        } catch (_: Exception) {}
                    }

                    // Sort: most recent message first
                    loaded.sortByDescending { it.timestamp }

                    withContext(Dispatchers.Main) {
                        contacts.clear()
                        contacts.addAll(loaded)
                        // Auto-select first contact if none selected
                        if (selectedContactUid == null && contacts.isNotEmpty()) {
                            val first = contacts.first()
                            onSelectContact(first.uid, first.name, first.agentId)
                        }
                    }
                }
            } catch (_: Exception) {}
            delay(2500)
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        // ── Contact List Column (340dp) ──
        Surface(
            modifier = Modifier
                .width(340.dp)
                .fillMaxHeight(),
            color = Color(0xFF0F0F1B),
            shadowElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header: Secure Terminal + Add button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Secure Terminal",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = PsiRaAccent
                    )
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(PsiRaAccent)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Connect Node", tint = Color.Black, modifier = Modifier.size(18.dp))
                    }
                }

                // Monospace Telemetry Strip
                Surface(
                    color = Color(0xFF141426),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "🟢 ENCLAVE: SECURE • AES-256 E2EE",
                        color = Color(0xFF00E5FF),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                // Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("ALL CHATS", "DIRECT NODES").forEach { filter ->
                        val isSel = activeFilter == filter
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSel) PsiRaAccent.copy(alpha = 0.25f) else Color(0xFF1C1C30),
                            modifier = Modifier.clickable { activeFilter = filter }
                        ) {
                            Text(
                                text = filter,
                                color = if (isSel) PsiRaAccent else Color(0xFF9090A0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color(0x22FFFFFF))

                // Contacts LazyColumn
                LazyColumn(
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(contacts) { contact ->
                        val isSelected = contact.uid == selectedContactUid
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectContact(contact.uid, contact.name, contact.agentId) },
                            color = if (isSelected) Color(0xFF1E1E36) else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF2B2B4A)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = contact.name.take(1).uppercase(),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                            color = PsiRaAccent
                                        )
                                    }
                                    if (contact.online) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .align(Alignment.BottomEnd)
                                                .clip(CircleShape)
                                                .background(Color(0xFF00E676))
                                                .border(2.dp, Color(0xFF0F0F1B), CircleShape)
                                        )
                                    }
                                }

                                Spacer(Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = contact.name,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "ID: #${contact.agentId}",
                                            fontSize = 11.sp,
                                            color = PsiRaAccentCyan,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = contact.lastMessage,
                                        fontSize = 12.sp,
                                        color = Color(0xFF8E8EA0),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── Right Conversation Pane ──
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Color(0xFF131324))
        ) {
            if (selectedContactUid != null && selectedContactName != null) {
                val chName = if (myUid < selectedContactUid) "${myUid}_$selectedContactUid" else "${selectedContactUid}_${myUid}"
                ChatConversationPane(
                    channel = "direct_messages/$chName",
                    title = selectedContactName,
                    isDirect = true,
                    targetUid = selectedContactUid,
                    myUid = myUid,
                    myName = myName
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🛡️", fontSize = 48.sp)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "NO ACTIVE LINK SELECTED",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = PsiRaAccent,
                            letterSpacing = 2.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Select an agent from the terminal or click [+] to establish an ECDH link.",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }
            }
        }
    }

    // ── Connect Node Modal (5/7-digit Agent ID lookup) ──
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("ESTABLISH SECURE LINK", color = PsiRaAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column {
                    Text("Enter the 5-digit or 7-digit User ID of the node:", fontSize = 13.sp, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = searchId,
                        onValueChange = { searchId = it },
                        placeholder = { Text("e.g. 32199 or 55611") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (searchError != null) {
                        Text(searchError ?: "", color = PsiRaError, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = searchId.trim().removePrefix("#")
                        if (clean.length in 5..7) {
                            isSearching = true
                            searchError = null
                            scope.launch(Dispatchers.IO) {
                                try {
                                    val usersRaw = FirebaseClient.get("users")
                                    val usersObj = Json.parseToJsonElement(usersRaw).jsonObject
                                    var foundUid: String? = null
                                    var foundName = "Agent"

                                    for ((uid, uElement) in usersObj) {
                                        val uObj = uElement.jsonObject
                                        val uAgentId = uObj["agentId"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("#")
                                        if (uAgentId == clean) {
                                            foundUid = uid
                                            foundName = uObj["name"]?.jsonPrimitive?.contentOrNull ?: "Agent"
                                            break
                                        }
                                    }

                                    withContext(Dispatchers.Main) {
                                        isSearching = false
                                        if (foundUid != null) {
                                            if (foundUid == myUid) {
                                                searchError = "You cannot chat with yourself."
                                            } else {
                                                // Register direct chat link in Firebase
                                                scope.launch(Dispatchers.IO) {
                                                    try {
                                                        FirebaseClient.put("user_direct_chats/$myUid/$foundUid", "true")
                                                        FirebaseClient.put("user_direct_chats/$foundUid/$myUid", "true")
                                                        val pubRaw = FirebaseClient.get("users/$foundUid/publicKey")
                                                        val cleanPub = pubRaw.trim().removeSurrounding("\"").trim()
                                                        if (cleanPub.isNotBlank() && cleanPub != "null") {
                                                            ECDHKeyManager.deriveSharedKey(foundUid, cleanPub)
                                                        }
                                                    } catch (_: Exception) {}
                                                }
                                                showAddDialog = false
                                                onSelectContact(foundUid, foundName, clean)
                                            }
                                        } else {
                                            searchError = "Agent ID #$clean not found in network."
                                        }
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        isSearching = false
                                        searchError = "Error: ${e.message}"
                                    }
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent),
                    enabled = !isSearching && searchId.trim().removePrefix("#").length in 5..7
                ) {
                    Text(if (isSearching) "CONNECTING..." else "LINK", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("CANCEL", color = Color.Gray) }
            },
            containerColor = Color(0xFF131D31),
            shape = RoundedCornerShape(16.dp)
        )
    }
}

// ════════════════════════════════════════════════════════════════════════════════
// ── CHAT CONVERSATION PANE (Realtime Chat with ECDH / Quoted Replies) ─────────
// ════════════════════════════════════════════════════════════════════════════════
@Composable
fun ChatConversationPane(
    channel: String,
    title: String,
    isDirect: Boolean,
    targetUid: String?,
    myUid: String,
    myName: String
) {
    var inputText by remember { mutableStateOf("") }
    var isCipherMode by remember { mutableStateOf(false) }
    var replyingTo by remember { mutableStateOf<Message?>(null) }
    val messages = remember { mutableStateListOf<Message>() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // ── 1. Key priming & Message Fetching ──
    LaunchedEffect(channel, targetUid) {
        messages.clear()

        // If direct, prime contact ECDH key first
        if (isDirect && targetUid != null) {
            try {
                val pubRaw = FirebaseClient.get("users/$targetUid/publicKey")
                val cleanPub = pubRaw.trim().removeSurrounding("\"").trim()
                if (cleanPub.isNotBlank() && cleanPub != "null") {
                    ECDHKeyManager.deriveSharedKey(targetUid, cleanPub)
                }
            } catch (_: Exception) {}
        }

        // Realtime Polling Loop (every 1.5s)
        while (true) {
            try {
                val data = FirebaseClient.get(channel)
                if (data.isNotBlank() && data != "null") {
                    val jsonObj = Json.parseToJsonElement(data).jsonObject
                    val loaded = mutableListOf<Message>()

                    for ((key, element) in jsonObj) {
                        try {
                            val rawMsg = com.project1.psira.model.MessageJson.decodeFromJsonElement(Message.serializer(), element)
                            rawMsg.id = key

                            // Mark as read if sent by other party and not read yet
                            if (rawMsg.sender != myName && rawMsg.status != "read") {
                                try {
                                    FirebaseClient.put("$channel/$key/status", "\"read\"")
                                } catch (_: Exception) {}
                            }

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
                        val hasChanged = loaded.size != messages.size ||
                            loaded.lastOrNull()?.id != messages.lastOrNull()?.id ||
                            loaded.lastOrNull()?.status != messages.lastOrNull()?.status

                        if (hasChanged) {
                            messages.clear()
                            messages.addAll(loaded)
                            if (messages.isNotEmpty()) {
                                listState.scrollToItem(messages.size - 1)
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
            delay(1500)
        }
    }

    fun sendMessage() {
        val text = inputText.trim()
        if (text.isEmpty()) return

        val textToSend = if (isCipherMode) PsiRaConverter.encode(text) else text
        val replyId = replyingTo?.id
        val replySender = replyingTo?.sender
        val replySnippet = replyingTo?.content?.take(40)
        replyingTo = null
        inputText = ""

        scope.launch(Dispatchers.IO) {
            val encryptedContent = if (isDirect && targetUid != null) {
                val pubRaw = try { FirebaseClient.get("users/$targetUid/publicKey") } catch (_: Exception) { "" }
                val cleanPub = pubRaw.trim().removeSurrounding("\"").trim()
                ECDHKeyManager.encryptForContact(targetUid, textToSend, cleanPub.ifBlank { null })
            } else {
                AESEncryption.encryptWithKey(textToSend, AESEncryption.GLOBAL_GROUP_KEY)
            }

            val newMsg = Message(
                id = null,
                sender = myName,
                content = encryptedContent,
                timestamp = System.currentTimeMillis(),
                status = "sent",
                replyToId = replyId,
                replyToSender = replySender,
                replyToText = replySnippet
            )

            try {
                val jsonPayload = com.project1.psira.model.MessageJson.encodeToString(Message.serializer(), newMsg)
                FirebaseClient.post(channel, jsonPayload)

                // Register link in user_direct_chats
                if (isDirect && targetUid != null) {
                    FirebaseClient.put("user_direct_chats/$myUid/$targetUid", "true")
                    FirebaseClient.put("user_direct_chats/$targetUid/$myUid", "true")
                }
            } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF131324))
    ) {
        // ── Top Action Bar ──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFF17172B),
            shadowElevation = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Cipher Orb Toggle
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (isCipherMode) PsiRaError.copy(alpha = 0.25f) else Color(0xFF262642))
                            .clickable { isCipherMode = !isCipherMode },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (isCipherMode) "👁‍🗨" else "🔮", fontSize = 16.sp)
                    }

                    Spacer(Modifier.width(12.dp))

                    Column {
                        Text(
                            text = title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = if (isCipherMode) "⚠ PSIRA CIPHER ACTIVE" else "● PSIRA SECURE MODE ACTIVE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isCipherMode) PsiRaError else PsiRaAccent
                        )
                    }
                }

                IconButton(
                    onClick = { messages.clear() }
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Wipe", tint = Color(0xFFFF4757))
                }
            }
        }

        // ── Message Feed ──
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Spacer(Modifier.height(8.dp)) }

            items(messages) { msg ->
                val isMe = msg.sender == myName
                val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
                val timeStr = timeFormat.format(Date(msg.timestamp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        modifier = Modifier
                            .widthIn(max = 480.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { replyingTo = msg },
                        color = if (isMe) PsiRaBubbleSent else PsiRaBubbleReceived,
                        shadowElevation = 2.dp
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (!isMe) {
                                Text(
                                    text = msg.sender ?: "Agent",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PsiRaAccentLight,
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }

                            // Quoted reply display
                            if (!msg.replyToText.isNullOrBlank()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    color = Color(0x33000000)
                                ) {
                                    Row(modifier = Modifier.padding(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .fillMaxHeight()
                                                .background(Color(0xFF00E5FF))
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Column {
                                            Text(msg.replyToSender ?: "Agent", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                                            Text(msg.replyToText ?: "", fontSize = 11.sp, color = Color(0xFFC0C0C0), maxLines = 1)
                                        }
                                    }
                                }
                            }

                            Text(
                                text = msg.content ?: "",
                                fontSize = 14.sp,
                                color = Color.White
                            )

                            Row(
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = timeStr,
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.6f)
                                )
                                if (isMe) {
                                    Spacer(Modifier.width(4.dp))
                                    Text("✓✓", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PsiRaTicks)
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }

        // ── Quoted Reply Preview Bar ──
        if (replyingTo != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFF1B1B32)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("↩", fontSize = 16.sp, color = Color(0xFF00E5FF))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Replying to ${replyingTo?.sender}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                            Text(replyingTo?.content?.take(50) ?: "", fontSize = 11.sp, color = Color.LightGray, maxLines = 1)
                        }
                    }
                    IconButton(onClick = { replyingTo = null }) {
                        Text("✕", color = Color.Gray, fontSize = 14.sp)
                    }
                }
            }
        }

        // ── Input Bar ──
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFF17172B)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(if (isCipherMode) "Type cipher message..." else "Type a secure message...", color = Color(0xFF6B6B8A)) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF131326),
                        unfocusedContainerColor = Color(0xFF131326),
                        focusedBorderColor = PsiRaAccent,
                        unfocusedBorderColor = Color(0xFF2C2C4A),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    singleLine = true
                )

                Spacer(Modifier.width(10.dp))

                IconButton(
                    onClick = { sendMessage() },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(PsiRaAccent)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.Black, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ════════════════════════════════════════════════════════════════════════════════
// ── WALKIE TAB (7-Digit Frequency Mesh) ────────────────────────────────────────
// ════════════════════════════════════════════════════════════════════════════════
@Composable
private fun WalkieTabContent(
    frequency: String,
    myUid: String,
    myName: String,
    onChangeFrequency: (String) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    var inputFreq by remember { mutableStateOf(frequency) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color(0xFF131D31),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📻", fontSize = 20.sp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("PRIVATE MESH FREQUENCY", fontSize = 11.sp, color = PsiRaAccentCyan, fontWeight = FontWeight.Bold)
                        Text("#$frequency", fontSize = 16.sp, color = Color.White, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                }
                Button(
                    onClick = { showDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent)
                ) {
                    Text("TUNE FREQUENCY", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }

        ChatConversationPane(
            channel = "freq_$frequency",
            title = "Mesh Frequency #$frequency",
            isDirect = false,
            targetUid = null,
            myUid = myUid,
            myName = myName
        )
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("TUNE 7-DIGIT FREQUENCY", color = PsiRaAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                OutlinedTextField(
                    value = inputFreq,
                    onValueChange = { if (it.length <= 7 && it.all { c -> c.isDigit() }) inputFreq = it },
                    singleLine = true,
                    placeholder = { Text("7777777") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (inputFreq.length == 7) {
                            onChangeFrequency(inputFreq)
                            showDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent),
                    enabled = inputFreq.length == 7
                ) {
                    Text("CONNECT")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("CANCEL", color = Color.Gray) }
            },
            containerColor = Color(0xFF131D31),
            shape = RoundedCornerShape(16.dp)
        )
    }
}
