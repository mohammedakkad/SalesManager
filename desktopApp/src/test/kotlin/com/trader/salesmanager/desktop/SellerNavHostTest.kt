package com.trader.salesmanager.desktop

import com.trader.salesmanager.ui.components.LocalShortWindow
import com.trader.salesmanager.ui.components.LocalWideLayout
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertCountEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.flow.MutableStateFlow
import com.trader.core.util.format.AppNumberFormat
import com.trader.core.domain.free.FreeUsage
import com.trader.core.domain.free.FreeQuota
import com.trader.core.domain.free.FreePeriod
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.trader.core.domain.repository.WelcomeSettings
import kotlin.test.assertTrue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.trader.salesmanager.ui.activation.MerchantEvent
import com.trader.salesmanager.ui.activation.FreeStart
import com.trader.salesmanager.ui.activation.StartupState
import com.trader.salesmanager.ui.inventory.list.StockFilter
import com.trader.salesmanager.ui.navigation.PendingNavigation
import com.trader.salesmanager.ui.navigation.SellerNavHost
import com.trader.salesmanager.ui.navigation.SellerScreens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun digits(number: Int) = AppNumberFormat.number(number, "%d")

/** The shared graph on desktop, with screens that only record what the graph gives them. */
class SellerNavHostTest {
    @get:Rule val ui = createComposeRule()

    // A window delivers clicks on the main thread, the test rule on the test's own: let both count as the main thread.
    @OptIn(ExperimentalCoroutinesApi::class) @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @OptIn(ExperimentalCoroutinesApi::class) @After fun cleanup() = Dispatchers.resetMain()

    private val screens = RecordingScreens()
    private val events = MutableSharedFlow<MerchantEvent>(extraBufferCapacity = 1)
    private var startup by mutableStateOf<StartupState>(StartupState.Proceed)
    private var pending by mutableStateOf<String?>(null)
    private var deactivated = 0
    private var freeStart by mutableStateOf(FreeStart.READY)

    private var welcome: WelcomeSettings? = null
    private var introPlayedBySystem = false
    private var width by mutableStateOf(500.dp)
    private var height by mutableStateOf(700.dp)
    private val written = MutableStateFlow(FreeUsage(day = 0, week = 0, month = 0))
    private val quota = object : FreeQuota {
        override fun observe() = written
        override suspend fun requireRoom() = error("asked where a sale is written")
    }

    private fun open() {
        ui.setContent {
            Box(Modifier.requiredSize(width, height)) {
                SellerNavHost(screens, startup, events, {}, { deactivated++ }, pending, { pending = null }, welcome, introPlayedBySystem,
                    quota, { if (freeStart == FreeStart.READY) startup = StartupState.ProceedFree }, freeStart)
            }
        }
        ui.waitForIdle()
    }

    @Test fun theBottomBarOpensATabAndUpReturnsHome() {
        open()
        assertEquals("home", screens.current)
        ui.onNodeWithText("الديون").performClick().assertIsSelected()
        assertEquals("debts", screens.current)
        ui.runOnIdle { screens.up() }
        ui.waitForIdle()
        assertEquals("home", screens.current)
    }

    @Test fun aPendingDestinationWaitsForTheAccountCheck() {
        startup = StartupState.Checking
        pending = PendingNavigation.LOW_STOCK
        open()
        assertEquals("", screens.current)
        assertEquals(PendingNavigation.LOW_STOCK, pending)
        startup = StartupState.Proceed
        ui.waitForIdle()
        assertEquals("inventory:${StockFilter.ATTENTION}", screens.current)
        assertNull(pending)
    }

    @Test fun argumentsAndTheInvoiceDraftSurviveTheRoundTrip() {
        val name = "زبون + 50% / س?&#"
        open()
        ui.runOnIdle { screens.customer(42) }
        ui.waitForIdle()
        assertEquals("customer:42", screens.current)
        ui.runOnIdle { screens.sale() }
        ui.waitForIdle()
        assertEquals("sale:null:42", screens.current)
        ui.runOnIdle { screens.invoice(name, "before") }
        ui.waitForIdle()
        assertEquals("invoice:$name:before", screens.current)
        ui.runOnIdle { screens.confirm("after") }
        ui.waitForIdle()
        assertEquals("sale:null:42", screens.current)
        assertEquals(listOf("after"), screens.applied)
    }

