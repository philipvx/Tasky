package com.philip.tasky.model

data class ClassModel(
    val code: String = "",
    val name: String = "",
    val creatorId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
