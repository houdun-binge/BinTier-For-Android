package dev.bintier.android

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Google 风格的双色主题：浅灰底/白色卡片/蓝色主色，深色对应深灰底/深灰卡片。
 *
 * 页面里直接引用 TextPrimary、Accent 这些名字；它们是经 CompositionLocal 解析的
 * 组合函数属性，随 BinTierTheme 的暗色开关自动取对应色板。
 */
@Immutable
data class AppColors(
    val bg: Color,
    val surface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val okGreen: Color,
    val okSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warn: Color,
    val muted: Color,
    val track: Color,
    val tintBlue: Pair<Color, Color>,
    val tintGreen: Pair<Color, Color>,
    val tintPurple: Pair<Color, Color>,
    val tintOrange: Pair<Color, Color>,
)

private val LightColors = AppColors(
    bg = Color(0xFFF7F8FA),
    surface = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF1F1F1F),
    textSecondary = Color(0xFF5F6368),
    divider = Color(0xFFE8EAED),
    accent = Color(0xFF1A73E8),
    onAccent = Color.White,
    accentSoft = Color(0xFFD3E3FD),
    onAccentSoft = Color(0xFF0B57D0),
    okGreen = Color(0xFF1E8E3E),
    okSoft = Color(0xFFDDF3E4),
    danger = Color(0xFFB3261E),
    dangerSoft = Color(0xFFFCE8E6),
    warn = Color(0xFFB26A2A),
    muted = Color(0xFFB0B6BE),
    track = Color(0xFFF1F3F4),
    tintBlue = Color(0xFFD7E6FF) to Color(0xFF1A73E8),
    tintGreen = Color(0xFFDDF3E4) to Color(0xFF1E8E3E),
    tintPurple = Color(0xFFEADDFF) to Color(0xFF6750A4),
    tintOrange = Color(0xFFFDE3D1) to Color(0xFFB26A2A),
)

private val DarkColors = AppColors(
    bg = Color(0xFF121316),
    surface = Color(0xFF1E1F24),
    textPrimary = Color(0xFFE8EAED),
    textSecondary = Color(0xFF9AA0A6),
    divider = Color(0xFF3C4043),
    accent = Color(0xFF8AB4F8),
    onAccent = Color(0xFF062E6F),
    accentSoft = Color(0xFF1E3050),
    onAccentSoft = Color(0xFFA8C7FA),
    okGreen = Color(0xFF81C995),
    okSoft = Color(0xFF23372A),
    danger = Color(0xFFF28B82),
    dangerSoft = Color(0xFF3B2324),
    warn = Color(0xFFF5B26B),
    muted = Color(0xFF9AA0A6),
    track = Color(0xFF2A2B30),
    tintBlue = Color(0xFF1E3050) to Color(0xFFA8C7FA),
    tintGreen = Color(0xFF23372A) to Color(0xFF81C995),
    tintPurple = Color(0xFF332D41) to Color(0xFFD0BCFF),
    tintOrange = Color(0xFF3E2F22) to Color(0xFFF5B26B),
)

val LocalAppColors = staticCompositionLocalOf { LightColors }

val Bg: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.bg

val Surface: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.surface

val TextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.textPrimary

val TextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.textSecondary

val Divider: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.divider

val Accent: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.accent

val OnAccent: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.onAccent

val AccentSoft: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.accentSoft

val OnAccentSoft: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.onAccentSoft

val OkGreen: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.okGreen

val OkSoft: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.okSoft

val Danger: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.danger

val DangerSoft: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.dangerSoft

val Warn: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.warn

val Muted: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.muted

val Track: Color
    @Composable @ReadOnlyComposable get() = LocalAppColors.current.track

/** 图标圆底色：用低饱和的色块托住单色图标。 */
object Tints {
    val blue: Pair<Color, Color>
        @Composable @ReadOnlyComposable get() = LocalAppColors.current.tintBlue

    val green: Pair<Color, Color>
        @Composable @ReadOnlyComposable get() = LocalAppColors.current.tintGreen

    val purple: Pair<Color, Color>
        @Composable @ReadOnlyComposable get() = LocalAppColors.current.tintPurple

    val orange: Pair<Color, Color>
        @Composable @ReadOnlyComposable get() = LocalAppColors.current.tintOrange

    @Composable
    @ReadOnlyComposable
    fun of(name: String): Pair<Color, Color> {
        val palettes = listOf(blue, green, purple, orange)
        return palettes[(name.hashCode() and Int.MAX_VALUE) % palettes.size]
    }
}

private val LightScheme = lightColorScheme(
    primary = LightColors.accent,
    onPrimary = LightColors.onAccent,
    primaryContainer = LightColors.accentSoft,
    onPrimaryContainer = LightColors.onAccentSoft,
    secondary = LightColors.textSecondary,
    onSecondary = Color.White,
    background = LightColors.bg,
    onBackground = LightColors.textPrimary,
    surface = LightColors.surface,
    onSurface = LightColors.textPrimary,
    surfaceVariant = LightColors.track,
    onSurfaceVariant = LightColors.textSecondary,
    outline = LightColors.divider,
    error = LightColors.danger,
)

private val DarkScheme = darkColorScheme(
    primary = DarkColors.accent,
    onPrimary = DarkColors.onAccent,
    primaryContainer = DarkColors.accentSoft,
    onPrimaryContainer = DarkColors.onAccentSoft,
    secondary = DarkColors.textSecondary,
    onSecondary = DarkColors.bg,
    background = DarkColors.bg,
    onBackground = DarkColors.textPrimary,
    surface = DarkColors.surface,
    onSurface = DarkColors.textPrimary,
    surfaceVariant = DarkColors.track,
    onSurfaceVariant = DarkColors.textSecondary,
    outline = DarkColors.divider,
    error = DarkColors.danger,
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun BinTierTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalAppColors provides if (darkTheme) DarkColors else LightColors,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            shapes = AppShapes,
            typography = AppTypography,
            content = content,
        )
    }
}