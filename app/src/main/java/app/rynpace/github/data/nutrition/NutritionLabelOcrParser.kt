package app.rynpace.github.data.nutrition

import kotlin.math.roundToInt

/**
 * Pure-Kotlin US FDA & EU Nutrition Facts OCR text parser.
 * Converts per-serving panels to canonical per-100g / per-100ml values automatically,
 * handles kJ -> kcal conversion, Salt -> Sodium (/ 2.5), comma decimals, and "< 1g" traces.
 */
data class ParsedNutritionLabel(
    val isPerServingSource: Boolean,
    val isVolumeBasis: Boolean,
    val servingAmount: Double?,
    val kcalPer100: Double? = null,
    val proteinPer100: Double? = null,
    val carbsPer100: Double? = null,
    val fatPer100: Double? = null,
    val sugarPer100: Double? = null,
    val fiberPer100: Double? = null,
    val satFatPer100: Double? = null,
    val sodiumMgPer100: Double? = null,
    val addedSugarPer100: Double? = null,
    val vitaminDMcgPer100: Double? = null,
    val calciumMgPer100: Double? = null,
    val ironMgPer100: Double? = null,
    val potassiumMgPer100: Double? = null
) {
    val populatedFieldCount: Int
        get() = listOf(
            kcalPer100, proteinPer100, carbsPer100, fatPer100,
            sugarPer100, fiberPer100, satFatPer100, sodiumMgPer100, addedSugarPer100
        ).count { it != null }

    fun toEditorFieldMap(): Map<Int, String> = buildMap {
        fun fmt(v: Double): String {
            val rounded = (v * 100.0).roundToInt() / 100.0
            return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
        }
        kcalPer100?.let { put(0, fmt(it)) }
        proteinPer100?.let { put(1, fmt(it)) }
        carbsPer100?.let { put(2, fmt(it)) }
        fatPer100?.let { put(3, fmt(it)) }
        sugarPer100?.let { put(4, fmt(it)) }
        fiberPer100?.let { put(5, fmt(it)) }
        satFatPer100?.let { put(6, fmt(it)) }
        sodiumMgPer100?.let { put(7, fmt(it)) }
        addedSugarPer100?.let { put(8, fmt(it)) }
    }
}

object NutritionLabelOcrParser {

    private const val KJ_PER_KCAL = 4.184
    private const val OZ_TO_G = 28.3495
    private const val FL_OZ_TO_ML = 29.5735

    private val per100HeaderRegex = Regex("""(?i)\bper\s*100\s*(g|ml)\b""")
    private val servingGramsRegex = Regex("""(?i)(?:serving\s*size|portion)[^\n]{0,40}?\(?(\d+(?:[.,]\d+)?)\s*g\b""")
    private val servingMlRegex = Regex("""(?i)(?:serving\s*size|portion)[^\n]{0,40}?\(?(\d+(?:[.,]\d+)?)\s*ml\b""")
    private val servingFlOzRegex = Regex("""(?i)(?:serving\s*size|portion)[^\n]{0,40}?\(?(\d+(?:[.,]\d+)?)\s*fl\.?\s*oz\b""")
    private val servingOzRegex = Regex("""(?i)(?:serving\s*size|portion)[^\n]{0,40}?\(?(\d+(?:[.,]\d+)?)\s*oz\b""")

