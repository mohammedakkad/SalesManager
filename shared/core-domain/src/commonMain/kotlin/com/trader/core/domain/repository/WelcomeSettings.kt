package com.trader.core.domain.repository

/** Whether the welcome pages were already shown on this device. */
interface WelcomeSettings {
    suspend fun wasShown(): Boolean
    suspend fun setShown()
}
