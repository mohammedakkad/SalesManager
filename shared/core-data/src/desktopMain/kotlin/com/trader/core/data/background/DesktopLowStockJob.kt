package com.trader.core.data.background

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.trader.core.domain.repository.LowStockAlertRepository
import com.trader.core.domain.repository.LowStockSettingsRepository
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/**
 * What LowStockCheckWorker does on Android, while the desktop application runs: once a day from the chosen hour on,
 * also when the application was opened later that day. The repository keeps the pause of three days per product.
 */
class DesktopLowStockJob(
    private val alerts: LowStockAlertRepository,
    private val settings: LowStockSettingsRepository,
    private val store: DataStore<Preferences>,
    private val notifier: DesktopNotifier,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun run(): Unit = settings.settings.collectLatest { chosen ->
        while (chosen.enabled) {
            runIfDue(chosen.preferredHour)
            delay(TimeUnit.MINUTES.toMillis(10)) // a sleeping computer must not miss the hour by much
        }
    }

    suspend fun runIfDue(hour: Int) {
        val time = now()
        val local = Instant.ofEpochMilli(time).atZone(zone)
        val today = local.toLocalDate().toEpochDay()
        if (local.hour < hour || store.data.first()[LAST_DAY] == today) return
        val candidates = alerts.getNotificationCandidates(time, TimeUnit.DAYS.toMillis(3))
        if (candidates.isNotEmpty()) {
            val products = candidates.distinctBy { it.productId }.size
            notifier.notify("تنبيه نقص المخزون", "لديك $products منتجات أوشكت على النفاد")
            alerts.markNotified(candidates, time)
        }
        store.edit { it[LAST_DAY] = today }
    }

    private companion object {
        val LAST_DAY = longPreferencesKey("low_stock_last_day")
    }
}
