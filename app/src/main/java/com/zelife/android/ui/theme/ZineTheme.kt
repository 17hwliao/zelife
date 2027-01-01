package com.zelife.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zelife.android.data.model.ThemePreference

/**
 * Folded Directional Manga Zine palette tuned for a mobile daily-capture utility:
 * - Light: high-contrast crisp paper ground with deep teal primary & ink border.
 * - Dark: studio charcoal surface with off-white ink strokes & bright teal accent.
 * Strictly avoids dark-red neon glow and blurry soft drop shadows.
 */
@Immutable
data class ZineColors(
    val isDark: Boolean,
    val ground: Color,
    val surface: Color,
    val raised: Color,
    val active: Color,
    val inkBorder: Color,
    val rule: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val primary: Color,
    val onPrimary: Color,
    val primarySoft: Color,
    val accent: Color,
    val accentSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val indigo: Color,
    val indigoSoft: Color,
    val rose: Color,
    val roseSoft: Color,
    val positive: Color,
    val positiveSoft: Color,
    val halftoneDot: Color,
    val backdropShardA: Color,
    val backdropShardB: Color
)

val LightZineColors = ZineColors(
    isDark = false,
    ground = Color(0xFFF1F4F8),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFF8FAFC),
    active = Color(0xFFE0F2FE),
    inkBorder = Color(0xFF161B26),
    rule = Color(0xFFCBD5E1),
    textPrimary = Color(0xFF111827),
    textSecondary = Color(0xFF4B5563),
    primary = Color(0xFF0F766E),
    onPrimary = Color(0xFFFFFFFF),
    primarySoft = Color(0xFFCCFBF1),
    accent = Color(0xFF1D4ED8),
    accentSoft = Color(0xFFDBEAFE),
    amber = Color(0xFFD97706),
    amberSoft = Color(0xFFFEF3C7),
    indigo = Color(0xFF4F46E5),
    indigoSoft = Color(0xFFE0E7FF),
    rose = Color(0xFFDC2626),
    roseSoft = Color(0xFFFEE2E2),
    positive = Color(0xFF15803D),
    positiveSoft = Color(0xFFDCFCE7),
    halftoneDot = Color(0x14161B26),
    backdropShardA = Color(0x140F766E),
    backdropShardB = Color(0x121D4ED8)
)

val DarkZineColors = ZineColors(
    isDark = true,
    ground = Color(0xFF171A21),
    surface = Color(0xFF212630),
    raised = Color(0xFF2A303D),
    active = Color(0xFF1E3A5F),
    inkBorder = Color(0xFFD6DCE8),
    rule = Color(0xFF394254),
    textPrimary = Color(0xFFF3F6FA),
    textSecondary = Color(0xFFA3B0C2),
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF082F2C),
    primarySoft = Color(0xFF134E4A),
    accent = Color(0xFF60A5FA),
    accentSoft = Color(0xFF1E3A5F),
    amber = Color(0xFFFBBF24),
    amberSoft = Color(0xFF451A03),
    indigo = Color(0xFFA78BFA),
    indigoSoft = Color(0xFF2E1065),
    rose = Color(0xFFF87171),
    roseSoft = Color(0xFF450A0A),
    positive = Color(0xFF4ADE80),
    positiveSoft = Color(0xFF14532D),
    halftoneDot = Color(0x16D6DCE8),
    backdropShardA = Color(0x162DD4BF),
    backdropShardB = Color(0x1460A5FA)
)

val LocalZineColors = staticCompositionLocalOf { LightZineColors }

object ZineMetrics {
    val BorderWidth = 2.dp
    val ThinBorderWidth = 1.5.dp
    val ShadowOffset = 4.dp
    val SmallShadowOffset = 3.dp
}

private val ZineTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium
    )
)

fun TextStyle.tnum(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
fun ZineTheme(
    preference: ThemePreference = ThemePreference.LIGHT,
    content: @Composable () -> Unit
) {
    val useDark = when (preference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val zine = if (useDark) DarkZineColors else LightZineColors
    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = zine.primary,
            onPrimary = zine.onPrimary,
            secondary = zine.accent,
            onSecondary = zine.onPrimary,
            background = zine.ground,
            surface = zine.surface,
            surfaceVariant = zine.raised,
            onBackground = zine.textPrimary,
            onSurface = zine.textPrimary,
            onSurfaceVariant = zine.textSecondary,
            outline = zine.inkBorder,
            error = zine.rose
        )
    } else {
        lightColorScheme(
            primary = zine.primary,
            onPrimary = zine.onPrimary,
            secondary = zine.accent,
            onSecondary = Color.White,
            background = zine.ground,
            surface = zine.surface,
            surfaceVariant = zine.raised,
            onBackground = zine.textPrimary,
            onSurface = zine.textPrimary,
            onSurfaceVariant = zine.textSecondary,
            outline = zine.inkBorder,
            error = zine.rose
        )
    }

    CompositionLocalProvider(LocalZineColors provides zine) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = ZineTypography,
            content = content
        )
    }
}

object ZineTheme {
    val colors: ZineColors
        @Composable get() = LocalZineColors.current
}
