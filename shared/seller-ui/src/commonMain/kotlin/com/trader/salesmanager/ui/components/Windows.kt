package com.trader.salesmanager.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** True beside the side navigation: it already shows the new-sale, support and settings buttons. */
val LocalWideLayout = compositionLocalOf { false }

/**
 * True on a phone held sideways, always beside the navigation: there is width but little height. A page then puts beside each
 * other what stands below each other elsewhere.
 */
val LocalShortWindow = compositionLocalOf { false }

/** From this width on, two parts of a page stand beside each other. */
val TwoPanes = 600.dp

/** The keyboard takes most of a short window: a title line without a search field makes room until it is closed again. */
@Composable
internal fun typesInShortWindow(): Boolean {
    if (!LocalShortWindow.current) return false
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    val typing by remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }
    return typing
}

/** Lists of a short window have two rows beside each other. */
val listColumns: Int @Composable get() = if (LocalShortWindow.current) 2 else 1

/** Between the search field and the list below it. */
val listTop: Dp @Composable get() = if (LocalShortWindow.current) 2.dp else 16.dp

/**
 * What a page says at a glance, and its list. Where there is room the [summary] stands still beside the list, which is
 * [share] times as wide; otherwise it is the first thing in it.
 */
@Composable
fun SummaryAndList(
    summary: @Composable () -> Unit, modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), bottom: Dp = 16.dp,
    share: Float = 1.4f, list: LazyListScope.() -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val beside = maxWidth >= TwoPanes
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LazyColumn(Modifier.weight(share).fillMaxHeight(), state, contentPadding = PaddingValues(bottom = bottom)) {
                if (!beside) item { summary() }
                list()
            }
            if (beside) Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) { summary() }
        }
    }
}

/** The panels of a page: the [second] part stands beside the first where there is room, otherwise below it. */
@Composable
fun PageColumns(padding: PaddingValues, second: @Composable ColumnScope.() -> Unit, first: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
        val gap = Arrangement.spacedBy(16.dp)
        val page = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
        if (maxWidth >= TwoPanes) Row(page, horizontalArrangement = gap) {
            Column(Modifier.weight(1f), verticalArrangement = gap, content = first)
            Column(Modifier.weight(1f), verticalArrangement = gap, content = second)
        } else Column(page, verticalArrangement = gap) {
            first()
            second()
        }
    }
}

/**
 * Panels below each other, in as many columns as are at least [least] wide. Each keeps its column when another one grows:
 * the first goes to the first column, the second to the second, and so on.
 */
@Composable
fun PanelColumns(modifier: Modifier = Modifier, least: Dp = 272.dp, most: Int = 3, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { panels, constraints ->
        val gap = 16.dp.roundToPx()
        val columns = ((constraints.maxWidth + gap) / (least.roundToPx() + gap)).coerceIn(1, most).coerceAtMost(panels.size.coerceAtLeast(1))
        val width = (constraints.maxWidth - gap * (columns - 1)) / columns
        val reached = IntArray(columns)
        val placed = panels.mapIndexed { index, panel ->
            val column = index % columns
            val placeable = panel.measure(Constraints.fixedWidth(width))
            val top = reached[column]
            reached[column] = top + placeable.height + gap
            Triple(placeable, column * (width + gap), top)
        }
        layout(constraints.maxWidth, (reached.max() - gap).coerceIn(constraints.minHeight, constraints.maxHeight)) {
            placed.forEach { (placeable, x, y) -> placeable.placeRelative(x, y) }
        }
    }
}
