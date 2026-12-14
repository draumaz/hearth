package xyz.draumaz.hearth.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import xyz.draumaz.hearth.R

// Fallback without dynamic colour: vivid embers on warm clay, M3 Expressive terracotta + golden tertiary.
private val LightColors = lightColorScheme(
    primary = Color(0xFFB34014), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD6C2), onPrimaryContainer = Color(0xFF421200),
    secondary = Color(0xFF84513D), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD8C8), onSecondaryContainer = Color(0xFF341205),
    tertiary = Color(0xFF7D6314), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE18C), onTertiaryContainer = Color(0xFF281D00),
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
    inversePrimary = Color(0xFFFFB590), surfaceTint = Color(0xFFB34014),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB590), onPrimary = Color(0xFF5E1A00),
    primaryContainer = Color(0xFFE06D3C), onPrimaryContainer = Color(0xFF2A0900),
    secondary = Color(0xFFF0BDA8), onSecondary = Color(0xFF472518),
    secondaryContainer = Color(0xFF6B3E2D), onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFFF0CE6E), onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFFD4AD47), onTertiaryContainer = Color(0xFF261B00),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF19110D), onBackground = Color(0xFFF2E1DA),
    surface = Color(0xFF19110D), onSurface = Color(0xFFF2E1DA),
    surfaceVariant = Color(0xFF53433D), onSurfaceVariant = Color(0xFFD8C2BA),
    surfaceContainerLowest = Color(0xFF130C09), surfaceContainerLow = Color(0xFF221915),
    surfaceContainer = Color(0xFF271D19), surfaceContainerHigh = Color(0xFF322723),
    surfaceContainerHighest = Color(0xFF3D322D), surfaceDim = Color(0xFF19110D),
    surfaceBright = Color(0xFF433732),
    outline = Color(0xFFA08D86), outlineVariant = Color(0xFF53433D),
    inverseSurface = Color(0xFFF2E1DA), inverseOnSurface = Color(0xFF392E2A),
    inversePrimary = Color(0xFFB34014), surfaceTint = Color(0xFFFFB590),
)

val LocalDarkTheme = staticCompositionLocalOf { false }

private data class FlexKey(val opsz: Int, val wdth: Int, val rond: Int, val shift: Int)
private val flexCache = HashMap<FlexKey, FontFamily>()
private val flexWeights = (100..900 step 100).toList()

private fun flexFamily(key: FlexKey): FontFamily = synchronized(flexCache) {
    flexCache.getOrPut(key) {
        FontFamily(
            flexWeights.flatMap { w ->
                listOf(FontStyle.Normal, FontStyle.Italic).map { style ->
                    Font(
                        R.font.google_sans_flex,
                        weight = FontWeight(w),
                        style = style,
                        variationSettings = FontVariation.Settings(
                            FontVariation.Setting("wght", (w + key.shift).coerceIn(1, 1000).toFloat()),
                            FontVariation.Setting("wdth", key.wdth.toFloat()),
                            FontVariation.Setting("ROND", key.rond.toFloat()),
                            FontVariation.Setting("opsz", key.opsz.toFloat()),
                            FontVariation.Setting("slnt", if (style == FontStyle.Italic) -10f else 0f),
                        ),
                    )
                }
            },
        )
    }
}

private fun TextUnit.tighten(by: Float = 0.5f): TextUnit = if (isSpecified) (value - by).sp else this

/**
 * Chunky Google Sans Flex variable family (after expressive-weather's Chunky paradigm):
 * wide, bold, rounded across every weight.
 */
val GoogleSansFlex: FontFamily by lazy {
    flexFamily(FlexKey(opsz = 16, wdth = 125, rond = 100, shift = 100))
}

private fun buildExpressiveTypography(): Typography {
    val t = Typography()
    if (Build.VERSION.SDK_INT < 26) return t
    fun chunky(s: TextStyle, wdth: Int, rond: Int = 100, shift: Int = 100, tighten: Float = 0f): TextStyle {
        val sz = s.fontSize.value
        val opsz = if (sz >= 44f) 120 else sz.toInt().coerceIn(8, 144)
        return s.copy(
            fontFamily = flexFamily(FlexKey(opsz = opsz, wdth = wdth, rond = rond, shift = shift)),
            letterSpacing = if (tighten > 0f) s.letterSpacing.tighten(tighten) else s.letterSpacing,
        )
    }
    fun display(s: TextStyle) = chunky(s, wdth = 118, rond = 100, shift = 120, tighten = 0.5f)
    fun wide(s: TextStyle) = chunky(s, wdth = 125, rond = 100, shift = 100)
    return Typography(
        displayLarge = display(t.displayLarge), displayMedium = display(t.displayMedium), displaySmall = display(t.displaySmall),
        headlineLarge = wide(t.headlineLarge), headlineMedium = wide(t.headlineMedium), headlineSmall = wide(t.headlineSmall),
        titleLarge = wide(t.titleLarge), titleMedium = wide(t.titleMedium), titleSmall = wide(t.titleSmall),
        bodyLarge = wide(t.bodyLarge), bodyMedium = wide(t.bodyMedium), bodySmall = wide(t.bodySmall),
        labelLarge = wide(t.labelLarge), labelMedium = wide(t.labelMedium), labelSmall = wide(t.labelSmall),
        displayLargeEmphasized = display(t.displayLargeEmphasized), displayMediumEmphasized = display(t.displayMediumEmphasized),
        displaySmallEmphasized = display(t.displaySmallEmphasized), headlineLargeEmphasized = wide(t.headlineLargeEmphasized),
        headlineMediumEmphasized = wide(t.headlineMediumEmphasized), headlineSmallEmphasized = wide(t.headlineSmallEmphasized),
        titleLargeEmphasized = wide(t.titleLargeEmphasized), titleMediumEmphasized = wide(t.titleMediumEmphasized),
        titleSmallEmphasized = wide(t.titleSmallEmphasized), bodyLargeEmphasized = wide(t.bodyLargeEmphasized),
        bodyMediumEmphasized = wide(t.bodyMediumEmphasized), bodySmallEmphasized = wide(t.bodySmallEmphasized),
        labelLargeEmphasized = wide(t.labelLargeEmphasized), labelMediumEmphasized = wide(t.labelMediumEmphasized),
        labelSmallEmphasized = wide(t.labelSmallEmphasized),
    )
}

