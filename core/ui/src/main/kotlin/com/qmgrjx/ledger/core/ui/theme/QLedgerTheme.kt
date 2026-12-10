package com.qmgrjx.ledger.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qmgrjx.ledger.core.model.ThemeMode
import com.qmgrjx.ledger.core.model.ThemePalette

/**
 * Semantic colours for money movement. Kept separate from the Material scheme so an
 * expense always reads as an expense, whatever palette the user picked.
 *
 * Every value stays readable as text on both a plain card and the tinted banner
 * gradients the screens draw, so amounts never fade into their own background.
 */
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
    // Deepened from #D14343, which only reached ~3.7:1 on the tinted banners. The chosen
    // values clear 5:1 on every palette's banner and 6:1 on a plain card, so a red or a
    // green amount reads the same on 明细's white rows as on 资产's tinted banner.
    expense = Color(0xFFB81D1D),
    expenseContainer = Color(0xFFFFEAE7),
    income = Color(0xFF0B6E5A),
    incomeContainer = Color(0xFFE2F4EF),
    transfer = Color(0xFF1B5BBF),
    transferContainer = Color(0xFFE5EFFC),
)

private val DarkFinanceColors = FinanceColors(
    // Lifted off Material's #FF8A80, which only reached 4.1:1 as an expense figure on
    // the amber "总资产" banner. #FF9A91 clears 5:1 on every palette's banner.
    expense = Color(0xFFFF9A91),
    expenseContainer = Color(0xFF471C1C),
    income = Color(0xFF5CE1BE),
    incomeContainer = Color(0xFF103B31),
    transfer = Color(0xFF8AB8FF),
    transferContainer = Color(0xFF162E4E),
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinanceColors }

// Material keeps these constant across palettes; only the brand hues change.
private val ErrorLight = Color(0xFFB3261E)
private val OnErrorLight = Color(0xFFFFFFFF)
private val ErrorContainerLight = Color(0xFFFFDAD6)
private val OnErrorContainerLight = Color(0xFF410E0B)
private val ErrorDark = Color(0xFFFFB4AB)
private val OnErrorDark = Color(0xFF690005)
private val ErrorContainerDark = Color(0xFF93000A)
private val OnErrorContainerDark = Color(0xFFFFDAD6)

/**
 * One palette, fully specified.
 *
 * Material's baseline schemes fill every role this struct leaves out with its own
 * purple-grey ramp, which is what used to leak into keypads, chips, dividers and chart
 * tracks. Declaring all of them keeps every surface on the palette's own hue, and makes
 * the contrast of each pair something we chose rather than something we inherited.
 */
@Immutable
private data class BrandPalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val inversePrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val background: Color,
    val onBackground: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color,
)

private fun BrandPalette.toScheme(dark: Boolean): ColorScheme {
    val base = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = inversePrimary,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background,
            onBackground = onBackground,
            surface = background,
            onSurface = onBackground,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            surfaceBright = surfaceContainerHigh,
            surfaceDim = surfaceContainerLowest,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            outline = outline,
            outlineVariant = outlineVariant,
            error = ErrorDark,
            onError = OnErrorDark,
            errorContainer = ErrorContainerDark,
            onErrorContainer = OnErrorContainerDark,
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = inversePrimary,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background,
            onBackground = onBackground,
            surface = background,
            onSurface = onBackground,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            surfaceBright = surfaceContainerLowest,
            surfaceDim = surfaceContainerHigh,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            outline = outline,
            outlineVariant = outlineVariant,
            error = ErrorLight,
            onError = OnErrorLight,
            errorContainer = ErrorContainerLight,
            onErrorContainer = OnErrorContainerLight,
            scrim = Color.Black,
        )
    }
    return base
}

