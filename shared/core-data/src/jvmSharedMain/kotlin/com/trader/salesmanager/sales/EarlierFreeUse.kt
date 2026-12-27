package com.trader.salesmanager.sales

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** New sales by day that the server remembers of this device and its own journal does not, because its data was cleared. */
class EarlierFreeUse(private val store: DataStore<Preferences>) {
    val days: Flow<Map<String, Int>> = store.data.map { it[DAYS].orEmpty() }.distinctUntilChanged().map(::parse)

    /** True once the server was asked, whatever it remembered. */
    suspend fun isKnown(): Boolean = store.data.first()[DAYS] != null

    suspend fun remember(days: Map<String, Int>) {
        store.edit { it[DAYS] = days.entries.joinToString(",") { (day, count) -> "$day=$count" } }
    }

    private fun parse(text: String) = text.split(',').filter { '=' in it }
        .associate { it.substringBefore('=') to (it.substringAfter('=').toIntOrNull() ?: 0) }

    private companion object { val DAYS = stringPreferencesKey("free_use_earlier") }
}
