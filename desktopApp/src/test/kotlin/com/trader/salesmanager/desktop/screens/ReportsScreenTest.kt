package com.trader.salesmanager.desktop.screens

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.trader.core.domain.model.FinancialReportTotals
import com.trader.core.domain.model.DebtAging
import com.trader.core.domain.model.InventoryValue
import com.trader.core.domain.model.Transaction
import com.trader.core.domain.repository.CustomerRepository
import com.trader.core.domain.repository.ReportsRepository
import com.trader.core.domain.repository.TransactionRepository
import com.trader.salesmanager.ui.reports.ReportExportAction
import com.trader.salesmanager.ui.reports.ReportsContent
import com.trader.salesmanager.ui.reports.ReportsUiState
import com.trader.salesmanager.ui.reports.ReportsViewModel
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

class ReportsScreenTest : ScreenTest() {
    private val sale = Transaction(id = 1, customerId = 7, customerName = "أحمد علي", amount = 120.0, isPaid = true,
        paymentMethodName = "نقد", date = System.currentTimeMillis())
    private val sales = mockk<TransactionRepository>(relaxed = true) { every { getAllTransactions() } returns MutableStateFlow(listOf(sale)) }
    private val reports = mockk<ReportsRepository>(relaxed = true) {
        every { observeFinancialReportTotals(any(), any()) } returns MutableStateFlow(FinancialReportTotals(totalSales = 120.0, netProfit = 30.0))
        every { observeDailySalesProfit(any(), any(), any()) } returns MutableStateFlow(emptyList())
        every { observeDebtAging(any(), any(), any()) } returns MutableStateFlow(DebtAging())
        every { observeInventoryValue() } returns MutableStateFlow(InventoryValue())
    }

    private fun showFiles() { ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("مشاركة PDF")) }

    @Test fun theReportShowsTheFiguresAndHandsTheFilesToThePlatform() {
        val viewModel = ReportsViewModel(sales, mockk<CustomerRepository>(relaxed = true), reports)
        val done = mutableListOf<Any>()
        open {
            ReportsContent({}, {}, true, viewModel, isExporting = false, exportAction = null,
                onExportExcel = { done += it.txCount }, onExportPdf = { done += it })
        }
        ui.waitUntil(5_000) { viewModel.uiState.value.isMonthlyReportReady }
        assertRightOf(ui.onNodeWithText("التقارير"), ui.onNodeWithContentDescription("تصدير Excel"))
        ui.mainClock.advanceTimeBy(3_000)
        picture("reports")
        ui.onNodeWithContentDescription("تصدير Excel").performClick()
        showFiles()
        ui.onNodeWithText("مشاركة PDF").performClick()
        ui.onNodeWithText("طباعة").performClick()
        assertEquals(listOf<Any>(1, ReportExportAction.SHARE, ReportExportAction.PRINT), done)
        assertEquals(30.0, viewModel.buildMonthlyReportData("متجر").netProfit)
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("المبيعات اليومية"))
        ui.mainClock.advanceTimeBy(3_000)
        picture("reports-charts")
    }

    @Test fun theMonthlyFileWaitsForItsFigures() {
        val viewModel = mockk<ReportsViewModel>(relaxed = true) {
            every { uiState } returns MutableStateFlow(ReportsUiState(isLoading = false, isMonthlyReportLoading = true))
        }
        open { ReportsContent({}, {}, true, viewModel, isExporting = false, exportAction = null, onExportExcel = {}, onExportPdf = {}) }
        showFiles()
        ui.onNodeWithText("مشاركة PDF").assertIsNotEnabled()
        ui.onNodeWithText("طباعة").assertIsNotEnabled()
    }
}
