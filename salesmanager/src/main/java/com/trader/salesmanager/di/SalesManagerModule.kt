package com.trader.salesmanager.di

import com.trader.core.data.local.db.build
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.remote.CloudinaryUploader
import com.trader.core.data.local.appDataStore
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.util.NetworkMonitor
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
import kotlinx.coroutines.Dispatchers
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** See [sellerDataModule]: the merchant is always read live; this fallback is for standalone construction in tests. */
private const val NO_PINNED_MERCHANT = ""

val salesManagerModule = module {
    includes(sellerDataModule)

    // ── Database ─────────────────────────────────────────────────
    single {
        AppDatabase.build(androidContext())
    }
    // ── Remote ───────────────────────────────────────────────────
    single {
        NetworkMonitor(androidContext())
    }
    single<com.trader.core.util.ConnectivityStatus> { get<NetworkMonitor>() }

    // ── Repositories ─────────────────────────────────────────────
    single<androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>> {
        androidContext().appDataStore
    }
    single { com.trader.core.data.local.db.MerchantDatabaseSelector(androidContext()) }
    single { com.trader.core.data.device.androidDeviceIdentity(androidContext()) }
    single<com.trader.core.domain.repository.MerchantDataGate> { get<com.trader.core.data.local.db.MerchantDatabaseSelector>() }
    single<com.trader.core.data.local.db.FreeDatabase> { get<com.trader.core.data.local.db.MerchantDatabaseSelector>() }
    single { com.trader.salesmanager.sales.outbox.SaleOutboxLifecycle(androidContext(), get(), get()) }

    // ── ViewModels ───────────────────────────────────────────────
    viewModel {
        ActivationViewModel(get(), get(), com.trader.core.data.repository.ConfirmedAccountImpl(get(), System::currentTimeMillis), get(), get())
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
        ReportsViewModel(get(), get(), get(), Dispatchers.Default)
    }
    viewModel { params ->
        DayTransactionsViewModel(get(), params.get())
    }
    viewModel {
        PaymentMethodsViewModel(get())
    }
    viewModel {
        BoxesViewModel(get(), get())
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
        StockReportsViewModel(get(), get(), Dispatchers.Default)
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
