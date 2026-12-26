package com.trader.salesmanager.ui.components

import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_navigate_back
import com.trader.salesmanager.ui.theme.appColors
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/**
 * The top of every page. Its height is the content's: no coloured band, so that colour stays free for money.
 * What narrows the page down ([field]), such as a search, stands below the title, or beside it where height is short.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onNavigateUp: (() -> Unit)? = null,
    field: (@Composable (Modifier) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val short = LocalShortWindow.current
    Column(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)) {
        if (field == null && typesInShortWindow()) return@Column
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (short) 52.dp else 64.dp)
                .padding(start = if (onNavigateUp == null) 16.dp else 4.dp, end = 8.dp, top = if (short) 2.dp else 8.dp, bottom = if (short) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onNavigateUp != null) {
                IconButton(onClick = onNavigateUp) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Res.string.cd_navigate_back), tint = appColors.textPrimary)
                }
            }
            val beside = field.takeIf { short }
            Column(if (beside == null) Modifier.weight(1f).padding(horizontal = 4.dp) else Modifier.widthIn(max = 160.dp).padding(horizontal = 4.dp)) {
                Text(
                    title, style = if (short) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                    color = appColors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            beside?.invoke(Modifier.weight(1f).padding(horizontal = 12.dp))
            actions()
        }
        if (field != null && !short) field(Modifier.padding(horizontal = 16.dp))
    }
}

/** White paper on the page: one list or one subject. Its rows are separated by [RowDivider], not by more cards. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = appColors.cardBackground, contentColor = appColors.textPrimary) {
        Column(Modifier.padding(horizontal = padding)) {
            if (title != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    trailing()
                }
                RowDivider()
            }
            content()
        }
    }
}

@Composable
fun RowDivider(modifier: Modifier = Modifier) = HorizontalDivider(modifier, color = appColors.divider)

/** Diagonal hatching: money that is written down but not here yet. */
@Composable
fun Modifier.hatched(): Modifier {
    val stripe = appColors.owedStripe
    return background(appColors.owedSoft).clipToBounds().drawBehind { hatch(stripe) }
}

internal fun DrawScope.hatch(stripe: Color) {
    val step = 9.dp.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(stripe, Offset(x, 0f), Offset(x + size.height, size.height), 2.dp.toPx())
        x += step
    }
}

/** Splits an amount into what was received and what is still owed, in proportion. A small part stays wide enough to read. */
@Composable
fun MoneySplitBar(paid: Double, unpaid: Double, modifier: Modifier = Modifier) {
    val total = paid + unpaid
    val target = if (total > 0) (paid / total).toFloat().coerceIn(0f, 1f) else .5f
    // Read while measuring: the movement never recomposes the page.
    val share = animateFloatAsState(target, tween(600, easing = FastOutSlowInEasing), label = "split")
    Layout(
        content = {
            SplitPart(
                "مدفوع", paid, if (paid > 0) Color.White else appColors.textSecondary,
                Modifier.clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(if (paid > 0) appColors.brandFill else appColors.brandSoft)
            )
            SplitPart(
                "غير مدفوع", unpaid, if (unpaid > 0) appColors.owed else appColors.textSecondary,
                Modifier.clip(RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 10.dp, bottomEnd = 10.dp))
                    .then(if (unpaid > 0) Modifier.hatched() else Modifier.background(appColors.brandSoft))
            )
        },
        modifier = modifier.fillMaxWidth()
    ) { parts, constraints ->
        // A window has almost no width for a moment while a phone is turned.
        val gap = minOf(3.dp.roundToPx(), constraints.maxWidth)
        val width = constraints.maxWidth - gap
        val least = minOf(116.dp.roundToPx(), width / 2)
        val first = (width * share.value).roundToInt().coerceIn(least, width - least)
        val height = maxOf(60.dp.roundToPx(), parts[0].maxIntrinsicHeight(first), parts[1].maxIntrinsicHeight(width - first))
        val a = parts[0].measure(Constraints.fixed(first, height))
        val b = parts[1].measure(Constraints.fixed(width - first, height))
        layout(constraints.maxWidth, height) { a.placeRelative(0, 0); b.placeRelative(first + gap, 0) }
    }
}

@Composable
private fun SplitPart(label: String, value: Double, color: Color, modifier: Modifier) {
    Column(modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
        Text(AppNumberFormat.number(value, "%,.2f"), style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A short state beside a row, such as "غير مدفوع" or "نقص". */
@Composable
fun Tag(text: String, color: Color, container: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(MaterialTheme.shapes.extraSmall).background(container).padding(horizontal = 8.dp, vertical = 2.dp),
        color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1
    )
}

/** The button of a page stays at the bottom, on its own ground, and covers nothing: neither the keyboard nor the system's buttons cover it. */
@Composable
fun BottomActionBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = appColors.cardBackground) {
        Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom))) {
            RowDivider()
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = if (LocalShortWindow.current) 6.dp else 10.dp), content = content)
            }
        }
    }
}

/** The figure of a page. The currency sign is smaller: the number is what is read. */
@Composable
fun BigAmount(value: Double, modifier: Modifier = Modifier, color: Color = appColors.textPrimary) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            AppNumberFormat.number(value, "%,.2f"), Modifier.alignByBaseline().weight(1f, fill = false),
            style = MaterialTheme.typography.displayLarge, color = color, maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = MaterialTheme.typography.displayLarge.fontSize)
        )
        Text("₪", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleLarge, color = color.copy(alpha = .7f))
    }
}

