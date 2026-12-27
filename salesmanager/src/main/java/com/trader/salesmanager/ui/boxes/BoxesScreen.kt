package com.trader.salesmanager.ui.boxes

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import org.koin.androidx.compose.koinViewModel

/** The shared cash boxes, with errors as Android toasts. */
@Composable
fun BoxesScreen(
    onNavigateUp: () -> Unit,
    viewModel: BoxesViewModel = koinViewModel()
) {
    val context = LocalContext.current
    BoxesContent(
        onNavigateUp = onNavigateUp,
        viewModel = viewModel,
        onError = { message -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    )
}
