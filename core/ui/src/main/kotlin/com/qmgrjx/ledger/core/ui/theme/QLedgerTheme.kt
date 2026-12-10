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
import androidx.compose.ui.graphics.lerp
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
        background = Color(0xFFEEF3F1),
        onBackground = Color(0xFF0F1513),
        surfaceVariant = Color(0xFFDBE5E1),
        onSurfaceVariant = Color(0xFF43504B),
        outline = Color(0xFF68746F),
        outlineVariant = Color(0xFFC6D2CD),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF6FAF8),
        surfaceContainer = Color(0xFFE4ECE9),
        surfaceContainerHigh = Color(0xFFDAE5E0),
        surfaceContainerHighest = Color(0xFFD0DDD8),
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
        background = Color(0xFFEFF2F8),
        onBackground = Color(0xFF111318),
        surfaceVariant = Color(0xFFE0E2EC),
        onSurfaceVariant = Color(0xFF42454D),
        outline = Color(0xFF6D7078),
        outlineVariant = Color(0xFFC4C6D0),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF7F9FD),
        surfaceContainer = Color(0xFFE4E9F4),
        surfaceContainerHigh = Color(0xFFDAE1EE),
        surfaceContainerHighest = Color(0xFFD0D8E8),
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
        background = Color(0xFFF5EFE8),
        onBackground = Color(0xFF1E1913),
        surfaceVariant = Color(0xFFEDE0D4),
        onSurfaceVariant = Color(0xFF4B4239),
        outline = Color(0xFF786E62),
        outlineVariant = Color(0xFFD2C5B9),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFCF8F3),
        surfaceContainer = Color(0xFFECE2D6),
        surfaceContainerHigh = Color(0xFFE4D8C8),
        surfaceContainerHighest = Color(0xFFDACBBD),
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
        background = Color(0xFFF6EEF0),
        onBackground = Color(0xFF1F1517),
        surfaceVariant = Color(0xFFF2DEE2),
        onSurfaceVariant = Color(0xFF4E3F43),
        outline = Color(0xFF7A6B6F),
        outlineVariant = Color(0xFFD6C2C6),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFCF7F8),
        surfaceContainer = Color(0xFFEDE0E3),
        surfaceContainerHigh = Color(0xFFE5D5D9),
        surfaceContainerHighest = Color(0xFFDCC9CE),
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
 * Shared shape scale across the app (4 canonical steps):
 * - extraSmall / small (12dp): inputs, menus, buttons, chips, top-bar capsules
 * - medium (16dp): standard cards and grouped containers
 * - large (20dp): hero summary cards (at most one per screen)
 * - extraLarge (24dp): bottom sheets and dialogs
 */
val QLedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/**
 * Canonical spacing, shape, and tonal surface tokens for QLedger's native Material 3 UI.
 *
 * Hero summary cards use a solid tonal tint ([heroContainerColor]) rather than gradients so
 * light, dark, OLED, and Material You dynamic themes stay visually calm and consistent.
 */
object QLedgerTokens {
    val PageHorizontalPadding = 16.dp
    val CardSpacing = 12.dp
    val CardPadding = 16.dp
    val HeroPaddingHorizontal = 18.dp
    val HeroPaddingVertical = 16.dp
    val FabListBottomPadding = 96.dp
    val PlainListBottomPadding = 28.dp

    val HeroShape = RoundedCornerShape(20.dp)
    val CardShape = RoundedCornerShape(16.dp)
    val ControlShape = RoundedCornerShape(12.dp)
    val BadgeShape = RoundedCornerShape(6.dp)

    @Composable
    fun heroContainerColor(): Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
}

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

/**
 * Tactile Soft-UI (Light Neumorphism + Vibrant Color) palette derived from the active
 * Material ColorScheme, supporting Light, Dark, OLED Black, and Material You Dynamic Color.
 */
@Immutable
data class NeuPalette(
    val isDark: Boolean,
    val isOled: Boolean,
    val cardSurface: Color,
    val insetSurface: Color,
    val lightShadow: Color,
    val darkShadow: Color,
    val bevelTopLeft: Color,
    val bevelBottomRight: Color,
    val insetShadowTopLeft: Color,
    val insetHighlightBottomRight: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroGlow: Color,
    val heroShadow: Color,
    val onHero: Color,
    val onHeroMuted: Color,
    val heroPillBg: Color,
    val heroIncomeAccent: Color,
    val heroExpenseAccent: Color,
)

