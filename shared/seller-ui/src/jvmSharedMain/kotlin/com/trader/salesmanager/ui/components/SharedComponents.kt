package com.trader.salesmanager.ui.components

import com.trader.core.util.format.AppNumberFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.search_clear
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.theme.appColors

// ── Status Chip ──────────────────────────────────────────────────────
@Composable
fun StatusChip(isPaid: Boolean, modifier: Modifier = Modifier) =
    if (isPaid) Tag("مدفوع", appColors.brand, appColors.brandSoft, modifier)
    else Tag("غير مدفوع", appColors.owed, appColors.owedSoft, modifier)

// ── Animated Counter ─────────────────────────────────────────────────
@Composable
fun AnimatedCounter(
    value: Double,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    decimals: Int = 2,
    prefix: String = "",
    suffix: String = ""
) {
    val floatTarget = value.toFloat()
    val canAnimate = floatTarget.isFinite()
    val animatedValue by animateFloatAsState(
        targetValue = if (canAnimate) floatTarget else 0f,
        // No bounce: it would show amounts above the real one.
        animationSpec = tween(450, easing = FastOutSlowInEasing),
        label = "counter"
    )
    // The animation uses Float; the settled monetary label must keep the original Double.
    // Values outside Float range are displayed directly instead of animating to infinity.
    val displayedValue = if (!canAnimate || animatedValue == floatTarget) value else animatedValue.toDouble()
    Text(
        text = prefix + AppNumberFormat.number(displayedValue, "%,.${decimals}f") + suffix,
        style = style,
        color = color,
        modifier = modifier
    )
}

// ── Modern Search Bar ─────────────────────────────────────────────────
@Composable
fun ModernSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "بحث..."
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingIcon = {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(Res.string.search_clear), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
        singleLine = true,
        modifier = modifier.fillMaxWidth()
    )
}
