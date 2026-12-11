package com.project1.psira.model

import kotlinx.serialization.Serializable

@Serializable
data class User(
    val uid: String? = null,
    val email: String? = null,
    val name: String? = null,
    val agentId: String? = null,
    val banned: Boolean = false,
    val online: Boolean = false,
    val publicKey: String? = null
)
