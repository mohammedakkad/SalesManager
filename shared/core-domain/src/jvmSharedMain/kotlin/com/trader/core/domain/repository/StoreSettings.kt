package com.trader.core.domain.repository

import com.trader.core.util.format.AppNumberFormat
import kotlinx.coroutines.flow.Flow

/** What the settings screen shows about this installation, stored on this device only. */
interface StoreSettings {
    /** The name printed on documents; empty when it was never set. */
    val storeName: Flow<String>
    /** Empty before activation. */
    val merchantCode: Flow<String>
    val lastBackupAt: Flow<Long?>
    suspend fun setStoreName(name: String)
    suspend fun setDigitSystem(system: AppNumberFormat.DigitSystem)
}
