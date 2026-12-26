package com.trader.core.data.remote

import java.io.IOException
import kotlinx.coroutines.withTimeoutOrNull

/** One row. */
internal const val ANSWER_MILLIS = 20_000L
/** A whole list of a large shop on a slow connection. */
internal const val LIST_MILLIS = 90_000L

/**
 * A request may not wait for ever: a write holds back the queued sales (SendingOrder), and the Realtime Database forgets
 * a get() whose connection breaks before the answer, so that it never ends. Without an answer it fails like any other
 * request, and what was to be sent stays marked as waiting.
 */
internal suspend fun <T> answered(millis: Long = ANSWER_MILLIS, request: suspend () -> T): T =
    (withTimeoutOrNull(millis) { listOf(request()) } ?: throw IOException("No answer from the server")).single()
