package com.trader.salesmanager.ui.settings

import androidx.compose.runtime.saveable.rememberSaveable
import com.trader.salesmanager.ui.components.PanelColumns
import androidx.compose.foundation.layout.size
import com.trader.salesmanager.ui.free.leftText
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Lock
import com.trader.salesmanager.ui.free.LocalPlan
import com.trader.salesmanager.ui.components.LocalWideLayout
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.SettingRow
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payment
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.trader.salesmanager.ui.components.rememberPlainTextCopier
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.settings_backup_last
import com.trader.salesmanager.sharedui.resources.settings_backup_title
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.repository.LowStockAlertSettings
import com.trader.core.domain.repository.LowStockSettingsRepository
import com.trader.core.domain.repository.StoreSettings
import com.trader.salesmanager.ui.settings.backup.formatLastBackupRelative
import com.trader.salesmanager.ui.theme.isDarkTheme
import com.trader.salesmanager.ui.theme.toggleTheme
import kotlinx.coroutines.launch
import com.trader.salesmanager.ui.theme.appColors

/**
 * The settings of the seller app. What only one platform has comes from outside: the alert schedule, the message after
 * copying, and the card for updating the app.
 */
@Composable
fun SettingsContent(
    storeSettings: StoreSettings,
    lowStockSettingsRepository: LowStockSettingsRepository,
    onNavigateUp: () -> Unit,
    onNavigateToPaymentMethods: () -> Unit,
    onNavigateToCashBoxes: () -> Unit,
    onNavigateToChat: () -> Unit,
    onNavigateToBackup: () -> Unit,
    onMerchantCodeCopied: () -> Unit,
    /** Starts the daily stock check at this hour, or stops it (null). */
    scheduleLowStockCheck: (hour: Int?) -> Unit,
    appUpdateItem: @Composable () -> Unit
) {
    val copyText = rememberPlainTextCopier()
    val plan = LocalPlan.current
    val scope = rememberCoroutineScope()

    val storeName by storeSettings.storeName.collectAsState(initial = "")
    val merchantCode by storeSettings.merchantCode.collectAsState(initial = "")
    val lastBackupAt by storeSettings.lastBackupAt.collectAsState(initial = null)
    val backupSubtitle = stringResource(
        Res.string.settings_backup_last,
        formatLastBackupRelative(lastBackupAt)
    )
    val lowStockSettings by lowStockSettingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = LowStockAlertSettings())

    var showStoreNameDialog by rememberSaveable { mutableStateOf(false) }

    if (showStoreNameDialog) {
        StoreNameDialog(
            currentName = storeName,
            onSave = { name ->
                scope.launch { storeSettings.setStoreName(name) }
                showStoreNameDialog = false
            },
            onDismiss = { showStoreNameDialog = false }
        )
    }

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = { ScreenHeader("الإعدادات", onNavigateUp = onNavigateUp.takeIf { !LocalWideLayout.current }) }
    ) { padding ->
        PanelColumns(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            Panel(title = "المحل") {
                SettingItem(Icons.Rounded.Store, "اسم المحل", storeName.ifEmpty { "غير محدد — اضغط لتحديده" }, onClick = { showStoreNameDialog = true })
                RowDivider()
                if (plan.isFree) {
                    SettingItem(Icons.Rounded.HourglassBottom, "الاستخدام المجاني", plan.usage?.let(::leftText).orEmpty(), onClick = plan.showFreeUse)
                    RowDivider()
                    SettingItem(Icons.Rounded.Key, "إدخال كود التفعيل", "يفتح كل المميزات بلا حد للعمليات", onClick = plan.enterCode)
                } else {
                    MerchantCodeItem(merchantCode) {
                        copyText(merchantCode)
                        onMerchantCodeCopied()
                    }
                }
            }
            Panel(title = "المال") {
                SettingItem(Icons.Rounded.Payment, "طرق الدفع", "إدارة طرق دفع التاجر", onClick = onNavigateToPaymentMethods)
                RowDivider()
                SettingItem(Icons.Rounded.Savings, "الصناديق", "رصيد كل طريقة دفع لحظياً", locked = plan.isFree, onClick = onNavigateToCashBoxes)
            }
            Panel(title = "العرض والتنبيهات") {
                DarkModeSettingItem()
                RowDivider()
                DigitSystemSettingItem(onChange = storeSettings::setDigitSystem)
                RowDivider()
                LowStockAlertsSettingItem(
                    settings = lowStockSettings,
                    onEnabledChange = { enabled ->
                        scope.launch {
                            lowStockSettingsRepository.setEnabled(enabled)
                            scheduleLowStockCheck(if (enabled) lowStockSettings.preferredHour else null)
                        }
                    },
                    onHourChange = { hour ->
                        scope.launch {
                            lowStockSettingsRepository.setPreferredHour(hour)
                            if (lowStockSettings.enabled) scheduleLowStockCheck(hour)
                        }
                    }
                )
            }
            Panel(title = "التطبيق") {
                SettingItem(Icons.Rounded.Backup, stringResource(Res.string.settings_backup_title), backupSubtitle, locked = plan.isFree, onClick = onNavigateToBackup)
                RowDivider()
                SettingItem(Icons.Rounded.SupportAgent, "الدعم الفني", "تواصل مع الإدارة مباشرة", locked = plan.isFree, onClick = onNavigateToChat)
                RowDivider()
                appUpdateItem()
            }
        }
    }
}

