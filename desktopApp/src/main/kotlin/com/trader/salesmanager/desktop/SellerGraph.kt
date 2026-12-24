package com.trader.salesmanager.desktop

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.di.sellerDataModule
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** The shared data layer on the desktop's database, settings and network. Firebase must have been started. */
fun sellerGraph(
    database: AppDatabase,
    store: DataStore<Preferences>,
    gate: MerchantDataGate,
    connectivity: ConnectivityStatus = DesktopConnectivity(),
    /** Replaces parts of the graph in tests. */
    overrides: Module = module { }
): Koin = koinApplication {
    modules(sellerDataModule, module {
        single { database }
        single { store }
        single { gate }
        single { connectivity }
        single { DesktopUpdates() }
    }, overrides)
}.koin
