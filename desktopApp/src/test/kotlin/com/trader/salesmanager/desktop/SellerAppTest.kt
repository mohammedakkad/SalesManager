package com.trader.salesmanager.desktop

import androidx.compose.ui.test.getBoundsInRoot
import kotlin.test.assertTrue
import com.trader.salesmanager.sales.EarlierFreeUse
import com.trader.salesmanager.sales.SaleCommands
import com.trader.core.data.repository.WelcomeSettingsImpl
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.free.FreeUse
import com.trader.core.data.local.entity.TransactionEntity
import com.trader.core.data.local.entity.CustomerEntity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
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
import com.trader.core.domain.repository.MerchantDataGate
import com.trader.core.util.ConnectivityStatus
import com.trader.salesmanager.desktop.screens.ScreenTest
import com.trader.salesmanager.ui.input.ComputerInput
import com.trader.salesmanager.ui.input.Shortcut
import com.trader.salesmanager.ui.navigation.PendingNavigation
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.koin.core.Koin
import org.koin.dsl.module

/** The application as the window shows it: real navigation, screens, view models, repositories and database; no server. */
@OptIn(ExperimentalTestApi::class)
class SellerAppTest : ScreenTest() {
    private val root = createTempDirectory("seller-app").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val database = openDesktopDatabase(File(root, DESKTOP_DB_FILE))
    private val offline = object : ConnectivityStatus { override val isOnlineFlow = flowOf(false) }
    private val account = mockk<ActivationRepository>(relaxed = true) {
        coEvery { verifyStatusOnStartup() } returns StartupStatus.ACTIVE
        coEvery { getMerchantCode() } returns "M1"
        coEvery { isActivated() } returns true
        every { observeMerchantCode() } returns flowOf("M1")
        every { observeMerchantStatus() } returns MutableStateFlow(MerchantStatus.ACTIVE)
    }
    private val chat = mockk<ChatRepository>(relaxed = true) {
        every { getUnreadCount(any(), any()) } returns flowOf(0)
        every { getMessages(any()) } returns flowOf(emptyList())
    }
    private val input = ComputerInput()
    private var graph: Koin? = null // the module keeps its objects until the graph is closed
    private var pending by mutableStateOf<String?>(null)

    // Outside the rule that shows the window: the database closes after it, as in the application.
    @get:Rule(order = -2) val files = object : ExternalResource() {
        override fun after() { graph?.close(); scope.cancel(); database.close(); root.deleteRecursively() }
    }

    private fun start(width: Dp? = null, signedIn: Boolean = true, height: Dp = 740.dp) {
        DesktopFirebase.start(DesktopFirebaseConfig("demo", "1:1:android:1", "fake", "http://127.0.0.1:1?ns=demo"), File(root, "firebase"))
        val store = createDesktopDataStore(File(root, "settings.preferences_pb"), scope)
        val graph = sellerGraph(database, store, MerchantDataGate.SingleDatabase, offline, module {
            if (signedIn) {
                single<ActivationRepository> { account }
                single<ChatRepository> { chat }
            }
            single { DesktopUpdates("1.0.0") { """[{"tag_name":"desktop-v1.1.0","draft":false,"prerelease":false,"html_url":"https://github.com/mohammedakkad/SalesManager/releases/tag/desktop-v1.1.0"}]""" } }
        })
        this.graph = graph
        if (!signedIn) runBlocking { WelcomeSettingsImpl(store).setShown() }
        open {
            Box(if (width == null) Modifier else Modifier.requiredSize(width, height)) { SellerApp(graph, input, pending) { pending = null } }
        }
        waitFor(if (signedIn) "الرئيسية" else "تفعيل التطبيق")
    }

    /** What the register of free use answers about a computer that is new to it. */
    private fun answerOfTheRegister() = runBlocking { graph!!.get<EarlierFreeUse>().remember(emptyMap()) }

