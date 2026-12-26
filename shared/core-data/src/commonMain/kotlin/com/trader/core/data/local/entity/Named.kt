package com.trader.core.data.local.entity

import kotlin.enums.enumEntries

/**
 * The value that a row names. A restored file or a newer version of the application may have written a name that is not
 * known here; the row then shows as [otherwise] instead of closing the page that lists it.
 */
internal inline fun <reified T : Enum<T>> named(name: String, otherwise: T): T = enumEntries<T>().firstOrNull { it.name == name } ?: otherwise
