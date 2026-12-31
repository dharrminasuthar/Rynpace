package app.rynpace.github.data

import androidx.room.withTransaction
import app.rynpace.github.data.local.*
import app.rynpace.github.data.network.ScannedFoodProduct
import java.time.LocalDate
import java.util.UUID
import org.json.JSONObject

internal data class FoodChange(val before: List<FoodLogEntity>, val after: List<FoodLogEntity>)

internal fun FoodLogEntity.scaledBy(ratio: Double): FoodLogEntity {
    require(ratio.isFinite() && ratio > 0)
    return copy(servingGrams = servingGrams * ratio, calories = calories * ratio,
        proteinG = proteinG * ratio, carbsG = carbsG * ratio, fatG = fatG * ratio,
        fiberG = fiberG * ratio, sugarG = sugarG * ratio, satFatG = satFatG * ratio,
        sodiumMg = sodiumMg * ratio, vitaminAMcg = vitaminAMcg * ratio, vitaminCMg = vitaminCMg * ratio,
        vitaminDMcg = vitaminDMcg * ratio, vitaminB12Mcg = vitaminB12Mcg * ratio, calciumMg = calciumMg * ratio,
        ironMg = ironMg * ratio, potassiumMg = potassiumMg * ratio, magnesiumMg = magnesiumMg * ratio,
        zincMg = zincMg * ratio)
}

internal fun FavoriteFoodEntity.snapshot(day: String, slot: MealSlot) = FoodLogEntity(
    dateKey = day, mealSlot = slot.key, name = name, brand = brand, barcode = barcode,
    servingGrams = servingGrams, calories = calories, proteinG = proteinG, carbsG = carbsG, fatG = fatG,
    fiberG = fiberG, sugarG = sugarG, satFatG = satFatG, sodiumMg = sodiumMg,
    vitaminAMcg = vitaminAMcg, vitaminCMg = vitaminCMg, vitaminDMcg = vitaminDMcg, vitaminB12Mcg = vitaminB12Mcg,
    calciumMg = calciumMg, ironMg = ironMg, potassiumMg = potassiumMg, magnesiumMg = magnesiumMg, zincMg = zincMg,
    healthScore = healthScore, imageUrl = imageUrl, labelSource = labelSource, missingFields = missingFields,
    servingType = if (servingGrams > 0) FoodServingType.MEASURED_GRAMS else FoodServingType.CALORIE_ONLY
)

/** A split moves only the selected fraction. All measured fields use the same factor. */
internal fun FoodLogEntity.distribute(day: LocalDate, slot: MealSlot, portion: Double,
    replacement: FavoriteFoodEntity? = null): List<FoodLogEntity> {
    require(portion > 0 && portion <= 1)
    val target = replacement?.snapshot(day.toString(), slot) ?: copy(dateKey = day.toString(), mealSlot = slot.key)
    if (portion == 1.0) return listOf(target.copy(id = id, createdAtEpochMs = createdAtEpochMs))
    require(replacement == null)
    return listOf(scaledBy(1 - portion), target.scaledBy(portion).copy(id = 0L))
}

internal enum class MealRepeat { ONCE, WEEKDAYS, WEEKLY }
internal enum class MealProgress { PLANNED, EATEN, SKIPPED }

