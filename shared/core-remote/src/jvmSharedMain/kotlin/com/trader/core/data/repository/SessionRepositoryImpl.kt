package com.trader.core.data.repository

import com.google.firebase.database.FirebaseDatabase
import com.trader.core.data.local.dao.SessionDao
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.Session
import com.trader.core.domain.repository.SessionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SessionRepositoryImpl(private val sessionDao: SessionDao) : SessionRepository {
    override fun observeSessions(): Flow<List<Session>> =
        sessionDao.getAllSessions().map { sessions -> sessions.map { it.toDomain() } }

    override suspend fun revoke(merchantCode: String, sessionId: String) {
        if (!FreeUse.isFree(merchantCode)) {
            FirebaseDatabase.getInstance().getReference("merchants").child(merchantCode).child("sessions")
                .child(sessionId).removeValue().await()
        }
        sessionDao.deleteSessionById(sessionId)
    }
}
