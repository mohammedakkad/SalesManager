package com.trader.core.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.domain.model.Customer
import com.trader.core.domain.model.SyncStatus
import com.trader.core.domain.repository.ActivationRepository
import io.mockk.*
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ADR-0002 condition 2: a row is synced only when the server said so, and only its own merchant resends it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RemoteCustomerWriteTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var db: AppDatabase
    private lateinit var journal: RemoteWriteJournal
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scopes = mutableListOf<CoroutineScope>()

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        val file = File(folder.root, "journal.preferences_pb")
        journal = RemoteWriteJournal(PreferenceDataStoreFactory.create(scope = storeScope) { file })
    }

    @After fun close() {
        scopes.forEach { it.cancel() }
        storeScope.cancel()
        db.close()
    }

    /** One run of the app with one merchant signed in. [server] completes when the server confirms a write. */
    private inner class Run(val merchant: String, server: CompletableDeferred<Unit>) {
        // Written by the sync threads while the test reads them.
        val pushed = CopyOnWriteArrayList<Pair<String, String>>()
        val deleted = CopyOnWriteArrayList<Pair<String, Long>>()
        private val sync = mockk<FirebaseSyncService> {
            every { observeCustomers(any()) } returns emptyFlow()
            coEvery { pushCustomer(any(), any()) } coAnswers {
                pushed += firstArg<String>() to secondArg<Customer>().name
                server.await()
            }
            coEvery { deleteCustomer(any(), any()) } coAnswers {
                deleted += firstArg<String>() to secondArg<Long>()
                server.await()
            }
        }
        private val activation = mockk<ActivationRepository> {
            every { observeMerchantCode() } returns MutableStateFlow(merchant)
            coEvery { getMerchantCode() } returns merchant
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val repository = CustomerRepositoryImpl(db.customerDao(), db.transactionDao(), sync, activation, scope, journal)
    }

    private val confirmed get() = CompletableDeferred(Unit)
    private val offline get() = CompletableDeferred<Unit>()

    private suspend fun status(id: Long) = db.customerDao().getCustomerById(id)!!.syncStatus
    private suspend fun eventually(condition: suspend () -> Boolean) =
        withTimeout(10_000) { while (!condition()) delay(20) }

    @Test fun aCustomerStaysPendingUntilTheServerConfirms(): Unit = runBlocking {
        val server = offline
        val run = Run("A", server)
        val id = run.repository.insertCustomer(Customer(name = "Ali"))
        eventually { run.pushed.isNotEmpty() }
        assertEquals(SyncStatus.PENDING.name, status(id))
        server.complete(Unit)
        eventually { status(id) == SyncStatus.SYNCED.name }
        assertTrue(journal.pending("A", "customer").isEmpty())
    }

    @Test fun anUnconfirmedWriteIsSentAgainOnTheNextRunOfTheSameMerchant(): Unit = runBlocking {
        val first = Run("A", offline)
        val id = first.repository.insertCustomer(Customer(name = "Ali"))
        eventually { first.pushed.isNotEmpty() }
        first.scope.coroutineContext.job.cancelAndJoin() // the app is closed before the server answered

        val second = Run("A", confirmed)
        eventually { status(id) == SyncStatus.SYNCED.name }
        assertEquals(listOf("A" to "Ali"), second.pushed)
    }

    @Test fun anotherMerchantNeverSendsIt(): Unit = runBlocking {
        val first = Run("A", offline)
        val id = first.repository.insertCustomer(Customer(name = "Ali"))
        eventually { first.pushed.isNotEmpty() }
        first.scope.coroutineContext.job.cancelAndJoin()

        val other = Run("B", confirmed)
        val own = other.repository.insertCustomer(Customer(name = "Badr"))
        eventually { status(own) == SyncStatus.SYNCED.name }
        delay(300)
        assertEquals(listOf("B" to "Badr"), other.pushed)
        assertEquals(SyncStatus.PENDING.name, status(id))
        assertEquals(1, journal.pending("A", "customer").size)
    }

    @Test fun anUnconfirmedDeleteIsSentAgain(): Unit = runBlocking {
        val server = offline
        val first = Run("A", server)
        val id = first.repository.insertCustomer(Customer(name = "Ali"))
        eventually { first.pushed.isNotEmpty() }
        first.repository.deleteCustomer(Customer(id = id, name = "Ali"))
        eventually { first.deleted.isNotEmpty() }
        first.scope.coroutineContext.job.cancelAndJoin()

        val second = Run("A", confirmed)
        eventually { second.deleted == listOf("A" to id) && journal.pending("A", "customer").isEmpty() }
        assertTrue(second.pushed.isEmpty())
    }

    @Test fun aLaterEditIsNotMarkedSyncedByAnEarlierConfirmation(): Unit = runBlocking {
        val first = journal.begin("A", "customer", 1, "v1")
        val second = journal.begin("A", "customer", 1, "v2")
        assertFalse(journal.confirm(first))
        assertEquals(listOf(second), journal.pending("A", "customer"))
        assertTrue(journal.confirm(second))
    }
}
