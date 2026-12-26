package com.trader.core.data.remote.contract

import com.google.firebase.database.FirebaseDatabase
import com.google.gson.Gson
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.core.data.remote.ChatService
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.remote.ProductFirestoreService
import com.trader.core.data.remote.ValidationResult
import com.trader.core.domain.model.ChatMessage
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.Product
import com.trader.core.domain.model.Transaction
import com.trader.salesmanager.sales.outbox.FirebaseOutboxTransport
import com.trader.salesmanager.sales.outbox.RemoteChange
import com.trader.salesmanager.sales.outbox.RemoteDelivery
import com.trader.salesmanager.sales.outbox.SaleLocalState
import com.trader.salesmanager.sales.outbox.SalePayload
import kotlin.io.path.createTempDirectory
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** The app's own remote classes, running on desktop against the emulators. */
class SellerRemoteContractTest {
    private val sync by lazy { FirebaseSyncService() }
    private val products by lazy { ProductFirestoreService() }

    @BeforeTest fun setUp() {
        Emulator.startSdk(directory)
        Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
        Emulator.reset()
    }

    private fun contract(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) =
        runBlocking { withTimeout(120_000) { block() } }

    @Test fun activationStatusIsReadFromTheServer() = contract {
        assertEquals(ValidationResult.Active, sync.validateCodeDetailed("CODE-A"))
        Emulator.rtdbPut("activation_codes/CODE-MANUAL", "true")
        assertEquals(ValidationResult.Active, sync.validateCodeDetailed("CODE-MANUAL"), "made by hand in the admin application")
        assertEquals("DISABLED", sync.getCodeStatus("CODE-B"))
    }

    @Test fun anotherMerchantsDataCannotBeReadOrWritten() = contract {
        val database = FirebaseDatabase.getInstance()
        assertFails { database.getReference("merchants/CODE-B").get().await() }
        assertFails { database.getReference("merchants/CODE-B/customers/1").setValue("x").await() }
        assertFails { products.fetchAllProducts("CODE-B") }
    }

    @Test fun catalogIsReadAndRemoteChangesArePushed() = contract {
        assertEquals(listOf("Tea"), products.fetchAllProducts("CODE-A").map { it.name })
        assertEquals(listOf(10.0), products.fetchUnitsForProduct("CODE-A", "p1").map { it.quantityInStock })
        val both = async { products.observeProducts("CODE-A").first { it.size == 2 } }
        Emulator.documentPatch("merchants/CODE-A/products/p2", """{"name":{"stringValue":"Coffee"}}""")
        assertEquals(setOf("Tea", "Coffee"), both.await().map { it.name }.toSet())
    }

    @Test fun chatKeepsArabicTextAndMarksItRead() = contract {
        val chat = ChatService()
        chat.sendMessage("CODE-A", ChatMessage(id = "m1", text = "مرحبا", senderId = "s", senderName = "n"))
        assertEquals("مرحبا", chat.getMessages("CODE-A").first { it.isNotEmpty() }.single().text)
        chat.markAllAsRead("CODE-A", listOf("m1"))
        assertTrue(chat.getMessages("CODE-A").first { it.singleOrNull()?.isRead == true }.single().isRead)
    }

    @Test fun aSaleIsDeliveredOnceAndAStaleOneConflicts() = contract {
        val transport = FirebaseOutboxTransport()
        val sale = mapOf("id" to 77, "amount" to 5.5)
        val event = event("e1", 1, listOf(
            RemoteChange("RTDB", "transactions/77", null, sale),
            RemoteChange("FIRESTORE", "products/p1/units/u1", mapOf("quantityInStock" to 10.0), mapOf("quantityInStock" to 9.0)),
        ))
        assertIs<RemoteDelivery.Applied>(transport.deliver(event))
        assertIs<RemoteDelivery.Applied>(transport.deliver(event))
        assertEquals(9.0, products.getRemoteQuantity("CODE-A", "u1", "p1"))
        assertEquals("5.5", Emulator.rtdb("merchants/CODE-A/transactions/77/amount"))
        val stale = event("e2", 2, listOf(RemoteChange("RTDB", "transactions/77", mapOf("amount" to 1), sale)))
        assertIs<RemoteDelivery.Conflict>(transport.deliver(stale))
    }

    @Test fun writesMadeWithoutNetworkArriveAfterItReturnsAndListenersCatchUp() = contract {
        val names = products.observeProducts("CODE-A")
        names.first { it.isNotEmpty() }
        FirebaseDatabase.getInstance().getReference("merchants/CODE-A/customers").get().await()
        Emulator.rtdbRelay.cut(); Emulator.firestoreRelay.cut()

        val customer = async { sync.pushCustomer("CODE-A", Customer(id = 50, name = "offline", phone = "")) }
        assertEquals(null, withTimeoutOrNull(1_000) { customer.await() }, "A push must wait for the server")
        assertEquals(null, withTimeoutOrNull(3_000) {
            sync.pushTransaction("CODE-A", Transaction(id = 51, customerId = 1, amount = 1.0, isPaid = true))
        }, "An awaited write must not report success without a server")
        val upload = async { products.uploadProduct("CODE-A", Product(id = "off", name = "offline-p", merchantId = "CODE-A")) }
        names.first { list -> list.any { it.name == "offline-p" } }
        Emulator.documentPatch("merchants/CODE-A/products/p3", """{"name":{"stringValue":"other-device"}}""")

        Emulator.rtdbRelay.restore(); Emulator.firestoreRelay.restore()
        upload.await()
        customer.await()
        names.first { list -> list.any { it.name == "other-device" } }
        eventually { "offline" in Emulator.rtdb("merchants/CODE-A/customers/50") }
        eventually { Emulator.rtdb("merchants/CODE-A/transactions/51") != "null" }
        eventually { "offline-p" in Emulator.document("merchants/CODE-A/products/off") }
    }

    private fun event(id: String, revision: Long, changes: List<RemoteChange>) = SaleOutboxEntity(
        eventId = id, operationId = "op$id", merchantId = "CODE-A", aggregateId = 77, aggregateRevision = revision,
        eventType = "CREATE", payloadVersion = 1, createdAt = 1, updatedAt = 1,
        payload = Gson().toJson(SalePayload(changes = changes, local = SaleLocalState(
            null, emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))),
    )

    private companion object {
        val directory = createTempDirectory("firebase-contract").toFile()
    }
}

internal suspend fun eventually(millis: Long = 60_000, condition: () -> Boolean) =
    withTimeout(millis) { while (!condition()) kotlinx.coroutines.delay(200) }
