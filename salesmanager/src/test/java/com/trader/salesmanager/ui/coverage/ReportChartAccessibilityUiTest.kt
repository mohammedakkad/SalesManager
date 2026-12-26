package com.trader.salesmanager.ui.coverage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import com.trader.salesmanager.ui.reports.*
import com.trader.salesmanager.ui.theme.*
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.*

/** Accessible values and actual native-rendered graph pixels; no synthetic reference images. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportChartAccessibilityUiTest:OfflineSellerUiTest() {
    private fun report(state:ReportsUiState,title:String){
        val vm=mockk<ReportsViewModel>(relaxed=true);every{vm.uiState} returns MutableStateFlow(state.copy(isLoading=false))
        show{ReportsScreen({},viewModel=vm)};ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title));ui.mainClock.advanceTimeBy(2000);ui.waitForIdle()
    }
    private fun days(vararg bars:SalesBar)=ReportsUiState(bars=bars.toList(),txCount=bars.sumOf{it.count},totalAmount=bars.sumOf{it.total})
    private fun countPixels(description:String,color:(Color)->Boolean):Int=marks(description,color).sumOf{row->row.count{it}}
    /** Which pixels of the chart have the colour, row by row. */
    private fun marks(description:String,color:(Color)->Boolean):List<BooleanArray> {
        // Compose >= 1.8 scrolls minimally to the title; bring the measured chart itself into view.
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(description));ui.waitForIdle()
        val node=ui.onNodeWithContentDescription(description).assertExists().fetchSemanticsNode();val b=node.boundsInRoot
        lateinit var bitmap:Bitmap
        ui.runOnIdle{val view=activity.findViewById<View>(android.R.id.content);bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap))}
        val pixels=bitmap.asImageBitmap().toPixelMap();val across=floor(b.left).toInt().coerceAtLeast(0) until ceil(b.right).toInt().coerceAtMost(pixels.width)
        val rows=(floor(b.top).toInt().coerceAtLeast(0) until ceil(b.bottom).toInt().coerceAtMost(pixels.height)).map{y->BooleanArray(across.count()){color(pixels[across.first+it,y])}}
        bitmap.recycle();return rows
    }
    /** The largest of every run of neighbours that are not empty. */
    private fun List<Int>.separate():List<Int> = fold(listOf(0)){runs,size->if(size==0)runs+0 else runs.dropLast(1)+maxOf(runs.last(),size)}.filter{it>0}
    private fun heights(description:String,color:(Color)->Boolean):List<Int> {
        val rows=marks(description,color);return rows.first().indices.map{x->rows.count{it[x]}}.separate()
    }
    private fun widths(description:String,color:(Color)->Boolean)=marks(description,color).map{row->row.count{it}}.separate()
    private fun near(target:Color):(Color)->Boolean = {p->abs(p.red-target.red)<.03f&&abs(p.green-target.green)<.03f&&abs(p.blue-target.blue)<.03f}
    @Test fun dailyColumnsExposeEveryDaysAmountsAndAreAsHighAsTheyAre(){
        report(days(SalesBar("1","01/01",100.0,40.0,count=1),SalesBar("2","02/01",40.0,20.0,count=1),SalesBar("3","03/01",80.0,80.0,count=1)),"المبيعات اليومية")
        val d="المبيعات: 01/01: مدفوع 40.00، غير مدفوع 60.00; 02/01: مدفوع 20.00، غير مدفوع 20.00; 03/01: مدفوع 80.00، غير مدفوع 0.00"
        val paid=heights(d,near(Emerald500))
        assertEquals(3,paid.size);assertEquals(.5,paid[1]/paid[0].toDouble(),.08);assertEquals(2.0,paid[2]/paid[0].toDouble(),.1)
    }
    @Test fun paymentBarsExposePaidAndUnpaidAmountsAndDrawBothSeries(){
        report(days(SalesBar("1","01/01",100.0,30.0,count=2),SalesBar("2","02/01",0.0,0.0)),"المبيعات اليومية")
        val d="المبيعات: 01/01: مدفوع 30.00، غير مدفوع 70.00; 02/01: مدفوع 0.00، غير مدفوع 0.00"
        assertTrue(countPixels(d,near(PaidGreen))>20);assertTrue(countPixels(d,near(DebtRed))>20)
    }
    @Test fun paymentBarsOfTheMethodsExposeAmountsAndAreAsLongAsTheirShares(){
        report(ReportsUiState(paymentShares=listOf(PaymentShare("نقد",75.0),PaymentShare("دين",25.0))),"توزيع طرق الدفع")
        val d="طرق الدفع: نقد: 75.00; دين: 25.00";val received=widths(d,near(Emerald500));val owed=widths(d,near(DebtRed)) // a sale on credit is not money yet
        assertEquals(1,received.size);assertEquals(1,owed.size)
        assertEquals("Bars do not match their values: $received $owed",3.0,received[0]/owed[0].toDouble(),.1)
        ui.onNodeWithText("75٪").assertExists();ui.onNodeWithText("25٪").assertExists()
    }
    @Test fun profitChartExposesSignedLossAndKeepsAllThreeSeriesVisible(){
        report(ReportsUiState(period=ReportPeriod.TODAY,salesProfitLast7Days=listOf(SalesProfitDayEntry("01/01",100.0,-30.0),SalesProfitDayEntry("02/01",60.0,20.0))),"المبيعات مقابل الربح - آخر 7 أيام")
        val d="المبيعات والربح: 01/01: مبيعات 100.00، ربح -30.00; 02/01: مبيعات 60.00، ربح 20.00"
        for(c in listOf(Emerald500,Cyan500,DebtRed))assertTrue(countPixels(d,near(c))>20)
    }
    @Test fun aDayOfZeroRemainsAccessibleAndTheSmallestSaleBesideItIsVisible(){
        report(days(SalesBar("1","01/01",0.0,0.0,count=1),SalesBar("2","02/01",90000.0,90000.0,count=1),SalesBar("3","03/01",1.0,1.0,count=1)),"المبيعات اليومية")
        val d="المبيعات: 01/01: مدفوع 0.00، غير مدفوع 0.00; 02/01: مدفوع 90000.00، غير مدفوع 0.00; 03/01: مدفوع 1.00، غير مدفوع 0.00"
        val paid=heights(d,near(Emerald500));assertEquals("$paid",2,paid.size);assertTrue(paid[1]>=1&&paid[0]>paid[1]*20)
    }
    @Test fun zeroPaymentSharesRemainAccessibleWithoutInventingAPositiveArc(){
        report(ReportsUiState(paymentShares=listOf(PaymentShare("نقد",0.0),PaymentShare("دين",0.0))),"توزيع طرق الدفع")
        assertEquals(0,countPixels("طرق الدفع: نقد: 0.00; دين: 0.00",near(Emerald500)))
    }
}
