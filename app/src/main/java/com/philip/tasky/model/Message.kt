package com.philip.tasky.model

data class Message(
    val id: String = "",
    val senderId: String = "", // "ai" or user UID
    val senderName: String = "",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val messageType: String = "text", // "text", "image", "file", "voice"
    val fileUrl: String = "",
    val fileName: String = "",
    val fileSize: Long = 0L,
    val audioDurationSec: Int = 0,
    val fileText: String = ""
)
