package app.rynpace.github.ui.nutrition

import androidx.compose.material.icons.filled.Edit

import app.rynpace.github.ui.confirmRemoval
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FavoriteFoodEntity
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

data class MacroGapCandidate(
    val id: String,
    val name: String,
    val sourceTag: String,
    val servingGrams: Double,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
    val fitReason: String
)

data class SupplementHabitStatus(
    val habit: HabitEntity,
    val completedToday: Boolean,
    val streakDays: Int
)

enum class MacroGapRecommendationStatus {
    TARGETS_NOT_CONFIGURED,
    TARGETS_MET,
    OVER_CALORIE_BUDGET,
    NO_FITTING_FOODS,
    HAS_SUGGESTIONS
}

data class MacroGapRecommendationResult(
    val status: MacroGapRecommendationStatus,
    val suggestions: List<MacroGapCandidate>,
    val proteinConflictNote: String? = null,
    val optInLeanProteinAlternatives: List<MacroGapCandidate> = emptyList()
)

private val wholeFoodQuickSuggestions = listOf(
    MacroGapCandidate("wf_tuna_water", "Tuna in Water (1 can, 112g)", "Zero Carb", 112.0, 100.0, 22.0, 0.0, 1.0, 0.0, "Zero-carb lean protein"),
    MacroGapCandidate("wf_egg_whites", "Liquid Egg Whites (150g)", "Ultra-Lean", 150.0, 78.0, 16.5, 1.0, 0.2, 0.0, "Zero-fat, low-carb protein"),
    MacroGapCandidate("wf_turkey", "Lean Turkey Breast Slices (85g)", "Low Carb", 85.0, 95.0, 20.0, 0.5, 1.0, 0.0, "Low-cal, low-carb lean protein"),
    MacroGapCandidate("wf_whey", "Whey Protein Isolate (1 scoop)", "High Protein", 32.0, 120.0, 26.0, 2.0, 1.0, 0.0, "Ultra-lean protein boost"),
    MacroGapCandidate("wf_yogurt", "0% Greek Yogurt Bowl (200g)", "High Protein", 200.0, 130.0, 20.0, 9.0, 0.5, 0.0, "Low-cal protein filler"),
    MacroGapCandidate("wf_chicken", "Grilled Chicken Breast (150g)", "Lean Meal", 150.0, 245.0, 46.0, 0.0, 5.5, 0.0, "Closes big protein gap"),
    MacroGapCandidate("wf_cottage", "Low-Fat Cottage Cheese (200g)", "Slow Protein", 200.0, 165.0, 24.0, 7.0, 4.5, 0.0, "Great evening casein"),
    MacroGapCandidate("wf_eggs", "3 Hard-Boiled Eggs", "Whole Food", 150.0, 215.0, 18.0, 1.5, 15.0, 0.0, "Balanced protein & fats"),
    MacroGapCandidate("wf_tuna", "Light Tuna Pouch + Crackers", "Quick Snack", 110.0, 195.0, 24.0, 18.0, 2.5, 1.5, "Fast macro-balanced snack"),
    MacroGapCandidate("wf_oats", "Protein Oats & Berries", "Balanced", 240.0, 360.0, 28.0, 48.0, 6.0, 7.0, "Carb + protein refuel"),
    MacroGapCandidate("wf_salmon", "Salmon & Jasmine Rice Bowl", "Full Meal", 320.0, 520.0, 38.0, 52.0, 16.0, 2.0, "Fills full meal target"),
    MacroGapCandidate("wf_almonds", "Roasted Almonds (30g)", "Healthy Fat", 30.0, 175.0, 6.0, 6.0, 15.0, 3.5, "Quick healthy fat filler"),
    MacroGapCandidate("wf_banana_pb", "Banana + 1 Tbsp Peanut Butter", "Energy", 136.0, 200.0, 5.0, 30.0, 8.0, 4.0, "Pre-workout carb boost")
)

/**
 * Pure recommendation engine for Smart Macro-Gap Filler (#112):
 * - Enforces strict remaining calorie ceiling (never adds +90 kcal overshoot or 180 kcal floor).
 * - Enforces exact remaining carbohydrate ceiling clamped at >= 0.0g with fractional precision
 *   (when remainingCarbsG <= 0.0, ONLY 0.0g-carb foods appear in default suggestions).
 * - Never recommends calorie-bearing foods by default when remainingCalories <= 0; instead reports
 *   the calorie/protein trade-off cleanly and offers separate opt-in ultra-lean protein alternatives.
 */
