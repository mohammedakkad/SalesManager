package com.trader.core.data.remote

import com.google.firebase.database.DataSnapshot

/**
 * The status of `activation_codes/{code}`, or null when it has none. A code that the admin application made by hand was
 * only `true` until it was changed for the first time.
 */
internal fun DataSnapshot.codeStatus(): String? =
    runCatching { child("status").getValue(String::class.java) }.getOrNull()?.uppercase() ?: "ACTIVE".takeIf { value == true }
