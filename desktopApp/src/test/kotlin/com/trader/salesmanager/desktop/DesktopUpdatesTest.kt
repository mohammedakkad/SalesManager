package com.trader.salesmanager.desktop

import com.trader.core.data.local.createDesktopDataStore
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopUpdatesTest {
    @get:Rule val folder = TemporaryFolder()

    private fun release(tag: String, draft: Boolean = false, prerelease: Boolean = false, host: String = "github.com") =
        """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"html_url":"https://$host/mohammedakkad/SalesManager/releases/tag/$tag"}"""

    private val published = listOf(
        release("salesmanager-v9.0.0"), release("desktop-v1.9.0"), release("desktop-v1.10.0"), release("desktop-v2.0.0", draft = true),
        release("desktop-v3.0.0", prerelease = true), release("desktop-v4.0.0", host = "example.com"), release("desktop-vtest")
    ).joinToString(",", "[", "]")

    @Test fun theNewestPublishedWindowsVersionIsOffered() = runBlocking {
        val updates = DesktopUpdates("1.9.0") { published }
        assertTrue(updates.check())
        assertEquals(DesktopRelease("1.10.0", "https://github.com/mohammedakkad/SalesManager/releases/tag/desktop-v1.10.0"), updates.available)
    }

    @Test fun theSameOrAnOlderVersionIsNoUpdate() = runBlocking {
        for (current in listOf("1.10.0", "2.0.0")) {
            val updates = DesktopUpdates(current) { published }
            assertTrue(updates.check())
            assertNull(updates.available)
        }
    }

    @Test fun withoutANetworkNothingIsOffered() = runBlocking {
        val updates = DesktopUpdates("1.0.0") { throw java.net.UnknownHostException() }
        assertFalse(updates.check())
        assertNull(updates.available)
        assertFalse(updates.isChecking)
    }

    @Test fun eachVersionIsToldOnce() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = createDesktopDataStore(folder.root.resolve("s.preferences_pb"), scope)
        val told = mutableListOf<String>()
        repeat(2) { withTimeoutOrNull(1_000) { DesktopUpdates("1.0.0") { published }.run(store) { _, body -> told += body } } }
        assertEquals(listOf("الإصدار 1.10.0 متاح. افتح الإعدادات لتنزيله."), told)
        scope.cancel()
    }
}
