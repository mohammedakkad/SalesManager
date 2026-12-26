package com.trader.salesmanager.desktop

import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.DESKTOP_DB_FILE
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.remote.DesktopFirebase
import com.trader.core.data.remote.DesktopFirebaseConfig
import com.trader.core.domain.free.FreeQuota
import com.trader.core.domain.free.FreeUsage
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.qa.shop.RandomShop
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.koin.dsl.module

/** See [RandomShop]. More of it: RANDOM_SHOP_STEPS and RANDOM_SHOP_SEEDS in the environment. */
class RandomShopTest {
    private val steps = System.getenv("RANDOM_SHOP_STEPS")?.toInt() ?: 1500
    private val seeds = System.getenv("RANDOM_SHOP_SEEDS")?.split(',')?.map { it.toInt() } ?: listOf(1, 2, 3, 4)

    @Test fun thousandsOfRandomStepsKeepTheBooksRight() = seeds.forEach { seed ->
        val root = createTempDirectory("random-shop").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val database = openDesktopDatabase(File(root, DESKTOP_DB_FILE))
        DesktopFirebase.start(DesktopFirebaseConfig("demo", "1:1:android:1", "fake", "http://127.0.0.1:1?ns=demo"), File(root, "firebase"))
        val graph = sellerGraph(
            database, createDesktopDataStore(File(root, "settings.preferences_pb"), scope), MerchantDataGate.SingleDatabase,
            object : ConnectivityStatus { override val isOnlineFlow = flowOf(false) }, module { single<FreeQuota> { NoLimit } },
        )
        try {
            runBlocking {
                graph.get<ActivationRepository>().registerFree()
                val shop = RandomShop(graph, FreeUse.MERCHANT, seed)
                val start = System.nanoTime()
                shop.run(steps)
                println("${shop.summary()} in ${(System.nanoTime() - start) / 1_000_000} ms")
            }
        } finally { graph.close(); scope.cancel(); database.close(); root.deleteRecursively() }
    }

    private object NoLimit : FreeQuota {
        override fun observe() = flowOf(FreeUsage())
        override suspend fun requireRoom() = Unit
    }
}
