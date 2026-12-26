package com.trader.salesmanager.ui.settings.backup

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel

/** The shared backup page with Android's file picker, share sheet and toasts. */
@Composable
fun BackupScreen(
    onNavigateUp: () -> Unit,
    viewModel: BackupViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) {
            viewModel.onImportFileCancelled()
            return@rememberLauncherForActivityResult
        }
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
        }
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use(BackupArchive::read)
        } catch (_: BackupException.TooLarge) {
            viewModel.onImportTooLarge()
            return@rememberLauncherForActivityResult
        } catch (_: SecurityException) {
            viewModel.onImportPermissionDenied()
            return@rememberLauncherForActivityResult
        } catch (e: Exception) {
            android.util.Log.e(BACKUP_LOG_TAG, "Failed to read picked URI: ${e.message}", e)
            viewModel.onImportBytes(null)
            return@rememberLauncherForActivityResult
        }
        viewModel.onImportBytes(bytes)
    }

    LaunchedEffect(uiState.error) {
        uiState.error?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            viewModel.clearError()
        }
    }

    LaunchedEffect(uiState.successMessage) {
        uiState.successMessage?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.clearSuccess()
        }
    }

    LaunchedEffect(uiState.shareFilePath) {
        if (uiState.shareFilePath != null) {
            viewModel.shareExportedFile()
        }
    }

    if (uiState.showExportPasswordDialog) {
        ExportPasswordDialog(
            onConfirm = viewModel::confirmExportPassword,
            onDismiss = viewModel::dismissExportPasswordDialog
        )
    }

    if (uiState.showImportPasswordDialog) {
        ImportPasswordDialog(
            onConfirm = viewModel::confirmImportPassword,
            onDismiss = viewModel::dismissImportPasswordDialog
        )
    }

    if (uiState.showImportConfirmDialog) {
        ImportConfirmDialog(
            onConfirm = viewModel::confirmImport,
            onDismiss = viewModel::dismissImportConfirm
        )
    }

    BackupContent(
        onNavigateUp = onNavigateUp,
        lastBackupAt = uiState.lastBackupAt,
        isExporting = uiState.isExporting,
        isImporting = uiState.isImporting,
        onExport = viewModel::requestExport,
        onImport = {
            importLauncher.launch(
                arrayOf(
                    "application/octet-stream",
                    "application/zip",
                    "application/json",
                    "*/*"
                )
            )
        }
    )
}
