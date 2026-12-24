package com.trader.salesmanager.ui.start

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.components.BigAmount
import com.trader.salesmanager.ui.components.MoneySplitBar
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.Tag
import com.trader.salesmanager.ui.theme.appColors
import kotlinx.coroutines.launch

private class WelcomePage(val title: String, val text: String, val scene: @Composable (progress: () -> Float) -> Unit)

private val pages = listOf(
    WelcomePage("سجّل البيع كما يحدث", "أضف الأصناف، والمجموع يُحسب وحده.") { SaleScene(it) },
    WelcomePage("اعرف من عليه مال", "المخطّط بالأحمر دين لم يصل بعد. حين يدفع الزبون يصبح أخضر.") { DebtScene(it) },
    WelcomePage("اعمل حتى بلا إنترنت", "تُحفظ عملياتك على جهازك، وتُرسل وحدها حين يعود الاتصال.") { OfflineScene(it) },
)

/**
 * Three pages for someone who has not signed in yet. Each scene plays once when its page is opened and shows with the
 * application's own parts what the text says. Swiping, the button and "تخطّي" all work at any moment.
 */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val page = pager.targetPage
    val last = page == pages.lastIndex
    StartFrame(picture = {
        HorizontalPager(pager) { index ->
            val play = remember { Animatable(0f) }
            LaunchedEffect(pager.settledPage == index) {
                if (pager.settledPage == index) play.animateTo(1f, tween(2600, 200, LinearEasing)) else play.snapTo(0f)
            }
            // Only a picture of the text below it.
            Box(Modifier.fillMaxWidth().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                Box(Modifier.widthIn(max = 340.dp).fillMaxWidth()) { pages[index].scene { play.value } }
            }
        }
    }) {
        Crossfade(page, animationSpec = tween(200), label = "text") { shown ->
            Column(Modifier.heightIn(min = 112.dp)) {
                Text(pages[shown].title, style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(8.dp))
                Text(pages[shown].text, style = MaterialTheme.typography.bodyLarge, color = appColors.textSecondary)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.semantics { contentDescription = "صفحة ${page + 1} من ${pages.size}" },
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            pages.indices.forEach { index ->
                val color by animateColorAsState(if (index <= page) appColors.brand else appColors.border, label = "page")
                Box(Modifier.width(28.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(color))
            }
        }
        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            if (last) "ابدأ" else "التالي",
            { if (last) onDone() else scope.launch { pager.animateScrollToPage(page + 1) } },
            Modifier.fillMaxWidth()
        )
        TextButton(onDone, Modifier.fillMaxWidth().graphicsLayer { alpha = if (last) 0f else 1f }, enabled = !last) { Text("تخطّي") }
    }
}

/** Lines arrive one after another and the total follows them. */
@Composable
private fun SaleScene(progress: () -> Float) {
    val items = listOf("أرز 5 كغم" to 84.0, "زيت زيتون" to 38.0, "سكر 1 كغم" to 22.0)
    val arrived by remember { derivedStateOf { items.indices.count { progress() >= .12f + .24f * it } } }
    Panel {
        items.forEachIndexed { index, (name, amount) ->
            if (index > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().height(48.dp).graphicsLayer {
                    val shown = part(progress(), .1f + .24f * index, .28f + .24f * index)
                    alpha = shown
                    translationY = (1f - shown) * -20.dp.toPx()
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(AppNumberFormat.number(amount, "%,.2f"), style = MaterialTheme.typography.titleMedium)
            }
        }
        RowDivider()
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("الإجمالي", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
            BigAmount(items.take(arrived).sumOf { it.second })
        }
    }
}

/** Two customers pay one after the other: their labels change and the bar turns from hatched to full. */
@Composable
private fun DebtScene(progress: () -> Float) {
    val debts = listOf("خالد" to 480.0, "أحمد" to 186.0, "سناء" to 74.0)
    val paid by remember { derivedStateOf { listOf(.3f, .6f).count { progress() >= it } } }
    val received = debts.take(paid).sumOf { it.second }
    Panel {
        debts.forEachIndexed { index, (name, amount) ->
            if (index > 0) RowDivider()
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Crossfade(index < paid, label = "state") {
                    if (it) Tag("مدفوع", appColors.brand, appColors.brandSoft) else Tag("غير مدفوع", appColors.owed, appColors.owedSoft)
                }
                Text(AppNumberFormat.number(amount, "%,.2f"), style = MaterialTheme.typography.titleMedium)
            }
        }
        MoneySplitBar(120.0 + received, 740.0 - received, Modifier.padding(top = 6.dp, bottom = 16.dp))
    }
}

/** Sales wait on the phone; when the connection is back they travel to the cloud. */
@Composable
private fun OfflineScene(progress: () -> Float) {
    val online by remember { derivedStateOf { progress() >= .42f } }
    val sent by remember { derivedStateOf { progress() >= .92f } }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Crossfade(online, label = "cloud") {
            Icon(if (it) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff, null, Modifier.size(64.dp), tint = Color.White.copy(if (it) 1f else .45f))
        }
        Box(Modifier.width(120.dp).height(84.dp).drawBehind {
            val x = size.width / 2
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx()))
            drawLine(Color.White.copy(alpha = .35f), Offset(x, 6.dp.toPx()), Offset(x, size.height - 6.dp.toPx()), 2.dp.toPx(), pathEffect = dash)
            val joined = part(progress(), .4f, .52f)
            if (joined > 0f) drawLine(Color.White, Offset(x, size.height - 6.dp.toPx()), Offset(x, size.height - 6.dp.toPx() - (size.height - 12.dp.toPx()) * joined), 2.dp.toPx())
            val note = Size(44.dp.toPx(), 16.dp.toPx())
            repeat(3) { index ->
                val way = ((progress() - (.52f + .12f * index)) / .16f).coerceIn(0f, 1f)
                if (way > 0f && way < 1f) {
                    drawRoundRect(Color.White, Offset(x - note.width / 2, (size.height - note.height) * (1f - way)), note, CornerRadius(4.dp.toPx()))
                }
            }
        })
        Panel(Modifier.widthIn(max = 260.dp)) {
            listOf(186.0, 24.5, 92.0).forEachIndexed { index, amount ->
                if (index > 0) RowDivider()
                val gone by remember { derivedStateOf { progress() >= .54f + .12f * index } }
                Row(Modifier.fillMaxWidth().height(40.dp).graphicsLayer { alpha = part(progress(), .04f + .1f * index, .14f + .1f * index) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(AppNumberFormat.number(amount, "%,.2f"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(if (gone) "أُرسلت" else "محفوظة", style = MaterialTheme.typography.bodySmall, color = if (gone) appColors.brand else appColors.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (sent) "كل العمليات وصلت" else if (online) "عاد الاتصال" else "بلا إنترنت",
            style = MaterialTheme.typography.bodyMedium, color = Color.White
        )
    }
}
