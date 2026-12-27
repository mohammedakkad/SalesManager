package com.trader.salesmanager.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.DESKTOP_DB_FILE
import com.trader.core.data.local.db.inTransaction
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.CashBoxEntity
import com.trader.core.data.local.entity.CashBoxMovementEntity
import com.trader.core.data.local.entity.CustomerEntity
import com.trader.core.data.local.entity.InvoiceItemEntity
import com.trader.core.data.local.entity.ProductEntity
import com.trader.core.data.local.entity.ProductUnitEntity
import com.trader.core.data.local.entity.StockMovementEntity
import com.trader.core.data.local.entity.TransactionEntity
import com.trader.core.data.remote.DesktopFirebase
import com.trader.core.data.remote.DesktopFirebaseConfig
import com.trader.core.domain.model.InvoiceItem
import com.trader.core.domain.model.MerchantStatus
import com.trader.core.domain.model.StartupStatus
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.ChatRepository
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.domain.repository.ProductRepository
import com.trader.core.domain.repository.TransactionRepository
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.desktop.screens.ScreenTest
import com.trader.salesmanager.sales.SaleCommands
import com.trader.salesmanager.ui.settings.backup.BackupArchive
import com.trader.salesmanager.ui.settings.backup.BackupLedger
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.time.measureTimedValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.koin.core.Koin
import org.koin.dsl.module

/** Years of a busy shop: 20,000 sales, 2,000 products and 3,000 customers. No page and no sale may keep the person waiting. */
@OptIn(ExperimentalTestApi::class)
class LargeShopTest : ScreenTest() {
    private val root = createTempDirectory("large-shop").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val database = openDesktopDatabase(File(root, DESKTOP_DB_FILE))
    private val account = mockk<ActivationRepository>(relaxed = true) {
        coEvery { verifyStatusOnStartup() } returns StartupStatus.ACTIVE
        coEvery { getMerchantCode() } returns SHOP
        coEvery { isActivated() } returns true
        every { observeMerchantCode() } returns flowOf(SHOP)
        every { observeMerchantStatus() } returns MutableStateFlow(MerchantStatus.ACTIVE)
    }
    private val chat = mockk<ChatRepository>(relaxed = true) {
        every { getUnreadCount(any(), any()) } returns flowOf(0)
        every { getMessages(any()) } returns flowOf(emptyList())
    }
    private var graph: Koin? = null
    private val times = linkedMapOf<String, Long>()

    @get:Rule(order = -2) val files = object : ExternalResource() {
        override fun after() { graph?.close(); scope.cancel(); database.close(); root.deleteRecursively() }
    }

    private suspend fun fill() = database.inTransaction {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        database.customerDao().insertAll((1L..CUSTOMERS).map { CustomerEntity(it, "زبون رقم $it", "0599%06d".format(it)) })
        database.productDao().insertProducts((1..PRODUCTS).map { ProductEntity("p$it", "625%07d".format(it), "صنف رقم $it", "قسم ${it % 20}", null, SHOP, now, now, "SYNCED") })
        database.productDao().insertUnits((1..PRODUCTS).map { ProductUnitEntity("u$it", "p$it", "PIECE", "حبة", 5.0, 3.0, 1_000.0, null, 5.0, true, createdAt = now, updatedAt = now, syncStatus = "SYNCED") })
        val methods = database.paymentMethodDao().getAllOnce()
        database.cashBoxDao().upsertAll(methods.map { CashBoxEntity("b${it.id}", it.id, it.name, 0.0, 0.0, null, SHOP) })
        val method = methods.first()
        for (part in (1L..SALES).chunked(2_000)) {
            database.transactionDao().insertAll(part.map {
                val paid = it % 4 != 0L
                TransactionEntity(it, it % CUSTOMERS + 1, 20.0, paid, method.id.takeIf { paid }, date = now - (SALES - it) * 1000 * day / SALES, paidAt = now.takeIf { paid },
                    paymentType = if (paid) "CASH" else "DEBT", hasItems = true)
            })
            database.invoiceItemDao().insertAll(part.flatMap { sale -> (0..1).map { line ->
                val product = (sale * 7 + line * 13) % PRODUCTS + 1
                InvoiceItemEntity("i$sale-$line", sale, "p$product", "صنف رقم $product", "u$product", "حبة", 2.0, 5.0, 10.0, SHOP, "SYNCED")
            } })
            database.stockMovementDao().insertAll(part.map {
                StockMovementEntity("m$it", "p${it % PRODUCTS + 1}", "صنف", "u${it % PRODUCTS + 1}", "حبة", "SALE", -2.0, 1002.0, 1000.0, it, "", SHOP, now - (SALES - it) * 1000 * day / SALES, "SYNCED")
            })
            database.cashBoxMovementDao().insertAll(part.filter { it % 4 != 0L }.map {
                CashBoxMovementEntity("c$it", "b${method.id}", method.name, "SALE", 20.0, 20.0 * it, "", it, now, SHOP, "SYNCED")
            })
        }
    }

