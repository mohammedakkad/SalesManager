package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import com.trader.core.domain.repository.ConfirmedAccount
import kotlinx.coroutines.flow.first

/**
 * Kept in the settings file beside the sign-in. It is written for one merchant and expires, so an account that never
 * meets the server again does not stay open for ever.
 */
class ConfirmedAccountImpl(private val store: DataStore<Preferences>, private val now: () -> Long) : ConfirmedAccount {

    override suspend fun isConfirmed(): Boolean {
        val preferences = store.data.first()
        val code = signedIn(preferences)
        // A clock that was set back gives a negative age: not recent either.
        return code.isNotEmpty() && preferences[CONFIRMED_CODE] == code && now() - (preferences[CONFIRMED_AT] ?: 0L) in 0..VALID_FOR
    }

    override suspend fun confirm(code: String) {
        store.edit {
            if (code.isNotEmpty() && signedIn(it) == code) {
                it[CONFIRMED_CODE] = code
                it[CONFIRMED_AT] = now()
            }
        }
    }

    override suspend fun forget() {
        store.edit { it.remove(CONFIRMED_CODE); it.remove(CONFIRMED_AT) }
    }

    private fun signedIn(preferences: Preferences) = if (preferences[ACTIVATED] == true) preferences[CODE].orEmpty() else ""

    companion object {
        const val VALID_FOR = 7 * 24 * 60 * 60 * 1000L

        private val ACTIVATED = booleanPreferencesKey("is_activated")
        private val CODE = stringPreferencesKey(MERCHANT_CODE_PREFERENCE)
        private val CONFIRMED_CODE = stringPreferencesKey("confirmed_merchant_code")
        private val CONFIRMED_AT = longPreferencesKey("confirmed_merchant_at")
    }
}
