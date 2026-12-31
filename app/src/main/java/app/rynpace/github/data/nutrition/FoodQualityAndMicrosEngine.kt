package app.rynpace.github.data.nutrition

import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.isCalorieOnly
import kotlin.math.roundToInt

data class MicronutrientBar(
    val name: String,
    val consumed: Double,
    val target: Double,
    val unit: String,
    val isUpperLimit: Boolean = false
) {
    val percent: Int
        get() = if (target > 0.0) ((consumed / target) * 100.0).roundToInt().coerceIn(0, 250) else 0
    val progressFraction: Float
        get() = if (target > 0.0) (consumed / target).toFloat().coerceIn(0f, 1f) else 0f
}

data class ElectrolyteRatioCheck(
    val label: String,
    val ratioText: String,
    val status: String,
    val isBalanced: Boolean
)

data class DailyDietQualityReport(
    val score: Int, // 0..100 Yuka-style daily quality score
    val ratingLabel: String, // Excellent / Good / Moderate / Needs Whole Foods
    val wholeFoodSharePct: Int,
    val summary: String,
    val topGlanceBars: List<MicronutrientBar>,
    val allMicroBars: List<MicronutrientBar>,
    val ratios: List<ElectrolyteRatioCheck>,
    val aminoSummary: DailyMicroAndAminoSummary? = null
)

/**
 * Yuka-style 0-100 Daily Diet Quality scorer + unified 24-Micronutrient & 9-EAA engine.
 * Delegates personalized NIH DRI micronutrient and WHO essential amino acid math to
 * [MicronutrientAndAminoEngine] so Diary, Micros & Aminos, and iOS never disagree.
 */
object FoodQualityAndMicrosEngine {

    /**
     * Scores a single food item 0..100 using Yuka-inspired weights:
     * Nutri-Score / nutrition density (60%), additives penalty (30%, capped at 49 if high-risk),
     * and NOVA processing / whole-food bonus (10%).
     */
    fun scorePackagedOrWholeFood(
        nutriScoreGrade: String? = null,
        novaGroup: Int? = null,
        additivesCount: Int = 0,
        fiberPer100g: Double = 0.0,
        proteinPer100g: Double = 0.0,
        sugarPer100g: Double = 0.0,
        sodiumMgPer100g: Double = 0.0,
        satFatPer100g: Double = 0.0
    ): Int {
        val nutritionPart = when (nutriScoreGrade?.uppercase()) {
            "A" -> 58
            "B" -> 48
            "C" -> 36
            "D" -> 22
            "E" -> 10
            else -> {
                var pts = 36
                if (proteinPer100g >= 10.0) pts += 12 else if (proteinPer100g >= 5.0) pts += 6
                if (fiberPer100g >= 4.0) pts += 10 else if (fiberPer100g >= 2.0) pts += 5
                if (sugarPer100g >= 15.0) pts -= 14 else if (sugarPer100g >= 8.0) pts -= 6
                if (sodiumMgPer100g >= 600.0) pts -= 10 else if (sodiumMgPer100g >= 350.0) pts -= 4
                if (satFatPer100g >= 6.0) pts -= 8
                pts.coerceIn(6, 60)
            }
        }

        val additivesPart = when {
            additivesCount <= 0 -> 30
            additivesCount == 1 -> 22
            additivesCount <= 3 -> 14
            else -> 4
        }

        val processingPart = when (novaGroup) {
            1 -> 10
            2 -> 8
            3 -> 6
            4 -> 0
            else -> if (additivesCount == 0 && sugarPer100g < 10.0) 9 else 5
        }

        val raw = (nutritionPart + additivesPart + processingPart).coerceIn(0, 100)
        // Yuka rule: heavy additives or NOVA 4 ultra-processed products cannot score "Excellent"
        return if (additivesCount >= 4 || novaGroup == 4) raw.coerceAtMost(55) else raw
    }

    fun toNutrientInputs(logs: List<FoodLogEntity>): List<FoodNutrientInput> = logs.map { row ->
        FoodNutrientInput(
            name = row.name,
            brand = row.brand,
            mealSlot = row.mealSlot,
            servingGrams = row.servingGrams,
            proteinG = row.proteinG,
            isCalorieOnly = row.isCalorieOnly,
            fiberG = row.fiberG,
            sodiumMg = row.sodiumMg,
            vitaminAMcg = row.vitaminAMcg,
            vitaminCMg = row.vitaminCMg,
            vitaminDMcg = row.vitaminDMcg,
            vitaminB12Mcg = row.vitaminB12Mcg,
            calciumMg = row.calciumMg,
            ironMg = row.ironMg,
            potassiumMg = row.potassiumMg,
            magnesiumMg = row.magnesiumMg,
            zincMg = row.zincMg,
            missingFieldsCsv = row.missingFields
        )
    }

