package com.trader.salesmanager.ui.navigation

import com.trader.salesmanager.ui.start.DarkTop
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.start.ColumnsMark
import com.trader.salesmanager.ui.start.StartFrame
import com.trader.salesmanager.ui.start.StartGreen
import com.trader.salesmanager.ui.start.part
import com.trader.salesmanager.ui.theme.appColors

private const val INTRO_MS = 1000

/**
 * Shown while the account is checked. The mark draws itself once, hatched, and then fills; [onIntroEnd] tells that it is
 * complete. If the check takes longer, a light runs along the line below. Everything moves in the draw phase only.
 */
@Composable
fun SplashCheckScreen(onIntroEnd: () -> Unit = {}) {
    DarkTop()
    val intro = remember { Animatable(0f) }
    val ended by rememberUpdatedState(onIntroEnd)
    LaunchedEffect(intro) {
        intro.animateTo(1f, tween(INTRO_MS, easing = LinearEasing)) // finishes at once when the system has animations off
        ended()
    }
    val run by rememberInfiniteTransition(label = "waiting")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "run")

    Box(Modifier.fillMaxSize().background(StartGreen), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ColumnsMark({ part(intro.value, 0f, 1.6f) }, { ((intro.value - .5f) / .5f).coerceIn(0f, 1f) }, Modifier.size(112.dp))
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.graphicsLayer { alpha = part(intro.value, .35f, .8f) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("مدير المبيعات", style = MaterialTheme.typography.headlineLarge, color = Color.White)
                Spacer(Modifier.height(28.dp))
                Box(Modifier.width(120.dp).height(3.dp).drawBehind {
                    val radius = CornerRadius(size.height / 2)
                    drawRoundRect(Color.White.copy(alpha = .18f), cornerRadius = radius)
                    val length = size.width * .35f
                    val x = (size.width + length) * run - length
                    val from = x.coerceAtLeast(0f)
                    val to = (x + length).coerceAtMost(size.width)
                    if (to > from) drawRoundRect(Color.White, Offset(from, 0f), Size(to - from, size.height), radius)
                })
                Spacer(Modifier.height(12.dp))
                Text("جاري التحقق من الحساب...", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(.75f))
            }
        }
    }
}

@Composable
fun BlockedScreen(message: String, canRetry: Boolean, onRetry: () -> Unit) {
    StartFrame(picture = {
        // The columns stay hatched: nothing comes in while the account is closed.
        ColumnsMark({ 1f }, { 0f }, Modifier.size(112.dp))
    }) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(32.dp), tint = appColors.owed)
        Spacer(Modifier.height(12.dp))
        Text("الوصول محظور", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        message.split("\n").forEach { line ->
            Text(line, style = MaterialTheme.typography.bodyLarge, color = appColors.textSecondary)
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SupportAgent, null, Modifier.size(20.dp), tint = appColors.brand)
            Text("تواصل مع الإدارة عبر تطبيق الدعم", style = MaterialTheme.typography.bodyMedium)
        }
        if (canRetry) {
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onRetry, Modifier.fillMaxWidth().height(48.dp), shape = MaterialTheme.shapes.small) {
                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                Text("إعادة المحاولة", Modifier.padding(start = 8.dp))
            }
        }
    }
}
