package app.rynpace.github.data.wellness

import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

enum class VitalTrendTone { OPTIMAL, WATCH, STRAIN }

data class VitalSignalTile(
    val title: String,
    val valueText: String,
    val baselineText: String,
    val tone: VitalTrendTone
)

data class SymptomRadarStatus(
    val level: String, // "Clear", "Minor Signs", "Elevated Strain"
    val tone: VitalTrendTone,
    val summary: String,
    val flaggedSignals: List<String>
)

data class VitalsAndStrainSummary(
    val dailyStrainScore: Double, // 0.0..21.0 (WHOOP-inspired logarithmic strain)
    val strainLabel: String,
    val sleepDebtHours7d: Double,
    val rhrBaselineBpm: Int?,
    val rhrDeltaBpm: Int?,
    val signals: List<VitalSignalTile>,
    val symptomRadar: SymptomRadarStatus
)

/**
 * Computes WHOOP / Oura / Samsung Health-inspired daily vitals against personal baselines,
 * logarithmic Daily Strain (0..21), 7-day Sleep Debt, and multi-signal Symptom Radar.
 */
object VitalsAndHealthInsightsEngine {

    fun computeVitalsSummary(
        biometrics: List<BiometricLogEntity>,
        readinessLogs: List<ReadinessLogEntity>,
        todaySteps: Int,
        workoutsTodayCount: Int,
        todaySleepHoursOverride: Double? = null,
        todayRhrOverride: Int? = null
    ): VitalsAndStrainSummary {
        val sortedBio = biometrics.sortedByDescending { it.dateKey }
        val sortedCheckIns = readinessLogs.sortedByDescending { it.dateKey }

        // 1. Resting Heart Rate vs 14-day personal baseline
        val rhrHistory = sortedBio.mapNotNull { it.restingHrBpm?.takeIf { hr -> hr in 35..130 } }
        val latestRhr = todayRhrOverride ?: rhrHistory.firstOrNull()
        val baselineRhrSamples = rhrHistory.drop(1).take(14).ifEmpty { rhrHistory.take(14) }
        val rhrBaseline = if (baselineRhrSamples.isNotEmpty()) baselineRhrSamples.average().roundToInt() else null
        val rhrDelta = if (latestRhr != null && rhrBaseline != null) latestRhr - rhrBaseline else null

        val rhrTone = when {
            rhrDelta == null -> VitalTrendTone.OPTIMAL
            rhrDelta >= 6 -> VitalTrendTone.STRAIN
            rhrDelta >= 3 -> VitalTrendTone.WATCH
            else -> VitalTrendTone.OPTIMAL
        }
        val rhrBaselineLabel = when {
            latestRhr == null -> "Sync watch or log RHR"
            rhrBaseline == null -> "Building baseline"
            rhrDelta == 0 -> "On baseline ($rhrBaseline bpm)"
            rhrDelta != null && rhrDelta > 0 -> "+$rhrDelta vs $rhrBaseline bpm"
            else -> "$rhrDelta vs $rhrBaseline bpm"
        }

        // 2. Sleep duration & 7-day Sleep Debt (target 7.5h / night)
        val sleepHistory = sortedBio.mapNotNull { it.sleepHours?.takeIf { h -> h in 1.0..16.0 } }
        val latestSleep = todaySleepHoursOverride ?: sleepHistory.firstOrNull()
        val recent7Sleep = sleepHistory.take(7)
        val sleepDebt = if (recent7Sleep.isNotEmpty()) {
            val rawDebt = recent7Sleep.sumOf { (7.5 - it).coerceAtLeast(0.0) }
            (rawDebt * 10.0).roundToInt() / 10.0
        } else 0.0

        val sleepTone = when {
            latestSleep == null -> VitalTrendTone.WATCH
            latestSleep < 6.0 -> VitalTrendTone.STRAIN
            latestSleep < 7.0 -> VitalTrendTone.WATCH
            else -> VitalTrendTone.OPTIMAL
        }
        val sleepValue = latestSleep?.let {
            val mins = (it * 60).roundToInt()
            "${mins / 60}h ${mins % 60}m"
        } ?: "—"
        val sleepBaselineLabel = when {
            latestSleep == null -> "No sleep logged"
            sleepDebt >= 3.0 -> "7d debt: ${sleepDebt}h (prioritize sleep)"
            sleepDebt > 0.5 -> "7d debt: ${sleepDebt}h"
            else -> "Well rested (0h debt)"
        }

        // 3. Soreness / Stress check-in signal
        val latestCheckIn = sortedCheckIns.firstOrNull()
        val soreness = latestCheckIn?.sorenessLevel
        val energy = latestCheckIn?.energyLevel
        val recoveryTone = when {
            soreness != null && soreness >= 4 -> VitalTrendTone.STRAIN
            energy != null && energy <= 2 -> VitalTrendTone.WATCH
            else -> VitalTrendTone.OPTIMAL
        }
        val recoveryValue = when {
            energy != null -> "Energy $energy/5"
            soreness != null -> "Soreness $soreness/5"
            else -> "Check in"
        }
        val recoveryBaseline = when {
            soreness != null && soreness >= 4 -> "High soreness — active recovery"
            soreness != null -> "Soreness $soreness/5"
            else -> "Tap to log how you feel"
        }

        // 4. WHOOP-style Logarithmic Daily Strain (0.0 .. 21.0)
        // Combines steps + workouts with diminishing returns like real cardiovascular strain.
        val loadPoints = (todaySteps.coerceAtLeast(0) / 1000.0) * 1.45 + workoutsTodayCount * 7.5
        val strain = if (loadPoints <= 0.1) {
            0.0
        } else {
            val raw = 4.9 * ln(1.0 + loadPoints * 1.8)
            (raw.coerceIn(0.0, 21.0) * 10.0).roundToInt() / 10.0
        }
        val strainLabel = when {
            strain >= 16.0 -> "All-Out"
            strain >= 12.0 -> "High"
            strain >= 7.0 -> "Moderate"
            strain > 0.0 -> "Light"
            else -> "Rest"
        }
        val strainTone = when {
            strain >= 17.5 -> VitalTrendTone.STRAIN
            strain >= 13.5 -> VitalTrendTone.WATCH
            else -> VitalTrendTone.OPTIMAL
        }

        val tiles = listOf(
            VitalSignalTile("Daily Strain", "$strain / 21", strainLabel, strainTone),
            VitalSignalTile("Sleep", sleepValue, sleepBaselineLabel, sleepTone),
            VitalSignalTile("Resting HR", latestRhr?.let { "$it bpm" } ?: "—", rhrBaselineLabel, rhrTone),
            VitalSignalTile("Body Feel", recoveryValue, recoveryBaseline, recoveryTone)
        )

        // 5. Oura / Samsung Health-inspired Multi-Signal Symptom & Overtraining Radar
        val flags = buildList {
            if (rhrDelta != null && rhrDelta >= 4) add("Resting HR +$rhrDelta bpm above baseline")
            if (latestSleep != null && latestSleep < 6.0) add("Short sleep (${sleepValue})")
            if (sleepDebt >= 4.0) add("${sleepDebt}h accumulated 7-day sleep debt")
            if (soreness != null && soreness >= 4) add("High muscle soreness ($soreness/5)")
            if (energy != null && energy <= 2) add("Low reported energy ($energy/5)")
        }

        val radar = when {
            flags.size >= 2 -> SymptomRadarStatus(
                level = "Elevated Strain",
                tone = VitalTrendTone.STRAIN,
                summary = "Multiple recovery signals are outside your personal baseline. Consider light movement, extra fluids, and an early bedtime.",
                flaggedSignals = flags
            )
            flags.size == 1 -> SymptomRadarStatus(
                level = "Minor Signs",
                tone = VitalTrendTone.WATCH,
                summary = "One recovery marker is slightly strained (${flags.first()}). Pace intensity thoughtfully today.",
                flaggedSignals = flags
            )
            else -> SymptomRadarStatus(
                level = "Clear",
                tone = VitalTrendTone.OPTIMAL,
                summary = "Your vitals and recovery markers are inside your normal personal range.",
                flaggedSignals = emptyList()
            )
        }

        return VitalsAndStrainSummary(
            dailyStrainScore = strain,
            strainLabel = strainLabel,
            sleepDebtHours7d = sleepDebt,
            rhrBaselineBpm = rhrBaseline,
            rhrDeltaBpm = rhrDelta,
            signals = tiles,
            symptomRadar = radar
        )
    }
}
