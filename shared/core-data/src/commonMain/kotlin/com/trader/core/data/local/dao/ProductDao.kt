package com.trader.core.data.local.dao

import com.trader.core.domain.model.currentTimeMillis
import androidx.room.*
import com.trader.core.data.local.entity.ProductEntity
import com.trader.core.data.local.entity.ProductUnitEntity
import kotlinx.coroutines.flow.Flow

data class ProductWithUnitsRelation(
    @Embedded val product: ProductEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "productId"
    )
    val units: List<ProductUnitEntity>
)

data class InventoryValueProjection(
    val costValue: Double,
    val saleValue: Double
)

@Dao
interface ProductDao {
    // ── Products ─────────────────────────────────────────────────

    @Transaction
    @Query("SELECT * FROM products ORDER BY name ASC")
    suspend fun getAllWithUnitsOnce(): List<ProductWithUnitsRelation>

    @Transaction
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun getAllWithUnits(): Flow<List<ProductWithUnitsRelation>>



    @Transaction
    @Query("SELECT * FROM products WHERE name LIKE '%' || :query || '%' ORDER BY name ASC")
    fun searchWithUnits(query: String): Flow<List<ProductWithUnitsRelation>>

    @Transaction
    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun getByBarcode(barcode: String): ProductWithUnitsRelation?

    @Transaction
    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProductWithUnitsRelation?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(products: List<ProductEntity>)

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProduct(id: String)

    @Query("SELECT COUNT(*) FROM products WHERE syncStatus = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM products WHERE syncStatus = 'PENDING'")
    suspend fun getPendingProducts(): List<ProductEntity>

    @Query("UPDATE products SET syncStatus = 'SYNCED' WHERE id = :id")
    suspend fun markProductSynced(id: String)

    @Query("UPDATE products SET syncStatus = 'PENDING' WHERE id = :id")
    suspend fun markProductPending(id: String)

    /** The server has [snapshot] now. A row that was changed while it was sent still waits. */
    @Transaction
    suspend fun finishProductUpload(snapshot: ProductEntity) {
        if (getById(snapshot.id)?.product == snapshot) markProductSynced(snapshot.id)
    }

    @Query(
        """
        SELECT
            COALESCE(SUM(quantityInStock * costPrice), 0.0) AS costValue,
            COALESCE(SUM(quantityInStock * price), 0.0) AS saleValue
        FROM product_units
        WHERE quantityInStock > 0
        """
    )
    fun observeInventoryValue(): Flow<InventoryValueProjection>

    @Transaction
    suspend fun upsertProductWithUnits(
        product: ProductEntity,
        units: List<ProductUnitEntity>
    ) {
        insertProduct(product) // ✅ المنتج أولاً
        insertUnits(units) // ✅ الوحدات ثانياً
    }

    // ── Units ─────────────────────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUnit(unit: ProductUnitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUnits(units: List<ProductUnitEntity>) // قائمة

    // للحذف الحقيقي فقط عند تعديل الوحدات (أضاف أو حذف وحدة)
    @Query("DELETE FROM product_units WHERE productId = :productId AND id NOT IN (:keepIds)")
    suspend fun deleteRemovedUnits(productId: String, keepIds: List<String>)

    @Update
    suspend fun updateUnit(unit: ProductUnitEntity)

    @Query("DELETE FROM product_units WHERE id = :id")
    suspend fun deleteUnit(id: String)

    @Query("SELECT * FROM product_units WHERE productId = :productId")
    suspend fun getUnitsForProduct(productId: String): List<ProductUnitEntity>

    @Query("SELECT * FROM product_units WHERE syncStatus = 'PENDING'")
    suspend fun getPendingUnits(): List<ProductUnitEntity>

    @Query("UPDATE product_units SET syncStatus = 'SYNCED' WHERE id = :id")
    suspend fun markUnitSynced(id: String)

    @Query("SELECT * FROM product_units WHERE id = :id")
    suspend fun getUnit(id: String): ProductUnitEntity?

    /** See [finishProductUpload]. */
    @Transaction
    suspend fun finishUnitUpload(snapshot: ProductUnitEntity) {
        if (getUnit(snapshot.id) == snapshot) markUnitSynced(snapshot.id)
    }


    // ── Stock updates ─────────────────────────────────────────────

    @Query("UPDATE product_units SET quantityInStock = :qty, updatedAt = :now, syncStatus = 'PENDING' WHERE id = :unitId")
    suspend fun updateQuantity(unitId: String, qty: Double, now: Long = currentTimeMillis())

    /** As the server has it, with what is still queued here. The row was not changed on this device, so its time stays. */
    @Query("UPDATE product_units SET quantityInStock = :quantity, syncStatus = :status WHERE id = :unitId")
    suspend fun receiveQuantity(unitId: String, quantity: Double, status: String)

    /** Every sent change of its stock raises the product on the server by one: this one was made here, there is nothing to fetch. */
    @Query("UPDATE products SET updatedAt = updatedAt + 1 WHERE id = :productId AND syncStatus = 'SYNCED'")
    suspend fun countOwnChange(productId: String)

    @Query("SELECT quantityInStock FROM product_units WHERE id = :unitId")
    suspend fun getQuantity(unitId: String): Double?

    /** يُستخدم في StockRepositoryImpl لتمرير productId لـ updateRemoteQuantity */
    @Query("SELECT productId FROM product_units WHERE id = :unitId")
    suspend fun getProductIdForUnit(unitId: String): String?

    @Query("DELETE FROM products") suspend fun deleteAllProducts()
}