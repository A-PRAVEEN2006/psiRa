package com.project1.psira.model

import kotlinx.serialization.Serializable

@Serializable
data class Note(
    var id: String? = null,
    val title: String? = null,
    val content: String? = null,
    val timestamp: Long = 0L,
    val paperStyle: String = "blank",
    val theme: String = "cream",
    val font: String = "sans",
    val pinned: Boolean = false
)
