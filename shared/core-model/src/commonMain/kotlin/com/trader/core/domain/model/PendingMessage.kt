package com.trader.core.domain.model

/** A chat message that the server has not confirmed yet. */
data class PendingMessage(
    val tempId: String,
    val merchantId: String,
    val text: String,
    val senderName: String,
    val createdAt: Long = currentTimeMillis(),
    val isFailed: Boolean = false
)
