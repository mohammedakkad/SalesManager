package com.trader.core.domain.model

import java.util.UUID

actual fun randomUuidString(): String = UUID.randomUUID().toString()
