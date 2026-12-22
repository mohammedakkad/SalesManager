package com.trader.core.domain.repository

import kotlinx.coroutines.flow.Flow

/** The stored light or dark appearance. */
interface ThemeSettings {
    /** Emits only after the stored value was read, so that no frame is drawn in the wrong appearance. */
    val darkMode: Flow<Boolean>
    suspend fun setDarkMode(dark: Boolean)
}
