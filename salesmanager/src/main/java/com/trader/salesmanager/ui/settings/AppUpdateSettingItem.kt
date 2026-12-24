package com.trader.salesmanager.ui.settings

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.theme.Slate600
import com.trader.salesmanager.ui.theme.UnpaidAmber
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.salesmanager.update.AppUpdateDownloader
import com.trader.salesmanager.update.AppUpdateUiState
import com.trader.salesmanager.update.AppUpdateViewModel

/** Checking for, downloading and installing a new APK; it reads the install permission again when the user comes back. */
@Composable
internal fun AppUpdateSettingItem(updateViewModel: AppUpdateViewModel) {
    val context = LocalContext.current
    val currentVersion = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (_: PackageManager.NameNotFoundException) {
            "1.0.0"
        }
    }

    val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()
    var canInstall by remember(context) {
        mutableStateOf(AppUpdateDownloader.canInstallUnknownApps(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstall = AppUpdateDownloader.canInstallUnknownApps(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    UpdateSettingItem(
        currentVersion = currentVersion,
        updateState = updateState,
        canInstallUnknownApps = canInstall,
        onCheck = { updateViewModel.checkForUpdate() },
        onDownload = { updateViewModel.startDownload() },
        onInstall = { updateViewModel.installUpdate() },
        onOpenInstallSettings = { updateViewModel.openInstallSettings() }
    )
}

@Composable
private fun UpdateSettingItem(
    currentVersion: String,
    updateState: AppUpdateUiState,
    canInstallUnknownApps: Boolean,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenInstallSettings: () -> Unit
) {
    val isChecking = updateState.isChecking
    val isDownloading = updateState.downloadProgress != null
    val isReadyToInstall = updateState.isReadyToInstall
    val hasUpdate = updateState.updateAvailable
    val versionName = updateState.updateInfo?.versionName
    val downloadProgress = updateState.downloadProgress
    val needsInstallPermission = (hasUpdate || isReadyToInstall) && !canInstallUnknownApps

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isChecking && !isDownloading) {
                when {
                    isReadyToInstall -> onInstall()
                    needsInstallPermission -> onOpenInstallSettings()
                    else -> onCheck()
                }
            },
        shape = RoundedCornerShape(14.dp),
        elevation = CardDefaults.cardElevation(1.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                hasUpdate || isReadyToInstall -> UnpaidAmber.copy(0.06f)
                else -> MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            (if (hasUpdate || isReadyToInstall) UnpaidAmber else Slate600).copy(0.12f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isChecking -> CircularProgressIndicator(
                            Modifier.size(22.dp),
                            color = Slate600,
                            strokeWidth = 2.dp
                        )
                        isReadyToInstall -> Icon(
                            Icons.Rounded.InstallMobile,
                            null,
                            tint = UnpaidAmber
                        )
                        hasUpdate -> Icon(
                            Icons.Rounded.SystemUpdate,
                            null,
                            tint = UnpaidAmber
                        )
                        else -> Icon(
                            Icons.Rounded.CheckCircle,
                            null,
                            tint = Slate600
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "تحديث التطبيق",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        when {
                            isChecking -> "جاري التحقق..."
                            needsInstallPermission -> "يلزم منح إذن التثبيت"
                            isReadyToInstall -> "اكتمل التحميل — اضغط للتثبيت"
                            isDownloading -> "جاري التحميل... ${downloadProgress ?: 0}%"
                            hasUpdate && versionName != null ->
                                "يوجد تحديث — الإصدار $versionName"
                            updateState.error != null -> updateState.error
                            else -> "الإصدار الحالي v$currentVersion — اضغط للتحقق"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            hasUpdate || isReadyToInstall -> UnpaidAmber
                            updateState.error != null -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                if (!isChecking && !isDownloading) {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when {
                isDownloading && downloadProgress != null -> {
                    Spacer(Modifier.size(12.dp))
                    LinearProgressIndicator(
                        progress = { downloadProgress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "$downloadProgress%",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                needsInstallPermission -> {
                    Spacer(Modifier.size(12.dp))
                    OutlinedButton(
                        onClick = onOpenInstallSettings,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("فتح إعدادات التثبيت")
                    }
                }
                hasUpdate && !isReadyToInstall && !isDownloading && canInstallUnknownApps -> {
                    Spacer(Modifier.size(12.dp))
                    Button(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = UnpaidAmber)
                    ) {
                        Text("تحميل التحديث")
                    }
                }
                isReadyToInstall && canInstallUnknownApps -> {
                    Spacer(Modifier.size(12.dp))
                    Button(
                        onClick = onInstall,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = UnpaidAmber)
                    ) {
                        Text("تثبيت التحديث")
                    }
                }
            }
        }
    }
}
