package com.project1.psira.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.project1.psira.network.FirebaseClient
import com.project1.psira.ui.theme.*
import java.io.File

fun parseHexColor(hex: String): Color {
    val clean = hex.removePrefix("#")
    val colorLong = clean.toLongOrNull(16) ?: 0xB388FFL
    return if (clean.length == 6) {
        Color(colorLong or 0xFF000000L)
    } else {
        Color(colorLong)
    }
}

data class ThemePreset(
    val id: String,
    val name: String,
    val hexColor: String,
    val desc: String
)

val THEME_PRESETS = listOf(
    ThemePreset("MIDNIGHT", "Midnight Amethyst", "#B388FF", "Royal Cryptography & Purple Glow (Default)"),
    ThemePreset("EMERALD",  "Emerald Shadow",    "#00E676", "Matrix Cyber Green & Tactical HUD"),
    ThemePreset("RUBY",     "Ruby Protocol",     "#FF1744", "High-Threat Red Alert & Warning Glow"),
    ThemePreset("COBALT",   "Cobalt Sky",        "#2979FF", "Deep-Sea Navy & Cyber Defense Blue"),
    ThemePreset("OBSIDIAN", "Obsidian Cyan",     "#00FFFF", "High-Contrast Pure Neon Cyan"),
    ThemePreset("DESERT",   "Desert Amber",      "#FFD600", "Military Tactical Gold & Sand Grid"),
    ThemePreset("DEEPSEA",  "Deep Sea Oceanic",  "#00B8D4", "Submarine Stealth Oceanic Teal"),
    ThemePreset("NOVA",     "Nova Flare",        "#FF6D00", "Sunset Warning Orange & Hazard Grid"),
    ThemePreset("COSMOS",   "Deep Cosmos (JWST)","#00E5FF", "Deep Space Telemetry & Infrared Gold"),
    ThemePreset("GHOST",    "Ghost Monolith",    "#9E9E9E", "Minimalist Matte Monochrome Gray")
)

/**
 * Authentic Android PsiRa Settings Screen (Port of SettingsActivity.kt v3.5.0)
 * - Disguise Studio & Active Cloak Selector (Clock vs Calculator)
 * - Theme Studio with 10 presets & UI Styles (Liquid Glass, Cyber, OLED, Cosmos)
 * - Deep Space Science & Cosmic Telemetry (JWST, Crab Pulsar, 1420.405 MHz line)
 * - Decoy Briefing Guide
 * - Panic / Self-Destruct PIN configuration
 * - Session termination & Account management
 */
