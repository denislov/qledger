package com.qmgrjx.ledger.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.qmgrjx.ledger.core.model.ThemeMode
import com.qmgrjx.ledger.core.model.ThemePalette

@Immutable
data class FinanceColors(
    val expense: Color,
    val expenseContainer: Color,
    val income: Color,
    val incomeContainer: Color,
    val transfer: Color,
    val transferContainer: Color,
)

private val LightFinanceColors = FinanceColors(
    expense = Color(0xFFD14343),
    expenseContainer = Color(0xFFFFEBEB),
    income = Color(0xFF0E7C66),
    incomeContainer = Color(0xFFE3F5F0),
    transfer = Color(0xFF1D62B5),
    transferContainer = Color(0xFFE6F0FC),
)

private val DarkFinanceColors = FinanceColors(
    expense = Color(0xFFFF8A80),
    expenseContainer = Color(0xFF471C1C),
    income = Color(0xFF5CE1BE),
    incomeContainer = Color(0xFF103B31),
    transfer = Color(0xFF8AB8FF),
    transferContainer = Color(0xFF162E4E),
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinanceColors }

private fun paletteLightScheme(palette: ThemePalette): ColorScheme = when (palette) {
    ThemePalette.EMERALD -> lightColorScheme(
        primary = Color(0xFF0E7C66),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCFF5EA),
        onPrimaryContainer = Color(0xFF002119),
        secondary = Color(0xFF4A635C),
        secondaryContainer = Color(0xFFCDE8DF),
        tertiary = Color(0xFF3E6375),
        background = Color(0xFFF6FAF8),
        surface = Color(0xFFF6FAF8),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF0F5F2),
        surfaceContainer = Color(0xFFEAEFEC),
    )

    ThemePalette.SAPPHIRE -> lightColorScheme(
        primary = Color(0xFF1B5BBF),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD8E4FF),
        onPrimaryContainer = Color(0xFF001A43),
        secondary = Color(0xFF545F71),
        secondaryContainer = Color(0xFFD8E3F8),
        tertiary = Color(0xFF6D5677),
        background = Color(0xFFF8F9FD),
        surface = Color(0xFFF8F9FD),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF1F4FA),
        surfaceContainer = Color(0xFFEAEFF7),
    )

    ThemePalette.AMBER -> lightColorScheme(
        primary = Color(0xFF9A5B00),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFDDB7),
        onPrimaryContainer = Color(0xFF321A00),
        secondary = Color(0xFF755945),
        secondaryContainer = Color(0xFFFFDCC4),
        background = Color(0xFFFFFBF7),
        surface = Color(0xFFFFFBF7),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFAF3EC),
        surfaceContainer = Color(0xFFF4EBE2),
    )

    ThemePalette.ROSE -> lightColorScheme(
        primary = Color(0xFFB52B4F),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFD9DF),
        onPrimaryContainer = Color(0xFF3F0014),
        secondary = Color(0xFF75565C),
        secondaryContainer = Color(0xFFFFD9DF),
        background = Color(0xFFFFFBFA),
        surface = Color(0xFFFFFBFA),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFAF1F2),
        surfaceContainer = Color(0xFFF5E9EB),
    )
}

private fun paletteDarkScheme(palette: ThemePalette): ColorScheme = when (palette) {
    ThemePalette.EMERALD -> darkColorScheme(
        primary = Color(0xFF66DBBE),
        onPrimary = Color(0xFF00382C),
        primaryContainer = Color(0xFF005141),
        onPrimaryContainer = Color(0xFFCFF5EA),
        secondary = Color(0xFFB1CCC3),
        secondaryContainer = Color(0xFF334B44),
        background = Color(0xFF101413),
        surface = Color(0xFF101413),
        surfaceContainerLow = Color(0xFF171D1B),
        surfaceContainer = Color(0xFF1C2321),
    )

    ThemePalette.SAPPHIRE -> darkColorScheme(
        primary = Color(0xFFAEC7FF),
        onPrimary = Color(0xFF002E6E),
        primaryContainer = Color(0xFF00439B),
        onPrimaryContainer = Color(0xFFD8E4FF),
        secondary = Color(0xFFBCC7DC),
        background = Color(0xFF111318),
        surface = Color(0xFF111318),
        surfaceContainerLow = Color(0xFF181B22),
        surfaceContainer = Color(0xFF1E222A),
    )

    ThemePalette.AMBER -> darkColorScheme(
        primary = Color(0xFFFFBA68),
        onPrimary = Color(0xFF532F00),
        primaryContainer = Color(0xFF754400),
        onPrimaryContainer = Color(0xFFFFDDB7),
        background = Color(0xFF15120F),
        surface = Color(0xFF15120F),
        surfaceContainerLow = Color(0xFF1D1915),
        surfaceContainer = Color(0xFF24201B),
    )

    ThemePalette.ROSE -> darkColorScheme(
        primary = Color(0xFFFFB2BF),
        onPrimary = Color(0xFF670024),
        primaryContainer = Color(0xFF910E38),
        onPrimaryContainer = Color(0xFFFFD9DF),
        background = Color(0xFF171113),
        surface = Color(0xFF171113),
        surfaceContainerLow = Color(0xFF1F181A),
        surfaceContainer = Color(0xFF261E20),
    )
}

private fun ColorScheme.toOledBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0C0E),
    surfaceContainer = Color(0xFF121417),
    surfaceContainerHigh = Color(0xFF1A1D21),
)

val QLedgerTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 32.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
)

@Composable
fun QLedgerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    palette: ThemePalette = ThemePalette.EMERALD,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.OLED_DARK -> true
    }

    val context = LocalContext.current
    var colorScheme = when {
        dynamicColor && useDark -> dynamicDarkColorScheme(context)
        dynamicColor && !useDark -> dynamicLightColorScheme(context)
        useDark -> paletteDarkScheme(palette)
        else -> paletteLightScheme(palette)
    }

    if (themeMode == ThemeMode.OLED_DARK) {
        colorScheme = colorScheme.toOledBlack()
    }

    val financeColors = if (useDark) DarkFinanceColors else LightFinanceColors

    CompositionLocalProvider(LocalFinanceColors provides financeColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QLedgerTypography,
            content = content,
        )
    }
}
