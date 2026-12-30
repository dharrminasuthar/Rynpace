package app.rynpace.github.ui.workout

import app.rynpace.github.data.ExerciseTemplate
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.InjuryPainLogEntity
import org.json.JSONArray
import org.json.JSONObject

internal val guideExercises = app.rynpace.github.data.CoreMetricDomain.exerciseCatalog +
    ExerciseTemplate("Overhead Tricep Extension", "Arms")

internal enum class Gear { BARBELL, RACK, BENCH, DUMBBELLS, CABLE, MACHINE, PULL_UP_BAR, PLATE }

internal data class Kit(val gear: Set<Gear>, val minutes: Int = 45, val excluded: Set<String> = emptySet()) {
    fun equipment(exercise: ExerciseTemplate): Set<Gear>? =
        when (exercise.name) {
            "Barbell Back Squat" -> setOf(Gear.BARBELL, Gear.RACK)
            "Leg Press" -> setOf(Gear.MACHINE)
            "Barbell Bench Press" -> setOf(Gear.BARBELL, Gear.BENCH)
            "Incline Dumbbell Press", "Bulgarian Split Squat" -> setOf(Gear.DUMBBELLS, Gear.BENCH)
            "Dumbbell Lateral Raise" -> setOf(Gear.DUMBBELLS)
            "Cable Chest Fly", "Lat Pulldown", "Face Pull", "Tricep Rope Pushdown" -> setOf(Gear.CABLE)
            "Pull-Ups", "Hanging Leg Raise" -> setOf(Gear.PULL_UP_BAR)
            "Weighted Plank" -> setOf(Gear.PLATE)
            "Overhead Tricep Extension" -> if (Gear.CABLE in gear) setOf(Gear.CABLE) else setOf(Gear.DUMBBELLS)
            "Barbell Bicep Curl", "Barbell Bent-Over Row", "Overhead Barbell Press",
            "Romanian Deadlift", "Conventional Deadlift" -> setOf(Gear.BARBELL)
            else -> null
        }

    fun permits(exercise: ExerciseTemplate, sets: Int, pain: List<InjuryPainLogEntity>): Boolean {
        if (excluded.any { it.equals(exercise.name, true) } || sets !in 1..1000) return false
        val required = equipment(exercise) ?: return false
        return gear.containsAll(required) && estimate(exercise, sets) <= minutes &&
            UnifiedFitnessIntelligence.findPainSwapForExercise(exercise.name, exercise.muscleGroup, pain.filter { it.active }) == null
    }
    fun estimate(exercise: ExerciseTemplate, sets: Int): Int =
        sets * 2 + when {
            "Barbell" in exercise.name || "Deadlift" in exercise.name -> 4
            "Pull-Ups" == exercise.name -> 1
            else -> 2
        }

    fun alternatives(source: DraftExercise, pain: List<InjuryPainLogEntity>): List<ExerciseTemplate> =
        guideExercises.filter {
            it.muscleGroup.equals(source.muscleGroup, true) && !it.name.equals(source.name, true) &&
                permits(it, source.sets.count { row -> !row.completed }, pain)
        }.sortedWith(compareBy<ExerciseTemplate> { if (sameMovement(source.name, it.name)) 0 else 1 }
            .thenBy { estimate(it, source.sets.count { row -> !row.completed }) })

    fun json(): JSONObject = JSONObject().put("minutes", minutes)
        .put("gear", JSONArray(gear.map { it.name })).put("excluded", JSONArray(excluded.toList()))
}

internal data class TrainingKit(
    val atHome: Boolean = false,
    val home: Kit = Kit(setOf(Gear.DUMBBELLS, Gear.BENCH), 25),
    val gym: Kit = Kit(Gear.entries.toSet())
) {
    val active get() = if (atHome) home else gym
    fun change(kit: Kit) = if (atHome) copy(home = kit) else copy(gym = kit)
    fun encode() = JSONObject().put("atHome", atHome).put("home", home.json()).put("gym", gym.json()).toString()
    companion object {
        fun read(raw: String): TrainingKit {
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return TrainingKit()
            fun parse(key: String, fallback: Kit): Kit {
                val value = obj.optJSONObject(key) ?: return fallback
                fun values(name: String): Set<String> {
                    val list = value.optJSONArray(name) ?: return emptySet()
                    return (0 until list.length()).map { list.optString(it) }.toSet()
                }
                val available = values("gear")
                return Kit(Gear.entries.filter { it.name in available }.toSet(),
                    value.optInt("minutes", fallback.minutes).coerceIn(1, 240), values("excluded"))
            }
            val defaults = TrainingKit()
            return TrainingKit(obj.optBoolean("atHome"), parse("home", defaults.home), parse("gym", defaults.gym))
        }
    }
}

private val movements = listOf(
    setOf("Barbell Bench Press", "Incline Dumbbell Press"),
    setOf("Barbell Back Squat", "Leg Press", "Bulgarian Split Squat"),
    setOf("Conventional Deadlift", "Romanian Deadlift"),
    setOf("Lat Pulldown", "Pull-Ups"),
    setOf("Tricep Rope Pushdown", "Overhead Tricep Extension")
)

internal fun sameMovement(source: String, proposed: String): Boolean =
    movements.any { source in it && proposed in it }
