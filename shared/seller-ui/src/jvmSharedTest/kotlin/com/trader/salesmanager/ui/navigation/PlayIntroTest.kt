package com.trader.salesmanager.ui.navigation

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayIntroTest {
    private val clock = BroadcastFrameClock()
    private fun frame(millis: Long) = clock.sendFrame(millis * 1_000_000)

    @Test fun aLongFrameDoesNotSkipTheMovement() {
        val intro = mutableFloatStateOf(0f)
        val playing = CoroutineScope(Dispatchers.Unconfined + clock + Job()).launch { playIntro(intro) }
        frame(0)
        frame(2_500) // the first page of a cold start was laid out in between
        assertTrue("jumped to ${intro.floatValue}", intro.floatValue < .05f)
        var at = 2_500L
        while (playing.isActive && at < 10_000) { at += 16; frame(at) }
        assertEquals(900f, (at - 2_500).toFloat(), 40f)
        assertEquals(1f, intro.floatValue, .05f)
    }

    @Test fun itIsCompleteAtOnceWhenTheSystemHasAnimationsOff() {
        val intro = mutableFloatStateOf(0f)
        val off = object : MotionDurationScale { override val scaleFactor = 0f }
        val playing = CoroutineScope(Dispatchers.Unconfined + clock + off + Job()).launch { playIntro(intro) }
        assertTrue(playing.isCompleted)
        assertEquals(1f, intro.floatValue, 0f)
    }
}
