package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import com.trader.core.domain.repository.StoreSettings
import com.trader.core.util.format.AppNumberFormat
import com.trader.core.util.format.DigitSystemPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val STORE_NAME_PREFERENCE = stringPreferencesKey("store_name")
val LAST_BACKUP_AT_PREFERENCE = longPreferencesKey("last_backup_at")

class StoreSettingsImpl(private val store: DataStore<Preferences>) : StoreSettings {
    private val merchantCodeKey = stringPreferencesKey(MERCHANT_CODE_PREFERENCE)

    override val storeName: Flow<String> = store.data.map { it[STORE_NAME_PREFERENCE] ?: "" }
    override val merchantCode: Flow<String> = store.data.map { it[merchantCodeKey] ?: "" }
    override val lastBackupAt: Flow<Long?> = store.data.map { it[LAST_BACKUP_AT_PREFERENCE] }

    override suspend fun setStoreName(name: String) {
        store.edit { it[STORE_NAME_PREFERENCE] = name }
    }

    override suspend fun setDigitSystem(system: AppNumberFormat.DigitSystem) = DigitSystemPreference.set(store, system)
}
