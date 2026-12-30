package app.rynpace.github.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Semantic telemetry ink tokens guaranteed to meet WCAG AA (>= 4.5:1) against surface and
 * surfaceVariant in both Light and Dark themes (#254).
 */
@Immutable
data class RynpaceExtendedColors(
    val isDark: Boolean,
    val proteinInk: Color,
    val onProteinFill: Color,
    val carbsInk: Color,
    val fatInk: Color,
    val hydrationInk: Color,
    val sleepInk: Color,
    val accentInk: Color
) {
    /**
     * Maps any legacy raw neon accent constant to its theme-appropriate WCAG AA ink counterpart.
     */
    fun accessibleInkFor(accent: Color): Color = when (accent) {
        ProteinEmerald -> proteinInk
        CarbsAmber -> carbsInk
        FatRose -> fatInk
        HydrationSky, PlasmaIce -> hydrationInk
        SleepViolet -> sleepInk
        PlasmaMagenta, PlasmaMagentaBright -> accentInk
        else -> accent
    }
}

val LightRynpaceExtendedColors = RynpaceExtendedColors(
    isDark = false,
    proteinInk = ProteinEmeraldLightInk,
    onProteinFill = Color.White,
    carbsInk = CarbsAmberLightInk,
    fatInk = FatRoseLightInk,
    hydrationInk = HydrationSkyLightInk,
    sleepInk = SleepVioletLightInk,
    accentInk = PlasmaMagentaLightInk
)

val DarkRynpaceExtendedColors = RynpaceExtendedColors(
    isDark = true,
    proteinInk = ProteinEmerald,
    onProteinFill = OnProteinEmeraldDark,
    carbsInk = CarbsAmber,
    fatInk = FatRoseDarkInk,
    hydrationInk = HydrationSky,
    sleepInk = SleepVioletDarkInk,
    accentInk = PlasmaMagentaDarkInk
)

val LocalRynpaceColors = staticCompositionLocalOf { DarkRynpaceExtendedColors }

/**
 * True when system animations are disabled (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) (#264).
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

object RynpaceTheme {
    val colors: RynpaceExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalRynpaceColors.current

    val reducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReducedMotion.current
}

private val RynpaceLightColors = lightColorScheme(
    primary = PlasmaCrimsonLight,
    onPrimary = Color.White,
    primaryContainer = PlasmaCrimsonContainer,
    onPrimaryContainer = OnPlasmaCrimsonContainer,
    secondary = SlateSecondaryInk,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E9F0),
    onSecondaryContainer = MidnightInk,
    tertiary = ProteinEmeraldLightInk,
    onTertiary = Color.White,
    tertiaryContainer = ProteinEmeraldContainer,
    onTertiaryContainer = Color(0xFF004D36),
    background = AlabasterCanvas,
    onBackground = MidnightInk,
    surface = PureWhiteSurface,
    onSurface = MidnightInk,
    surfaceVariant = MistSurfaceVariant,
    onSurfaceVariant = SlateSecondaryInk,
    surfaceContainerLowest = PureWhiteSurface,
    surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = Color(0xFFECEEF3),
    surfaceContainerHigh = MistSurfaceVariant,
    surfaceContainerHighest = Color(0xFFDFE3EC),
    outline = Color(0xFF687285),
    outlineVariant = SlateBorder,
    error = Color(0xFFB00034),
    onError = Color.White,
    errorContainer = FatRoseContainer,
    onErrorContainer = Color(0xFF8F001D)
)

private val RynpaceDarkColors = darkColorScheme(
    primary = PlasmaMagenta,
    onPrimary = Color(0xFF1C0711),
    primaryContainer = PlasmaDarkContainer,
    onPrimaryContainer = PlasmaMagentaBright,
    secondary = Color(0xFFC5C8D4),
    onSecondary = Color(0xFF151821),
    secondaryContainer = Color(0xFF232734),
    onSecondaryContainer = DarkInk,
    tertiary = ProteinEmerald,
    onTertiary = OnProteinEmeraldDark,
    tertiaryContainer = Color(0xFF053326),
    onTertiaryContainer = Color(0xFFB8FFE8),
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkSecondaryInk,
    surfaceContainerLowest = Color(0xFF050608),
    surfaceContainerLow = Color(0xFF0C0E13),
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF232734),
    outline = Color(0xFF9295A5),
    outlineVariant = DarkBorder,
    error = Color(0xFFFFADB9),
    onError = Color(0xFF510019),
    errorContainer = Color(0xFF470816),
    onErrorContainer = Color(0xFFFFD9E0)
)

val CoreMetricShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun CoreMetricTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> RynpaceDarkColors
        else -> RynpaceLightColors
    }
    val extendedColors = if (darkTheme) DarkRynpaceExtendedColors else LightRynpaceExtendedColors
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    CompositionLocalProvider(
        LocalRynpaceColors provides extendedColors,
        LocalReducedMotion provides reducedMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CoreMetricTypography,
            shapes = CoreMetricShapes,
            content = content
        )
    }
}
