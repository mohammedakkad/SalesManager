package com.trader.salesmanager.util.export

import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat.checkSelfPermission
import java.io.File

/** Keep the generated file available to the user when Android cannot save it. */
fun saveExportToDownloads(context: Context, file: File, displayName: String): Boolean {
    val saved = ExportManager.saveToDownloads(context, file, displayName)
    if (!saved) Toast.makeText(context, "تعذر حفظ الملف. حاول مرة أخرى.", Toast.LENGTH_LONG).show()
    return saved
}

/**
 * Runs what writes to the downloads. Since Android 10 every application may; before that the user is asked, and what
 * was wanted goes on with the answer.
 */
@Composable
internal fun rememberDownloadsAccess(): (write: () -> Unit) -> Unit {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return { write -> write() }
    val context = LocalContext.current
    val wanted = remember { mutableListOf<() -> Unit>() }
    val question = rememberLauncherForActivityResult(RequestPermission()) { allowed ->
        val write = wanted.removeLastOrNull()
        wanted.clear()
        if (allowed) write?.invoke()
        else Toast.makeText(context, "اسمح بالوصول إلى التخزين من إعدادات الهاتف لحفظ الملف، أو شاركه.", Toast.LENGTH_LONG).show()
    }
    return { write ->
        if (checkSelfPermission(context, WRITE_EXTERNAL_STORAGE) == PERMISSION_GRANTED) write()
        else { wanted += write; question.launch(WRITE_EXTERNAL_STORAGE) }
    }
}
