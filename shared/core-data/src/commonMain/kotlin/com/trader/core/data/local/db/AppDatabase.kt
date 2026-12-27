package com.trader.core.data.local.db

import androidx.room.*
import com.trader.core.data.local.dao.*
import com.trader.core.data.local.entity.*
import com.trader.core.domain.model.PaymentType

@Database(
    entities = [
        SaleOutboxEntity::class,
        SaleOperationEntity::class,
        CustomerEntity::class,
        TransactionEntity::class,
        PaymentMethodEntity::class,
        PendingMessageEntity::class,
        ProductEntity::class,
        ProductUnitEntity::class,
        StockMovementEntity::class,
        InvoiceItemEntity::class,
        InventorySessionEntity::class,
        InventorySessionItemEntity::class,
        ReturnInvoiceEntity::class,
        ReturnItemEntity::class,
        SessionEntity::class,
        EmployeeEntity::class,
        CashBoxEntity::class,
        CashBoxMovementEntity::class,
        LowStockAlertStateEntity::class
    ],
    version = 25,
    exportSchema = true
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun saleOutboxDao(): SaleOutboxDao
    abstract fun saleOperationDao(): SaleOperationDao
    abstract fun customerDao(): CustomerDao
    abstract fun transactionDao(): TransactionDao
    abstract fun paymentMethodDao(): PaymentMethodDao
    abstract fun pendingMessageDao(): PendingMessageDao
    abstract fun productDao(): ProductDao
    abstract fun stockMovementDao(): StockMovementDao
    abstract fun invoiceItemDao(): InvoiceItemDao
    abstract fun inventoryDao(): InventoryDao
    abstract fun returnDao(): ReturnDao
    abstract fun sessionDao(): SessionDao
    abstract fun employeeDao(): EmployeeDao
    abstract fun cashBoxDao(): CashBoxDao
    abstract fun cashBoxMovementDao(): CashBoxMovementDao
    abstract fun lowStockAlertDao(): LowStockAlertDao

    companion object {
        const val DB_NAME = "sales_manager.db"
    }
}

// Room's compiler generates the actual object for every target.
@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

/** Rows every database has. The guest customer is also re-inserted on every open for existing users. */
internal const val INSERT_GUEST_CUSTOMER =
    "INSERT OR IGNORE INTO customers (id, name, phone, createdAt, syncStatus) " +
        "VALUES (-1, 'زبون زائر', '', 0, 'SYNCED')"

internal val INSERT_DEFAULT_PAYMENT_METHODS = listOf(
    "INSERT INTO payment_methods (name, type) VALUES ('كاش', '${PaymentType.CASH.name}')",
    "INSERT INTO payment_methods (name, type) VALUES ('بنك', '${PaymentType.BANK.name}')",
    "INSERT INTO payment_methods (name, type) VALUES ('محفظة', '${PaymentType.WALLET.name}')",
)
