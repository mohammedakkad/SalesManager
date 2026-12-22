package com.trader.core.data.remote

import com.trader.core.domain.model.SubscriptionStatus
import kotlinx.coroutines.flow.Flow

/** Activation codes, subscription requests and device sessions on the backend. */
interface ActivationRemote {
    suspend fun validateCode(code: String): Boolean
    suspend fun validateCodeDetailed(code: String): ValidationResult
    suspend fun getCodeStatus(code: String): String?
    fun observeSubscriptionRequestStatus(merchantCode: String): Flow<SubscriptionStatus>
    fun observeCurrentSession(merchantCode: String, sessionId: String): Flow<Boolean>
    suspend fun revokeSession(merchantCode: String, sessionId: String)
}
