package com.sintonia.iptv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Apple TV+ inspired ultra-minimalist OLED color system:
 * pure #000000 canvas, translucent glass surfaces, crisp white focus ring,
 * and restrained ice-blue accents that keep artwork and video front and center.
 */
object SintoniaColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF0A0A0C)
    val SurfaceElevated = Color(0xFF141418)
    val SurfaceHighlight = Color(0xFF222228)
    val SurfaceGlass = Color(0xD90C0C0F)
    val Primary = Color(0xFF0A84FF)
    val PrimarySoft = Color(0x2E0A84FF)
    val Secondary = Color(0xFF64D2FF)
    val SecondarySoft = Color(0x2964D2FF)
    val FocusRing = Color(0xFFFFFFFF)
    val LiveRed = Color(0xFFFF453A)
    val Success = Color(0xFF30D158)
    val Warning = Color(0xFFFFD60A)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF98989F)
    val TextMuted = Color(0xFF636366)
    val Border = Color(0x1FFFFFFF)
}

private val DarkColorScheme = darkColorScheme(
    primary = SintoniaColors.Primary,
    onPrimary = Color.White,
    primaryContainer = SintoniaColors.PrimarySoft,
    onPrimaryContainer = SintoniaColors.TextPrimary,
    secondary = SintoniaColors.Secondary,
    onSecondary = Color(0xFF00141E),
    secondaryContainer = SintoniaColors.SecondarySoft,
    onSecondaryContainer = SintoniaColors.TextPrimary,
    background = SintoniaColors.Background,
    onBackground = SintoniaColors.TextPrimary,
    surface = SintoniaColors.Surface,
    onSurface = SintoniaColors.TextPrimary,
    surfaceVariant = SintoniaColors.SurfaceElevated,
    onSurfaceVariant = SintoniaColors.TextSecondary,
    outline = SintoniaColors.Border,
    error = SintoniaColors.LiveRed,
    onError = Color.White
)

private val SintoniaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

val LocalIsTv = staticCompositionLocalOf { false }
val LocalLowPerfDevice = staticCompositionLocalOf { false }

@Composable
fun SintoniaTheme(
    isTv: Boolean = false,
    isLowPerf: Boolean = false,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalIsTv provides isTv,
        LocalLowPerfDevice provides isLowPerf
    ) {
        MaterialTheme(
            colorScheme = DarkColorScheme,
            typography = SintoniaTypography,
            content = content
        )
    }
}
