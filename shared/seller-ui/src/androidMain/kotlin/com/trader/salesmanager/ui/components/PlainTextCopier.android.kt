package com.trader.salesmanager.ui.components

import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.toClipEntry

internal actual fun plainTextClipEntry(text: String): ClipEntry = ClipData.newPlainText("plain text", text).toClipEntry()