/** Snapshot the recipe so a later recipe edit never changes a scheduled portion. */
internal data class PlannedMeal(
    val start: LocalDate, val slot: MealSlot, val recipe: SavedRecipeEntity, val portions: Double,
    val repeat: MealRepeat, val id: String = "plan:" + UUID.randomUUID(),
    val decisions: Map<LocalDate, MealProgress> = emptyMap(),
    val missingFields: String? = null
) {
    init {
        require(portions in 0.01..100.0 && recipe.servings > 0 && recipe.name.isNotBlank())
        require(listOf(recipe.servingGrams, recipe.caloriesPerServing, recipe.proteinPerServingG,
            recipe.carbsPerServingG, recipe.fatPerServingG, recipe.fiberPerServingG, recipe.sugarPerServingG,
            recipe.sodiumPerServingMg).all { it.isFinite() && it >= 0.0 && it <= 1e9 })
    }
    fun due(day: LocalDate) = day >= start && when (repeat) {
        MealRepeat.ONCE -> start == day
        MealRepeat.WEEKLY -> day.dayOfWeek == start.dayOfWeek
        MealRepeat.WEEKDAYS -> day.dayOfWeek.value <= 5
    }
    fun progress(day: LocalDate) = decisions[day] ?: MealProgress.PLANNED
    fun entry(day: LocalDate) = FoodLogEntity(
        dateKey = day.toString(), mealSlot = slot.key, name = recipe.name, brand = "Recipe",
        servingGrams = recipe.servingGrams, calories = recipe.caloriesPerServing,
        proteinG = recipe.proteinPerServingG, carbsG = recipe.carbsPerServingG, fatG = recipe.fatPerServingG,
        fiberG = recipe.fiberPerServingG, sugarG = recipe.sugarPerServingG, sodiumMg = recipe.sodiumPerServingMg,
        servingType = if (recipe.servingGrams > 0) FoodServingType.MEASURED_GRAMS else FoodServingType.CALORIE_ONLY,
        labelSource = "Recipe", missingFields = missingFields
    ).scaledBy(portions)
    fun record(): FuelRecordEntity {
        val states = JSONObject()
        decisions.forEach { (day, state) -> states.put(day.toString(), state.name) }
        val obj = JSONObject().put("v", 1).put("date", start.toString()).put("slot", slot.name).put("repeat", repeat.name)
            .put("portions", portions).put("states", states).put("name", recipe.name)
            .put("ingredients", recipe.ingredientsSummary).put("yield", recipe.servings)
            .put("g", recipe.servingGrams).put("kcal", recipe.caloriesPerServing)
            .put("p", recipe.proteinPerServingG).put("c", recipe.carbsPerServingG).put("f", recipe.fatPerServingG)
            .put("fiber", recipe.fiberPerServingG).put("sugar", recipe.sugarPerServingG).put("sodium", recipe.sodiumPerServingMg)
        missingFields?.let { obj.put("missingFields", it) }
        return FuelRecordEntity(id, obj.toString())
    }
    companion object {
        fun read(row: FuelRecordEntity): PlannedMeal {
            val obj = JSONObject(row.payload)
            val decisions = obj.getJSONObject("states")
            return PlannedMeal(LocalDate.parse(obj.getString("date")), MealSlot.valueOf(obj.getString("slot")),
                SavedRecipeEntity(name = obj.getString("name"), ingredientsSummary = obj.getString("ingredients"),
                    servings = obj.getInt("yield"), servingGrams = obj.getDouble("g"), caloriesPerServing = obj.getDouble("kcal"),
                    proteinPerServingG = obj.getDouble("p"), carbsPerServingG = obj.getDouble("c"), fatPerServingG = obj.getDouble("f"),
                    fiberPerServingG = obj.getDouble("fiber"), sugarPerServingG = obj.getDouble("sugar"),
                    sodiumPerServingMg = obj.getDouble("sodium"), createdAtEpochMs = 0L),
                obj.getDouble("portions"), MealRepeat.valueOf(obj.getString("repeat")), row.recordKey,
                decisions.keys().asSequence().associate { LocalDate.parse(it) to MealProgress.valueOf(decisions.getString(it)) },
                obj.optString("missingFields").takeIf { it.isNotBlank() })
        }
    }
}

internal data class ShoppingLine(val name: String, val unit: String, val amount: Double) {
    val quantity: String get() {
        val value = java.math.BigDecimal.valueOf(amount)
        val rounded = if (amount > 0 && amount < 0.001)
            value.round(java.math.MathContext(3))
        else value.setScale(3, java.math.RoundingMode.HALF_UP)
        return rounded.stripTrailingZeros().toPlainString() + " " + unit
    }
}