    fun analyzeDailyDietQuality(
        logs: List<FoodLogEntity>,
        weightKg: Double = 75.0,
        isFemale: Boolean = false,
        ageYears: Int = 30
    ): DailyDietQualityReport {
        val daily = MicronutrientAndAminoEngine.analyzeDaily(
            foods = toNutrientInputs(logs),
            weightKg = weightKg,
            isFemale = isFemale,
            ageYears = ageYears
        )
        val byKey = daily.micronutrients.associateBy { it.key }
        val fiber = byKey["fiber"]?.consumed ?: 0.0
        val fiberTarget = byKey["fiber"]?.target ?: 28.0
        val sodium = byKey["sodium"]?.consumed ?: 0.0
        val potassium = byKey["potassium"]?.consumed ?: 0.0
        val magnesium = byKey["magnesium"]?.consumed ?: 0.0
        val calcium = byKey["calcium"]?.consumed ?: 0.0

        val allBars = daily.micronutrients.map { row ->
            MicronutrientBar(
                name = row.name.removeSuffix(" (max)"),
                consumed = row.consumed,
                target = row.target,
                unit = row.unit,
                isUpperLimit = row.isUpperLimitOnly
            )
        }
        val glanceKeys = listOf("fiber", "potassium", "magnesium", "iron")
        val topGlance = glanceKeys.mapNotNull { key ->
            byKey[key]?.let { row ->
                MicronutrientBar(row.name, row.consumed, row.target, row.unit, row.isUpperLimitOnly)
            }
        }

        if (logs.isEmpty()) {
            return DailyDietQualityReport(
                score = 0,
                ratingLabel = "Log Meals",
                wholeFoodSharePct = 0,
                summary = "Log meals or scan barcodes to unlock your 0-100 Diet Quality Score, 24 micronutrients, and 9 essential amino acids.",
                topGlanceBars = topGlance,
                allMicroBars = allBars,
                ratios = emptyList(),
                aminoSummary = daily
            )
        }

        // Weighted score across logged items
        var weightedSum = 0.0
        var totalWeight = 0.0
        var wholeFoodCount = 0

        logs.forEach { item ->
            val grams = item.servingGrams.coerceAtLeast(10.0)
            val per100Scale = 100.0 / grams
            val itemScore = item.healthScore ?: scorePackagedOrWholeFood(
                fiberPer100g = item.fiberG * per100Scale,
                proteinPer100g = item.proteinG * per100Scale,
                sugarPer100g = item.sugarG * per100Scale,
                sodiumMgPer100g = item.sodiumMg * per100Scale,
                satFatPer100g = item.satFatG * per100Scale
            )
            if (itemScore >= 68) wholeFoodCount += 1
            val w = item.calories.coerceAtLeast(40.0)
            weightedSum += itemScore * w
            totalWeight += w
        }

        val dailyScore = if (totalWeight > 0.0) (weightedSum / totalWeight).roundToInt().coerceIn(0, 100) else 0
        val wholeShare = ((wholeFoodCount.toDouble() / logs.size) * 100.0).roundToInt()

        val rating = when {
            dailyScore >= 78 -> "Excellent"
            dailyScore >= 60 -> "Good"
            dailyScore >= 42 -> "Moderate"
            else -> "Needs Whole Foods"
        }

        val ratios = buildList {
            if (sodium > 50.0 && potassium > 50.0) {
                val r = potassium / sodium
                val balanced = r >= 1.2
                add(
                    ElectrolyteRatioCheck(
                        label = "Potassium : Sodium",
                        ratioText = "%.1f : 1".format(r),
                        status = if (balanced) "Heart-healthy" else "Add potassium (greens, banana, potato)",
                        isBalanced = balanced
                    )
                )
            }
            if (calcium > 30.0 && magnesium > 15.0) {
                val r = calcium / magnesium
                val balanced = r in 1.5..3.0
                add(
                    ElectrolyteRatioCheck(
                        label = "Calcium : Magnesium",
                        ratioText = "%.1f : 1".format(r),
                        status = if (balanced) "Optimal (2:1 target)" else if (r > 3.0) "Boost magnesium" else "Boost calcium",
                        isBalanced = balanced
                    )
                )
            }
        }

        val summary = when {
            fiber < 15.0 && logs.sumOf { it.calories } >= 1000.0 ->
                "$wholeShare% high-quality foods · Fiber ${round1(fiber)}g/${fiberTarget.toInt()}g — add berries, oats, or lentils."
            sodium > 2400.0 ->
                "$wholeShare% high-quality foods · Sodium elevated (${sodium.roundToInt()} mg) — balance with water & potassium."
            dailyScore >= 75 ->
                "$wholeShare% nutrient-dense whole foods today. Great micronutrient momentum!"
            else ->
                "$wholeShare% high-quality foods today. Swap 1 packaged snack for fruit, yogurt, or nuts to raise your score."
        }

        return DailyDietQualityReport(
            score = dailyScore,
            ratingLabel = rating,
            wholeFoodSharePct = wholeShare,
            summary = summary,
            topGlanceBars = topGlance,
            allMicroBars = allBars,
            ratios = ratios,
            aminoSummary = daily
        )
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
