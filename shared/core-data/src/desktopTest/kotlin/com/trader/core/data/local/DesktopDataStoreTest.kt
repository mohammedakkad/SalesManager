package com.trader.core.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class DesktopDataStoreTest {
    private val root = kotlin.io.path.createTempDirectory("desktop-settings").toFile()
    private val file = File(root, "nested/$DESKTOP_SETTINGS_FILE")
    private val key = stringPreferencesKey("store_name")

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    @Test fun valuesSurviveANewInstanceOnTheSameFile() = runBlocking {
        val first = Job()
        createDesktopDataStore(file, CoroutineScope(Dispatchers.IO + first)).edit { it[key] = "متجري" }
        first.cancelAndJoin() // releases the file
        assertTrue(file.isFile)

        val second = Job()
        assertEquals("متجري", createDesktopDataStore(file, CoroutineScope(Dispatchers.IO + second)).data.first()[key])
        second.cancelAndJoin()
    }
}