internal fun weeklyShopping(plans: List<PlannedMeal>, start: LocalDate): List<ShoppingLine> {
    // Counts are scaled by servings per batch. Keep incompatible units separate.
    val values = linkedMapOf<Pair<String, String>, ShoppingLine>()
    val prefix = Regex("""(?i)^(\d+(?:\.\d+)?)\s*(kg|g|ml|l|oz|cups?|tbsp|tsp|pcs?)\s+(.+)$""")
    val suffix = Regex("""(?i)^(.+?)\s+(\d+(?:\.\d+)?)\s*(kg|g|ml|l|oz|cups?|tbsp|tsp|pcs?)$""")
    plans.forEach { plan ->
        val count = (0L..6L).map(start::plusDays).count { plan.due(it) && plan.progress(it) == MealProgress.PLANNED }
        if (count == 0) return@forEach
        for (part in plan.recipe.ingredientsSummary.split(',', ';', '\n')) {
            val text = part.trim().replace(Regex("\\s+"), " ")
            if (text.isEmpty()) continue
            val a = prefix.matchEntire(text)?.groupValues
            val b = suffix.matchEntire(text)?.groupValues
            val name = (a?.get(3) ?: b?.get(1) ?: text).trim()
            val rawUnit = (a?.get(2) ?: b?.get(3) ?: "batch share").lowercase()
            val unit = when (rawUnit) { "kg" -> "g"; "l" -> "ml"; "cups" -> "cup"; "pcs" -> "pc"; else -> rawUnit }
            val factor = if (rawUnit == "kg" || rawUnit == "l") 1000.0 else 1.0
            val amount = (a?.get(1) ?: b?.get(2) ?: "1").toDoubleOrNull() ?: continue
            val total = amount * factor * count * plan.portions / plan.recipe.servings
            if (!total.isFinite() || total <= 0 || total > 1e10) continue
            val key = name.lowercase() to unit
            values[key] = ShoppingLine(name, unit, total + (values[key]?.amount ?: 0.0))
        }
    }
    return values.values.toList()
}

internal enum class LabelBasis { GRAMS, MILLILITRES }

