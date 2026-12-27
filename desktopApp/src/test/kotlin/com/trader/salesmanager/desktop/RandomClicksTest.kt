package com.trader.salesmanager.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.DESKTOP_DB_FILE
import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.CashBoxEntity
import com.trader.core.data.remote.DesktopFirebase
import com.trader.core.data.remote.DesktopFirebaseConfig
import com.trader.core.domain.model.MerchantStatus
import com.trader.core.domain.model.StartupStatus
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.ChatRepository
import com.trader.core.domain.repository.DashboardAnalyticsRepository
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.desktop.screens.ScreenTest
import com.trader.salesmanager.qa.shop.RandomShop
import com.trader.salesmanager.ui.input.ComputerInput
import com.trader.salesmanager.ui.input.Shortcut
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.Collections
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.assertEquals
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

/**
 * A careless user: random clicks, texts, shortcuts and scans in the whole application, over a shop that is already full.
 * Nothing may stop the application, and whatever was pressed, the money and the stock have to add up afterwards.
 * More of it: RANDOM_CLICKS and RANDOM_CLICKS_SEED in the environment.
 */
@OptIn(ExperimentalTestApi::class)
class RandomClicksTest : ScreenTest() {
    private val clicks = System.getenv("RANDOM_CLICKS")?.toInt() ?: 250
    private val seed = System.getenv("RANDOM_CLICKS_SEED")?.toInt() ?: 1
    private val random = Random(seed)
    private val root = createTempDirectory("random-clicks").toFile()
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
    private val input = ComputerInput()
    private var graph: Koin? = null
    private var start by mutableStateOf(0)
    private var window by mutableStateOf(DpSize.Zero)
    private var page = ""
    private var sameFor = 0
    private val last = ArrayDeque<String>()
    private val pages = sortedMapOf<String, Int>()
    private val failures = Collections.synchronizedList(mutableListOf<Throwable>())
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    private val saved = Collections.synchronizedList(mutableListOf<File>())

    @get:Rule(order = -2) val files = object : ExternalResource() {
        override fun before() = Thread.setDefaultUncaughtExceptionHandler { _, error -> failures += error }
        override fun after() {
            Thread.setDefaultUncaughtExceptionHandler(before)
            graph?.close(); scope.cancel(); database.close(); root.deleteRecursively()
        }
    }

    /** Files go to the test's own folder; sometimes the person closes the dialog, sometimes they pick the wrong file. */
    private fun computer() = Computer(
        whereToSave = { _, name -> if (random.nextInt(4) == 0) null else File(root, "${saved.size}-$name").also { saved += it } },
        whatToOpen = { if (random.nextInt(4) == 0) null else saved.filter { it.exists() }.randomOrNull(random) ?: File(root, DESKTOP_DB_FILE) },
        showFolder = { }, print = { _, _ -> random.nextBoolean() }, browse = { }, openFile = { },
    )

    private val tabs = setOf("مدير المبيعات", "الرئيسية", "الزبائن", "الديون", "المخزن", "التقارير", "الإعدادات", "الدعم الفني")
    private val texts = listOf("", " ", "0", "1", "3.5", "25", "-5", "٣٫٥", "1e999", "NaN", ".", "1.2.3", "99999999999999999999", "0599123456", "أحمد", "شاي", "😀😀",
        "'; DROP TABLE transactions; --", "%_%", "\u202Eabc", "سطر\nسطر", "ا".repeat(3_000))

    @Test fun nothingThatIsPressedInAWindowStopsTheApplicationOrBreaksTheBooks() = clickThrough(1000.dp, 760.dp)
    @Test fun nothingThatIsPressedOnAPhoneStopsTheApplicationOrBreaksTheBooks() = clickThrough(360.dp, 740.dp)
    @Test fun nothingThatIsPressedOnAPhoneHeldSidewaysStopsTheApplicationOrBreaksTheBooks() = clickThrough(800.dp, 336.dp)

    private fun clickThrough(width: Dp, height: Dp) {
        DesktopFirebase.start(DesktopFirebaseConfig("demo", "1:1:android:1", "fake", "http://127.0.0.1:1?ns=demo"), File(root, "firebase"))
        val graph = sellerGraph(database, createDesktopDataStore(File(root, "settings.preferences_pb"), scope), MerchantDataGate.SingleDatabase,
            object : ConnectivityStatus { override val isOnlineFlow = flowOf(false) }, module {
                single<ActivationRepository> { account }
                single<ChatRepository> { chat }
                single { computer() }
                single { DesktopUpdates("1.0.0") { "[]" } }
            })
        this.graph = graph
        runBlocking {
            database.paymentMethodDao().getAllOnce().forEach { database.cashBoxDao().upsert(CashBoxEntity(it.id.toString(), it.id, it.name, merchantId = SHOP)) }
            RandomShop(graph, SHOP, seed).run(150)
        }
        window = DpSize(width, height)
        open { key(start) { Box(Modifier.requiredSize(window)) { SellerApp(graph, input) } } }
        try {
            repeat(clicks) { step ->
                act()
                passTime(random.nextLong(20, 600))
                failures.firstOrNull()?.let { throw it }
                val shown = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().map { it.name() }
                    .firstOrNull { it !in tabs } ?: "?"
                pages.merge(shown.filterNot { it.isDigit() }.take(20), 1, Int::plus)
                sameFor = if (shown == page) sameFor + 1 else 0
                page = shown
                // Closed and opened again: always after signing out, and when this user does not find the way out of a page.
                if (shown == "تفعيل التطبيق" || sameFor == 40) { start++; sameFor = 0; did("restart") }
                if (step % 50 == 49) checkBooks()
            }
            checkBooks()
        } catch (error: Throwable) {
            throw AssertionError("seed $seed, after:\n" + last.joinToString("\n"), error)
        }
        println("Random clicks, seed $seed, $width x $height: $clicks actions on ${pages.size} pages, ${saved.count { it.exists() }} files, started $start times again\n$pages")
    }

