package com.trader.salesmanager

import android.app.Activity
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.MutableIntState

/** Android 12 and later play the moving mark themselves (drawable/launch_mark.xml), so the first page does not repeat it. */
val systemPlaysLaunchMark = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * The system would remove its launch screen with the first drawn frame, in the middle of the movement. It is kept until
 * the mark is complete, while the page behind it loads, and then fades. Without an icon it goes at once.
 */
@RequiresApi(Build.VERSION_CODES.S)
internal fun Activity.letLaunchMarkFinish(darkTop: MutableIntState) {
    splashScreen.setOnExitAnimationListener { launch ->
        darkTop.intValue++ // the launch screen is dark green under the icons of the status bar
        launch.animate().alpha(0f)
            .setStartDelay(launchMarkTimeLeft(launch.iconAnimationStart?.toEpochMilli(), launch.iconAnimationDuration?.toMillis(), System.currentTimeMillis()))
            .setDuration(200)
            .withEndAction { launch.remove(); darkTop.intValue-- }
            .start()
    }
}

internal fun launchMarkTimeLeft(startedAt: Long?, duration: Long?, now: Long): Long {
    if (startedAt == null || duration == null) return 0
    return (startedAt + duration - now).coerceIn(0, duration)
}
