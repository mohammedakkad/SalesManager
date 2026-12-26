package com.trader.salesmanager.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.theme.appColors

/** What a list leaves free below its last row, so that the floating button never covers it. */
val FabRoom: Dp @Composable get() = if (LocalWideLayout.current) 16.dp else 88.dp

/**
 * Adds something to a page that is read: a floating button on a phone, so the list keeps the whole height. Its words go
 * while the list is read downwards and come back on the way up ([expanded]). A wide window has [HeaderAdd] instead.
 * The button that saves a form is no such button: it stays docked in [BottomActionBar].
 */
@Composable
fun AddFab(text: String, onClick: () -> Unit, icon: ImageVector = Icons.Rounded.Add, description: String = text, expanded: () -> Boolean = { true }) {
    if (LocalWideLayout.current) return
    val current by remember(expanded) { derivedStateOf(expanded) }
    ExtendedFloatingActionButton(
        text = { Text(text, style = MaterialTheme.typography.titleMedium) },
        icon = { Icon(icon, description) },
        onClick = onClick,
        // The Scaffold has kept it clear of the system buttons already.
        modifier = Modifier.consumeWindowInsets(WindowInsets.navigationBars).imePadding(),
        expanded = current,
        shape = MaterialTheme.shapes.large,
        containerColor = appColors.brandFill,
        contentColor = Color.White,
        elevation = FloatingActionButtonDefaults.elevation(3.dp, 3.dp, 3.dp, 5.dp)
    )
}

/** The same action beside the title of a page in a wide window, where a corner is far from everything. Without its words when [tight]. */
@Composable
fun HeaderAdd(text: String, onClick: () -> Unit, icon: ImageVector = Icons.Rounded.Add, description: String = text, tight: Boolean = false) {
    if (tight) FilledIconButton(
        onClick, Modifier.padding(horizontal = 8.dp).size(48.dp), shape = MaterialTheme.shapes.small,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = appColors.brandFill, contentColor = Color.White)
    ) { Icon(icon, description) }
    else if (LocalWideLayout.current) PrimaryButton(text, onClick, Modifier.padding(horizontal = 8.dp), icon = icon, description = description)
}