    private fun SemanticsNode.name() = (config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
        ?: children.firstNotNullOfOrNull { child -> child.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text } ?: "?").replace("\n", " ").take(40)

    /** Its middle can be touched: what is scrolled away is still in the tree. */
    private fun SemanticsNode.isInTheWindow() = size.width > 0 && size.height > 0 &&
        with(boundsInRoot) { !isEmpty && positionInRoot.x + size.width / 2f in left..right && positionInRoot.y + size.height / 2f in top..bottom }

    private fun did(what: String) { last += what; if (last.size > 25) last.removeFirst() }

    private fun act() {
        when (random.nextInt(100)) {
            in 0..64 -> on(hasClickAction(), "click") { it.performClick() }
            in 65..82 -> { val text = texts.random(random); on(hasSetTextAction(), "write '${text.take(20)}' in") { it.performTextReplacement(text) } }
            in 83..88 -> on(hasScrollAction(), "scroll") { node -> node.performTouchInput { if (random.nextBoolean()) swipeUp() else swipeDown() } }
            in 89..93 -> { val shortcut = Shortcut.entries.random(random); did("press $shortcut"); input.press(shortcut) }
            in 94..95 -> { did("scan"); input.scanned(listOf("6251234567890", "", "شاي", "0".repeat(500)).random(random)) }
            in 96..97 -> squeeze()
            else -> on(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss), "dismiss") { }
        }
    }

    /** A window has almost no size for a moment while a phone is turned or a window is pulled. */
    private fun squeeze() {
        val whole = window
        val small = DpSize(random.nextInt(0, 60).dp, random.nextInt(0, 60).dp)
        window = if (random.nextBoolean()) small else if (random.nextBoolean()) whole.copy(width = small.width) else whole.copy(height = small.height)
        did("window of $window")
        passTime(random.nextLong(20, 300))
        window = whole
        passTime(20)
    }

    private fun on(what: SemanticsMatcher, name: String, action: (androidx.compose.ui.test.SemanticsNodeInteraction) -> Unit) {
        val found = ui.onAllNodes(what)
        val nodes = found.fetchSemanticsNodes(atLeastOneRootRequired = false)
        val at = nodes.indices.filter { SemanticsProperties.Disabled !in nodes[it].config && nodes[it].isInTheWindow() }.randomOrNull(random) ?: return
        did("$name '${nodes[at].name()}'")
        // A list that finishes loading or a page that is still moving takes it away from under the finger.
        try { action(found[at]) } catch (missed: Throwable) {
            if ("Can't retrieve node" !in missed.message.orEmpty() && "outside the Compose root bounds" !in missed.message.orEmpty()) throw missed
        }
    }

    private fun checkBooks() = runBlocking {
        val sales = database.transactionDao().getAllOnce()
        val people = database.customerDao().getAllOnce().map { it.id }.toSet()
        val refunds = database.returnDao().getAllInvoicesOnce().groupBy { it.originalTransactionId }
        for (sale in sales) {
            check(sale.amount.isFinite() && sale.amount >= -0.004) { "$sale" }
            check(sale.customerId in people) { "Nobody has $sale" }
            val whole = sale.originalAmount ?: sale.amount
            check(abs(whole - refunds[sale.id].orEmpty().sumOf { it.totalRefund } - sale.amount) < 0.004) { "$sale and ${refunds[sale.id]}" }
        }
        database.productDao().getAllWithUnitsOnce().flatMap { it.units }.forEach { check(it.quantityInStock.isFinite() && it.quantityInStock >= -1e-6 && it.price.isFinite() && it.price >= 0) { "$it" } }
        database.stockMovementDao().getAllOnce().forEach { check(abs(it.quantityBefore + it.quantity - it.quantityAfter) < 1e-6) { "$it" } }
        val movements = database.cashBoxMovementDao().getAllOnce().groupBy { it.cashBoxId }
        database.cashBoxDao().getAllOnce().forEach { box ->
            check(box.currentBalance.isFinite()) { "$box" }
            movements[box.id]?.let { list -> check(list.any { abs(it.balanceAfter - box.currentBalance) < 0.004 }) { "No movement ends at $box" } }
        }
        assertEquals(sales.filter { !it.isPaid }.sumOf { it.amount }, graph!!.get<DashboardAnalyticsRepository>().observeTotalOutstandingDebt().first(), 0.004)
    }

    private companion object { const val SHOP = "M1" }
}
