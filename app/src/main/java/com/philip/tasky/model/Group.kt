package com.philip.tasky.model

data class Group(
    val id: String = "",
    val name: String = "",
    val password: String = "", // Joining password
    val creatorId: String = "",
    val members: List<String> = emptyList(), // list of user UIDs
    val aiSystemPrompt: String = "You are a helpful college group study assistant.",
    val createdAt: Long = System.currentTimeMillis(),
    val aiContextResetAt: Long = 0L,
    val aiEnabled: Boolean = true
)