/** Nutrients are optional. A blank is never interpreted as a measured zero. */
internal data class PackageLabel(
    val code: String, val name: String, val serving: Double?, val basis: LabelBasis,
    val kcal: Double?, val protein: Double?, val carbs: Double?, val fat: Double?, val sugar: Double?,
    val fiber: Double?, val saturated: Double?, val sodium: Double?,
    val ingredients: String, val allergens: String, val source: String,
    val version: Int = 0, val date: String = "", val addedSugar: Double? = null,
    val preservedMicros: Map<String, Double> = emptyMap(),
    val preservedMissingMicros: Set<String> = DEFAULT_ALL_MICROS
) {
    val numbers get() = listOf(kcal, protein, carbs, fat, sugar, fiber, saturated, sodium, addedSugar)
    fun values(perServing: Boolean) = numbers.map { value ->
        if (!perServing) value else serving?.let { value?.times(it / 100) }
    }
    fun checkValid() {
        require(code.matches(Regex("[0-9]{6,32}")) && name.isNotBlank() && source.isNotBlank())
        require(serving == null || serving in 0.01..10000.0)
        require(numbers.all { it == null || it in 0.0..100000.0 })
        require(version > 0)
        LocalDate.parse(date)
    }
    fun json(): JSONObject = JSONObject().put("v", 1).put("code", code).put("name", name)
        .put("serving", serving).put("basis", basis.name).put("ingredients", ingredients)
        .put("allergens", allergens).put("source", source).put("date", date).put("version", version)
        .apply {
            numbers.forEachIndexed { i, n -> if (n != null) put("n$i", n) }
            if (preservedMicros.isNotEmpty()) {
                val mObj = JSONObject()
                preservedMicros.forEach { (k, v) -> if (v.isFinite() && v >= 0.0) mObj.put(k, v) }
                put("micros", mObj)
            }
            if (preservedMissingMicros != DEFAULT_ALL_MICROS) {
                put("missingMicros", preservedMissingMicros.sorted().joinToString(","))
            }
        }

    fun product() = ScannedFoodProduct(
        barcode = code, name = name, brand = source, defaultServingG = serving ?: 100.0, declaredServing = serving,
        volumeBasis = basis == LabelBasis.MILLILITRES, personalVersion = version, labelDate = date,
        kcalPer100g = kcal ?: 0.0, proteinPer100g = protein ?: 0.0, carbsPer100g = carbs ?: 0.0, fatPer100g = fat ?: 0.0,
        measuredKcalPer100g = kcal, measuredProteinPer100g = protein, measuredCarbsPer100g = carbs, measuredFatPer100g = fat,
        measuredSugarPer100g = sugar, measuredFiberPer100g = fiber, measuredSatFatPer100g = saturated,
        measuredSodiumMgPer100g = sodium, measuredAddedSugar = addedSugar,
        sugarPer100g = sugar ?: 0.0, fiberPer100g = fiber ?: 0.0, satFatPer100g = saturated ?: 0.0,
        sodiumMgPer100g = sodium ?: 0.0,
        vitaminAMcgPer100g = preservedMicros["vitaminA"] ?: 0.0,
        vitaminCMgPer100g = preservedMicros["vitaminC"] ?: 0.0,
        vitaminDMcgPer100g = preservedMicros["vitaminD"] ?: 0.0,
        vitaminB12McgPer100g = preservedMicros["vitaminB12"] ?: 0.0,
        calciumMgPer100g = preservedMicros["calcium"] ?: 0.0,
        ironMgPer100g = preservedMicros["iron"] ?: 0.0,
        potassiumMgPer100g = preservedMicros["potassium"] ?: 0.0,
        magnesiumMgPer100g = preservedMicros["magnesium"] ?: 0.0,
        zincMgPer100g = preservedMicros["zinc"] ?: 0.0,
        hasSufficientRatingData = false, hasLabelsMetadata = false,
        healthRating = "Unrated personal label", scoreExplanation = "Personal values have no public product rating.",
        missingMicros = preservedMissingMicros,
        ingredientsText = ingredients, hasAllergenMetadata = allergens.isNotBlank(),
        allergens = allergens.split(",").map(String::trim).filter(String::isNotBlank)
    )
    companion object {
        val DEFAULT_ALL_MICROS: Set<String> = setOf(
            "vitaminA", "vitaminC", "vitaminD", "vitaminB12",
            "calcium", "iron", "potassium", "magnesium", "zinc"
        )
        fun from(p: ScannedFoodProduct): PackageLabel {
            val micros = buildMap {
                if ("vitaminA" !in p.missingMicros) put("vitaminA", p.vitaminAMcgPer100g)
                if ("vitaminC" !in p.missingMicros) put("vitaminC", p.vitaminCMgPer100g)
                if ("vitaminD" !in p.missingMicros) put("vitaminD", p.vitaminDMcgPer100g)
                if ("vitaminB12" !in p.missingMicros) put("vitaminB12", p.vitaminB12McgPer100g)
                if ("calcium" !in p.missingMicros) put("calcium", p.calciumMgPer100g)
                if ("iron" !in p.missingMicros) put("iron", p.ironMgPer100g)
                if ("potassium" !in p.missingMicros) put("potassium", p.potassiumMgPer100g)
                if ("magnesium" !in p.missingMicros) put("magnesium", p.magnesiumMgPer100g)
                if ("zinc" !in p.missingMicros) put("zinc", p.zincMgPer100g)
            }
            return PackageLabel(
                p.barcode, p.name, p.declaredServing, if (p.volumeBasis) LabelBasis.MILLILITRES else LabelBasis.GRAMS,
                p.measuredKcalPer100g, p.measuredProteinPer100g, p.measuredCarbsPer100g, p.measuredFatPer100g,
                p.measuredSugarPer100g, p.measuredFiberPer100g, p.measuredSatFatPer100g, p.measuredSodiumMgPer100g,
                p.ingredientsText, (p.allergens + p.traces.map { "May contain $it" }).joinToString(", "),
                if (p.personalVersion > 0) p.brand else "Open Food Facts", p.personalVersion, p.labelDate, p.measuredAddedSugar,
                preservedMicros = micros,
                preservedMissingMicros = p.missingMicros
            )
        }
        fun read(o: JSONObject): PackageLabel {
            fun num(key: String) = if (o.isNull(key)) null else o.getDouble(key)
            val microsMap = buildMap {
                val mObj = o.optJSONObject("micros")
                if (mObj != null) {
                    val keys = mObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = mObj.optDouble(k, Double.NaN)
                        if (v.isFinite() && v >= 0.0) put(k, v)
                    }
                }
            }
            val missingSet = if (o.has("missingMicros")) {
                o.optString("missingMicros").split(",").map(String::trim).filter(String::isNotBlank).toSet()
            } else {
                DEFAULT_ALL_MICROS - microsMap.keys
            }
            return PackageLabel(o.getString("code"), o.getString("name"), num("serving"), LabelBasis.valueOf(o.getString("basis")),
                num("n0"), num("n1"), num("n2"), num("n3"), num("n4"), num("n5"), num("n6"), num("n7"),
                o.getString("ingredients"), o.getString("allergens"), o.getString("source"), o.getInt("version"),
                o.getString("date"), num("n8"), microsMap, missingSet).also { it.checkValid() }
        }
    }
}

