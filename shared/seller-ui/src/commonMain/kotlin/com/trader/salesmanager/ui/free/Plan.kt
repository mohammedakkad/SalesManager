package com.trader.salesmanager.ui.free

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeUsage
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.navigation.Screen

/** What opens with an activation code. Everything else belongs to free use too. */
enum class PaidFeature(val title: String, val benefit: String, val icon: ImageVector) {
    REPORTS("التقارير", "مبيعاتك لكل يوم وشهر، وتقارير المخزون.", Icons.Rounded.BarChart),
    EXPORT("ملفات PDF وExcel والطباعة", "فواتير وكشوف حساب وتقارير جاهزة للإرسال أو الطباعة.", Icons.Rounded.PictureAsPdf),
    CASH_BOXES("الصناديق", "رصيد كل طريقة دفع وحركتها.", Icons.Rounded.Savings),
    STOCKTAKE("جرد المخزون", "قارن ما في المحل بما هو مسجّل وصحّح الفرق.", Icons.Rounded.Inventory2),
    SYNC("المزامنة بين الأجهزة", "بياناتك على الخادم وعلى كل أجهزتك.", Icons.Rounded.Sync),
    BACKUP("النسخ الاحتياطي", "نسخة من بياناتك تستعيدها متى احتجت.", Icons.Rounded.Backup),
    SUPPORT("الدعم الفني", "محادثة مباشرة مع الإدارة.", Icons.Rounded.SupportAgent),
}

/** The feature that the page [route] belongs to, or null for a page that free use has. */
internal fun paidFeatureOf(route: String): PaidFeature? = when (route) {
    Screen.Reports.route, Screen.DayTransactions.route, Screen.StockReports.route -> PaidFeature.REPORTS
    Screen.CashBoxes.route -> PaidFeature.CASH_BOXES
    Screen.InventorySession.route -> PaidFeature.STOCKTAKE
    Screen.Sessions.route -> PaidFeature.SYNC
    Screen.Backup.route -> PaidFeature.BACKUP
    Screen.Chat.route -> PaidFeature.SUPPORT
    else -> null
}

/** What the open account includes, and the ways to more of it. */
@Stable
class Plan(
    val isFree: Boolean = false,
    usage: State<FreeUsage?> = mutableStateOf(null),
    private val showLocked: (PaidFeature) -> Unit = {},
    val showFreeUse: () -> Unit = {},
    val enterCode: () -> Unit = {},
    val goBack: () -> Unit = {},
) {
    /** Null for an account, and in free use until it is counted. */
    val usage: FreeUsage? by usage

    /** Free use has no server, so nothing in it ever waits to be sent there. */
    val syncs: Boolean get() = !isFree

    /** Does [action], or says what [feature] needs. */
    fun use(feature: PaidFeature, action: () -> Unit) = if (isFree) showLocked(feature) else action()
}

/** An account that includes everything, unless the navigation says otherwise. */
val LocalPlan = staticCompositionLocalOf { Plan() }

/** "عملية واحدة", "عمليتان", "7 عمليات", "50 عملية". */
internal fun salesCount(count: Int): String = when (count) {
    0 -> "لا عمليات"
    1 -> "عملية واحدة"
    2 -> "عمليتان"
    else -> "${digits(count)} ${salesNoun(count)}"
}

internal fun digits(count: Int): String = AppNumberFormat.number(count, "%d")

internal fun salesNoun(count: Int): String = if (count in 3..10) "عمليات" else "عملية"

/** What is left before free use has to wait. */
internal fun leftText(usage: FreeUsage): String {
    usage.reached?.let { return limitReachedText(it) }
    val period = when (usage.tightest) {
        FreePeriod.DAY -> "اليوم"
        FreePeriod.WEEK -> "هذا الأسبوع"
        FreePeriod.MONTH -> "هذا الشهر"
    }
    return "بقي لك ${salesCount(usage.left(usage.tightest))} $period"
}

fun limitReachedText(period: FreePeriod): String = when (period) {
    FreePeriod.DAY -> "انتهى حد اليوم، ويتجدد غدًا"
    FreePeriod.WEEK -> "انتهى حد الأسبوع، ويتجدد مع بداية الأسبوع القادم"
    FreePeriod.MONTH -> "انتهى حد الشهر، ويتجدد أول الشهر القادم"
}
