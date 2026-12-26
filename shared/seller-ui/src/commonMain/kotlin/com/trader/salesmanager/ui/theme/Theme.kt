package com.trader.salesmanager.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.trader.salesmanager.ui.locale.AppLocale
import com.trader.core.domain.repository.ThemeSettings
import kotlinx.coroutines.launch

// ══════════════════════════════════════════════════════════════════
//  CompositionLocal — يوفّر حالة الـ Theme لكل الشجرة
// ══════════════════════════════════════════════════════════════════
val LocalDarkTheme = compositionLocalOf {
    false
}
val LocalToggleTheme = compositionLocalOf<() -> Unit> {
    {}
}

// ══════════════════════════════════════════════════════════════════
//  Color Schemes
// ══════════════════════════════════════════════════════════════════
private val LightColorScheme = lightColorScheme(
    primary = Emerald500,
    onPrimary = Color.White,
    primaryContainer = Emerald100,
    onPrimaryContainer = Emerald900,
    secondary = Emerald500,
    onSecondary = Color.White,
    secondaryContainer = Emerald100,
    onSecondaryContainer = Emerald900,
    tertiary = Cyan500,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVar,
    surfaceTint = Color.Transparent,
    // Without these, cards, menus and dialogs fall back to Material's own pink greys.
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurface,
    surfaceContainerHighest = LightSurface,
    outline = Color(0xFFAEBFB7), // the edge of a field: stronger than a divider
    outlineVariant = LightDivider,
    error = DebtRed,
    onError = Color.White,
    errorContainer = Color(0xFFF8E3E6),
    onErrorContainer = Color(0xFF6E1022),
    inverseSurface = LightOnSurface,
    inverseOnSurface = LightBackground,
    inversePrimary = Emerald400,
    scrim = Color.Black,
)

private val DarkColorScheme = darkColorScheme(
    primary = Emerald400,
    onPrimary = Color(0xFF06291F),
    primaryContainer = Color(0xFF1D4A3D),
    onPrimaryContainer = Emerald100,
    secondary = Emerald400,
    onSecondary = Color(0xFF06291F),
    secondaryContainer = Color(0xFF1D4A3D),
    onSecondaryContainer = Emerald100,
    tertiary = Color(0xFF8CC1E0),
    onTertiary = Color(0xFF08293B),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVar,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = DarkSurface,
    outline = DarkBorder,
    outlineVariant = DarkDivider,
    error = Color(0xFFFF8FA0),
    onError = Color(0xFF4A0616),
    errorContainer = Color(0xFF43202A),
    onErrorContainer = Color(0xFFFFD9DE),
    inverseSurface = DarkOnSurface,
    inverseOnSurface = DarkSurface,
    inversePrimary = Emerald700,
    scrim = Color.Black,
)

/** One radius per role: a panel holds content, a control is pressed, a tag only labels. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(5.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

// ══════════════════════════════════════════════════════════════════
//  Semantic Tokens — يُستخدم في الشاشات بدل الألوان الثابتة
// ══════════════════════════════════════════════════════════════════
data class AppColorTokens(
    val screenBackground: Color,
    val cardBackground: Color,
    val cardBackgroundVariant: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textSubtle: Color,
    val divider: Color,
    val surfaceVariant: Color,
    val border: Color,
    val isDark: Boolean,
    /** Money received, and the main action of a screen. */
    val brand: Color,
    val onBrand: Color,
    val brandSoft: Color,
    /** The ground of the main button and of received money, under white text. */
    val brandFill: Color,
    /** Money owed; also what deletes. [owedStripe] is the hatching over [owedSoft]. */
    val owed: Color,
    /** The ground of a deleting button or an unread badge, under white text. */
    val owedFill: Color,
    val owedSoft: Color,
    val owedStripe: Color,
    /** Running low, waiting, expiring. */
    val warning: Color,
    val warningSoft: Color,
    /** The second series of a chart. */
    val series: Color,
    /** The side navigation and the start screens, under white text. */
    val deep: Color,
)

private val LightTokens = AppColorTokens(
    screenBackground = LightBackground,
    cardBackground = LightSurface,
    cardBackgroundVariant = LightSurfaceVariant,
    textPrimary = LightOnSurface,
    textSecondary = LightOnSurfaceVar,
    textSubtle = LightSubtle,
    divider = LightDivider,
    surfaceVariant = LightSurfaceVariant,
    border = LightBorder,
    isDark = false,
    brand = Emerald500,
    onBrand = Color.White,
    brandSoft = Emerald50,
    brandFill = Emerald500,
    owed = DebtRed,
    owedFill = DebtRed,
    owedSoft = Color(0xFFF8E3E6),
    owedStripe = Color(0xFFF1D0D6),
    warning = UnpaidAmber,
    warningSoft = Color(0xFFFAEBC8),
    series = Cyan500,
    deep = Emerald900,
)

private val DarkTokens = AppColorTokens(
    screenBackground = DarkBackground,
    cardBackground = DarkSurface,
    cardBackgroundVariant = DarkSurfaceVariant,
    textPrimary = DarkOnSurface,
    textSecondary = DarkOnSurfaceVar,
    textSubtle = DarkSubtle,
    divider = DarkDivider,
    surfaceVariant = DarkSurfaceVariant,
    border = DarkBorder,
    isDark = true,
    brand = Emerald400,
    onBrand = Color(0xFF06291F),
    brandSoft = Color(0xFF1D3F35),
    brandFill = Color(0xFF18785F),
    owed = Color(0xFFFF8FA0),
    owedFill = Color(0xFFB83A50),
    owedSoft = Color(0xFF43202A),
    owedStripe = Color(0xFF562834),
    warning = Color(0xFFF0C063),
    warningSoft = Color(0xFF40351B),
    series = Color(0xFF8CC1E0),
    deep = Color(0xFF0B1613),
)

val LocalAppColors = compositionLocalOf {
    LightTokens
}

// ══════════════════════════════════════════════════════════════════
//  Theme Composable
// ══════════════════════════════════════════════════════════════════
@Composable
fun SalesManagerTheme(settings: ThemeSettings, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()

    // قراءة التفضيل بشكل غير متزامن (بدون حجب الـ Main thread).
    // null = لم تصل القيمة المحفوظة بعد: لا نرسم المحتوى حتى لا يظهر إطار بالمظهر المعاكس.
    val storedDark by settings.darkMode.collectAsState<Boolean, Boolean?>(initial = null)
    val isDark = storedDark ?: return

    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val tokens = if (isDark) DarkTokens else LightTokens

    // دالة التبديل — تحفظ في DataStore فوراً
    val toggle: () -> Unit = {
        scope.launch {
            settings.setDarkMode(!isDark)
        }
    }

    CompositionLocalProvider(
        // Single place for the root layout direction (see AppLocale).
        LocalLayoutDirection provides AppLocale.layoutDirection,
        LocalDarkTheme provides isDark,
        LocalToggleTheme provides toggle,
        LocalAppColors provides tokens
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = appTypography(),
            shapes = AppShapes,
            content = content
        )
    }
}

// ══════════════════════════════════════════════════════════════════
//  Helpers — اختصارات للوصول من أي Composable
// ══════════════════════════════════════════════════════════════════
val appColors: AppColorTokens
@Composable get() = LocalAppColors.current

val isDarkTheme: Boolean
@Composable get() = LocalDarkTheme.current

val toggleTheme: () -> Unit
@Composable get() = LocalToggleTheme.current