internal class FuelStore(private val db: CoreMetricDatabase) {
    private val dao = db.nutritionDao()
    val records = dao.observeFuelRecords()

    suspend fun edit(expected: List<FoodLogEntity>, next: List<FoodLogEntity>, wholeMeal: Boolean = false): FoodChange =
        db.withTransaction {
            require(expected.isNotEmpty() && expected.distinctBy { it.id }.size == expected.size)
            check(expected.all { dao.getFoodLogByIdOnce(it.id) == it })
            if (wholeMeal) {
                val meal = expected.first()
                check(dao.getFoodLogsByDateOnce(meal.dateKey).filter { it.mealSlot == meal.mealSlot }.toSet() == expected.toSet())
            }
            // Existing IDs are retained exactly once. Only a split can create a new row.
            require(next.filter { it.id != 0L }.map { it.id }.sorted() == expected.map { it.id }.sorted())
            val written = next.map { row ->
                require(row.calories.isFinite() && row.calories >= 0 && row.servingGrams.isFinite() &&
                    (row.isCalorieOnly || row.servingGrams > 0))
                val inserted = dao.insertFoodLog(row)
                row.copy(id = inserted)
            }
            FoodChange(expected, written)
        }

    suspend fun reverse(change: FoodChange): Boolean = db.withTransaction {
        if (!change.after.all { dao.getFoodLogByIdOnce(it.id) == it }) return@withTransaction false
        val added = change.after.map { it.id } - change.before.map { it.id }.toSet()
        if (added.isNotEmpty()) dao.deleteFoodLogsByIds(added)
        dao.insertFoodLogs(change.before)
        true
    }

    suspend fun schedule(plan: PlannedMeal) = db.withTransaction {
        check(dao.fuelRecord(plan.id) == null)
        dao.writeFuelRecord(plan.record())
    }

    suspend fun decide(plan: PlannedMeal, day: LocalDate, state: MealProgress): Boolean = db.withTransaction {
        val current = dao.fuelRecord(plan.id)?.let(PlannedMeal::read) ?: return@withTransaction false
        if (!current.due(day) || current.progress(day) != MealProgress.PLANNED ||
            state == MealProgress.PLANNED) return@withTransaction false
        if (state == MealProgress.EATEN) dao.insertFoodLog(current.entry(day))
        dao.writeFuelRecord(current.copy(decisions = current.decisions + (day to state)).record())
        true
    }

    suspend fun stop(plan: PlannedMeal) = dao.removeFuelRecord(plan.id)

    suspend fun updateStock(previous: PantryItem?, next: PantryItem?) = db.withTransaction {
        val key = requireNotNull(next?.id ?: previous?.id)
        require(previous == null || previous.id == key)
        val stock = dao.fuelRecords().pantry()
        check(stock.singleOrNull { it.id == key } == previous)
        if (next == null) dao.removeFuelRecord(key)
        else {
            require(stock.none { it.id != key && it.identity == next.identity })
            dao.writeFuelRecord(next.record())
        }
    }

