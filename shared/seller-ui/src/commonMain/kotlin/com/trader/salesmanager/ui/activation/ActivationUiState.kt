package com.trader.salesmanager.ui.activation

import com.trader.core.domain.free.FreeMove

/** The first start of free use asks the server, so it can take a moment or fail. */
enum class FreeStart { READY, WORKING, NEEDS_CONNECTION }

data class ActivationUiState(
    val code: String = "",
    val isLoading: Boolean = false,
    /** The code is accepted; the account is being opened. */
    val isOpening: Boolean = false,
    val isSuccess: Boolean = false,
    /** What became of the data of free use, shown before the account opens. */
    val move: FreeMove? = null,
    val error: String? = null,
    val freeStart: FreeStart = FreeStart.READY,
    val showNoInternetSnackbar: Boolean = false
)
