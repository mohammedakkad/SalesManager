package com.trader.salesmanager.ui.coverage

import androidx.compose.ui.test.*
import com.trader.core.domain.model.*
import com.trader.salesmanager.ui.reports.*
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.*
import org.robolectric.RobolectricTestRunner
import org.junit.runner.RunWith

@RunWith(RobolectricTestRunner::class)
class ReportsUiFlowTest:OfflineSellerUiTest() {
    private val vm=mockk<ReportsViewModel>(relaxed=true)
    private val state=MutableStateFlow(ReportsUiState())
    @Before fun reportData() { every { vm.uiState } returns state }
    /** The buttons of the monthly file stand below the calendar of the same month. */
    private fun showFiles() { ui.onNode(hasScrollAction()).performScrollToNode(hasText("مشاركة PDF")) }
    @Test fun pendingMonthlyTotalsDisablePdfUntilReady() {
        state.value=ReportsUiState(isLoading=false)
        show { ReportsScreen({},viewModel=vm) }
        ui.onNodeWithText("التقارير").assertExists();showFiles()
        ui.onNodeWithText("مشاركة PDF").assertIsNotEnabled()
        ui.onNodeWithText("طباعة").assertIsNotEnabled()
    }
    @Test fun financialSectionsPresentAllSalesProfitAndDebtAnalytics() {
        state.value=ReportsUiState(isLoading=false,totalAmount=300.0,paidAmount=200.0,unpaidAmount=100.0,txCount=3,
            monthlyReportTotals=FinancialReportTotals(300.0,75.0),
            debtAging=DebtAging(lessThanWeekAmount=100.0,lessThanWeekCount=1),
            netProfit=75.0,inventoryCostValue=250.0,inventorySaleValue=400.0,
            bars=listOf(SalesBar("1","الخميس 1 يناير",100.0,50.0,25.0,1,0),SalesBar("2","الجمعة 2 يناير",200.0,150.0,50.0,2,1)),
            hours=listOf(SalesBar("9","من الساعة 9 إلى 10",300.0,200.0,count=3)),
            paymentShares=listOf(PaymentShare("نقد",200.0),PaymentShare("دين",100.0)),
            topSpenders=listOf(CustomerRank("زبون نشط",300.0)),topDebtors=listOf(CustomerRank("زبون مدين",100.0)),
            salesProfitLast7Days=listOf(SalesProfitDayEntry("01/01",100.0,25.0),SalesProfitDayEntry("02/01",200.0,50.0)),
            dayTotals=mapOf(1 to 100.0,2 to 200.0),monthlyReportMonth=0,monthlyReportYear=2026,
            calendarMonth=0,calendarYear=2026,isMonthlyReportLoading=false)
        show { ReportsScreen({},viewModel=vm) }
        fun reveal(title:String) {
            ui.onNode(hasScrollAction()).performScrollToNode(hasText(title))
            ui.onNodeWithText(title).assertExists()
        }
        for(title in listOf("إجمالي المبيعات","المبيعات اليومية","أرقام الفترة","توزيع طرق الدفع","المبيعات حسب الساعة","تحليل أعمار الديون","المخزون الآن")) reveal(title)
        showFiles();ui.onNodeWithText("مشاركة PDF").assertIsEnabled()
        ui.runOnIdle { state.value=state.value.copy(period=ReportPeriod.TODAY) }
        reveal("المبيعات مقابل الربح - آخر 7 أيام")
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("زبون نشط"))
        ui.onNodeWithText("زبون نشط").assertExists()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("زبون مدين"))
        ui.onNodeWithText("زبون مدين").assertExists()
    }
    @Test fun calendarMonthActionsAreAccessibleAndInvokeTheirActualCallbacks() {
        state.value=ReportsUiState(isLoading=false,calendarMonth=0,calendarYear=2026)
        show { ReportsScreen({},viewModel=vm) }
        ui.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("الشهر السابق"))
        ui.onNodeWithContentDescription("الشهر السابق").performClick();verify(exactly=1){vm.prevMonth()}
        ui.onNodeWithContentDescription("الشهر التالي").performClick();verify(exactly=1){vm.nextMonth()}
    }

    @Test fun selectedEmptyDayExplainsThatNoTransactionsExist() {
        state.value=ReportsUiState(isLoading=false,calendarMonth=0,calendarYear=2026,selectedDay=3)
        show { ReportsScreen({},viewModel=vm) }
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("لا توجد عمليات في هذا اليوم"))
        ui.onNodeWithText("لا توجد عمليات في هذا اليوم").assertIsDisplayed()
    }
    @Test fun selectedBusyDayShowsPaidAndDebtRowsAndNavigatesToItsMidnight() {
        val rows=(1L..7L).map{Transaction(it,1,if(it==1L)"" else "DAY-$it",it*10.0,isPaid=it%2==0L)}
        state.value=ReportsUiState(isLoading=false,calendarMonth=0,calendarYear=2026,selectedDay=3,
            selectedDayTransactions=rows,selectedDaySummary=Triple(280.0,120.0,160.0))
        var selected:Long?=null
        show { ReportsScreen({},onViewDayTransactions={selected=it},viewModel=vm) }
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("+ 2 عمليات أخرى"))
        ui.onNodeWithText("+ 2 عمليات أخرى").assertExists()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("عرض كل العمليات (7)"))
        ui.onNodeWithText("عرض كل العمليات (7)").performScrollTo().assertIsDisplayed().performClick()
        val expected=java.util.Calendar.getInstance().apply{clear();set(2026,0,3)}.timeInMillis
        Assert.assertEquals(expected,selected)
    }
    @Test fun periodButtonsDispatchTheirOwnPeriodAndDoNotChangeTheCalendarDirectly() {
        state.value=ReportsUiState(isLoading=false)
        show { ReportsScreen({},viewModel=vm) }
        for((text,period) in listOf("اليوم" to ReportPeriod.TODAY,"الأسبوع" to ReportPeriod.WEEK,"الشهر" to ReportPeriod.MONTH)){
            ui.onNodeWithText(text).performClick();verify(exactly=1){vm.setPeriod(period)}
        }
        verify(exactly=0){vm.prevMonth()};verify(exactly=0){vm.nextMonth()}
    }
    @Test fun monthReadinessMismatchKeepsBothFinancialExportActionsDisabled() {
        state.value=ReportsUiState(isLoading=false,calendarMonth=0,calendarYear=2026,
            monthlyReportMonth=11,monthlyReportYear=2025,isMonthlyReportLoading=false)
        show { ReportsScreen({},viewModel=vm) }
        showFiles();ui.onNodeWithText("مشاركة PDF").assertIsNotEnabled();ui.onNodeWithText("طباعة").assertIsNotEnabled()
    }
    @Test fun theArrowsGoBackAPeriodAndForwardOnlyToTheRunningOne() {
        val january=java.util.Calendar.getInstance().apply{clear();set(2026,0,1)}.timeInMillis
        state.value=ReportsUiState(isLoading=false,periodStart=january,periodEnd=january+31*86400000L-1,totalAmount=120.0,paidAmount=120.0,txCount=1,earlier=EarlierPeriod(100.0,20.0))
        show { ReportsScreen({},viewModel=vm) }
        ui.onNodeWithText("يناير 2026").assertIsDisplayed()
        ui.onNodeWithText("أعلى بنسبة 20٪ من الشهر الماضي حتى مثل هذا الوقت (₪100)").assertIsDisplayed()
        ui.onNodeWithContentDescription("الفترة التالية").assertIsNotEnabled()
        ui.onNodeWithContentDescription("الفترة السابقة").performClick();verify(exactly=1){vm.earlierPeriod()}
        ui.runOnIdle { state.value=state.value.copy(periodsBack=1,earlier=EarlierPeriod(0.0,0.0)) }
        ui.onNodeWithText("لا مبيعات في الشهر الذي قبله").assertIsDisplayed()
        ui.onNodeWithContentDescription("الفترة التالية").assertIsEnabled().performClick();verify(exactly=1){vm.laterPeriod()}
    }
    @Test fun aColumnOfTheChartIsReadAndOpensItsDay() {
        state.value=ReportsUiState(isLoading=false,totalAmount=300.0,paidAmount=200.0,unpaidAmount=100.0,txCount=3,
            bars=listOf(SalesBar("1","الخميس 1 يناير",100.0,50.0,-5.0,1,11),SalesBar("2","الجمعة 2 يناير",200.0,150.0,50.0,2,22)))
        var opened:Long?=null
        show { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
            ReportsScreen({},onViewDayTransactions={opened=it},viewModel=vm)
        } }
        ui.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("المبيعات: ",substring=true))
        ui.onNodeWithText("الأعلى: الجمعة 2 يناير").assertExists()
        // The first day stands where reading starts: on the right, beside the amounts.
        ui.onNode(hasContentDescription("المبيعات: ",substring=true)).performTouchInput { click(androidx.compose.ui.geometry.Offset(width*.65f,height*.3f)) }
        ui.onNodeWithText("الخميس 1 يناير").assertExists();ui.onNodeWithText("₪-5").assertExists()
        ui.onNodeWithText("عمليات اليوم").performClick();Assert.assertEquals(11L,opened)
        ui.onNodeWithContentDescription("عرض كجدول").performClick()
        for(text in listOf("الخميس 1 يناير","الجمعة 2 يناير","₪200","₪-5")) ui.onNodeWithText(text).assertExists()
        ui.onNodeWithContentDescription("عرض كرسم").performClick();ui.onNodeWithText("عمليات اليوم").assertExists()
    }

}
