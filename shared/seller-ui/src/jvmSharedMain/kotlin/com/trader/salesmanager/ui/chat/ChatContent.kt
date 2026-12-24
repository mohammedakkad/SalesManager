package com.trader.salesmanager.ui.chat

import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.cd_cancel_edit
import com.trader.salesmanager.sharedui.resources.cd_copy_messages
import com.trader.salesmanager.sharedui.resources.cd_delete_messages
import com.trader.salesmanager.sharedui.resources.cd_edit_message
import com.trader.salesmanager.sharedui.resources.cd_exit_selection
import com.trader.salesmanager.sharedui.resources.cd_navigate_back
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.draw.drawBehind
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.graphics.Brush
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
import com.trader.salesmanager.ui.theme.Cyan500
import com.trader.salesmanager.ui.theme.DebtRed
import com.trader.salesmanager.ui.theme.Emerald400
import com.trader.salesmanager.ui.theme.Emerald500
import com.trader.salesmanager.ui.theme.Emerald700
import com.trader.salesmanager.ui.theme.Emerald900
import com.trader.salesmanager.ui.theme.Slate400
import com.trader.salesmanager.ui.theme.Slate700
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

    // ── Back Handler: إلغاء وضع التحديد ──────────────────────────
    backHandler(state.isSelectionMode) {
        viewModel.cancelSelection()
    }

    // ── Dialog حذف رسائلي ─────────────────────────────────────────
    if (state.showDeleteDialog) {
        DeleteOwnMessagesDialog(
            count = state.pendingOwnDeleteIds.size,
            onForMe = viewModel::confirmDeleteForMe,
            onForAll = viewModel::confirmDeleteForEveryone,
            onDismiss = viewModel::dismissDeleteDialog
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
        Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {

            // ── App Bar ───────────────────────────────────────────
            AnimatedContent(
                targetState = state.isSelectionMode,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(180))
                },
                label = "appbar"
            ) {
                selMode ->
                if (selMode) {
                    SelectionAppBar(
                        count = state.selectedIds.size,
                        canEdit = state.canEdit,
                        canCopy = state.canCopy,
                        onClose = viewModel::cancelSelection,
                        onCopy = {
                            copyText(viewModel.buildCopyText())
                            viewModel.cancelSelection()
                        },
                        onEdit = viewModel::startEditSelected,
                        onDelete = viewModel::requestDeleteSelected
                    )
                } else {
                    NormalChatAppBar(onNavigateUp = onNavigateUp)
                }
            }

            // ── قائمة الرسائل ─────────────────────────────────────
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

// ── App Bar العادي ────────────────────────────────────────────
@Composable
private fun NormalChatAppBar(onNavigateUp: () -> Unit) {
    Box(
        Modifier.fillMaxWidth()
        .background(Brush.horizontalGradient(listOf(Emerald700, Cyan500)))
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onNavigateUp) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Res.string.cd_navigate_back), tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(0.2f)),
                Alignment.Center
            ) {
                Icon(Icons.Rounded.SupportAgent, null, tint = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("دعم فني", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = Color.White)
                Text("الإدارة متاحة للمساعدة", color = Color.White.copy(0.7f),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ── App Bar وضع التحديد — مع عداد متحرك ───────────────────────
@Composable
private fun SelectionAppBar(
    count: Int,
    canEdit: Boolean,
    canCopy: Boolean,
    onClose: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Box(
        Modifier.fillMaxWidth()
        .background(
            Brush.horizontalGradient(listOf(
                MaterialTheme.colorScheme.surfaceVariant,
                MaterialTheme.colorScheme.surfaceVariant
            ))
        )
        .background(Emerald900.copy(0.97f))
        .statusBarsPadding()
        .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {

            // زر إغلاق
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, stringResource(Res.string.cd_exit_selection), tint = Color.White)
            }

            // ✅ عداد متحرك — يرتفع عند الزيادة وينزل عند النقص
            AnimatedSelectionCounter(count = count, modifier = Modifier.weight(1f))

            // نسخ
            AnimatedVisibility(canCopy, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                IconButton(onClick = onCopy) {
                    Icon(Icons.Rounded.ContentCopy, stringResource(Res.string.cd_copy_messages), tint = Color.White.copy(0.9f))
                }
            }

            // تعديل — فقط عند محددة واحدة هي رسالتي
            AnimatedVisibility(canEdit, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, stringResource(Res.string.cd_edit_message), tint = Emerald400)
                }
            }

            // حذف
            IconButton(onClick = onDelete, enabled = count > 0) {
                Icon(Icons.Rounded.Delete, stringResource(Res.string.cd_delete_messages),
                    tint = if (count > 0) DebtRed else Color.White.copy(0.3f))
            }
        }
    }
}

