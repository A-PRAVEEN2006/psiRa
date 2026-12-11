package com.project1.psira.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project1.psira.ui.theme.*

/**
 * Authentic Android PsiRa Nexus Dashboard
 * Replicates activity_nexus_dashboard.xml layout, colors, and behavior
 */
@Composable
fun DashboardScreen(
    displayName: String,
    agentId: String,
    uid: String,
    onOpenGlobal: () -> Unit,
    onOpenWalkie: (String) -> Unit,
    onOpenDirect: (targetUid: String, targetName: String) -> Unit,
    onOpenChatsList: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit
) {
    var showWalkieDialog by remember { mutableStateOf(false) }
    var walkieFreq by remember { mutableStateOf("") }
    var showDirectDialog by remember { mutableStateOf(false) }
    var directTargetUid by remember { mutableStateOf("") }
    var directTargetName by remember { mutableStateOf("") }
    var selectedBottomTab by remember { mutableIntStateOf(0) }

    if (showWalkieDialog) {
        AlertDialog(
            onDismissRequest = { showWalkieDialog = false },
            title = { Text("JOIN PRIVATE MESH", color = PsiRaAccent, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Enter 7-digit frequency for private mesh enclave:", fontSize = 13.sp, color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = walkieFreq,
                        onValueChange = { if (it.length <= 7 && it.all { c -> c.isDigit() }) walkieFreq = it },
                        singleLine = true,
                        placeholder = { Text("7-Digit Frequency", color = Color.Gray) }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (walkieFreq.length == 7) {
                            showWalkieDialog = false
                            onOpenWalkie(walkieFreq)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent),
                    enabled = walkieFreq.length == 7
                ) { Text("JOIN", color = Color.Black, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showWalkieDialog = false }) { Text("CANCEL", color = Color.Gray) }
            }
        )
    }

    if (showDirectDialog) {
        AlertDialog(
            onDismissRequest = { showDirectDialog = false },
            title = { Text("DIRECT E2EE CHANNEL", color = PsiRaAccent, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Establish point-to-point ECDH P-256 link:", fontSize = 13.sp, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = directTargetName,
                        onValueChange = { directTargetName = it },
                        label = { Text("Agent Call-Sign") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = directTargetUid,
                        onValueChange = { directTargetUid = it },
                        label = { Text("Agent UID / ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (directTargetUid.isNotBlank()) {
                            showDirectDialog = false
                            onOpenDirect(directTargetUid.trim(), directTargetName.ifBlank { "Agent" })
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent),
                    enabled = directTargetUid.isNotBlank()
                ) { Text("CONNECT", color = Color.Black, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDirectDialog = false }) { Text("CANCEL", color = Color.Gray) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PsiRaBackground)
    ) {
        // Main Content Container matching activity_nexus_dashboard.xml
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            // Identity Bar: USER: <NAME>, ID: [XXXXXXX] on left, LOG OUT on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = "USER: ${displayName.uppercase()}",
                        color = Color(0xFFE0E0E0),
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "ID: [$agentId]",
                        color = PsiRaAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }

                Text(
                    text = "LOCK ENCLAVE",
                    color = PsiRaRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable(onClick = onLock)
                        .padding(4.dp)
                )
            }

            // Big Centered Title: "PsiRa" (textSize="42sp" bold textStyle="bold" colorPrimary)
            Text(
                text = "PsiRa",
                color = PsiRaAccent,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 32.dp)
            )

            // Button 1: btnGlobal (75dp, backgroundTint="?attr/colorPrimary", text="📡 Global Chat", bold 18sp)
            BigNexusButton(
                text = "📡 Global Chat",
                bgColor = PsiRaAccent,
                textColor = Color(0xFFFFFFFF),
                onClick = onOpenGlobal
            )

            Spacer(Modifier.height(20.dp))

            // Button 2: btnWalkie (75dp, backgroundTint="?attr/colorSurface", textColor="?attr/colorAccent", text="📻 Private Channel")
            BigNexusButton(
                text = "📻 Private Channel",
                bgColor = PsiRaSurface,
                textColor = PsiRaAccent,
                onClick = { showWalkieDialog = true }
            )

            Spacer(Modifier.height(20.dp))

            // Button 3: btnWifiMesh (75dp, backgroundTint="#006064", textColor="#FFFFFF", text="💠 DIRECT E2EE CHATS")
            BigNexusButton(
                text = "💠 DIRECT E2EE CHATS",
                bgColor = PsiRaCyanMesh,
                textColor = Color(0xFFFFFFFF),
                onClick = onOpenChatsList
            )

            Spacer(Modifier.height(36.dp))

            // Status Indicator (tvStatusIndicator: "STATUS: ONLINE", color="#00FF00", bold 14sp, center)
            Text(
                text = "STATUS: ONLINE",
                color = PsiRaGreen,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            )

            // Encrypted subtitle ("Your messages are safe and fully encrypted.", alpha=0.7)
            Text(
                text = "Your messages are safe and fully encrypted.",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Bottom Navigation Bar replicating menu_bottom_nav.xml
        Surface(
            color = PsiRaSurface,
            shadowElevation = 8.dp
        ) {
            NavigationBar(
                containerColor = PsiRaSurface,
                contentColor = PsiRaAccent,
                modifier = Modifier.height(64.dp)
            ) {
                NavigationBarItem(
                    selected = selectedBottomTab == 0,
                    onClick = { selectedBottomTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home", fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = PsiRaAccent,
                        selectedTextColor = PsiRaAccent,
                        indicatorColor = PsiRaSurfaceElevated,
                        unselectedIconColor = Color(0xFF8E8EA0),
                        unselectedTextColor = Color(0xFF8E8EA0)
                    )
                )
                NavigationBarItem(
                    selected = selectedBottomTab == 1,
                    onClick = {
                        selectedBottomTab = 1
                        onOpenNotes()
                    },
                    icon = { Icon(Icons.Default.Book, contentDescription = "Death Note") },
                    label = { Text("Death Note", fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = PsiRaAccent,
                        selectedTextColor = PsiRaAccent,
                        indicatorColor = PsiRaSurfaceElevated,
                        unselectedIconColor = Color(0xFF8E8EA0),
                        unselectedTextColor = Color(0xFF8E8EA0)
                    )
                )
                NavigationBarItem(
                    selected = selectedBottomTab == 2,
                    onClick = {
                        selectedBottomTab = 2
                        onOpenChatsList()
                    },
                    icon = { Icon(Icons.Default.Forum, contentDescription = "Chats") },
                    label = { Text("Chats", fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = PsiRaAccent,
                        selectedTextColor = PsiRaAccent,
                        indicatorColor = PsiRaSurfaceElevated,
                        unselectedIconColor = Color(0xFF8E8EA0),
                        unselectedTextColor = Color(0xFF8E8EA0)
                    )
                )
                NavigationBarItem(
                    selected = selectedBottomTab == 3,
                    onClick = {
                        selectedBottomTab = 3
                        onOpenSettings()
                    },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings", fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = PsiRaAccent,
                        selectedTextColor = PsiRaAccent,
                        indicatorColor = PsiRaSurfaceElevated,
                        unselectedIconColor = Color(0xFF8E8EA0),
                        unselectedTextColor = Color(0xFF8E8EA0)
                    )
                )
            }
        }
    }
}

@Composable
private fun BigNexusButton(
    text: String,
    bgColor: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
