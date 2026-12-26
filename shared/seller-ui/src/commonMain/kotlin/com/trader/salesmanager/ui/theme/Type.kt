package com.trader.salesmanager.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.trader.salesmanager.sharedui.resources.Res
import com.trader.salesmanager.sharedui.resources.ibm_plex_sans_arabic_bold
import com.trader.salesmanager.sharedui.resources.ibm_plex_sans_arabic_medium
import com.trader.salesmanager.sharedui.resources.ibm_plex_sans_arabic_regular
import com.trader.salesmanager.sharedui.resources.ibm_plex_sans_arabic_semibold
import org.jetbrains.compose.resources.Font

/** Bundled IBM Plex Sans Arabic (SIL OFL 1.1) — the same family as the PDF documents. */
@Composable
internal fun appTypography(): Typography {
    val regular = Font(Res.font.ibm_plex_sans_arabic_regular, FontWeight.Normal)
    val medium = Font(Res.font.ibm_plex_sans_arabic_medium, FontWeight.Medium)
    val semiBold = Font(Res.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold)
    val bold = Font(Res.font.ibm_plex_sans_arabic_bold, FontWeight.Bold)
    // One instance: a new Typography would recompose the whole tree.
    return remember(regular, medium, semiBold, bold) { typography(FontFamily(regular, medium, semiBold, bold)) }
}

private fun typography(font: FontFamily) = Typography(
    displayLarge  = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 44.sp, lineHeight = 52.sp, fontFeatureSettings = "tnum"),
    displayMedium = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp, fontFeatureSettings = "tnum"),
    headlineLarge = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp, fontFeatureSettings = "tnum"),
    headlineMedium= TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp, fontFeatureSettings = "tnum"),
    // The titles of dialogs.
    headlineSmall = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp, fontFeatureSettings = "tnum"),
    titleLarge    = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum"),
    titleMedium   = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum"),
    titleSmall    = TextStyle(fontFamily = font, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum"),
    bodyLarge     = TextStyle(fontFamily = font, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, fontFeatureSettings = "tnum"),
    bodyMedium    = TextStyle(fontFamily = font, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp, fontFeatureSettings = "tnum"),
    bodySmall     = TextStyle(fontFamily = font, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum"),
    labelLarge    = TextStyle(fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum"),
    labelMedium   = TextStyle(fontFamily = font, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum"),
    labelSmall    = TextStyle(fontFamily = font, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
)