    @Test fun aCustomerIsAddedAndChangedOverThePageItWasOpenedFrom() {
        open()
        ui.onNodeWithText("الزبائن").performClick()
        ui.runOnIdle { screens.addCustomer() }
        ui.onNodeWithText("form:null").assertExists()
        assertEquals("customers", screens.current)
        ui.onNodeWithText("الزبائن").assertIsSelected() // the page and its bottom bar stay where they are
        ui.runOnIdle { screens.closeForm() }
        ui.onNodeWithText("form:null").assertDoesNotExist()
        ui.runOnIdle { screens.addCustomer() }
        ui.waitForIdle()
        assertEquals(listOf(true, false), screens.forms.map { it.cleared }) // the second form starts empty
        ui.runOnIdle { screens.closeForm(); screens.customer(42) }
        ui.waitForIdle()
        ui.runOnIdle { screens.editCustomer() }
        ui.onNodeWithText("form:42").assertExists()
        ui.runOnIdle { screens.closeForm() }
        ui.waitForIdle()
        assertEquals("customer:42", screens.current)
    }

    @Test fun anAccountThatIsKnownAlreadySkipsTheCheckAndTheMovementThatTheSystemPlayed() {
        startup = StartupState.Checking
        introPlayedBySystem = true
        ui.mainClock.autoAdvance = false
        open()
        ui.onNodeWithText("مدير المبيعات").assertExists()
        ui.runOnUiThread { startup = StartupState.Proceed }
        ui.mainClock.advanceTimeBy(400) // the fading only
        assertEquals("home", screens.current)
        ui.onNodeWithText("مدير المبيعات").assertDoesNotExist()
    }

    @Test fun anAccountOpenedEarlyIsClosedByTheAnswerOfTheServer() {
        open()
        ui.onNodeWithText("الزبائن").performClick()
        ui.runOnIdle { screens.addCustomer() }
        ui.onNodeWithText("form:null").assertExists()
        ui.runOnIdle { startup = StartupState.Blocked("انتهى الاشتراك", canRetry = false) }
        ui.onNodeWithText("انتهى الاشتراك").assertExists()
        ui.onNodeWithText("form:null").assertDoesNotExist()
        ui.onNodeWithText("customers").assertDoesNotExist()
        ui.runOnIdle { startup = StartupState.NeedActivation }
        ui.waitForIdle()
        assertEquals("activation", screens.current)
        ui.onNodeWithText("form:null").assertDoesNotExist()
    }

    @Test fun aDisabledMerchantIsSentToActivation() {
        open()
        ui.runOnIdle { events.tryEmit(MerchantEvent.Disabled) }
        ui.onNodeWithText("حسناً").performClick()
        ui.waitForIdle()
        assertEquals(1, deactivated)
        assertEquals("activation", screens.current)
        ui.onNodeWithContentDescription("الديون").assertDoesNotExist()
    }

    @Test fun aWideWindowKeepsTheNavigationBesideEveryPage() {
        width = 1000.dp
        open()
        ui.onNodeWithText("الديون").performClick().assertIsSelected()
        assertEquals("debts", screens.current)
        ui.onNodeWithText("الإعدادات").performClick().assertIsSelected()
        assertEquals("settings", screens.current)
        ui.onNodeWithText("الدعم الفني").performClick().assertIsSelected()
        assertEquals("chat", screens.current)
        ui.runOnIdle { screens.up() } // one page above home, however many sections were opened
        ui.waitForIdle()
        assertEquals("home", screens.current)
        ui.onNodeWithText("الرئيسية").assertIsSelected()
    }

