package com.trader.salesmanager.sales.outbox

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.domain.model.randomUuidString
import kotlinx.coroutines.flow.first

/** Tells the devices of a shop apart. Random: it says nothing about the device or the merchant. */
class Installation(private val store: DataStore<Preferences>) {
    @Volatile private var known: String? = null

    suspend fun id(): String = known ?: (store.data.first()[KEY] ?: store.edit { if (it[KEY] == null) it[KEY] = randomUuidString() }[KEY]!!).also { known = it }

    private companion object { val KEY = stringPreferencesKey("installation_id") }
}
