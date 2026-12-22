package com.trader.core.data.remote

import com.google.firebase.Timestamp
import java.util.Date

/**
 * Domain models keep time as epoch milliseconds; Firestore keeps [Timestamp]. These are the only conversions.
 * Precision below one millisecond is dropped.
 */
internal fun Timestamp.toEpochMillis(): Long = toDate().time

internal fun Long.toTimestamp(): Timestamp = Timestamp(Date(this))
