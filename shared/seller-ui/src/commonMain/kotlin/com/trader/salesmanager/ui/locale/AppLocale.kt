package com.trader.salesmanager.ui.locale

import androidx.compose.ui.unit.LayoutDirection

/**
 * THE SINGLE SWITCH for the app's language and layout direction, on Android and desktop.
 *
 * The app is Arabic-only today, so it forces Arabic resources and right-to-left layout no matter
 * which language the device uses (an English device must look exactly like an Arabic one).
 * When English is added in the future, relax this object (on Android e.g. follow the per-app language
 * from res/xml/locales_config.xml) instead of changing screens: everything else reads its locale and
 * direction from here or from resources.
 *
 * Applied in SalesManagerTheme (Compose layout direction) and, on Android, in
 * MainActivity.attachBaseContext (resources/configuration).
 */
object AppLocale {
    const val LANGUAGE_TAG = "ar"
    val layoutDirection: LayoutDirection = LayoutDirection.Rtl
}
