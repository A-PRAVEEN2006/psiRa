package com.project1.psira

import androidx.compose.desktop.ui.tooling.preview.Preview
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import com.project1.psira.config.PsiraConfig
import com.project1.psira.crypto.AESEncryption
import com.project1.psira.crypto.ECDHKeyManager
import com.project1.psira.util.RateLimiter
import com.project1.psira.ui.theme.PsiRaTheme
import com.project1.psira.ui.screens.AppNavigator

fun main() = application {
    // Initialize data directory
    val homeDir = System.getProperty("user.home")
    val dataDir = java.io.File(homeDir, PsiraConfig.DATA_DIR_NAME)
    dataDir.mkdirs()

    // Initialize subsystems
    AESEncryption.initMasterKey(java.io.File(dataDir, "keys"))
    ECDHKeyManager.initialize(dataDir)
    RateLimiter.initialize(dataDir)

    Window(
        onCloseRequest = ::exitApplication,
        title = "PsiRa // Spectre Enclave",
        state = rememberWindowState(
            size = DpSize(1060.dp, 700.dp),
            position = WindowPosition(Alignment.Center)
        ),
        resizable = true
    ) {
        PsiRaTheme {
            AppNavigator(dataDir = dataDir)
        }
    }
}
