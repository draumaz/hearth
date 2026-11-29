package xyz.draumaz.hearth.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import xyz.draumaz.hearth.R

// Fallback without dynamic colour: embers on warm clay, from a terracotta seed.
private val LightColors = lightColorScheme(
    primary = Color(0xFF9A4521), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBCB), onPrimaryContainer = Color(0xFF7B2E0B),
    secondary = Color(0xFF77574A), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBCF), onSecondaryContainer = Color(0xFF5D4034),
    tertiary = Color(0xFF6A5E2F), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3E2A7), onTertiaryContainer = Color(0xFF51461A),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFFFF8F4), onBackground = Color(0xFF231A16),
    surface = Color(0xFFFFF8F4), onSurface = Color(0xFF231A16),
    surfaceVariant = Color(0xFFF5DED5), onSurfaceVariant = Color(0xFF53433D),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFF1EB),
    surfaceContainer = Color(0xFFFCEAE3), surfaceContainerHigh = Color(0xFFF6E4DD),
    surfaceContainerHighest = Color(0xFFF0DFD8), surfaceDim = Color(0xFFE8D6CF),
    surfaceBright = Color(0xFFFFF8F4),
    outline = Color(0xFF85736C), outlineVariant = Color(0xFFD8C2BA),
    inverseSurface = Color(0xFF392E2A), inverseOnSurface = Color(0xFFFFEDE6),
    inversePrimary = Color(0xFFFFB693), surfaceTint = Color(0xFF9A4521),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB693), onPrimary = Color(0xFF5B1A00),
    primaryContainer = Color(0xFF7B2E0B), onPrimaryContainer = Color(0xFFFFDBCB),
    secondary = Color(0xFFE7BEAE), onSecondary = Color(0xFF442A1F),
    secondaryContainer = Color(0xFF5D4034), onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFFD6C68D), onTertiary = Color(0xFF393005),
    tertiaryContainer = Color(0xFF51461A), onTertiaryContainer = Color(0xFFF3E2A7),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF1A120E), onBackground = Color(0xFFF0DFD8),
    surface = Color(0xFF1A120E), onSurface = Color(0xFFF0DFD8),
    surfaceVariant = Color(0xFF53433D), onSurfaceVariant = Color(0xFFD8C2BA),
    surfaceContainerLowest = Color(0xFF140D0A), surfaceContainerLow = Color(0xFF231A16),
    surfaceContainer = Color(0xFF271E1A), surfaceContainerHigh = Color(0xFF322824),
    surfaceContainerHighest = Color(0xFF3D332E), surfaceDim = Color(0xFF1A120E),
    surfaceBright = Color(0xFF423733),
    outline = Color(0xFFA08D86), outlineVariant = Color(0xFF53433D),
    inverseSurface = Color(0xFFF0DFD8), inverseOnSurface = Color(0xFF392E2A),
    inversePrimary = Color(0xFF9A4521), surfaceTint = Color(0xFFFFB693),
)

val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * Google Sans Flex as one variable font (from Lexeme): every weight, so the emphasized
 * styles get real heavier cuts rather than synthetic bold.
 */
val GoogleSansFlex = FontFamily(
    (100..900 step 100).map { w ->
        Font(R.font.google_sans_flex, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

private fun Typography.withFamily(family: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = family)
    return Typography(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
        displayLargeEmphasized = displayLargeEmphasized.f(), displayMediumEmphasized = displayMediumEmphasized.f(),
        displaySmallEmphasized = displaySmallEmphasized.f(), headlineLargeEmphasized = headlineLargeEmphasized.f(),
        headlineMediumEmphasized = headlineMediumEmphasized.f(), headlineSmallEmphasized = headlineSmallEmphasized.f(),
        titleLargeEmphasized = titleLargeEmphasized.f(), titleMediumEmphasized = titleMediumEmphasized.f(),
        titleSmallEmphasized = titleSmallEmphasized.f(), bodyLargeEmphasized = bodyLargeEmphasized.f(),
        bodyMediumEmphasized = bodyMediumEmphasized.f(), bodySmallEmphasized = bodySmallEmphasized.f(),
        labelLargeEmphasized = labelLargeEmphasized.f(), labelMediumEmphasized = labelMediumEmphasized.f(),
        labelSmallEmphasized = labelSmallEmphasized.f(),
    )
}

private val AppTypography = Typography().withFamily(GoogleSansFlex)

@Composable
fun HearthTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            typography = AppTypography,
            content = content,
        )
    }
}

object HearthTheme {
    val dark: Boolean @Composable get() = LocalDarkTheme.current
    val colors @Composable get() = MaterialTheme.colorScheme
}
