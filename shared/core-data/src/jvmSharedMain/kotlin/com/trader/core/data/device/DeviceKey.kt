package com.trader.core.data.device

import java.security.MessageDigest

/** A digest that names this device for this application only, and does not reveal [systemId]. */
internal fun deviceKey(systemId: String): String = MessageDigest.getInstance("SHA-256")
    .digest("sales-manager-free-use|$systemId".toByteArray())
    .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
