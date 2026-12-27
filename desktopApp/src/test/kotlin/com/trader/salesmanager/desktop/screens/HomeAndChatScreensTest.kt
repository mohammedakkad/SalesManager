package com.trader.salesmanager.desktop.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.trader.core.domain.model.ChatMessage
import com.trader.core.domain.model.DailySales
import com.trader.core.domain.model.TopDebtorCustomer
import com.trader.core.domain.model.TopSellingProduct
import com.trader.core.domain.model.Transaction
import com.trader.core.sync.GlobalSyncState
import com.trader.core.domain.repository.ActivationRepository
import com.trader.core.domain.repository.ChatRepository
import com.trader.core.domain.repository.PendingMessageRepository
import com.trader.salesmanager.ui.chat.ChatContent
import com.trader.salesmanager.ui.chat.ChatViewModel
import com.trader.salesmanager.ui.home.DashboardUiState
import com.trader.salesmanager.ui.home.HomeScreen
import com.trader.salesmanager.ui.home.HomeUiState
import com.trader.salesmanager.ui.home.HomeViewModel
import com.trader.salesmanager.ui.home.SyncStatusViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.just
import io.mockk.runs
import io.mockk.slot
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class HomeAndChatScreensTest : ScreenTest() {
    @Test fun homeShowsTheDayAndOpensASale() {
        val day = 1767225600000L
        val home = mockk<HomeViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(HomeUiState(todayTotal = 1250.5, todayPaid = 900.0, todayUnpaid = 350.5,
                unreadChatCount = 3, recentTransactions = listOf(Transaction(41, 7, "أحمد علي", 120.0, isPaid = true, date = day)),
                dashboard = DashboardUiState(1250.5, 14, 2340.0, listOf(TopSellingProduct("p", "أرز بسمتي", 32.0)),
                    listOf(TopDebtorCustomer(7, "محمد خالد", 540.0)), listOf(DailySales(day, 100.0), DailySales(day + 86_400_000, 300.0)))))
        }
        val sync = mockk<SyncStatusViewModel>(relaxed = true) {
            every { syncState } returns MutableStateFlow(GlobalSyncState.AllSynced)
            every { unsyncedItems } returns MutableStateFlow(emptyList())
        }
        var opened = 0L
        var added = 0
        open { HomeScreen({}, {}, {}, { added++ }, { opened = it }, {}, home, sync) }
        assertRightOf(ui.onNodeWithText("مدير المبيعات"), ui.onNodeWithContentDescription("الإعدادات"))
        picture("home")
        ui.onNodeWithContentDescription("عملية جديدة").performClick()
        ui.onNodeWithText("أحمد علي").performScrollTo().performClick()
        assertEquals(1, added)
        assertEquals(41L, opened)
    }

    private val messages = mockk<ChatRepository>(relaxed = true) {
        every { getMessages("M-1") } returns MutableStateFlow(listOf(
            ChatMessage("a", "أهلًا، كيف نساعدك؟", "ADMIN", "الإدارة", 1767225600000L, isRead = true),
            ChatMessage("b", "الطابعة لا تعمل", "M-1", "المتجر", 1767225660000L, isRead = true),
        ))
    }
    private val account = mockk<ActivationRepository>(relaxed = true) { coEvery { getMerchantCode() } returns "M-1" }
    private val waiting = mockk<PendingMessageRepository>(relaxed = true) { every { observe(any()) } returns MutableStateFlow(emptyList()) }

    @Test fun aMessageIsWrittenAndSent() {
        val viewModel = ChatViewModel(messages, account, waiting)
        open { ChatContent({}, viewModel, backHandler = { _, _ -> }) }
        // Support writes on the right, the merchant on the left.
        assertRightOf(ui.onNodeWithText("أهلًا، كيف نساعدك؟"), ui.onNodeWithText("الطابعة لا تعمل"))
        ui.onNode(hasSetTextAction()).performTextInput("شكرًا")
        picture("chat")
        ui.runOnIdle { viewModel.sendOrSaveMessage() }
        coVerify(exactly = 1, timeout = 5_000) { messages.sendMessage("M-1", match { it.text == "شكرًا" }) }
    }

    @Test fun backLeavesTheSelectionFirst() {
        val viewModel = ChatViewModel(messages, account, waiting)
        var enabled = false
        var back: () -> Unit = {}
        open { ChatContent({}, viewModel, backHandler = { on, onBack -> enabled = on; back = onBack }) }
        assertEquals(false, enabled)
        ui.onNodeWithText("الطابعة لا تعمل").performTouchInput { longClick() }
        ui.waitForIdle()
        assertEquals(true, enabled)
        ui.runOnIdle { back() }
        ui.waitForIdle()
        assertEquals(false, enabled)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun aCopiedMessageIsOnTheClipboard() {
        val entry = slot<ClipEntry>()
        val clipboard = mockk<Clipboard> { coEvery { setClipEntry(capture(entry)) } just runs }
        val viewModel = ChatViewModel(messages, account, waiting)
        open { CompositionLocalProvider(LocalClipboard provides clipboard) { ChatContent({}, viewModel, backHandler = { _, _ -> }) } }
        ui.onNodeWithText("الطابعة لا تعمل").performTouchInput { longClick() }
        ui.onNodeWithContentDescription("نسخ الرسائل المحددة").performClick()
        ui.waitForIdle()
        val copied = entry.captured.nativeClipEntry as Transferable
        assertEquals("الطابعة لا تعمل", copied.getTransferData(DataFlavor.stringFlavor))
    }
}
