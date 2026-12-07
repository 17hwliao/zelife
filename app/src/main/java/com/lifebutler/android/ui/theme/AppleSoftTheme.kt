package com.lifebutler.android.ui.theme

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
import androidx.compose.ui.unit.sp
import com.lifebutler.android.data.model.ThemePreference

@Immutable
data class AppleSoftColors(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val cardSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val hairline: Color,
    val sage: Color,
    val sageSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val blue: Color,
    val blueSoft: Color,
    val indigo: Color,
    val indigoSoft: Color,
    val rose: Color,
    val roseSoft: Color,
    val slate: Color,
    val slateSoft: Color
)

val LightAppleColors = AppleSoftColors(
    isDark = false,
    background = Color(0xFFF5F5F7),
    card = Color(0xFFFFFFFF),
    cardSoft = Color(0xFFEFEFF2),
    textPrimary = Color(0xFF1D1D1F),
    textSecondary = Color(0xFF6E6E73),
    hairline = Color(0x101D1D1F),
    sage = Color(0xFF2E8B67),
    sageSoft = Color(0xFFE7F4EE),
    amber = Color(0xFFD4802A),
    amberSoft = Color(0xFFFCF2E6),
    blue = Color(0xFF007AFF),
    blueSoft = Color(0xFFE8F2FF),
    indigo = Color(0xFF5856D6),
    indigoSoft = Color(0xFFEFEEFC),
    rose = Color(0xFFD4524E),
    roseSoft = Color(0xFFFBECEB),
    slate = Color(0xFF4B6478),
    slateSoft = Color(0xFFEAEFF4)
)

val DarkAppleColors = AppleSoftColors(
    isDark = true,
    background = Color(0xFF0C0C0E),
    card = Color(0xFF1C1C1E),
    cardSoft = Color(0xFF2A2A2E),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFF98989F),
    hairline = Color(0x18FFFFFF),
    sage = Color(0xFF5BC299),
    sageSoft = Color(0x265BC299),
    amber = Color(0xFFF0A65B),
    amberSoft = Color(0x26F0A65B),
    blue = Color(0xFF4DA3FF),
    blueSoft = Color(0x264DA3FF),
    indigo = Color(0xFF8C8AF5),
    indigoSoft = Color(0x268C8AF5),
    rose = Color(0xFFEC7A76),
    roseSoft = Color(0x26EC7A76),
    slate = Color(0xFF8EB0C9),
    slateSoft = Color(0x268EB0C9)
)

val LocalAppleColors = staticCompositionLocalOf { LightAppleColors }

private val AppleTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun LifeButlerTheme(
    preference: ThemePreference = ThemePreference.LIGHT,
    content: @Composable () -> Unit
) {
    val useDark = when (preference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val appleColors = if (useDark) DarkAppleColors else LightAppleColors
    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = appleColors.sage,
            onPrimary = Color(0xFF0A1D15),
            secondary = appleColors.indigo,
            background = appleColors.background,
            surface = appleColors.card,
            surfaceVariant = appleColors.cardSoft,
            onBackground = appleColors.textPrimary,
            onSurface = appleColors.textPrimary,
            onSurfaceVariant = appleColors.textSecondary,
            outline = appleColors.hairline
        )
    } else {
        lightColorScheme(
            primary = appleColors.sage,
            onPrimary = Color.White,
            secondary = appleColors.indigo,
            background = appleColors.background,
            surface = appleColors.card,
            surfaceVariant = appleColors.cardSoft,
            onBackground = appleColors.textPrimary,
            onSurface = appleColors.textPrimary,
            onSurfaceVariant = appleColors.textSecondary,
            outline = appleColors.hairline
        )
    }

    CompositionLocalProvider(LocalAppleColors provides appleColors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = AppleTypography,
            content = content
        )
    }
}

object AppleTheme {
    val colors: AppleSoftColors
        @Composable get() = LocalAppleColors.current
}
