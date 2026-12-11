package com.project1.psira.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Authentic PsiRa Color Palette (from colors.xml & themes.xml)
val PsiRaBackground = Color(0xFF0A0A0A) // ?android:attr/colorBackground (#0A0A0A)
val PsiRaSurface = Color(0xFF121212)    // ?attr/colorSurface
val PsiRaSurfaceElevated = Color(0xFF161622) // Surface for cards
val PsiRaAccent = Color(0xFFB388FF)     // @color/psira_accent (#B388FF)
val PsiRaAccentDark = Color(0xFF7B61FF) // #7B61FF
val PsiRaAccentLight = Color(0xFFA78BFA)// #A78BFA
val PsiRaAccentCyan = Color(0xFF00E5FF) // Cyber / Proximity cyan
val PsiRaCyanMesh = Color(0xFF006064)   // Active Wi-Fi Mesh button background (#006064)
val PsiRaRed = Color(0xFFFF1744)        // @color/psira_red / colorError
val PsiRaError = Color(0xFFFF1744)
val PsiRaGreen = Color(0xFF00FF00)      // STATUS: ONLINE (#00FF00)
val PsiRaSuccess = Color(0xFF00FF00)
val PsiRaTicks = Color(0xFF79D7BE)      // Double tick status (#79D7BE)

val PsiRaTextPrimary = Color(0xFFE0E0E0)
val PsiRaTextSecondary = Color(0xFF8E8EA0)

// Calculator Disguise Key Colors
val PsiRaCalcKeyBg = Color(0xFF1A1A1A)  // @color/colorCalcKeyBg
val PsiRaCalcKeyText = Color(0xFFFFFFFF)// @color/colorCalcKeyText

// Chat Specific Colors
val PsiRaChatBg = Color(0xFF131324)     // activity_chat.xml background
val PsiRaChatInputBar = Color(0xFF1A1A2E) // bottomInputBar background
val PsiRaBubbleSent = Color(0xFF6C5CE7) // Sent message bubble
val PsiRaBubbleReceived = Color(0xFF1E1E38) // Received message bubble

private val DarkColorScheme = darkColorScheme(
    primary = PsiRaAccent,
    onPrimary = Color(0xFF000000),
    secondary = PsiRaAccentDark,
    onSecondary = Color.White,
    background = PsiRaBackground,
    onBackground = PsiRaTextPrimary,
    surface = PsiRaSurface,
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = PsiRaSurfaceElevated,
    onSurfaceVariant = PsiRaTextSecondary,
    error = PsiRaError,
    onError = Color.White
)

@Composable
fun PsiRaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography(),
        content = content
    )
}
