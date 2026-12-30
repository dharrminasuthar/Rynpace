package app.rynpace.github.ui.nutrition
import app.rynpace.github.data.local.hasEnergy
import app.rynpace.github.data.local.incompleteNutrition

import app.rynpace.github.ui.labelRes
import androidx.compose.ui.res.pluralStringResource
import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FavoriteFoodEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.isCalorieOnly
import app.rynpace.github.ui.components.FoodProductThumbnail
import app.rynpace.github.ui.components.MacroPillTag
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.SleepViolet
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

@Composable
internal fun MealSlotCard(
    slot: MealSlot,
    foods: List<FoodLogEntity>,
    favorites: List<FavoriteFoodEntity>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSearchForSlot: () -> Unit,
    onCopyYesterdaySlot: () -> Unit,
    copySlotLabel: String = stringResource(R.string.tracking_yesterday),
    onEditFood: (FoodLogEntity) -> Unit,
    onSaveFavorite: (FoodLogEntity) -> Unit,
    onRemoveFavorite: (Long) -> Unit,
    onDeleteFood: (Long) -> Unit,
    onOrganize: ((FoodLogEntity) -> Unit)? = null
) {
    val extendedColors = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val slotKcal = foods.sumOf { it.calories }.toInt()
    val slotProtein = foods.sumOf { it.proteinG }.toInt()
    val slotAccent = when (slot) {
        MealSlot.BREAKFAST -> extendedColors.hydrationInk
        MealSlot.LUNCH -> extendedColors.proteinInk
        MealSlot.DINNER -> extendedColors.carbsInk
        MealSlot.SNACKS -> extendedColors.sleepInk
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).clickable(onClick = onToggleExpand)
                        .testTag("expand_meal_${slot.key.lowercase()}")
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(slotAccent)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(slot.labelRes()),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (foods.isEmpty()) stringResource(R.string.feature_meal_slot_empty)
                                else if (foods.any { !it.hasEnergy }) stringResource(R.string.ux_missing)
                                else if (foods.any { it.incompleteNutrition }) stringResource(R.string.ux_unknown_macros)
                                else pluralStringResource(R.plurals.feature_protein_items, foods.size, slotProtein, foods.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (foods.isNotEmpty() && foods.all { it.hasEnergy }) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = slotAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, slotAccent.copy(alpha = 0.38f))
                        ) {
                            Text(
                                text = stringResource(R.string.feature_meal_energy, slotKcal),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = slotAccent,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) stringResource(R.string.tracking_collapse_slot, stringResource(slot.labelRes())) else stringResource(R.string.tracking_expand_slot, stringResource(slot.labelRes())),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onSearchForSlot, modifier = Modifier.testTag("add_food_${slot.key.lowercase()}")) {
                    Icon(Icons.Default.Add, stringResource(R.string.ux_add_to, stringResource(slot.labelRes())))
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    foods.forEach { item ->
                        val match = remember(item, favorites) {
                            val candidate = item.asFavorite()
                            favorites.firstOrNull { it.matches(candidate) }
                        }
                        val isFav = match != null
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onEditFood(item) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FoodProductThumbnail(
                                        imageUrl = item.imageUrl,
                                        contentDescription = item.name,
                                        size = 42.dp,
                                        cornerRadius = 12.dp
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            item.healthScore?.let { score ->
                                                val col = yukaScoreColor(score)
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = col.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = "$score",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = col,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = if (!item.hasEnergy) stringResource(R.string.ux_missing)
                                            else if (item.isCalorieOnly && item.brand in listOf("Meal Prep Batch", "Saved Recipe")) {
                                                stringResource(R.string.feature_unknown_weight, item.calories.toInt())
                                            } else if (item.isCalorieOnly) {
                                                stringResource(R.string.feature_quick_energy, item.calories.toInt())
                                            } else {
                                                stringResource(R.string.feature_serving_energy, item.servingGrams.toInt(), item.calories.toInt())
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = TelemetryMonoFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("food_row_meta_${item.id}")
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        MacroPillTag(prefix = "P", grams = item.proteinG.toInt(), accent = extendedColors.proteinInk)
                                        MacroPillTag(prefix = "C", grams = item.carbsG.toInt(), accent = extendedColors.carbsInk)
                                        MacroPillTag(prefix = "F", grams = item.fatG.toInt(), accent = extendedColors.fatInk)
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(0.dp)
                                    ) {
                                        IconButton(
                                            onClick = { onEditFood(item) },
                                            modifier = Modifier.size(36.dp).testTag("edit_serving_btn_${item.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = if (item.isCalorieOnly) {
                                                    stringResource(R.string.tracking_edit_macros, item.name)
                                                } else {
                                                    stringResource(R.string.tracking_edit_serving, item.name)
                                                },
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { if (match == null) onSaveFavorite(item) else onRemoveFavorite(match.id) },
                                            modifier = Modifier.size(36.dp).testTag("favorite_food_btn_${item.id}")
                                        ) {
                                            Icon(
                                                imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarOutline,
                                                contentDescription = if (isFav) stringResource(R.string.tracking_remove_favorite, item.name) else stringResource(R.string.tracking_add_favorite, item.name),
                                                tint = if (isFav) extendedColors.carbsInk else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteFood(item.id) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = stringResource(R.string.a11y_delete, item.name),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                if (onOrganize != null) {
                                    androidx.compose.material3.TextButton(onClick = { onOrganize(item) },
                                        modifier = Modifier.testTag("organize_" + item.id)) {
                                        Text(stringResource(R.string.fu_organize))
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                            OutlinedButton(
                                onClick = onCopyYesterdaySlot,
                                modifier = Modifier
                                    .weight(0.95f)
                                    .height(48.dp)
                                    .testTag("copy_yesterday_${slot.key.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(copySlotLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                    }
                }
            }
        }
    }
}
