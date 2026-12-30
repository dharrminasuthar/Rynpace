package app.rynpace.github.ui.progress
import app.rynpace.github.data.local.completeEnergy

import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.*
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.nutrition.IntakeEvidence
import app.rynpace.github.ui.nutrition.evidence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Saved date keys are local calendar dates. Do not shift them again using UTC offsets. */
internal data class StatsPeriod(val first: LocalDate, val last: LocalDate, val zone: ZoneId = ZoneId.systemDefault()) {
    val count = ChronoUnit.DAYS.between(first, last).toInt() + 1
    init { require(count in 1..3660) }
    val days = List(count) { first.plusDays(it.toLong()).toString() }
    val previous get() = StatsPeriod(first.minusDays(count.toLong()), first.minusDays(1), zone)
    operator fun contains(date: String) = date >= days.first() && date <= days.last()
    override fun toString() = "$first – $last"
    companion object {
        fun ending(end: LocalDate, length: Int) = StatsPeriod(
            if (length == 365) end.plusDays(1).minusYears(1) else end.minusDays(length - 1L), end
        )
    }
}

internal enum class Stat(val title: String, val suffix: String = "", val field: String? = null) {
    STEPS("Steps", "steps"), SLEEP("Sleep", "h"), RHR("Resting HR", "bpm"),
    READINESS("Readiness", "/100"), SORENESS("Soreness", "/5"),
    VOLUME("Volume"), MAX("Est. 1RM"), LOAD("Best weight"), SETS("Sets", "sets"), REPS("Best reps", "reps"),
    DISTANCE("Distance"), TIME("Time"), PACE("Pace"), HEART("Heart rate", "bpm"),
    WEIGHT("Weight"), FAT_PCT("Body fat", "%"), WAIST("Waist"), CHEST("Chest"),
    ARMS("Arms"), THIGHS("Thighs"), SHOULDERS("Shoulders"),
    ENERGY("Calories", "kcal", "calories"), PROTEIN("Protein", "g", "protein"),
    CARBS("Carbs", "g", "carbs"), FAT("Fat", "g", "fat"), WATER("Water"),
    FIBER("Fiber", "g", "fiber"), SUGAR("Sugar", "g", "sugar"), SAT("Saturated fat", "g", "satFat"),
    SODIUM("Sodium", "mg", "sodium"), A("Vitamin A", "µg", "vitaminA"),
    C("Vitamin C", "mg", "vitaminC"), D("Vitamin D", "µg", "vitaminD"),
    B12("Vitamin B12", "µg", "vitaminB12"), CALCIUM("Calcium", "mg", "calcium"),
    IRON("Iron", "mg", "iron"), POTASSIUM("Potassium", "mg", "potassium"),
    MAGNESIUM("Magnesium", "mg", "magnesium"), ZINC("Zinc", "mg", "zinc");

    fun goal(p: UserPreferences, profile: NutritionProfileEntity?, steps: Int): Double? = when (this) {
        STEPS -> steps.toDouble()
        WEIGHT -> p.goalWeightKg?.takeUnless { p.hideWeightGoal }
        WAIST -> p.waistMilestoneCm
        ENERGY -> profile?.calorieTarget?.toDouble()
        PROTEIN -> profile?.proteinTargetG?.toDouble()
        CARBS -> profile?.carbsTargetG?.toDouble()
        FAT -> profile?.fatTargetG?.toDouble()
        WATER -> profile?.waterTargetMl?.toDouble()
        else -> null
    }?.takeIf { it > 0 }

    fun display(value: Double, p: UserPreferences): Double = when (this) {
        WEIGHT, MAX, VOLUME, LOAD -> UnitFormatters.kgToDisplay(value, p.weightUnit)
        WAIST, CHEST, ARMS, THIGHS, SHOULDERS -> UnitFormatters.cmToDisplay(value, p.lengthUnit)
        DISTANCE -> UnitFormatters.kmToDisplay(value, p.distanceUnit)
        PACE -> value / UnitFormatters.kmToDisplay(1.0, p.distanceUnit)
        WATER -> value * UnitFormatters.mlToDisplay(1000, p.waterUnit) / 1000
        else -> value
    }

    fun format(value: Double?, p: UserPreferences) = value?.let { formatDisplay(display(it, p), p) } ?: "—"
    fun formatDisplay(value: Double, p: UserPreferences): String {
        if (this == TIME || this == PACE) {
            val s = kotlin.math.abs(value).roundToInt()
            val clock = String.format(Locale.US, "%d:%02d", s / 60, s % 60)
            return (if (value < 0) "−" else "") + clock + if (this == TIME) " min" else " /${p.distanceUnit.label}"
        }
        val unit = when (this) {
            WEIGHT, MAX, VOLUME, LOAD -> p.weightUnit.label
            WAIST, CHEST, ARMS, THIGHS, SHOULDERS -> p.lengthUnit.label
            DISTANCE -> p.distanceUnit.label
            WATER -> p.waterUnit.label
            else -> suffix
        }
        return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.') + " " + unit
    }