private val ExpressiveShapesScale = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * Dark orange/amber containers read as brown. Swap warm dark containers for their bright
 * fixed-dim tone so warm palettes stay punchy and vibrant.
 */
private fun ColorScheme.unbrown(): ColorScheme {
    val hsv = FloatArray(3)
    fun brownish(c: Color): Boolean {
        android.graphics.Color.colorToHSV(c.toArgb(), hsv)
        return hsv[0] in 20f..66f && hsv[1] > 0.18f && hsv[2] < 0.55f
    }
    var s = this
    if (brownish(primaryContainer)) s = s.copy(primaryContainer = primaryFixedDim, onPrimaryContainer = onPrimaryFixed)
    if (brownish(secondaryContainer)) s = s.copy(secondaryContainer = secondaryFixedDim, onSecondaryContainer = onSecondaryFixed)
    if (brownish(tertiaryContainer)) s = s.copy(tertiaryContainer = tertiaryFixedDim, onTertiaryContainer = onTertiaryFixed)
    return s
}

private val SchemeSpec: AnimationSpec<Color> = tween(500, easing = FastOutSlowInEasing)

@Composable
private fun Color.animatedRole(): Color = animateColorAsState(this, SchemeSpec, label = "role").value

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme = ColorScheme(
    primary = target.primary.animatedRole(),
    onPrimary = target.onPrimary.animatedRole(),
    primaryContainer = target.primaryContainer.animatedRole(),
    onPrimaryContainer = target.onPrimaryContainer.animatedRole(),
    inversePrimary = target.inversePrimary.animatedRole(),
    secondary = target.secondary.animatedRole(),
    onSecondary = target.onSecondary.animatedRole(),
    secondaryContainer = target.secondaryContainer.animatedRole(),
    onSecondaryContainer = target.onSecondaryContainer.animatedRole(),
    tertiary = target.tertiary.animatedRole(),
    onTertiary = target.onTertiary.animatedRole(),
    tertiaryContainer = target.tertiaryContainer.animatedRole(),
    onTertiaryContainer = target.onTertiaryContainer.animatedRole(),
    background = target.background.animatedRole(),
    onBackground = target.onBackground.animatedRole(),
    surface = target.surface.animatedRole(),
    onSurface = target.onSurface.animatedRole(),
    surfaceVariant = target.surfaceVariant.animatedRole(),
    onSurfaceVariant = target.onSurfaceVariant.animatedRole(),
    surfaceTint = target.surfaceTint.animatedRole(),
    inverseSurface = target.inverseSurface.animatedRole(),
    inverseOnSurface = target.inverseOnSurface.animatedRole(),
    error = target.error.animatedRole(),
    onError = target.onError.animatedRole(),
    errorContainer = target.errorContainer.animatedRole(),
    onErrorContainer = target.onErrorContainer.animatedRole(),
    outline = target.outline.animatedRole(),
    outlineVariant = target.outlineVariant.animatedRole(),
    scrim = target.scrim.animatedRole(),
    surfaceBright = target.surfaceBright.animatedRole(),
    surfaceDim = target.surfaceDim.animatedRole(),
    surfaceContainer = target.surfaceContainer.animatedRole(),
    surfaceContainerHigh = target.surfaceContainerHigh.animatedRole(),
    surfaceContainerHighest = target.surfaceContainerHighest.animatedRole(),
    surfaceContainerLow = target.surfaceContainerLow.animatedRole(),
    surfaceContainerLowest = target.surfaceContainerLowest.animatedRole(),
    primaryFixed = target.primaryFixed.animatedRole(),
    primaryFixedDim = target.primaryFixedDim.animatedRole(),
    onPrimaryFixed = target.onPrimaryFixed.animatedRole(),
    onPrimaryFixedVariant = target.onPrimaryFixedVariant.animatedRole(),
    secondaryFixed = target.secondaryFixed.animatedRole(),
    secondaryFixedDim = target.secondaryFixedDim.animatedRole(),
    onSecondaryFixed = target.onSecondaryFixed.animatedRole(),
    onSecondaryFixedVariant = target.onSecondaryFixedVariant.animatedRole(),
    tertiaryFixed = target.tertiaryFixed.animatedRole(),
    tertiaryFixedDim = target.tertiaryFixedDim.animatedRole(),
    onTertiaryFixed = target.onTertiaryFixed.animatedRole(),
    onTertiaryFixedVariant = target.onTertiaryFixedVariant.animatedRole(),
)

@Composable
fun HearthTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val target = remember(darkTheme, dynamicColor) {
        val base = when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            darkTheme -> DarkColors
            else -> LightColors
        }
        if (darkTheme) base.unbrown() else base
    }
    val scheme = animateColorScheme(target)
    val typography = remember { buildExpressiveTypography() }
    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = ExpressiveShapesScale,
            typography = typography,
            content = content,
        )
    }
}

object HearthTheme {
    val dark: Boolean @Composable get() = LocalDarkTheme.current
    val colors @Composable get() = MaterialTheme.colorScheme
}
