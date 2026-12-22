package com.trader.core.domain.model

import java.util.UUID

internal actual fun randomUuidString(): String = UUID.randomUUID().toString()
