package com.trader.core.data.repository

import com.trader.core.data.local.dao.PendingMessageDao
import com.trader.core.data.local.entity.PendingMessageEntity
import com.trader.core.domain.model.PendingMessage
import com.trader.core.domain.repository.PendingMessageRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PendingMessageRepositoryImpl(private val dao: PendingMessageDao) : PendingMessageRepository {
    override fun observe(merchantId: String): Flow<List<PendingMessage>> = dao.getAll(merchantId).map { rows ->
        rows.map { PendingMessage(it.tempId, it.merchantId, it.text, it.senderName, it.createdAt, it.isFailed) }
    }

    override suspend fun add(message: PendingMessage) = dao.insert(
        with(message) { PendingMessageEntity(tempId, merchantId, text, senderName, createdAt, isFailed) }
    )

    override suspend fun setFailed(tempId: String, failed: Boolean) = dao.setFailed(tempId, failed)
    override suspend fun delete(tempId: String) = dao.delete(tempId)
}
