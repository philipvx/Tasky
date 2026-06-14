package com.philip.tasky.model

data class Habit(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val creatorId: String = "",
    val frequency: String = "daily", // "daily", "weekly", or "custom"
    val startDate: Long = 0L,
    val endDate: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val completedDates: List<String> = emptyList(), // list of "yyyy-MM-dd" strings when checked off
    val active: Boolean = true
)