/** A sale in a list: who, when, whether it is still owed, and how much. */
@Composable
fun SaleRow(title: String, detail: String, amount: Double, isPaid: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title.ifBlank { "—" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!isPaid) Tag("غير مدفوع", appColors.owed, appColors.owedSoft)
        Text(
            AppNumberFormat.number(amount, "%,.2f"), Modifier.widthIn(min = 76.dp),
            style = MaterialTheme.typography.titleMedium, color = if (isPaid) appColors.textPrimary else appColors.owed,
            textAlign = TextAlign.Start, maxLines = 1 // the decimals of a list stand below each other
        )
    }
}

/** The one main action of a page. */
@Composable
fun PrimaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, description: String? = null,
    busy: Boolean = false
) {
    Button(
        onClick, modifier.heightIn(min = 48.dp), enabled = enabled && !busy, shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill, contentColor = Color.White)
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            return@Button
        }
        if (icon != null) {
            Icon(icon, description, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, if (description != null) Modifier.clearAndSetSemantics { } else Modifier, style = MaterialTheme.typography.titleMedium)
    }
}

/** Two to four choices of which one is always taken, all visible. */
@Composable
fun <T> SegmentedChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(appColors.surfaceVariant)
            .border(1.dp, appColors.border, MaterialTheme.shapes.small).padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (value, label) ->
            val taken = value == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(if (taken) appColors.brandFill else Color.Transparent)
                    .selectable(taken, role = Role.RadioButton) { onSelect(value) }.heightIn(min = 42.dp).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, style = MaterialTheme.typography.titleSmall, color = if (taken) Color.White else appColors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A long list as one panel: the rows are drawn when they are visible, and one that is removed closes up. */
fun <T> LazyListScope.panelItems(items: List<T>, key: (T) -> Any, columns: Int = 1, row: @Composable (T) -> Unit) {
    val lines = items.chunked(columns)
    itemsIndexed(lines, key = { _, line -> key(line.first()) }) { index, line ->
        val top = if (index == 0) 12.dp else 0.dp
        val bottom = if (index == lines.lastIndex) 12.dp else 0.dp
        Column(
            Modifier.animateItem(fadeInSpec = null).clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(appColors.cardBackground).padding(horizontal = 16.dp)
        ) {
            if (index > 0) RowDivider()
            if (columns == 1) row(line.first())
            else Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                line.forEach { item -> Box(Modifier.weight(1f)) { row(item) } }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** What a customer owes, on the hatching that unpaid money has everywhere. */
@Composable
fun OwedPanel(label: String, amount: Double, detail: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).hatched().padding(16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = appColors.owed)
        BigAmount(amount, color = appColors.owed)
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = appColors.owed)
    }
}

/** A secondary action of a page; several stand beside each other. */
@Composable
fun SecondaryButton(
    text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false
) {
    OutlinedButton(
        onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, appColors.border), contentPadding = PaddingValues(horizontal = 12.dp),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = appColors.cardBackground, contentColor = appColors.textPrimary)
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(icon, null, Modifier.size(20.dp), tint = if (enabled) appColors.brand else appColors.textSubtle)
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A label and its value on one line. */
@Composable
fun FactRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = appColors.textPrimary) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = valueColor, textAlign = TextAlign.End)
    }
}

/** One line of settings: what it is, its present state, and what changes it. */
@Composable
fun SettingRow(
    icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, color: Color = appColors.textSecondary,
    onClick: (() -> Unit)? = null, enabled: Boolean = true, below: (@Composable ColumnScope.() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled, onClick = onClick) else Modifier).padding(vertical = 10.dp)) {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, Modifier.size(22.dp), tint = color)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
            }
            trailing()
        }
        below?.invoke(this)
    }
}

/** What to know before acting: amber when something can go wrong, quiet otherwise. */
@Composable
fun Notice(text: String, icon: ImageVector, modifier: Modifier = Modifier, warning: Boolean = false, title: String? = null) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(if (warning) appColors.warningSoft else appColors.brandSoft).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (warning) appColors.warning else appColors.brand)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = appColors.textPrimary)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = appColors.textPrimary)
        }
    }
}

/** Less, how many, more. Each button is large enough for a finger. */
@Composable
fun QuantityStepper(
    label: String, lessDescription: String?, moreDescription: String?, onLess: () -> Unit, onMore: () -> Unit,
    modifier: Modifier = Modifier, canLess: Boolean = true, canMore: Boolean = true
) {
    Row(
        modifier.clip(MaterialTheme.shapes.small).background(appColors.surfaceVariant).border(1.dp, appColors.border, MaterialTheme.shapes.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onLess, enabled = canLess) { Icon(Icons.Rounded.Remove, lessDescription, Modifier.size(20.dp)) }
        Text(label, Modifier.widthIn(min = 44.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 1)
        IconButton(onClick = onMore, enabled = canMore) { Icon(Icons.Rounded.Add, moreDescription, Modifier.size(20.dp)) }
    }
}

/** Nothing to show, and what to do about it. */
@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, Modifier.padding(bottom = 6.dp).size(40.dp), tint = appColors.textSubtle)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (subtitle.isNotEmpty()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}
