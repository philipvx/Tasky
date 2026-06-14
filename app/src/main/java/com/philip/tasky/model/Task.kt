package com.philip.tasky.model

data class Task(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val type: String = "individual", // "individual", "class", or "group"
    val eventType: String = "", // "ABSEN", "TUGAS", "PROJECT", "LAINNYA"
    val creatorId: String = "",
    val creatorName: String = "",
    val deadline: Long = 0L, // deadline timestamp in ms
    val createdAt: Long = System.currentTimeMillis(),
    val completedBy: List<String> = emptyList(), // list of user uids who completed this task
    val classCode: String = "",
    val groupId: String = "",
    val groupName: String = ""
)
