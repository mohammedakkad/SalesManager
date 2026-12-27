package com.trader.salesmanager.util.export

import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_dismiss_error
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.components.RowDivider
import com.trader.salesmanager.ui.components.SettingRow
import com.trader.salesmanager.ui.theme.appColors
import com.trader.salesmanager.util.pdf.PdfPrintManager
import kotlinx.coroutines.launch
import java.io.File

/**
 * زر التصدير + Sheet الإجراءات.
 *
 * Context يُستخدم هنا فقط (Composable = UI layer) — وليس في ViewModel.
 * كل Intent/FileProvider/MediaStore ينطلق من هنا.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportActionButton(
    target: ExportTarget,
    state: ExportState,
    onExport: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current // ← Context في الـ Composable ✅
    val haptic = LocalHapticFeedback.current
    var showSheet by remember {
        mutableStateOf(false)
    }

    val access = rememberDownloadsAccess()

    LaunchedEffect(state) {
        if (state is ExportState.Success) showSheet = true
    }

    // ── زر التصدير ────────────────────────────────────────────
    val isLoading = state is ExportState.Loading

    OutlinedButton(
        onClick = {
            if (!isLoading) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress); onExport()
            }
        },
        modifier = modifier.height(48.dp),
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, appColors.border),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = appColors.cardBackground, contentColor = appColors.brand)
    ) {
        AnimatedContent(isLoading, transitionSpec = {
            fadeIn(tween(200)) togetherWith fadeOut(tween(150))
        }, label = "btn") {
            loading ->
            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = appColors.brand)
                    Text((state as? ExportState.Loading)?.message ?: "جارٍ...",
                        color = appColors.textSubtle, style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.FileDownload, null, Modifier.size(18.dp))
                    Text("${target.icon} تصدير ${target.label}",
                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    // ── Sheet الإجراءات ───────────────────────────────────────
    if (showSheet && state is ExportState.Success) {
        val file = File(state.filePath)
        ExportSuccessSheet(
            state = state,
            onShare = {
                ExportManager.shareFile(context, file, state.type.mimeType); showSheet = false
            },
            onWhatsApp = {
                ExportManager.shareToWhatsApp(context, file, state.type.mimeType); showSheet = false
            },
            onDownload = {
                access {
                    if (saveExportToDownloads(context, file, state.fileName)) showSheet = false
                }
            },
            onPrint = if (state.type == ExportType.PDF) {
                {
                    PdfPrintManager.print(context, file, state.fileName)
                    showSheet = false
                }
            } else {
                null
            },
            onDismiss = {
                showSheet = false
            }
        )
    }

    // ── خطأ ───────────────────────────────────────────────────
    if (state is ExportState.Error) {
        ExportErrorBar(message = state.message, onRetry = onExport, onDismiss = onDismissError)
    }
}

// ── Bottom Sheet ──────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportSuccessSheet(
    state: ExportState.Success,
    onShare: () -> Unit,
    onWhatsApp: () -> Unit,
    onDownload: () -> Unit,
    onPrint: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss = {
        scope.launch {
            sheetState.hide(); onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = appColors.cardBackground,
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 8.dp).size(40.dp, 4.dp)
                .clip(RoundedCornerShape(50)).background(appColors.divider))
        }
    ) {
        ExportActions("جاهز للمشاركة", state.fileName, onShare, onWhatsApp, onDownload, onPrint, onClose = { dismiss() })
    }
}

/** The file that is ready, and what can be done with it. */
@Composable
private fun ExportActions(
    title: String, fileName: String, onShare: () -> Unit, onWhatsApp: () -> Unit, onDownload: () -> Unit, onPrint: (() -> Unit)?, onClose: () -> Unit
) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(fileName, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
        Spacer(Modifier.height(8.dp))
        SheetAction(Icons.Rounded.Share, "مشاركة", "عبر أي تطبيق", onShare)
        RowDivider()
        SheetAction(Icons.AutoMirrored.Rounded.Chat, "واتساب", "إرسال مباشر", onWhatsApp)
        RowDivider()
        onPrint?.let {
            SheetAction(Icons.Rounded.Print, "طباعة", "عبر خدمة الطباعة", it)
            RowDivider()
        }
        SheetAction(Icons.Rounded.Download, "تنزيل", "حفظ في التنزيلات", onDownload)
        TextButton(onClick = onClose, Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text("إغلاق", color = appColors.textSecondary) }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    SettingRow(icon, title, subtitle, color = appColors.brand, onClick = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick()
    })
}

@Composable
private fun ExportErrorBar(message: String, onRetry: () -> Unit, onDismiss: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(16.dp), MaterialTheme.shapes.small, color = appColors.owedSoft) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = appColors.owed, modifier = Modifier.size(20.dp))
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = appColors.textPrimary)
            TextButton(onClick = onRetry) { Text("إعادة", color = appColors.owed) }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, stringResource(Res.string.cd_dismiss_error), tint = appColors.owed, modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ── Standalone Sheet — يُستخدم عند الحاجة لفتح Sheet بدون زر ExportActionButton ──
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSuccessBottomSheet(
    state: ExportState.Success,
    onShare: () -> Unit,
    onWhatsApp: () -> Unit,
    onDownload: () -> Unit,
    onPrint: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = appColors.cardBackground,
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 8.dp)
                .size(40.dp, 4.dp).clip(RoundedCornerShape(50)).background(appColors.divider))
        }
    ) {
        ExportActions("الملف جاهز", state.fileName, onShare, onWhatsApp, onDownload, onPrint, onClose = { scope.launch { sheetState.hide(); onDismiss() } })
    }
}