    @Test fun aPhoneHeldSidewaysHasItsPagesAtTheSideAndKeepsThePageWhenItIsTurned() {
        open()
        ui.runOnIdle { screens.customer(42) }
        ui.waitForIdle()
        assertEquals(false to false, screens.window)
        width = 800.dp
        height = 336.dp // what the status bar leaves of a phone that is 360 wide
        ui.waitForIdle()
        assertEquals("customer:42", screens.current)
        assertEquals(true to true, screens.window)
        for (tab in listOf("الرئيسية", "الزبائن", "المخزن", "الديون", "التقارير", "الإعدادات")) ui.onNodeWithText(tab).assertIsDisplayed()
        ui.onNodeWithText("الزبائن").assertIsSelected()
        ui.onNodeWithText("الإعدادات").performClick().assertIsSelected()
        assertEquals("settings", screens.current)
        ui.onNodeWithContentDescription("عملية جديدة").performClick()
        ui.waitForIdle()
        assertEquals("sale:null:null", screens.current)
        ui.onNodeWithText("الديون").performClick() // the sale is not saved yet
        ui.onNodeWithText("البقاء").performClick()
        ui.waitForIdle()
        assertEquals("sale:null:null", screens.current)
    }

    @Test fun aTabletHeldUprightHasTheNarrowNavigationAndRoomyPages() {
        width = 700.dp
        open()
        assertEquals(true to false, screens.window)
        ui.onNodeWithText("الدعم").performClick().assertIsSelected()
        assertEquals("chat", screens.current)
        width = 1000.dp
        ui.waitForIdle()
        assertEquals(true to false, screens.window)
        ui.onNodeWithText("مدير المبيعات").assertExists() // the words of the wide navigation
    }

    @Test fun leavingAnUnsavedSaleFromTheSideAsksFirst() {
        width = 1000.dp
        open()
        ui.onNodeWithContentDescription("عملية جديدة").performClick()
        ui.waitForIdle()
        assertEquals("sale:null:null", screens.current)
        ui.onNodeWithText("الزبائن").performClick()
        ui.onNodeWithText("البقاء").performClick()
        ui.waitForIdle()
        assertEquals("sale:null:null", screens.current)
        ui.onNodeWithText("الزبائن").performClick()
        ui.onNodeWithText("مغادرة").performClick()
        ui.waitForIdle()
        assertEquals("customers", screens.current)
    }

    @Test fun resizingTheWindowKeepsThePage() {
        open()
        ui.runOnIdle { screens.customer(42) }
        ui.waitForIdle()
        width = 1000.dp
        ui.waitForIdle()
        ui.onNodeWithText("الزبائن").assertIsSelected()
        assertEquals("customer:42", screens.current)
        width = 500.dp
        ui.waitForIdle()
        ui.onNodeWithText("الزبائن").assertDoesNotExist()
        ui.onNodeWithText("customer:42").assertExists()
    }

    @Test fun theWelcomePagesAreShownOnceBeforeTheFirstSignIn() {
        var shown = false
        welcome = object : WelcomeSettings {
            override suspend fun wasShown() = shown
            override suspend fun setShown() { shown = true }
        }
        startup = StartupState.NeedActivation
        open()
        assertEquals("", screens.current)
        ui.onNodeWithText("تخطّي").performClick()
        ui.waitForIdle()
        assertEquals("activation", screens.current)
        assertTrue(shown)
        startup = StartupState.Checking
        ui.waitForIdle()
        startup = StartupState.NeedActivation
        ui.waitForIdle()
        ui.onNodeWithText("تخطّي").assertDoesNotExist()
    }

    @Test fun theFirstStartOfFreeUseSaysThatItNeedsAConnection() {
        startup = StartupState.NeedActivation
        freeStart = FreeStart.WORKING
        open()
        ui.runOnIdle { screens.freeUse() }
        ui.onNodeWithText("ابدأ الاستخدام المجاني").assertDoesNotExist() // the button shows that it is at work
        ui.runOnIdle { freeStart = FreeStart.NEEDS_CONNECTION }
        ui.onNodeWithText("اتصل بالإنترنت لتبدأ", substring = true).assertIsDisplayed()
        ui.onNodeWithText("ابدأ الاستخدام المجاني").assertIsDisplayed()
        ui.onNodeWithText("نسجّل على الخادم اسم المحل", substring = true).assertExists()
    }

