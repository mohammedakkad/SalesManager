package com.trader.salesmanager.desktop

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

    private fun start() {
        DesktopFirebase.start(DesktopFirebaseConfig("demo", "1:1:android:1", "fake", "http://127.0.0.1:1?ns=demo"), File(root, "firebase"))
        val store = createDesktopDataStore(File(root, "settings.preferences_pb"), scope)
        val graph = sellerGraph(database, store, MerchantDataGate.SingleDatabase, offline, module {
            single<ActivationRepository> { account }
            single<ChatRepository> { chat }
            single { DesktopUpdates("1.0.0") { """[{"tag_name":"desktop-v1.1.0","draft":false,"prerelease":false,"html_url":"https://github.com/mohammedakkad/SalesManager/releases/tag/desktop-v1.1.0"}]""" } }
        })
        this.graph = graph
        open { SellerApp(graph, input, pending) { pending = null } }
        waitFor("الرئيسية")
    }

    private fun waitFor(text: String) = ui.waitUntil(10_000) {
        passTime(400) // the lists wait a moment for the end of a search text
        ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun aSaleGoesFromTheFormToTheDatabaseAndTheQueue() {
        runBlocking {
            // The first synchronization makes a cash box for each payment method.
            database.paymentMethodDao().getAllOnce().forEach {
                database.cashBoxDao().upsert(CashBoxEntity(it.id.toString(), it.id, it.name, 0.0, 0.0, null, "M1"))
            }
        }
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
        val name = ui.onAllNodes(hasSetTextAction())[0]
        name.performTextInput("سامر")
        name.performKeyInput { pressKey(Key.Enter) }
        ui.waitUntil(10_000) { runBlocking { database.customerDao().getAllOnce().any { it.name == "سامر" } } }
        waitFor("سامر")
        input.press(Shortcut.NEW_SALE)
        waitFor("حفظ العملية")
    }
}
