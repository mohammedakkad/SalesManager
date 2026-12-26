package com.trader.core.domain.repository

import com.trader.core.domain.model.Session
import kotlinx.coroutines.flow.Flow

/** The devices signed in to the merchant's account. */
interface SessionRepository {
    fun observeSessions(): Flow<List<Session>>

    /** Ends a session on the server, then removes it here; if the server fails, nothing is removed. */
    suspend fun revoke(merchantCode: String, sessionId: String)
}