    @Test fun freeUseStartsFromThePageOfTheCodeAfterItsLimitsAreShown() {
        startup = StartupState.NeedActivation
        open()
        ui.runOnIdle { screens.freeUse() }
        for (text in listOf("كل يوم", "كل أسبوع", "كل شهر", "متاح لك", "يفتح مع كود التفعيل")) ui.onNodeWithText(text).assertExists()
        for (period in FreePeriod.entries) ui.onNodeWithText(digits(period.limit)).assertExists()
        ui.onNodeWithText("ابدأ الاستخدام المجاني").performClick()
        ui.waitForIdle()
        assertEquals("home", screens.current)

        ui.runOnIdle { screens.settings() }
        ui.waitForIdle()
        assertEquals("settings", screens.current) // nothing of the start is left under the home page
        ui.runOnIdle { screens.up() }
        ui.waitForIdle()
        assertEquals("home", screens.current)
    }

    @Test fun aPageThatNeedsACodeSaysSoWhicheverWayLeadsToIt() {
        startup = StartupState.ProceedFree
        open()
        ui.onNodeWithText("التقارير").performClick()
        ui.onNodeWithText("هذه الميزة تحتاج كود التفعيل").assertExists()
        ui.onNodeWithContentDescription("رجوع").assertDoesNotExist() // a page of the bottom bar
        ui.onNodeWithText("الرئيسية").performClick()
        ui.runOnIdle { screens.settings() }
        ui.waitForIdle()
        ui.runOnIdle { screens.boxes() }
        assertEquals("settings", screens.current)
        ui.onNodeWithText("هذه الميزة تحتاج كود التفعيل").assertExists()
        ui.onNodeWithText("إدخال كود التفعيل").performClick()
        ui.waitForIdle()
        assertEquals("activation", screens.current)
        ui.runOnIdle { screens.freeUse() } // the way back
        ui.waitForIdle()
        assertEquals("home", screens.current)
        assertFalse("reports" in screens.seen || "boxes" in screens.seen)
    }

    @Test fun anAccountHasNoLocks() {
        written.value = FreeUsage(day = 99, week = 99, month = 999)
        open()
        ui.onNodeWithText("التقارير").performClick()
        ui.waitForIdle()
        assertEquals("reports", screens.current)
        ui.onNodeWithText("الرئيسية").performClick()
        ui.waitForIdle()
        ui.runOnIdle { screens.newSale() }
        ui.waitForIdle()
        assertEquals("sale:null:null", screens.current)
    }

    @Test fun aNewSaleOpensOnlyWhileThereIsRoomForIt() {
        startup = StartupState.ProceedFree
        written.value = FreeUsage(day = FreePeriod.DAY.limit - 1, week = 20, month = 20)
        open()
        ui.runOnIdle { screens.newSale() }
        ui.waitForIdle()
        assertEquals("sale:null:null", screens.current)
        ui.runOnIdle { written.value = FreeUsage(day = FreePeriod.DAY.limit, week = 21, month = 21) }
        ui.waitForIdle()
        ui.onNodeWithText("sale:null:null").assertExists() // it was the last one, and its page ends by itself
        ui.runOnIdle { screens.up() }
        ui.waitForIdle()

        ui.runOnIdle { screens.newSale() }
        ui.onNodeWithText("انتهى حد اليوم، ويتجدد غدًا").assertExists()
        ui.onNodeWithText("sale:null:null").assertDoesNotExist()
        ui.onNodeWithText("حدود الاستخدام المجاني").performClick()
        ui.onNodeWithText("كتبت ${digits(FreePeriod.DAY.limit)} من ${digits(FreePeriod.DAY.limit)}").assertExists()
        ui.onNodeWithContentDescription("رجوع").performClick()
        ui.onNodeWithContentDescription("رجوع").performClick()
        ui.waitForIdle()
        assertEquals("home", screens.current)

        ui.runOnIdle { screens.openSale(7) } // the sales that are there can still be opened and changed
        ui.waitForIdle()
        ui.runOnIdle { screens.editSale() }
        ui.waitForIdle()
        assertEquals("sale:7:null", screens.current)
    }