private fun lightBrandPalette(palette: ThemePalette): BrandPalette = when (palette) {
    ThemePalette.EMERALD -> BrandPalette(
        primary = Color(0xFF0E7C66),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCFF5EA),
        onPrimaryContainer = Color(0xFF00251C),
        inversePrimary = Color(0xFF66DBBE),
        secondary = Color(0xFF4A635C),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFCBE4DB),
        onSecondaryContainer = Color(0xFF0B241E),
        tertiary = Color(0xFF3E6375),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC3E8FB),
        onTertiaryContainer = Color(0xFF041E2A),
        background = Color(0xFFF6FAF8),
        onBackground = Color(0xFF0F1513),
        surfaceVariant = Color(0xFFDBE5E1),
        onSurfaceVariant = Color(0xFF46534E),
        outline = Color(0xFF6F7B76),
        outlineVariant = Color(0xFFC6D2CD),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFEFF5F2),
        surfaceContainer = Color(0xFFE7EFEB),
        surfaceContainerHigh = Color(0xFFDFE9E5),
        surfaceContainerHighest = Color(0xFFD4E1DC),
        inverseSurface = Color(0xFF2A3230),
        inverseOnSurface = Color(0xFFEDF4F1),
    )

    ThemePalette.SAPPHIRE -> BrandPalette(
        primary = Color(0xFF1B5BBF),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD8E4FF),
        onPrimaryContainer = Color(0xFF001A43),
        inversePrimary = Color(0xFFAEC7FF),
        secondary = Color(0xFF545F71),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFCCDAF2),
        onSecondaryContainer = Color(0xFF111C2B),
        tertiary = Color(0xFF6D5677),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF5D9FE),
        onTertiaryContainer = Color(0xFF271430),
        background = Color(0xFFF8F9FD),
        onBackground = Color(0xFF111318),
        surfaceVariant = Color(0xFFE0E2EC),
        onSurfaceVariant = Color(0xFF44474F),
        outline = Color(0xFF74777F),
        outlineVariant = Color(0xFFC4C6D0),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFEFF1F8),
        surfaceContainer = Color(0xFFE8EBF4),
        surfaceContainerHigh = Color(0xFFE0E4EF),
        surfaceContainerHighest = Color(0xFFD8DDEA),
        inverseSurface = Color(0xFF2E3135),
        inverseOnSurface = Color(0xFFF0F0F4),
    )

    ThemePalette.AMBER -> BrandPalette(
        primary = Color(0xFF9A5B00),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFDDB7),
        onPrimaryContainer = Color(0xFF2E1500),
        inversePrimary = Color(0xFFFFBA68),
        secondary = Color(0xFF755945),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF7D3B3),
        onSecondaryContainer = Color(0xFF2A1706),
        tertiary = Color(0xFF5F6135),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFE4E6AC),
        onTertiaryContainer = Color(0xFF1B1D00),
        background = Color(0xFFFFFBF7),
        onBackground = Color(0xFF1E1913),
        surfaceVariant = Color(0xFFEDE0D4),
        onSurfaceVariant = Color(0xFF4E453C),
        outline = Color(0xFF80766A),
        outlineVariant = Color(0xFFD2C5B9),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFBF2E9),
        surfaceContainer = Color(0xFFF5ECE1),
        surfaceContainerHigh = Color(0xFFEFE5DA),
        surfaceContainerHighest = Color(0xFFE7DACD),
        inverseSurface = Color(0xFF342E27),
        inverseOnSurface = Color(0xFFF8EEE2),
    )

    ThemePalette.ROSE -> BrandPalette(
        primary = Color(0xFFB52B4F),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFD9DF),
        onPrimaryContainer = Color(0xFF400014),
        inversePrimary = Color(0xFFFFB2BF),
        secondary = Color(0xFF75565C),
        onSecondary = Color.White,
        // Deliberately a different tone from primaryContainer: the 我的 / 资产 banners
        // blend the two, and identical values flattened the gradient into one block.
        secondaryContainer = Color(0xFFF3D4DC),
        onSecondaryContainer = Color(0xFF2C151A),
        tertiary = Color(0xFF6F5575),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF7D8FB),
        onTertiaryContainer = Color(0xFF28132D),
        background = Color(0xFFFFFBFA),
        onBackground = Color(0xFF1F1517),
        surfaceVariant = Color(0xFFF2DEE2),
        onSurfaceVariant = Color(0xFF524347),
        outline = Color(0xFF837377),
        outlineVariant = Color(0xFFD6C2C6),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFDF1F2),
        surfaceContainer = Color(0xFFF9EAEC),
        surfaceContainerHigh = Color(0xFFF4E3E5),
        surfaceContainerHighest = Color(0xFFEBD8DB),
        inverseSurface = Color(0xFF36292C),
        inverseOnSurface = Color(0xFFFBEDEF),
    )
}

