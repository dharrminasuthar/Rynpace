package app.rynpace.github.ui.wellness

import app.rynpace.github.ui.confirmRemoval
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.AcwrZone
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CycleGuidanceSnapshot
import app.rynpace.github.data.CyclePhase
import app.rynpace.github.data.HybridLoadReport
import app.rynpace.github.data.RootCauseDiagnostic
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.ui.components.FitnessTerm
import app.rynpace.github.ui.components.GlossaryTermHelpButton
import app.rynpace.github.ui.components.ObsidianHeroCard
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroObsidianMid
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ObsidianDockBg
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.SleepViolet
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun StreakRecoveryPauseBanner(
    reason: String,
    untilDateKey: String,
    onResumeNormal: () -> Unit
) {
    val sleepInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.sleepInk
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("streak_pause_banner"),
        shape = RoundedCornerShape(22.dp),
        color = sleepInk.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, sleepInk.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PauseCircle,
                contentDescription = null,
                tint = sleepInk,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "STREAK PROTECTED • $reason",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = sleepInk
                )
                Text(
                    text = "Guilt-free recovery active through $untilDateKey. Rest without losing momentum.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            TextButton(
                onClick = onResumeNormal,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Resume", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun HybridLoadAcwrCard(
    report: HybridLoadReport,
    isStreakPaused: Boolean,
    onOpenRecoveryPause: () -> Unit
) {
    val zoneColor = when (report.zone) {
        AcwrZone.SWEET_SPOT -> PlasmaMagenta
        AcwrZone.BUILDING -> HydrationSky
        AcwrZone.CAUTION -> CarbsAmber
        AcwrZone.OVERREACH -> FatRose
    }

    ObsidianHeroCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hybrid_load_acwr_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = zoneColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ACUTE:CHRONIC WORKLOAD RATIO (ACWR)",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.0.sp
                            ),
                            color = zoneColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = report.zone.label,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = HeroTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    GlossaryTermHelpButton(term = FitnessTerm.ACWR)
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = zoneColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, zoneColor.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = String.format(Locale.US, "%.2fx", report.acwr),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = TelemetryMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = zoneColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LoadMiniChip("Strength 7d", "${report.strength7dLoad.roundToInt()} AU", PlasmaMagenta, Modifier.weight(1f))
                LoadMiniChip("Cardio 7d", "${report.cardio7dLoad.roundToInt()} AU", HydrationSky, Modifier.weight(1f))
                LoadMiniChip("4-Wk Baseline", "${report.chronicWeeklyAvgLoad.roundToInt()} AU", HeroTextSecondary, Modifier.weight(1f))
            }

            Text(
                text = report.zone.guidance,
                style = MaterialTheme.typography.bodySmall,
                color = HeroTextSecondary
            )

            report.interferenceWarning?.let { warning ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CarbsAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, CarbsAmber.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = CarbsAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = warning,
                            style = MaterialTheme.typography.bodySmall,
                            color = HeroTextPrimary
                        )
                    }
                }
            }

            if (!isStreakPaused) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = report.permissionToRestMessage ?: "Need a guilt-free rest, travel, or deload day?",
                        style = MaterialTheme.typography.labelSmall,
                        color = HeroTextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = onOpenRecoveryPause,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("open_recovery_pause_btn")
                    ) {
                        Text(
                            text = "Pause Streak",
                            color = PlasmaMagenta,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadMiniChip(label: String, value: String, accent: Color, modifier: Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianDockBg,
        border = BorderStroke(1.dp, HeroBorderRim)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = TelemetryMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = HeroTextSecondary
            )
        }
    }
}

