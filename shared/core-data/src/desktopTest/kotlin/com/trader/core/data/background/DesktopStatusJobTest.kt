package com.trader.core.data.background

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.data.remote.ActivationRemote
import com.trader.core.data.remote.ValidationResult
import com.trader.core.data.repository.ActivationState
import com.trader.core.domain.model.SubscriptionStatus
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class DesktopStatusJobTest {
    private val root = createTempDirectory("desktop-status").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = createDesktopDataStore(File(root, "settings.preferences_pb"), scope)
    private val activation = ActivationState(store)
    private val notices = mutableListOf<String>()

    @AfterTest fun cleanUp() { scope.cancel(); root.deleteRecursively() }

    private suspend fun signIn(code: String) = store.edit {
        it[booleanPreferencesKey("is_activated")] = true
        it[stringPreferencesKey("merchant_code")] = code
    }

    private fun job(status: suspend (String) -> String?) = DesktopStatusJob(
        activation, FakeRemote(status), { title, _ -> notices += title }, periodMillis = 50, retryMillis = 20)

    @Test fun aDisabledAccountIsSignedOutOnceAndTold(): Unit = runBlocking {
        signIn("A")
        val running = launch { job { "DISABLED" }.run() }
        withTimeout(10_000) { while (activation.currentCode() != "") delay(20) }
        delay(200)
        assertEquals(listOf("⚠️ تم تعطيل حسابك"), notices)
        running.cancelAndJoin()
    }

    @Test fun anActiveAccountAndAnUnreachableServerChangeNothing(): Unit = runBlocking {
        signIn("A")
        var asked = 0
        val running = launch { job { if (++asked < 3) null else "ACTIVE" }.run() }
        withTimeout(10_000) { while (asked < 5) delay(20) }
        assertEquals("A", activation.currentCode())
        assertEquals(emptyList<String>(), notices)
        running.cancelAndJoin()
    }

    @Test fun anAnswerForAnEarlierAccountDoesNotSignOutTheCurrentOne(): Unit = runBlocking {
        signIn("A")
        job { signIn("C"); "DISABLED" }.check("A")
        assertEquals("C", activation.currentCode())
        assertEquals(emptyList<String>(), notices)
        assertFalse(activation.signOutIfCurrent("A"))
    }

    private class FakeRemote(private val status: suspend (String) -> String?) : ActivationRemote {
        override suspend fun getCodeStatus(code: String) = status(code)
        override suspend fun validateCode(code: String) = true
        override suspend fun validateCodeDetailed(code: String): ValidationResult = ValidationResult.Active
        override fun observeSubscriptionRequestStatus(merchantCode: String): Flow<SubscriptionStatus> = emptyFlow()
        override fun observeCurrentSession(merchantCode: String, sessionId: String): Flow<Boolean> = emptyFlow()
        override suspend fun revokeSession(merchantCode: String, sessionId: String) = Unit
    }
}