    fun nutrient(row: FoodLogEntity): Double? {
        val key = field ?: return null
        if (key in row.missingFields.orEmpty().split(',')) return null
        // A missing weight does not invalidate explicitly entered portion totals.
        // Historical calorie-only rows had no field evidence.
        if (this != ENERGY && row.isCalorieOnly && row.missingFields.isNullOrBlank()) return null
        if (this >= FIBER && evidence(listOf(row), key) == IntakeEvidence.UNKNOWN) return null
        return when (this) {
            ENERGY -> row.calories
            PROTEIN -> row.proteinG
            CARBS -> row.carbsG
            FAT -> row.fatG
            FIBER -> row.fiberG
            SUGAR -> row.sugarG
            SAT -> row.satFatG
            SODIUM -> row.sodiumMg
            A -> row.vitaminAMcg
            C -> row.vitaminCMg
            D -> row.vitaminDMcg
            B12 -> row.vitaminB12Mcg
            CALCIUM -> row.calciumMg
            IRON -> row.ironMg
            POTASSIUM -> row.potassiumMg
            MAGNESIUM -> row.magnesiumMg
            ZINC -> row.zincMg
            else -> null
        }
    }
}

internal enum class StatsPage(val title: String, val metrics: List<Stat>) {
    OVERVIEW("Overview", listOf(Stat.STEPS, Stat.SLEEP, Stat.WEIGHT, Stat.ENERGY, Stat.VOLUME)),
    STRENGTH("Strength", Stat.entries.slice(Stat.VOLUME.ordinal..Stat.REPS.ordinal)),
    CARDIO("Cardio", Stat.entries.slice(Stat.DISTANCE.ordinal..Stat.HEART.ordinal)),
    BODY("Body", Stat.entries.slice(Stat.WEIGHT.ordinal..Stat.SHOULDERS.ordinal)),
    RECOVERY("Recovery", listOf(Stat.SLEEP, Stat.RHR, Stat.READINESS, Stat.SORENESS, Stat.STEPS, Stat.VOLUME, Stat.MAX)),
    NUTRITION("Nutrition", Stat.entries.drop(Stat.ENERGY.ordinal))
}

internal val WorkoutSessionWithSets.working get() = sets.filter(UnifiedFitnessIntelligence::isCompletedWorkingSet)
internal val WorkoutSessionWithSets.volume get() = working.sumOf { it.reps * it.weightKg }
internal val WorkoutSetEntity.maximum get() = CoreMetricDomain.estimateOneRepMaxKg(weightKg, reps)
internal val CardioSessionEntity.seconds get() = elapsedSeconds?.takeIf { it > 0 }?.toDouble() ?: durationMinutes * 60.0
internal val CardioSessionEntity.pace get() = distanceKm.takeIf { it > 0 && seconds > 0 }?.let { seconds / it }

internal fun CardioSessionEntity.splits(p: UserPreferences): List<String> {
    var prevSeconds = 0
    var prevKm = 0.0
    val result = mutableListOf<String>()
    for (lap in splitTimeline?.split('|') ?: return emptyList()) {
        val pair = lap.split(',')
        if (pair.size != 2) return emptyList()
        val time = pair[0].toIntOrNull() ?: return emptyList()
        val km = pair[1].toDoubleOrNull() ?: return emptyList()
        if (time <= prevSeconds || time > seconds || !km.isFinite() || km <= prevKm || km > distanceKm + 1e-5) return emptyList()
        val duration = (time - prevSeconds).toDouble()
        val distance = km - prevKm
        result += "Split ${result.size + 1} · ${Stat.DISTANCE.format(distance, p)} · ${Stat.TIME.format(duration, p)} · ${Stat.PACE.format(duration / distance, p)}"
        prevSeconds = time
        prevKm = km
    }
    return result
}

internal data class Reading(
    val date: String, val key: String, val value: Double?, val sources: List<String> = emptyList(),
    val missing: Int = 0, val logs: Int = 1, val weight: Double = 1.0
)

internal data class Trend(val period: StatsPeriod, val stat: Stat, val rows: List<Reading>) {
    val known = rows.filter { it.value != null }
    val covered = known.distinctBy { it.date }.size
    val partial = rows.count { it.missing > 0 }
    private val measured = if (stat.field != null) known.filter { it.missing == 0 } else known
    val average = measured.sumOf { it.weight }.takeIf { it > 0 }?.let { total ->
        measured.sumOf { (it.value ?: 0.0) * it.weight } / total
    }
    val logCount = known.sumOf { it.logs }
    val byDay = rows.groupBy { it.date }
    val timeline = period.days.flatMap { day -> byDay[day] ?: listOf(Reading(day, "gap:$day", null, logs = 0)) }
    fun points(p: UserPreferences) = timeline.map {
        ChartPoint(CoreMetricDomain.shortDateLabel(it.date), stat.display(it.value ?: 0.0, p).toFloat(), it.key, it.value != null)
    }
}

