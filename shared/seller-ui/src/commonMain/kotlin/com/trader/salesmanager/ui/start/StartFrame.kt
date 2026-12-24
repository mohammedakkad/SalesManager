package com.trader.salesmanager.ui.start

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.MutableIntState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.theme.Emerald400
import com.trader.salesmanager.ui.theme.Emerald900

/** The green of the start screens, the same in both appearances. The Android launch screen uses it too (themes.xml). */
internal val StartGreen = Emerald900

/** Told by a page how many dark green areas reach under the status bar, so that the host can make its icons light. */
val LocalDarkTop = staticCompositionLocalOf<MutableIntState?> { null }

/** Placed on a page that is dark green at the top. Counted, because two such pages overlap while one replaces the other. */
@Composable
internal fun DarkTop() {
    val dark = LocalDarkTop.current ?: return
    DisposableEffect(dark) {
        dark.intValue++
        onDispose { dark.intValue-- }
    }
}

/**
 * The page behind the start screens: a picture on green, and what to read or do on paper.
 * They stand beside each other in a wide window and above each other on a phone.
 */
@Composable
internal fun StartFrame(picture: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DarkTop()
    BoxWithConstraints(Modifier.fillMaxSize().background(StartGreen)) {
        if (maxWidth >= 720.dp) {
            Row(Modifier.fillMaxSize()) {
                Paper(Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(0.dp), content)
                Box(Modifier.weight(1.1f).fillMaxHeight().safeDrawingPadding().padding(32.dp), contentAlignment = Alignment.Center) { picture() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { picture() }
                Paper(Modifier.fillMaxWidth(), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), content)
            }
        }
    }
}

@Composable
private fun Paper(modifier: Modifier, shape: RoundedCornerShape, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = shape) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 440.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), content = content)
        }
    }
}

/**
 * The application's mark: its rising columns. [draw] makes the ground line and the hatched columns appear, the way
 * unpaid money is shown everywhere, and [fill] fills them, the way it is once it is received.
 * Both run from 0 to 1 and are read only while drawing.
 */
@Composable
internal fun ColumnsMark(draw: () -> Float, fill: () -> Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val heights = floatArrayOf(.38f, .62f, .9f)
        val ground = size.height * .94f
        val line = part(draw(), 0f, .4f)
        drawLine(
            Color.White, Offset(center.x - size.width / 2 * line, ground), Offset(center.x + size.width / 2 * line, ground),
            size.height * .035f, StrokeCap.Round, alpha = if (line > 0f) 1f else 0f
        )
        val width = size.width * .2f
        val gap = (size.width - 3 * width) / 4
        heights.forEachIndexed { index, share ->
            val grown = part(draw(), .2f + .15f * index, .7f + .15f * index)
            val top = ground - size.height * .05f
            val height = (size.height * share - size.height * .05f) * grown
            if (height < 1f) return@forEachIndexed
            val column = Rect(Offset(gap + index * (width + gap), top - height), Size(width, height))
            val shape = Path().apply { addRoundRect(RoundRect(column, CornerRadius(width * .16f))) }
            clipPath(shape) {
                drawRect(Emerald400.copy(alpha = .28f), column.topLeft, column.size)
                val step = width * .26f
                var x = column.left - column.height
                while (x < column.right) {
                    drawLine(Emerald400.copy(alpha = .75f), Offset(x, column.bottom), Offset(x + column.height, column.top), width * .07f)
                    x += step
                }
                val filled = column.height * part(fill(), .2f * index, .6f + .2f * index)
                drawRect(Color.White, Offset(column.left, column.bottom - filled), Size(width, filled))
            }
        }
    }
}

/** The part of a movement between [from] and [to], eased at its end. */
internal fun part(progress: Float, from: Float, to: Float): Float {
    val t = ((progress - from) / (to - from)).coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t) * (1f - t)
}
