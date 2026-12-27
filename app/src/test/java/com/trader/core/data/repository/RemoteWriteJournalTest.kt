package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemoteWriteJournalTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file by lazy { PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "journal.preferences_pb") } }
    private var afterRead: suspend () -> Unit = {}
    /** Lets something happen between reading the file and using what was read. */
    private val store = object : DataStore<Preferences> {
        override val data = flow { emit(file.data.first().also { afterRead() }) }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = file.updateData(transform)
    }
    private val journal = RemoteWriteJournal(store)

    @After fun close() = scope.cancel()

    @Test fun aWriteConfirmedWhileTheJournalIsReadIsNotSentAgain(): Unit = runBlocking {
        val entry = journal.begin("B", "customer", 1, "x")
        afterRead = { afterRead = {}; journal.confirm(entry); journal.release(entry) }
        assertEquals(emptyList<Any>(), journal.unsent("B", "customer"))
    }

    @Test fun aFailedWriteIsSentAgainAndOneOnItsWayIsNot(): Unit = runBlocking {
        val failed = journal.begin("B", "customer", 1, "x").also(journal::release)
        journal.begin("B", "customer", 2, "y")
        assertEquals(listOf(failed), journal.unsent("B", "customer"))
        assertTrue(journal.unsent("A", "customer").isEmpty())
    }
}
