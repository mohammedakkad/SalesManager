package com.trader.salesmanager.ui.free

import com.trader.salesmanager.ui.components.TwoPanes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.trader.core.domain.free.FreePeriod
import com.trader.core.domain.free.FreeUsage
import com.trader.salesmanager.ui.activation.FreeStart
import com.trader.salesmanager.ui.components.BottomActionBar
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.theme.appColors

internal const val FREE_START_NEEDS_CONNECTION = "اتصل بالإنترنت لتبدأ. بعد أول مرة يعمل الاستخدام المجاني بلا اتصال."

private val Included = listOf(
    "تسجيل المبيعات والديون والمرتجعات",
    "الزبائن وكشف حركة كل زبون",
    "المنتجات والمخزون والباركود",
    "طرق الدفع وتنبيه نقص المخزون",
    "تذكير الزبون بدينه ومشاركة الفاتورة نصًا",
)

/**
 * What free use gives: how many sales, which features, and where the data is. Before it starts the page offers to start
 * it ([onStart]); while it runs [usage] fills the limits and the page offers what comes after it.
 */
@Composable
fun FreeUseScreen(
    usage: FreeUsage?, onStart: (() -> Unit)?, onEnterCode: () -> Unit, onNavigateUp: () -> Unit, start: FreeStart = FreeStart.READY
) {
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = { ScreenHeader("الاستخدام المجاني", onNavigateUp = onNavigateUp) },
        bottomBar = {
            BottomActionBar {
                if (start == FreeStart.NEEDS_CONNECTION) {
                    Notice(FREE_START_NEEDS_CONNECTION, Icons.Rounded.CloudOff, Modifier.padding(bottom = 10.dp), warning = true)
                }
                if (onStart != null) PrimaryButton("ابدأ الاستخدام المجاني", onStart, Modifier.fillMaxWidth(), busy = start == FreeStart.WORKING)
                else PrimaryButton("إدخال كود التفعيل", onEnterCode, Modifier.fillMaxWidth())
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(Modifier.widthIn(max = 960.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                val limits = @Composable {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            "استخدم التطبيق بلا كود. الإنترنت مطلوب عند البدء فقط، والحد على عدد العمليات الجديدة وحدها.",
                            style = MaterialTheme.typography.bodyLarge, color = appColors.textSecondary
                        )
                        Limits(usage)
                        Notice(
                            "مبيعاتك وزبائنك وأصنافك تبقى على هذا الجهاز ولا تُرسل إلى الخادم. عند إدخال الكود ننقلها إلى حسابك " +
                                "إن كان فارغًا، وإلا تبقى هنا منفصلة عنه.",
                            Icons.Rounded.PhoneAndroid
                        )
                        Text(
                            "لحساب الحد نسجّل على الخادم اسم المحل ونوع الجهاز وعدد عملياتك في اليوم، ولا شيء غير ذلك.",
                            style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
                        )
                    }
                }
                val features = @Composable {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Features("متاح لك", Included, Icons.Rounded.Check)
                        Features("يفتح مع كود التفعيل", PaidFeature.entries.map { it.title }, Icons.Rounded.Lock)
                    }
                }
                if (maxWidth >= TwoPanes) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(Modifier.weight(1f)) { limits() }
                        Box(Modifier.weight(1f)) { features() }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { limits(); features() }
                }
            }
        }
    }
}

@Composable
private fun Limits(usage: FreeUsage?) = Panel(title = "العمليات الجديدة") {
    FreePeriod.entries.forEachIndexed { index, period ->
        if (index > 0) RowDivider()
        Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (period) {
                            FreePeriod.DAY -> "كل يوم"
                            FreePeriod.WEEK -> "كل أسبوع"
                            FreePeriod.MONTH -> "كل شهر"
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        if (usage != null) "كتبت ${digits(usage.used(period))} من ${digits(period.limit)}"
                        else when (period) {
                            FreePeriod.DAY -> "يتجدد عند منتصف الليل"
                            FreePeriod.WEEK -> "يتجدد مع بداية الأسبوع"
                            FreePeriod.MONTH -> "يتجدد أول الشهر"
                        },
                        style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
                    )
                }
                val shown = usage?.left(period) ?: period.limit
                Text(digits(shown), Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineLarge)
                Text(
                    if (usage != null) " متبقية" else " " + salesNoun(shown), Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary
                )
            }
            if (usage != null) UsedBar(usage.used(period).toFloat() / period.limit)
        }
    }
}

/** Amber when little is left; the page has no other use for colour here. */
@Composable
private fun UsedBar(share: Float) = Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(appColors.surfaceVariant)) {
    Box(
        Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape)
            .background(if (share >= .8f) appColors.warning else appColors.textSecondary)
    )
}

@Composable
private fun Features(title: String, features: List<String>, icon: ImageVector) = Panel(title = title) {
    Column(Modifier.padding(vertical = 8.dp)) {
        features.forEach {
            Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, null, Modifier.size(18.dp), tint = appColors.textSecondary)
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** At the top of the home page: how much is left, and the way to the whole of it. */
@Composable
fun FreeUseLine(modifier: Modifier = Modifier) {
    val plan = LocalPlan.current
    val usage = plan.usage ?: return
    val low = usage.left(usage.tightest) <= 2
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(if (low) appColors.warningSoft else appColors.cardBackground)
            .clickable(onClick = plan.showFreeUse).heightIn(min = 48.dp).padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Rounded.HourglassBottom, null, Modifier.size(20.dp), tint = if (low) appColors.warning else appColors.textSecondary)
        Text(leftText(usage), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text("استخدام مجاني", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = appColors.textSubtle)
    }
}

/** In the place of a page that free use does not have. A page of the bottom bar has nothing to go back to. */
@Composable
internal fun LockedScreen(feature: PaidFeature, canGoBack: Boolean) =
    NeedsCode(feature.title, "هذه الميزة تحتاج كود التفعيل", feature.benefit, feature.icon, canGoBack)

/** In the place of a new sale when there is no room for one. */
@Composable
internal fun LimitReachedScreen(period: FreePeriod) = NeedsCode(
    "عملية جديدة", limitReachedText(period),
    "كتبت ${salesCount(period.limit)} ضمن الاستخدام المجاني. تعديل عملياتك السابقة وتحصيل الديون متاحان دائمًا، وكود التفعيل يرفع الحد الآن.",
    Icons.Rounded.HourglassBottom, canGoBack = true
)

@Composable
private fun NeedsCode(header: String, title: String, text: String, icon: ImageVector, canGoBack: Boolean) {
    val plan = LocalPlan.current
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = { ScreenHeader(header, onNavigateUp = plan.goBack.takeIf { canGoBack }) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, null, Modifier.padding(bottom = 8.dp).size(44.dp), tint = appColors.textSecondary)
                Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(text, style = MaterialTheme.typography.bodyLarge, color = appColors.textSecondary, textAlign = TextAlign.Center)
                PrimaryButton("إدخال كود التفعيل", plan.enterCode, Modifier.padding(top = 16.dp).fillMaxWidth())
                TextButton(plan.showFreeUse, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("حدود الاستخدام المجاني") }
            }
        }
    }
}
