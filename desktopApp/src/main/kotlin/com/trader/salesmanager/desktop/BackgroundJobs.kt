package com.trader.salesmanager.desktop

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.background.DesktopDebtReminderJob
import com.trader.core.data.background.DesktopNotifier
import com.trader.core.data.background.DesktopOutboxJob
import com.trader.core.data.background.DesktopStatusJob
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.repository.ActivationState
import com.trader.salesmanager.sales.outbox.FirebaseOutboxTransport
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

/**
 * The desktop counterpart of the Android WorkManager jobs; runs until cancelled. A failing job does not stop
 * the others. Sending and the status check need Firebase and a signed-in merchant.
 */
suspend fun runBackgroundJobs(
    database: AppDatabase,
    store: DataStore<Preferences>,
    firebaseStarted: Boolean,
    notifier: DesktopNotifier,
): Unit = withContext(Dispatchers.IO) {
    supervisorScope {
        launch { DesktopDebtReminderJob(database, store, notifier).run() }
        if (!firebaseStarted) return@supervisorScope
        val activation = ActivationState(store)
        launch { DesktopStatusJob(activation, FirebaseSyncService(), notifier).run() }
        launch {
            val dispatcher = OutboxDispatcher(database, FirebaseOutboxTransport(), activation.observeCode(), activation::currentCode)
            DesktopOutboxJob(dispatcher, activation.observeCode(), database.saleOutboxDao().observeLatestSequence()).run()
        }
    }
}
