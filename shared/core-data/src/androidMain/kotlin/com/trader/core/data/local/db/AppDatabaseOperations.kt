package com.trader.core.data.local.db

import androidx.room.withTransaction
import com.trader.core.data.local.entity.*

suspend fun AppDatabase.upsertProductWithUnits(
    product: ProductEntity,
    units: List<ProductUnitEntity>
) {
    withTransaction {
        productDao().insertProduct(product) // المنتج ثانياً
        productDao().insertUnits(units) // الوحدات أولاً

    }
}

suspend fun AppDatabase.upsertProductWithUnitsAndClean(
    product: ProductEntity,
    units: List<ProductUnitEntity>
) {
    withTransaction {
        productDao().insertProduct(product)
        productDao().insertUnits(units)
        productDao().deleteRemovedUnits(product.id, units.map {
            it.id
        })
    }
}

suspend fun AppDatabase.recordCashBoxBalanceChange(
    boxId: String,
    delta: Double,
    absoluteBalance: Double?,
    updatedAt: Long,
    movement: CashBoxMovementEntity,
    markAsInitial: Boolean = false
) {
    withTransaction {
        require(delta.isFinite() && absoluteBalance?.isFinite() != false && movement.amountDelta.isFinite()) {
            "Cash change must be finite"
        }
        when {
            markAsInitial && absoluteBalance != null ->
                cashBoxDao().setInitialBalanceFields(boxId, absoluteBalance, updatedAt, updatedAt)
            absoluteBalance != null ->
                cashBoxDao().updateBalance(boxId, absoluteBalance, updatedAt)
            delta != 0.0 ->
                cashBoxDao().applyDelta(boxId, delta, updatedAt)
        }
        val box = cashBoxDao().getById(boxId) ?: return@withTransaction
        // Validate after SQL arithmetic, within the same transaction, so overflow
        // rolls back the balance and every enclosing transfer/ledger mutation.
        require(box.currentBalance.isFinite()) { "Cash balance overflow" }
        cashBoxMovementDao().insert(
            movement.copy(balanceAfter = box.currentBalance)
        )
    }
}
