package com.trader.salesmanager.desktop

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.background.DesktopDebtReminderJob
import com.trader.core.data.background.DesktopLowStockJob
import com.trader.core.data.background.DesktopNotifier
import com.trader.core.data.background.DesktopOutboxJob
import com.trader.core.data.background.DesktopStatusJob
import com.trader.core.data.local.db.AppDatabase
import com.trader.core.data.remote.FirebaseSyncService
import com.trader.core.data.repository.ActivationState
import com.trader.core.domain.free.FreeRegistration
import com.trader.core.domain.repository.ChatRepository
import com.trader.core.sync.GlobalSyncState
import com.trader.core.sync.SyncCoordinator
import com.trader.core.sync.SyncStatusSource
import com.trader.core.util.format.DigitSystemPreference
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import org.koin.core.Koin

/**
 * The desktop counterpart of the Android WorkManager jobs and notifications; runs until cancelled. A failing job does
 * not stop the others. Without the [graph] (a build without Firebase) only the reminders from local data run.
 */
suspend fun runBackgroundJobs(
    database: AppDatabase,
    store: DataStore<Preferences>,
    graph: Koin?,
    notifier: DesktopNotifier,
): Unit = withContext(Dispatchers.IO) {
    supervisorScope {
        launch { store.data.collect { DigitSystemPreference.apply(it) } }
        launch { DesktopDebtReminderJob(database, store, notifier).run() }
        if (graph == null) return@supervisorScope
        val activation = ActivationState(store)
        graph.get<SyncCoordinator>().start()
        launch { DesktopLowStockJob(graph.get(), graph.get(), store, notifier).run() }
        launch { DesktopStatusJob(activation, graph.get<FirebaseSyncService>(), notifier).run() }
        launch { DesktopOutboxJob(graph.get<OutboxDispatcher>(), activation.observeCode(), database.saleOutboxDao().observeLatestSequence()).run() }
        launch { notifyAboutChat(activation.observeCode(), graph.get<ChatRepository>(), notifier) }
        launch { graph.get<DesktopUpdates>().run(store, notifier) }
        launch { graph.get<FreeRegistration>().run() }
        launch { notifyAboutFailedSync(graph.get<SyncStatusSource>().globalSyncState, notifier) }
    }
}

/** Tells about messages that arrive while the application runs; those already waiting have their badge. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun notifyAboutChat(merchant: Flow<String>, chat: ChatRepository, notifier: DesktopNotifier) {
    var known: Pair<String, Int>? = null
    merchant.flatMapLatest { code ->
        if (code.isBlank()) emptyFlow()
        else chat.getUnreadCount(code, excludeSenderId = code).map { code to it }.catch { }
    }.collect { (code, unread) ->
        val before = known?.takeIf { it.first == code }?.second
        if (before != null && unread > before) notifier.notify("رسالة جديدة", "لديك رسالة من الدعم الفني")
        known = code to unread
    }
}

/** Tells once when changes could not be sent, and again only after they had been. */
internal suspend fun notifyAboutFailedSync(state: Flow<GlobalSyncState>, notifier: DesktopNotifier) =
    state.map { it is GlobalSyncState.Failed }.distinctUntilChanged().collect { failed ->
        if (failed) notifier.notify("تعذّرت المزامنة", "بعض التغييرات لم تُرسل بعد. افتح حالة المزامنة في الرئيسية.")
    }