@Composable
private fun LowStockAlertsSettingItem(settings: LowStockAlertSettings, onEnabledChange: (Boolean) -> Unit, onHourChange: (Int) -> Unit) {
    SettingRow(
        Icons.Rounded.NotificationsActive, "تنبيهات نقص المخزون", if (settings.enabled) "مفعّلة يومياً مع منع التكرار" else "متوقفة",
        below = {
            Row(
                Modifier.padding(start = 36.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("وقت التنبيه", style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                listOf(LowStockAlertSettings.MORNING_HOUR to "صباحاً", LowStockAlertSettings.EVENING_HOUR to "مساءً").forEach { (hour, label) ->
                    FilterChip(settings.preferredHour == hour, { onHourChange(hour) }, { Text(label) }, enabled = settings.enabled)
                }
            }
        }
    ) { Switch(settings.enabled, onEnabledChange) }
}

@Composable
private fun MerchantCodeItem(merchantCode: String, onCopy: () -> Unit) {
    SettingRow(Icons.Rounded.Key, "كود التاجر", merchantCode.ifEmpty { "سيظهر الكود بعد تفعيل الحساب" }) {
        IconButton(onClick = onCopy, enabled = merchantCode.isNotBlank()) { Icon(Icons.Rounded.ContentCopy, "نسخ كود التاجر") }
    }
}

@Composable
private fun StoreNameDialog(
    currentName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Store, null, tint = appColors.brand) },
        title = { Text("اسم المحل", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("أدخل اسم محلك") },
                placeholder = { Text("مثال: سوبر ماركت النور") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(input.trim()) },
                enabled = input.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) { Text("حفظ") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("إلغاء") } },
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun DarkModeSettingItem() {
    val isDark = isDarkTheme
    val toggle = toggleTheme
    SettingRow(
        if (isDark) Icons.Rounded.DarkMode else Icons.Rounded.LightMode, "المظهر",
        if (isDark) "الوضع الليلي مفعّل" else "الوضع النهاري مفعّل"
    ) { Switch(isDark, { toggle() }) }
}

/** A setting that opens something; one that is [locked] opens what it needs. */
@Composable
fun SettingItem(icon: ImageVector, title: String, subtitle: String, color: Color = appColors.textSecondary, locked: Boolean = false, onClick: () -> Unit) {
    SettingRow(icon, title, subtitle, color = color, onClick = onClick) {
        if (locked) Icon(Icons.Rounded.Lock, "يحتاج كود التفعيل", Modifier.size(18.dp), tint = appColors.textSubtle)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = appColors.textSubtle)
    }
}
