package app.rynpace.github.ui.progress

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.components.tabularNums
import app.rynpace.github.ui.components.tactilePress
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import java.io.File
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

data class ForgivingWeeklyStreak(
    val currentWeeks: Int,
    val freezesAvailable: Int,
    val activeDaysThisWeek: Int,
    val weeklyGoalDays: Int
)

data class MonthlyChallengeProgress(
    val title: String,
    val currentLabel: String,
    val targetLabel: String,
    val fraction: Float,
    val funComparison: String? = null
)

object MotivationEngine {

    /**
     * Forgiving weekly streak: hitting [weeklyGoalDays] active days in a calendar week keeps the
     * streak alive — planned rest days never punish you. Every 2 consecutive weeks earns 1 Freeze (max 3).
     */
    fun computeForgivingWeeklyStreak(
        activeDateKeys: Set<String>,
        today: LocalDate = LocalDate.now(),
        weeklyGoalDays: Int = 3
    ): ForgivingWeeklyStreak {
        val parsed = activeDateKeys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        val wf = WeekFields.ISO
        fun weekKey(d: LocalDate): Pair<Int, Int> = d.get(wf.weekBasedYear()) to d.get(wf.weekOfWeekBasedYear())

        val countsByWeek = parsed.groupingBy(::weekKey).eachCount()
        val currentWeekDays = countsByWeek[weekKey(today)] ?: 0

        var streakWeeks = if (currentWeekDays >= weeklyGoalDays) 1 else 0
        var cursor = today.minusWeeks(1)
        var guard = 0
        while (guard < 52) {
            val days = countsByWeek[weekKey(cursor)] ?: 0
            if (days >= weeklyGoalDays) {
                streakWeeks += 1
                cursor = cursor.minusWeeks(1)
                guard += 1
            } else {
                break
            }
        }
        val freezes = (streakWeeks / 2).coerceIn(0, 3)
        return ForgivingWeeklyStreak(
            currentWeeks = streakWeeks,
            freezesAvailable = freezes,
            activeDaysThisWeek = currentWeekDays,
            weeklyGoalDays = weeklyGoalDays
        )
    }

    /** Relatable real-world tonnage comparison inspired by OpenGym. */
    fun relatableTonnageComparison(volumeKg: Double): String {
        val kg = volumeKg.coerceAtLeast(0.0)
        return when {
            kg >= 140_000.0 -> "About %.1fx a blue whale (140t)".format(Locale.US, kg / 140_000.0)
            kg >= 41_000.0 -> "About %.1fx a Boeing 737 (41t)".format(Locale.US, kg / 41_000.0)
            kg >= 6_000.0 -> "About %.1fx an African elephant (6t)".format(Locale.US, kg / 6_000.0)
            kg >= 1_500.0 -> "About %.1fx a compact car (1.5t)".format(Locale.US, kg / 1_500.0)
            kg >= 300.0 -> "About %.1fx a grand piano (300 kg)".format(Locale.US, kg / 300.0)
            kg > 0.0 -> "Building momentum — every rep stacks up!"
            else -> "Log your first set to start stacking tonnage."
        }
    }

    fun buildMonthlyChallenges(
        monthVolumeKg: Double,
        monthWorkouts: Int,
        monthLoggedFoodDays: Int,
        weightUnit: WeightUnit = WeightUnit.KG
    ): List<MonthlyChallengeProgress> {
        val tonnageTarget = 40_000.0
        val workoutTarget = 12
        val foodTarget = 20
        val isLb = weightUnit == WeightUnit.LB
        val factor = if (isLb) 2.2046226218 else 1.0
        val unit = if (isLb) "lb" else "kg"
        return listOf(
            MonthlyChallengeProgress(
                title = "Volume Tonnage",
                currentLabel = "${(monthVolumeKg * factor).roundToInt()} $unit",
                targetLabel = "${(tonnageTarget * factor).roundToInt()} $unit",
                fraction = (monthVolumeKg / tonnageTarget).toFloat().coerceIn(0f, 1f),
                funComparison = relatableTonnageComparison(monthVolumeKg)
            ),
            MonthlyChallengeProgress(
                title = "Training Sessions",
                currentLabel = "$monthWorkouts",
                targetLabel = "$workoutTarget sessions",
                fraction = (monthWorkouts.toFloat() / workoutTarget).coerceIn(0f, 1f)
            ),
            MonthlyChallengeProgress(
                title = "Consistent Fuel Days",
                currentLabel = "$monthLoggedFoodDays",
                targetLabel = "$foodTarget days",
                fraction = (monthLoggedFoodDays.toFloat() / foodTarget).coerceIn(0f, 1f)
            )
        )
    }
}

