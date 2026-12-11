package com.project1.psira.ui.screens

import androidx.compose.runtime.*
import com.project1.psira.network.FirebaseClient
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File

sealed interface Screen {
    data object DisguiseClock : Screen
    data object DisguiseCalculator : Screen
    data object Login : Screen
    data object Shell : Screen
}

@Composable
fun AppNavigator(dataDir: File) {
    val sessionFile = remember { File(dataDir, "session.json") }
    var currentScreen by remember { mutableStateOf<Screen>(Screen.Login) }
    var userDisplayName by remember { mutableStateOf("Agent") }
    var userUid by remember { mutableStateOf("") }
    var userAgentId by remember { mutableStateOf("00000") }
    val scope = rememberCoroutineScope()

    // ── Load saved session on startup ──
    LaunchedEffect(Unit) {
        if (sessionFile.exists()) {
            try {
                val json = Json.parseToJsonElement(sessionFile.readText()).jsonObject
                val uid = json["uid"]?.jsonPrimitive?.contentOrNull ?: ""
                val name = json["name"]?.jsonPrimitive?.contentOrNull ?: "Agent"
                val agentId = json["agentId"]?.jsonPrimitive?.contentOrNull ?: "00000"
                val idToken = json["idToken"]?.jsonPrimitive?.contentOrNull ?: ""
                val refreshToken = json["refreshToken"]?.jsonPrimitive?.contentOrNull ?: ""

                if (uid.isNotEmpty()) {
                    userUid = uid
                    userDisplayName = name
                    userAgentId = agentId
                    FirebaseClient.setTokens(idToken, refreshToken)

                    // Directly enter the desktop enclave shell
                    currentScreen = Screen.Shell

                    // Refresh token in background and ensure public key + online status are synchronized
                    scope.launch {
                        try {
                            val newIdToken = FirebaseClient.refreshIdToken()
                            saveSession(dataDir, uid, json["email"]?.jsonPrimitive?.contentOrNull ?: "", name, agentId, newIdToken, refreshToken)
                        } catch (_: Exception) {}

                        try {
                            val pubKey = com.project1.psira.crypto.ECDHKeyManager.initializeKeys()
                            FirebaseClient.put("users/$uid/publicKey", "\"$pubKey\"")
                            FirebaseClient.put("users/$uid/online", "true")
                        } catch (_: Exception) {}
                    }
                } else {
                    currentScreen = Screen.Login
                }
            } catch (_: Exception) {
                currentScreen = Screen.Login
            }
        } else {
            currentScreen = Screen.Login
        }
    }

    when (currentScreen) {
        is Screen.DisguiseClock -> {
            ClockDisguiseScreen(
                dataDir = dataDir,
                onUnlocked = {
                    currentScreen = if (userUid.isNotEmpty()) Screen.Shell else Screen.Login
                }
            )
        }
        is Screen.DisguiseCalculator -> {
            CalculatorDisguiseScreen(
                dataDir = dataDir,
                onUnlocked = {
                    currentScreen = if (userUid.isNotEmpty()) Screen.Shell else Screen.Login
                }
            )
        }
        is Screen.Login -> {
            LoginScreen(
                dataDir = dataDir,
                onLoginSuccess = { uid, name, agentId ->
                    userUid = uid
                    userDisplayName = name
                    userAgentId = agentId
                    currentScreen = Screen.Shell
                },
                onSkipOffline = {
                    userUid = "ghost_${System.currentTimeMillis() % 10000}"
                    userDisplayName = "Ghost Node"
                    userAgentId = (10000..99999).random().toString()
                    currentScreen = Screen.Shell
                }
            )
        }
        is Screen.Shell -> {
            MainShellScreen(
                dataDir = dataDir,
                myUid = userUid,
                myName = userDisplayName,
                myAgentId = userAgentId,
                onLockEnclave = {
                    val cloakPref = File(dataDir, "cloak_type.txt")
                    val cloakType = if (cloakPref.exists()) cloakPref.readText().trim() else "CLOCK"
                    currentScreen = if (cloakType == "CALCULATOR") Screen.DisguiseCalculator else Screen.DisguiseClock
                },
                onSignOut = {
                    try {
                        FirebaseClient.signOut()
                        sessionFile.delete()
                    } catch (_: Exception) {}
                    userUid = ""
                    userDisplayName = ""
                    userAgentId = ""
                    currentScreen = Screen.Login
                }
            )
        }
    }
}
