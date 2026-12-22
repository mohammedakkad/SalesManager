package com.trader.core.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.trader.core.data.local.db.desktopDataDirectory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Same base name as Android's `preferencesDataStore("settings")`. */
const val DESKTOP_SETTINGS_FILE = "settings.preferences_pb"

/**
 * The desktop settings store, next to the database. DataStore allows one active instance per file:
 * create it once per process and share it.
 */
fun createDesktopDataStore(
    file: File = File(desktopDataDirectory(), DESKTOP_SETTINGS_FILE),
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
