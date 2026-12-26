package com.trader.salesmanager.ui.navigation

import androidx.compose.foundation.layout.navigationBars
import com.trader.salesmanager.ui.components.LocalShortWindow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_new_transaction
import com.trader.salesmanager.ui.free.LocalPlan
import com.trader.salesmanager.ui.free.paidFeatureOf
import com.trader.salesmanager.ui.theme.Emerald900
import com.trader.salesmanager.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

/** The main pages beside the content of a wide window. It stays in place on every page, with the new sale always on top. */
@Composable
internal fun SideNavigation(currentRoute: String?, onOpen: (String) -> Unit) {
    val section = sectionOf(currentRoute)
    Column(Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.statusBars).background(appColors.deep) // the clock stays readable above it
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom)).width(212.dp)
        .verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text(
            "مدير المبيعات", Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
            style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Button(
            { onOpen(Screen.AddTransaction.createRoute()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Emerald900)
        ) {
            Icon(Icons.Rounded.Add, stringResource(Res.string.cd_new_transaction), Modifier.size(20.dp))
            Text("عملية جديدة", Modifier.padding(start = 8.dp).clearAndSetSemantics { }, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.size(12.dp))
        val isFree = LocalPlan.current.isFree
        mainBottomNavItems.forEach {
            SideItem(it.label, it.icon, section == it.route, locked = isFree && paidFeatureOf(it.route) != null) { onOpen(it.route) }
        }
        Spacer(Modifier.size(24.dp))
        SideItem("الدعم الفني", Icons.Rounded.Forum, section == Screen.Chat.route, locked = isFree) { onOpen(Screen.Chat.route) }
        SideItem("الإعدادات", Icons.Rounded.Settings, section == Screen.Settings.route) { onOpen(Screen.Settings.route) }
    }
}

/** The same beside a page that is short or not that wide: the bottom bar, turned to the side. */
@Composable
internal fun SideRail(currentRoute: String?, onOpen: (String) -> Unit) {
    val section = sectionOf(currentRoute)
    val isFree = LocalPlan.current.isFree
    Row(Modifier.fillMaxHeight().background(appColors.cardBackground)) {
        Column(
            // It scrolls under the line of the system at the bottom, which is far from this edge.
            Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Top))
                .width(76.dp).verticalScroll(rememberScrollState()).padding(start = 6.dp, end = 6.dp, top = 2.dp)
                .windowInsetsPadding(if (LocalShortWindow.current) WindowInsets(0) else WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FilledIconButton(
                { onOpen(Screen.AddTransaction.createRoute()) }, Modifier.size(48.dp), shape = MaterialTheme.shapes.medium,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = appColors.brandFill, contentColor = Color.White)
            ) { Icon(Icons.Rounded.Add, stringResource(Res.string.cd_new_transaction)) }
            mainBottomNavItems.forEach {
                RailItem(it.label, it.icon, section == it.route, locked = isFree && paidFeatureOf(it.route) != null) { onOpen(it.route) }
            }
            RailItem("الإعدادات", Icons.Rounded.Settings, section == Screen.Settings.route) { onOpen(Screen.Settings.route) }
            // Where height is short it would be cut off; the home page and the settings lead there too.
            if (!LocalShortWindow.current) RailItem("الدعم", Icons.Rounded.Forum, section == Screen.Chat.route, locked = isFree) { onOpen(Screen.Chat.route) }
        }
        VerticalDivider(color = appColors.divider)
    }
}

@Composable
private fun RailItem(label: String, icon: ImageVector, selected: Boolean, locked: Boolean = false, onClick: () -> Unit) {
    val content = if (selected) appColors.brand else appColors.textSecondary
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(if (selected) appColors.brandSoft else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = content)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = content, maxLines = 1, softWrap = false)
            if (locked) Icon(Icons.Rounded.Lock, "يحتاج كود التفعيل", Modifier.size(10.dp), tint = content)
        }
    }
}

@Composable
private fun SideItem(label: String, icon: ImageVector, selected: Boolean, locked: Boolean = false, onClick: () -> Unit) {
    val content = if (selected) Emerald900 else Color(0xFFCFE2DB)
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(if (selected) Color(0xFFE3F0EA) else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 46.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = content)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = content)
        if (locked) Icon(Icons.Rounded.Lock, "يحتاج كود التفعيل", Modifier.size(16.dp), tint = content)
    }
}

/** The page of the side navigation that [route] belongs to, or null while a new sale is written. */
internal fun sectionOf(route: String?): String? = when (route) {
    Screen.CustomerDetails.route -> Screen.CustomersList.route
    Screen.TransactionsList.route, Screen.TransactionDetails.route, Screen.EditTransaction.route, Screen.ReturnProcess.route -> Screen.Home.route
    Screen.AddProduct.route, Screen.EditProduct.route, Screen.ProductDetail.route, Screen.InventorySession.route, Screen.StockReports.route ->
        Screen.Inventory.route
    Screen.DayTransactions.route -> Screen.Reports.route
    Screen.FreeUse.route, Screen.PaymentMethods.route, Screen.CashBoxes.route, Screen.Backup.route, Screen.Sessions.route, Screen.EmployeeManagement.route ->
        Screen.Settings.route
    else -> route
}

/** Pages that hold something not saved yet: leaving them from the side navigation asks first. */
internal fun holdsUnsavedWork(route: String?): Boolean = when (route) {
    Screen.AddTransaction.route, Screen.EditTransaction.route, Screen.InvoiceItems.route, Screen.ReturnProcess.route,
    Screen.AddProduct.route, Screen.EditProduct.route, Screen.InventorySession.route -> true
    else -> false
}
