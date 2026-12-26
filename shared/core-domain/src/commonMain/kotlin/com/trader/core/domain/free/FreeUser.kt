package com.trader.core.domain.free

/**
 * What the server knows of a device in free use: enough to count its sales and to tell the owner who uses the
 * application. Never what was sold, to whom or for how much. [device] is a digest, not the device's own id.
 */
data class FreeUser(
    val device: String,
    val shop: String = "",
    val platform: String = "",
    val model: String = "",
    val appVersion: String = "",
    val startedAt: Long? = null,
    val lastSeenAt: Long? = null,
    /** New sales by day, "2026-12-26" to 4. */
    val days: Map<String, Int> = emptyMap(),
    /** When a code replaced free use, or null while it is in use. */
    val activatedAt: Long? = null,
)

/** This device, as free use reports it. [key] survives clearing the application's data. */
data class DeviceIdentity(val key: String, val platform: String, val model: String, val appVersion: String)

/** The register of free use on the server. It counts what the application's own data would forget. */
fun interface FreeRegistration {
    /** Before free use starts. False if the server was not reached, which it must be the first time on a device. */
    suspend fun register(): Boolean

    /** Keeps the register up to date for as long as the application runs. */
    suspend fun run() = Unit

    /** For an application without a register. */
    object None : FreeRegistration {
        override suspend fun register() = true
    }
}
