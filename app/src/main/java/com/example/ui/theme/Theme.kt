package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class MarketColors(
    val isDark: Boolean,
    val bullish: Color,
    val bullishContainer: Color,
    val bearish: Color,
    val bearishContainer: Color,
    val neutral: Color,
    val neutralContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val goldAccent: Color,
    val goldContainer: Color
)

private val DarkMarketColors = MarketColors(
    isDark = true,
    bullish = BullishEmerald,
    bullishContainer = BullishEmeraldDarkBg,
    bearish = BearishCrimson,
    bearishContainer = BearishCrimsonDarkBg,
    neutral = NeutralSlate,
    neutralContainer = NeutralDarkBg,
    warning = WarningAmber,
    warningContainer = WarningAmberDarkBg,
    goldAccent = BullionGold,
    goldContainer = BullionGoldContainer
)

private val LightMarketColors = MarketColors(
    isDark = false,
    bullish = BullishEmeraldLightInk,
    bullishContainer = BullishEmeraldLightBg,
    bearish = BearishCrimsonLightInk,
    bearishContainer = BearishCrimsonLightBg,
    neutral = NeutralLightInk,
    neutralContainer = NeutralLightBg,
    warning = Color(0xFFBE123C),
    warningContainer = WarningAmberLightBg,
    goldAccent = DeepGold,
    goldContainer = DeepGoldContainer
)

val LocalMarketColors = staticCompositionLocalOf { DarkMarketColors }

private val AurumDarkColorScheme = darkColorScheme(
    primary = BullionGold,
    onPrimary = Color(0xFF021A0E),
    primaryContainer = BullionGoldContainer,
    onPrimaryContainer = BullionGoldBright,
    secondary = BearishCrimson,
    onSecondary = Color.White,
    secondaryContainer = BearishCrimsonDarkBg,
    onSecondaryContainer = Color(0xFFFFB4C2),
    tertiary = BullionGoldBright,
    onTertiary = Color(0xFF032112),
    background = ObsidianBg,
    onBackground = SlateInk,
    surface = ObsidianSurface,
    onSurface = SlateInk,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = BearishCrimson,
    onError = Color.White,
    errorContainer = BearishCrimsonDarkBg,
    onErrorContainer = Color(0xFFFFB4C2)
)

private val AurumLightColorScheme = lightColorScheme(
    primary = DeepGold,
    onPrimary = Color.White,
    primaryContainer = DeepGoldContainer,
    onPrimaryContainer = Color(0xFF022C22),
    secondary = BearishCrimsonLightInk,
    onSecondary = Color.White,
    secondaryContainer = BearishCrimsonLightBg,
    onSecondaryContainer = Color(0xFF7F1D1D),
    tertiary = BullishEmeraldLightInk,
    onTertiary = Color.White,
    background = AlabasterBg,
    onBackground = InkCharcoal,
    surface = AlabasterSurface,
    onSurface = InkCharcoal,
    surfaceVariant = AlabasterSurfaceHigh,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = AlabasterSurface,
    surfaceContainerLow = AlabasterBg,
    surfaceContainer = AlabasterSurfaceHigh,
    surfaceContainerHigh = Color(0xFFDDE5E6),
    outline = AlabasterOutline,
    outlineVariant = Color(0xFFDCE4E5),
    error = BearishCrimsonLightInk,
    onError = Color.White,
    errorContainer = BearishCrimsonLightBg,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val AurumShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AurumXTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AurumDarkColorScheme else AurumLightColorScheme
    val marketColors = if (darkTheme) DarkMarketColors else LightMarketColors

    CompositionLocalProvider(LocalMarketColors provides marketColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AurumTypography,
            shapes = AurumShapes,
            content = content
        )
    }
}
