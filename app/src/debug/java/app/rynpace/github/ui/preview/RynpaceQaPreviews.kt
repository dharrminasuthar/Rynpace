package app.rynpace.github.ui.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.rynpace.github.ui.components.CoreMetricScreenHeader
import app.rynpace.github.ui.components.MacroPillTag
import app.rynpace.github.ui.components.WeeklyCalendarStrip
import app.rynpace.github.ui.progress.ChartPoint
import app.rynpace.github.ui.progress.MetricBarChart
import app.rynpace.github.ui.progress.StrengthLineChart
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.RynpaceTheme
import app.rynpace.github.ui.theme.SleepViolet

/**
 * Debug-only Compose @Preview catalog for headless Android CLI visual QA
 * (`android preview render --component-tree`) across Light/Dark themes, 360dp width,
 * and 200% font scale. Excluded from release builds via the `debug` source set.
 */
@Preview(name = "Header & Calendar Light 360dp", widthDp = 360, showBackground = true)
@Preview(
    name = "Header & Calendar Dark 360dp",
    widthDp = 360,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Preview(
    name = "Header & Calendar Light 200% Font",
    widthDp = 360,
    fontScale = 2.0f,
    showBackground = true
)
@Composable
fun RynpaceHeaderAndCalendarQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CoreMetricScreenHeader(
                    title = "Today",
                    subtitle = "RYNPACE",
                    onOpenSettings = {}
                )
                WeeklyCalendarStrip(
                    selectedDateKey = "2026-12-28",
                    onSelectDateKey = {},
                    activeDateKeys = setOf("2026-12-26", "2026-12-27", "2026-12-28"),
                    activityLabel = "activity logged"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MacroPillTag(prefix = "P", grams = 152, accent = ProteinEmerald)
                    MacroPillTag(prefix = "C", grams = 215, accent = CarbsAmber)
                    MacroPillTag(prefix = "F", grams = 64, accent = FatRose)
                }
            }
        }
    }
}

@Preview(name = "Stats Charts Light 360dp", widthDp = 360, showBackground = true)
@Preview(
    name = "Stats Charts Dark 360dp",
    widthDp = 360,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun RynpaceStatsChartsQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        val ext = RynpaceTheme.colors
        val stepPoints = listOf(
            ChartPoint("22 Dec", 6420f, "2026-12-22"),
            ChartPoint("23 Dec", 8150f, "2026-12-23"),
            ChartPoint("24 Dec", 10300f, "2026-12-24"),
            ChartPoint("25 Dec", 5210f, "2026-12-25"),
            ChartPoint("26 Dec", 9440f, "2026-12-26"),
            ChartPoint("27 Dec", 7890f, "2026-12-27"),
            ChartPoint("28 Dec", 8610f, "2026-12-28")
        )
        val weightPoints = listOf(
            ChartPoint("22 Dec", 79.4f, "2026-12-22"),
            ChartPoint("24 Dec", 78.9f, "2026-12-24"),
            ChartPoint("26 Dec", 78.5f, "2026-12-26"),
            ChartPoint("28 Dec", 78.1f, "2026-12-28")
        )
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Steps & Bodyweight (WCAG AA Inks)",
                    style = MaterialTheme.typography.titleMedium,
                    color = ext.proteinInk
                )
                MetricBarChart(
                    points = stepPoints,
                    barColor = ext.hydrationInk,
                    gridColor = MaterialTheme.colorScheme.outlineVariant,
                    targetLineValue = 8000f,
                    targetLineColor = ext.proteinInk,
                    valueFormatter = { "${it.toInt()}" },
                    seriesDescription = "Daily steps"
                )
                StrengthLineChart(
                    points = weightPoints,
                    lineColor = ext.accentInk,
                    gridColor = MaterialTheme.colorScheme.outlineVariant,
                    valueFormatter = { "${"%.1f".format(it)} kg" },
                    seriesDescription = "Bodyweight trend"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Water", color = ext.accessibleInkFor(HydrationSky), style = MaterialTheme.typography.labelLarge)
                    Text("Sleep", color = ext.accessibleInkFor(SleepViolet), style = MaterialTheme.typography.labelLarge)
                    Text("Accent", color = ext.accessibleInkFor(PlasmaMagenta), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
