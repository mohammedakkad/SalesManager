package com.trader.salesmanager.ui.home

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import com.trader.salesmanager.sharedui.resources.*
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.stringResource
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.trader.core.domain.model.SyncStatus
import com.trader.core.sync.GlobalSyncState
import com.trader.core.sync.UnsyncedItem
import com.trader.core.sync.UnsyncedItemType
import com.trader.salesmanager.ui.components.EmptyState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.trader.salesmanager.ui.theme.appColors

@Composable
fun SyncStatusIconButton(
    syncState: GlobalSyncState,
    onClick: () -> Unit
) {
    when (syncState) {
        is GlobalSyncState.AllSynced -> SyncedIconButton(onClick)
        is GlobalSyncState.Pending -> PendingIconButton(onClick)
        is GlobalSyncState.Failed -> FailedIconButton(onClick)
    }
}

@Composable
private fun SyncedIconButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick
    ) {
        Icon(
            Icons.Rounded.CloudDone,
            contentDescription = stringResource(Res.string.sync_status_synced_desc),
            tint = appColors.textSecondary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun PendingIconButton(onClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "sync_rotate")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    IconButton(
        onClick = onClick
    ) {
        Icon(
            Icons.Rounded.CloudSync,
            contentDescription = stringResource(Res.string.sync_status_pending_desc),
            tint = appColors.warning,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { rotationZ = rotation }
        )
    }
}

@Composable
private fun FailedIconButton(onClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "sync_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    IconButton(
        onClick = onClick
    ) {
        Icon(
            Icons.Rounded.SyncProblem,
            contentDescription = stringResource(Res.string.sync_status_failed_desc),
            tint = appColors.owed,
            // Single-colour icon: layer alpha equals tint alpha, but is applied without recomposition.
            modifier = Modifier.size(22.dp).graphicsLayer { alpha = pulseAlpha; compositingStrategy = CompositingStrategy.ModulateAlpha }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncStatusBottomSheet(
    syncState: GlobalSyncState,
    unsyncedItems: List<UnsyncedItem>,
    onDismiss: () -> Unit,
    onRetrySync: () -> Unit,
    onReviewed: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var isSyncing by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(bottom = 32.dp)) {
            SheetHeader(syncState)

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.outline.copy(0.2f)
            )

            Spacer(Modifier.height(8.dp))

            RetryButton(
                isSyncing = isSyncing,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                onClick = {
                    isSyncing = true
                    onRetrySync()
                    scope.launch {
                        delay(2500)
                        isSyncing = false
                    }
                }
            )

            if (unsyncedItems.any { it.note != null }) OutlinedButton(
                onClick = onReviewed,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 48.dp),
                shape = RoundedCornerShape(8.dp)
            ) { Text(stringResource(Res.string.sync_sheet_reviewed_button), fontWeight = FontWeight.SemiBold) }

            Spacer(Modifier.height(8.dp))

            if (unsyncedItems.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.CheckCircle,
                    title = stringResource(Res.string.sync_sheet_empty_title),
                    subtitle = stringResource(Res.string.sync_sheet_empty_subtitle)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(unsyncedItems, key = { "${it.type}:${it.id}" }) { item ->
                        UnsyncedItemRow(item)
                    }
                    item { Spacer(Modifier.height(8.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(syncState: GlobalSyncState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val (icon, color, title, subtitle) = when (syncState) {
            is GlobalSyncState.AllSynced -> SheetHeaderData(
                Icons.Rounded.CloudDone,
                appColors.brand,
                stringResource(Res.string.sync_sheet_title_synced),
                stringResource(Res.string.sync_sheet_subtitle_synced)
            )
            is GlobalSyncState.Pending -> SheetHeaderData(
                Icons.Rounded.CloudSync,
                appColors.warning,
                stringResource(Res.string.sync_sheet_title_pending),
                stringResource(Res.string.sync_sheet_subtitle_pending, AppNumberFormat.number(syncState.count, "%d"))
            )
            is GlobalSyncState.Failed -> SheetHeaderData(
                Icons.Rounded.SyncProblem,
                appColors.owed,
                stringResource(Res.string.sync_sheet_title_failed),
                stringResource(Res.string.sync_sheet_subtitle_failed, AppNumberFormat.number(syncState.count, "%d"))
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(color.copy(0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(26.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class SheetHeaderData(
    val icon: ImageVector,
    val color: Color,
    val title: String,
    val subtitle: String
)

@Composable
private fun RetryButton(
    isSyncing: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = { if (!isSyncing) onClick() },
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = appColors.brandFill)
    ) {
        if (isSyncing) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = Color.White,
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(8.dp))
        } else {
            Icon(
                Icons.Rounded.Sync,
                null,
                modifier = Modifier.size(18.dp),
                tint = Color.White
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            stringResource(Res.string.sync_sheet_retry_button),
            color = Color.White,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun UnsyncedItemRow(item: UnsyncedItem) {
    val statusColor = when (item.syncStatus) {
        SyncStatus.FAILED -> appColors.owed
        SyncStatus.PENDING, SyncStatus.CONFLICT -> appColors.warning
        else -> appColors.brand
    }
    val typeIcon = when (item.type) {
        UnsyncedItemType.TRANSACTION -> Icons.Rounded.Receipt
        UnsyncedItemType.CASH_BOX -> Icons.Rounded.AccountBalanceWallet
        UnsyncedItemType.STOCK_MOVEMENT -> Icons.Rounded.Inventory2
        UnsyncedItemType.INVOICE_ITEM -> Icons.Rounded.Receipt
    }
    val statusLabel = when (item.syncStatus) {
        SyncStatus.FAILED -> stringResource(Res.string.sync_status_failed_label)
        SyncStatus.PENDING -> stringResource(Res.string.sync_status_pending_label)
        SyncStatus.CONFLICT -> stringResource(Res.string.sync_status_review_label)
        else -> stringResource(Res.string.sync_status_synced_label)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(0.5f),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(statusColor.copy(0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(typeIcon, null, tint = statusColor, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.label,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                item.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = statusColor.copy(0.12f)
            ) {
                Text(
                    statusLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
