package com.trader.salesmanager.di

import com.trader.core.data.local.db.build
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.manager.EmployeeSessionManager
import com.trader.core.data.remote.ChatService
import com.trader.core.data.remote.CloudinaryUploader
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.data.local.appDataStore
import com.trader.core.data.repository.ActivationRepositoryImpl
import com.trader.core.data.repository.CashBoxRepositoryImpl
import com.trader.core.data.repository.ChatRepositoryImpl
import com.trader.core.data.repository.CustomerRepositoryImpl
import com.trader.core.data.repository.DashboardAnalyticsRepositoryImpl
import com.trader.core.data.repository.EmployeeRepositoryImpl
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
import com.trader.core.data.local.entity.toEntity
import com.trader.core.data.repository.TransactionRepositoryImpl
import com.trader.core.domain.repository.ActivationRepository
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
import com.trader.core.util.NetworkMonitor
import com.trader.core.sync.SyncCoordinator
import com.trader.core.sync.SyncStatusObserver
import com.trader.salesmanager.ui.activation.ActivationViewModel
import com.trader.salesmanager.ui.home.SyncStatusViewModel
import com.trader.salesmanager.ui.boxes.BoxesViewModel
import com.trader.salesmanager.ui.activation.MerchantWatcherViewModel
import com.trader.salesmanager.ui.chat.ChatViewModel
import com.trader.salesmanager.ui.customers.addedit.AddEditCustomerViewModel
import com.trader.salesmanager.ui.customers.details.CustomerDetailsViewModel
import com.trader.salesmanager.ui.customers.list.CustomersViewModel
import com.trader.salesmanager.ui.debts.DebtsViewModel
import com.trader.salesmanager.ui.employees.EmployeeManagementViewModel
import com.trader.salesmanager.ui.home.HomeViewModel
import com.trader.salesmanager.ui.inventory.addedit.AddEditProductViewModel
import com.trader.salesmanager.ui.inventory.detail.ProductDetailViewModel
import com.trader.salesmanager.ui.inventory.invoice.InvoiceItemsViewModel
import com.trader.salesmanager.ui.inventory.list.InventoryListViewModel
import com.trader.salesmanager.ui.inventory.reports.StockReportsViewModel
import com.trader.salesmanager.ui.inventory.session.InventorySessionViewModel
import com.trader.salesmanager.ui.payments.PaymentMethodsViewModel
import com.trader.salesmanager.ui.reports.DayTransactionsViewModel
import com.trader.salesmanager.ui.reports.ReportsViewModel
import com.trader.salesmanager.ui.returns.ReturnViewModel
import com.trader.salesmanager.ui.settings.backup.BackupManager
import com.trader.salesmanager.ui.settings.backup.BackupViewModel
import com.trader.salesmanager.ui.settings.sessions.SessionsViewModel
import com.trader.salesmanager.ui.transactions.addedit.AddEditTransactionViewModel
import com.trader.salesmanager.ui.transactions.details.TransactionDetailsViewModel
import com.trader.salesmanager.ui.transactions.list.TransactionsViewModel
import com.trader.salesmanager.update.AppUpdateViewModel
import com.trader.salesmanager.util.export.ExportViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Fallback merchant for repositories that also receive a live source in this module
 * (ActivationRepository / outbox journal / currentMerchant). Their production paths always read
 * the live source; the fallback exists only for standalone construction in tests.
 */
private const val NO_PINNED_MERCHANT = ""

