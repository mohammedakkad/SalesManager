package com.trader.salesmanager.di

import kotlinx.coroutines.flow.map
import com.trader.core.domain.model.SyncStatus
import com.trader.salesmanager.sales.outbox.Corrections
import com.trader.salesmanager.sales.SaleNumbers
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.manager.EmployeeSessionManager
import com.trader.core.data.remote.ChatService
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.FreeUserService
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.data.repository.ActivationRepositoryImpl
import com.trader.core.data.repository.CashBoxRepositoryImpl
import com.trader.core.data.repository.ChatRepositoryImpl
import com.trader.core.data.repository.CustomerRepositoryImpl
import com.trader.core.data.repository.DashboardAnalyticsRepositoryImpl
import com.trader.core.data.repository.EmployeeRepositoryImpl
import com.trader.core.data.repository.FreeDataMoveImpl
import com.trader.core.data.repository.FreeRegistrationImpl
import com.trader.core.data.repository.InventoryRepositoryImpl
import com.trader.core.data.repository.InvoiceItemRepositoryImpl
import com.trader.core.data.repository.LowStockAlertRepositoryImpl
import com.trader.core.data.repository.LowStockSettingsRepositoryImpl
import com.trader.core.data.repository.MerchantStatusRepositoryImpl
import com.trader.core.data.repository.PaymentMethodRepositoryImpl
import com.trader.core.data.repository.ProductRepositoryImpl
import com.trader.core.data.repository.ReportsRepositoryImpl
import com.trader.core.data.repository.ReturnRepositoryImpl
import com.trader.core.data.repository.StockRepositoryImpl
import com.trader.core.data.repository.TransactionRepositoryImpl
import com.trader.core.domain.free.DeviceIdentity
import com.trader.core.domain.free.FreeDataMove
import com.trader.core.domain.free.FreeQuota
import com.trader.core.domain.free.FreeRegistration
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.repository.ActivationRepository
import com.trader.salesmanager.sales.EarlierFreeUse
import com.trader.salesmanager.sales.FreeQuotaImpl
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.ChatRepository
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.DashboardAnalyticsRepository
import com.trader.core.domain.repository.EmployeeRepository
import com.trader.core.domain.repository.InventoryRepository
import com.trader.core.domain.repository.InvoiceItemRepository
import com.trader.core.domain.repository.LowStockAlertRepository
import com.trader.core.domain.repository.LowStockSettingsRepository
import com.trader.core.domain.repository.MerchantStatusRepository
import com.trader.core.domain.repository.PaymentMethodRepository
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.ReportsRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.StockRepository
import com.trader.core.domain.repository.TransactionRepository
import com.trader.core.domain.usecase.GetDashboardAnalyticsUseCase
import com.trader.core.sync.SyncCoordinator
import com.trader.core.sync.SendingOrder
import com.trader.core.sync.SyncStatusObserver
import org.koin.core.module.Module
import org.koin.dsl.module

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.util.ConnectivityStatus

/**
 * Fallback merchant for repositories that also receive a live source in this module
 * (ActivationRepository / outbox journal / currentMerchant). Their production paths always read
 * the live source; the fallback exists only for standalone construction in tests.
 */
private const val NO_PINNED_MERCHANT = ""

/** The network can be there and the server not, and nobody tells the application when that is over. */
private const val LONGEST_PAUSE_MILLIS = 60_000L

/** For a row that no other device of the shop knows yet. Beyond what any of them counts to, and exact in every JSON reader. */
private fun distantId() = kotlin.random.Random.nextLong(1L shl 31, 1L shl 53)

/**
 * The seller's data layer, the same on every platform. The platform module provides the AppDatabase, the settings
 * DataStore, the ConnectivityStatus, the MerchantDataGate, the DeviceIdentity and, where there is free use, the FreeDatabase.
 */
