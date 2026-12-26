package com.trader.salesmanager.ui.settings.backup

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import com.trader.core.data.repository.LAST_BACKUP_AT_PREFERENCE
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trader.core.data.local.appDataStore
import com.trader.salesmanager.R
import com.trader.salesmanager.util.export.ExportManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

val LAST_BACKUP_AT_KEY = LAST_BACKUP_AT_PREFERENCE

data class BackupUiState(
    val lastBackupAt: Long? = null,
    val isExporting: Boolean = false,
    val isImporting: Boolean = false,
    val showExportPasswordDialog: Boolean = false,
    val showImportPasswordDialog: Boolean = false,
    val showImportConfirmDialog: Boolean = false,
    val pendingImport: BackupPayload? = null,
    val pendingEncryptedImportBytes: ByteArray? = null,
    val shareFilePath: String? = null,
    val successMessage: String? = null,
    val error: String? = null
)

class BackupViewModel(
    private val backupManager: BackupManager,
    context: Context
) : ViewModel() {

    private val context = context.applicationContext

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            context.appDataStore.data
                .map { prefs -> prefs[LAST_BACKUP_AT_KEY] }
                .collect { timestamp ->
                    _uiState.update { it.copy(lastBackupAt = timestamp) }
                }
        }
    }

    fun requestExport() {
        if (_uiState.value.isExporting) return
        _uiState.update { it.copy(showExportPasswordDialog = true, error = null) }
    }

    fun dismissExportPasswordDialog() {
        _uiState.update { it.copy(showExportPasswordDialog = false) }
    }

    fun confirmExportPassword(password: String, confirmPassword: String) {
        if (_uiState.value.isExporting) return
        if (password.isBlank()) {
            _uiState.update { it.copy(error = context.getString(R.string.backup_error_password_empty)) }
            return
        }
        if (password != confirmPassword) {
            _uiState.update { it.copy(error = context.getString(R.string.backup_error_password_mismatch)) }
            return
        }
        // Reserve synchronously so queued confirmations cannot start a second export.
        _uiState.update {
            it.copy(showExportPasswordDialog = false, isExporting = true, error = null, successMessage = null)
        }
        viewModelScope.launch {
            val passwordChars = password.toCharArray()
            try {
                val file = backupManager.exportEncryptedBackup(passwordChars)
                val now = System.currentTimeMillis()
                context.appDataStore.edit { prefs -> prefs[LAST_BACKUP_AT_KEY] = now }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastBackupAt = now,
                        shareFilePath = file.absolutePath,
                        successMessage = context.getString(R.string.backup_export_success)
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: BackupException.StorageFailed) {
                Log.e(BACKUP_LOG_TAG, "Encrypted export storage failed")
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        error = context.getString(R.string.backup_error_export_failed)
                    )
                }
            } catch (e: Exception) {
                Log.e(BACKUP_LOG_TAG, "Export failed: ${e.javaClass.simpleName}", e)
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        error = context.getString(R.string.backup_error_export_failed)
                    )
                }
            } finally {
                passwordChars.fill('\u0000')
                _uiState.update { it.copy(isExporting = false) }
            }
        }
    }

    fun onImportBytes(bytes: ByteArray?) {
        if (bytes == null) {
            _uiState.update {
                it.copy(error = context.getString(R.string.backup_error_read_failed))
            }
            return
        }
        if (backupManager.requiresPassword(bytes)) {
            _uiState.update {
                it.copy(
                    pendingEncryptedImportBytes = bytes,
                    showImportPasswordDialog = true,
                    error = null
                )
            }
            return
        }
        parseAndPrepareImport(bytes, null)
    }

    fun dismissImportPasswordDialog() {
        _uiState.update {
            it.copy(
                showImportPasswordDialog = false,
                pendingEncryptedImportBytes = null
            )
        }
    }

    fun confirmImportPassword(password: String) {
        val bytes = _uiState.value.pendingEncryptedImportBytes
        if (bytes == null) {
            dismissImportPasswordDialog()
            return
        }
        if (password.isBlank()) {
            _uiState.update { it.copy(error = context.getString(R.string.backup_error_password_empty)) }
            return
        }
        val passwordChars = password.toCharArray()
        _uiState.update { it.copy(showImportPasswordDialog = false, pendingEncryptedImportBytes = null) }
        parseAndPrepareImport(bytes, passwordChars)
    }

    private fun parseAndPrepareImport(bytes: ByteArray, password: CharArray?) {
        viewModelScope.launch {
            _uiState.update { it.copy(error = null, successMessage = null) }
            try {
                val payload = backupManager.parseBackupFromBytes(bytes, password)
                backupManager.validatePayload(payload)
                _uiState.update {
                    it.copy(
                        pendingImport = payload,
                        showImportConfirmDialog = true
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: BackupException.NewerBackupVersion) {
                Log.e(BACKUP_LOG_TAG, "Import blocked: backup version ${e.found} is newer than app")
                _uiState.update {
                    it.copy(error = context.getString(R.string.backup_error_newer_version))
                }
            } catch (e: BackupException.UnsupportedBackupVersion) {
                Log.e(BACKUP_LOG_TAG, "Import blocked: unsupported backup version ${e.found}")
                _uiState.update {
                    it.copy(
                        error = context.getString(
                            R.string.backup_error_unsupported_version,
                            e.found
                        )
                    )
                }
            } catch (_: BackupException.WrongPasswordOrCorrupted) {
                Log.e(BACKUP_LOG_TAG, "Import rejected: wrong password or corrupted encrypted backup")
                _uiState.update {
                    it.copy(error = context.getString(R.string.backup_error_wrong_password))
                }
            } catch (_: BackupException.InvalidFile) {
                Log.e(BACKUP_LOG_TAG, "Import rejected: picked file is not a valid backup archive")
                _uiState.update {
                    it.copy(error = context.getString(R.string.backup_error_invalid_file))
                }
            } catch (_: BackupException.TooLarge) {
                onImportTooLarge()
            } catch (_: BackupException.Corrupted) {
                Log.e(BACKUP_LOG_TAG, "Import rejected: backup file is corrupted or unreadable")
                _uiState.update {
                    it.copy(error = context.getString(R.string.backup_error_corrupted))
                }
            } catch (_: BackupException.EmptyBackup) {
                Log.e(BACKUP_LOG_TAG, "Import rejected: backup payload contains no merchant data")
                _uiState.update {
                    it.copy(error = context.getString(R.string.backup_error_empty))
                }
            } catch (_: BackupException.ReadFailed) {
                Log.e(BACKUP_LOG_TAG, "Import rejected: could not read picked file bytes")
                _uiState.update {
                    it.copy(error = context.getString(R.string.backup_error_read_failed))
                }
            } catch (e: Exception) {
                Log.e(BACKUP_LOG_TAG, "Import parse failed: ${e.javaClass.simpleName}", e)
                _uiState.update {
                    it.copy(error = context.getString(R.string.backup_error_import_failed))
                }
            } finally {
                password?.fill('\u0000')
            }
        }
    }

    fun onImportFileCancelled() {
        _uiState.update {
            it.copy(error = context.getString(R.string.backup_error_file_cancelled))
        }
    }

    fun onImportTooLarge() {
        Log.e(BACKUP_LOG_TAG, "Import rejected: file larger than this device can read")
        _uiState.update {
            it.copy(error = context.getString(R.string.backup_error_too_large))
        }
    }

    fun onImportPermissionDenied() {
        Log.e(BACKUP_LOG_TAG, "Import rejected: URI read permission denied")
        _uiState.update {
            it.copy(error = context.getString(R.string.backup_error_permission_denied))
        }
    }

    fun dismissImportConfirm() {
        _uiState.update {
            it.copy(showImportConfirmDialog = false, pendingImport = null)
        }
    }

    fun confirmImport() {
        val payload = _uiState.value.pendingImport ?: return
        if (_uiState.value.isImporting) return
        // Keep the prepared payload until a completed attempt decides its outcome.
        _uiState.update {
            it.copy(isImporting = true, showImportConfirmDialog = false, error = null, successMessage = null)
        }
        viewModelScope.launch {
            try {
                backupManager.restorePayload(payload)
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        pendingImport = null,
                        successMessage = context.getString(R.string.backup_import_success)
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: BackupException.NewerBackupVersion) {
                Log.e(BACKUP_LOG_TAG, "Restore blocked: backup version ${e.found} is newer than app")
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        pendingImport = null,
                        error = context.getString(R.string.backup_error_newer_version)
                    )
                }
            } catch (e: Exception) {
                Log.e(BACKUP_LOG_TAG, "Restore failed: ${e.javaClass.simpleName}", e)
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        pendingImport = null,
                        error = context.getString(R.string.backup_error_import_failed)
                    )
                }
            } finally {
                _uiState.update { it.copy(isImporting = false) }
            }
        }
    }

    fun shareExportedFile() {
        val path = _uiState.value.shareFilePath ?: return
        val file = File(path)
        if (!file.exists()) {
            _uiState.update {
                it.copy(
                    shareFilePath = null,
                    error = context.getString(R.string.backup_error_export_failed)
                )
            }
            return
        }
        ExportManager.shareFile(context, file, "application/octet-stream")
        _uiState.update { it.copy(shareFilePath = null) }
    }

    fun clearError() = _uiState.update { it.copy(error = null) }

    fun clearSuccess() = _uiState.update { it.copy(successMessage = null) }
}
