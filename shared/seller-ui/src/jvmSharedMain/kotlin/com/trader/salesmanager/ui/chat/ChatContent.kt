package com.trader.salesmanager.ui.chat

import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.EmptyState
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.layout.heightIn
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_cancel_edit
import com.trader.salesmanager.sharedui.resources.cd_copy_messages
import com.trader.salesmanager.sharedui.resources.cd_delete_messages
import com.trader.salesmanager.sharedui.resources.cd_edit_message
import com.trader.salesmanager.sharedui.resources.cd_exit_selection
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import com.trader.salesmanager.ui.components.rememberPlainTextCopier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.PendingMessage
import com.trader.core.domain.model.ChatMessage
import com.trader.core.domain.model.MessageStatus
import com.trader.salesmanager.ui.theme.appColors
import java.util.Calendar
import java.util.Date

/** The conversation with support. [backHandler] lets the platform's back action leave the selection first. */
@Composable
fun ChatContent(
    onNavigateUp: () -> Unit,
    viewModel: ChatViewModel,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val copyText = rememberPlainTextCopier()

    // تمرير تلقائي للأسفل عند رسالة جديدة
    LaunchedEffect(state.visibleMessages.size + state.pendingMessages.size) {
        val total = state.visibleMessages.size + state.pendingMessages.size
        if (total > 0) listState.animateScrollToItem(0)
    }

    backHandler(state.isSelectionMode) {
        viewModel.cancelSelection()
    }

    if (state.showDeleteDialog) {
        DeleteOwnMessagesDialog(
            count = state.pendingOwnDeleteIds.size,
            onForMe = viewModel::confirmDeleteForMe,
            onForAll = viewModel::confirmDeleteForEveryone,
            onDismiss = viewModel::dismissDeleteDialog
        )
    }

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = {
            if (state.isSelectionMode) {
                SelectionBar(
                    count = state.selectedIds.size, canEdit = state.canEdit, canCopy = state.canCopy,
                    onClose = viewModel::cancelSelection,
                    onCopy = {
                        copyText(viewModel.buildCopyText())
                        viewModel.cancelSelection()
                    },
                    onEdit = viewModel::startEditSelected, onDelete = viewModel::requestDeleteSelected
                )
            } else {
                ScreenHeader("دعم فني", subtitle = "الإدارة متاحة للمساعدة", onNavigateUp = onNavigateUp)
            }
        },
        bottomBar = {
            ChatInputBar(
                state = state,
                onInput = viewModel::updateInput,
                onSend = viewModel::sendOrSaveMessage,
                onCancel = viewModel::cancelEdit,
                modifier = Modifier.imePadding()
            )
        }
    ) {
        padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {

            if (state.visibleMessages.isEmpty() && state.pendingMessages.isEmpty() && !state.isLoading) {
                EmptyChatState(Modifier.weight(1f))
            } else {
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(state.pendingMessages, key = {
                        "p_${it.tempId}"
                    }) {
                        pending ->
                        PendingBubble(
                            pending = pending,
                            isSending = pending.tempId in state.sendingIds,
                            onRetry = {
                                viewModel.retryMessage(pending.tempId)
                            },
                            onDismiss = {
                                viewModel.dismissFailedMessage(pending.tempId)
                            }
                        )
                    }
                    val grouped = groupMessagesByDate(state.visibleMessages)
                    grouped.forEach {
                        (dateLabel, msgs) ->

                        items(msgs, key = {
                            it.id
                        }) {
                            msg ->
                            ChatBubble(
                                msg = msg,
                                myId = state.merchantId,
                                isSelected = msg.id in state.selectedIds,
                                isSelectionMode = state.isSelectionMode,
                                onLongPress = {
                                    viewModel.onLongPress(msg)
                                },
                                onTap = {
                                    viewModel.onTap(msg)
                                }
                            )
                        }
                        item(key = "date_$dateLabel") {
                            DateDivider(dateLabel)
                        }
                    }

                    item {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

/** Takes the place of the title while messages are selected. */
@Composable
private fun SelectionBar(
    count: Int, canEdit: Boolean, canCopy: Boolean, onClose: () -> Unit, onCopy: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(appColors.brandSoft).statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, stringResource(Res.string.cd_exit_selection)) }
        Text("$count ${if (count == 1) "محددة" else "محددات"}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (canCopy) IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, stringResource(Res.string.cd_copy_messages)) }
        if (canEdit) IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, stringResource(Res.string.cd_edit_message)) }
        IconButton(onClick = onDelete, enabled = count > 0) {
            Icon(Icons.Rounded.Delete, stringResource(Res.string.cd_delete_messages), tint = if (count > 0) appColors.owed else appColors.textSubtle)
        }
    }
}

