package com.trader.core.data.local.dao

import androidx.room.*
import com.trader.core.data.local.entity.StockMovementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StockMovementDao {
    @Query("SELECT * FROM stock_movements WHERE relatedTransactionId = :id")
    suspend fun forTransactionOnce(id: Long): List<StockMovementEntity>


    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(movement: StockMovementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(movements: List<StockMovementEntity>)

    @Query("SELECT * FROM stock_movements ORDER BY createdAt ASC")
    suspend fun getAllOnce(): List<StockMovementEntity>

    @Query("DELETE FROM stock_movements WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE stock_movements SET relatedTransactionId = :new WHERE relatedTransactionId = :old")
    suspend fun renumber(old: Long, new: Long)

    @Query("DELETE FROM stock_movements")
    suspend fun deleteAll()

    @Query("""
        SELECT * FROM stock_movements 
        WHERE productId = :productId AND unitId = :unitId 
        ORDER BY createdAt DESC
    """)
    fun getForProductUnit(productId: String, unitId: String): Flow<List<StockMovementEntity>>

    @Query("""
        SELECT * FROM stock_movements 
        WHERE relatedTransactionId = :transactionId
        ORDER BY createdAt DESC
    """)
    fun getForTransaction(transactionId: Long): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM stock_movements WHERE syncStatus IN ('PENDING', 'FAILED') ORDER BY createdAt ASC")
    suspend fun getPending(): List<StockMovementEntity>

    @Query("UPDATE stock_movements SET syncStatus = 'SYNCED' WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("SELECT COUNT(*) FROM stock_movements WHERE syncStatus != 'SYNCED'")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("SELECT * FROM stock_movements WHERE syncStatus != 'SYNCED' ORDER BY createdAt DESC")
    fun observeUnsynced(): Flow<List<StockMovementEntity>>

    @Query("UPDATE stock_movements SET syncStatus = 'FAILED' WHERE id = :id")
    suspend fun markFailed(id: String)
}
