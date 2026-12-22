package com.trader.salesmanager.desktop

import androidx.datastore.preferences.core.longPreferencesKey
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.openDesktopDatabase
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class BackgroundJobsTest {
    @Test fun withoutFirebaseTheReminderStillRunsAndStopsWithTheApplication(): Unit = runBlocking {
        val root = createTempDirectory("desktop-jobs").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val database = openDesktopDatabase(File(root, "shop.db"))
        try {
            val store = createDesktopDataStore(File(root, "settings.preferences_pb"), scope)
            val jobs = launch { runBackgroundJobs(database, store, firebaseStarted = false) { _, _ -> } }
            withTimeout(20_000) { store.data.first { it[longPreferencesKey("debt_reminder_last_run")] != null } }
            jobs.cancelAndJoin()
        } finally {
            scope.cancel(); database.close(); root.deleteRecursively()
        }
    }
}