    private val kcalRegex = Regex("""(?i)(?:calories|energy)\s*[:\-]?\s*(?:(?:\d+(?:[.,]\d+)?)\s*kj\s*[/|]\s*)?(\d+(?:[.,]\d+)?)\s*(?:kcal)?(?:\b|$)""")
    private val kjOnlyRegex = Regex("""(?i)(?:energy|énergie|energie)\s*[:\-]?\s*(\d+(?:[.,]\d+)?)\s*kj\b""")
    private val proteinRegex = Regex("""(?i)\b(?:proteins?|protéines?|eiweiss|eiweiß)\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*g\b""")
    private val carbsRegex = Regex("""(?i)\b(?:total\s+carbohydrates?|carbohydrates?|carbs|glucides|kohlenhydrate)\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*g\b""")
    private val fatRegex = Regex("""(?i)\b(?:total\s+fat|fat|matières\s+grasses|fett)\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*g\b""")
    private val satFatRegex = Regex("""(?i)\b(?:saturated\s+fat|saturates|dont\s+acides\s+gras\s+saturés|davon\s+gesättigte)\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*g\b""")
    private val fiberRegex = Regex("""(?i)\b(?:dietary\s+fib(?:er|re)|fib(?:er|re)|ballaststoffe)\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*g\b""")
    private val addedSugarRegex = Regex("""(?i)\b(?:incl(?:udes|\.)?\s*(\d+(?:[.,]\d+)?)\s*g\s*added\s+sugars?|added\s+sugars?\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*g)\b""")
    private val sugarRegex = Regex("""(?i)\b(?:total\s+sugars?|sugars?|dont\s+sucres|davon\s+zucker)\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*g\b""")
    private val sodiumMgRegex = Regex("""(?i)\bsodium\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*(mg|g)\b""")
    private val saltGRegex = Regex("""(?i)\b(?:salt|sel|salz)\s*[:\-]?\s*(<\s*)?(\d+(?:[.,]\d+)?)\s*(g|mg)\b""")
    private val vitDRegex = Regex("""(?i)\bvitamin\s*d\s*[:\-]?\s*(\d+(?:[.,]\d+)?)\s*(mcg|µg|ug)\b""")
    private val calciumRegex = Regex("""(?i)\bcalcium\s*[:\-]?\s*(\d+(?:[.,]\d+)?)\s*mg\b""")
    private val ironRegex = Regex("""(?i)\biron\s*[:\-]?\s*(\d+(?:[.,]\d+)?)\s*mg\b""")
    private val potassiumRegex = Regex("""(?i)\bpotassium\s*[:\-]?\s*(\d+(?:[.,]\d+)?)\s*mg\b""")

    fun parse(rawText: String): ParsedNutritionLabel {
        val normalizedText = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("—", "-")
            .replace("–", "-")

        val per100Match = per100HeaderRegex.find(normalizedText)
        val hasPer100Header = per100Match != null

        val servingG = servingGramsRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()
            ?: servingOzRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()?.times(OZ_TO_G)
        val servingMl = servingMlRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()
            ?: servingFlOzRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()?.times(FL_OZ_TO_ML)

        val isVolumeBasis = when {
            per100Match != null -> per100Match.groupValues[1].equals("ml", ignoreCase = true)
            servingG != null -> false
            servingMl != null -> true
            else -> false
        }
        val servingAmount = if (isVolumeBasis) servingMl else servingG
        val isPerServing = !hasPer100Header && servingAmount != null && servingAmount > 0.0
        val scaleTo100 = if (isPerServing && servingAmount != null) 100.0 / servingAmount else 1.0

        fun Double?.scaled(): Double? = this?.takeIf { it.isFinite() && it >= 0.0 }?.times(scaleTo100)

        val rawKcal = extractEnergyKcal(normalizedText)
        val rawProtein = extractMassGrams(proteinRegex, normalizedText)
        val rawCarbs = extractMassGrams(carbsRegex, normalizedText)
        val rawFat = extractMassGrams(fatRegex, normalizedText)
        val rawSatFat = extractMassGrams(satFatRegex, normalizedText)
        val rawFiber = extractMassGrams(fiberRegex, normalizedText)
        val rawAddedSugar = extractAddedSugar(normalizedText)
        val rawSugar = extractSugarExcludingAdded(normalizedText)
        val rawSodiumMg = extractSodiumMg(normalizedText)
        val rawVitDMcg = vitDRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()
        val rawCalciumMg = calciumRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()
        val rawIronMg = ironRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()
        val rawPotassiumMg = potassiumRegex.find(normalizedText)?.groupValues?.getOrNull(1)?.toDecimal()

        return ParsedNutritionLabel(
            isPerServingSource = isPerServing,
            isVolumeBasis = isVolumeBasis,
            servingAmount = servingAmount?.let { (it * 10.0).roundToInt() / 10.0 },
            kcalPer100 = rawKcal.scaled(),
            proteinPer100 = rawProtein.scaled(),
            carbsPer100 = rawCarbs.scaled(),
            fatPer100 = rawFat.scaled(),
            sugarPer100 = rawSugar.scaled(),
            fiberPer100 = rawFiber.scaled(),
            satFatPer100 = rawSatFat.scaled(),
            sodiumMgPer100 = rawSodiumMg.scaled(),
            addedSugarPer100 = rawAddedSugar.scaled(),
            vitaminDMcgPer100 = rawVitDMcg.scaled(),
            calciumMgPer100 = rawCalciumMg.scaled(),
            ironMgPer100 = rawIronMg.scaled(),
            potassiumMgPer100 = rawPotassiumMg.scaled()
        )
    }

