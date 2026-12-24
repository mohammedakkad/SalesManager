package com.trader.salesmanager.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.domain.repository.ChatRepository
import com.trader.core.sync.GlobalSyncState
import io.mockk.every
import io.mockk.mockk
import java.awt.Rectangle
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApplicationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aSecondLaunchShowsTheFirstWindowAndEnds() {
        val shown = CountDownLatch(1)
        val first = assertNotNull(SingleInstance.acquire(folder.root) { shown.countDown() })
        assertNull(SingleInstance.acquire(folder.root) { error("never") })
        assertTrue(shown.await(5, TimeUnit.SECONDS))
        first.close()
        assertNotNull(SingleInstance.acquire(folder.root) { }).close()
    }

    @Test fun theLogKeepsTheKindAndPlaceOfAnErrorButNoPersonalData() {
        AppLog.start(folder.root)
        AppLog.info("Started")
        AppLog.error("Sending failed", IllegalStateException("code SECRET-77", RuntimeException("زبون أحمد 0599123456")))
        AppLog.stop()
        val log = File(folder.root, "logs/salesmanager-0.log").readText()
        assertTrue("INFO Started" in log && "SEVERE Sending failed" in log, log)
        assertTrue("java.lang.IllegalStateException" in log && "java.lang.RuntimeException" in log && "ApplicationTest" in log, log)
        assertFalse("SECRET-77" in log || "أحمد" in log || "0599" in log, log)
    }

    @Test fun theWindowComesBackWhereItWasUnlessThatScreenIsGone() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = createDesktopDataStore(folder.root.resolve("w.preferences_pb"), scope)
        var screens = listOf(Rectangle(0, 0, 1920, 1080), Rectangle(1920, 0, 1920, 1080))
        val memory = WindowMemory(store) { screens }
        assertFalse(memory.restore().position.isSpecified)
        val state = WindowState(position = WindowPosition(2000.dp, 50.dp), size = DpSize(1000.dp, 700.dp))
        memory.save(state)
        // Maximizing keeps the normal size for later.
        memory.save(WindowState(WindowPlacement.Maximized, position = WindowPosition(1920.dp, 0.dp), size = DpSize(1920.dp, 1080.dp)))
        val restored = memory.restore()
        assertEquals(state.position to state.size, restored.position to restored.size)
        assertEquals(WindowPlacement.Maximized, restored.placement)
        screens = screens.take(1)
        assertFalse(memory.restore().position.isSpecified)
        assertEquals(state.size, memory.restore().size)
        scope.cancel()
    }

    @Test fun messagesAndFailuresAreToldOnce() = runBlocking {
        val told = mutableListOf<String>()
        val chat = mockk<ChatRepository> { every { getUnreadCount("M1", "M1") } returns flowOf(2, 3, 0, 1) }
        notifyAboutChat(flowOf("", "M1"), chat) { title, _ -> told += title }
        assertEquals(listOf("رسالة جديدة", "رسالة جديدة"), told)
        told.clear()
        val states = flowOf(GlobalSyncState.AllSynced, GlobalSyncState.Failed(1), GlobalSyncState.Failed(2), GlobalSyncState.AllSynced, GlobalSyncState.Failed(1))
        notifyAboutFailedSync(states) { title, _ -> told += title }
        assertEquals(listOf("تعذّرت المزامنة", "تعذّرت المزامنة"), told)
    }
}
