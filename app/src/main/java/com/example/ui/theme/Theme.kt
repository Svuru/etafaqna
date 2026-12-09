package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.AppThemePalette

@Immutable
data class EtafaqnaPaletteColors(
    val primary: Color,
    val primaryDark: Color,
    val primaryTint: Color,
    val primaryDot: Color,
    val secondary: Color,
    val secondaryTint: Color,
    val secondaryFg: Color,
    val tertiary: Color,
    val tertiaryTint: Color,
    val tertiaryFg: Color,
    val background: Color,
    val surface: Color,
    val softSurface: Color,
    val filterTrack: Color,
    val cardBorder: Color,
    val orbOne: Color,
    val orbTwo: Color,
    val orbThree: Color,
    val previewGradientStart: Color,
    val previewGradientEnd: Color
)

fun paletteColorsFor(palette: AppThemePalette): EtafaqnaPaletteColors = when (palette) {
    AppThemePalette.OLIVE_MEADOW -> EtafaqnaPaletteColors(
        primary = GreenPrimary,
        primaryDark = GreenDark,
        primaryTint = GreenTintBadge,
        primaryDot = GreenDot,
        secondary = OrangeAccent,
        secondaryTint = OrangeTintBg,
        secondaryFg = OrangePillFg,
        tertiary = PurpleAccent,
        tertiaryTint = PurpleTintBg,
        tertiaryFg = PurpleIconFg,
        background = PaperBackground,
        surface = CardWhite,
        softSurface = SoftSurface,
        filterTrack = FilterTrackBg,
        cardBorder = CardBorder,
        orbOne = Color(0xFFDCEFD2),
        orbTwo = Color(0xFFFFE5CF),
        orbThree = Color(0xFFE7E3FF),
        previewGradientStart = Color(0xFF597B54),
        previewGradientEnd = Color(0xFFF0A36B)
    )

    AppThemePalette.SUNSET_PEACH -> EtafaqnaPaletteColors(
        primary = Color(0xFFE06D44),
        primaryDark = Color(0xFFB54925),
        primaryTint = Color(0xFFFFE9DD),
        primaryDot = Color(0xFFFF9364),
        secondary = Color(0xFFFFB240),
        secondaryTint = Color(0xFFFFF4DB),
        secondaryFg = Color(0xFFA26208),
        tertiary = Color(0xFFEA5E8A),
        tertiaryTint = Color(0xFFFFE7F0),
        tertiaryFg = Color(0xFFB33862),
        background = Color(0xFFFFF8F4),
        surface = Color(0xFFFFFFFF),
        softSurface = Color(0xFFFFF1E9),
        filterTrack = Color(0xFFFBE8DE),
        cardBorder = Color(0xFFF4DFD3),
        orbOne = Color(0xFFFFD8C4),
        orbTwo = Color(0xFFFFEEB8),
        orbThree = Color(0xFFFFD5E5),
        previewGradientStart = Color(0xFFE06D44),
        previewGradientEnd = Color(0xFFFFB240)
    )

    AppThemePalette.OCEAN_BREEZE -> EtafaqnaPaletteColors(
        primary = Color(0xFF14828A),
        primaryDark = Color(0xFF0B5F66),
        primaryTint = Color(0xFFDDF5F7),
        primaryDot = Color(0xFF34C4CE),
        secondary = Color(0xFF3E8EF7),
        secondaryTint = Color(0xFFE4F0FF),
        secondaryFg = Color(0xFF1A5CB5),
        tertiary = Color(0xFF28B899),
        tertiaryTint = Color(0xFFDFF8F1),
        tertiaryFg = Color(0xFF157D66),
        background = Color(0xFFF3FAFC),
        surface = Color(0xFFFFFFFF),
        softSurface = Color(0xFFEAF5F8),
        filterTrack = Color(0xFFE0F0F4),
        cardBorder = Color(0xFFD8EBEE),
        orbOne = Color(0xFFC9EFF3),
        orbTwo = Color(0xFFD6E8FF),
        orbThree = Color(0xFFCFF6EA),
        previewGradientStart = Color(0xFF14828A),
        previewGradientEnd = Color(0xFF3E8EF7)
    )

    AppThemePalette.BERRY_BLOOM -> EtafaqnaPaletteColors(
        primary = Color(0xFF8B43C7),
        primaryDark = Color(0xFF66279B),
        primaryTint = Color(0xFFF2E4FF),
        primaryDot = Color(0xFFB976EE),
        secondary = Color(0xFFE95694),
        secondaryTint = Color(0xFFFFE4F0),
        secondaryFg = Color(0xFFAD2962),
        tertiary = Color(0xFF5674E8),
        tertiaryTint = Color(0xFFE8EDFF),
        tertiaryFg = Color(0xFF344EB5),
        background = Color(0xFFFAF6FF),
        surface = Color(0xFFFFFFFF),
        softSurface = Color(0xFFF3ECFC),
        filterTrack = Color(0xFFECE2FA),
        cardBorder = Color(0xFFE7DBF7),
        orbOne = Color(0xFFEBD4FF),
        orbTwo = Color(0xFFFFD5E8),
        orbThree = Color(0xFFD8E1FF),
        previewGradientStart = Color(0xFF8B43C7),
        previewGradientEnd = Color(0xFFE95694)
    )

    AppThemePalette.GOLDEN_CITRUS -> EtafaqnaPaletteColors(
        primary = Color(0xFFC87D08),
        primaryDark = Color(0xFF935900),
        primaryTint = Color(0xFFFFF1CE),
        primaryDot = Color(0xFFF3AF29),
        secondary = Color(0xFF47A76A),
        secondaryTint = Color(0xFFE1F6E8),
        secondaryFg = Color(0xFF237642),
        tertiary = Color(0xFFF06F47),
        tertiaryTint = Color(0xFFFFE8E0),
        tertiaryFg = Color(0xFFB5411F),
        background = Color(0xFFFFFBF1),
        surface = Color(0xFFFFFFFF),
        softSurface = Color(0xFFFFF5DF),
        filterTrack = Color(0xFFFAEDD0),
        cardBorder = Color(0xFFF3E4BE),
        orbOne = Color(0xFFFFE9AF),
        orbTwo = Color(0xFFD2F3DE),
        orbThree = Color(0xFFFFDDD2),
        previewGradientStart = Color(0xFFF3AF29),
        previewGradientEnd = Color(0xFF47A76A)
    )

    AppThemePalette.TROPICAL_FIESTA -> EtafaqnaPaletteColors(
        primary = Color(0xFF0EA597),
        primaryDark = Color(0xFF07796E),
        primaryTint = Color(0xFFD6FAF4),
        primaryDot = Color(0xFF2CD8C5),
        secondary = Color(0xFFFF6B6B),
        secondaryTint = Color(0xFFFFE5E5),
        secondaryFg = Color(0xFFC23535),
        tertiary = Color(0xFFFFB703),
        tertiaryTint = Color(0xFFFFF3CC),
        tertiaryFg = Color(0xFF9C6800),
        background = Color(0xFFF3FEFC),
        surface = Color(0xFFFFFFFF),
        softSurface = Color(0xFFE8FAF6),
        filterTrack = Color(0xFFDDF5F0),
        cardBorder = Color(0xFFCEEDE7),
        orbOne = Color(0xFFC2F7ED),
        orbTwo = Color(0xFFFFD6D6),
        orbThree = Color(0xFFFFEEB8),
        previewGradientStart = Color(0xFF0EA597),
        previewGradientEnd = Color(0xFFFF6B6B)
    )
}

