package com.trader.salesmanager.ui.settings.backup

import com.trader.salesmanager.ui.components.PanelColumns
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Panel
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.components.SettingRow
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.backup_cancel
import com.trader.salesmanager.sharedui.resources.backup_confirm_body
import com.trader.salesmanager.sharedui.resources.backup_confirm_no
import com.trader.salesmanager.sharedui.resources.backup_confirm_title
import com.trader.salesmanager.sharedui.resources.backup_confirm_yes
import com.trader.salesmanager.sharedui.resources.backup_export_confirm
import com.trader.salesmanager.sharedui.resources.backup_export_password_body
import com.trader.salesmanager.sharedui.resources.backup_export_password_title
import com.trader.salesmanager.sharedui.resources.backup_export_subtitle
import com.trader.salesmanager.sharedui.resources.backup_export_title
import com.trader.salesmanager.sharedui.resources.backup_import_password_body
import com.trader.salesmanager.sharedui.resources.backup_import_password_title
import com.trader.salesmanager.sharedui.resources.backup_import_subtitle
import com.trader.salesmanager.sharedui.resources.backup_import_title
import com.trader.salesmanager.sharedui.resources.backup_import_unlock
import com.trader.salesmanager.sharedui.resources.backup_last_label
import com.trader.salesmanager.sharedui.resources.backup_password_confirm_label
import com.trader.salesmanager.sharedui.resources.backup_password_label
import com.trader.salesmanager.sharedui.resources.backup_password_lost_warning
import com.trader.salesmanager.sharedui.resources.backup_reassurance
import com.trader.salesmanager.sharedui.resources.backup_subtitle
import com.trader.salesmanager.sharedui.resources.backup_tip_body
import com.trader.salesmanager.sharedui.resources.backup_tip_title
import com.trader.salesmanager.sharedui.resources.backup_title
import com.trader.salesmanager.ui.input.LocalComputerInput
import com.trader.salesmanager.ui.input.submitOnEnter
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.ui.theme.appColors

/** Saves the store to an encrypted file and restores it. The platform writes, shares and picks the file. */
@Composable
fun BackupContent(
    onNavigateUp: () -> Unit,
    lastBackupAt: Long?,
    isExporting: Boolean,
    isImporting: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit
) {
    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            ScreenHeader(stringResource(Res.string.backup_title), subtitle = stringResource(Res.string.backup_subtitle), onNavigateUp = onNavigateUp)
        }
    ) { padding ->
        PanelColumns(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), most = 2
        ) {
            Panel {
                Column(Modifier.padding(vertical = 16.dp)) {
                    Text(stringResource(Res.string.backup_last_label), style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                    Text(formatLastBackupRelative(lastBackupAt), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(Res.string.backup_reassurance), style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
                }
            }
            Panel {
                BackupAction(
                    Icons.Rounded.Backup, stringResource(Res.string.backup_export_title), stringResource(Res.string.backup_export_subtitle),
                    isLoading = isExporting, enabled = !isImporting && !isExporting, onClick = onExport
                )
                RowDivider()
                BackupAction(
                    Icons.Rounded.Restore, stringResource(Res.string.backup_import_title), stringResource(Res.string.backup_import_subtitle),
                    isLoading = isImporting, enabled = !isImporting && !isExporting, onClick = onImport
                )
            }
            Notice(stringResource(Res.string.backup_tip_body), Icons.Rounded.Shield, title = stringResource(Res.string.backup_tip_title))
        }
    }
}

@Composable
private fun BackupAction(icon: ImageVector, title: String, subtitle: String, isLoading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    SettingRow(icon, title, subtitle, Modifier.alpha(if (enabled || isLoading) 1f else .5f), appColors.brand, onClick, enabled) {
        if (isLoading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = appColors.textSubtle)
    }
}

/** Asks for the password of a new backup, twice. */
@Composable
fun ExportPasswordDialog(
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, null, tint = appColors.brand) },
        title = {
            Text(stringResource(Res.string.backup_export_password_title), fontWeight = FontWeight.Bold)
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(Res.string.backup_export_password_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = appColors.warning.copy(0.12f)),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Rounded.Warning, null, tint = appColors.warning, modifier = Modifier.size(20.dp))
                        Text(
                            stringResource(Res.string.backup_password_lost_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(Res.string.backup_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(Res.string.backup_password_confirm_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                        .submitOnEnter(LocalComputerInput.current, password.isNotBlank() && confirm.isNotBlank()) { onConfirm(password, confirm) }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password, confirm) },
                enabled = password.isNotBlank() && confirm.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) {
                Text(stringResource(Res.string.backup_export_confirm))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(Res.string.backup_cancel))
            }
        },
        shape = RoundedCornerShape(12.dp)
    )
}

/** Asks for the password of a picked backup. */
@Composable
fun ImportPasswordDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Key, null, tint = appColors.brand) },
        title = {
            Text(stringResource(Res.string.backup_import_password_title), fontWeight = FontWeight.Bold)
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(Res.string.backup_import_password_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(Res.string.backup_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().submitOnEnter(LocalComputerInput.current, password.isNotBlank()) { onConfirm(password) }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = password.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) {
                Text(stringResource(Res.string.backup_import_unlock))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(Res.string.backup_cancel))
            }
        },
        shape = RoundedCornerShape(12.dp)
    )
}

/** Restoring replaces everything on the device, so it is confirmed first. */
@Composable
fun ImportConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Rounded.Warning, null, tint = appColors.brand)
        },
        title = {
            Text(
                stringResource(Res.string.backup_confirm_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                stringResource(Res.string.backup_confirm_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
            ) {
                Text(stringResource(Res.string.backup_confirm_yes))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(Res.string.backup_confirm_no))
            }
        },
        shape = RoundedCornerShape(12.dp)
    )
}