val sellerDataModule: Module get() = module { // a new one for each graph: a module keeps the objects it made
    single {
        get<AppDatabase>().customerDao()
    }
    single {
        get<AppDatabase>().transactionDao()
    }
    single {
        get<AppDatabase>().paymentMethodDao()
    }
    single {
        get<AppDatabase>().pendingMessageDao()
    }
    single {
        get<AppDatabase>().productDao()
    }
    single {
        get<AppDatabase>().stockMovementDao()
    }
    single {
        get<AppDatabase>().invoiceItemDao()
    }
    single {
        get<AppDatabase>().inventoryDao()
    }
    single {
        get<AppDatabase>().returnDao()
    }
    single {
        get<AppDatabase>().sessionDao()
    }
    single {
        get<AppDatabase>().employeeDao()
    }
    single {
        get<AppDatabase>().cashBoxDao()
    }
    single {
        get<AppDatabase>().cashBoxMovementDao()
    }
    single {
        get<AppDatabase>().lowStockAlertDao()
    }

    // ── Remote ───────────────────────────────────────────────────
    single {
        FirebaseSyncService()
    }
    single {
        ChatService()
    }
    single {
        ProductFirestoreService()
    }
    // ── Repositories ─────────────────────────────────────────────
    single {
        com.trader.core.data.repository.RemoteWriteJournal(get())
    }
    single { SendingOrder() }
    single { Corrections(get(), get<DataStore<Preferences>>()) }
    single { SaleNumbers(get(), get<DataStore<Preferences>>()) }
    single { com.trader.salesmanager.sales.outbox.Installation(get<DataStore<Preferences>>()) }
    single<ActivationRepository> {
        ActivationRepositoryImpl(
            get<DataStore<Preferences>>(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), outboxDatabase = get(),
            dataGate = get()
        )
    }

    single<FreeDataMove> { FreeDataMoveImpl(get(), getOrNull(), get(), get(), get()) }

    // ── Active merchant ───────────────────────────────────────────
    // Always read the merchant that is active *now*: merchant A can be deactivated and
    // merchant B activated in the same process. Never capture the code once in DI.
    single<com.trader.core.domain.repository.MerchantContext> {
        com.trader.core.data.repository.ActivationMerchantContext(get())
    }

    single { EarlierFreeUse(get()) }
    single<FreeQuota> { FreeQuotaImpl(get<AppDatabase>().saleOutboxDao(), get<EarlierFreeUse>().days) }
    single { FreeUserService() }
    single<FreeRegistration> { FreeRegistrationImpl(get(), get<AppDatabase>().saleOutboxDao(), get(), { get<DeviceIdentity>() }, get()) }
    single { val activation = get<ActivationRepository>(); val quota = get<FreeQuota>()
        com.trader.salesmanager.sales.SaleCommands(get(), authorizedMerchant = { activation.getMerchantCode() },
            allowNewSale = { merchant -> if (FreeUse.isFree(merchant)) quota.requireRoom() }, numbers = get(), corrections = get()) }
    single<com.trader.core.domain.repository.SaleActions> { get<com.trader.salesmanager.sales.SaleCommands>() }
    single<com.trader.salesmanager.sales.outbox.OutboxTransport> { com.trader.salesmanager.sales.outbox.FirebaseOutboxTransport(device = get<com.trader.salesmanager.sales.outbox.Installation>()::id) }
    single { val activation = get<ActivationRepository>()
        com.trader.salesmanager.sales.outbox.OutboxDispatcher(get(), get(), activation.observeMerchantCode(), { activation.getMerchantCode() }, order = get(),
            numbers = get(), corrections = get(), longestPauseMillis = LONGEST_PAUSE_MILLIS) }
    single<CustomerRepository> {
        val sales = inject<TransactionRepository>()
        CustomerRepositoryImpl(get(), get(), get(), get(), journal = get(), sendMovedSales = { sales.value.syncPendingTransactions() },
            newId = ::distantId)
    }
    single<TransactionRepository> {
        TransactionRepositoryImpl(get(), get(), get(), get(), get(), get(), get(), get(), get(), outboxDatabase = get(), numbers = get(),
            takenBack = get<SendingOrder>().takenBack)
    }
    single<PaymentMethodRepository> {
        PaymentMethodRepositoryImpl(get(), get(), get(), get(), get(), journal = get(), newId = ::distantId)
    }
    single<CashBoxRepository> {
        CashBoxRepositoryImpl(get(), get(), get(), get(), get(), get(), order = get(), corrections = get())
    }
    single<ChatRepository> {
        ChatRepositoryImpl(get())
    }
    single<MerchantStatusRepository> {
        MerchantStatusRepositoryImpl()
    }
    single<ProductRepository> {
        ProductRepositoryImpl(get(), get(), get(), get(), get<ConnectivityStatus>(), useOutboxFence = true, order = get(), corrections = get())
    }
    single<LowStockAlertRepository> {
        LowStockAlertRepositoryImpl(get(), get(), get())
    }
    single<LowStockSettingsRepository> {
        LowStockSettingsRepositoryImpl(get())
    }
    single<StockRepository> {
        StockRepositoryImpl(
            get(),
            get(),
            get(),
            NO_PINNED_MERCHANT,
            outboxDatabase = get(),
            activation = get(),
            order = get(),
            corrections = get()
        )
    }
    single<InvoiceItemRepository> {
        InvoiceItemRepositoryImpl(
            get(),
            get(),
            get(),
            NO_PINNED_MERCHANT,
            outboxDatabase = get(),
            activation = get(),
            takenBack = get<SendingOrder>().takenBack
        )
    }
    single<InventoryRepository> {
        InventoryRepositoryImpl(
            get(),
            get(),
            get(),
            get(),
            get(),
            corrections = get<Corrections>()
        )
    }
    single<ReturnRepository> {
        val commands = get<com.trader.salesmanager.sales.SaleCommands>()
        ReturnRepositoryImpl(get(), get(), get(), get(), NO_PINNED_MERCHANT, get(), get(),
            outboxJournal = commands::journalReturn, takenBack = get<SendingOrder>().takenBack)
    }
    single<com.trader.core.domain.repository.SessionRepository> {
        com.trader.core.data.repository.SessionRepositoryImpl(get())
    }
    single<com.trader.core.domain.repository.PendingMessageRepository> {
        com.trader.core.data.repository.PendingMessageRepositoryImpl(get())
    }
    single<ReportsRepository> {
        ReportsRepositoryImpl(get(), get(), get())
    }
    single<DashboardAnalyticsRepository> {
        DashboardAnalyticsRepositoryImpl(get(), get())
    }
    single {
        GetDashboardAnalyticsUseCase(get())
    }
    single<EmployeeRepository> {
        EmployeeRepositoryImpl(
            get(),
            get(),
            get(),
            get()
        )
    }
    single {
        EmployeeSessionManager(get())
    }

    single {
        val dispatcher = get<com.trader.salesmanager.sales.outbox.OutboxDispatcher>()
        val activation = get<ActivationRepository>()
        SyncCoordinator(
            networkMonitor = get(),
            stockRepository = get(),
            invoiceItemRepository = get(),
            cashBoxRepository = get(),
            transactionRepository = get(),
            returnRepository = get(),
            queued = get<AppDatabase>().saleOutboxDao().observeOutstanding(),
            sendQueued = { dispatcher.hurry(activation.getMerchantCode()) },
            waiting = get<SyncStatusObserver>().unsyncedItems.map { items -> items.any { it.syncStatus != SyncStatus.CONFLICT } }
        )
    }

    single {
        SyncStatusObserver(
            transactionDao = get(),
            cashBoxDao = get(),
            cashBoxMovementDao = get(),
            stockMovementDao = get(),
            invoiceItemDao = get(),
            outboxDao = get<AppDatabase>().saleOutboxDao()
        )
    }
    single<com.trader.core.sync.SyncStatusSource> { get<SyncStatusObserver>() }
    single<com.trader.core.sync.PendingSync> { get<SyncCoordinator>() }
}
