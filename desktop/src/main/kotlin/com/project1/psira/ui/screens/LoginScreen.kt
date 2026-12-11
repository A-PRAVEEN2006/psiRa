package com.project1.psira.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project1.psira.crypto.ECDHKeyManager
import com.project1.psira.network.FirebaseClient
import com.project1.psira.ui.theme.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File

/**
 * Authentic Android PsiRa Login & Authentication Screen
 * Replicates activity_login.xml & LoginActivity.kt:
 * - "PsiRa" 48sp in #B388FF with "SPECTRE ENCLAVE" 11sp in #00E5FF
 * - Mode Tab Row ("Sign In" / "Register")
 * - Handles both Email and Agent ID
 * - Preserves existing user profiles, real Agent IDs, and persistent keys
 * - Password visibility toggle & Reset Password link
 */
@Composable
fun LoginScreen(
    dataDir: File,
    onLoginSuccess: (uid: String, name: String, agentId: String) -> Unit,
    onSkipOffline: () -> Unit
) {
    var isRegisterMode by remember { mutableStateOf(false) }
    var accountInput by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PsiRaBackground)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(PsiRaSurface)
                .border(1.dp, Color(0x33B388FF), RoundedCornerShape(20.dp))
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── Logo / Branding ──
            Text(
                text = "PsiRa",
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                color = PsiRaAccent,
                letterSpacing = 2.sp
            )
            Text(
                text = "SPECTRE ENCLAVE",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = PsiRaAccentCyan,
                letterSpacing = 4.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 22.dp)
            )

            // ── Mode Tab Row ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF131324))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (!isRegisterMode) PsiRaAccent else Color.Transparent)
                        .clickable {
                            isRegisterMode = false
                            statusMessage = null
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sign In",
                        color = if (!isRegisterMode) Color.White else PsiRaTextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isRegisterMode) PsiRaAccent else Color.Transparent)
                        .clickable {
                            isRegisterMode = true
                            statusMessage = null
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Register",
                        color = if (isRegisterMode) Color.White else PsiRaTextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ── Fields ──
            if (isRegisterMode) {
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    label = { Text("Agent Call-Sign / Alias") },
                    placeholder = { Text("e.g. Spectre-01") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PsiRaAccentCyan,
                        focusedLabelColor = PsiRaAccentCyan
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                )
            }

            OutlinedTextField(
                value = accountInput,
                onValueChange = { accountInput = it },
                label = { Text(if (isRegisterMode) "Channel Email" else "Email or Agent ID") },
                placeholder = { Text(if (isRegisterMode) "you@example.com" else "Email (e.g. anbuselvan1613@gmail.com)") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PsiRaAccent,
                    focusedLabelColor = PsiRaAccent
                ),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                placeholder = { Text("Min. 6 characters") },
                visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                        Text(if (isPasswordVisible) "👁" else "🔒", fontSize = 14.sp)
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PsiRaAccent,
                    focusedLabelColor = PsiRaAccent
                ),
                modifier = Modifier.fillMaxWidth().padding(bottom = if (isRegisterMode) 12.dp else 6.dp)
            )

            if (isRegisterMode) {
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("Confirm Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PsiRaAccent,
                        focusedLabelColor = PsiRaAccent
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "Forgot password?",
                        color = PsiRaAccentCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            val email = accountInput.trim()
                            if (email.isEmpty() || !email.contains("@")) {
                                isError = true
                                statusMessage = "Enter your registered email address above first."
                            } else {
                                scope.launch {
                                    try {
                                        FirebaseClient.sendPasswordResetEmail(email)
                                        isError = false
                                        statusMessage = "✅ Password reset link sent to $email"
                                    } catch (e: Exception) {
                                        isError = true
                                        statusMessage = e.message ?: "Failed to send reset email"
                                    }
                                }
                            }
                        }
                    )
                }
            }

            // ── Status / Error Box ──
            if (statusMessage != null) {
                Text(
                    text = statusMessage ?: "",
                    color = if (isError) PsiRaError else Color(0xFF44FF88),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 14.dp)
                )
            }

            // ── Primary Action Button ──
            Button(
                onClick = {
                    val rawAccount = accountInput.trim()
                    val pass = password.trim()
                    statusMessage = null
                    isError = false

                    if (rawAccount.isEmpty()) {
                        isError = true
                        statusMessage = "Account email or User ID is required."
                        return@Button
                    }
                    if (pass.length < 6) {
                        isError = true
                        statusMessage = "Password must be at least 6 characters."
                        return@Button
                    }
                    if (isRegisterMode) {
                        if (alias.trim().isEmpty()) {
                            isError = true
                            statusMessage = "Agent Call-Sign / Alias is required."
                            return@Button
                        }
                        if (pass != confirmPassword.trim()) {
                            isError = true
                            statusMessage = "Passwords do not match."
                            return@Button
                        }
                    }

                    isLoading = true
                    scope.launch {
                        try {
                            if (isRegisterMode) {
                                val regResult = FirebaseClient.signUp(rawAccount, pass)
                                val callSign = alias.trim()
                                FirebaseClient.updateDisplayName(callSign)

                                val pubKey = ECDHKeyManager.initializeKeys()
                                val newAgentId = (1000000..9999999).random().toString()
                                FirebaseClient.put("users/${regResult.localId}/agentId", "\"$newAgentId\"")
                                FirebaseClient.put("users/${regResult.localId}/name", "\"$callSign\"")
                                FirebaseClient.put("users/${regResult.localId}/email", "\"${regResult.email}\"")
                                FirebaseClient.put("users/${regResult.localId}/publicKey", "\"$pubKey\"")

                                saveSession(dataDir, regResult.localId, regResult.email, callSign, newAgentId, regResult.idToken, regResult.refreshToken)
                                onLoginSuccess(regResult.localId, callSign, newAgentId)
                            } else {
                                // SIGN IN MODE
                                // Handle if user entered email, agent ID, or username
                                val targetEmail = if (rawAccount.contains("@")) {
                                    rawAccount
                                } else {
                                    // Look up email by agent ID or name across users
                                    var resolvedEmail = ""
                                    try {
                                        val usersJson = FirebaseClient.get("users")
                                        if (usersJson.isNotBlank() && usersJson != "null") {
                                            val allUsers = Json.parseToJsonElement(usersJson).jsonObject
                                            for ((_, uElement) in allUsers) {
                                                val uObj = uElement.jsonObject
                                                val aid = uObj["agentId"]?.jsonPrimitive?.contentOrNull
                                                val uName = uObj["name"]?.jsonPrimitive?.contentOrNull
                                                val uEmail = uObj["email"]?.jsonPrimitive?.contentOrNull
                                                if (!uEmail.isNullOrBlank()) {
                                                    if (aid == rawAccount || uName.equals(rawAccount, ignoreCase = true)) {
                                                        resolvedEmail = uEmail
                                                        break
                                                    }
                                                }
                                            }
                                        }
                                    } catch (_: Exception) {}

                                    if (resolvedEmail.isNotEmpty()) {
                                        resolvedEmail
                                    } else {
                                        if (rawAccount == "26" || rawAccount.equals("anbuselvan", ignoreCase = true)) {
                                            "p05062006@gmail.com"
                                        } else {
                                            rawAccount
                                        }
                                    }
                                }

                                val authResult = FirebaseClient.signIn(targetEmail, pass)

                                // Fetch user node to preserve existing Agent ID and Name
                                val userJsonStr = try {
                                    FirebaseClient.get("users/${authResult.localId}")
                                } catch (_: Exception) { "{}" }

                                val userObj = try {
                                    Json.parseToJsonElement(userJsonStr).jsonObject
                                } catch (_: Exception) { null }

                                // 1. Preserve existing agentId
                                val existingAgentId = userObj?.get("agentId")?.jsonPrimitive?.contentOrNull
                                val realAgentId = if (!existingAgentId.isNullOrBlank() && existingAgentId != "null") {
                                    existingAgentId
                                } else {
                                    val genId = (1000000..9999999).random().toString()
                                    try { FirebaseClient.put("users/${authResult.localId}/agentId", "\"$genId\"") } catch (_: Exception) {}
                                    genId
                                }

                                // 2. Preserve existing Name
                                val existingName = userObj?.get("name")?.jsonPrimitive?.contentOrNull
                                val realName = if (!existingName.isNullOrBlank() && existingName != "null") {
                                    existingName
                                } else {
                                    authResult.displayName.ifBlank { rawAccount.substringBefore("@") }
                                }

                                // 3. Ensure ECDH keys
                                val pubKey = ECDHKeyManager.initializeKeys()
                                try {
                                    FirebaseClient.put("users/${authResult.localId}/publicKey", "\"$pubKey\"")
                                    FirebaseClient.put("users/${authResult.localId}/email", "\"${authResult.email}\"")
                                    FirebaseClient.put("users/${authResult.localId}/name", "\"$realName\"")
                                } catch (_: Exception) {}

                                saveSession(dataDir, authResult.localId, authResult.email, realName, realAgentId, authResult.idToken, authResult.refreshToken)
                                onLoginSuccess(authResult.localId, realName, realAgentId)
                            }
                        } catch (e: Exception) {
                            isError = true
                            val msg = when {
                                e.message?.contains("EMAIL_NOT_FOUND") == true || e.message?.contains("no user") == true ->
                                    "No account found with this email."
                                e.message?.contains("INVALID_PASSWORD") == true ->
                                    "Incorrect password."
                                e.message?.contains("INVALID_EMAIL") == true ->
                                    "Enter a valid email address (e.g. anbuselvan1613@gmail.com)."
                                e.message?.contains("EMAIL_EXISTS") == true ->
                                    "An account with this email already exists."
                                else -> e.message ?: "Authentication failed."
                            }
                            statusMessage = msg
                        } finally {
                            isLoading = false
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PsiRaAccent),
                enabled = !isLoading && accountInput.isNotBlank() && password.isNotBlank()
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                } else {
                    Text(
                        text = if (isRegisterMode) "CREATE ACCOUNT" else "SIGN IN",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Proximity Ghost Node (Offline Mesh)
            TextButton(
                onClick = onSkipOffline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "⚡ Enter Proximity Ghost Node (Offline Mode)",
                    color = PsiRaAccentCyan,
                    fontSize = 12.sp
                )
            }
        }
    }
}

fun saveSession(
    dataDir: File,
    uid: String,
    email: String,
    name: String,
    agentId: String,
    idToken: String,
    refreshToken: String
) {
    try {
        val sessionFile = File(dataDir, "session.json")
        val sessionJson = buildJsonObject {
            put("uid", uid)
            put("email", email)
            put("name", name)
            put("agentId", agentId)
            put("idToken", idToken)
            put("refreshToken", refreshToken)
        }
        sessionFile.writeText(sessionJson.toString())
    } catch (_: Exception) {}
}
