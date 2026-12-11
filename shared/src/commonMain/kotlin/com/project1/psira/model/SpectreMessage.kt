package com.project1.psira.model

/**
 * Message model for offline mesh / LAN proximity chat.
 * Replaces Android's BluetoothMessage with a platform-agnostic name.
 */
data class SpectreMessage(
    val sender: String,
    val message: String,
    val isMe: Boolean
)
