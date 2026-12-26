package com.trader.salesmanager.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.style.TextOverflow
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModernSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "بحث..."
) {
    val hint = @Composable { Text(placeholder, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val leading = @Composable { Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    val trailing = @Composable {
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut()
        ) {
            IconButton(onClick = { onQueryChange("") }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(Res.string.search_clear), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val shape = RoundedCornerShape(8.dp)
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    )
    if (!LocalShortWindow.current) {
        OutlinedTextField(
            value = query, onValueChange = onQueryChange, placeholder = hint, leadingIcon = leading, trailingIcon = trailing,
            shape = shape, colors = colors, singleLine = true, modifier = modifier.fillMaxWidth()
        )
        return
    }
    // The same field, as low as a button: the ready-made one keeps more room above and below its text.
    val touch = remember { MutableInteractionSource() }
    BasicTextField(
        query, onQueryChange, modifier.fillMaxWidth().height(48.dp), singleLine = true, interactionSource = touch,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
    ) { text ->
        OutlinedTextFieldDefaults.DecorationBox(
            query, text, enabled = true, singleLine = true, visualTransformation = VisualTransformation.None, interactionSource = touch,
            placeholder = hint, leadingIcon = leading, trailingIcon = trailing, colors = colors, contentPadding = PaddingValues(vertical = 4.dp),
            container = { OutlinedTextFieldDefaults.Container(true, false, touch, colors = colors, shape = shape) }
        )
    }
}