    private fun extractEnergyKcal(text: String): Double? {
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.contains("calories from fat", ignoreCase = true)) continue
            val m = kcalRegex.find(trimmed)
            if (m != null) {
                val value = m.groupValues[1].toDecimal() ?: continue
                // Reject lines that only had kJ with no kcal match (regex wouldn't hit kJ unless unitless)
                if (trimmed.contains("kj", ignoreCase = true) && !trimmed.contains("kcal", ignoreCase = true) && !trimmed.contains("calories", ignoreCase = true)) {
                    continue
                }
                return value
            }
        }
        val kjMatch = kjOnlyRegex.find(text)?.groupValues?.getOrNull(1)?.toDecimal()
        return kjMatch?.div(KJ_PER_KCAL)
    }

    private fun extractMassGrams(regex: Regex, text: String): Double? {
        val m = regex.find(text) ?: return null
        val isLessThan = m.groupValues[1].isNotBlank()
        val num = m.groupValues[2].toDecimal() ?: return null
        return if (isLessThan && num <= 1.0) 0.5 else num
    }

    private fun extractAddedSugar(text: String): Double? {
        val m = addedSugarRegex.find(text) ?: return null
        val first = m.groupValues.getOrNull(1)?.toDecimal()
        if (first != null) return first
        val isLessThan = m.groupValues.getOrNull(2).orEmpty().isNotBlank()
        val second = m.groupValues.getOrNull(3)?.toDecimal() ?: return null
        return if (isLessThan && second <= 1.0) 0.5 else second
    }

    private fun extractSugarExcludingAdded(text: String): Double? {
        for (line in text.lineSequence()) {
            if (line.contains("added sugar", ignoreCase = true) && !line.contains("total sugar", ignoreCase = true)) continue
            val m = sugarRegex.find(line) ?: continue
            val isLessThan = m.groupValues[1].isNotBlank()
            val num = m.groupValues[2].toDecimal() ?: continue
            return if (isLessThan && num <= 1.0) 0.5 else num
        }
        return null
    }

    private fun extractSodiumMg(text: String): Double? {
        val sodium = sodiumMgRegex.find(text)
        if (sodium != null) {
            val isLessThan = sodium.groupValues[1].isNotBlank()
            val num = sodium.groupValues[2].toDecimal()
            val unit = sodium.groupValues[3].lowercase()
            if (num != null) {
                val base = if (isLessThan && num <= 5.0) 0.0 else num
                return if (unit == "g") base * 1000.0 else base
            }
        }
        val salt = saltGRegex.find(text) ?: return null
        val saltNum = salt.groupValues[2].toDecimal() ?: return null
        val unit = salt.groupValues[3].lowercase()
        val saltGrams = if (unit == "mg") saltNum / 1000.0 else saltNum
        return saltGrams * 400.0 // 1g salt = 400mg sodium (salt / 2.5 * 1000)
    }

    private fun String.toDecimal(): Double? = trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}
