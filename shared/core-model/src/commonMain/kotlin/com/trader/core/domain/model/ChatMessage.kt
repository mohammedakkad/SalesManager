package com.trader.core.domain.model

data class ChatMessage(
    val id: String = "",
    val text: String = "",
    val senderId: String = "",
    val senderName: String = "",
    /** Times are epoch milliseconds. */
    val timestamp: Long? = null,
    val isRead: Boolean = false,
    val readAt: Long? = null,           // ✅ وقت القراءة
    val editedAt: Long? = null,
    val deletedAt: Long? = null
) {
    val status: MessageStatus
        get() = if (isRead) MessageStatus.READ else MessageStatus.SENT

    val isDeleted: Boolean get() = deletedAt != null
    val isEdited:  Boolean get() = editedAt  != null
}

const val SENDER_ADMIN = "admin"