private fun darkBrandPalette(palette: ThemePalette): BrandPalette = when (palette) {
    ThemePalette.EMERALD -> BrandPalette(
        primary = Color(0xFF66DBBE),
        onPrimary = Color(0xFF00382C),
        primaryContainer = Color(0xFF005141),
        onPrimaryContainer = Color(0xFFCFF5EA),
        inversePrimary = Color(0xFF0E7C66),
        secondary = Color(0xFFB1CCC3),
        onSecondary = Color(0xFF1D352F),
        secondaryContainer = Color(0xFF334B44),
        onSecondaryContainer = Color(0xFFCDE8DF),
        tertiary = Color(0xFFA6CCE0),
        onTertiary = Color(0xFF0B3546),
        tertiaryContainer = Color(0xFF274C5E),
        onTertiaryContainer = Color(0xFFC3E8FB),
        background = Color(0xFF101413),
        onBackground = Color(0xFFE1E8E5),
        surfaceVariant = Color(0xFF3F4946),
        onSurfaceVariant = Color(0xFFB7C4BF),
        outline = Color(0xFF899390),
        outlineVariant = Color(0xFF3F4946),
        surfaceContainerLowest = Color(0xFF0A0D0C),
        surfaceContainerLow = Color(0xFF171D1B),
        surfaceContainer = Color(0xFF1C2321),
        surfaceContainerHigh = Color(0xFF262D2B),
        surfaceContainerHighest = Color(0xFF313836),
        inverseSurface = Color(0xFFE1E8E5),
        inverseOnSurface = Color(0xFF2A3230),
    )

    ThemePalette.SAPPHIRE -> BrandPalette(
        primary = Color(0xFFAEC7FF),
        onPrimary = Color(0xFF002E6E),
        primaryContainer = Color(0xFF00439B),
        onPrimaryContainer = Color(0xFFD8E4FF),
        inversePrimary = Color(0xFF1B5BBF),
        secondary = Color(0xFFBCC7DC),
        onSecondary = Color(0xFF263141),
        secondaryContainer = Color(0xFF3C4758),
        onSecondaryContainer = Color(0xFFD8E3F8),
        tertiary = Color(0xFFD8B9E2),
        onTertiary = Color(0xFF3C2945),
        tertiaryContainer = Color(0xFF543F5D),
        onTertiaryContainer = Color(0xFFF5D9FE),
        background = Color(0xFF111318),
        onBackground = Color(0xFFE2E2E9),
        surfaceVariant = Color(0xFF44474F),
        onSurfaceVariant = Color(0xFFC4C6D0),
        outline = Color(0xFF8E9099),
        outlineVariant = Color(0xFF44474F),
        surfaceContainerLowest = Color(0xFF0C0E13),
        surfaceContainerLow = Color(0xFF181B22),
        surfaceContainer = Color(0xFF1E222A),
        surfaceContainerHigh = Color(0xFF282C35),
        surfaceContainerHighest = Color(0xFF333741),
        inverseSurface = Color(0xFFE2E2E9),
        inverseOnSurface = Color(0xFF2E3135),
    )

    ThemePalette.AMBER -> BrandPalette(
        primary = Color(0xFFFFBA68),
        onPrimary = Color(0xFF532F00),
        primaryContainer = Color(0xFF6B3D00),
        onPrimaryContainer = Color(0xFFFFDDB7),
        inversePrimary = Color(0xFF9A5B00),
        secondary = Color(0xFFE7BFA2),
        onSecondary = Color(0xFF432B1B),
        secondaryContainer = Color(0xFF5C4130),
        onSecondaryContainer = Color(0xFFFFDCC4),
        tertiary = Color(0xFFC8CA8E),
        onTertiary = Color(0xFF313300),
        tertiaryContainer = Color(0xFF474900),
        onTertiaryContainer = Color(0xFFE4E6AC),
        background = Color(0xFF15120F),
        onBackground = Color(0xFFEDE0D4),
        surfaceVariant = Color(0xFF4E453C),
        onSurfaceVariant = Color(0xFFD2C5B9),
        outline = Color(0xFF9A8F84),
        outlineVariant = Color(0xFF4E453C),
        surfaceContainerLowest = Color(0xFF0F0D0B),
        surfaceContainerLow = Color(0xFF1D1915),
        surfaceContainer = Color(0xFF24201B),
        surfaceContainerHigh = Color(0xFF2F2A24),
        surfaceContainerHighest = Color(0xFF3A342D),
        inverseSurface = Color(0xFFEDE0D4),
        inverseOnSurface = Color(0xFF342E27),
    )

    ThemePalette.ROSE -> BrandPalette(
        primary = Color(0xFFFFB2BF),
        onPrimary = Color(0xFF670024),
        primaryContainer = Color(0xFF910E38),
        onPrimaryContainer = Color(0xFFFFD9DF),
        inversePrimary = Color(0xFFB52B4F),
        secondary = Color(0xFFE3BDC3),
        onSecondary = Color(0xFF43272D),
        secondaryContainer = Color(0xFF5B3C43),
        onSecondaryContainer = Color(0xFFFFD9DF),
        tertiary = Color(0xFFDDBBE4),
        onTertiary = Color(0xFF3E2945),
        tertiaryContainer = Color(0xFF563F5D),
        onTertiaryContainer = Color(0xFFF7D8FB),
        background = Color(0xFF171113),
        onBackground = Color(0xFFEEDFE1),
        surfaceVariant = Color(0xFF524347),
        onSurfaceVariant = Color(0xFFD1C3C6),
        outline = Color(0xFF9C8C90),
        outlineVariant = Color(0xFF524347),
        surfaceContainerLowest = Color(0xFF110C0E),
        surfaceContainerLow = Color(0xFF1F181A),
        surfaceContainer = Color(0xFF261E20),
        surfaceContainerHigh = Color(0xFF31282B),
        surfaceContainerHighest = Color(0xFF3C3235),
        inverseSurface = Color(0xFFEEDFE1),
        inverseOnSurface = Color(0xFF36292C),
    )
}