    private fun waitFor(text: String) = ui.waitUntil(20_000) {
        passTime(400) // the lists wait a moment for the end of a search text
        ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    /** The first synchronization makes a cash box for each payment method. */
    private fun makeBoxes() = runBlocking {
        database.paymentMethodDao().getAllOnce().forEach {
            database.cashBoxDao().upsert(CashBoxEntity(it.id.toString(), it.id, it.name, 0.0, 0.0, null, "M1"))
        }
    }

    @Test fun aSaleGoesFromTheFormToTheDatabaseAndTheQueue() {
        makeBoxes()
        start()
        picture("app-home")
        ui.onNodeWithContentDescription("عملية جديدة").performClick()
        waitFor("حفظ العملية")
        ui.onNode(hasSetTextAction() and hasText("المبلغ الإجمالي ₪ *")).assertIsDisplayed().performTextInput("25.5")
        ui.onNodeWithText("حفظ العملية").assertIsDisplayed().performClick()
        waitFor("إجمالي اليوم") // the side navigation is always there; this is only on the home page
        runBlocking {
            val sale = database.transactionDao().getAllOnce().single()
            assertEquals(25.5, sale.amount)
            val queued = database.saleOutboxDao().all().single()
            assertEquals("M1" to sale.id, queued.merchantId to queued.aggregateId)
        }
    }

    /** With the real account, chat and server classes: the first start asks the server; after it free use has to work where none answers. */
    @Test fun freeUseGoesFromThePageOfTheCodeToItsLastSaleOfTheDay() {
        start(signedIn = false)
        ui.onNodeWithText("الاستخدام المجاني").performScrollTo().performClick()
        waitFor("ابدأ الاستخدام المجاني")
        picture("app-free-use")
        ui.onNodeWithText("ابدأ الاستخدام المجاني").performClick()
        waitFor("اتصل بالإنترنت لتبدأ. بعد أول مرة يعمل الاستخدام المجاني بلا اتصال.")
        picture("app-free-use-offline")
        answerOfTheRegister()
        ui.onNodeWithText("ابدأ الاستخدام المجاني").performClick()
        waitFor("بقي لك 10 عمليات اليوم")
        ui.onNodeWithContentDescription("الدعم الفني").assertDoesNotExist()

        sell("25.5")
        waitFor("بقي لك 9 عمليات اليوم")
        runBlocking {
            assertEquals(25.5, database.transactionDao().getAllOnce().single().amount)
            assertEquals(FreeUse.MERCHANT, database.saleOutboxDao().all().single().merchantId)
            // Money that was received reaches its box, although the boxes were made before anyone signed in.
            assertEquals(25.5, database.cashBoxDao().getAllOnce().single { it.currentBalance != 0.0 }.currentBalance)
            repeat(8) { graph!!.get<SaleCommands>().create("$it", FreeUse.MERCHANT, Transaction(customerId = -1, amount = 1.0, isPaid = false), emptyList()) }
        }
        waitFor("بقي لك عملية واحدة اليوم")
        picture("app-free-home")
        sell("3")
        waitFor("انتهى حد اليوم، ويتجدد غدًا")
        ui.onNodeWithContentDescription("عملية جديدة").performClick()
        waitFor("إدخال كود التفعيل")
        picture("app-free-limit")
        assertEquals(10, runBlocking { database.transactionDao().getAllOnce().size })
        ui.onNodeWithText("إدخال كود التفعيل").performClick()
        waitFor("العودة إلى الاستخدام المجاني")
    }

    @Test fun freeUseShowsItsLocksOnAPhone() {
        start(360.dp, signedIn = false)
        picture("phone-activation")
        ui.onNodeWithText("الاستخدام المجاني").performScrollTo().performClick()
        waitFor("ابدأ الاستخدام المجاني")
        picture("phone-free-use")
        answerOfTheRegister()
        ui.onNodeWithText("ابدأ الاستخدام المجاني").performClick()
        waitFor("بقي لك 10 عمليات اليوم")
        picture("phone-free-home")
        ui.onNode(hasText("التقارير") and hasClickAction()).performClick()
        waitFor("هذه الميزة تحتاج كود التفعيل")
        picture("phone-free-locked")
        pending = PendingNavigation.SETTINGS
        waitFor("تحديث التطبيق")
        picture("phone-free-settings")
        ui.onNodeWithText("النسخ الاحتياطي").performScrollTo().performClick()
        waitFor("نسخة من بياناتك تستعيدها متى احتجت.")
    }

    private fun sell(amount: String) {
        ui.onNodeWithContentDescription("عملية جديدة").performClick()
        waitFor("حفظ العملية")
        ui.onNode(hasSetTextAction() and hasText("المبلغ الإجمالي ₪ *")).performTextInput(amount)
        ui.onNodeWithText("حفظ العملية").performClick()
        waitFor("إجمالي اليوم")
    }

    @Test fun everyTabAndSettingsPageOpens() {
        start()
        for (tab in listOf("الزبائن", "الديون", "المخزن", "التقارير", "الرئيسية")) {
            ui.onNode(hasText(tab) and hasClickAction()).performClick()
            ui.waitForIdle()
            picture("app-tab-$tab")
        }
        pending = PendingNavigation.SETTINGS
        waitFor("تحديث التطبيق")
        ui.onNodeWithText("تحديث التطبيق").performScrollTo().performClick()
        waitFor("يوجد تحديث — الإصدار 1.1.0 — اضغط لفتح صفحة التنزيل")
        picture("app-settings")
        ui.onNode(hasText("الرئيسية") and hasClickAction()).performClick()
        for (page in listOf("طرق الدفع", "النسخ الاحتياطي")) {
            pending = PendingNavigation.SETTINGS
            waitFor("الإعدادات")
            ui.onNodeWithText(page).performScrollTo().performClick()
            waitFor(page)
            ui.onNodeWithContentDescription("رجوع").performClick()
            ui.waitForIdle()
        }
    }

    @Test fun theKeyboardOpensPagesAndSubmits() {
        start()
        input.press(Shortcut.CUSTOMERS)
        waitFor("زبون زائر")
        ui.onNodeWithContentDescription("إضافة زبون").performClick()
        waitFor("إضافة زبون جديد")
        input.press(Shortcut.HOME) // would lose what is being typed
        ui.waitForIdle()
        waitFor("إضافة زبون جديد")
        val name = ui.onNode(hasSetTextAction() and hasText("اسم الزبون *")) // the search field of the list is behind the form
        name.performTextInput("سامر")
        name.performKeyInput { pressKey(Key.Enter) }
        ui.waitUntil(10_000) { runBlocking { database.customerDao().getAllOnce().any { it.name == "سامر" } } }
        waitFor("سامر")
        input.press(Shortcut.NEW_SALE)
        waitFor("حفظ العملية")
    }

    /** 336 is what the status bar leaves of a phone that is 360 wide. */
    @Test fun aPhoneHeldSidewaysPutsThingsBesideEachOther() {
        val now = System.currentTimeMillis()
        makeBoxes()
        runBlocking {
            for (id in 1L..8L) database.customerDao().insertCustomer(CustomerEntity(id, "زبون رقم $id", phone = "059912345$id"))
            for (id in 1L..8L) database.transactionDao().insertTransaction(TransactionEntity(customerId = id, amount = 100.0 + id, isPaid = false, date = now))
        }
        start(800.dp, height = 336.dp)
        ui.onNode(hasText("الزبائن") and hasClickAction()).performClick()
        waitFor("زبون رقم 1")
        val shown = (1..8).map { ui.onNodeWithText("زبون رقم $it").assertIsDisplayed().getBoundsInRoot() } // all of them without scrolling
        val columns = shown.groupBy({ it.left }, { it.top }).values.toList()
        assertEquals(listOf(4, 4), columns.map { it.size })
        assertEquals(columns[0].toSet(), columns[1].toSet())
        val search = ui.onNode(hasSetTextAction()).getBoundsInRoot()
        assertTrue(search.top < 20.dp && search.bottom < 60.dp, "the search is not beside the title: $search")
        picture("sideways-customers")

        ui.onNode(hasText("الديون") and hasClickAction()).performClick()
        waitFor("أعمار الديون")
        ui.onNodeWithText("إجمالي الديون").assertIsDisplayed()
        ui.onNodeWithText("زبون رقم 8").assertIsDisplayed() // the largest debt, beside the summary
        picture("sideways-debts")

        for (tab in listOf("المخزن", "التقارير", "الإعدادات", "الرئيسية")) {
            ui.onNode(hasText(tab) and hasClickAction()).assertIsDisplayed().performClick()
            ui.waitForIdle()
            picture("sideways-$tab")
        }
        ui.onNodeWithContentDescription("عملية جديدة").performClick()
        waitFor("حفظ العملية")
        val amount = ui.onNode(hasSetTextAction() and hasText("المبلغ الإجمالي ₪ *")).assertIsDisplayed()
        assertRightOf(amount, ui.onNodeWithText("حفظ العملية").assertIsDisplayed())
        for (field in listOf("الزبون *", "نوع الدفع", "حالة الدفع", "طريقة الدفع")) ui.onNodeWithText(field).assertIsDisplayed()
        picture("sideways-sale")
        amount.performTextInput("12")
        ui.onNodeWithText("حفظ العملية").performClick()
        waitFor("إجمالي اليوم")
        assertEquals(1, runBlocking { database.transactionDao().getAllOnce().count { it.amount == 12.0 } })
    }

    @Test fun aNarrowWindowAddsACustomerInASheetOverTheList() {
        val now = System.currentTimeMillis()
        val day = 24 * 60 * 60 * 1000L
        runBlocking {
            for ((id, name) in listOf(1L to "أحمد علي", 2L to "سارة محمود", 3L to "خالد يوسف"))
                database.customerDao().insertCustomer(CustomerEntity(id, name, phone = "059912345$id"))
            for ((id, amount, days) in listOf(Triple(1L, 1250.0, 0), Triple(2L, 80.0, 130), Triple(3L, 640.5, 12), Triple(1L, 300.0, 45)))
                database.transactionDao().insertTransaction(TransactionEntity(customerId = id, amount = amount, isPaid = false, date = now - days * day))
            database.transactionDao().insertTransaction(TransactionEntity(customerId = 3, amount = 420.0, isPaid = true, date = now))
        }
        start(360.dp)
        waitFor("أحمد علي")
        picture("phone-home")
        ui.onNode(hasText("الديون") and hasClickAction()).performClick()
        waitFor("أعمار الديون")
        picture("phone-debts")
        ui.onNode(hasText("الزبائن") and hasClickAction()).performClick()
        waitFor("سارة محمود")
        ui.onNodeWithContentDescription("إضافة زبون").performClick()
        waitFor("إضافة زبون جديد")
        picture("phone-customer-form")
        ui.onNode(hasSetTextAction() and hasText("اسم الزبون *")).performTextInput("سامر")
        ui.onNodeWithText("إضافة الزبون").performClick()
        ui.waitUntil(10_000) { passTime(100); ui.onAllNodesWithText("إضافة زبون جديد").fetchSemanticsNodes().isEmpty() }
        waitFor("سامر")
        picture("phone-customers")
        assertEquals(1, runBlocking { database.customerDao().getAllOnce().count { it.name == "سامر" } })
        // The next form is a new one.
        ui.onNodeWithContentDescription("إضافة زبون").performClick()
        waitFor("إضافة زبون جديد")
        ui.onNodeWithText("إضافة الزبون").assertIsNotEnabled()
    }
}
