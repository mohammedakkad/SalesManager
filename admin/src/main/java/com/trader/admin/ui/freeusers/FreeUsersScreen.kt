package com.trader.admin.ui.freeusers

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trader.admin.R
import com.trader.admin.ui.theme.ActiveGreen
import com.trader.admin.ui.theme.ExpiredAmber
import com.trader.admin.ui.theme.Indigo400
import com.trader.admin.ui.theme.Indigo500
import com.trader.admin.ui.theme.Navy900
import com.trader.admin.ui.theme.Navy950
import com.trader.admin.ui.theme.Slate100
import com.trader.admin.ui.theme.Slate300
import com.trader.admin.ui.theme.Slate400
import com.trader.admin.ui.theme.Violet500
import com.trader.core.domain.free.FreePeriod
import org.koin.androidx.compose.koinViewModel

/** Who uses the application without a code, how much, and who reached a limit. */
@Composable
fun FreeUsersScreen(onNavigateUp: () -> Unit, viewModel: FreeUsersViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(containerColor = Navy950) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Indigo500, Violet500)))
                    .padding(top = 48.dp, bottom = 20.dp, start = 16.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateUp) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cd_navigate_back), tint = Color.White)
                }
                Column {
                    Text("المستخدمون المجانيون", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "${state.inUse} يستخدمون التطبيق الآن، و${state.activated} أدخلوا كودًا",
                        color = Color.White.copy(0.7f), style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            when {
                state.isLoading -> Message { CircularProgressIndicator(color = Indigo400) }
                state.failed -> Message {
                    Text(
                        "رفض الخادم قراءة سجل المستخدمين المجانيين. أضف مسار free_users إلى قواعد Realtime Database ثم افتح الصفحة من جديد.",
                        color = Slate300, textAlign = TextAlign.Center
                    )
                }
                state.rows.isEmpty() -> Message {
                    Text("لم يبدأ أحد الاستخدام المجاني بعد. يظهر هنا كل جهاز يبدأه من الإصدار الجديد.", color = Slate300, textAlign = TextAlign.Center)
                }
                else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.rows, key = { it.user.device }) { FreeUserCard(it) }
                }
            }
        }
    }
}

@Composable
private fun Message(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { content() }

@Composable
private fun FreeUserCard(row: FreeUserRow) {
    val user = row.user
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Navy900), elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        user.shop.ifBlank { "محل بلا اسم" },
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Slate100
                    )
                    Text(
                        listOf(user.model, user.platform, user.appVersion).filter { it.isNotBlank() }.joinToString("، "),
                        style = MaterialTheme.typography.bodySmall, color = Slate400
                    )
                }
                if (user.activatedAt != null) Tag("أدخل كودًا", ActiveGreen)
                else limitText(row.usage)?.let { Tag(it, ExpiredAmber) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Count("اليوم", row.usage.day, FreePeriod.DAY.limit, Modifier.weight(1f))
                Count("الأسبوع", row.usage.week, FreePeriod.WEEK.limit, Modifier.weight(1f))
                Count("الشهر", row.usage.month, FreePeriod.MONTH.limit, Modifier.weight(1f))
                Count("الكل", row.total, null, Modifier.weight(1f))
            }
            Text(
                listOfNotNull(user.startedAt?.let { "بدأ ${since(it)}" }, user.lastSeenAt?.let { "آخر ظهور ${since(it)}" }).joinToString("، "),
                style = MaterialTheme.typography.labelSmall, color = Slate400
            )
        }
    }
}

@Composable
private fun Count(name: String, count: Int, limit: Int?, modifier: Modifier) = Column(modifier) {
    Text(name, style = MaterialTheme.typography.labelSmall, color = Slate400)
    Text(if (limit == null) "$count" else "$count من $limit", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Slate100)
}

@Composable
private fun Tag(text: String, color: Color) = Surface(shape = RoundedCornerShape(20.dp), color = color.copy(0.15f)) {
    Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
}

private fun since(time: Long): String =
    DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
