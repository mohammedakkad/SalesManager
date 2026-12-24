package com.trader.salesmanager.desktop

import com.trader.core.util.ConnectivityStatus
import java.net.NetworkInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Whether the computer is on a network. Java has no callback for it, so it looks every few seconds. */
class DesktopConnectivity(
    private val periodMillis: Long = 5_000,
    private val connected: () -> Boolean = ::hasNetwork
) : ConnectivityStatus {
    override val isOnlineFlow: Flow<Boolean> = flow {
        while (true) {
            emit(connected())
            delay(periodMillis)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)
}

private fun hasNetwork(): Boolean = try {
    NetworkInterface.networkInterfaces().anyMatch { network ->
        network.isUp && !network.isLoopback && network.inetAddresses().anyMatch { !it.isLoopbackAddress && !it.isLinkLocalAddress }
    }
} catch (_: java.net.SocketException) {
    false
}
