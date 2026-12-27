package com.trader.salesmanager.desktop

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import kotlinx.coroutines.flow.first

internal const val MIN_WINDOW_WIDTH = 420
internal const val MIN_WINDOW_HEIGHT = 600

/** Remembers the size and place of the window. A place on a screen that is no longer connected is forgotten. */
class WindowMemory(private val store: DataStore<Preferences>, private val screens: () -> List<Rectangle> = ::connectedScreens) {
    suspend fun restore(): WindowState {
        val saved = store.data.first()[WINDOW]?.split(',')?.map { it.toIntOrNull() ?: return default() }
        if (saved?.size != 5) return default()
        val (x, y, width, height, maximized) = saved
        val bounds = Rectangle(x, y, maxOf(width, MIN_WINDOW_WIDTH), maxOf(height, MIN_WINDOW_HEIGHT))
        // The title bar must be reachable.
        val visible = screens().any { it.intersection(Rectangle(bounds.x, bounds.y, bounds.width, 30)).let { part -> part.width >= 100 && part.height >= 10 } }
        return WindowState(
            placement = if (maximized == 1) WindowPlacement.Maximized else WindowPlacement.Floating,
            position = if (visible) WindowPosition(bounds.x.dp, bounds.y.dp) else WindowPosition(Alignment.Center),
            size = DpSize(bounds.width.dp, bounds.height.dp)
        )
    }

    suspend fun save(state: WindowState) {
        val position = state.position
        if (state.isMinimized || !position.isSpecified) return
        val maximized = state.placement != WindowPlacement.Floating
        store.edit {
            // Maximized, the numbers are the screen's: keep those of the normal window.
            val normal = it[WINDOW]?.split(',')?.take(4)
            val bounds = if (maximized && normal?.size == 4) normal
            else listOf(position.x.value, position.y.value, state.size.width.value, state.size.height.value).map { v -> v.toInt().toString() }
            it[WINDOW] = (bounds + if (maximized) "1" else "0").joinToString(",")
        }
    }

    private fun default() = WindowState(position = WindowPosition(Alignment.Center), size = DpSize(900.dp, 760.dp))

    private companion object {
        val WINDOW = stringPreferencesKey("desktop_window")
    }
}

private fun connectedScreens(): List<Rectangle> =
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration.bounds }
