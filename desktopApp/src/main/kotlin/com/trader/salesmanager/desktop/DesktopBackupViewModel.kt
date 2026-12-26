package com.trader.salesmanager.desktop

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trader.core.data.repository.LAST_BACKUP_AT_PREFERENCE
import com.trader.salesmanager.ui.settings.backup.BACKUP_FILE_EXTENSION
import com.trader.salesmanager.ui.settings.backup.BackupArchive
import com.trader.salesmanager.ui.settings.backup.BackupCrypto
import com.trader.salesmanager.ui.settings.backup.BackupException
import com.trader.salesmanager.ui.settings.backup.BackupLedger
import com.trader.salesmanager.ui.settings.backup.BackupPayload
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DesktopBackupState(
    val isExporting: Boolean = false,
    val isImporting: Boolean = false,
    val asksNewPassword: Boolean = false,
    /** An encrypted backup that waits for its password. */
    val locked: ByteArray? = null,
    /** A readable backup that waits for the user's confirmation. */
    val pending: BackupPayload? = null,
    val message: String? = null
)

/** The backup page on the desktop. The file format, its encryption and the restore are the shared ones of Android. */
class DesktopBackupViewModel(
    private val ledger: BackupLedger,
    private val store: DataStore<Preferences>,
    private val saver: FileSaver = FileSaver("حفظ النسخة الاحتياطية", ".$BACKUP_FILE_EXTENSION"),
    private val chooseBackup: suspend () -> File? = { askWhatToOpen("اختيار نسخة احتياطية") }
) : ViewModel() {
    private val _state = MutableStateFlow(DesktopBackupState())
    val state: StateFlow<DesktopBackupState> = _state.asStateFlow()

    fun requestExport() = _state.update { if (it.isExporting) it else it.copy(asksNewPassword = true) }

    fun dismiss() = _state.update { it.copy(asksNewPassword = false, locked = null, pending = null) }

    fun messageShown() = _state.update { it.copy(message = null) }

    fun export(password: String, again: String) {
        if (_state.value.isExporting) return
        if (password.isBlank()) return say("أدخل كلمة المرور")
        if (password != again) return say("كلمتا المرور غير متطابقتين")
        _state.update { it.copy(asksNewPassword = false, isExporting = true) }
        val secret = password.toCharArray()
        viewModelScope.launch {
            try {
                val name = "sales_backup_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US))
                val file = saver.save(name) { it.writeBytes(BackupArchive.seal(ledger.collect(), secret)) }
                if (file != null) {
                    store.edit { it[LAST_BACKUP_AT_PREFERENCE] = System.currentTimeMillis() }
                    say("تم حفظ النسخة الاحتياطية")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                say("تعذّر إنشاء النسخة الاحتياطية. حاول مرة أخرى.")
            } finally {
                secret.fill('\u0000')
                _state.update { it.copy(isExporting = false) }
            }
        }
    }

    fun chooseImport() {
        if (_state.value.isImporting) return
        viewModelScope.launch {
            val file = chooseBackup() ?: return@launch
            val bytes = try {
                withContext(Dispatchers.IO) { file.inputStream().use(BackupArchive::read) }
            } catch (_: BackupException.TooLarge) {
                return@launch say(reason(BackupException.TooLarge))
            } catch (_: java.io.IOException) {
                return@launch say("تعذّر قراءة الملف المحدد.")
            }
            if (BackupCrypto.isEncryptedBackup(bytes)) _state.update { it.copy(locked = bytes) } else read(bytes, null)
        }
    }

    fun unlock(password: String) {
        val bytes = _state.value.locked ?: return
        if (password.isBlank()) return say("أدخل كلمة المرور")
        _state.update { it.copy(locked = null) }
        viewModelScope.launch { read(bytes, password.toCharArray()) }
    }

    fun restore() {
        val payload = _state.value.pending ?: return
        if (_state.value.isImporting) return
        _state.update { it.copy(isImporting = true, pending = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ledger.restore(payload) }
                say("تم استيراد النسخة الاحتياطية بنجاح")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                say(reason(error))
            } finally {
                _state.update { it.copy(isImporting = false) }
            }
        }
    }

    private suspend fun read(bytes: ByteArray, password: CharArray?) {
        try {
            val payload = withContext(Dispatchers.IO) { BackupArchive.open(bytes, password) }
            ledger.validate(payload)
            _state.update { it.copy(pending = payload) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            say(reason(error))
        } finally {
            password?.fill('\u0000')
        }
    }

    private fun say(message: String) = _state.update { it.copy(message = message) }

    private fun reason(error: Exception) = when (error) {
        is BackupException.NewerBackupVersion -> "هذه النسخة الاحتياطية من إصدار أحدث من التطبيق، يرجى تحديث التطبيق أولاً"
        is BackupException.UnsupportedBackupVersion -> "إصدار النسخة الاحتياطية (${error.found}) لم يعد مدعوماً"
        BackupException.WrongPasswordOrCorrupted -> "كلمة المرور غير صحيحة أو الملف تالف"
        BackupException.InvalidFile -> "الملف المحدد ليس نسخة احتياطية صالحة. اختر ملفاً صادراً من هذا التطبيق."
        BackupException.Corrupted -> "الملف تالف أو غير صالح."
        BackupException.TooLarge -> "الملف أكبر مما يستطيع هذا الجهاز قراءته."
        BackupException.EmptyBackup -> "النسخة الاحتياطية فارغة ولا تحتوي بيانات."
        else -> "تعذّر استيراد النسخة. تحقق من الملف وحاول مجدداً."
    }
}