object MacroGapRecommender {
    private const val FLOAT_EPSILON = 1e-6
    private const val OPT_IN_MAX_CARBS_G = 2.0

    fun recommend(
        hasConfiguredTargets: Boolean,
        remainingCalories: Int,
        remainingProteinG: Int,
        remainingCarbsG: Int,
        favorites: List<FavoriteFoodEntity> = emptyList(),
        savedRecipes: List<SavedRecipeEntity> = emptyList(),
        limit: Int = 5
    ): MacroGapRecommendationResult = recommend(
        hasConfiguredTargets = hasConfiguredTargets,
        remainingCalories = remainingCalories,
        remainingProteinG = remainingProteinG,
        remainingCarbsG = remainingCarbsG.toDouble(),
        favorites = favorites,
        savedRecipes = savedRecipes,
        limit = limit
    )

    fun recommend(
        hasConfiguredTargets: Boolean,
        remainingCalories: Int,
        remainingProteinG: Int,
        remainingCarbsG: Double,
        favorites: List<FavoriteFoodEntity> = emptyList(),
        savedRecipes: List<SavedRecipeEntity> = emptyList(),
        limit: Int = 5
    ): MacroGapRecommendationResult {
        if (!hasConfiguredTargets) {
            return MacroGapRecommendationResult(
                status = MacroGapRecommendationStatus.TARGETS_NOT_CONFIGURED,
                suggestions = emptyList()
            )
        }

        val pool = buildCandidatePool(favorites, savedRecipes)

        if (remainingCalories <= 0) {
            val overKcal = abs(remainingCalories)
            val leanAlternatives = if (remainingProteinG > 8) {
                pool
                    .filter { it.proteinG >= 15.0 && it.carbsG <= OPT_IN_MAX_CARBS_G && it.calories in 50.0..150.0 }
                    .sortedWith(compareBy<MacroGapCandidate> { it.carbsG }.thenByDescending { it.proteinG / it.calories.coerceAtLeast(1.0) })
                    .take(2)
            } else {
                emptyList()
            }
            val conflictNote = if (remainingProteinG > 8) {
                if (overKcal > 0) {
                    "You are $overKcal kcal over today's energy goal with ${remainingProteinG}g protein still open. Stick to water/electrolytes, or opt in below if you choose to prioritize protein."
                } else {
                    "Daily calorie budget is full with ${remainingProteinG}g protein remaining. Opt in below only if you want an ultra-lean protein pick."
                }
            } else {
                null
            }
            return MacroGapRecommendationResult(
                status = MacroGapRecommendationStatus.OVER_CALORIE_BUDGET,
                suggestions = emptyList(),
                proteinConflictNote = conflictNote,
                optInLeanProteinAlternatives = leanAlternatives
            )
        }

        if (remainingCalories <= 60 && remainingProteinG <= 8 && remainingCarbsG <= 10.0) {
            return MacroGapRecommendationResult(
                status = MacroGapRecommendationStatus.TARGETS_MET,
                suggestions = emptyList()
            )
        }

        // Strict carbohydrate ceiling: exact remaining allowance with floor at 0.0g (no silent 2g overshoot!)
        val maxAllowedCarbs = remainingCarbsG.coerceAtLeast(0.0)
        val needProtein = remainingProteinG > 8
        val needCarbs = remainingCarbsG > 12.0

        val fitting = pool
            .filter { item ->
                item.calories > 0.0 &&
                    item.calories <= remainingCalories.toDouble() + FLOAT_EPSILON &&
                    item.carbsG <= maxAllowedCarbs + FLOAT_EPSILON
            }
            .sortedBy { item ->
                val proteinScore = if (needProtein) {
                    val ratio = (item.proteinG / remainingProteinG.coerceAtLeast(1)).coerceIn(0.0, 1.25)
                    abs(1.0 - ratio) * 90.0 - (item.proteinG * 1.1)
                } else {
                    0.0
                }
                val carbScore = if (needCarbs) {
                    val carbRatio = (item.carbsG / remainingCarbsG.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
                    abs(0.75 - carbRatio) * 35.0
                } else {
                    item.carbsG * 2.5
                }
                val calScore = abs(remainingCalories - item.calories) / 10.0
                val personalBonus = if (item.sourceTag == "Favorite" || item.sourceTag == "Recipe") -15.0 else 0.0
                proteinScore + carbScore + calScore + personalBonus
            }
            .take(limit)

        return if (fitting.isEmpty()) {
            val optInLowCarb = if (needProtein) {
                pool
                    .filter {
                        it.calories > 0.0 &&
                            it.calories <= remainingCalories.toDouble() + FLOAT_EPSILON &&
                            it.proteinG >= 15.0 &&
                            it.carbsG > maxAllowedCarbs + FLOAT_EPSILON &&
                            it.carbsG <= maxAllowedCarbs + OPT_IN_MAX_CARBS_G
                    }
                    .sortedBy { it.carbsG }
                    .take(2)
            } else {
                emptyList()
            }
            val carbConflictNote = if (optInLowCarb.isNotEmpty()) {
                "No foods fit both your remaining $remainingCalories kcal and ${formatCarbsGrams(maxAllowedCarbs)} carb budget. Opt in below only if you want a low-carb protein option that adds trace carbs."
            } else {
                null
            }
            MacroGapRecommendationResult(
                status = MacroGapRecommendationStatus.NO_FITTING_FOODS,
                suggestions = emptyList(),
                proteinConflictNote = carbConflictNote,
                optInLeanProteinAlternatives = optInLowCarb
            )
        } else {
            MacroGapRecommendationResult(
                status = MacroGapRecommendationStatus.HAS_SUGGESTIONS,
                suggestions = fitting
            )
        }
    }

    private fun formatCarbsGrams(carbsG: Double): String {
        return if (abs(carbsG - carbsG.roundToInt()) < 0.05) {
            "${carbsG.roundToInt()}g"
        } else {
            String.format(java.util.Locale.US, "%.1fg", carbsG)
        }
    }

    private fun buildCandidatePool(
        favorites: List<FavoriteFoodEntity>,
        savedRecipes: List<SavedRecipeEntity>
    ): List<MacroGapCandidate> {
        val pool = mutableListOf<MacroGapCandidate>()
        favorites.forEach { fav ->
            pool += MacroGapCandidate(
                id = "fav_${fav.id}",
                name = fav.name,
                sourceTag = "Favorite",
                servingGrams = fav.servingGrams,
                calories = fav.calories,
                proteinG = fav.proteinG,
                carbsG = fav.carbsG,
                fatG = fav.fatG,
                fiberG = fav.fiberG,
                fitReason = "From your favorites"
            )
        }
        savedRecipes.forEach { rec ->
            pool += MacroGapCandidate(
                id = "rec_${rec.id}",
                name = rec.name,
                sourceTag = "Recipe",
                servingGrams = rec.servingGrams,
                calories = rec.caloriesPerServing,
                proteinG = rec.proteinPerServingG,
                carbsG = rec.carbsPerServingG,
                fatG = rec.fatPerServingG,
                fiberG = rec.fiberPerServingG,
                fitReason = "Your saved recipe"
            )
        }
        pool.addAll(wholeFoodQuickSuggestions)
        return pool.distinctBy { it.name.lowercase() }
    }
}

private val defaultSupplementPresets = listOf(
    "Creatine Monohydrate" to "5g daily",
    "Whey Protein" to "1 scoop",
    "Vitamin D3 + K2" to "2000 IU",
    "Omega-3 Fish Oil" to "2000 mg",
    "Magnesium Glycinate" to "400 mg",
    "Electrolytes" to "1 packet"
)

/**
 * Smart Macro-Gap Filler: computes remaining kcal, protein & carbs for the selected date,
 * then ranks Favorites, Saved Recipes, and curated whole-food picks that strictly respect
 * both remaining energy and remaining carbohydrate goals (#112).
 */
@Composable
fun MacroGapSuggestionsCard(
    remainingCalories: Int,
    remainingProteinG: Int,
    remainingCarbsG: Double,
    favorites: List<FavoriteFoodEntity>,
    savedRecipes: List<SavedRecipeEntity>,
    onQuickLogCandidate: (MacroGapCandidate, MealSlot) -> Unit,
    modifier: Modifier = Modifier,
    hasConfiguredTargets: Boolean = true,
    initialSlot: MealSlot = MealSlot.SNACKS
) {
    var targetSlot by androidx.compose.runtime.saveable.rememberSaveable(initialSlot) { mutableStateOf(initialSlot) }
    var showOptInProteinAlternatives by remember { mutableStateOf(false) }

    val recommendation = remember(
        hasConfiguredTargets,
        remainingCalories,
        remainingProteinG,
        remainingCarbsG,
        favorites,
        savedRecipes
    ) {
        MacroGapRecommender.recommend(
            hasConfiguredTargets = hasConfiguredTargets,
            remainingCalories = remainingCalories,
            remainingProteinG = remainingProteinG,
            remainingCarbsG = remainingCarbsG,
            favorites = favorites,
            savedRecipes = savedRecipes
        )
    }

    val displayedSuggestions = if (recommendation.suggestions.isNotEmpty()) {
        recommendation.suggestions
    } else if (showOptInProteinAlternatives && recommendation.optInLeanProteinAlternatives.isNotEmpty()) {
        recommendation.optInLeanProteinAlternatives
    } else {
        emptyList()
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(ProteinEmerald.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                            contentDescription = null,
                            tint = ProteinEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Smart Macro-Gap Filler",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        val carbSummary = if (remainingCarbsG < -0.05) {
                            String.format(java.util.Locale.US, "%.1fg carbs over", abs(remainingCarbsG))
                        } else if (abs(remainingCarbsG - remainingCarbsG.roundToInt()) < 0.05) {
                            "${remainingCarbsG.coerceAtLeast(0.0).roundToInt()}g C left"
                        } else {
                            String.format(java.util.Locale.US, "%.1fg C left", remainingCarbsG.coerceAtLeast(0.0))
                        }
                        Text(
                            text = when (recommendation.status) {
                                MacroGapRecommendationStatus.TARGETS_NOT_CONFIGURED ->
                                    "Configure nutrition targets to unlock food suggestions"
                                MacroGapRecommendationStatus.TARGETS_MET ->
                                    "Targets nailed for today!"
                                MacroGapRecommendationStatus.OVER_CALORIE_BUDGET ->
                                    if (remainingCalories < 0) "${abs(remainingCalories)} kcal over • $carbSummary"
                                    else "0 kcal left • $carbSummary"
                                else ->
                                    "$remainingCalories kcal • ${remainingProteinG.coerceAtLeast(0)}g P • $carbSummary"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                            color = if (remainingCalories <= 0 || remainingCarbsG < 0.0) FatRose else ProteinEmerald
                        )
                    }
                }
            }