private fun buildNeuPalette(scheme: ColorScheme, isDark: Boolean, isOled: Boolean): NeuPalette {
    return if (isDark) {
        val heroStart = scheme.primaryContainer
        val heroEnd = lerp(scheme.primaryContainer, Color.Black, if (isOled) 0.42f else 0.30f)
        NeuPalette(
            isDark = true,
            isOled = isOled,
            cardSurface = if (isOled) Color(0xFF101316) else scheme.surfaceContainerLow,
            insetSurface = if (isOled) Color(0xFF060708) else scheme.surfaceContainerLowest,
            lightShadow = Color.White.copy(alpha = if (isOled) 0.05f else 0.06f),
            darkShadow = Color.Black.copy(alpha = if (isOled) 0.65f else 0.56f),
            bevelTopLeft = Color.White.copy(alpha = if (isOled) 0.13f else 0.10f),
            bevelBottomRight = Color.Black.copy(alpha = 0.45f),
            insetShadowTopLeft = Color.Black.copy(alpha = 0.62f),
            insetHighlightBottomRight = Color.White.copy(alpha = 0.08f),
            heroStart = heroStart,
            heroEnd = heroEnd,
            heroGlow = scheme.primary.copy(alpha = 0.22f),
            heroShadow = scheme.primary.copy(alpha = if (isOled) 0.16f else 0.24f),
            onHero = scheme.onPrimaryContainer,
            onHeroMuted = scheme.onPrimaryContainer.copy(alpha = 0.80f),
            heroPillBg = Color.Black.copy(alpha = 0.24f),
            heroIncomeAccent = Color(0xFF69F0C8),
            heroExpenseAccent = Color(0xFFFFA89E),
        )
    } else {
        val heroStart = scheme.primary
        val heroEnd = lerp(scheme.primary, Color(0xFF061614), 0.22f)
        NeuPalette(
            isDark = false,
            isOled = false,
            cardSurface = lerp(scheme.surfaceContainerLowest, scheme.background, 0.20f),
            insetSurface = scheme.surfaceContainer,
            lightShadow = Color.White.copy(alpha = 0.94f),
            darkShadow = lerp(scheme.onSurface, scheme.primary, 0.35f).copy(alpha = 0.14f),
            bevelTopLeft = Color.White.copy(alpha = 0.96f),
            bevelBottomRight = scheme.outlineVariant.copy(alpha = 0.40f),
            insetShadowTopLeft = lerp(scheme.onSurface, scheme.primary, 0.25f).copy(alpha = 0.14f),
            insetHighlightBottomRight = Color.White.copy(alpha = 0.88f),
            heroStart = heroStart,
            heroEnd = heroEnd,
            heroGlow = Color.White.copy(alpha = 0.22f),
            heroShadow = scheme.primary.copy(alpha = 0.32f),
            onHero = scheme.onPrimary,
            onHeroMuted = scheme.onPrimary.copy(alpha = 0.82f),
            heroPillBg = Color.Black.copy(alpha = 0.16f),
            heroIncomeAccent = Color(0xFF8CFFE0),
            heroExpenseAccent = Color(0xFFFFCFC8),
        )
    }
}

val LocalNeuPalette = staticCompositionLocalOf {
    buildNeuPalette(paletteScheme(ThemePalette.EMERALD, dark = false), isDark = false, isOled = false)
}

@Composable
fun QLedgerTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    palette: ThemePalette = ThemePalette.EMERALD,
    content: @Composable () -> Unit,
) {
    val darkTheme = resolveDarkTheme(themeMode, isSystemInDarkTheme())
    val isOled = themeMode == ThemeMode.OLED_DARK
    val context = LocalContext.current

    val colorScheme = remember(dynamicColor, darkTheme, palette, themeMode) {
        val base = when {
            dynamicColor && darkTheme -> dynamicDarkColorScheme(context)
            dynamicColor -> dynamicLightColorScheme(context)
            else -> paletteScheme(palette, darkTheme)
        }
        if (isOled) base.toOledBlack() else base
    }

    val financeColors = if (darkTheme) DarkFinanceColors else LightFinanceColors
    val neuPalette = remember(colorScheme, darkTheme, isOled) {
        buildNeuPalette(colorScheme, isDark = darkTheme, isOled = isOled)
    }

    CompositionLocalProvider(
        LocalFinanceColors provides financeColors,
        LocalNeuPalette provides neuPalette,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QLedgerTypography,
            shapes = QLedgerShapes,
            content = content,
        )
    }
}
