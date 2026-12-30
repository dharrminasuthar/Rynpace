package app.rynpace.github.sharedui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class RynpaceSemanticColors(
    val canvas: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val plasma: Color,
    val plasmaDeep: Color,
    val proteinInk: Color,
    val carbsInk: Color,
    val hydrationInk: Color,
    val fatInk: Color,
)

private val DarkSemanticColors = RynpaceSemanticColors(
    canvas = Color(0xFF090A0E),
    surface = Color(0xFF11131A),
    surfaceElevated = Color(0xFF171A24),
    border = Color(0xFF232838),
    inkPrimary = Color(0xFFF4F6FA),
    inkSecondary = Color(0xFF9AA3B8),
    plasma = Color(0xFFFF2A81),
    plasmaDeep = Color(0xFFD80860),
    proteinInk = Color(0xFF34D399),
    carbsInk = Color(0xFFFBBF24),
    hydrationInk = Color(0xFF38BDF8),
    fatInk = Color(0xFFFB7185),
)

private val LightSemanticColors = RynpaceSemanticColors(
    canvas = Color(0xFFF4F5F8),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFECEEF4),
    border = Color(0xFFD8DDE8),
    inkPrimary = Color(0xFF0F131E),
    inkSecondary = Color(0xFF4A5368),
    plasma = Color(0xFFD80860),
    plasmaDeep = Color(0xFFB5054F),
    proteinInk = Color(0xFF047857),
    carbsInk = Color(0xFFB45309),
    hydrationInk = Color(0xFF0369A1),
    fatInk = Color(0xFFBE123C),
)

val LocalRynpaceColors = staticCompositionLocalOf { DarkSemanticColors }

@Composable
fun RynpaceSharedTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = semantic.plasma,
            onPrimary = Color.White,
            secondary = semantic.proteinInk,
            background = semantic.canvas,
            onBackground = semantic.inkPrimary,
            surface = semantic.surface,
            onSurface = semantic.inkPrimary,
            surfaceVariant = semantic.surfaceElevated,
            onSurfaceVariant = semantic.inkSecondary,
            outline = semantic.border,
        )
    } else {
        lightColorScheme(
            primary = semantic.plasma,
            onPrimary = Color.White,
            secondary = semantic.proteinInk,
            background = semantic.canvas,
            onBackground = semantic.inkPrimary,
            surface = semantic.surface,
            onSurface = semantic.inkPrimary,
            surfaceVariant = semantic.surfaceElevated,
            onSurfaceVariant = semantic.inkSecondary,
            outline = semantic.border,
        )
    }

    CompositionLocalProvider(LocalRynpaceColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
