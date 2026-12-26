package com.trader.salesmanager.ui.settings.sessions

import com.trader.salesmanager.ui.components.listColumns
import com.trader.salesmanager.ui.components.ScreenHeader
import com.trader.salesmanager.ui.components.Notice
import com.trader.salesmanager.ui.components.panelItems
import com.trader.salesmanager.ui.components.SettingRow
import androidx.compose.material.icons.rounded.ErrorOutline
import com.trader.salesmanager.ui.theme.appColors
import com.trader.core.util.format.AppNumberFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.core.domain.model.Session
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    onNavigateUp: () -> Unit,
    viewModel: SessionsViewModel
) {
    val activeSessions by viewModel.activeSessions.collectAsStateWithLifecycle()
    val revoking by viewModel.revoking.collectAsStateWithLifecycle()
    val columns = listColumns
    val revokeError by viewModel.revokeError.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = appColors.screenBackground,
        topBar = { ScreenHeader("الأجهزة النشطة", onNavigateUp = onNavigateUp) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            revokeError?.let { Notice(it, Icons.Rounded.ErrorOutline, Modifier.padding(bottom = 12.dp), warning = true) }
            if (activeSessions.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("لا توجد جلسات نشطة حالياً", style = MaterialTheme.typography.bodyLarge, color = appColors.textSecondary)
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    panelItems(activeSessions, key = { it.id }, columns) { session ->
                        SessionRow(session, session.id in revoking) { viewModel.revokeSession(session.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionRow(session: Session, isRevoking: Boolean, onRevoke: () -> Unit) {
    val loginDate = AppNumberFormat.formatDate("dd/MM/yyyy HH:mm", Date(session.loginDate))
    val lastActive = AppNumberFormat.formatDate("dd/MM/yyyy HH:mm", Date(session.lastActive))
    SettingRow(
        Icons.Rounded.Smartphone, session.deviceName.ifBlank { "جهاز غير معروف" }, "تسجيل الدخول: $loginDate\nآخر نشاط: $lastActive"
    ) {
        IconButton(onClick = onRevoke, enabled = !isRevoking) {
            Icon(Icons.AutoMirrored.Rounded.Logout, "إنهاء الجلسة", tint = appColors.owed)
        }
    }
}
