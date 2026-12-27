package com.trader.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.trader.core.data.local.entity.CashBoxMovementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CashBoxMovementDao {
    @Query("SELECT * FROM cash_box_movements WHERE relatedTransactionId = :id")
    suspend fun forTransactionOnce(id: Long): List<CashBoxMovementEntity>

    @Query("SELECT * FROM cash_box_movements ORDER BY createdAt DESC")
    fun getAll(): Flow<List<CashBoxMovementEntity>>

    @Query("SELECT * FROM cash_box_movements ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<CashBoxMovementEntity>

    @Query("SELECT * FROM cash_box_movements WHERE cashBoxId = :cashBoxId ORDER BY createdAt DESC")
    fun getByCashBoxId(cashBoxId: String): Flow<List<CashBoxMovementEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(movement: CashBoxMovementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(movements: List<CashBoxMovementEntity>)

    @Query("SELECT * FROM cash_box_movements WHERE id = :id")
    suspend fun getById(id: String): CashBoxMovementEntity?

    @Query("SELECT * FROM cash_box_movements WHERE syncStatus IN ('PENDING', 'FAILED')")
    suspend fun getPending(): List<CashBoxMovementEntity>

    @Query("UPDATE cash_box_movements SET syncStatus = 'SYNCED' WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("DELETE FROM cash_box_movements WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE cash_box_movements SET relatedTransactionId = :new WHERE relatedTransactionId = :old")
    suspend fun renumber(old: Long, new: Long)

    @Query("DELETE FROM cash_box_movements WHERE cashBoxId = :cashBoxId")
    suspend fun deleteByCashBoxId(cashBoxId: String)

    @Query("DELETE FROM cash_box_movements")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM cash_box_movements WHERE syncStatus != 'SYNCED'")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("SELECT * FROM cash_box_movements WHERE syncStatus != 'SYNCED' ORDER BY createdAt DESC")
    fun observeUnsynced(): Flow<List<CashBoxMovementEntity>>

    @Query("UPDATE cash_box_movements SET syncStatus = 'FAILED' WHERE id = :id")
    suspend fun markFailed(id: String)
}
