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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.theme.Emerald500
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
        val low = maxHeight < 480.dp
        if (maxWidth >= if (low) 520.dp else 720.dp) {
            Row(Modifier.fillMaxSize()) {
                Paper(Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(0.dp), content)
                Box(Modifier.weight(1.1f).fillMaxHeight().safeDrawingPadding().padding(if (low) 16.dp else 32.dp), contentAlignment = Alignment.Center) { picture() }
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

/** The movement of the mark, on every platform: Android's launch screen plays the same one (drawable/launch_mark.xml). */
const val MARK_MS = 900

/**
 * The application's mark, the same as its icon: a receipt that comes out of the printer ([print]), with the rising
 * columns of what was sold. A column is hatched, the way unpaid money is shown everywhere, until it is filled ([fill]).
 * Both run from 0 to 1 and are read only while drawing. The receipt fills the height of a square.
 */
@Composable
internal fun ReceiptMark(print: () -> Float, fill: () -> Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 50f // the receipt is 42 wide and 50 high
        translate(center.x - 21 * unit, center.y - 25 * unit) {
            scale(unit, unit, Offset.Zero) {
                clipRect(0f, 0f, 42f, 50f) {
                    translate(top = 50f * (1f - part(print(), 0f, .5f))) {
                        drawPath(ReceiptPaper, Color.White)
                        repeat(3) { index -> column(index, part(print(), .35f + .12f * index, .74f + .13f * index), fill()) }
                    }
                }
            }
        }
    }
}

private val MarkLight = Color(0xFF2DB892)

private val ReceiptPaper = Path().apply {
    moveTo(6f, 0f); lineTo(36f, 0f); quadraticTo(42f, 0f, 42f, 6f); lineTo(42f, 46f)
    for (tooth in 4 downTo 1) quadraticTo(10.5f * tooth - 5.25f, 54f, 10.5f * (tooth - 1), 46f)
    lineTo(0f, 6f); quadraticTo(0f, 0f, 6f, 0f); close()
}

private fun DrawScope.column(index: Int, grown: Float, fill: Float) {
    if (grown <= 0f) return
    val height = (11f + 9.5f * index) * grown
    val frame = Rect(Offset(7f + 10f * index, 38f - height), Size(8f, height))
    val corner = CornerRadius(minOf(2f, height))
    val shape = Path().apply { addRoundRect(RoundRect(frame, topLeft = corner, topRight = corner)) }
    val color = if (index == 2) MarkLight else Emerald500
    clipPath(shape) {
        drawRect(color.copy(alpha = .22f), frame.topLeft, frame.size)
        if (fill < 1f) {
            var x = frame.left - frame.height
            while (x < frame.right) {
                drawLine(color, Offset(x, frame.bottom), Offset(x + frame.height, frame.top), .7f)
                x += 2.4f
            }
        }
        val filled = frame.height * fill
        drawRect(color, Offset(frame.left, frame.bottom - filled), Size(frame.width, filled))
    }
}

/** The part of a movement between [from] and [to], eased at its end. */
internal fun part(progress: Float, from: Float, to: Float): Float {
    val t = ((progress - from) / (to - from)).coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t) * (1f - t)
}
