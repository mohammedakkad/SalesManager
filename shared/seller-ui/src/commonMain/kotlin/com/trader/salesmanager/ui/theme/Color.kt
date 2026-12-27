package com.trader.salesmanager.ui.theme

import androidx.compose.ui.graphics.Color

// Two colours carry meaning: green is money received (and the main action), pomegranate is money owed.
// Screens take them from [appColors], which also has their dark versions; these constants are the light ones.

val Emerald900 = Color(0xFF0A4A3C) // side navigation, start screens
val Emerald700 = Color(0xFF0A5443)
val Emerald500 = Color(0xFF0C6350) // brand
val Emerald400 = Color(0xFF4FC3A5) // brand in the dark theme
val Emerald100 = Color(0xFFD5E8E0)
val Emerald50 = Color(0xFFE6F1EC)

/** The second series of a chart, never a meaning of its own. */
val Cyan500 = Color(0xFF3F7FA6)
val Violet500 = Color(0xFF7A6A9B)

val PaidGreen = Emerald500
val DebtRed = Color(0xFFAF1F3A)
/** Running low, waiting, expiring. Not used for debts. */
val UnpaidAmber = Color(0xFF855400)

val LightBackground = Color(0xFFEDF2EF)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF3F7F5)
val LightOnSurface = Color(0xFF17332D)
val LightOnSurfaceVar = Color(0xFF546B64)
val LightSubtle = Color(0xFF627871)
val LightBorder = Color(0xFFD3DED8)
val LightDivider = Color(0xFFDDE6E1)

val DarkBackground = Color(0xFF0F1D19)
val DarkSurface = Color(0xFF172923)
val DarkSurfaceVariant = Color(0xFF1F342D)
val DarkOnSurface = Color(0xFFE2EDE8)
val DarkOnSurfaceVar = Color(0xFFA9BDB6)
val DarkSubtle = Color(0xFF8FA69E)
val DarkBorder = Color(0xFF2E4740)
val DarkDivider = Color(0xFF263D36)