internal data class StatsData(
    val period: StatsPeriod,
    val workouts: List<WorkoutSessionWithSets> = emptyList(),
    val cardio: List<CardioSessionEntity> = emptyList(),
    val body: List<BiometricLogEntity> = emptyList(),
    val steps: List<DailyStepEntity> = emptyList(),
    val readiness: List<ReadinessLogEntity> = emptyList(),
    val water: List<HydrationLogEntity> = emptyList(),
    val foods: List<FoodLogEntity> = emptyList(),
    val profile: NutritionProfileEntity? = null
) {
    val sessions = workouts.filter { it.session.dateKey in period }
    val measurements = body.filter { it.dateKey in period }
    val exercises = workouts.flatMap { it.working }.map { it.exerciseName }.distinct().sorted()
    val activities = cardio.map { it.activityType }.distinct().sorted()
    val workingSets = sessions.flatMap { it.working }
    val records = workingSets.groupBy { it.exerciseName }.map { (name, sets) ->
        ExercisePrRecord(name, sets.maxOf { it.maximum }, sets.maxOf { it.weightKg }, sets.maxOf { it.reps })
    }.sortedByDescending { it.bestEstimated1RmKg }
    val meals = foods.filter { it.dateKey in period }
    val intake = meals.groupBy { it.dateKey }.values.mapNotNull { it.completeEnergy() }.average().takeIf { it.isFinite() }
    val fluid = water.filter { it.dateKey in period }.sumOf { it.amountMl }.takeIf { it > 0 }
    val incomplete = meals.count { row ->
        Stat.entries.any { it.field != null && it.nutrient(row) == null }
    }

    fun trend(metric: Stat, prefs: UserPreferences, exercise: String?, activity: String?, range: StatsPeriod = period): Trend {
        val rows = when (metric) {
            Stat.STEPS -> steps.filter { it.dateKey in range }.map {
                Reading(it.dateKey, it.dateKey, it.steps.toDouble(), listOf(stepLabel(it, prefs.dailyStepGoal)))
            }
            Stat.READINESS, Stat.SORENESS -> readiness.filter { it.dateKey in range }.map {
                Reading(it.dateKey, it.dateKey, if (metric == Stat.READINESS) it.readinessScore.toDouble()
                    else it.sorenessLevel.toDouble(), listOf(
                    "Daily check-in · sleep quality ${it.sleepQuality}/5 · energy ${it.energyLevel}/5 · soreness ${it.sorenessLevel}/5 · stress ${it.stressLevel}/5"
                ))
            }
            Stat.VOLUME, Stat.MAX, Stat.LOAD, Stat.SETS, Stat.REPS -> workouts.mapNotNull { w ->
                val s = w.session
                if (s.dateKey !in range) return@mapNotNull null
                val sets = if (metric == Stat.VOLUME || metric == Stat.SETS) w.working
                    else w.working.filter { it.exerciseName == exercise }
                if (sets.isEmpty() && metric != Stat.VOLUME && metric != Stat.SETS) return@mapNotNull null
                val v = when (metric) {
                    Stat.VOLUME -> w.volume
                    Stat.SETS -> sets.size.toDouble()
                    Stat.MAX -> sets.maxOf { it.maximum }.takeIf { it > 0 }
                    Stat.LOAD -> sets.maxOf { it.weightKg }
                    else -> sets.maxOf { it.reps }.toDouble()
                }
                Reading(s.dateKey, "work:${s.id}", v, listOf(
                    "${s.title} #${s.id} · ${s.durationSourceLabel()} · ${s.durationMinutes} min"
                ) + sets.sortedBy { it.setOrder }.map {
                    "${it.exerciseName} · ${Stat.LOAD.format(it.weightKg, prefs)} × ${it.reps} · ${it.setType}"
                })
            }
            Stat.DISTANCE, Stat.TIME, Stat.PACE, Stat.HEART -> cardio.filter {
                it.activityType == activity && it.dateKey in range
            }.map { c ->
                val v = when (metric) {
                    Stat.TIME -> c.seconds.takeIf { it > 0 }
                    Stat.HEART -> c.avgHeartRateBpm?.takeIf { it > 0 }?.toDouble()
                    Stat.DISTANCE -> c.distanceKm.takeIf { it > 0 }
                    else -> c.pace
                }
                val source = if (c.elapsedSeconds != null) "Timer · manual distance" else "Manual or imported · minute precision"
                Reading(c.dateKey, "cardio:${c.id}", v, listOf(
                    "${c.activityType} #${c.id} · $source",
                    "${Stat.TIME.format(c.seconds, prefs)} · ${Stat.DISTANCE.format(c.distanceKm.takeIf { it > 0 }, prefs)} · ${Stat.PACE.format(c.pace, prefs)} · ${Stat.HEART.format(c.avgHeartRateBpm?.toDouble(), prefs)}"
                ) + c.splits(prefs).ifEmpty { listOf("No recorded splits") },
                    weight = when (metric) {
                        Stat.PACE -> c.distanceKm
                        Stat.HEART -> c.seconds
                        else -> 1.0
                    })
            }
            Stat.WATER -> water.filter { it.dateKey in range }.groupBy { it.dateKey }.map { (date, items) ->
                Reading(date, date, items.sumOf { it.amountMl.toDouble() }, items.map {
                    "Water #${it.id} · ${it.timeLabel} · ${metric.format(it.amountMl.toDouble(), prefs)}"
                }, logs = items.size)
            }
            else -> if (metric.field != null) {
                foods.filter { it.dateKey in range }.groupBy { it.dateKey }.map { (date, items) ->
                    val values = items.map { it to metric.nutrient(it) }.sortedByDescending { it.second }
                    val known = values.mapNotNull { it.second }
                    Reading(date, date, known.takeIf { it.isNotEmpty() }?.sum(), values.map { (food, v) ->
                        "${food.mealSlot} · ${food.name} #${food.id} · ${v?.let { metric.format(it, prefs) } ?: "Label missing"} · ${food.labelSource ?: "Diary"}"
                    }, items.size - known.size, known.size)
                }
            } else body.mapNotNull { b ->
                if (b.dateKey !in range) return@mapNotNull null
                val value = when (metric) {
                    Stat.SLEEP -> b.sleepHours
                    Stat.RHR -> b.restingHrBpm?.toDouble()
                    Stat.WEIGHT -> b.weightKg
                    Stat.FAT_PCT -> b.bodyFatPct
                    Stat.WAIST -> b.waistCm
                    Stat.CHEST -> b.chestCm
                    Stat.ARMS -> b.armsCm
                    Stat.THIGHS -> b.thighsCm
                    Stat.SHOULDERS -> b.shouldersCm
                    else -> null
                } ?: return@mapNotNull null
                val time = b.recordedAtEpochMs.takeIf { it > 0 }?.let {
                    java.time.Instant.ofEpochMilli(it).atZone(range.zone).toLocalTime().withNano(0).toString()
                }.orEmpty()
                Reading(b.dateKey, "bio:${b.id}", value, listOf(
                    "${b.sourceLabel()} #${b.id} · $time · ${metric.format(value, prefs)}", b.notes
                ).filter { it.isNotBlank() })
            }
        }
        return Trend(range, metric, rows.sortedBy { it.date })
    }
}