val LocalAppPalette = staticCompositionLocalOf { paletteColorsFor(AppThemePalette.OLIVE_MEADOW) }
val LocalAnimatedBackgroundEnabled = staticCompositionLocalOf { true }
val LocalAnimationsEnabled = staticCompositionLocalOf { true }

@Composable
fun EtafaqnaTheme(
    palette: AppThemePalette = AppThemePalette.OLIVE_MEADOW,
    animatedBackgroundEnabled: Boolean = true,
    animationsEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val target = paletteColorsFor(palette)
    val animSpec = tween<Color>(durationMillis = if (animationsEnabled) 450 else 0)

    val primary by animateColorAsState(target.primary, animSpec, label = "primary")
    val primaryDark by animateColorAsState(target.primaryDark, animSpec, label = "primaryDark")
    val primaryTint by animateColorAsState(target.primaryTint, animSpec, label = "primaryTint")
    val primaryDot by animateColorAsState(target.primaryDot, animSpec, label = "primaryDot")
    val secondary by animateColorAsState(target.secondary, animSpec, label = "secondary")
    val secondaryTint by animateColorAsState(target.secondaryTint, animSpec, label = "secondaryTint")
    val secondaryFg by animateColorAsState(target.secondaryFg, animSpec, label = "secondaryFg")
    val tertiary by animateColorAsState(target.tertiary, animSpec, label = "tertiary")
    val tertiaryTint by animateColorAsState(target.tertiaryTint, animSpec, label = "tertiaryTint")
    val tertiaryFg by animateColorAsState(target.tertiaryFg, animSpec, label = "tertiaryFg")
    val background by animateColorAsState(target.background, animSpec, label = "background")
    val surface by animateColorAsState(target.surface, animSpec, label = "surface")
    val softSurface by animateColorAsState(target.softSurface, animSpec, label = "softSurface")
    val filterTrack by animateColorAsState(target.filterTrack, animSpec, label = "filterTrack")
    val cardBorder by animateColorAsState(target.cardBorder, animSpec, label = "cardBorder")
    val orbOne by animateColorAsState(target.orbOne, animSpec, label = "orbOne")
    val orbTwo by animateColorAsState(target.orbTwo, animSpec, label = "orbTwo")
    val orbThree by animateColorAsState(target.orbThree, animSpec, label = "orbThree")

    val animatedPalette = EtafaqnaPaletteColors(
        primary = primary,
        primaryDark = primaryDark,
        primaryTint = primaryTint,
        primaryDot = primaryDot,
        secondary = secondary,
        secondaryTint = secondaryTint,
        secondaryFg = secondaryFg,
        tertiary = tertiary,
        tertiaryTint = tertiaryTint,
        tertiaryFg = tertiaryFg,
        background = background,
        surface = surface,
        softSurface = softSurface,
        filterTrack = filterTrack,
        cardBorder = cardBorder,
        orbOne = orbOne,
        orbTwo = orbTwo,
        orbThree = orbThree,
        previewGradientStart = target.previewGradientStart,
        previewGradientEnd = target.previewGradientEnd
    )

    val colorScheme = lightColorScheme(
        primary = animatedPalette.primary,
        onPrimary = Color.White,
        primaryContainer = animatedPalette.primaryTint,
        onPrimaryContainer = animatedPalette.primaryDark,
        secondary = animatedPalette.secondary,
        onSecondary = Color.White,
        secondaryContainer = animatedPalette.secondaryTint,
        onSecondaryContainer = animatedPalette.secondaryFg,
        tertiary = animatedPalette.tertiary,
        onTertiary = Color.White,
        tertiaryContainer = animatedPalette.tertiaryTint,
        onTertiaryContainer = animatedPalette.tertiaryFg,
        background = animatedPalette.background,
        onBackground = InkPrimary,
        surface = animatedPalette.surface,
        onSurface = InkPrimary,
        surfaceVariant = animatedPalette.softSurface,
        onSurfaceVariant = InkMuted,
        outline = animatedPalette.cardBorder,
        outlineVariant = animatedPalette.cardBorder,
        error = OverdueColor,
        onError = Color.White
    )

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalAppPalette provides animatedPalette,
        LocalAnimatedBackgroundEnabled provides animatedBackgroundEnabled,
        LocalAnimationsEnabled provides animationsEnabled
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = EtafaqnaTypography,
            content = content
        )
    }
}
