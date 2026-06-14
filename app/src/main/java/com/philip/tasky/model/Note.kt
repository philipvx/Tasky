package com.philip.tasky.model

data class Note(
    val id: String = "",
    val content: String = "",
    val creatorId: String = "",
    val creatorName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val fileUrl: String = "",
    val fileName: String = "",
    val fileText: String = ""
)