// ✅ عداد متحرك: يرتفع عند زيادة الرقم، ينزل عند نقصانه
@Composable
private fun AnimatedSelectionCounter(count: Int, modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(start = 4.dp)) {
        AnimatedContent(
            targetState = count,
            transitionSpec = {
                val up = targetState > initialState
                (slideInVertically(tween(220)) {
                    if (up) -it else it
                } + fadeIn(tween(180))) togetherWith
                (slideOutVertically(tween(220)) {
                    if (up) it else -it
                } + fadeOut(tween(160)))
            },
            label = "sel_counter"
        ) {
            c ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$c",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                    fontSize = 20.sp
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (c == 1) "محددة" else "محددات",
                    color = Color.White.copy(0.8f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

// ── Dialog حذف رسائلي ─────────────────────────────────────────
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
        shape = RoundedCornerShape(24.dp),
        icon = {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(DebtRed.copy(0.1f)),
                Alignment.Center
            ) {
                Icon(Icons.Rounded.Delete, null, tint = DebtRed, modifier = Modifier.size(24.dp))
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
                colors = ButtonDefaults.buttonColors(containerColor = DebtRed),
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

// ── فقاعة الرسالة ──────────────────────────────────────────────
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
        targetValue = if (isSelected) Emerald500.copy(0.12f) else Color.Transparent,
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
                Modifier.size(28.dp).clip(CircleShape).background(Cyan500.copy(0.2f)),
                Alignment.Center
            ) {
                Icon(Icons.Rounded.Person, null, tint = Cyan500, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(6.dp))
        }

        // ✅ Checkbox لكل الرسائل في وضع التحديد (ليس فقط رسائلي)
        if (isSelectionMode) {
            val checkBg by animateColorAsState(
                if (isSelected) Emerald500 else Slate700.copy(0.6f), tween(150), label = "check_bg"
            )
            if (!isMe) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(checkBg)
                    .border(1.5.dp, if (isSelected) Emerald500 else Slate400, CircleShape),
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
                color = if (isMe) Emerald700 else MaterialTheme.colorScheme.surfaceVariant,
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
                        color = appColors.textSubtle, fontSize = 9.sp)
                }
                msg.timestamp?.let { java.util.Date(it) }?.let {
                    Text(formatTime(it), style = MaterialTheme.typography.labelSmall,
                        color = appColors.textSubtle, fontSize = 10.sp)
                }
                if (isMe && !msg.isDeleted) ReadReceipt(msg.status)
            }
        }

        // Checkbox لرسائلي في وضع التحديد
        if (isSelectionMode && isMe) {
            Spacer(Modifier.width(6.dp))
            val checkBg by animateColorAsState(
                if (isSelected) Emerald500 else Slate700.copy(0.6f), tween(150), label = "check_me_bg"
            )
            Box(
                Modifier.size(20.dp).clip(CircleShape).background(checkBg)
                .border(1.5.dp, if (isSelected) Emerald500 else Slate400, CircleShape),
                Alignment.Center
            ) {
                if (isSelected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

// ── Input Bar ──────────────────────────────────────────────────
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
                .background(Emerald500.copy(0.1f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Edit, null, tint = Emerald500, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("تعديل الرسالة", style = MaterialTheme.typography.labelMedium,
                    color = Emerald500, modifier = Modifier.weight(1f))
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
                shape = RoundedCornerShape(24.dp),
                minLines = 1,
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Emerald500,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(0.5f)
                )
            )
            FloatingActionButton(
                onClick = onSend,
                containerColor = if (state.editingMessage != null) Emerald400 else Emerald500,
                contentColor = Color.White,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(52.dp)
            ) {
                Icon(if (state.editingMessage != null) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Send, null)
            }
        }
    }
}

// ── شاشة فارغة ────────────────────────────────────────────────
@Composable
private fun EmptyChatState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Forum, null, Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(0.2f))
            Spacer(Modifier.height(12.dp))
            Text("ابدأ محادثة مع الإدارة",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(0.5f))
        }
    }
}

// ── علامات القراءة ────────────────────────────────────────────
@Composable
private fun ReadReceipt(status: MessageStatus) {
    val color = when (status) {
        MessageStatus.READ -> Cyan500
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

// ── رسالة معلقة ───────────────────────────────────────────────
@Composable
private fun PendingBubble(
    pending: PendingMessage,
    isSending: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        0.5f, 1f,
        infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "alpha"
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(horizontalAlignment = Alignment.End) {
            val bubbleShape = RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
            Surface(
                shape = bubbleShape,
                color = if (pending.isFailed) DebtRed.copy(0.12f) else Color.Transparent,
                // The sending pulse is painted in the draw phase so it never recomposes the bubble.
                modifier = Modifier.widthIn(max = 280.dp).then(
                    if (pending.isFailed) Modifier
                    else Modifier.drawBehind { drawOutline(bubbleShape.createOutline(size, layoutDirection, this), Emerald500.copy(alpha)) }
                )
            ) {
                Text(pending.text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = if (pending.isFailed) DebtRed else Color.White,
                    style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(3.dp))
            if (!isSending) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = if (pending.isFailed) DebtRed else appColors.textSubtle, modifier = Modifier.size(12.dp))
                    Text(if (pending.isFailed) "فشل الإرسال" else "الإرسال غير مؤكد", style = MaterialTheme.typography.labelSmall, color = if (pending.isFailed) DebtRed else appColors.textSubtle, fontSize = 10.sp)
                    TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                        Text("إعادة", style = MaterialTheme.typography.labelSmall, color = Emerald500, fontSize = 10.sp)
                    }
                    TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                        Text("حذف", style = MaterialTheme.typography.labelSmall, color = DebtRed, fontSize = 10.sp)
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(10.dp), color = Emerald500, strokeWidth = 1.5.dp)
                    Text("جاري الإرسال...", style = MaterialTheme.typography.labelSmall,
                        color = appColors.textSubtle, fontSize = 10.sp)
                }
            }
        }
    }
}

// ── فاصل التاريخ ──────────────────────────────────────────────
@Composable
private fun DateDivider(label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(0.3f))
        Surface(
            shape = RoundedCornerShape(20.dp),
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

// ── Helpers ───────────────────────────────────────────────────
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