@Composable
internal fun RootCauseDiagnosticCard(
    diagnostics: List<RootCauseDiagnostic>
) {
    if (diagnostics.isEmpty()) return
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("root_cause_diagnostic_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "CROSS-DOMAIN DIAGNOSTICS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Connecting Sleep, Load & Fuel",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            diagnostics.take(3).forEach { diag ->
                val accent = when (diag.severity) {
                    "Caution" -> PlasmaIce
                    "Positive" -> ProteinEmerald
                    else -> HydrationSky
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = accent.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = diag.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = diag.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun InjuryPainBodyMapCard(
    injuries: List<InjuryPainLogEntity>,
    onAddPainClick: () -> Unit,
    onResolveInjury: (Long) -> Unit,
    onDeleteInjury: (Long) -> Unit
) {
    val active = injuries.filter { it.active }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("injury_pain_body_map_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                    Icon(
                        imageVector = Icons.Default.HealthAndSafety,
                        contentDescription = null,
                        tint = PlasmaIce,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "PAIN MAP & PT PRE-HAB",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = PlasmaIce
                        )
                        Text(
                            text = "Injury-Aware Exercise Swapper",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onAddPainClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("log_pain_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Log Pain")
                }
            }

            if (active.isEmpty()) {
                Text(
                    text = "No active joint pain logged. If anything feels tight or tweaked, log it here and live workouts will automatically suggest joint-safe swaps and 5-min PT pre-hab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                active.forEach { injury ->
                    val preHab = UnifiedFitnessIntelligence.buildSwapSuggestion(
                        region = injury.bodyRegion,
                        painScale = injury.painScale,
                        side = injury.side
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = PlasmaIce.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, PlasmaIce.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${injury.bodyRegion} (${injury.side}) • ${injury.painScale}/10 ${injury.painType}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    if (injury.notes.isNotBlank()) {
                                        Text(
                                            text = injury.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { onResolveInjury(injury.id) }) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Mark injury resolved",
                                        tint = ProteinEmerald
                                    )
                                }
                                IconButton(onClick = confirmRemoval(injury.id, "${injury.bodyRegion} pain log · ${injury.dateKey}") { onDeleteInjury(injury.id) }) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete injury log",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = "PT Pre-Hab • ${preHab.preHabRoutineTitle}:",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = PlasmaIce
                            )
                            preHab.preHabSteps.forEach { step ->
                                Text(
                                    text = "• $step",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CycleSyncedTrainingCard(
    cycleEnabled: Boolean,
    guidance: CycleGuidanceSnapshot?,
    onEnableCycleMode: () -> Unit,
    onCheckInClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cycle_synced_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, SleepViolet.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Icon(
                        imageVector = Icons.Default.NightlightRound,
                        contentDescription = null,
                        tint = SleepViolet,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "CYCLE-SYNCED PHYSIOLOGY",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = SleepViolet
                        )
                        Text(
                            text = guidance?.let { "${it.phase.label} • Day ${it.dayOfCycle}/${it.cycleLengthDays}" }
                                ?: "Hormonal Phase & Training Context",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                if (cycleEnabled) {
                    FilledTonalButton(
                        onClick = onCheckInClick,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cycle_checkin_button")
                    ) {
                        Text("Check In")
                    }
                }
            }

            if (!cycleEnabled) {
                Text(
                    text = "Optional female physiology mode adapts training intensity nudges, symptom tracking, and luteal calorie context without breaking streaks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onEnableCycleMode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("enable_cycle_mode_button")
                ) {
                    Text("Enable Cycle-Synced Mode")
                }
            } else if (guidance == null) {
                Text(
                    text = "Log your last period start date or current phase to unlock phase-synced intensity and fueling guidance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Train: ${guidance.phase.trainingGuidance}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Fuel: ${guidance.phase.nutritionGuidance}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (guidance.recentSymptoms.isNotEmpty()) {
                    Text(
                        text = "Logged Symptoms: ${guidance.recentSymptoms.joinToString(" • ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SleepViolet
                    )
                }
            }
        }
    }
}

data class MobilityRomSeriesKey(
    val jointMetric: String,
    val side: String,
    val unit: String
)

data class MobilityRomSeriesSummary(
    val key: MobilityRomSeriesKey,
    val latest: MobilityRomLogEntity,
    val previous: MobilityRomLogEntity?,
    val delta: Double?,
    val entriesDescending: List<MobilityRomLogEntity>
)

/**
 * Groups mobility ROM logs by (jointMetric, normalized side, normalized unit) so Left, Right,
 * Bilateral, unknown legacy sides, and incompatible units are never compared against one another (#116).
 */
object MobilityRomSeriesAnalyzer {
    fun normalizeSide(rawSide: String): String {
        val trimmed = rawSide.trim()
        if (trimmed.isBlank()) return "Unspecified"
        return when (trimmed.lowercase(Locale.US)) {
            "left", "l" -> "Left"
            "right", "r" -> "Right"
            "both", "bilateral", "b" -> "Bilateral"
            else -> trimmed
        }
    }

    fun normalizeUnit(rawUnit: String): String {
        val trimmed = rawUnit.trim().lowercase(Locale.US)
        return when (trimmed) {
            "", "unit" -> "unit"
            "deg", "°", "degree", "degrees" -> "deg"
            "cm", "centimeter", "centimeters" -> "cm"
            "in", "inch", "inches" -> "in"
            "score", "pts", "points" -> "score"
            else -> trimmed
        }
    }

    private fun sideSortOrder(side: String): Int = when (side) {
        "Left" -> 0
        "Right" -> 1
        "Bilateral" -> 2
        "Unspecified" -> 3
        else -> 4
    }

    fun buildSeriesSummaries(romLogs: List<MobilityRomLogEntity>): List<MobilityRomSeriesSummary> {
        return romLogs
            .groupBy { entry ->
                MobilityRomSeriesKey(
                    jointMetric = entry.jointMetric.trim(),
                    side = normalizeSide(entry.side),
                    unit = normalizeUnit(entry.unit)
                )
            }
            .map { (key, entries) ->
                val sorted = entries.sortedWith(
                    compareByDescending<MobilityRomLogEntity> { it.dateKey }
                        .thenByDescending { it.createdAtEpochMs }
                        .thenByDescending { it.id }
                )
                val latest = sorted.first()
                val previous = sorted.getOrNull(1)
                MobilityRomSeriesSummary(
                    key = key,
                    latest = latest,
                    previous = previous,
                    delta = previous?.let { latest.scoreValue - it.scoreValue },
                    entriesDescending = sorted
                )
            }
            .sortedWith(
                compareBy<MobilityRomSeriesSummary> { it.key.jointMetric.lowercase(Locale.US) }
                    .thenBy { sideSortOrder(it.key.side) }
                    .thenBy { it.key.side.lowercase(Locale.US) }
                    .thenBy { it.key.unit }
            )
    }

    fun formatDelta(delta: Double?, unit: String): String {
        if (delta == null) return ""
        val sign = if (delta >= 0.0) "+" else ""
        return " ($sign${String.format(Locale.US, "%.1f", delta)} $unit)"
    }
}

@Composable
internal fun MobilityRomTrackerCard(
    romLogs: List<MobilityRomLogEntity>,
    onAddRomClick: () -> Unit,
    onDeleteRom: (Long) -> Unit
) {
    val seriesSummaries = remember(romLogs) {
        MobilityRomSeriesAnalyzer.buildSeriesSummaries(romLogs)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mobility_rom_tracker_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Icon(
                        imageVector = Icons.Default.AccessibilityNew,
                        contentDescription = null,
                        tint = HydrationSky,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "LONGEVITY & RANGE OF MOTION (ROM)",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = HydrationSky
                        )
                        Text(
                            text = "Range of Motion Milestones",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    GlossaryTermHelpButton(term = FitnessTerm.ROM)
                }
                FilledTonalButton(
                    onClick = onAddRomClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("log_rom_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Log ROM")
                }
            }

            if (seriesSummaries.isEmpty()) {
                Text(
                    text = "Track ankle dorsiflexion, hip internal rotation, or overhead shoulder flexion over time—just like strength PRs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                seriesSummaries.forEach { summary ->
                    val latest = summary.latest
                    val deltaText = MobilityRomSeriesAnalyzer.formatDelta(summary.delta, summary.key.unit)
                    val scoreFormatted = String.format(Locale.US, "%.1f", latest.scoreValue).removeSuffix(".0")
                    val rowTag = "rom_series_${summary.key.jointMetric}_${summary.key.side}_${summary.key.unit}"
                        .lowercase(Locale.US)
                        .replace(" ", "_")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag(rowTag),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = summary.key.jointMetric,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = HydrationSky.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = summary.key.side,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = HydrationSky,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "$scoreFormatted ${summary.key.unit}$deltaText • ${latest.dateKey}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                color = HydrationSky
                            )
                        }
                        IconButton(
                            onClick = confirmRemoval(latest.id, "${latest.jointMetric} · ${latest.dateKey}") { onDeleteRom(latest.id) },
                            modifier = Modifier.testTag("delete_rom_${latest.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete ${summary.key.jointMetric} (${summary.key.side}) entry",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LogInjuryPainDialog(
    onDismiss: () -> Unit,
    onSave: (region: String, side: String, painScale: Int, painType: String, notes: String) -> Unit
) {
    var selectedRegion by remember { mutableStateOf(UnifiedFitnessIntelligence.INJURY_BODY_REGIONS.first()) }
    var selectedSide by remember { mutableStateOf("Left") }
    var painScale by remember { mutableFloatStateOf(4f) }
    var selectedType by remember { mutableStateOf("Dull Ache") }
    var notes by remember { mutableStateOf("") }

    app.rynpace.github.ui.ScrollableFormDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Joint Pain / Discomfort") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Body Region", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UnifiedFitnessIntelligence.INJURY_BODY_REGIONS.forEach { region ->
                        FilterChip(
                            selected = selectedRegion == region,
                            onClick = { selectedRegion = region },
                            label = { Text(region) }
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Left", "Right", "Both").forEach { side ->
                        FilterChip(
                            selected = selectedSide == side,
                            onClick = { selectedSide = side },
                            label = { Text(side) }
                        )
                    }
                }
                Text(
                    text = "Pain Severity: ${painScale.roundToInt()} / 10",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = painScale,
                    onValueChange = { painScale = it },
                    valueRange = 1f..10f,
                    steps = 8
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UnifiedFitnessIntelligence.PAIN_TYPES.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Trigger movement (optional)") },
                    placeholder = { Text("e.g., Bottom of back squat") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("injury_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedRegion, selectedSide, painScale.roundToInt(), selectedType, notes) },
                modifier = Modifier.testTag("save_pain_log_button")
            ) {
                Text("Save Flag")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CycleCheckInDialog(
    onDismiss: () -> Unit,
    onSave: (isPeriodStart: Boolean, phaseOverride: String, symptoms: List<String>, energyMood: Int, notes: String) -> Unit
) {
    var isPeriodStart by remember { mutableStateOf(false) }
    var selectedPhase by remember { mutableStateOf("") }
    var selectedSymptoms by remember { mutableStateOf(setOf<String>()) }
    var energyMood by rememberSaveable { mutableIntStateOf(0) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(0.92f),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Cycle & Symptom Check-In") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = isPeriodStart,
                    onClick = { isPeriodStart = !isPeriodStart },
                    label = { Text("Mark Today as Day 1 (Period Start)") }
                )
                Text("Phase Override (optional)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CyclePhase.entries.forEach { phase ->
                        FilterChip(
                            selected = selectedPhase == phase.key,
                            onClick = { selectedPhase = if (selectedPhase == phase.key) "" else phase.key },
                            label = { Text(phase.label.removeSuffix(" Phase")) }
                        )
                    }
                }
                Text("Symptoms & Feel", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UnifiedFitnessIntelligence.CYCLE_SYMPTOMS.forEach { symptom ->
                        val active = symptom in selectedSymptoms
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedSymptoms = if (active) selectedSymptoms - symptom else selectedSymptoms + symptom
                            },
                            label = { Text(symptom) }
                        )
                    }
                }
                Text("Energy and mood (optional)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Unrecorded", "1 Very low", "2 Low", "3 Neutral", "4 Good", "5 Great")
                        .forEachIndexed { value, label ->
                            FilterChip(
                                selected = energyMood == value,
                                onClick = { energyMood = value },
                                label = { Text(label) },
                                modifier = Modifier.testTag("cycle_energy_$value")
                            )
                        }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(isPeriodStart, selectedPhase, selectedSymptoms.toList(), energyMood, notes)
                }
            ) {
                Text("Save Check-In")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LogMobilityRomDialog(
    onDismiss: () -> Unit,
    onSave: (metric: String, score: Double, unit: String, side: String, notes: String) -> Unit
) {
    var selectedPresetIdx by remember { mutableIntStateOf(0) }
    var scoreText by remember { mutableStateOf("12.0") }
    var side by remember { mutableStateOf("Both") }
    var notes by remember { mutableStateOf("") }
    val preset = UnifiedFitnessIntelligence.MOBILITY_ROM_PRESETS[selectedPresetIdx]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Mobility ROM Milestone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UnifiedFitnessIntelligence.MOBILITY_ROM_PRESETS.forEachIndexed { idx, item ->
                        FilterChip(
                            selected = selectedPresetIdx == idx,
                            onClick = { selectedPresetIdx = idx },
                            label = { Text(item.first) }
                        )
                    }
                }
                Text(
                    text = "Test: ${preset.third} (${preset.second})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = scoreText,
                    onValueChange = { scoreText = it },
                    label = { Text("Measurement (${preset.second})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Left", "Right", "Bilateral").forEach { s ->
                        FilterChip(
                            selected = side == s || (s == "Bilateral" && side.equals("Both", ignoreCase = true)),
                            onClick = { side = s },
                            label = { Text(s) },
                            modifier = Modifier.testTag("rom_side_chip_${s.lowercase(Locale.US)}")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = scoreText.trim().replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@Button
                    onSave(preset.first, value, preset.second, MobilityRomSeriesAnalyzer.normalizeSide(side), notes)
                },
                modifier = Modifier.testTag("save_rom_button")
            ) {
                Text("Save ROM")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StreakRecoveryPauseDialog(
    onDismiss: () -> Unit,
    onActivatePause: (reason: String, days: Int) -> Unit
) {
    var selectedReason by remember { mutableStateOf("Rest & Deload") }
    var pauseDays by remember { mutableIntStateOf(3) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guilt-Free Streak Pause") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Life, illness, travel, or planned deloads shouldn't punish your streak. Pick a reason and duration:",
                    style = MaterialTheme.typography.bodySmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Rest & Deload", "Illness", "Injury Recovery", "Travel").forEach { reason ->
                        FilterChip(
                            selected = selectedReason == reason,
                            onClick = { selectedReason = reason },
                            label = { Text(reason) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 5, 7).forEach { days ->
                        FilterChip(
                            selected = pauseDays == days,
                            onClick = { pauseDays = days },
                            label = { Text("${days}d") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onActivatePause(selectedReason, pauseDays) },
                modifier = Modifier.testTag("confirm_streak_pause_btn")
            ) {
                Text("Protect Streak")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
