package com.trader.core.data.local.dao

import androidx.room.*
import com.trader.core.data.local.entity.SaleOutboxEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SaleOutboxDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(event: SaleOutboxEntity): Long
    @Query("SELECT * FROM sale_outbox WHERE eventId = :eventId")
    suspend fun get(eventId: String): SaleOutboxEntity?
    @Query("SELECT * FROM sale_outbox ORDER BY sequence")
    suspend fun all(): List<SaleOutboxEntity>
    @Query("SELECT * FROM sale_outbox WHERE merchantId = :merchant AND state != 'ACKNOWLEDGED' ORDER BY sequence LIMIT 1")
    suspend fun firstUnacknowledged(merchant: String): SaleOutboxEntity?
    @Query("SELECT COALESCE(MAX(aggregateRevision), 0) FROM sale_outbox WHERE merchantId = :merchant AND aggregateId = :aggregateId")
    suspend fun revision(merchant: String, aggregateId: Long): Long
    /** The latest event whose payload contains [text], among the last 100: a long queue must not slow down each sale. */
    @Query("""SELECT payload FROM sale_outbox WHERE sequence > (SELECT MAX(sequence) FROM sale_outbox) - 100
        AND merchantId = :merchant AND instr(payload, :text) > 0 ORDER BY sequence DESC LIMIT 1""")
    suspend fun latestPayloadWith(merchant: String, text: String): String?
    @Query("SELECT EXISTS(SELECT 1 FROM sale_outbox WHERE merchantId = :merchant)")
    suspend fun hasHistoryFor(merchant: String): Boolean
    @Query("SELECT EXISTS(SELECT 1 FROM sale_outbox WHERE aggregateId = :aggregateId)")
    suspend fun manages(aggregateId: Long): Boolean
    @Query("SELECT EXISTS(SELECT 1 FROM sale_outbox WHERE state != 'ACKNOWLEDGED')")
    suspend fun hasOutstanding(): Boolean
    @Query("SELECT EXISTS(SELECT 1 FROM sale_outbox WHERE merchantId = :merchant AND state != 'ACKNOWLEDGED')")
    suspend fun hasOutstandingFor(merchant: String): Boolean
    /** Latest receipts only; paging bounds payload memory while reconciling a drained queue. */
    @Query("""SELECT event.* FROM sale_outbox AS event
        WHERE event.merchantId = :merchant AND event.state = 'ACKNOWLEDGED' AND event.sequence > :after
        AND NOT EXISTS (SELECT 1 FROM sale_outbox AS newer WHERE newer.merchantId = event.merchantId
            AND newer.aggregateId = event.aggregateId AND newer.aggregateRevision > event.aggregateRevision)
        ORDER BY event.sequence LIMIT :limit""")
    suspend fun latestAcknowledgedPage(merchant: String, after: Long, limit: Int): List<SaleOutboxEntity>
    @Query("SELECT COALESCE(MAX(sequence), 0) FROM sale_outbox")
    suspend fun latestSequence(): Long
    @Query("SELECT COALESCE(MAX(sequence), 0) FROM sale_outbox")
    fun observeLatestSequence(): Flow<Long>
    @Query("SELECT * FROM sale_outbox WHERE state != 'ACKNOWLEDGED' ORDER BY sequence")
    fun observeUnacknowledged(): Flow<List<SaleOutboxEntity>>
    @Query("SELECT COUNT(*) FROM sale_outbox WHERE state != 'ACKNOWLEDGED'")
    fun observeOutstanding(): Flow<Int>
    @Query("UPDATE sale_outbox SET state = 'PROCESSING', retryCount = retryCount + 1, leaseOwner = :owner, leaseExpiresAt = :expires, updatedAt = :now WHERE eventId = :eventId")
    suspend fun setClaim(eventId: String, owner: String, expires: Long, now: Long)

    /** Merchant FIFO also serializes sale effects on shared stock units and cash boxes. Conflicts block the queue. */
    @Transaction
    suspend fun claim(merchant: String, owner: String, now: Long, leaseMillis: Long): SaleOutboxEntity? {
        require(owner.isNotBlank() && leaseMillis in 1..3600000)
        val event = firstUnacknowledged(merchant) ?: return null
        if (event.state == "CONFLICTING" || event.nextAttemptAt > now) return null
        if (event.state == "PROCESSING" && (event.leaseExpiresAt ?: Long.MAX_VALUE) > now) return null
        setClaim(event.eventId, owner, now + leaseMillis, now)
        return get(event.eventId)
    }
    @Query("""UPDATE sale_outbox SET state = 'ACKNOWLEDGED', acknowledgedAt = :now, remoteReceipt = :receipt,
        leaseOwner = NULL, leaseExpiresAt = NULL, lastError = NULL, updatedAt = :now
        WHERE eventId = :eventId AND aggregateRevision = :revision AND leaseOwner = :owner
        AND state = 'PROCESSING' AND leaseExpiresAt > :now""")
    suspend fun acknowledge(eventId: String, revision: Long, owner: String, now: Long, receipt: String): Int
    @Query("""UPDATE sale_outbox SET state = :state, nextAttemptAt = :next, lastError = :error,
        leaseOwner = NULL, leaseExpiresAt = NULL, updatedAt = :now
        WHERE eventId = :eventId AND aggregateRevision = :revision AND leaseOwner = :owner AND state = 'PROCESSING'""")
    suspend fun finishAttempt(eventId: String, revision: Long, owner: String, state: String, next: Long, now: Long, error: String): Int
    /** Sales written since [since], including those that were deleted afterwards. */
    @Query("SELECT COUNT(*) FROM sale_outbox WHERE merchantId = :merchant AND eventType = 'CREATE' AND createdAt >= :since")
    suspend fun createdSince(merchant: String, since: Long): Int
    /** The time of every sale that [createdSince] counts. */
    @Query("SELECT createdAt FROM sale_outbox WHERE merchantId = :merchant AND eventType = 'CREATE' AND createdAt >= :since")
    suspend fun creationTimes(merchant: String, since: Long): List<Long>
    @Query("DELETE FROM sale_outbox")
    suspend fun deleteAll()
}
