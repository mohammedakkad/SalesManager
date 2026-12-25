package com.trader.core.data.remote

import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.trader.core.data.local.entity.SaleOutboxEntity
import com.trader.core.data.repository.MerchantStatusRepositoryImpl
import com.trader.core.data.repository.SessionRepositoryImpl
import com.trader.core.domain.free.FreeUse
import com.trader.core.domain.model.*
import com.trader.core.domain.repository.ChatRepository
import com.trader.salesmanager.sales.outbox.FirebaseOutboxTransport
import com.trader.salesmanager.sales.outbox.RemoteDelivery
import io.mockk.*
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import kotlin.coroutines.Continuation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/** Free use must never reach the server: every call of every remote, so a new one cannot be forgotten. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FreeUseRemoteTest {
    // Strict: whatever is asked of Firebase fails the test.
    private val realtime = mockk<FirebaseDatabase>()
    private val firestore = mockk<FirebaseFirestore>()

    @Before fun setup() {
        mockkStatic(FirebaseDatabase::class, FirebaseFirestore::class)
        every { FirebaseDatabase.getInstance() } returns realtime
        every { FirebaseFirestore.getInstance() } returns firestore
    }
    @After fun cleanup() = unmockkStatic(FirebaseDatabase::class, FirebaseFirestore::class)

    /** Something of each type that a call can take; the merchant is always the first text. */
    private fun argument(type: Class<*>): Any = when (type) {
        String::class.java -> "id"
        Long::class.java -> 1L
        Double::class.java -> 1.0
        List::class.java -> listOf(mockk<InvoiceItem>(relaxed = true))
        else -> io.mockk.MockKGateway.implementation().mockFactory.mockk(type.kotlin, null, true, emptyArray(), true)
    }

    private suspend fun call(target: Any, method: Method): Any? = suspendCoroutineUninterceptedOrReturn { continuation ->
        val types = method.parameterTypes
        val arguments = types.mapIndexed { index, type ->
            when {
                index == 0 -> FreeUse.MERCHANT
                type == Continuation::class.java -> continuation
                else -> argument(type)
            }
        }
        try { method.invoke(target, *arguments.toTypedArray()) }
        catch (failed: InvocationTargetException) { throw AssertionError("${method.name} reached the server", failed.targetException) }
    }

    private fun everyCallStaysHere(target: Any, contract: Class<*>, except: Set<String> = emptySet()) = runTest {
        val calls = contract.declaredMethods.filter { !it.isSynthetic && it.name !in except }
        assertTrue(calls.isNotEmpty())
        for (method in calls) {
            val answer = call(target, method)
            if (answer is Flow<*>) {
                // "Nothing there" would delete what is on the device, so a listener has nothing to say at all.
                val heard = mutableListOf<Any?>()
                val job = answer.onEach { heard += it }.launchIn(this)
                runCurrent()
                assertTrue("${method.name} said $heard", heard.isEmpty() && job.isActive)
                job.cancel()
            }
        }
        verify { realtime wasNot Called; firestore wasNot Called }
    }

    @Test fun merchantData() = everyCallStaysHere(FirebaseSyncService(), SyncRemote::class.java)
    @Test fun products() = everyCallStaysHere(ProductFirestoreService(), ProductRemote::class.java)
    @Test fun activation() = everyCallStaysHere(FirebaseSyncService(), ActivationRemote::class.java)

    @Test fun theReservedCodeIsNoCodeToSignInWithAndNobodyCanCloseIt() = runTest {
        val service = FirebaseSyncService()
        assertEquals(ValidationResult.NotFound, service.validateCodeDetailed(FreeUse.MERCHANT))
        assertFalse(service.validateCode(FreeUse.MERCHANT))
        assertEquals("ACTIVE", service.getCodeStatus(FreeUse.MERCHANT))
        val status = MerchantStatusRepositoryImpl()
        assertEquals(MerchantStatus.ACTIVE, status.observeMerchantStatus(FreeUse.MERCHANT).first())
        assertNull(status.observeExpiryDays(FreeUse.MERCHANT).first())
        SessionRepositoryImpl(mockk(relaxed = true)).revoke(FreeUse.MERCHANT, "s")
        verify { realtime wasNot Called; firestore wasNot Called }
    }

    @Test fun supportIsEmptyAndRefusesAMessage() = runTest {
        val chat = ChatService()
        assertEquals(emptyList<ChatMessage>(), chat.getMessages(FreeUse.MERCHANT).first())
        assertEquals(0, chat.getUnreadCount(FreeUse.MERCHANT, "id").first())
        assertTrue(runCatching { chat.sendMessage(FreeUse.MERCHANT, mockk(relaxed = true)) }.exceptionOrNull() is IllegalArgumentException)
        for (method in ChatRepository::class.java.declaredMethods.filter { it.name.startsWith("mark") || it.name in setOf("editMessage", "deleteMessage") })
            call(chat, method)
        verify { firestore wasNot Called }
    }

    @Test fun aSaleIsDoneOnceItIsWrittenHere() = runTest {
        val event = mockk<SaleOutboxEntity> { every { merchantId } returns FreeUse.MERCHANT }
        assertTrue(FirebaseOutboxTransport().deliver(event) is RemoteDelivery.Applied)
        verify { realtime wasNot Called; firestore wasNot Called }
    }
}
