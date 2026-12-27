package com.trader.core.sync

import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import android.util.Log
import com.trader.core.domain.repository.CashBoxRepository
import com.trader.core.domain.repository.InvoiceItemRepository
import com.trader.core.domain.repository.ReturnRepository
import com.trader.core.domain.repository.StockRepository
import com.trader.core.domain.repository.TransactionRepository
import com.trader.core.util.ConnectivityStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * SyncCoordinator — مُنسِّق المزامنة التلقائية (Fix 3).
 *
 * يستمع لتغييرات حالة الشبكة. عند استعادة الاتصال (false → true)،
 * يُشغِّل syncPendingMovements() و syncPendingItems() لمعالجة أي كتابات معلقة.
 *
 * - Single Responsibility: مسؤول عن التنسيق فقط، لا يعرف شيئاً عن Firebase أو Room مباشرة.
 * - Dependency Inversion: يعتمد على abstractions (interfaces) وليس على implementations.
 * - يجب أن يكون single() في Koin لضمان نسخة واحدة فقط طوال عمر التطبيق.
 */
class SyncCoordinator(
    private val networkMonitor: ConnectivityStatus,
    private val stockRepository: StockRepository,
    private val invoiceItemRepository: InvoiceItemRepository,
    private val cashBoxRepository: CashBoxRepository,
    private val transactionRepository: TransactionRepository,
    private val returnRepository: ReturnRepository? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** Number of queued sales. Corrected boxes, counted stock and moved sales wait until they are sent. */
    private val queued: Flow<Int> = emptyFlow(),
    /** Sends the queued sales now, without the pause after an earlier failure. */
    private val sendQueued: suspend () -> Unit = {},
    /** Something is there that could be sent. */
    private val waiting: Flow<Boolean> = emptyFlow(),
    private val retryMillis: Long = 30_000
) : PendingSync {
    // SupervisorJob: فشل coroutine واحدة لا يُلغي الأخريات

    /**
     * يُشغَّل مرة واحدة عند بدء التطبيق في SalesManagerApp.
     * يراقب الاتصال ويُشغِّل المزامنة تلقائياً عند استعادته.
     */
    fun start() {
        scope.launch {
            networkMonitor.isOnlineFlow
                .distinctUntilChanged()
                .filter { isOnline -> isOnline }  // فقط عند الانتقال offline → online
                .collect {
                    Log.d("SyncCoordinator", "Network restored — syncing pending data")
                    syncAll()
                }
        }
        scope.launch {
            queued.map { it == 0 }.distinctUntilChanged().drop(1).filter { it }.collect { syncAll() }
        }
        // The network can be there before the server is, and then nothing tells that sending works again.
        scope.launch {
            combine(networkMonitor.isOnlineFlow, waiting) { online, some -> online && some }.distinctUntilChanged().collectLatest { retry ->
                while (retry) { delay(retryMillis); syncAll() }
            }
        }
    }

    /**
     * مزامنة جميع البيانات المعلقة.
     * يُستدعى تلقائياً عند استعادة الشبكة، أو يدوياً من أي ViewModel يحتاج "Force Sync".
     * كل مهمة في coroutine مستقلة — فشل إحداهما لا يوقف الأخرى.
     */
    override suspend fun syncAll() {
        scope.launch {
            runCatching { sendQueued() }
                .onFailure { Log.e("SyncCoordinator", "sendQueued failed", it) }
        }
        scope.launch {
            runCatching { stockRepository.syncPendingMovements() }
                .onFailure { Log.e("SyncCoordinator", "syncPendingMovements failed", it) }
        }
        scope.launch {
            runCatching { invoiceItemRepository.syncPendingItems() }
                .onFailure { Log.e("SyncCoordinator", "syncPendingItems failed", it) }
        }
        scope.launch {
            runCatching { cashBoxRepository.syncPendingBoxes() }
                .onFailure { Log.e("SyncCoordinator", "syncPendingBoxes failed", it) }
        }
        scope.launch {
            runCatching { returnRepository?.syncPendingReturns() }
                .onFailure { Log.e("SyncCoordinator", "syncPendingReturns failed", it) }
        }
        scope.launch {
            runCatching { transactionRepository.syncPendingTransactions() }
                .onFailure { Log.e("SyncCoordinator", "syncPendingTransactions failed", it) }
        }
    }
}