@Composable
fun WeeklyStreakAndChallengesCard(
    activeDateKeys: Set<String>,
    periodVolumeKg: Double,
    periodSessions: Int,
    periodLoggedFoodDays: Int,
    topExerciseName: String?,
    today: LocalDate,
    modifier: Modifier = Modifier,
    weightUnit: WeightUnit = WeightUnit.KG
) {
    val streak = remember(activeDateKeys, today) {
        MotivationEngine.computeForgivingWeeklyStreak(activeDateKeys, today)
    }
    val challenges = remember(periodVolumeKg, periodSessions, periodLoggedFoodDays, weightUnit) {
        MotivationEngine.buildMonthlyChallenges(periodVolumeKg, periodSessions, periodLoggedFoodDays, weightUnit)
    }
    var showStory by rememberSaveable { mutableStateOf(false) }

    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("weekly_streak_challenges_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(inks.carbsInk.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.LocalFireDepartment, null, tint = inks.carbsInk, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text(
                            text = "${streak.currentWeeks}-Week Forgiving Streak",
                            style = MaterialTheme.typography.titleSmall.tabularNums().copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "${streak.activeDaysThisWeek}/${streak.weeklyGoalDays} active days this week · Rest days never break streaks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = inks.hydrationInk.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.AcUnit, null, tint = inks.hydrationInk, modifier = Modifier.size(14.dp))
                        Text(
                            text = "${streak.freezesAvailable}",
                            style = MaterialTheme.typography.labelMedium.tabularNums().copy(fontWeight = FontWeight.Bold),
                            color = inks.hydrationInk
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                challenges.forEach { ch ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(ch.title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                            Text(
                                text = "${ch.currentLabel} / ${ch.targetLabel}",
                                style = MaterialTheme.typography.labelSmall.tabularNums(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = { ch.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = if (ch.fraction >= 1f) inks.proteinInk else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        ch.funComparison?.let { comp ->
                            Text(
                                text = comp,
                                style = MaterialTheme.typography.labelSmall,
                                color = inks.proteinInk
                            )
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = { showStory = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .tactilePress(0.96f)
                    .testTag("open_monthly_story_wrapped_btn")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Story Wrapped")
            }
        }
    }

    if (showStory) {
        MonthlyStoryWrappedDialog(
            streak = streak,
            volumeKg = periodVolumeKg,
            sessions = periodSessions,
            loggedFoodDays = periodLoggedFoodDays,
            topExerciseName = topExerciseName,
            onDismiss = { showStory = false }
        )
    }
}

@Composable
fun MonthlyStoryWrappedDialog(
    streak: ForgivingWeeklyStreak,
    volumeKg: Double,
    sessions: Int,
    loggedFoodDays: Int,
    topExerciseName: String?,
    onDismiss: () -> Unit
) {
    var slide by rememberSaveable { mutableIntStateOf(0) }
    val totalSlides = 4

    val gradient = when (slide) {
        0 -> Brush.verticalGradient(listOf(Color(0xFF1A103D), Color(0xFF0A0D14)))
        1 -> Brush.verticalGradient(listOf(Color(0xFF0A2E25), Color(0xFF0A0D14)))
        2 -> Brush.verticalGradient(listOf(Color(0xFF331D08), Color(0xFF0A0D14)))
        else -> Brush.verticalGradient(listOf(Color(0xFF0B2239), Color(0xFF0A0D14)))
    }

    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient)
                .clickable {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    if (slide < totalSlides - 1) slide += 1 else onDismiss()
                }
                .padding(24.dp)
                .testTag("monthly_story_wrapped_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        repeat(totalSlides) { idx ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (idx <= slide) Color.White else Color.White.copy(alpha = 0.25f))
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RYNPACE WRAPPED",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close Story", tint = Color.White)
                        }
                    }
                }

                app.rynpace.github.ui.components.RynpaceTabAnimatedContent(
                    targetState = slide,
                    modifier = Modifier.fillMaxWidth(),
                    label = "wrapped_story_slide"
                ) { activeSlide ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = when (activeSlide) {
                            0 -> PlasmaMagenta
                            1 -> ProteinEmerald
                            2 -> CarbsAmber
                            else -> HydrationSky
                        },
                        modifier = Modifier.size(56.dp)
                    )
                    when (activeSlide) {
                        0 -> {
                            Text(
                                text = "${volumeKg.roundToInt()} kg",
                                style = MaterialTheme.typography.displayMedium.tabularNums().copy(fontWeight = FontWeight.Black),
                                color = Color.White
                            )
                            Text(
                                text = "Total Tonnage Moved",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Text(
                                text = MotivationEngine.relatableTonnageComparison(volumeKg),
                                style = MaterialTheme.typography.bodyLarge,
                                color = ProteinEmerald,
                                textAlign = TextAlign.Center
                            )
                        }
                        1 -> {
                            Text(
                                text = "${streak.currentWeeks} Weeks",
                                style = MaterialTheme.typography.displayMedium.tabularNums().copy(fontWeight = FontWeight.Black),
                                color = Color.White
                            )
                            Text(
                                text = "Forgiving Consistency Streak",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Text(
                                text = "$sessions training sessions completed with ${streak.freezesAvailable} streak freeze(s) banked.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.78f),
                                textAlign = TextAlign.Center
                            )
                        }
                        2 -> {
                            Text(
                                text = topExerciseName ?: "Your Foundation",
                                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black),
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Signature Movement",
                                style = MaterialTheme.typography.titleLarge,
                                color = CarbsAmber
                            )
                            Text(
                                text = "Keep stacking clean progressive overload every week.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.78f),
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {
                            Text(
                                text = "$loggedFoodDays Days",
                                style = MaterialTheme.typography.displayMedium.tabularNums().copy(fontWeight = FontWeight.Black),
                                color = Color.White
                            )
                            Text(
                                text = "Mindful Fuel Logging",
                                style = MaterialTheme.typography.titleLarge,
                                color = HydrationSky
                            )
                            Text(
                                text = "Training and nutrition unified in one private, offline-first home.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White.copy(alpha = 0.78f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                }

                Button(
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        if (slide < totalSlides - 1) slide += 1 else onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(if (slide < totalSlides - 1) "Next Slide (${slide + 1}/$totalSlides)" else "Done")
                }
            }
        }
    }
}

/**
 * Interactive Before/After split-screen comparison slider for local progress photos.
 */
@Composable
fun BeforeAfterPhotoSliderCard(
    photos: List<ProgressPhotoEntity>,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier
) {
    if (photos.size < 2) return
    val sorted = remember(photos) { photos.sortedBy { it.dateKey } }
    val before = sorted.first()
    val after = sorted.last()

    val beforeBitmap = remember(before.filePath) {
        runCatching {
            val f = File(before.filePath)
            if (f.isFile) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
        }.getOrNull()
    }
    val afterBitmap = remember(after.filePath) {
        runCatching {
            val f = File(after.filePath)
            if (f.isFile) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
        }.getOrNull()
    }
    if (beforeBitmap == null || afterBitmap == null) return

    var splitFraction by rememberSaveable { mutableFloatStateOf(0.5f) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("before_after_photo_slider_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Compare, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Before & After Compare", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    val beforeW = before.weightKg?.let { UnitFormatters.formatWeight(it, weightUnit) } ?: ""
                    val afterW = after.weightKg?.let { UnitFormatters.formatWeight(it, weightUnit) } ?: ""
                    Text(
                        text = "${before.dateKey} $beforeW  →  ${after.dateKey} $afterW",
                        style = MaterialTheme.typography.labelSmall.tabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                Image(
                    bitmap = afterBitmap,
                    contentDescription = "After photo ${after.dateKey}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Image(
                    bitmap = beforeBitmap,
                    contentDescription = "Before photo ${before.dateKey}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            clipRect(right = size.width * splitFraction) {
                                this@drawWithContent.drawContent()
                            }
                        }
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(2.dp)
                        .align(Alignment.CenterStart)
                        .padding(start = 0.dp)
                )
            }

            Slider(
                value = splitFraction,
                onValueChange = { splitFraction = it },
                valueRange = 0.05f..0.95f,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