    private fun <T> timed(what: String, body: suspend () -> T): T = runBlocking {
        val (value, time) = measureTimedValue { body() }
        times[what] = time.inWholeMilliseconds
        value
    }

    private fun open(what: String, shows: String, body: () -> Unit) {
        val start = System.nanoTime()
        body()
        ui.waitUntil(60_000) { passTime(400); ui.onAllNodesWithText(shows, substring = true).fetchSemanticsNodes().isNotEmpty() }
        times[what] = (System.nanoTime() - start) / 1_000_000
    }

    private fun tab(name: String) { ui.onNode(hasText(name) and hasClickAction()).performClick() }

    @Test fun yearsOfSalesDoNotMakeAnyoneWait() {
        DesktopFirebase.start(DesktopFirebaseConfig("demo", "1:1:android:1", "fake", "http://127.0.0.1:1?ns=demo"), File(root, "firebase"))
        val graph = sellerGraph(database, createDesktopDataStore(File(root, "settings.preferences_pb"), scope), MerchantDataGate.SingleDatabase,
            object : ConnectivityStatus { override val isOnlineFlow = flowOf(false) }, module {
                single<ActivationRepository> { account }
                single<ChatRepository> { chat }
                single { DesktopUpdates("1.0.0") { "[]" } }
            })
        this.graph = graph
        timed("fill") { fill() }
        val sales = graph.get<SaleCommands>()
        val repository = graph.get<TransactionRepository>()
        fun line(product: Int) = InvoiceItem(id = java.util.UUID.randomUUID().toString(), productId = "p$product", productName = "صنف رقم $product", unitId = "u$product", unitLabel = "حبة", quantity = 1.0, pricePerUnit = 5.0, totalPrice = 5.0, merchantId = SHOP)
        val id = timed("first sale") { sales.create("first", SHOP, Transaction(customerId = 5, amount = 5.0, isPaid = false), listOf(line(5))) }
        timed("50 sales") { repeat(50) { sales.create("n$it", SHOP, Transaction(customerId = 5, amount = 5.0, isPaid = false), listOf(line(it + 1))) } }
        val made = timed("one sale") { repository.getTransactionById(id)!! }
        timed("change") { sales.edit("e", SHOP, made, made.copy(amount = 10.0), listOf(line(5), line(6))) }
        timed("remove") { sales.delete("d", SHOP, repository.getTransactionById(id)!!) }
        timed("all sales") { assertEquals(SALES.toInt() + 50, repository.getAllTransactions().first().size) }
        timed("all products") { graph.get<ProductRepository>().getAllProducts().first().size }
        val ledger = BackupLedger(database, "", { SHOP })
        val payload = timed("backup collect") { ledger.collect() }
        val sealed = timed("backup seal") { BackupArchive.seal(payload, "1".toCharArray()) }
        val read = timed("backup open") { BackupArchive.open(sealed, "1".toCharArray()) }
        timed("backup restore") { ledger.restore(read) }
        times["backup KB"] = sealed.size / 1024L

        open { SellerApp(graph) }
        open("home", "زبون رقم") { }
        open("customers", "زبون رقم") { tab("الزبائن") }
        open("stock", "صنف رقم") { tab("المخزن") }
        open("debts", "زبون رقم") { tab("الديون") }
        open("reports", "زبون رقم") { tab("التقارير") }
        open("home again", "زبون رقم") { tab("الرئيسية") }
        open("sales", "زبون رقم") { ui.onNodeWithText("عرض الكل").performClick() }
        tab("الرئيسية")
        open("new sale", "حفظ العملية") { ui.onNodeWithContentDescription("عملية جديدة").performClick() }
        println("A shop with $SALES sales, in ms: $times")
        // About ten times what a small computer needs: this finds a page that reads the database again for every sale.
        val slow = times.filter { (what, time) -> time > (LIMITS[what] ?: 12_000) }
        assertEquals(emptyMap(), slow, "Too slow, in ms")
    }

    private companion object { const val SHOP = "M1"; const val SALES = 20_000L; const val PRODUCTS = 2_000; const val CUSTOMERS = 3_000L
        /** What happens for every sale has to stay unnoticed. */
        val LIMITS = mapOf("one sale" to 500L, "change" to 500L, "remove" to 500L, "all sales" to 1_500L, "all products" to 1_500L, "backup restore" to 60_000L)
    }
}