private fun paletteScheme(palette: ThemePalette, dark: Boolean): ColorScheme {
    val spec = if (dark) darkBrandPalette(palette) else lightBrandPalette(palette)
    return spec.toScheme(dark)
}

/**
 * Pure black background, with a full surface ramp re-based on black. Without the ramp the
 * cards, dividers and chart tracks all collapse into the same black rectangle and the
 * screen stops having any depth.
 */
private fun ColorScheme.toOledBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0C0E),
    surfaceContainer = Color(0xFF121417),
    surfaceContainerHigh = Color(0xFF1A1D21),
    surfaceContainerHighest = Color(0xFF23272B),
    surfaceVariant = Color(0xFF2C3134),
    outline = Color(0xFF8A9196),
    outlineVariant = Color(0xFF333A3E),
    inverseSurface = Color(0xFFE6E9E8),
    inverseOnSurface = Color(0xFF1A1D1C),
)

/**
 * Text fields, menus and snackbars take Material's extra-small corner. Its 4dp default read
 * as a square box next to the 14–20dp cards and buttons, so every input in the app shares
 * the same soft corner instead.
 */
val QLedgerShapes = Shapes(extraSmall = RoundedCornerShape(14.dp))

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

/**
 * Whether the app should draw its dark surfaces. Shared with the activity so the system
 * status-bar icons follow the theme the user chose rather than the system theme.
 */
fun resolveDarkTheme(themeMode: ThemeMode, systemDark: Boolean): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.OLED_DARK -> true
}

@Composable
fun QLedgerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    palette: ThemePalette = ThemePalette.EMERALD,
    content: @Composable () -> Unit,
) {
    val darkTheme = resolveDarkTheme(themeMode, isSystemInDarkTheme())
    val context = LocalContext.current

    val colorScheme = remember(dynamicColor, darkTheme, palette, themeMode) {
        val base = when {
            dynamicColor && darkTheme -> dynamicDarkColorScheme(context)
            dynamicColor -> dynamicLightColorScheme(context)
            else -> paletteScheme(palette, darkTheme)
        }
        if (themeMode == ThemeMode.OLED_DARK) base.toOledBlack() else base
    }

    val financeColors = if (darkTheme) DarkFinanceColors else LightFinanceColors

    CompositionLocalProvider(LocalFinanceColors provides financeColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QLedgerTypography,
            shapes = QLedgerShapes,
            content = content,
        )
    }
}
