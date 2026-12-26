package com.trader.core.data.local

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.FileStorage
import androidx.datastore.core.InterProcessCoordinator
import androidx.datastore.core.ReadScope
import androidx.datastore.core.Storage
import androidx.datastore.core.StorageConnection
import androidx.datastore.core.WriteScope
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import com.trader.core.data.local.db.desktopDataDirectory
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Same base name as Android's `preferencesDataStore("settings")`. */
const val DESKTOP_SETTINGS_FILE = "settings.preferences_pb"

/**
 * The desktop settings store, next to the database. DataStore allows one active instance per file:
 * create it once per process and share it.
 */
fun createDesktopDataStore(
    file: File = File(desktopDataDirectory(), DESKTOP_SETTINGS_FILE),
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    PatientStorage(FileStorage(PreferencesFileSerializer) { file }), scope = scope,
)

/**
 * Windows neither opens a file that is being replaced nor replaces one that somebody reads, and DataStore passes that on to
 * whoever reads or changes a setting: a page or the synchronization would stop. DataStore itself does both at the same time,
 * so here one waits for the other. Other programs do it too, as an antivirus program that looks at what was just written:
 * for them it is tried again for about three seconds.
 */
internal class PatientStorage<T>(private val storage: Storage<T>) : Storage<T> {
    private val file = Mutex()

    override fun createConnection(): StorageConnection<T> = Connection(storage.createConnection(), file)

    private class Connection<T>(private val real: StorageConnection<T>, private val file: Mutex) : StorageConnection<T> {
        override val coordinator: InterProcessCoordinator get() = real.coordinator
        override suspend fun <R> readScope(block: suspend ReadScope<T>.(locked: Boolean) -> R): R = patiently { real.readScope(block) }
        override suspend fun writeScope(block: suspend WriteScope<T>.() -> Unit) = patiently { real.writeScope(block) }
        override fun close() = real.close()

        private suspend fun <R> patiently(action: suspend () -> R): R {
            for (pause in PAUSES) {
                try {
                    return file.withLock { action() }
                } catch (damaged: CorruptionException) {
                    throw damaged
                } catch (_: IOException) {
                    delay(pause)
                }
            }
            return file.withLock { action() }
        }
    }

    private companion object { val PAUSES = longArrayOf(5, 10, 20, 40, 80, 160, 320, 640, 640, 640, 640) }
}
