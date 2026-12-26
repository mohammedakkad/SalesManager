package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.data.local.db.MERCHANT_CODE_PREFERENCE
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The persisted sign-in: which merchant the device works for. */
class ActivationState(private val store: DataStore<Preferences>) {

    /** The signed-in merchant code, "" when signed out, and every later change. */
    fun observeCode(): Flow<String> = store.data.map(::signedIn).distinctUntilChanged()

    suspend fun currentCode(): String = signedIn(store.data.first())

    /**
     * Signs out only if [code] is still the signed-in merchant: a server answer belongs to the account that asked
     * for it, so a different account that signed in meanwhile is kept. True if it signed out.
     */
    suspend fun signOutIfCurrent(code: String): Boolean {
        var signedOut = false
        store.edit {
            if (it[ACTIVATED] == true && it[CODE] == code) {
                it[ACTIVATED] = false
                it[CODE] = ""
                signedOut = true
            }
        }
        return signedOut
    }

    private fun signedIn(preferences: Preferences) =
        if (preferences[ACTIVATED] == true) preferences[CODE].orEmpty() else ""

    private companion object {
        val ACTIVATED = booleanPreferencesKey("is_activated")
        val CODE = stringPreferencesKey(MERCHANT_CODE_PREFERENCE)
    }
}

/** Why the account can no longer be used, as the title and body of the notification shown for it. */
fun blockedAccountNotice(status: String): Pair<String, String>? = when (status) {
    "DISABLED" -> "⚠️ تم تعطيل حسابك" to "تواصل مع الإدارة لإعادة التفعيل"
    "EXPIRED" -> "⚠️ انتهت مدة اشتراكك" to "تواصل مع الإدارة لتجديد الاشتراك"
    "DELETED" -> "⚠️ تم حذف حسابك" to "تواصل مع الإدارة للحصول على كود جديد"
    else -> null
}
