package com.philip.tasky.model

data class User(
    val uid: String = "",
    val name: String = "",
    val nim: String = "",
    val role: String = "user", // "admin" or "user"
    val profilePicUrl: String = "",
    val privateAiPrompt: String = "You are a helpful college study assistant.",
    val classCode: String = "",
    val privateAiContextResetAt: Long = 0L
)
