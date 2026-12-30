package app.rynpace.github

import android.content.ComponentCallbacks2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.ui.components.BoundedBitmapDecoder
import app.rynpace.github.ui.components.WeeklyCalendarStrip
import app.rynpace.github.ui.progress.ChartCoordinateModel
import app.rynpace.github.ui.progress.ChartGeometryMode
import app.rynpace.github.ui.progress.niceChartBounds
import app.rynpace.github.ui.progress.niceChartCeiling
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.theme.DarkRynpaceExtendedColors
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.LightRynpaceExtendedColors
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.SleepViolet
import app.rynpace.github.ui.workout.ExerciseMotionPattern
import app.rynpace.github.ui.workout.Mini3DPreviewCache
import app.rynpace.github.ui.workout.MuscleZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * regression tests covering:
 * - #254 WCAG AA semantic ink contrast across Light and Dark surfaces
 * - #261 Stats nice-rounded Y-axis tick scaling (no fractional ticks like 5922.5)
 * - #264 3D preview cache memory trim & Light/Dark key deduplication
 * - #265 WeeklyCalendarStrip 360dp / 200% font scale layout & accurate activity semantics
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiLayoutAndPerfRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun contrast(fg: Color, bg: Color): Double =
        ColorUtils.calculateContrast(fg.toArgb(), bg.toArgb())

    @Test
    fun lightModeSemanticInksMeetWcagAaAgainstAllLightSurfaces() {
        val lightSurfaces = listOf(
            "PureWhite" to Color(0xFFFFFFFF),
            "LightCanvas" to Color(0xFFF4F5F8),
            "LightSurfaceVariant" to Color(0xFFECEEF3)
        )
        val tokens = listOf(
            "proteinInk" to LightRynpaceExtendedColors.proteinInk,
            "carbsInk" to LightRynpaceExtendedColors.carbsInk,
            "fatInk" to LightRynpaceExtendedColors.fatInk,
            "hydrationInk" to LightRynpaceExtendedColors.hydrationInk,
            "sleepInk" to LightRynpaceExtendedColors.sleepInk,
            "accentInk" to LightRynpaceExtendedColors.accentInk
        )

        for ((surfaceName, bg) in lightSurfaces) {
            for ((tokenName, fg) in tokens) {
                val ratio = contrast(fg, bg)
                assertTrue(
                    "Light $tokenName on $surfaceName must meet WCAG AA >= 4.5:1 (was ${"%.2f".format(ratio)}:1)",
                    ratio >= 4.5
                )
            }
        }

        val onFillRatio = contrast(
            LightRynpaceExtendedColors.onProteinFill,
            LightRynpaceExtendedColors.proteinInk
        )
        assertTrue(
            "Light onProteinFill on proteinInk must meet WCAG AA >= 4.5:1 (was ${"%.2f".format(onFillRatio)}:1)",
            onFillRatio >= 4.5
        )
    }

    @Test
    fun darkModeSemanticInksMeetWcagAaAgainstAllDarkSurfaces() {
        val darkSurfaces = listOf(
            "ObsidianBg" to Color(0xFF090A0E),
            "DarkSurface" to Color(0xFF17181F),
            "DarkCardElevated" to Color(0xFF23252E)
        )
        val tokens = listOf(
            "proteinInk" to DarkRynpaceExtendedColors.proteinInk,
            "carbsInk" to DarkRynpaceExtendedColors.carbsInk,
            "fatInk" to DarkRynpaceExtendedColors.fatInk,
            "hydrationInk" to DarkRynpaceExtendedColors.hydrationInk,
            "sleepInk" to DarkRynpaceExtendedColors.sleepInk,
            "accentInk" to DarkRynpaceExtendedColors.accentInk
        )

        for ((surfaceName, bg) in darkSurfaces) {
            for ((tokenName, fg) in tokens) {
                val ratio = contrast(fg, bg)
                assertTrue(
                    "Dark $tokenName on $surfaceName must meet WCAG AA >= 4.5:1 (was ${"%.2f".format(ratio)}:1)",
                    ratio >= 4.5
                )
            }
        }

        val onFillRatio = contrast(
            DarkRynpaceExtendedColors.onProteinFill,
            DarkRynpaceExtendedColors.proteinInk
        )
        assertTrue(
            "Dark onProteinFill on proteinInk must meet WCAG AA >= 4.5:1 (was ${"%.2f".format(onFillRatio)}:1)",
            onFillRatio >= 4.5
        )
    }

    @Test
    fun accessibleInkForMapsEveryLegacyNeonAccent() {
        assertEquals(LightRynpaceExtendedColors.proteinInk, LightRynpaceExtendedColors.accessibleInkFor(ProteinEmerald))
        assertEquals(LightRynpaceExtendedColors.carbsInk, LightRynpaceExtendedColors.accessibleInkFor(CarbsAmber))
        assertEquals(LightRynpaceExtendedColors.fatInk, LightRynpaceExtendedColors.accessibleInkFor(FatRose))
        assertEquals(LightRynpaceExtendedColors.hydrationInk, LightRynpaceExtendedColors.accessibleInkFor(HydrationSky))
        assertEquals(LightRynpaceExtendedColors.sleepInk, LightRynpaceExtendedColors.accessibleInkFor(SleepViolet))
        assertEquals(LightRynpaceExtendedColors.accentInk, LightRynpaceExtendedColors.accessibleInkFor(PlasmaMagenta))
    }

    @Test
    fun statsChartNiceScalingEliminatesFractionalTicks() {
        // Steps peak ~10,300 previously produced ceiling=11,845 and mid=5922.5
        val stepsCeiling = niceChartCeiling(10_300f * 1.1f)
        val stepsTicks = ChartCoordinateModel(
            pointCount = 7,
            mode = ChartGeometryMode.BAR,
            minValue = 0f,
            maxValue = stepsCeiling
        ).yAxisTicks()
        assertEquals(12_000f, stepsCeiling, 0.001f)
        assertEquals(listOf(12_000f, 6_000f, 0f), stepsTicks)
        stepsTicks.forEach { tick ->
            assertEquals("Tick $tick must be a clean integer", 0f, abs(tick - tick.toInt().toFloat()), 0.001f)
        }

        // Bodyweight bounds ~71..81 kg produce crisp integer ticks
        val (minW, maxW) = niceChartBounds(71f, 81f)
        val weightTicks = ChartCoordinateModel(
            pointCount = 7,
            mode = ChartGeometryMode.LINE,
            minValue = minW,
            maxValue = maxW
        ).yAxisTicks()
        assertTrue("maxW ($maxW) must cover 81f", maxW >= 81f)
        assertTrue("minW ($minW) must cover 71f", minW <= 71f)
        weightTicks.forEach { tick ->
            assertEquals("Weight tick $tick must be a clean integer", 0f, abs(tick - tick.toInt().toFloat()), 0.001f)
        }
    }

    @Test
    fun mini3dPreviewCacheDefaultsToDarkKeyAndTrimsMemoryCleanly() {
        val key = Mini3DPreviewCache.Key(
            pattern = ExerciseMotionPattern.BENCH_PRESS,
            primaryZones = listOf(MuscleZone.CHEST),
            secondaryZones = listOf(MuscleZone.TRICEPS),
            gender = AvatarGender.MALE,
            sizePx = 96
        )
        assertTrue("Default Mini3DPreviewCache.Key should be theme-invariant (isDarkTheme = true)", key.isDarkTheme)

        Mini3DPreviewCache.getOrRender(key, Density(2f), LayoutDirection.Ltr)
        assertTrue("Expected cache hit after render", Mini3DPreviewCache.getIfCached(key) != null)

        Mini3DPreviewCache.trimMemory()
        assertNull("Expected Mini3DPreviewCache to be empty after trimMemory()", Mini3DPreviewCache.getIfCached(key))

        // BoundedBitmapDecoder.trimMemory must handle UI_HIDDEN and RUNNING_LOW safely
        BoundedBitmapDecoder.trimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        BoundedBitmapDecoder.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
    }

    @Test
    fun weeklyCalendarStripFits360dpAndRespectsCustomActivityLabelAtDoubleFontScale() {
        var selected = "2026-03-04"
        val active = setOf("2026-03-04")
        composeRule.setContent {
            CoreMetricTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density = 2f, fontScale = 2.0f)
                ) {
                    Box(modifier = Modifier.width(360.dp)) {
                        WeeklyCalendarStrip(
                            selectedDateKey = selected,
                            onSelectDateKey = { selected = it },
                            activeDateKeys = active,
                            activityLabel = "activity logged"
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("week_strip_2026-03-04").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("activity logged", substring = true)
            .assertIsDisplayed()
            .performClick()
        assertEquals("2026-03-04", selected)
    }
}
