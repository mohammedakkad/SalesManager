package com.trader.core.data.repository

import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.CancellationException
import android.util.Log
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Takes over every list of the server. [receive] answers whether something in the list had to wait, for example for a
 * queued sale of this device. The server sends no list twice, so the same one is looked at again whenever [again] says that
 * something changed here, and after [undone] in any case.
 */
internal suspend fun <T> Flow<List<T>>.receiveEach(again: Flow<*>, undone: Flow<*> = emptyFlow<Unit>(), receive: suspend (List<T>) -> Boolean): Unit = coroutineScope {
    val oneAtATime = Mutex()
    var last: List<T>? = null
    var left: List<T>? = null
    // A list that cannot be written must not end the listening: that would last until the application is started again.
    suspend fun look(list: List<T>) = try {
        receive(list)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.e("Receiving", "A list could not be taken over", error)
        true
    }
    val looking = launch {
        again.collect {
            oneAtATime.withLock { left?.let { list -> if (!look(list)) left = null } }
            delay(PAUSE_MILLIS) // a long queue changes several times for every sale
        }
    }
    val restoring = launch {
        undone.collect { oneAtATime.withLock { last?.let { list -> left = list.takeIf { look(it) } } } }
    }
    collect { list -> oneAtATime.withLock { last = list; left = list.takeIf { look(it) } } }
    looking.cancel()
    restoring.cancel()
}

private const val PAUSE_MILLIS = 300L
