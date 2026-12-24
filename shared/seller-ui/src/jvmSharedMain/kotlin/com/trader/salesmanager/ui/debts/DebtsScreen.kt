package com.trader.salesmanager.ui.debts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.Customer
import com.trader.core.util.format.AppNumberFormat
import com.trader.salesmanager.ui.components.EmptyState
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.ModernSearchBar
import com.trader.salesmanager.ui.components.OwedPanel
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.SegmentedChoice
import com.trader.salesmanager.ui.components.panelItems
import com.trader.salesmanager.ui.theme.appColors
import java.net.URLEncoder

/** How the platform reaches a customer: [call] gets the phone number, [open] a WhatsApp link with the text in it. */
class DebtContact(val storeName: String, val call: (phone: String) -> Unit, val open: (link: String) -> Unit)

private const val SEARCH_FROM = 6

/**
 * Who owes money, how much and since when. The summary answers what to do first: the oldest debts are shown apart,
 * each age narrows the list to its customers, and a reminder is one touch away from the row.
 */
@Composable
fun DebtsScreen(
    onNavigateUp: () -> Unit,
    onCustomerClick: (Long) -> Unit,
    showNavigateUp: Boolean = true,
    contact: DebtContact? = null,
    viewModel: DebtsViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var order by rememberSaveable { mutableStateOf(DebtOrder.LARGEST) }
    var age by rememberSaveable { mutableStateOf<DebtAge?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader("الديون", subtitle = "${uiState.debts.size} زبون عليه دين", onNavigateUp = onNavigateUp.takeIf { showNavigateUp && !LocalWideLayout.current })
        }
    ) { padding ->
        if (uiState.isLoading || uiState.debts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (uiState.isLoading) CircularProgressIndicator(color = appColors.brand)
                else EmptyState(
                    Icons.Rounded.CheckCircle, "لا توجد ديون 🎉",
                    "جميع الزبائن سددوا ديونهم. عندما تحفظ عملية غير مدفوعة يظهر زبونها هنا، ومعه عمر الدين وزر لتذكيره."
                )
            }
            return@Scaffold
        }
        // An age whose last debt was just paid narrows nothing any more.
        val ages = uiState.byAge
        val narrowed = age?.takeIf { (ages[it] ?: 0.0) > 0 }
        val rows = remember(uiState, order, narrowed, query) { uiState.debts.arranged(order, narrowed, query) }
        val summary = @Composable { Summary(uiState, ages, narrowed, { age = if (narrowed == it) null else it }, onCustomerClick) }
        val controls = @Composable {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (uiState.debts.size >= SEARCH_FROM) ModernSearchBar(query, { query = it }, placeholder = "بحث بالاسم أو رقم الهاتف...")
                if (uiState.debts.size > 1) SegmentedChoice(DebtOrder.entries.map { it to it.label }, order, { order = it })
                if (narrowed != null) Narrowed(narrowed, rows.size) { age = null }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val beside = maxWidth >= 720.dp
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LazyColumn(Modifier.weight(1.4f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (!beside) item { summary() }
                    item { controls() }
                    panelItems(rows, key = { it.customer.id }) { DebtRow(it, contact) { onCustomerClick(it.customer.id) } }
                    if (rows.isEmpty()) item { EmptyState(Icons.Rounded.CheckCircle, "لا توجد نتائج", "لا يوجد زبون عليه دين بهذا الاسم أو الرقم") }
                }
                if (beside) Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { summary() }
            }
        }
    }
}

@Composable
private fun Summary(uiState: DebtsUiState, ages: Map<DebtAge, Double>, chosen: DebtAge?, onChoose: (DebtAge) -> Unit, onCustomerClick: (Long) -> Unit) {
    val sales = uiState.sales
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OwedPanel("إجمالي الديون", uiState.total, if (sales > 0) "من العمليات غير المدفوعة: ${AppNumberFormat.number(sales, "%d")}" else "")
        if (sales == 0) return@Column
        Panel(title = "أعمار الديون") {
            AgeBar(ages, Modifier.padding(top = 12.dp, bottom = 8.dp))
            for (pair in DebtAge.entries.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (one in pair) AgeCell(one, ages[one] ?: 0.0, chosen == one, Modifier.weight(1f)) { onChoose(one) }
                }
            }
            uiState.oldest?.let { oldest ->
                RowDivider(Modifier.padding(top = 8.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { onCustomerClick(oldest.customer.id) }.heightIn(min = 52.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.History, null, Modifier.size(20.dp), tint = appColors.owed)
                    Text("أقدم دين ${agoText(oldest.oldestDays ?: 0)} على ${oldest.customer.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = appColors.textSubtle)
                }
            }
        }
    }
}

