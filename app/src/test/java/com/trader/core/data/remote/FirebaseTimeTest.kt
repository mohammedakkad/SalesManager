package com.trader.core.data.remote

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Test

class FirebaseTimeTest {
    @Test fun millisecondsSurviveTheRoundTrip() {
        for (millis in listOf(0L, 1L, 999L, 1_700_000_000_123L, -1L)) assertEquals(millis, millis.toTimestamp().toEpochMillis())
    }
    @Test fun subMillisecondPrecisionIsDropped() {
        assertEquals(1_700_000_000_123L, Timestamp(1_700_000_000, 123_456_000).toEpochMillis())
    }
}
