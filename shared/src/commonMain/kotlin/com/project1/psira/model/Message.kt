package com.project1.psira.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val MessageJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

@Serializable
data class Message(
    var id: String? = null,
    val sender: String? = null,
    val content: String? = null,
    val isBurnable: Boolean = false,
    val type: String = "text", // text, voice, image, doc, steg
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = "sent", // sent, delivered, read
    val replyToId: String? = null,
    val replyToSender: String? = null,
    val replyToText: String? = null
)
