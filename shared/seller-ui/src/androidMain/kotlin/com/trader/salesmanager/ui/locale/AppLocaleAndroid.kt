package com.trader.salesmanager.ui.locale

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Returns [base] with the app locale and its layout direction applied to the configuration. */
fun AppLocale.wrap(base: Context): Context {
    val locale = Locale.forLanguageTag(LANGUAGE_TAG)
    val configuration = Configuration(base.resources.configuration)
    configuration.setLocale(locale)
    configuration.setLayoutDirection(locale)
    return base.createConfigurationContext(configuration)
}