            if (recommendation.suggestions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (recommendation.status == MacroGapRecommendationStatus.OVER_CALORIE_BUDGET) {
                        FatRose.copy(alpha = 0.10f)
                    } else {
                        ProteinEmerald.copy(alpha = 0.12f)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val remainingCarbText = if (abs(remainingCarbsG.coerceAtLeast(0.0) - remainingCarbsG.coerceAtLeast(0.0).roundToInt()) < 0.05) {
                            "${remainingCarbsG.coerceAtLeast(0.0).roundToInt()}g"
                        } else {
                            String.format(java.util.Locale.US, "%.1fg", remainingCarbsG.coerceAtLeast(0.0))
                        }
                        Text(
                            text = when (recommendation.status) {
                                MacroGapRecommendationStatus.TARGETS_NOT_CONFIGURED ->
                                    "Set your daily calorie and macro goals to receive tailored food suggestions."
                                MacroGapRecommendationStatus.OVER_CALORIE_BUDGET ->
                                    recommendation.proteinConflictNote
                                        ?: "You've reached today's calorie target. Stick to water or zero-calorie electrolytes."
                                MacroGapRecommendationStatus.NO_FITTING_FOODS ->
                                    recommendation.proteinConflictNote
                                        ?: "No foods fit within both your remaining $remainingCalories kcal and $remainingCarbText carb budget. Log a custom small portion or hydrate."
                                else ->
                                    "Awesome macro precision — you've closed your daily calorie, protein, and carb targets!"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (recommendation.optInLeanProteinAlternatives.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = { showOptInProteinAlternatives = !showOptInProteinAlternatives },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("macro_gap_opt_in_protein_btn")
                            ) {
                                Text(
                                    if (showOptInProteinAlternatives) "Hide over-budget protein options"
                                    else if (recommendation.status == MacroGapRecommendationStatus.OVER_CALORIE_BUDGET) {
                                        "Prioritize protein anyway (adds calories)"
                                    } else {
                                        "Show low-carb protein options (adds trace carbs)"
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (displayedSuggestions.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MealSlot.entries) { slot ->
                        FilterChip(
                            selected = targetSlot == slot,
                            onClick = { targetSlot = slot },
                            label = { Text("Log to ${slot.label}", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                val suggestions = displayedSuggestions

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(suggestions, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(214.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = ProteinEmerald.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = item.sourceTag,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = ProteinEmerald,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = "${item.calories.roundToInt()} kcal",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = TelemetryMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "P ${item.proteinG.roundToInt()}g • C ${item.carbsG.roundToInt()}g • F ${item.fatG.roundToInt()}g",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(
                                    onClick = { onQuickLogCandidate(item, targetSlot) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("macro_gap_log_${item.id}"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add to ${targetSlot.label}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Daily Supplement & Creatine Habit Checklist (synced with Room daily_habits under "Supplement").
 */
@Composable
fun SupplementStackCard(
    supplements: List<SupplementHabitStatus>,
    onToggleSupplement: (SupplementHabitStatus) -> Unit,
    onAddPresetSupplement: (name: String, dose: String) -> Unit,
    onDeleteSupplement: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onEdit: ((SupplementHabitStatus, String, String) -> Unit)? = null
) {
    var editingId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Long?>(null) }
    supplements.find { it.habit.id == editingId }?.let { item ->
        var name by androidx.compose.runtime.saveable.rememberSaveable(item.habit.id) { mutableStateOf(item.habit.name) }
        var dose by androidx.compose.runtime.saveable.rememberSaveable(item.habit.id) { mutableStateOf(item.habit.targetLabel) }
        FuelDialog("Edit supplement", "Save", name.isNotBlank() && dose.isNotBlank(), { editingId = null }, {
            onEdit?.invoke(item, name.trim(), dose.trim())
            editingId = null
        }) {
            FuelField("Supplement", name) { name = it }
            FuelField("Dose or note", dose) { dose = it }
        }
    }
    val existingLower = remember(supplements) { supplements.map { it.habit.name.lowercase() }.toSet() }
    val availablePresets = remember(existingLower) {
        defaultSupplementPresets.filter { (name, _) -> name.lowercase() !in existingLower }
    }
    val completedCount = supplements.count { it.completedToday }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(HydrationSky.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Medication,
                            contentDescription = null,
                            tint = HydrationSky,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Daily Supplement Stack",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (supplements.isEmpty()) "Tap a preset below to track Creatine, Vitamin D, etc."
                            else "$completedCount / ${supplements.size} taken on this date • synced with habits",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (supplements.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (completedCount == supplements.size) ProteinEmerald.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "$completedCount/${supplements.size}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (completedCount == supplements.size) ProteinEmerald else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (supplements.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    supplements.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (item.completedToday) ProteinEmerald.copy(alpha = 0.10f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (item.completedToday) ProteinEmerald.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleSupplement(item) }
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                    .testTag("supplement_toggle_${item.habit.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (item.completedToday) ProteinEmerald
                                            else MaterialTheme.colorScheme.surface
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.completedToday) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Taken",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.habit.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.habit.targetLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (item.streakDays > 0) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.LocalFireDepartment,
                                            contentDescription = "Streak",
                                            tint = CarbsAmber,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "${item.streakDays}d",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = TelemetryMonoFontFamily,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = CarbsAmber
                                        )
                                    }
                                }
                                if (onEdit != null) {
                                    IconButton(onClick = { editingId = item.habit.id }) {
                                        Icon(androidx.compose.material.icons.Icons.Default.Edit, "Edit ${item.habit.name}")
                                    }
                                }
                                IconButton(onClick = confirmRemoval(item.habit.id, "${item.habit.name}", "This also removes supplement check-ins. Review linked reminders separately.") { onDeleteSupplement(item.habit.id) }) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove ${item.habit.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (availablePresets.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(availablePresets) { (name, dose) ->
                        FilterChip(
                            selected = false,
                            onClick = { onAddPresetSupplement(name, dose) },
                            leadingIcon = {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("$name ($dose)", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("add_supp_${name.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }
        }
    }
}
