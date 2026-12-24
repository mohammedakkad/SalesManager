package com.trader.core.data.background

import com.trader.core.data.local.createDesktopDataStore
import com.trader.core.domain.model.StockLevel
import com.trader.core.domain.repository.LowStockAlertCandidate
import com.trader.core.domain.repository.LowStockAlertRepository
import com.trader.core.domain.repository.LowStockAlertSettings
import com.trader.core.domain.repository.LowStockSettingsRepository
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

class DesktopLowStockJobTest {
    private val root = kotlin.io.path.createTempDirectory("low-stock").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val shown = mutableListOf<String>()
    private var marked = 0
    private var time = at(1, 8)
    private val unit = { id: String, product: String -> LowStockAlertCandidate(id, product, StockLevel.LOW) }
    private val alerts = object : LowStockAlertRepository {
        override suspend fun getNotificationCandidates(nowMillis: Long, cooldownMillis: Long) =
            listOf(unit("box", "p1"), unit("piece", "p1"), unit("kg", "p2"))
        override suspend fun markNotified(candidates: List<LowStockAlertCandidate>, notifiedAt: Long) { marked += candidates.size }
    }
    private val settings = object : LowStockSettingsRepository {
        override val settings = flowOf(LowStockAlertSettings())
        override suspend fun getSettings() = LowStockAlertSettings()
        override suspend fun setEnabled(enabled: Boolean) = Unit
        override suspend fun setPreferredHour(hour: Int) = Unit
    }

    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 1, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @AfterTest fun cleanUp() { scope.cancel(); root.deleteRecursively() }

    @Test fun remindsOnceADayFromTheChosenHourAndCountsProductsNotUnits() = runBlocking {
        val store = createDesktopDataStore(File(root, "s.preferences_pb"), scope)
        val job = DesktopLowStockJob(alerts, settings, store, { _, body -> shown += body }, { time }, ZoneOffset.UTC)
        job.runIfDue(9)
        assertEquals(emptyList(), shown)
        time = at(1, 14)
        job.runIfDue(9); job.runIfDue(9)
        assertEquals(listOf("لديك 2 منتجات أوشكت على النفاد"), shown)
        assertEquals(3, marked)
        time = at(2, 9)
        job.runIfDue(9)
        assertEquals(2, shown.size)
    }
}
