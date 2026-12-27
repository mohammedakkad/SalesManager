package com.trader.salesmanager.qa

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.local.db.build
import com.trader.core.domain.free.FreeQuota
import com.trader.core.domain.free.FreeUsage
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.di.sellerDataModule
import com.trader.salesmanager.qa.shop.RandomShop
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** The random shop of the desktop on a device, with Android's own SQLite. See [RandomShop] and docs/kmp/random-shop.md. */
@RunWith(AndroidJUnit4::class)
class RandomShopDeviceTest {
    @Test fun aThousandRandomStepsKeepTheBooksRightOnTheDevice() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assumeTrue("Not in the minified build", context.packageName.endsWith(".debug"))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = File(context.cacheDir, "random-shop.preferences_pb").apply { delete() }
        context.deleteDatabase(DATABASE)
        val database = AppDatabase.build(context, DATABASE)
        val graph = koinApplication { modules(sellerDataModule, module {
            single { database }
            single<DataStore<Preferences>> { PreferenceDataStoreFactory.create(scope = scope) { settings } }
            single<MerchantDataGate> { MerchantDataGate.SingleDatabase }
            single<ConnectivityStatus> { object : ConnectivityStatus { override val isOnlineFlow = flowOf(false) } }
            single<FreeQuota> { NoLimit }
        }) }.koin
        try {
            runBlocking {
                graph.get<ActivationRepository>().registerFree()
                val shop = RandomShop(graph, FreeUse.MERCHANT, seed = 21)
                shop.run(1_000)
                android.util.Log.i("SellerQaShop", shop.summary())
            }
        } finally { graph.close(); scope.cancel(); database.close(); context.deleteDatabase(DATABASE); settings.delete() }
    }

    private object NoLimit : FreeQuota {
        override fun observe() = flowOf(FreeUsage())
        override suspend fun requireRoom() = Unit
    }

    private companion object { const val DATABASE = "random-shop.db" }
}
