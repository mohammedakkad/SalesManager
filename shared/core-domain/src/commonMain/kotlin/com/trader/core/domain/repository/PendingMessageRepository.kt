package com.trader.core.domain.repository

import com.trader.core.domain.model.PendingMessage
import kotlinx.coroutines.flow.Flow

/** Unconfirmed chat messages, kept until they are sent or dismissed. */
interface PendingMessageRepository {
    fun observe(merchantId: String): Flow<List<PendingMessage>>
    suspend fun add(message: PendingMessage)
    suspend fun setFailed(tempId: String, failed: Boolean)
    suspend fun delete(tempId: String)
}
