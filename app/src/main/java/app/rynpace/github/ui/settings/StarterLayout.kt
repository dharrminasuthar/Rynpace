package app.rynpace.github.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.rynpace.github.ui.wellness.TodayCardId
import app.rynpace.github.ui.wellness.TodayCardLayoutCodec

enum class StarterLayout(val label: String, val pins: String, val hint: String, vararg first: TodayCardId) {
    TRAIN("Training", "workout,water", "Routine first in Quick Log, then hydration.",
        TodayCardId.ESSENTIALS, TodayCardId.HABITS, TodayCardId.STEPS),
    FOOD("Nutrition", "food,water", "Meals and water first in Quick Log.",
        TodayCardId.ESSENTIALS, TodayCardId.INSIGHTS),
    REST("Recovery", "stats,water", "Readiness first on Today. Measurements and water in Quick Log.",
        TodayCardId.READINESS, TodayCardId.ESSENTIALS),
    DAILY("Daily activity", "water,stats", "Steps and habits first on Today.",
        TodayCardId.STEPS, TodayCardId.HABITS);

    val order = TodayCardLayoutCodec.encodeOrder((first.toList() + TodayCardId.DEFAULT_ORDER).distinct())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StarterChoices(current: StarterLayout?, change: (StarterLayout?) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("starter_layout")) {
        Text("Make Today yours", style = MaterialTheme.typography.titleLarge)
        Text(current?.hint ?: "Choose what comes first. Change it later in Profile.",
            style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StarterLayout.entries.forEach { option ->
                FilterChip(current == option, { change(option) }, { Text(option.label) },
                    Modifier.testTag("starter_" + option.name))
            }
            TextButton({ change(null) }) { Text("Decide later") }
        }
    }
}
