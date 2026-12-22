package com.trader.core.data.background

import com.trader.core.data.local.db.openDesktopDatabase
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import com.trader.salesmanager.sales.outbox.OutboxTransport
import com.trader.salesmanager.sales.outbox.RemoteDelivery
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class DesktopOutboxJobTest {
    private val root = createTempDirectory("desktop-outbox").toFile()
    private val database = openDesktopDatabase(File(root, "shop.db"))
    private val merchant = MutableStateFlow("A")
    private val sent = CopyOnWriteArrayList<String>()

    @AfterTest fun cleanUp() { database.close(); root.deleteRecursively() }

    private suspend fun queue(id: String, owner: String, transaction: Long) {
        database.saleOutboxDao().insert(SaleOutboxEntity(
            eventId = id, operationId = id, merchantId = owner, aggregateId = transaction, aggregateRevision = 1,
            eventType = "DELETE", payloadVersion = 1, createdAt = 1, updatedAt = 1,
            payload = """{"version":1,"changes":[],"local":{"transaction":null,"invoices":[],"units":[],"stock":[],"boxes":[],"cash":[]}}""",
        ))
    }

    private fun job(transport: OutboxTransport) = DesktopOutboxJob(
        OutboxDispatcher(database, transport, merchant, { merchant.value }),
        merchant, database.saleOutboxDao().observeLatestSequence(), periodMillis = 60_000, firstRetryMillis = 100,
    )

    private suspend fun eventually(condition: suspend () -> Boolean) =
        withTimeout(20_000) { while (!condition()) delay(20) }

    private suspend fun state(id: String) = database.saleOutboxDao().get(id)!!.state

    @Test fun sendsWhatWaitedAtStartAndWhatIsQueuedLater(): Unit = runBlocking {
        queue("first", "A", 1)
        val running = launch { job { sent += it.eventId; RemoteDelivery.Applied("ok") }.run() }
        eventually { state("first") == "ACKNOWLEDGED" }
        queue("second", "A", 2)
        eventually { state("second") == "ACKNOWLEDGED" }
        assertEquals(listOf("first", "second"), sent.toList())
        running.cancelAndJoin()
    }

    @Test fun triesAgainAfterAFailureWithoutANewSale(): Unit = runBlocking {
        queue("flaky", "A", 1)
        var attempts = 0
        val running = launch {
            job { if (++attempts < 3) error("offline"); RemoteDelivery.Applied("ok") }.run()
        }
        eventually { state("flaky") == "ACKNOWLEDGED" }
        assertEquals(3, attempts)
        running.cancelAndJoin()
    }

    @Test fun onlyTheSignedInMerchantsQueueIsSent(): Unit = runBlocking {
        queue("of-a", "A", 1)
        queue("of-c", "C", 2)
        merchant.value = ""
        val running = launch { job { sent += it.merchantId; RemoteDelivery.Applied("ok") }.run() }
        delay(300)
        assertEquals(emptyList<String>(), sent.toList())
        merchant.value = "C"
        eventually { state("of-c") == "ACKNOWLEDGED" }
        assertEquals(listOf("C"), sent.toList())
        assertEquals("PENDING", state("of-a"))
        running.cancelAndJoin()
    }
}
