package com.trader.salesmanager.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import org.koin.androidx.compose.koinViewModel

/** The shared conversation with Android's back button. */
@Composable
fun ChatScreen(onNavigateUp: () -> Unit, viewModel: ChatViewModel = koinViewModel()) =
    ChatContent(
        onNavigateUp = onNavigateUp,
        viewModel = viewModel,
        backHandler = { enabled, onBack -> BackHandler(enabled, onBack) }
    )