internal fun stepLabel(row: DailyStepEntity?, fallback: Int): String {
    val goal = row?.goalSteps?.takeIf { it > 0 } ?: fallback.takeIf { it > 0 }
    val source = if ((row?.goalSteps ?: 0) > 0) "saved goal" else "current fallback"
    val status = when {
        row == null -> "No step data"
        row.steps == 0 -> "0 steps measured"
        goal != null && row.steps >= goal -> "${row.steps} steps · goal met"
        else -> "${row.steps} steps"
    }
    return "$status · " + (goal?.let { "$source $it" } ?: "no goal")
}

internal fun CoreMetricRepository.stats(period: StatsPeriod): Flow<StatsData> {
    val start = period.previous.first.toString()
    val end = period.last.toString()
    fun inside(d: String) = d in start..end
    val nutrition = database.nutritionDao()
    val log = combine(
        nutrition.observeFoodLogRange(start, end),
        nutrition.observeHydrationLogRange(start, end),
        database.wellnessDao().observeReadinessLogRange(start, end),
        observeStepRange(start, end),
        observeConfiguredNutritionProfile()
    ) { meals, water, recovery, steps, profile ->
        StatsData(period, foods = meals, water = water, steps = steps, readiness = recovery, profile = profile)
    }
    return combine(log, observeWorkouts(), observeCardioSessions(), observeBiometrics()) { data, strength, cardio, body ->
        data.copy(
            workouts = strength.filter { inside(it.session.dateKey) }.sortedWith(compareBy({ it.session.startedAtEpochMs }, { it.session.id })),
            cardio = cardio.filter { inside(it.dateKey) }.sortedWith(compareBy({ it.startedAtEpochMs }, { it.id })),
            body = body.filter { inside(it.dateKey) }.sortedWith(compareBy({ it.dateKey }, { it.recordedAtEpochMs }, { it.id }))
        )
    }.flowOn(Dispatchers.Default)
}