    @Test fun aWideWindowOpensNoPageBeforeFreeUseStartsAndMarksWhatNeedsACode() {
        width = 1000.dp
        startup = StartupState.NeedActivation
        open()
        ui.runOnIdle { screens.freeUse() }
        ui.onNodeWithText("متاح لك").assertExists()
        ui.onNodeWithText("الزبائن").assertDoesNotExist()
        ui.onNodeWithText("ابدأ الاستخدام المجاني").performClick()
        ui.onAllNodesWithContentDescription("يحتاج كود التفعيل").assertCountEquals(2) // reports and support
        ui.onNodeWithText("الدعم الفني").performClick()
        ui.onNode(hasText("الدعم الفني") and hasClickAction()).assertIsSelected()
        ui.onNodeWithText("هذه الميزة تحتاج كود التفعيل").assertExists()
        ui.onNodeWithText("حدود الاستخدام المجاني").performClick()
        ui.onNodeWithText("العمليات الجديدة").assertExists()
        ui.onNodeWithText("الزبائن").performClick().assertIsSelected()
        assertEquals("customers", screens.current)
    }

    @Test fun aSignedInMerchantNeverSeesTheWelcomePages() {
        welcome = object : WelcomeSettings {
            override suspend fun wasShown() = false
            override suspend fun setShown() = error("not asked for")
        }
        open()
        assertEquals("home", screens.current)
    }
}

private class RecordingScreens : SellerScreens {
    var current = ""
    val seen = mutableSetOf<String>()
    var freeUse: () -> Unit = {}
    var settings: () -> Unit = {}
    var boxes: () -> Unit = {}
    var newSale: () -> Unit = {}
    var openSale: (Long) -> Unit = {}
    var editSale: () -> Unit = {}
    val applied = mutableListOf<String>()
    var up: () -> Unit = {}
    var customer: (Long) -> Unit = {}
    var sale: () -> Unit = {}
    var invoice: (String, String?) -> Unit = { _, _ -> }
    var confirm: (String) -> Unit = {}
    var addCustomer: () -> Unit = {}
    var editCustomer: () -> Unit = {}
    var closeForm: () -> Unit = {}
    val forms = mutableListOf<FormModel>()

    class FormModel : ViewModel() {
        var cleared = false
        override fun onCleared() { cleared = true }
    }

    /** Whether the page has the navigation beside it, and whether it is told that there is little height. */
    var window = false to false

    @Composable private fun show(name: String, onUp: () -> Unit = {}, record: () -> Unit = {}) {
        Text(name)
        val shape = LocalWideLayout.current to LocalShortWindow.current
        SideEffect { window = shape; current = name; seen += name; up = onUp; record() }
    }