@Composable
private fun DeleteOwnMessagesDialog(
    count: Int,
    onForMe: () -> Unit,
    onForAll: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        icon = {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(appColors.owed.copy(0.1f)),
                Alignment.Center
            ) {
                Icon(Icons.Rounded.Delete, null, tint = appColors.owed, modifier = Modifier.size(24.dp))
            }
        },
        title = {
            Text(
                if (count == 1) "حذف رسالة" else "حذف $count رسائل",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                "كيف تريد حذف ${if (count == 1) "هذه الرسالة" else "هذه الرسائل"}؟",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            // حذف عند الجميع
            Button(
                onClick = onForAll,
                colors = ButtonDefaults.buttonColors(containerColor = appColors.owedFill),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.DeleteForever, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("حذف عند الجميع", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            // حذف عندي فقط
            OutlinedButton(
                onClick = onForMe,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.PersonRemove, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("حذف عندي فقط")
            }
        }
    )
}

@Composable
private fun ChatBubble(
    msg: ChatMessage,
    myId: String,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onLongPress: () -> Unit,
    onTap: () -> Unit
) {
    val isMe = msg.senderId == myId
    val haptic = LocalHapticFeedback.current

    // ✅ خلفية التحديد مع انيميشن
    val selectedBg by animateColorAsState(
        targetValue = if (isSelected) appColors.brand.copy(0.12f) else Color.Transparent,
        animationSpec = tween(200),
        label = "bubble_bg"
    )

    Row(
        modifier = Modifier
        .fillMaxWidth()
        .background(selectedBg)
        .pointerInput(isSelectionMode, msg.id) {
            detectTapGestures(
                onLongPress = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                },
                onTap = {
                    onTap()
                }
            )
        }
        .padding(vertical = 2.dp),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        // أيقونة الطرف الآخر
        if (!isMe) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(appColors.brand.copy(0.2f)),
                Alignment.Center
            ) {
                Icon(Icons.Rounded.Person, null, tint = appColors.brand, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(6.dp))
        }

        // ✅ Checkbox لكل الرسائل في وضع التحديد (ليس فقط رسائلي)
        if (isSelectionMode) {
            val checkBg by animateColorAsState(
                if (isSelected) appColors.brand else appColors.textSecondary.copy(0.6f), tween(150), label = "check_bg"
            )
            if (!isMe) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(checkBg)
                    .border(1.5.dp, if (isSelected) appColors.brand else appColors.textSubtle, CircleShape),
                    Alignment.Center
                ) {
                    if (isSelected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
                }
                Spacer(Modifier.width(6.dp))
            }
        }

        Column(horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
            // فقاعة النص
            Surface(
                shape = RoundedCornerShape(
                    topStart = if (isMe) 18.dp else 4.dp,
                    topEnd = if (isMe) 4.dp else 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 18.dp
                ),
                color = if (isMe) appColors.brandFill else appColors.cardBackground,
                modifier = Modifier.widthIn(max = 280.dp)
            ) {
                if (msg.isDeleted) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Block, null, tint = appColors.textSubtle, modifier = Modifier.size(14.dp))
                        Text("تم حذف هذه الرسالة",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic, color = appColors.textSubtle)
                    }
                } else {
                    Text(
                        msg.text,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        color = if (isMe) Color.White else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 20.sp
                    )
                }
            }
            // وقت + معدّل + علامات قراءة
            Row(
                Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (msg.isEdited && !msg.isDeleted) {
                    Text("معدّل", style = MaterialTheme.typography.labelSmall,
                        color = appColors.textSubtle)
                }
                msg.timestamp?.let { java.util.Date(it) }?.let {
                    Text(formatTime(it), style = MaterialTheme.typography.labelSmall,
                        color = appColors.textSubtle)
                }
                if (isMe && !msg.isDeleted) ReadReceipt(msg.status)
            }
        }

        // Checkbox لرسائلي في وضع التحديد
        if (isSelectionMode && isMe) {
            Spacer(Modifier.width(6.dp))
            val checkBg by animateColorAsState(
                if (isSelected) appColors.brand else appColors.textSecondary.copy(0.6f), tween(150), label = "check_me_bg"
            )
            Box(
                Modifier.size(20.dp).clip(CircleShape).background(checkBg)
                .border(1.5.dp, if (isSelected) appColors.brand else appColors.textSubtle, CircleShape),
                Alignment.Center
            ) {
                if (isSelected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun ChatInputBar(
    state: ChatUiState,
    onInput: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxWidth()
        .background(MaterialTheme.colorScheme.surface)
        .navigationBarsPadding()
    ) {
        AnimatedVisibility(state.editingMessage != null) {
            Row(
                Modifier.fillMaxWidth()
                .background(appColors.brand.copy(0.1f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Edit, null, tint = appColors.brand, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("تعديل الرسالة", style = MaterialTheme.typography.labelMedium,
                    color = appColors.brand, modifier = Modifier.weight(1f))
                IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, stringResource(Res.string.cd_cancel_edit), tint = appColors.textSubtle, modifier = Modifier.size(18.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.inputText,
                onValueChange = onInput,
                placeholder = {
                    Text("اكتب رسالة...", color = appColors.textSubtle)
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                minLines = 1,
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = appColors.brand,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(0.5f)
                )
            )
            FilledIconButton(
                onClick = onSend, modifier = Modifier.size(52.dp), shape = MaterialTheme.shapes.small,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = appColors.brandFill, contentColor = Color.White)
            ) { Icon(if (state.editingMessage != null) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Send, "إرسال") }
        }
    }
}

@Composable
private fun EmptyChatState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), Alignment.Center) { EmptyState(Icons.Rounded.Forum, "ابدأ محادثة مع الإدارة", "") }
}

@Composable
private fun ReadReceipt(status: MessageStatus) {
    val color = when (status) {
        MessageStatus.READ -> appColors.brand
        else -> appColors.textSubtle
    }
    when (status) {
        MessageStatus.READ -> {
            Box(Modifier.size(18.dp, 14.dp)) {
                Icon(Icons.Rounded.Done, null, tint = color, modifier = Modifier.size(14.dp).offset(x = 0.dp))
                Icon(Icons.Rounded.Done, null, tint = color, modifier = Modifier.size(14.dp).offset(x = 4.dp))
            }
        } else -> Icon(Icons.Rounded.Done, null, tint = color, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun PendingBubble(pending: PendingMessage, isSending: Boolean, onRetry: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Surface(
            Modifier.widthIn(max = 280.dp), shape = RoundedCornerShape(12.dp),
            color = if (pending.isFailed) appColors.owedSoft else appColors.brandSoft
        ) {
            Text(pending.text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge, color = appColors.textPrimary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isSending) {
                CircularProgressIndicator(Modifier.size(12.dp), color = appColors.brand, strokeWidth = 1.5.dp)
                Text("جاري الإرسال...", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
            } else {
                Text(
                    if (pending.isFailed) "فشل الإرسال" else "الإرسال غير مؤكد", style = MaterialTheme.typography.labelSmall,
                    color = if (pending.isFailed) appColors.owed else appColors.textSecondary
                )
                TextButton(onClick = onRetry) { Text("إعادة") }
                TextButton(onClick = onDismiss) { Text("حذف", color = appColors.owed) }
            }
        }
    }
}

@Composable
private fun DateDivider(label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(0.3f))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(0.3f))
    }
}

private fun formatTime(date: Date): String =
AppNumberFormat.formatDate("hh:mm a", date)

private fun groupMessagesByDate(messages: List<ChatMessage>): Map<String, List<ChatMessage>> {
    val today = AppNumberFormat.formatDate("dd/MM/yyyy", Date())
    val yesterday = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -1)
    }
    .time.let {
        AppNumberFormat.formatDate("dd/MM/yyyy", it)
    }
    return messages.groupBy {
        msg ->
        val d = msg.timestamp?.let { java.util.Date(it) } ?: return@groupBy "—"
        when (val k = AppNumberFormat.formatDate("dd/MM/yyyy", d)) {
            today -> "اليوم"; yesterday -> "أمس"; else -> k
        }
    }
}
