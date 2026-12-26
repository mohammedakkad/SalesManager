package com.trader.core.data.local

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.FileStorage
import androidx.datastore.core.ReadScope
import androidx.datastore.core.Storage
import androidx.datastore.core.StorageConnection
import androidx.datastore.core.WriteScope
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

class DesktopDataStoreTest {
    private val root = kotlin.io.path.createTempDirectory("desktop-settings").toFile()
    private val file = File(root, "nested/$DESKTOP_SETTINGS_FILE")
    private val key = stringPreferencesKey("store_name")

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    @Test fun valuesSurviveANewInstanceOnTheSameFile() = runBlocking {
        val first = Job()
        createDesktopDataStore(file, CoroutineScope(Dispatchers.IO + first)).edit { it[key] = "متجري" }
        first.cancelAndJoin() // releases the file
        assertTrue(file.isFile)

        val second = Job()
        assertEquals("متجري", createDesktopDataStore(file, CoroutineScope(Dispatchers.IO + second)).data.first()[key])
        second.cancelAndJoin()
    }

    /** As Windows does while an antivirus program looks at the file. */
    private class Refusing(private val real: Storage<Preferences>, private val refusal: () -> IOException? = { null }) : Storage<Preferences> {
        val refused = AtomicInteger()
        override fun createConnection(): StorageConnection<Preferences> = object : StorageConnection<Preferences> {
            private val connection = real.createConnection()
            override val coordinator get() = connection.coordinator
            override suspend fun <R> readScope(block: suspend ReadScope<Preferences>.(Boolean) -> R): R = counted { connection.readScope(block) }
            override suspend fun writeScope(block: suspend WriteScope<Preferences>.() -> Unit) = counted { connection.writeScope(block) }
            override fun close() = connection.close()
        }

        private suspend fun <R> counted(action: suspend () -> R): R = try {
            refusal()?.let { throw it }
            action()
        } catch (error: IOException) { refused.incrementAndGet(); throw error }
    }

    private fun storage() = FileStorage(PreferencesFileSerializer) { file }

    @Test fun aFileThatIsRefusedForAMomentIsTriedAgain() = runBlocking {
        val job = Job()
        var left = 0
        val storage = Refusing(storage()) { if (left-- > 0) FileNotFoundException("Access is denied") else null }
        val store = PreferenceDataStoreFactory.create(PatientStorage(storage), scope = CoroutineScope(Dispatchers.IO + job))
        left = 3
        assertEquals(null, store.data.first()[key])
        left = 4
        store.edit { it[key] = "متجري" }
        assertEquals(7, storage.refused.get())
        assertEquals("متجري", store.data.first()[key])
        job.cancelAndJoin()
        assertTrue(file.readBytes().isNotEmpty())
    }

    @Test fun aFileThatStaysRefusedIsStillAnErrorAndADamagedOneIsNotReadAgain() = runBlocking {
        for ((error, tries) in listOf(FileNotFoundException("Access is denied") to 12, CorruptionException("damaged") to 1)) {
            val job = Job()
            val storage = Refusing(storage()) { error }
            val store = PreferenceDataStoreFactory.create(PatientStorage(storage), scope = CoroutineScope(Dispatchers.IO + job))
            assertFailsWith<IOException> { store.data.first() }
            assertEquals(tries, storage.refused.get())
            job.cancelAndJoin()
        }
    }

    /** Windows neither opens a file that is being replaced nor replaces one that somebody reads. */
    private class LikeWindows(private val real: Storage<Preferences>) : Storage<Preferences> {
        private val readers = AtomicInteger()
        @Volatile private var replacing = false
        val refused = AtomicInteger()
        private fun refuse(what: String): Nothing { refused.incrementAndGet(); throw IOException(what) }

        override fun createConnection(): StorageConnection<Preferences> = object : StorageConnection<Preferences> {
            private val connection = real.createConnection()
            override val coordinator get() = connection.coordinator
            override suspend fun <R> readScope(block: suspend ReadScope<Preferences>.(Boolean) -> R): R {
                readers.incrementAndGet()
                try { if (replacing) refuse("Access is denied"); delay(1); return connection.readScope(block) } finally { readers.decrementAndGet() }
            }
            override suspend fun writeScope(block: suspend WriteScope<Preferences>.() -> Unit) {
                replacing = true
                try { connection.writeScope { block(); delay(1); if (readers.get() > 0) refuse("Unable to rename") } } finally { replacing = false }
            }
            override fun close() = connection.close()
        }
    }

    /** Six that read all the time would never let the seventh write, however often it tries. */
    @Test fun theProgramNeverReadsAndReplacesTheFileAtTheSameTime() = runBlocking {
        val job = Job()
        val storage = LikeWindows(storage())
        val store = PreferenceDataStoreFactory.create(PatientStorage(storage), scope = CoroutineScope(Dispatchers.IO + job))
        withContext(Dispatchers.IO) {
            val writer = launch { repeat(200) { count -> store.edit { it[key] = "$count" } } }
            repeat(6) { launch { while (writer.isActive) store.data.first() } }
        }
        assertEquals("199", store.data.first()[key])
        assertEquals(0, storage.refused.get())
        job.cancelAndJoin()
    }

    /** The whole program reads the settings while a page changes one. It runs on Windows too, where the file is refused now and then. */
    @Test fun settingsCanBeReadWhileTheyAreWritten() = runBlocking {
        val job = Job()
        val storage = Refusing(storage())
        val store = PreferenceDataStoreFactory.create(PatientStorage(storage), scope = CoroutineScope(Dispatchers.IO + job))
        val counter = intPreferencesKey("counter")
        var reads = 0
        withContext(Dispatchers.IO) {
            val writer = launch { repeat(1_500) { store.edit { it[counter] = (it[counter] ?: 0) + 1 } } }
            val readers = List(6) { async { var seen = 0; while (writer.isActive) { store.data.first(); seen++ }; seen } }
            writer.join()
            reads = readers.awaitAll().sum()
        }
        assertEquals(1_500, store.data.first()[counter])
        println("Settings: 1500 changes, $reads reads, ${storage.refused.get()} times refused by the system")
        job.cancelAndJoin()
    }
}
