package com.trader.core.data.background

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.trader.core.data.local.db.AppDatabase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * What UnpaidDebtWorker does on Android, while the desktop application runs. The time of the last run is kept,
 * so an application that is closed every evening still reminds: at the next start, if eight hours have passed.
 */
class DesktopDebtReminderJob(
    private val database: AppDatabase,
    private val store: DataStore<Preferences>,
    private val notifier: DesktopNotifier,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun run(): Unit {
        while (true) delay(runIfDue())
    }

    /** Reminds if due and returns how long to wait before asking again. */
    suspend fun runIfDue(): Long {
        val time = now()
        val period = DEBT_REMINDER_HOURS * 3_600_000L
        val last = store.data.first()[LAST_RUN]
        // The first ever start only begins the period, as the Android worker's initial delay does.
        if (last != null && time >= last && time - last < period) return last + period - time
        if (last != null && time >= last) debtReminders(database, time).forEach { notifier.notify(it.title, it.body) }
        store.edit { it[LAST_RUN] = time }
        return period
    }

    private companion object {
        val LAST_RUN = longPreferencesKey("debt_reminder_last_run")
    }
}