    @Composable override fun Activation(onActivated: () -> Unit, onFreeUse: () -> Unit) = show("activation") { freeUse = onFreeUse }
    @Composable override fun Home(
        onNavigateToTransactions: () -> Unit, onNavigateToSettings: () -> Unit, onNavigateToChat: () -> Unit,
        onAddTransaction: () -> Unit, onTransactionClick: (Long) -> Unit, onCustomerClick: (Long) -> Unit,
    ) = show("home") { customer = onCustomerClick; settings = onNavigateToSettings; newSale = onAddTransaction; openSale = onTransactionClick }
    @Composable override fun Customers(onNavigateUp: () -> Unit, onCustomerClick: (Long) -> Unit, onAddCustomer: () -> Unit) =
        show("customers", onNavigateUp) { addCustomer = onAddCustomer }
    @Composable override fun CustomerForm(customerId: Long?, onClose: () -> Unit) {
        val model = viewModel { FormModel() }
        Text("form:$customerId")
        SideEffect { if (forms.lastOrNull() !== model) forms += model; closeForm = onClose }
    }
    @Composable override fun CustomerDetails(
        customerId: Long, onNavigateUp: () -> Unit, onEditCustomer: () -> Unit, onAddTransaction: () -> Unit,
        onTransactionClick: (Long) -> Unit,
    ) = show("customer:$customerId", onNavigateUp) { sale = onAddTransaction; editCustomer = onEditCustomer }
    @Composable override fun Transactions(
        onNavigateUp: () -> Unit, onTransactionClick: (Long) -> Unit, onAddTransaction: () -> Unit,
    ) = show("transactions", onNavigateUp)
    @Composable override fun AddEditTransaction(
        transactionId: Long?, preselectedCustomerId: Long?, invoiceLinesJson: String?, onInvoiceLinesApplied: () -> Unit,
        onNavigateUp: () -> Unit, onNavigateToInvoiceItems: (customerName: String, existingLinesJson: String?) -> Unit,
    ) = show("sale:$transactionId:$preselectedCustomerId", onNavigateUp) {
        invoice = onNavigateToInvoiceItems
        invoiceLinesJson?.let { applied += it; onInvoiceLinesApplied() }
    }
    @Composable override fun TransactionDetails(
        transactionId: Long, onNavigateUp: () -> Unit, onEdit: (Long) -> Unit, onNavigateToReturn: (Long) -> Unit,
    ) = show("transaction:$transactionId", onNavigateUp) { editSale = { onEdit(transactionId) } }
    @Composable override fun Debts(onNavigateUp: () -> Unit, onCustomerClick: (Long) -> Unit) = show("debts", onNavigateUp)
    @Composable override fun Reports(onNavigateUp: () -> Unit, onViewDayTransactions: (Long) -> Unit) = show("reports", onNavigateUp)
    @Composable override fun PaymentMethods(onNavigateUp: () -> Unit) = show("methods", onNavigateUp)
    @Composable override fun CashBoxes(onNavigateUp: () -> Unit) = show("boxes", onNavigateUp)
    @Composable override fun Settings(
        onNavigateUp: () -> Unit, onNavigateToPaymentMethods: () -> Unit, onNavigateToCashBoxes: () -> Unit,
        onNavigateToChat: () -> Unit, onNavigateToBackup: () -> Unit,
    ) = show("settings", onNavigateUp) { boxes = onNavigateToCashBoxes }
    @Composable override fun Backup(onNavigateUp: () -> Unit) = show("backup", onNavigateUp)
    @Composable override fun Sessions(onNavigateUp: () -> Unit) = show("sessions", onNavigateUp)
    @Composable override fun Chat(onNavigateUp: () -> Unit) = show("chat", onNavigateUp)
    @Composable override fun DayTransactions(dateMillis: Long, onNavigateUp: () -> Unit, onTransactionClick: (Long) -> Unit) =
        show("day:$dateMillis", onNavigateUp)
    @Composable override fun Inventory(
        onNavigateUp: () -> Unit, onProductClick: (String) -> Unit, onAddProduct: (barcode: String?) -> Unit,
        onInventorySession: () -> Unit, onStockReports: () -> Unit, initialFilter: StockFilter?, onInitialFilterApplied: () -> Unit,
    ) = show("inventory:$initialFilter", onNavigateUp)
    @Composable override fun AddEditProduct(productId: String?, initialBarcode: String?, onNavigateUp: () -> Unit) =
        show("product:$productId:$initialBarcode", onNavigateUp)
    @Composable override fun ProductDetail(productId: String, onNavigateUp: () -> Unit, onEdit: (String) -> Unit) =
        show("detail:$productId", onNavigateUp)
    @Composable override fun InventorySession(onNavigateUp: () -> Unit) = show("count", onNavigateUp)
    @Composable override fun StockReports(onNavigateUp: () -> Unit) = show("stock", onNavigateUp)
    @Composable override fun InvoiceItems(
        customerName: String, existingLinesJson: String?, onNavigateUp: () -> Unit, onConfirm: (linesJson: String) -> Unit,
    ) = show("invoice:$customerName:$existingLinesJson", onNavigateUp) { confirm = onConfirm }
    @Composable override fun ReturnProcess(transactionId: Long, onNavigateUp: () -> Unit, onReturnSuccess: () -> Unit) =
        show("return:$transactionId", onNavigateUp)
    @Composable override fun EmployeeManagement(onNavigateUp: () -> Unit) = show("employees", onNavigateUp)
}