@Composable
fun SettingsScreen(
    dataDir: File,
    onBack: () -> Unit
) {
    val passFile = remember { File(dataDir, "vault_pass.txt") }
    val panicFile = remember { File(dataDir, "panic_code.txt") }
    val cloakFile = remember { File(dataDir, "cloak_type.txt") }
    val themeFile = remember { File(dataDir, "app_theme.txt") }
    val styleFile = remember { File(dataDir, "ui_style.txt") }

    var activeCloak by remember { mutableStateOf(if (cloakFile.exists()) cloakFile.readText().trim() else "CLOCK") }
    var activeTheme by remember { mutableStateOf(if (themeFile.exists()) themeFile.readText().trim() else "MIDNIGHT") }
    var activeStyle by remember { mutableStateOf(if (styleFile.exists()) styleFile.readText().trim() else "LIQUID_GLASS") }
    var panicCode by remember { mutableStateOf(if (panicFile.exists()) panicFile.readText().trim() else "") }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showTelemetryDialog by remember { mutableStateOf(false) }
    var showDecoyGuideDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showPanicDialog by remember { mutableStateOf(false) }
    var noticeMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PsiRaBackground)
    ) {
        // Top App Bar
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
                    text = "ENCLAVE SETTINGS",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = PsiRaAccent,
                    letterSpacing = 1.sp
                )
            }
        }

        // Scrollable Settings Content
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (noticeMessage != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)),
                    color = Color(0x3344FF88)
                ) {
                    Text(
                        text = noticeMessage ?: "",
                        color = Color(0xFF44FF88),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // ── 1. THEME STUDIO & UI STYLES ──
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PsiRaSurface),
                modifier = Modifier.clickable { showThemeDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(18.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🎨 THEME STUDIO", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PsiRaAccent)
                        Spacer(Modifier.height(4.dp))
                        Text("Theme: $activeTheme • Style: ${activeStyle.replace("_", " ")}", fontSize = 12.sp, color = PsiRaTextSecondary)
                    }
                    Text("OPEN ›", color = PsiRaAccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // ── 2. ACTIVE DISGUISE CLOAK SELECTOR ──
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PsiRaSurface)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("🎭 ACTIVE DISGUISE CLOAK", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PsiRaAccent)
                    Spacer(Modifier.height(4.dp))
                    Text("Select which deceptive interface launches on startup:", fontSize = 12.sp, color = PsiRaTextSecondary)
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = {
                                activeCloak = "CLOCK"
                                cloakFile.writeText("CLOCK")
                                noticeMessage = "Startup Cloak set to: Analog Clock (02:35 unlock)"
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (activeCloak == "CLOCK") PsiRaAccent else Color(0xFF1E1E36)
                            )
                        ) {
                            Text("🕒 Analog Clock", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        Button(
                            onClick = {
                                activeCloak = "CALCULATOR"
                                cloakFile.writeText("CALCULATOR")
                                noticeMessage = "Startup Cloak set to: Calculator (9999 unlock)"
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (activeCloak == "CALCULATOR") PsiRaAccent else Color(0xFF1E1E36)
                            )
                        ) {
                            Text("🔢 Calculator", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // ── 3. DEEP SPACE COSMIC TELEMETRY (JWST / Pulsar / 1420 MHz) ──
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PsiRaSurface),
                modifier = Modifier.clickable { showTelemetryDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(18.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🌌 DEEP SPACE SCIENCE TELEMETRY", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PsiRaAccentCyan)
                        Spacer(Modifier.height(4.dp))
                        Text("Sun-Earth L2 • Crab Pulsar B0531+21 • 1420.405 MHz Line", fontSize = 12.sp, color = PsiRaTextSecondary)
                    }
                    Text("INSPECT ›", color = PsiRaAccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // ── 4. DECOY BRIEFING & TRIGGER LOGICS ──
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PsiRaSurface),
                modifier = Modifier.clickable { showDecoyGuideDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(18.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("📖 8-MODULE DECOY BRIEFING", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                        Spacer(Modifier.height(4.dp))
                        Text("Learn secret trigger equations, times, and taps for all decoys", fontSize = 12.sp, color = PsiRaTextSecondary)
                    }
                    Text("VIEW ›", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // ── 5. SELF-DESTRUCT PANIC PIN ──
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PsiRaSurface),
                modifier = Modifier.clickable { showPanicDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(18.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🚨 PANIC / SELF-DESTRUCT PIN", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = PsiRaError)
                        Spacer(Modifier.height(4.dp))
                        Text(if (panicCode.isNotBlank()) "PIN Configured (Silent Eradication)" else "Not Configured", fontSize = 12.sp, color = PsiRaTextSecondary)
                    }
                    Text("CONFIG ›", color = PsiRaError, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // ── 6. ABOUT PSIRA & ENCLAVE INFO ──
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PsiRaSurface),
                modifier = Modifier.clickable { showAboutDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(18.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ℹ️ ABOUT PSIRA", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                        Spacer(Modifier.height(4.dp))
                        Text("v3.5.0 • Build 338 • The Spectre Enclave", fontSize = 12.sp, color = PsiRaTextSecondary)
                    }
                    Text("ABOUT ›", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(10.dp))

            // ── 7. TERMINATE SESSION BUTTON ──
            Button(
                onClick = {
                    try {
                        FirebaseClient.signOut()
                        File(dataDir, "session.json").delete()
                        onBack()
                    } catch (_: Exception) {}
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C151B))
            ) {
                Text("LOG OUT & TERMINATE SESSION", color = PsiRaError, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }

    // ── THEME STUDIO MODAL ──
    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("THEME STUDIO & PALETTES", color = PsiRaAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Select Enclave Accent Theme:", fontSize = 13.sp, color = Color.White)
                    for (preset in THEME_PRESETS) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, if (activeTheme == preset.id) parseHexColor(preset.hexColor) else Color.Transparent, RoundedCornerShape(10.dp))
                                .clickable {
                                    activeTheme = preset.id
                                    themeFile.writeText(preset.id)
                                    noticeMessage = "Applied theme: ${preset.name}"
                                    showThemeDialog = false
                                },
                            color = Color(0xFF131D31)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(preset.hexColor))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(preset.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(preset.desc, color = PsiRaTextSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("CLOSE", color = PsiRaAccentCyan) }
            },
            containerColor = Color(0xFF0F172A),
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ── DEEP SPACE TELEMETRY MODAL ──
    if (showTelemetryDialog) {
        AlertDialog(
            onDismissRequest = { showTelemetryDialog = false },
            title = {
                Text(
                    text = "🌌 DEEP COSMOS TELEMETRY",
                    color = PsiRaAccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = """
                            DEEP SPACE NETWORK & COSMIC TELEMETRY
                            ----------------------------------------
                            • Orbital Anchor: Sun-Earth L2 (James Webb Space Telescope)
                            • Distance to L2: 1,500,000 km (Nominal halo orbit)
                            • Neutral Hydrogen Line (H I): 1,420.405751 MHz (λ = 21.1 cm)
                            • Crab Pulsar (PSR B0531+21): Period 33.5028583 ms
                            • Voyager 1 Ephemeris: ~163.2 AU (~24.4 billion km)
                            • Cosmic Microwave Background (CMB): 2.72548 ± 0.00057 K
                            • Enclave Cryptographic Entropy: Cosmic background seed active
                            
                            Telemetry status: ALL SYSTEMS NOMINAL
                        """.trimIndent(),
                        color = Color(0xFFE0E0E0),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showTelemetryDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccentCyan)
                ) {
                    Text("TRANSMIT ACK", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = Color(0xFF0C1322),
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ── DECOY BRIEFING MODAL ──
    if (showDecoyGuideDialog) {
        AlertDialog(
            onDismissRequest = { showDecoyGuideDialog = false },
            title = { Text("8-MODULE DECOY BRIEFING", color = PsiRaAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = """
                            DECOY TRIGGER LOGICS:
                            
                            1. CLOCK: Move hands to secret time 02:35 or tap center 3 times to open calibration.
                            2. CALCULATOR: Enter secret equation (default: 9999) and press [ = ].
                            3. DIARY: Type secret password and tap 'Save'.
                            4. VOICE MEMOS: Long press the RED record button secret number of times (default: 5).
                            5. DAY PLANNER: Select secret date on the calendar (default: 01-01).
                            6. CURRENCY: Tap the refresh icon secret number of times (default: 5).
                            7. UNIT CONVERTER: Enter secret number (default: 99.9) and tap convert.
                            8. RETRO ARCADE: Tap the arcade title header 4 times to unlock operator prompt.
                        """.trimIndent(),
                        color = Color(0xFFD0D0E0),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showDecoyGuideDialog = false }) { Text("DISMISS", color = PsiRaAccent) }
            },
            containerColor = Color(0xFF0F172A),
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ── ABOUT PSIRA MODAL ──
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("ABOUT PSIRA", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text(
                    text = """
                        PsiRa | Enclave Build v3.5.0 (Build 338)
                        --------------------------------------
                        Military-grade zero-trace end-to-end encrypted enclave.
                        
                        • Cross-Platform Compose Multiplatform Engine
                        • Multi-Era Hybrid Cryptography (P-256 ECDH + AES-256-GCM)
                        • Realtime Double-Tick Receipt Protocol
                        • Zero-Knowledge Ephemeral Communication
                        
                        Website: https://primextech.me
                    """.trimIndent(),
                    color = Color(0xFFD0D0E0),
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("CLOSE", color = PsiRaAccentCyan) }
            },
            containerColor = Color(0xFF0F172A),
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ── PANIC PIN CONFIG MODAL ──
    if (showPanicDialog) {
        var tempPin by remember { mutableStateOf(panicCode) }
        AlertDialog(
            onDismissRequest = { showPanicDialog = false },
            title = { Text("CONFIG SELF-DESTRUCT PIN", color = PsiRaError, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                Column {
                    Text(
                        text = "Entering this PIN into any disguise immediately and irrevocably erases all cryptographic keys, cached sessions, and local databases.",
                        color = Color.White,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tempPin,
                        onValueChange = { tempPin = it },
                        singleLine = true,
                        placeholder = { Text("e.g. 0000") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        panicCode = tempPin.trim()
                        if (panicCode.isNotBlank()) panicFile.writeText(panicCode) else panicFile.delete()
                        noticeMessage = "Panic PIN updated."
                        showPanicDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PsiRaError)
                ) {
                    Text("SAVE PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPanicDialog = false }) { Text("CANCEL", color = Color.Gray) }
            },
            containerColor = Color(0xFF0F172A),
            shape = RoundedCornerShape(16.dp)
        )
    }
}