val salesManagerModule = module {
    // ── Database ─────────────────────────────────────────────────
    single {
        AppDatabase.build(androidContext())
    }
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
    single {
        NetworkMonitor(androidContext())
    }
    single<com.trader.core.util.ConnectivityStatus> { get<NetworkMonitor>() }

    // ── Repositories ─────────────────────────────────────────────
    single<androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>> {
        androidContext().appDataStore
    }
    single {
        com.trader.core.data.repository.RemoteWriteJournal(get())
    }
    single<com.trader.core.domain.repository.MerchantDataGate> {
        com.trader.core.data.local.db.MerchantDatabaseSelector(androidContext())
    }
    single<ActivationRepository> {
        ActivationRepositoryImpl(
            androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), outboxDatabase = get(),
            dataGate = get()
        )
    }

    // ── Active merchant ───────────────────────────────────────────
    // Always read the merchant that is active *now*: merchant A can be deactivated and
    // merchant B activated in the same process. Never capture the code once in DI.
    single<com.trader.core.domain.repository.MerchantContext> {
        com.trader.core.data.repository.ActivationMerchantContext(get())
    }

    single { val activation = get<ActivationRepository>()
        com.trader.salesmanager.sales.SaleCommands(get(), authorizedMerchant = { activation.getMerchantCode() }) }
    single<com.trader.core.domain.repository.SaleActions> { get<com.trader.salesmanager.sales.SaleCommands>() }
    single<com.trader.salesmanager.sales.outbox.OutboxTransport> { com.trader.salesmanager.sales.outbox.FirebaseOutboxTransport() }
    single { val activation = get<ActivationRepository>()
        com.trader.salesmanager.sales.outbox.OutboxDispatcher(get(), get(), activation.observeMerchantCode(), { activation.getMerchantCode() }) }
    single { com.trader.salesmanager.sales.outbox.SaleOutboxLifecycle(androidContext(), get(), get()) }

    single<CustomerRepository> {
        CustomerRepositoryImpl(get(), get(), get(), get(), journal = get())
    }
    single<TransactionRepository> {
        TransactionRepositoryImpl(get(), get(), get(), get(), get(), get(), get(), get(), get(), outboxDatabase = get())
    }
    single<PaymentMethodRepository> {
        PaymentMethodRepositoryImpl(get(), get(), get(), get(), get(), journal = get())
    }
    single<CashBoxRepository> {
        CashBoxRepositoryImpl(get(), get(), get(), get(), get(), get())
    }
    single<ChatRepository> {
        ChatRepositoryImpl(get())
    }
    single<MerchantStatusRepository> {
        MerchantStatusRepositoryImpl()
    }
    single<ProductRepository> {
        ProductRepositoryImpl(get(), get(), get(), get(), get<NetworkMonitor>(), useOutboxFence = true)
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
            activation = get()
        )
    }
    single<InvoiceItemRepository> {
        InvoiceItemRepositoryImpl(
            get(),
            get(),
            get(),
            NO_PINNED_MERCHANT,
            outboxDatabase = get(),
            activation = get()
        )
    }
    single<InventoryRepository> {
        InventoryRepositoryImpl(
            get(),
            get(),
            get(),
            get(),
            get()
        )
    }
    single<ReturnRepository> {
        val commands = get<com.trader.salesmanager.sales.SaleCommands>()
        ReturnRepositoryImpl(get(), get(), get(), get(), NO_PINNED_MERCHANT, get(), get(),
            outboxJournal = commands::journalReturn)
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
        SyncCoordinator(
            networkMonitor = get(),
            stockRepository = get(),
            invoiceItemRepository = get(),
            cashBoxRepository = get(),
            transactionRepository = get(),
            returnRepository = get()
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

    // ── ViewModels ───────────────────────────────────────────────
    viewModel {
        ActivationViewModel(get(), get())
    }
    viewModel {
        ExportViewModel()
    }
    viewModel {
        MerchantWatcherViewModel(get())
    }
    viewModel {
        HomeViewModel(get(), get(), get(), get())
    }
    viewModel {
        SyncStatusViewModel(get(), get())
    }
    viewModel {
        CustomersViewModel(get())
    }
    viewModel {
        AddEditCustomerViewModel(get())
    }
    viewModel { params ->
        CustomerDetailsViewModel(get(), get(), params.get())
    }
    viewModel {
        TransactionsViewModel(get(), get(), get())
    }
    viewModel { params ->
        TransactionDetailsViewModel(params.get(), get(), get(), get(), get(), get(), get(), get())
    }
    viewModel {
        AddEditTransactionViewModel(
            get(),
            get(),
            get(),
            get(),
            get(),
            get<ActivationRepository>(),
            get(), get()
        )
    }
    viewModel {
        ReportsViewModel(get(), get(), get())
    }
    viewModel { params ->
        DayTransactionsViewModel(get(), params.get())
    }
    viewModel {
        PaymentMethodsViewModel(get())
    }
    viewModel {
        BoxesViewModel(get(), get(), androidContext())
    }
    single {
        BackupManager(
            context = androidContext(),
            database = get(),
            merchantId = NO_PINNED_MERCHANT,
            afterRestore = { com.trader.salesmanager.sales.outbox.SaleOutboxWork.enqueue(androidContext(), true) },
            currentMerchant = { get<ActivationRepository>().getMerchantCode() }
        )
    }
    viewModel {
        BackupViewModel(get(), androidContext())
    }
    viewModel {
        DebtsViewModel(get(), get())
    }
    viewModel {
        ChatViewModel(get(), get(), get())
    }
    viewModel {
        AppUpdateViewModel(get())
    }
    viewModel {
        SessionsViewModel(
            sessions = get(),
            merchant = get()
        )
    }
    viewModel {
        EmployeeManagementViewModel(repository = get())
    }
    viewModel {
        InventoryListViewModel(get(), get())
    }
    viewModel {
        AddEditProductViewModel(get())
    }
    viewModel { params ->
        ProductDetailViewModel(get(), get(), params.get())
    }
    viewModel {
        InventorySessionViewModel(
            get(),
            get(),
            get()
        )
    }
    viewModel {
        InvoiceItemsViewModel(get())
    }
    viewModel {
        StockReportsViewModel(get(), get())
    }
    viewModel { params ->
        ReturnViewModel(
            get(),
            get(),
            get(),
            get(),
            params.get()
        )
    }

    single { CloudinaryUploader(get()) }
    single {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
}
