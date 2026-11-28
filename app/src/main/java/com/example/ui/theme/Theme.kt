package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val EtafaqnaLightColorScheme = lightColorScheme(
    primary = GreenPrimary,
    onPrimary = Color.White,
    primaryContainer = GreenTintBg,
    onPrimaryContainer = GreenDark,
    secondary = OrangeAccent,
    onSecondary = Color.White,
    secondaryContainer = OrangeTintBg,
    onSecondaryContainer = OrangePillFg,
    tertiary = PurpleAccent,
    onTertiary = Color.White,
    tertiaryContainer = PurpleTintBg,
    onTertiaryContainer = PurpleIconFg,
    background = PaperBackground,
    onBackground = InkPrimary,
    surface = CardWhite,
    onSurface = InkPrimary,
    surfaceVariant = SoftSurface,
    onSurfaceVariant = InkMuted,
    outline = BorderLine,
    outlineVariant = CardBorder,
    error = OverdueColor,
    onError = Color.White
)

@Composable
fun EtafaqnaTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = EtafaqnaLightColorScheme,
            typography = EtafaqnaTypography,
            content = content
        )
    }
}
