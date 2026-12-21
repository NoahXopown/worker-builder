package com.app.bypass.pro.models

data class ChatModel(
    val name: String,
    val lastMessage: String,
    val time: String,
    val unreadCount: Int = 0,
    val avatarType: Int = 0 // 0: Default, 1: Photo
)
