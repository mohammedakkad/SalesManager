package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.trader.core.domain.repository.WelcomeSettings
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

private val WELCOME_SHOWN = booleanPreferencesKey("welcome_shown")

class WelcomeSettingsImpl(private val store: DataStore<Preferences>) : WelcomeSettings {
    // An unreadable file must not keep anyone away from signing in: the pages are left out.
    override suspend fun wasShown(): Boolean =
        store.data.map { it[WELCOME_SHOWN] == true }.catch { emit(true) }.firstOrNull() ?: true

    override suspend fun setShown() {
        store.edit { it[WELCOME_SHOWN] = true }
    }
}
