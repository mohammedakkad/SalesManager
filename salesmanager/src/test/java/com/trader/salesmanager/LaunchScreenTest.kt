package com.trader.salesmanager

import android.app.Application
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedVectorDrawable
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import com.trader.salesmanager.ui.start.MARK_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LaunchScreenTest {
    @Test fun theLaunchScreenWaitsOnlyForTheRestOfItsMovement() {
        assertEquals(600L, launchMarkTimeLeft(1_000, 900, 1_300))
        assertEquals(0L, launchMarkTimeLeft(1_000, 900, 5_000)) // a slow start: the mark is complete already
        assertEquals(900L, launchMarkTimeLeft(1_000, 900, 0)) // a clock that was changed cannot hold the application
        assertEquals(0L, launchMarkTimeLeft(null, null, 1_300)) // opened from a notification: no icon was shown
    }

    @Test fun theSystemGetsAMovingMarkAsLongAsTheOneOfThePages() {
        for (night in listOf("notnight", "night")) {
            org.robolectric.RuntimeEnvironment.setQualifiers(night)
            val context = ApplicationProvider.getApplicationContext<Application>()
            val themed = ContextThemeWrapper(context, context.resources.getIdentifier("Theme.SalesManager", "style", context.packageName))
            val value = TypedValue()
            assertTrue(night, themed.theme.resolveAttribute(android.R.attr.windowSplashScreenAnimatedIcon, value, true))
            assertEquals(R.drawable.launch_mark, value.resourceId)
            assertTrue(themed.theme.resolveAttribute(android.R.attr.windowSplashScreenAnimationDuration, value, true))
            assertEquals(MARK_MS, value.data)
            val mark = checkNotNull(themed.getDrawable(R.drawable.launch_mark))
            assertTrue(mark is AnimatedVectorDrawable)
            (mark as Animatable).start()
        }
    }
}
