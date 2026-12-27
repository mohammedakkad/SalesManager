package com.trader.salesmanager.util.export

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Tells at the bottom of a page that a file is in the downloads, and opens it. It goes when the page is left. */
@Stable
class SavedFileMessage internal constructor(private val scope: CoroutineScope, private val context: Context) {
    private val host = SnackbarHostState()
    internal var access: (write: () -> Unit) -> Unit = { it() }

    /** The place for the page's Scaffold: above its buttons. */
    val content: @Composable () -> Unit = { SnackbarHost(host) }

    /** Saves [export] to the downloads, tells about it and calls [onSaved]. If it fails the reason is shown instead. */
    fun save(export: ExportState.Success, onSaved: () -> Unit) = access {
        val file = File(export.filePath)
        if (saveExportToDownloads(context, file, export.fileName)) {
            tell(export, file)
            onSaved()
        }
    }

    private fun tell(export: ExportState.Success, file: File) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val answer = host.showSnackbar("تم حفظ الملف في التنزيلات", "فتح الملف", duration = SnackbarDuration.Long)
            if (answer == SnackbarResult.ActionPerformed) openExport(context, file, export.type.mimeType)
        }
    }
}

@Composable
fun rememberSavedFileMessage(): SavedFileMessage {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val access = rememberDownloadsAccess()
    return remember(scope, context) { SavedFileMessage(scope, context) }.also { it.access = access }
}

/** The generated file itself: the copy in the downloads has the same content, but no address that every Android version can hand out. */
internal fun openExport(context: Context, file: File, mimeType: String) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.provider", file), mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "لا يوجد تطبيق لفتح هذا الملف. ستجده في التنزيلات.", Toast.LENGTH_LONG).show()
    }
}
