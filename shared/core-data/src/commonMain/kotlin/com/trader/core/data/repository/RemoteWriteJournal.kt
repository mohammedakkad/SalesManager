package com.trader.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.trader.core.domain.model.randomUuidString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * Remembers remote writes the server has not confirmed, so they can be sent again after a restart without relying
 * on the SDK's own disk queue (ADR-0002, condition 2).
 *
 * Each entry names the merchant that made the write. The local tables of these rows have no merchant column and
 * survive switching accounts, so "send every pending row" could copy one merchant's data into another's.
 *
 * With a null [store] nothing is remembered.
 */
class RemoteWriteJournal(private val store: DataStore<Preferences>?) {

    /** Tokens being sent right now; in memory only, so after a restart nothing counts as in flight. */
    private val sending = MutableStateFlow(emptySet<String>())

    /** [fingerprint] identifies the content written; null for a delete. */
    data class Entry(val merchantId: String, val kind: String, val id: Long, val token: String, val fingerprint: String?)

    /** Records a write before it is sent. A later write of the same row replaces the entry. */
    suspend fun begin(merchantId: String, kind: String, id: Long, fingerprint: String?): Entry {
        val entry = Entry(merchantId, kind, id, randomUuidString(), fingerprint)
        sending.update { it + entry.token }
        store?.edit { it[key(entry)] = "${entry.token}|${entry.fingerprint.orEmpty()}" }
        return entry
    }

    /** Call when the server confirmed [entry]. False if a newer write of the same row is still unconfirmed. */
    suspend fun confirm(entry: Entry): Boolean {
        val store = store ?: return true
        var latest = false
        store.edit {
            latest = it[key(entry)]?.substringBefore('|') == entry.token
            if (latest) it.remove(key(entry))
        }
        return latest
    }

    /** The attempt to send [entry] ended, confirmed or not. */
    fun release(entry: Entry) = sending.update { it - entry.token }

    /** The entries to send again: unconfirmed and not already being sent. */
    suspend fun unsent(merchantId: String, kind: String): List<Entry> {
        val idle = pending(merchantId, kind).filterNot { it.token in sending.value }
        if (idle.isEmpty()) return idle
        // A write may have been confirmed and released since the first read. It leaves the store before it is
        // released, so the second read no longer has it.
        val stillPending = pending(merchantId, kind).mapTo(mutableSetOf()) { it.token }
        return idle.filter { it.token in stillPending }
    }

    suspend fun pending(merchantId: String, kind: String): List<Entry> {
        val prefix = "$PREFIX$merchantId|$kind|"
        return store?.data?.first()?.asMap().orEmpty().mapNotNull { (key, value) ->
            if (!key.name.startsWith(prefix) || value !is String) return@mapNotNull null
            val id = key.name.removePrefix(prefix).toLongOrNull() ?: return@mapNotNull null
            Entry(merchantId, kind, id, value.substringBefore('|'), value.substringAfter('|').ifEmpty { null })
        }
    }

    private fun key(entry: Entry) = stringPreferencesKey("$PREFIX${entry.merchantId}|${entry.kind}|${entry.id}")

    companion object {
        private const val PREFIX = "remote_write|"

        /** A short identity of the written fields. */
        fun fingerprint(vararg fields: Any?): String = fields.joinToString("\u001F").hashCode().toString()
    }
}
