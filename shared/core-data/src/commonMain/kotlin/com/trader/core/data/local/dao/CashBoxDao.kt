package com.trader.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.trader.core.data.local.entity.CashBoxEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CashBoxDao {
    @Query("SELECT * FROM cash_boxes ORDER BY paymentMethodName ASC")
    fun getAll(): Flow<List<CashBoxEntity>>

    @Query("SELECT * FROM cash_boxes")
    suspend fun getAllOnce(): List<CashBoxEntity>

    @Query("SELECT * FROM cash_boxes WHERE id = :id")
    suspend fun getById(id: String): CashBoxEntity?

    @Query("SELECT * FROM cash_boxes WHERE paymentMethodId = :paymentMethodId")
    suspend fun getByPaymentMethodId(paymentMethodId: Long): CashBoxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(box: CashBoxEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(boxes: List<CashBoxEntity>)

    @Query("UPDATE cash_boxes SET currentBalance = :newBalance, updatedAt = :updatedAt, syncStatus = 'PENDING' WHERE id = :id")
    suspend fun updateBalance(id: String, newBalance: Double, updatedAt: Long)

    @Query(
        """
        UPDATE cash_boxes
        SET currentBalance = :balance, initialBalance = :balance, initialBalanceSetAt = :setAt,
            updatedAt = :updatedAt, syncStatus = 'PENDING'
        WHERE id = :id
        """
    )
    suspend fun setInitialBalanceFields(id: String, balance: Double, setAt: Long, updatedAt: Long)

    @Query("UPDATE cash_boxes SET currentBalance = currentBalance + :delta, updatedAt = :updatedAt, syncStatus = 'PENDING' WHERE id = :id")
    suspend fun applyDelta(id: String, delta: Double, updatedAt: Long)

    @Query("SELECT * FROM cash_boxes WHERE syncStatus IN ('PENDING', 'FAILED')")
    suspend fun getPending(): List<CashBoxEntity>

    @Query("UPDATE cash_boxes SET syncStatus = 'SYNCED' WHERE id = :id")
    suspend fun markSynced(id: String)

    /** The server has [snapshot] now. A box that was changed while it was sent still waits. */
    @Transaction
    suspend fun finishUpload(snapshot: CashBoxEntity) {
        if (getById(snapshot.id) == snapshot) markSynced(snapshot.id)
    }

    /** Boxes that were made for the payment methods before anyone signed in, and hold nothing yet. */
    @Query("UPDATE cash_boxes SET merchantId = :merchant WHERE merchantId = '' AND currentBalance = 0 AND initialBalanceSetAt IS NULL")
    suspend fun claimUnused(merchant: String)

    @Query("DELETE FROM cash_boxes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM cash_boxes")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM cash_boxes WHERE syncStatus != 'SYNCED'")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("SELECT * FROM cash_boxes WHERE syncStatus != 'SYNCED'")
    fun observeUnsynced(): Flow<List<CashBoxEntity>>

    @Query("UPDATE cash_boxes SET syncStatus = 'FAILED' WHERE id = :id")
    suspend fun markFailed(id: String)
}
