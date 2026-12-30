package com.example.desktop.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

val MonoFontFamily = FontFamily.Monospace

@Immutable
data class MarketColors(
    val isDark: Boolean,
    val bullish: Color,
    val bullishContainer: Color,
    val bearish: Color,
    val bearishContainer: Color,
    val neutral: Color,
    val neutralContainer: Color,
    val goldAccent: Color,
    val goldContainer: Color
) {
    fun onSurfaceDotFallback(): Color = if (isDark) Color.White else Color(0xFF0B1113)
}

private val DarkMarketColors = MarketColors(
    isDark = true,
    bullish = Color(0xFF00E676),
    bullishContainer = Color(0xFF072719),
    bearish = Color(0xFFFF3B5C),
    bearishContainer = Color(0xFF2C0B13),
    neutral = Color(0xFF94A3A8),
    neutralContainer = Color(0xFF141C1F),
    goldAccent = Color(0xFF00E676),
    goldContainer = Color(0xFF062818)
)

private val LightMarketColors = MarketColors(
    isDark = false,
    bullish = Color(0xFF047857),
    bullishContainer = Color(0xFFDCFCE7),
    bearish = Color(0xFFDC2626),
    bearishContainer = Color(0xFFFEE2E2),
    neutral = Color(0xFF475559),
    neutralContainer = Color(0xFFE2E8EA),
    goldAccent = Color(0xFF047857),
    goldContainer = Color(0xFFD1FAE5)
)

val LocalMarketColors = staticCompositionLocalOf { DarkMarketColors }

private val DarkColors = darkColorScheme(
    primary = Color(0xFF00E676),
    onPrimary = Color(0xFF021A0E),
    primaryContainer = Color(0xFF062818),
    onPrimaryContainer = Color(0xFF69F0AE),
    secondary = Color(0xFFFF3B5C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2C0B13),
    background = Color(0xFF050708),
    onBackground = Color(0xFFF4F7F6),
    surface = Color(0xFF0B0F11),
    onSurface = Color(0xFFF4F7F6),
    surfaceVariant = Color(0xFF11171A),
    onSurfaceVariant = Color(0xFF8A9A9F),
    outline = Color(0xFF243136),
    outlineVariant = Color(0xFF172024),
    error = Color(0xFFFF3B5C)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF047857),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF022C22),
    secondary = Color(0xFFDC2626),
    onSecondary = Color.White,
    background = Color(0xFFF3F6F6),
    onBackground = Color(0xFF0B1113),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0B1113),
    surfaceVariant = Color(0xFFE8EEEE),
    onSurfaceVariant = Color(0xFF475559),
    outline = Color(0xFFC5D0D2),
    outlineVariant = Color(0xFFDCE4E5),
    error = Color(0xFFDC2626)
)

private val DesktopShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp)
)

@Composable
fun XauCoreDesktopTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalMarketColors provides if (darkTheme) DarkMarketColors else LightMarketColors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = Typography(),
            shapes = DesktopShapes,
            content = content
        )
    }
}
