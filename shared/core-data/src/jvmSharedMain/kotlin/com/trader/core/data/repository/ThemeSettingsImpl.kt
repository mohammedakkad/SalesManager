package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.trader.core.domain.repository.ThemeSettings
import com.trader.core.util.format.DigitSystemPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

val DARK_MODE_PREFERENCE = booleanPreferencesKey("dark_mode")

class ThemeSettingsImpl(private val store: DataStore<Preferences>) : ThemeSettings {
    override val darkMode: Flow<Boolean> = store.data
        // Apply the digit setting before the first themed frame so numbers never flip style.
        .onEach { DigitSystemPreference.apply(it) }
        .map { it[DARK_MODE_PREFERENCE] == true }
        // خطأ القراءة يعود للمظهر الفاتح الافتراضي بدل إيقاف التطبيق.
        .catch { emit(false) }

    override suspend fun setDarkMode(dark: Boolean) {
        store.edit { it[DARK_MODE_PREFERENCE] = dark }
    }
}
