package com.trader.core.util

import kotlinx.coroutines.flow.Flow

/** Whether the device is connected: the current value, then every change. */
interface ConnectivityStatus {
    val isOnlineFlow: Flow<Boolean>
}