/** One colour that grows stronger with the age. */
@Composable
private fun DebtAge.color(): Color = appColors.owed.copy(alpha = floatArrayOf(.28f, .5f, .74f, 1f)[ordinal]).compositeOver(appColors.cardBackground)

@Composable
private fun AgeBar(ages: Map<DebtAge, Double>, modifier: Modifier) {
    val parts = DebtAge.entries.map { it.color() to (ages[it] ?: 0.0) }.filter { it.second > 0 }
    val total = parts.sumOf { it.second }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(5.dp))) {
        val gap = 2.dp.toPx()
        val room = size.width - gap * (parts.size - 1)
        var from = 0f
        for ((color, amount) in parts) {
            val width = (room * (amount / total)).toFloat()
            drawRect(color, Offset(if (rtl) size.width - from - width else from, 0f), Size(width, size.height))
            from += width + gap
        }
    }
}

@Composable
private fun AgeCell(age: DebtAge, amount: Double, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.small
    Row(
        modifier.clip(shape).border(1.dp, if (chosen) appColors.owed else Color.Transparent, shape)
            .selectable(chosen, enabled = amount > 0, role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val color = age.color()
        Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Column {
            Text(age.label, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, maxLines = 1)
            Text(
                AppNumberFormat.number(amount, "%,.2f"), style = MaterialTheme.typography.titleSmall,
                color = if (amount > 0) appColors.textPrimary else appColors.textSubtle, maxLines = 1
            )
        }
    }
}

@Composable
private fun Narrowed(age: DebtAge, count: Int, onAll: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("زبائن عليهم دين عمره ${age.label}: $count", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onAll) { Text("عرض الكل", color = appColors.brand) }
    }
}

@Composable
private fun DebtRow(row: CustomerDebt, contact: DebtContact?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.customer.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.oldestDays != null) {
                Text(
                    if (row.sales == 1) "عملية واحدة ${agoText(row.oldestDays)}" else "${salesText(row.sales)}، الأقدم ${agoText(row.oldestDays)}",
                    style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary
                )
            }
        }
        Text(AppNumberFormat.number(row.debt, "%,.2f"), Modifier.widthIn(min = 72.dp), style = MaterialTheme.typography.titleMedium, color = appColors.owed)
        if (contact == null) return@Row
        if (row.customer.phone.isNotEmpty()) ContactButton(row.customer, row.debt, contact)
        else Spacer(Modifier.size(48.dp)) // the amounts stay below each other
    }
}

@Composable
private fun ContactButton(customer: Customer, debt: Double, contact: DebtContact) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.AutoMirrored.Rounded.Chat, "تذكير ${customer.name}", Modifier.size(22.dp), tint = appColors.brand) }
        DropdownMenu(open, { open = false }) {
            // The same two country codes as on the customer's page: which one a number belongs to is not stored.
            for (code in listOf("970", "972")) {
                DropdownMenuItem(
                    { Text("تذكير واتساب $code") }, { open = false; contact.open(reminderLink(code, customer, debt, contact.storeName)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Chat, null) }
                )
            }
            DropdownMenuItem({ Text("اتصال") }, { open = false; contact.call(customer.phone) }, leadingIcon = { Icon(Icons.Rounded.Call, null) })
        }
    }
}

/** Opens WhatsApp with the text written; the merchant still reads it and sends it. */
internal fun reminderLink(countryCode: String, customer: Customer, debt: Double, storeName: String): String {
    val text = "مرحبًا ${customer.name}، نذكّرك بأن المبلغ المتبقي عليك هو ${AppNumberFormat.number(debt, "%,.2f")} ₪. شكرًا لك." +
        if (storeName.isBlank()) "" else "\n$storeName"
    val number = customer.phone.filter { it.isDigit() }.trimStart('0')
    return "https://wa.me/$countryCode$number?text=${URLEncoder.encode(text, "UTF-8").replace("+", "%20")}"
}

internal fun salesText(count: Int): String = counted(count, "عملية واحدة", "عمليتان", "عمليات", "عملية")

internal fun agoText(days: Int): String = when {
    days < 1 -> "اليوم"
    days < 60 -> "منذ ${counted(days, "يوم", "يومين", "أيام", "يومًا")}"
    days < 365 -> "منذ ${counted(days / 30, "شهر", "شهرين", "أشهر", "شهرًا")}"
    else -> "منذ أكثر من ${counted(days / 365, "سنة", "سنتين", "سنوات", "سنة")}"
}

private fun counted(count: Int, one: String, two: String, few: String, many: String): String = when (count) {
    1 -> one
    2 -> two
    in 3..10 -> "$count $few"
    else -> "$count $many"
}
