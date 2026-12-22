package com.trader.salesmanager.ui.settings.backup

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.trader.core.data.local.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val BACKUP_LOG_TAG = "BackupRestore"

@Keep
class BackupManager(
    private val context: Context,
    private val database: AppDatabase,
    private val merchantId: String,
    private val afterRestore: () -> Unit = {},
    private val currentMerchant: (suspend () -> String)? = null
) {

    private val ledger = BackupLedger(database, merchantId, currentMerchant)

    suspend fun exportEncryptedBackup(password: CharArray): File = withContext(Dispatchers.IO) {
        try {
            val encrypted = BackupArchive.seal(ledger.collect(), password)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(context.cacheDir, "sales_backup_$timestamp.$BACKUP_FILE_EXTENSION")
            FileOutputStream(file).use { it.write(encrypted) }
            file
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(BACKUP_LOG_TAG, "Encrypted export failed: ${e.javaClass.simpleName}", e)
            throw BackupException.StorageFailed
        }
    }

    suspend fun parseBackupFromBytes(bytes: ByteArray, password: CharArray? = null): BackupPayload =
        withContext(Dispatchers.IO) {
            BackupArchive.open(bytes, password) { message, error -> Log.e(BACKUP_LOG_TAG, message, error) }
        }

    fun requiresPassword(bytes: ByteArray): Boolean = BackupCrypto.isEncryptedBackup(bytes)

    fun validatePayload(payload: BackupPayload) = ledger.validate(payload)

    suspend fun restorePayload(payload: BackupPayload) = withContext(Dispatchers.IO) {
        ledger.restore(payload)
        try { afterRestore() }
        catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(error:Exception) { Log.e(BACKUP_LOG_TAG,"Outbox wakeup deferred: ${error.javaClass.simpleName}") }
    }
}
