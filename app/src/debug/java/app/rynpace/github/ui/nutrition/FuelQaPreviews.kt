package app.rynpace.github.ui.nutrition

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.rynpace.github.R
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.ui.theme.CoreMetricTheme

@Preview(name = "Fuel Diary Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "Fuel Diary Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Fuel Diary Light 200% Font", widthDp = 360, fontScale = 2.0f, showBackground = true)
@Composable
fun FuelDiaryQaPreview() {
    val breakfastFoods = listOf(
        FoodLogEntity(
            id = 1L,
            dateKey = "2026-12-28",
            mealSlot = MealSlot.BREAKFAST.key,
            name = "Greek Yogurt & Blueberries",
            brand = "Fage",
            servingGrams = 220.0,
            calories = 245.0,
            proteinG = 22.0,
            carbsG = 24.0,
            fatG = 6.0
        ),
        FoodLogEntity(
            id = 2L,
            dateKey = "2026-12-28",
            mealSlot = MealSlot.BREAKFAST.key,
            name = "Rolled Oats with Chia Seeds",
            servingGrams = 80.0,
            calories = 310.0,
            proteinG = 11.0,
            carbsG = 52.0,
            fatG = 7.0
        )
    )
    val state = NutritionUiState(
        dateKey = "2026-12-28",
        profile = NutritionProfileEntity(
            calorieTarget = 2250,
            proteinTargetG = 165,
            carbsTargetG = 240,
            fatTargetG = 70
        ),
        hasConfiguredTargets = true,
        foodLogs = breakfastFoods,
        consumedCalories = 1640,
        exerciseCaloriesBurned = 320,
        loggingStreakDays = 14,
        consumedProteinG = 132.0,
        consumedCarbsG = 178.0,
        consumedFatG = 52.0,
        totalWaterMl = 1750
    )
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DailyMacroSummaryCard(
                    state = state,
                    trainingDayBoostActive = true,
                    extraKcal = 200,
                    extraCarbsG = 40
                )
                FuelPrimaryActionsRow(
                    onAddFood = {},
                    onScanBarcode = {}
                )
                MealSlotCard(
                    slot = MealSlot.BREAKFAST,
                    foods = breakfastFoods,
                    favorites = emptyList(),
                    expanded = true,
                    onToggleExpand = {},
                    onSearchForSlot = {},
                    onCopyYesterdaySlot = {},
                    onEditFood = {},
                    onSaveFavorite = {},
                    onRemoveFavorite = {},
                    onDeleteFood = {}
                )
                MealSlotCard(
                    slot = MealSlot.LUNCH,
                    foods = emptyList(),
                    favorites = emptyList(),
                    expanded = false,
                    onToggleExpand = {},
                    onSearchForSlot = {},
                    onCopyYesterdaySlot = {},
                    onEditFood = {},
                    onSaveFavorite = {},
                    onRemoveFavorite = {},
                    onDeleteFood = {}
                )
            }
        }
    }
}
