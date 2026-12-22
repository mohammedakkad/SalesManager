package com.trader.core.data.background

import com.trader.salesmanager.sales.outbox.DrainResult
import com.trader.salesmanager.sales.outbox.OutboxDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What SaleOutboxWorker and SaleOutboxLifecycle do on Android, while the desktop application runs: send the
 * signed-in merchant's queued sales at start, when a sale is queued, after a failure with a growing delay, and
 * every 15 minutes.
 */
class DesktopOutboxJob(
    private val dispatcher: OutboxDispatcher,
    private val merchant: Flow<String>,
    private val queued: Flow<Long>,
    private val periodMillis: Long = 15 * 60_000L,
    private val firstRetryMillis: Long = 30_000L,
    private val longestRetryMillis: Long = 5 * 60 * 60_000L,
) {
    suspend fun run(): Unit = merchant.distinctUntilChanged().collectLatest { code ->
        if (code.isBlank()) return@collectLatest
        coroutineScope {
            val wake = Channel<Unit>(Channel.CONFLATED)
            // The first value arrives at once and starts the first attempt.
            launch { queued.distinctUntilChanged().collect { wake.trySend(Unit) } }
            wake.receive()
            var retry = firstRetryMillis
            while (true) {
                val result = try {
                    dispatcher.drain(code)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DrainResult.RETRY
                }
                val wait = if (result == DrainResult.RETRY) retry else periodMillis
                retry = if (result == DrainResult.RETRY) minOf(retry * 2, longestRetryMillis) else firstRetryMillis
                withTimeoutOrNull(wait) { wake.receive() }
            }
        }
    }
}
