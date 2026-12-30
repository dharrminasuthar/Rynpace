package app.rynpace.github

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.ui.theme.CoreMetricTheme

@Preview(name = "Bottom Dock Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "Bottom Dock Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Bottom Dock Light 200% Font", widthDp = 360, fontScale = 2.0f, showBackground = true)
@Composable
fun RynpaceDockQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RynpaceDock(
                    tabs = listOf(CoreMetricTab.TODAY, CoreMetricTab.TRAIN, CoreMetricTab.FUEL, CoreMetricTab.STATS),
                    selected = CoreMetricTab.TODAY,
                    showQuickLog = true,
                    onSelect = {},
                    onQuickLog = {}
                )
                RynpaceDock(
                    tabs = listOf(
                        CoreMetricTab.TODAY,
                        CoreMetricTab.TRAIN,
                        CoreMetricTab.FUEL,
                        CoreMetricTab.STATS,
                        CoreMetricTab.FAMILY
                    ),
                    selected = CoreMetricTab.FAMILY,
                    showQuickLog = true,
                    onSelect = {},
                    onQuickLog = {}
                )
            }
        }
    }
}

@Preview(name = "Quick Log Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "Quick Log Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Quick Log Light 200% Font", widthDp = 360, fontScale = 2.0f, showBackground = true)
@Composable
fun QuickLogSheetQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            QuickLogSheetContent(
                quickWaterLabel = "+250 ml water",
                onLogWater = {},
                onStartWorkout = {},
                onOpenFood = {},
                onOpenStats = {},
                onOpenAiMeal = {},
                onOpenAiCoach = {},
                pins = "water,workout,food,stats",
                active = false,
                waterChoices = linkedMapOf(250 to "250 ml", 500 to "500 ml", 750 to "750 ml"),
                waterUnit = WaterUnit.ML
            )
        }
    }
}
