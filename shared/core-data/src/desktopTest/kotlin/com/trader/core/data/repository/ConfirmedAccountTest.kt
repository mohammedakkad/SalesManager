package com.trader.core.data.repository

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ConfirmedAccountTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store by lazy { createDesktopDataStore(File(folder.root, "s.preferences_pb"), scope) }
    private var now = 1_767_225_600_000L
    private val account by lazy { ConfirmedAccountImpl(store) { now } }

    @After fun close() = scope.cancel()

    private suspend fun signIn(code: String, active: Boolean = true) = store.edit {
        it[booleanPreferencesKey("is_activated")] = active
        it[stringPreferencesKey(MERCHANT_CODE_PREFERENCE)] = code
    }

    @Test fun itIsRememberedForAWeek() = runBlocking {
        assertFalse(account.isConfirmed())
        signIn("M1")
        assertFalse(account.isConfirmed())
        account.confirm("M1")
        assertTrue(account.isConfirmed())
        now += ConfirmedAccountImpl.VALID_FOR
        assertTrue(account.isConfirmed())
        now += 1
        assertFalse(account.isConfirmed())
    }

    @Test fun aClockThatWasSetBackDoesNotProlongIt() = runBlocking {
        signIn("M1")
        account.confirm("M1")
        now -= 1
        assertFalse(account.isConfirmed())
    }

    @Test fun itBelongsToTheMerchantThatWasAskedAbout() = runBlocking {
        signIn("M1")
        account.confirm("M1")
        signIn("M2")
        assertFalse(account.isConfirmed())
        account.confirm("M1") // the late answer about the account that was left
        assertFalse(account.isConfirmed())
        account.confirm("M2")
        assertTrue(account.isConfirmed())
        signIn("M2", active = false)
        assertFalse(account.isConfirmed())
    }

    @Test fun itCanBeForgotten() = runBlocking {
        signIn("M1")
        account.confirm("M1")
        account.forget()
        assertFalse(account.isConfirmed())
    }
}