    private val lastChanges = kotlinx.coroutines.flow.MutableStateFlow<List<GroceryChange>>(emptyList())
    val canUndoShopping: kotlinx.coroutines.flow.StateFlow<List<GroceryChange>> = lastChanges

    suspend fun shop(
        start: LocalDate, expected: List<ShoppingLine>, preview: List<GroceryChange>? = null
    ): Int {
        val applied = db.withTransaction {
            val records = dao.fuelRecords()
            val plans = records.filter { it.recordKey.startsWith("plan:") }.map(PlannedMeal::read)
            check(stillNeeded(weeklyShopping(plans, start), records.pantry()) == expected)
            val changes = weeklyGroceryChanges(start, expected, dao.getAllGroceryItemsOnce())
            check(preview == null || changes == preview)
            changes.map { change ->
                val next = change.after
                when {
                    next == null -> {
                        dao.deleteGroceryItem(requireNotNull(change.before).id)
                        change
                    }
                    change.before == null -> {
                        val row = next.copy(createdAtEpochMs = System.currentTimeMillis())
                        change.copy(after = row.copy(id = dao.upsertGroceryItem(row)))
                    }
                    else -> {
                        dao.upsertGroceryItem(next)
                        change
                    }
                }
            }
        }
        if (applied.isNotEmpty()) lastChanges.value = applied
        return applied.size
    }

    suspend fun undoShopping() {
        val batch = lastChanges.value
        db.withTransaction {
            val now = dao.getAllGroceryItemsOnce().associateBy { it.id }
            for ((before, after) in batch) {
                val id = after?.id ?: requireNotNull(before).id
                if (now[id] != after) continue // User edits and later deletions take precedence.
                if (before == null) dao.deleteGroceryItem(id) else dao.upsertGroceryItem(before)
            }
        }
        lastChanges.compareAndSet(batch, emptyList())
    }

    suspend fun label(code: String): PackageLabel? = dao.fuelRecord("label:$code")?.let {
        PackageLabel.read(JSONObject(it.payload))
    }

    suspend fun correct(label: PackageLabel): PackageLabel = db.withTransaction {
        val previous = this@FuelStore.label(label.code)
        check((previous?.version ?: 0) == label.version)
        val next = label.copy(version = label.version + 1, date = LocalDate.now().toString())
        next.checkValid()
        dao.writeFuelRecord(FuelRecordEntity("label:" + next.code, next.json().toString()))
        next
    }

    suspend fun revert(code: String, version: Int) = db.withTransaction {
        check(label(code)?.version == version)
        dao.removeFuelRecord("label:$code")
    }

    suspend fun prefer(a: String, b: String, choice: String, reason: String) {
        val key = preferenceKey(a, b)
        val obj = JSONObject().put("v", 1).put("choice", choice).put("reason", reason.trim())
        validate(key, obj)
        dao.writeFuelRecord(FuelRecordEntity(key, obj.toString()))
    }

    companion object {
        fun preferenceKey(a: String, b: String) = "prefer:" + listOf(a, b).sorted().joinToString(":")
        fun validate(key: String, value: JSONObject) {
            require(value.getInt("v") == 1)
            when {
                key.startsWith("plan:") -> {
                    UUID.fromString(key.removePrefix("plan:"))
                    PlannedMeal.read(FuelRecordEntity(key, value.toString()))
                }
                key.startsWith("stock:") -> PantryItem.read(key, value)
                key.startsWith("label:") -> require(key == "label:" + PackageLabel.read(value).code)
                else -> {
                    require(key.matches(Regex("prefer:[0-9]{6,32}:[0-9]{6,32}")))
                    val codes = key.split(':').drop(1)
                    require(codes.distinct().size == 2 && value.getString("choice") in codes && value.getString("reason").isNotBlank())
                }
            }
        }
    }
}
