package com.trader.salesmanager.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.rounded.Settings
import com.trader.salesmanager.ui.theme.appColors
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.InstallMobile
import com.trader.salesmanager.ui.components.PrimaryButton
import com.trader.salesmanager.ui.components.SecondaryButton
import com.trader.salesmanager.ui.components.SettingRow
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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

    val waiting = hasUpdate || isReadyToInstall
    val text = when {
        isChecking -> "جاري التحقق..."
        needsInstallPermission -> "يلزم منح إذن التثبيت"
        isReadyToInstall -> "اكتمل التحميل — اضغط للتثبيت"
        isDownloading -> "جاري التحميل..."
        hasUpdate && versionName != null -> "يوجد تحديث — الإصدار $versionName"
        updateState.error != null -> updateState.error
        else -> "الإصدار الحالي v$currentVersion — اضغط للتحقق"
    }
    SettingRow(
        icon = if (isReadyToInstall) Icons.Rounded.InstallMobile else Icons.Rounded.SystemUpdate,
        title = "تحديث التطبيق",
        subtitle = text,
        color = when {
            waiting -> appColors.warning
            updateState.error != null -> appColors.owed
            else -> appColors.textSecondary
        },
        onClick = {
            when {
                isReadyToInstall -> onInstall()
                needsInstallPermission -> onOpenInstallSettings()
                else -> onCheck()
            }
        },
        enabled = !isChecking && !isDownloading,
        below = {
            val action = Modifier.padding(start = 36.dp, top = 8.dp).fillMaxWidth()
            when {
                downloadProgress != null -> {
                    LinearProgressIndicator(progress = { downloadProgress / 100f }, modifier = action)
                    Text("$downloadProgress%", Modifier.padding(start = 36.dp, top = 4.dp), style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                }
                needsInstallPermission -> SecondaryButton("فتح إعدادات التثبيت", Icons.Rounded.Settings, onOpenInstallSettings, action)
                isReadyToInstall -> PrimaryButton("تثبيت التحديث", onInstall, action)
                hasUpdate -> PrimaryButton("تحميل التحديث", onDownload, action)
            }
        }
    ) {
        if (isChecking) CircularProgressIndicator(Modifier.size(20.dp), color = appColors.textSecondary, strokeWidth = 2.dp)
        else if (!isDownloading) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = appColors.textSubtle)
    }
}
