package com.trader.core.data.remote

import kotlinx.coroutines.flow.conflate
import com.trader.core.domain.free.FreeUse
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow

/**
 * A listener on [merchant]'s data. The server has nothing of free use, and an empty list would read as "all of it was
 * deleted", so that listener stays silent instead.
 */
internal fun <T> listenTo(merchant: String, block: suspend ProducerScope<T>.() -> Unit): Flow<T> =
    if (FreeUse.isFree(merchant)) flow { awaitCancellation() } else callbackFlow(block).conflate() // each value is the whole state
