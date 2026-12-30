package app.rynpace.github.ui.workout

import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.local.WorkoutRoutineEntity
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class PlanRoutine(
    val key: String, val title: String, val specs: List<RoutineExerciseSpec>, val savedId: Long? = null
) {
    val ref get() = PlanSlot(key, title)
    companion object {
        fun catalog(saved: List<WorkoutRoutineEntity>): List<PlanRoutine> {
            val presets = CoreMetricDomain.builtInRoutines.map { preset ->
                val id = when {
                    preset.name.startsWith("Push") -> "push"
                    preset.name.startsWith("Pull") -> "pull"
                    preset.name.startsWith("Leg") -> "legs"
                    else -> "full"
                }
                PlanRoutine("preset:$id", preset.name, preset.exercises)
            }
            return presets + saved.map { PlanRoutine("saved:${it.id}", it.name,
                CoreMetricDomain.decodeRoutineSpec(it.exercisesSpec), it.id) }
        }
    }
}

/** An empty key with a nonempty title is unresolved legacy data. Never guess a duplicate. */
internal data class PlanSlot(val key: String = "", val title: String = "", val override: List<RoutineExerciseSpec>? = null) {
    val rest get() = key.isEmpty() && title.isEmpty()
    val activeTitle get() = title.takeUnless { key == "missing" }.orEmpty()
    fun resolve(catalog: List<PlanRoutine>): PlanRoutine? {
        if (rest) return null
        val item = if (key.isNotEmpty()) catalog.singleOrNull { it.key == key }
            else catalog.singleOrNull { it.title.equals(title, true) }
        return item?.let { if (override != null) it.copy(specs = override) else it }
    }
    fun json() = JSONObject().put("key", key).put("name", title)
        .apply { override?.let { put("sets", CoreMetricDomain.encodeRoutineSpec(it)) } }

    companion object {
        fun read(raw: JSONObject) = PlanSlot(raw.optString("key"), raw.optString("name"),
            raw.optString("sets").takeIf(String::isNotBlank)?.let(CoreMetricDomain::decodeRoutineSpec))
    }
}

internal data class TrainingBlock(
    val start: LocalDate, val weeks: Int, val repeat: Boolean, val lightLast: Boolean
) {
    fun week(date: LocalDate): Int? {
        val days = ChronoUnit.DAYS.between(start, date)
        if (days < 0 || (!repeat && days >= weeks * 7L)) return null
        return (days / 7 % weeks).toInt() + 1
    }
    fun light(date: LocalDate) = lightLast && week(date) == weeks
}

internal data class TrainingPlan(
    val template: Map<String, PlanSlot>,
    val dates: Map<LocalDate, PlanSlot> = emptyMap(),
    val block: TrainingBlock? = null
) {
    fun slot(day: LocalDate): PlanSlot = dates[day] ?: template[weekday(day)] ?: PlanSlot()

    fun session(day: LocalDate, catalog: List<PlanRoutine>): PlanRoutine? {
        val slot = slot(day)
        val base = slot.resolve(catalog) ?: return null
        if (slot.override != null || block?.light(day) != true) return base
        return base.copy(specs = base.specs.map { it.copy(targetSets = (it.targetSets - 1).coerceAtLeast(1)) })
    }

    fun assign(day: LocalDate, value: PlanSlot, weekly: Boolean) =
        if (weekly) copy(template = template + (weekday(day) to value), dates = dates - day)
        else copy(dates = dates + (day to value))

    /** Keep an occurrence edit and its set counts when moving across a block boundary. */
    fun transfer(from: LocalDate, to: LocalDate, catalog: List<PlanRoutine>, swap: Boolean): TrainingPlan? {
        if (from == to || slot(from).rest || (!swap && !slot(to).rest)) return null
        fun exact(date: LocalDate): PlanSlot {
            val routine = session(date, catalog) ?: return slot(date)
            return routine.ref.copy(override = routine.specs)
        }
        return copy(dates = dates + (from to if (swap) exact(to) else PlanSlot()) + (to to exact(from)))
    }

    fun shift() = copy(
        template = template.mapKeys { (key, _) ->
            val days = WeeklySplitScheduleCodec.weekDays
            days[(days.indexOf(key) + 1) % days.size]
        },
        dates = dates.mapKeys { it.key.plusDays(1) },
        block = block?.let { it.copy(start = it.start.plusDays(1)) }
    )

    fun bind(catalog: List<PlanRoutine>): TrainingPlan {
        fun bindOne(slot: PlanSlot): PlanSlot {
            val routine = slot.resolve(catalog) ?: return slot
            return slot.copy(key = routine.key, title = routine.title)
        }
        return copy(template = template.mapValues { bindOne(it.value) }, dates = dates.mapValues { bindOne(it.value) })
    }

    fun without(key: String): TrainingPlan {
        // A tombstone avoids silently changing a deleted assignment to rest or matching a reused ID.
        fun remove(slot: PlanSlot) = if (slot.key == key) PlanSlot("missing", slot.title) else slot
        return copy(template = template.mapValues { remove(it.value) }, dates = dates.mapValues { remove(it.value) })
    }

    /** Keep the original top-level weekday labels readable by legacy clients and backup tools. */
    fun encode(): String {
        val root = JSONObject()
        val slots = JSONObject()
        template.forEach { (day, slot) ->
            root.put(day, slot.activeTitle.ifEmpty { "Rest" })
            slots.put(day, slot.json())
        }
        val exceptions = JSONObject()
        dates.forEach { (date, slot) -> exceptions.put(date.toString(), slot.json()) }
        block?.let { root.put("block", JSONObject().put("start", it.start.toString()).put("weeks", it.weeks)
            .put("repeat", it.repeat).put("lighter", it.lightLast)) }
        return root.put("slots", slots).put("dates", exceptions).toString()
    }

    companion object {
        fun weekday(day: LocalDate) = WeeklySplitScheduleCodec.weekDays[day.dayOfWeek.value - 1]
        fun read(raw: String): TrainingPlan {
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            val slots = obj?.optJSONObject("slots")
            val base = WeeklySplitScheduleCodec.decode(raw).mapValues { (day, title) ->
                slots?.optJSONObject(day)?.let(PlanSlot::read)
                    ?: if (title.equals("Rest", true)) PlanSlot() else PlanSlot(title = title.trim())
            }
            val dates = buildMap {
                val stored = obj?.optJSONObject("dates") ?: return@buildMap
                stored.keys().forEach { key ->
                    val day = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@forEach
                    stored.optJSONObject(key)?.let { put(day, PlanSlot.read(it)) }
                }
            }
            val block = obj?.optJSONObject("block")?.let {
                val start = runCatching { LocalDate.parse(it.optString("start")) }.getOrNull() ?: return@let null
                TrainingBlock(start, it.optInt("weeks").coerceIn(2, 12), it.optBoolean("repeat"), it.optBoolean("lighter"))
            }
            return TrainingPlan(base, dates, block)
        }
    }
}
