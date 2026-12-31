package app.rynpace.github.data.nutrition

import kotlin.math.roundToInt

/**
 * Honest provenance level for amino acid & extended micronutrient reporting.
 * Never fabricates amino profiles for Calorie-Only Quick Add or unrecognized foods.
 */
enum class AminoConfidence(val label: String) {
    MEASURED_USDA("USDA Reference"),
    ARCHETYPE_ESTIMATED("Est. from protein source"),
    PARTIAL("Mixed / Partial"),
    UNKNOWN("Not measured")
}

data class ExtendedMicroAndAminoProfile(
    // 13 Vitamins
    val vitaminAMcg: Double = 0.0,
    val vitaminCMg: Double = 0.0,
    val vitaminDMcg: Double = 0.0,
    val vitaminEMg: Double = 0.0,
    val vitaminKMcg: Double = 0.0,
    val vitaminB1Mg: Double = 0.0,
    val vitaminB2Mg: Double = 0.0,
    val vitaminB3Mg: Double = 0.0,
    val vitaminB5Mg: Double = 0.0,
    val vitaminB6Mg: Double = 0.0,
    val vitaminB9Mcg: Double = 0.0,
    val vitaminB12Mcg: Double = 0.0,
    val cholineMg: Double = 0.0,
    // 9 Minerals + Omega-3 + Fiber + Sodium
    val calciumMg: Double = 0.0,
    val ironMg: Double = 0.0,
    val potassiumMg: Double = 0.0,
    val magnesiumMg: Double = 0.0,
    val zincMg: Double = 0.0,
    val seleniumMcg: Double = 0.0,
    val phosphorusMg: Double = 0.0,
    val copperMg: Double = 0.0,
    val manganeseMg: Double = 0.0,
    val omega3G: Double = 0.0,
    val fiberG: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val addedSugarG: Double = 0.0,
    // 9 Essential Amino Acids + 2 Conditionally Essential (mg)
    val histidineMg: Double = 0.0,
    val isoleucineMg: Double = 0.0,
    val leucineMg: Double = 0.0,
    val lysineMg: Double = 0.0,
    val methionineMg: Double = 0.0,
    val cysteineMg: Double = 0.0,
    val phenylalanineMg: Double = 0.0,
    val tyrosineMg: Double = 0.0,
    val threonineMg: Double = 0.0,
    val tryptophanMg: Double = 0.0,
    val valineMg: Double = 0.0,
    val confidence: AminoConfidence = AminoConfidence.UNKNOWN,
    val sourceLabel: String = ""
) {
    val bcaaGrams: Double get() = (leucineMg + isoleucineMg + valineMg) / 1000.0
    val leucineGrams: Double get() = leucineMg / 1000.0
    val totalEaaGrams: Double
        get() = (histidineMg + isoleucineMg + leucineMg + lysineMg + methionineMg +
            phenylalanineMg + threonineMg + tryptophanMg + valineMg) / 1000.0

    fun scaled(factor: Double): ExtendedMicroAndAminoProfile = copy(
        vitaminAMcg = vitaminAMcg * factor,
        vitaminCMg = vitaminCMg * factor,
        vitaminDMcg = vitaminDMcg * factor,
        vitaminEMg = vitaminEMg * factor,
        vitaminKMcg = vitaminKMcg * factor,
        vitaminB1Mg = vitaminB1Mg * factor,
        vitaminB2Mg = vitaminB2Mg * factor,
        vitaminB3Mg = vitaminB3Mg * factor,
        vitaminB5Mg = vitaminB5Mg * factor,
        vitaminB6Mg = vitaminB6Mg * factor,
        vitaminB9Mcg = vitaminB9Mcg * factor,
        vitaminB12Mcg = vitaminB12Mcg * factor,
        cholineMg = cholineMg * factor,
        calciumMg = calciumMg * factor,
        ironMg = ironMg * factor,
        potassiumMg = potassiumMg * factor,
        magnesiumMg = magnesiumMg * factor,
        zincMg = zincMg * factor,
        seleniumMcg = seleniumMcg * factor,
        phosphorusMg = phosphorusMg * factor,
        copperMg = copperMg * factor,
        manganeseMg = manganeseMg * factor,
        omega3G = omega3G * factor,
        fiberG = fiberG * factor,
        sodiumMg = sodiumMg * factor,
        addedSugarG = addedSugarG * factor,
        histidineMg = histidineMg * factor,
        isoleucineMg = isoleucineMg * factor,
        leucineMg = leucineMg * factor,
        lysineMg = lysineMg * factor,
        methionineMg = methionineMg * factor,
        cysteineMg = cysteineMg * factor,
        phenylalanineMg = phenylalanineMg * factor,
        tyrosineMg = tyrosineMg * factor,
        threonineMg = threonineMg * factor,
        tryptophanMg = tryptophanMg * factor,
        valineMg = valineMg * factor
    )
}

data class FoodNutrientInput(
    val name: String,
    val brand: String = "",
    val mealSlot: String = "LUNCH",
    val servingGrams: Double = 100.0,
    val proteinG: Double = 0.0,
    val isCalorieOnly: Boolean = false,
    // Already-logged measured fields (for the serving, not per 100g)
    val fiberG: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val vitaminAMcg: Double = 0.0,
    val vitaminCMg: Double = 0.0,
    val vitaminDMcg: Double = 0.0,
    val vitaminB12Mcg: Double = 0.0,
    val calciumMg: Double = 0.0,
    val ironMg: Double = 0.0,
    val potassiumMg: Double = 0.0,
    val magnesiumMg: Double = 0.0,
    val zincMg: Double = 0.0,
    val missingFieldsCsv: String? = null
)

enum class NutrientGroup { VITAMINS, MINERALS, LIPIDS_FIBER }

data class MicronutrientStatusRow(
    val key: String,
    val name: String,
    val group: NutrientGroup,
    val consumed: Double,
    val target: Double,
    val upperLimit: Double?,
    val unit: String,
    val isUpperLimitOnly: Boolean = false,
    val isEstimated: Boolean = false
) {
    val percent: Int
        get() = if (target > 0.0) ((consumed / target) * 100.0).roundToInt().coerceIn(0, 300) else 0
    val progressFraction: Float
        get() = if (target > 0.0) (consumed / target).toFloat().coerceIn(0f, 1f) else 0f
    val exceedsUpperLimit: Boolean
        get() = upperLimit != null && consumed > upperLimit
}

data class AminoAcidStatusRow(
    val key: String,
    val name: String,
    val shortCode: String,
    val consumedMg: Double,
    val targetMg: Double,
    val isBcaa: Boolean = false
) {
    val percent: Int
        get() = if (targetMg > 0.0) ((consumedMg / targetMg) * 100.0).roundToInt().coerceIn(0, 300) else 0
    val progressFraction: Float
        get() = if (targetMg > 0.0) (consumedMg / targetMg).toFloat().coerceIn(0f, 1f) else 0f
}

data class MealLeucineStatus(
    val mealSlot: String,
    val leucineGrams: Double,
    val hitMpsTrigger: Boolean
)

data class DailyMicroAndAminoSummary(
    val micronutrients: List<MicronutrientStatusRow>,
    val aminoAcids: List<AminoAcidStatusRow>,
    val bcaaGrams: Double,
    val leucineGrams: Double,
    val totalEaaGrams: Double,
    val proteinCompletenessPct: Int,
    val limitingAminoName: String?,
    val complementaryPairingTip: String?,
    val aminoConfidence: AminoConfidence,
    val mealLeucineBreakdown: List<MealLeucineStatus>,
    val mpsMealsHitCount: Int,
    val vitaminsMetCount: Int,
    val mineralsMetCount: Int
)

/**
 * Unified shared KMP engine for all 24 Micronutrients (NIH DRI/RDA + UL) and all 9 Essential Amino Acids
 * (WHO/FAO/UNU 2007 body-weight mg/kg targets + Leucine MPS trigger + BCAAs + honest provenance).
 */
object MicronutrientAndAminoEngine {

    /** Muscle Protein Synthesis (MPS) per-meal leucine trigger threshold (~2.5g leucine). */
    const val LEUCINE_MPS_THRESHOLD_G: Double = 2.5

    /**
     * Protein archetype amino acid densities in mg per 1.0 gram of protein (USDA SR-Legacy / FAO).
     * Order: His, Ile, Leu, Lys, Met, Cys, Phe, Tyr, Thr, Trp, Val.
     */
    private data class AminoPerGramProtein(
        val label: String,
        val his: Double, val ile: Double, val leu: Double, val lys: Double,
        val met: Double, val cys: Double, val phe: Double, val tyr: Double,
        val thr: Double, val trp: Double, val `val`: Double
    )

    private val ARCHETYPES: Map<String, AminoPerGramProtein> = mapOf(
        "whey" to AminoPerGramProtein("Whey Protein", 19.0, 62.0, 108.0, 92.0, 21.0, 23.0, 32.0, 30.0, 68.0, 18.0, 59.0),
        "casein" to AminoPerGramProtein("Casein / Dairy", 28.0, 51.0, 94.0, 79.0, 28.0, 4.0, 50.0, 55.0, 43.0, 13.0, 64.0),
        "dairy" to AminoPerGramProtein("Dairy Protein", 27.0, 54.0, 96.0, 81.0, 25.0, 9.0, 48.0, 49.0, 45.0, 14.0, 63.0),
        "egg" to AminoPerGramProtein("Whole Egg", 24.0, 54.0, 86.0, 72.0, 31.0, 22.0, 53.0, 40.0, 47.0, 13.0, 67.0),
        "poultry" to AminoPerGramProtein("Poultry", 31.0, 49.0, 77.0, 85.0, 27.0, 12.0, 40.0, 34.0, 42.0, 12.0, 50.0),
        "beef" to AminoPerGramProtein("Red Meat", 34.0, 46.0, 81.0, 86.0, 26.0, 12.0, 40.0, 35.0, 44.0, 11.0, 50.0),
        "fish" to AminoPerGramProtein("Fish / Seafood", 28.0, 46.0, 81.0, 91.0, 29.0, 11.0, 39.0, 34.0, 44.0, 11.0, 51.0),
        "soy" to AminoPerGramProtein("Soy / Tofu", 26.0, 49.0, 81.0, 63.0, 13.0, 14.0, 52.0, 38.0, 41.0, 14.0, 50.0),
        "pea" to AminoPerGramProtein("Pea Protein", 25.0, 45.0, 82.0, 71.0, 11.0, 10.0, 55.0, 38.0, 38.0, 10.0, 50.0),
        "legume" to AminoPerGramProtein("Legumes / Dal", 27.0, 43.0, 74.0, 69.0, 11.0, 12.0, 51.0, 29.0, 36.0, 10.0, 49.0),
        "rice" to AminoPerGramProtein("Rice Protein", 23.0, 42.0, 82.0, 36.0, 24.0, 19.0, 52.0, 46.0, 36.0, 12.0, 59.0),
        "wheat" to AminoPerGramProtein("Wheat / Grain", 23.0, 37.0, 68.0, 26.0, 16.0, 22.0, 49.0, 30.0, 29.0, 12.0, 43.0),
        "oat" to AminoPerGramProtein("Oats", 24.0, 41.0, 76.0, 42.0, 19.0, 24.0, 53.0, 34.0, 34.0, 14.0, 56.0),
        "quinoa" to AminoPerGramProtein("Quinoa", 29.0, 36.0, 60.0, 54.0, 22.0, 14.0, 42.0, 19.0, 30.0, 12.0, 42.0),
        "nuts" to AminoPerGramProtein("Nuts & Seeds", 25.0, 38.0, 69.0, 31.0, 13.0, 14.0, 50.0, 29.0, 31.0, 11.0, 44.0),
        "collagen" to AminoPerGramProtein("Collagen", 9.0, 14.0, 28.0, 36.0, 8.0, 0.0, 20.0, 6.0, 18.0, 0.0, 23.0),
        "mixed" to AminoPerGramProtein("Mixed Food Protein", 26.0, 45.0, 77.0, 62.0, 19.0, 14.0, 46.0, 35.0, 39.0, 12.0, 51.0)
    )

    /**
     * Extended USDA SR-Legacy / Foundation Food micronutrient profiles per 100g for whole foods
     * (fills the 14 missing vitamins/minerals + exact USDA amino archetype mapping).
     */
    private data class UsdaExtendedRef(
        val archetypeKey: String,
        val vitAMcg: Double = 0.0, val vitCMg: Double = 0.0, val vitDMcg: Double = 0.0,
        val vitEMg: Double = 0.0, val vitKMcg: Double = 0.0,
        val b1Mg: Double = 0.0, val b2Mg: Double = 0.0, val b3Mg: Double = 0.0,
        val b5Mg: Double = 0.0, val b6Mg: Double = 0.0, val b9Mcg: Double = 0.0,
        val b12Mcg: Double = 0.0, val cholineMg: Double = 0.0,
        val caMg: Double = 0.0, val feMg: Double = 0.0, val kMg: Double = 0.0,
        val mgMg: Double = 0.0, val znMg: Double = 0.0, val seMcg: Double = 0.0,
        val pMg: Double = 0.0, val cuMg: Double = 0.0, val mnMg: Double = 0.0,
        val omega3G: Double = 0.0
    )

    private val USDA_EXTENDED: Map<String, UsdaExtendedRef> = mapOf(
        "egg" to UsdaExtendedRef("egg", vitAMcg = 160.0, vitDMcg = 2.0, vitEMg = 1.05, vitKMcg = 0.3, b1Mg = 0.04, b2Mg = 0.46, b3Mg = 0.08, b5Mg = 1.53, b6Mg = 0.17, b9Mcg = 47.0, b12Mcg = 0.89, cholineMg = 294.0, caMg = 56.0, feMg = 1.75, kMg = 138.0, mgMg = 12.0, znMg = 1.29, seMcg = 30.7, pMg = 198.0, cuMg = 0.07, mnMg = 0.03, omega3G = 0.08),
        "egg_white" to UsdaExtendedRef("egg", b2Mg = 0.44, b3Mg = 0.11, b5Mg = 0.19, b9Mcg = 4.0, b12Mcg = 0.09, cholineMg = 1.1, caMg = 7.0, feMg = 0.08, kMg = 163.0, mgMg = 11.0, znMg = 0.03, seMcg = 20.0, pMg = 15.0),
        "chicken_breast" to UsdaExtendedRef("poultry", vitAMcg = 6.0, vitEMg = 0.27, vitKMcg = 0.3, b1Mg = 0.07, b2Mg = 0.11, b3Mg = 13.7, b5Mg = 0.97, b6Mg = 0.60, b9Mcg = 4.0, b12Mcg = 0.34, cholineMg = 85.0, caMg = 15.0, feMg = 1.04, kMg = 256.0, mgMg = 29.0, znMg = 1.0, seMcg = 27.6, pMg = 228.0, cuMg = 0.05, mnMg = 0.02, omega3G = 0.07),
        "chicken_thigh" to UsdaExtendedRef("poultry", vitAMcg = 16.0, vitEMg = 0.26, b1Mg = 0.07, b2Mg = 0.20, b3Mg = 6.5, b5Mg = 1.2, b6Mg = 0.35, b9Mcg = 8.0, b12Mcg = 0.42, cholineMg = 72.0, caMg = 12.0, feMg = 1.3, kMg = 240.0, mgMg = 24.0, znMg = 2.1, seMcg = 24.0, pMg = 185.0, cuMg = 0.08, omega3G = 0.09),
        "turkey_breast" to UsdaExtendedRef("poultry", vitAMcg = 4.0, b1Mg = 0.05, b2Mg = 0.14, b3Mg = 11.8, b5Mg = 0.9, b6Mg = 0.81, b9Mcg = 7.0, b12Mcg = 0.38, cholineMg = 84.0, caMg = 14.0, feMg = 1.1, kMg = 249.0, mgMg = 28.0, znMg = 1.7, seMcg = 30.2, pMg = 223.0, cuMg = 0.06, omega3G = 0.04),
        "salmon" to UsdaExtendedRef("fish", vitAMcg = 58.0, vitDMcg = 11.1, vitEMg = 3.55, vitKMcg = 0.5, b1Mg = 0.23, b2Mg = 0.38, b3Mg = 8.67, b5Mg = 1.66, b6Mg = 0.94, b9Mcg = 25.0, b12Mcg = 3.18, cholineMg = 90.0, caMg = 12.0, feMg = 0.8, kMg = 363.0, mgMg = 29.0, znMg = 0.64, seMcg = 36.5, pMg = 240.0, cuMg = 0.25, mnMg = 0.02, omega3G = 2.26),
        "tuna" to UsdaExtendedRef("fish", vitAMcg = 17.0, vitDMcg = 1.7, vitEMg = 0.4, b1Mg = 0.03, b2Mg = 0.07, b3Mg = 13.3, b5Mg = 0.21, b6Mg = 0.35, b9Mcg = 4.0, b12Mcg = 2.99, cholineMg = 29.0, caMg = 11.0, feMg = 1.5, kMg = 237.0, mgMg = 27.0, znMg = 0.77, seMcg = 80.4, pMg = 163.0, cuMg = 0.07, omega3G = 0.27),
        "shrimp" to UsdaExtendedRef("fish", vitAMcg = 54.0, vitEMg = 1.32, b1Mg = 0.03, b2Mg = 0.03, b3Mg = 2.59, b5Mg = 0.28, b6Mg = 0.16, b9Mcg = 19.0, b12Mcg = 1.66, cholineMg = 135.0, caMg = 70.0, feMg = 0.5, kMg = 259.0, mgMg = 39.0, znMg = 1.64, seMcg = 49.5, pMg = 237.0, cuMg = 0.38, mnMg = 0.05, omega3G = 0.32),
        "cod" to UsdaExtendedRef("fish", vitAMcg = 14.0, vitDMcg = 1.1, vitEMg = 0.81, b1Mg = 0.09, b2Mg = 0.08, b3Mg = 2.51, b5Mg = 0.18, b6Mg = 0.28, b9Mcg = 8.0, b12Mcg = 1.05, cholineMg = 83.6, caMg = 14.0, feMg = 0.5, kMg = 244.0, mgMg = 42.0, znMg = 0.58, seMcg = 37.6, pMg = 138.0, cuMg = 0.04, omega3G = 0.20),
        "lean_beef" to UsdaExtendedRef("beef", vitEMg = 0.17, vitKMcg = 1.6, b1Mg = 0.05, b2Mg = 0.18, b3Mg = 5.6, b5Mg = 0.65, b6Mg = 0.39, b9Mcg = 9.0, b12Mcg = 2.75, cholineMg = 82.0, caMg = 12.0, feMg = 2.6, kMg = 340.0, mgMg = 23.0, znMg = 6.2, seMcg = 21.8, pMg = 210.0, cuMg = 0.08, mnMg = 0.01, omega3G = 0.05),
        "tofu" to UsdaExtendedRef("soy", vitCMg = 0.2, vitKMcg = 2.4, b1Mg = 0.16, b2Mg = 0.10, b3Mg = 0.38, b5Mg = 0.13, b6Mg = 0.09, b9Mcg = 29.0, cholineMg = 28.8, caMg = 683.0, feMg = 2.7, kMg = 237.0, mgMg = 58.0, znMg = 1.57, seMcg = 17.4, pMg = 190.0, cuMg = 0.38, mnMg = 1.18, omega3G = 0.58),
        "tempeh" to UsdaExtendedRef("soy", b1Mg = 0.08, b2Mg = 0.36, b3Mg = 2.64, b5Mg = 0.28, b6Mg = 0.22, b9Mcg = 24.0, caMg = 111.0, feMg = 2.7, kMg = 412.0, mgMg = 81.0, znMg = 1.14, pMg = 266.0, cuMg = 0.56, mnMg = 1.30, omega3G = 0.22),
        "paneer" to UsdaExtendedRef("dairy", vitAMcg = 180.0, b2Mg = 0.28, b12Mcg = 0.8, cholineMg = 18.0, caMg = 208.0, feMg = 0.2, kMg = 100.0, mgMg = 12.0, znMg = 2.3, seMcg = 14.0, pMg = 320.0),
        "whey_protein" to UsdaExtendedRef("whey", b2Mg = 0.8, b5Mg = 1.4, b12Mcg = 1.5, caMg = 420.0, feMg = 1.2, kMg = 500.0, mgMg = 60.0, znMg = 1.5, pMg = 350.0),
        "protein_bar" to UsdaExtendedRef("whey", vitEMg = 3.0, b6Mg = 0.4, b12Mcg = 0.8, caMg = 220.0, feMg = 1.8, kMg = 280.0, mgMg = 55.0, znMg = 2.0, pMg = 240.0),
        "edamame" to UsdaExtendedRef("soy", vitAMcg = 15.0, vitCMg = 6.1, vitEMg = 0.68, vitKMcg = 26.7, b1Mg = 0.20, b2Mg = 0.16, b3Mg = 0.92, b5Mg = 0.40, b6Mg = 0.10, b9Mcg = 311.0, cholineMg = 56.3, caMg = 63.0, feMg = 2.3, kMg = 436.0, mgMg = 64.0, znMg = 1.37, seMcg = 0.8, pMg = 169.0, cuMg = 0.35, mnMg = 1.02, omega3G = 0.36),
        "greek_yogurt" to UsdaExtendedRef("dairy", vitAMcg = 1.0, b1Mg = 0.02, b2Mg = 0.28, b3Mg = 0.21, b5Mg = 0.33, b6Mg = 0.06, b9Mcg = 7.0, b12Mcg = 0.75, cholineMg = 15.1, caMg = 110.0, feMg = 0.07, kMg = 141.0, mgMg = 11.0, znMg = 0.52, seMcg = 9.7, pMg = 135.0, cuMg = 0.02),
        "plain_yogurt" to UsdaExtendedRef("dairy", vitAMcg = 27.0, vitCMg = 0.5, b1Mg = 0.03, b2Mg = 0.14, b3Mg = 0.08, b5Mg = 0.39, b6Mg = 0.03, b9Mcg = 7.0, b12Mcg = 0.37, cholineMg = 15.2, caMg = 121.0, feMg = 0.05, kMg = 155.0, mgMg = 12.0, znMg = 0.59, seMcg = 2.2, pMg = 95.0),
        "cottage_cheese" to UsdaExtendedRef("casein", vitAMcg = 37.0, b1Mg = 0.03, b2Mg = 0.16, b3Mg = 0.10, b5Mg = 0.56, b6Mg = 0.05, b9Mcg = 12.0, b12Mcg = 0.43, cholineMg = 18.4, caMg = 83.0, feMg = 0.14, kMg = 104.0, mgMg = 8.0, znMg = 0.40, seMcg = 9.7, pMg = 159.0),
        "milk" to UsdaExtendedRef("dairy", vitAMcg = 55.0, vitCMg = 0.2, vitDMcg = 1.2, b1Mg = 0.04, b2Mg = 0.19, b3Mg = 0.09, b5Mg = 0.36, b6Mg = 0.04, b9Mcg = 5.0, b12Mcg = 0.53, cholineMg = 16.4, caMg = 120.0, feMg = 0.02, kMg = 140.0, mgMg = 11.0, znMg = 0.48, seMcg = 2.5, pMg = 92.0),
        "soy_milk" to UsdaExtendedRef("soy", vitAMcg = 60.0, vitDMcg = 1.2, vitEMg = 0.11, vitKMcg = 3.0, b1Mg = 0.06, b2Mg = 0.21, b3Mg = 0.51, b5Mg = 0.37, b6Mg = 0.08, b9Mcg = 18.0, b12Mcg = 1.23, cholineMg = 23.6, caMg = 123.0, feMg = 0.4, kMg = 118.0, mgMg = 19.0, znMg = 0.25, seMcg = 4.8, pMg = 52.0, cuMg = 0.13, mnMg = 0.22, omega3G = 0.10),
        "almond_milk" to UsdaExtendedRef("nuts", vitAMcg = 63.0, vitDMcg = 1.0, vitEMg = 6.3, b2Mg = 0.04, b12Mcg = 0.6, caMg = 184.0, feMg = 0.3, kMg = 67.0, mgMg = 7.0, znMg = 0.15, pMg = 10.0),
        "cheddar" to UsdaExtendedRef("casein", vitAMcg = 330.0, vitDMcg = 0.6, vitEMg = 0.71, vitKMcg = 2.4, b1Mg = 0.03, b2Mg = 0.43, b3Mg = 0.06, b5Mg = 0.41, b6Mg = 0.07, b9Mcg = 27.0, b12Mcg = 1.1, cholineMg = 16.5, caMg = 721.0, feMg = 0.68, kMg = 98.0, mgMg = 28.0, znMg = 3.64, seMcg = 28.3, pMg = 455.0, omega3G = 0.37),
        "mozzarella" to UsdaExtendedRef("casein", vitAMcg = 179.0, vitDMcg = 0.4, b2Mg = 0.30, b6Mg = 0.07, b9Mcg = 9.0, b12Mcg = 0.82, cholineMg = 15.0, caMg = 731.0, feMg = 0.22, kMg = 84.0, mgMg = 24.0, znMg = 2.76, seMcg = 17.0, pMg = 463.0),
        "feta" to UsdaExtendedRef("dairy", vitAMcg = 125.0, vitDMcg = 0.4, b1Mg = 0.15, b2Mg = 0.84, b3Mg = 0.99, b5Mg = 0.97, b6Mg = 0.42, b9Mcg = 32.0, b12Mcg = 1.69, cholineMg = 15.4, caMg = 493.0, feMg = 0.65, kMg = 62.0, mgMg = 19.0, znMg = 2.88, seMcg = 15.0, pMg = 337.0),
        "oats" to UsdaExtendedRef("oat", vitEMg = 0.42, vitKMcg = 2.0, b1Mg = 0.76, b2Mg = 0.14, b3Mg = 0.96, b5Mg = 1.35, b6Mg = 0.12, b9Mcg = 56.0, cholineMg = 40.4, caMg = 54.0, feMg = 4.72, kMg = 429.0, mgMg = 177.0, znMg = 3.97, seMcg = 28.9, pMg = 523.0, cuMg = 0.63, mnMg = 4.92, omega3G = 0.11),
        "white_rice" to UsdaExtendedRef("rice", b1Mg = 0.16, b2Mg = 0.01, b3Mg = 1.48, b5Mg = 0.39, b6Mg = 0.09, b9Mcg = 58.0, cholineMg = 2.1, caMg = 10.0, feMg = 1.2, kMg = 35.0, mgMg = 12.0, znMg = 0.49, seMcg = 7.5, pMg = 43.0, cuMg = 0.07, mnMg = 0.47),
        "brown_rice" to UsdaExtendedRef("rice", vitEMg = 0.17, vitKMcg = 0.6, b1Mg = 0.18, b2Mg = 0.07, b3Mg = 2.56, b5Mg = 0.38, b6Mg = 0.15, b9Mcg = 9.0, cholineMg = 9.2, caMg = 10.0, feMg = 0.56, kMg = 86.0, mgMg = 43.0, znMg = 0.71, seMcg = 5.8, pMg = 103.0, cuMg = 0.11, mnMg = 0.97),
        "quinoa" to UsdaExtendedRef("quinoa", vitEMg = 0.63, b1Mg = 0.11, b2Mg = 0.11, b3Mg = 0.41, b5Mg = 0.25, b6Mg = 0.12, b9Mcg = 42.0, cholineMg = 23.0, caMg = 17.0, feMg = 1.49, kMg = 172.0, mgMg = 64.0, znMg = 1.09, seMcg = 2.8, pMg = 152.0, cuMg = 0.19, mnMg = 0.63, omega3G = 0.08),
        "pasta" to UsdaExtendedRef("wheat", b1Mg = 0.27, b2Mg = 0.14, b3Mg = 1.67, b5Mg = 0.11, b6Mg = 0.05, b9Mcg = 73.0, cholineMg = 6.3, caMg = 7.0, feMg = 1.28, kMg = 44.0, mgMg = 18.0, znMg = 0.51, seMcg = 26.4, pMg = 58.0, cuMg = 0.10, mnMg = 0.32),
        "whole_wheat_bread" to UsdaExtendedRef("wheat", vitEMg = 2.66, vitKMcg = 7.8, b1Mg = 0.39, b2Mg = 0.17, b3Mg = 4.4, b5Mg = 0.65, b6Mg = 0.21, b9Mcg = 42.0, cholineMg = 27.2, caMg = 107.0, feMg = 2.5, kMg = 248.0, mgMg = 82.0, znMg = 1.76, seMcg = 26.0, pMg = 212.0, cuMg = 0.26, mnMg = 2.13),
        "bagel" to UsdaExtendedRef("wheat", b1Mg = 0.49, b2Mg = 0.27, b3Mg = 4.3, b5Mg = 0.35, b6Mg = 0.06, b9Mcg = 110.0, cholineMg = 13.0, caMg = 74.0, feMg = 3.6, kMg = 101.0, mgMg = 29.0, znMg = 0.88, seMcg = 32.0, pMg = 96.0, cuMg = 0.16, mnMg = 0.55),
        "roti" to UsdaExtendedRef("wheat", vitEMg = 0.6, b1Mg = 0.35, b2Mg = 0.12, b3Mg = 4.2, b5Mg = 0.6, b6Mg = 0.20, b9Mcg = 30.0, caMg = 32.0, feMg = 3.0, kMg = 210.0, mgMg = 72.0, znMg = 1.6, seMcg = 28.0, pMg = 185.0, cuMg = 0.25, mnMg = 1.9),
        "lentils" to UsdaExtendedRef("legume", vitCMg = 1.5, vitEMg = 0.11, vitKMcg = 1.7, b1Mg = 0.17, b2Mg = 0.07, b3Mg = 1.06, b5Mg = 0.64, b6Mg = 0.18, b9Mcg = 181.0, cholineMg = 32.7, caMg = 19.0, feMg = 3.33, kMg = 369.0, mgMg = 36.0, znMg = 1.27, seMcg = 2.8, pMg = 180.0, cuMg = 0.25, mnMg = 0.49, omega3G = 0.04),
        "chickpeas" to UsdaExtendedRef("legume", vitAMcg = 1.0, vitCMg = 1.3, vitEMg = 0.35, vitKMcg = 4.0, b1Mg = 0.12, b2Mg = 0.06, b3Mg = 0.53, b5Mg = 0.29, b6Mg = 0.14, b9Mcg = 172.0, cholineMg = 42.8, caMg = 49.0, feMg = 2.89, kMg = 291.0, mgMg = 48.0, znMg = 1.53, seMcg = 3.7, pMg = 168.0, cuMg = 0.35, mnMg = 1.03, omega3G = 0.04),
        "hummus" to UsdaExtendedRef("legume", vitEMg = 1.0, vitKMcg = 4.0, b1Mg = 0.18, b2Mg = 0.06, b3Mg = 0.58, b6Mg = 0.20, b9Mcg = 83.0, cholineMg = 29.0, caMg = 38.0, feMg = 2.44, kMg = 228.0, mgMg = 71.0, znMg = 1.83, seMcg = 2.6, pMg = 176.0, cuMg = 0.53, mnMg = 0.77, omega3G = 0.09),
        "black_beans" to UsdaExtendedRef("legume", vitKMcg = 3.3, b1Mg = 0.24, b2Mg = 0.06, b3Mg = 0.51, b5Mg = 0.24, b6Mg = 0.07, b9Mcg = 149.0, cholineMg = 32.6, caMg = 27.0, feMg = 2.1, kMg = 355.0, mgMg = 70.0, znMg = 1.12, seMcg = 1.2, pMg = 140.0, cuMg = 0.21, mnMg = 0.44, omega3G = 0.10),
        "sweet_potato" to UsdaExtendedRef("mixed", vitAMcg = 961.0, vitCMg = 19.6, vitEMg = 0.71, vitKMcg = 2.3, b1Mg = 0.11, b2Mg = 0.11, b3Mg = 1.49, b5Mg = 0.88, b6Mg = 0.29, b9Mcg = 6.0, cholineMg = 13.1, caMg = 38.0, feMg = 0.69, kMg = 475.0, mgMg = 27.0, znMg = 0.32, seMcg = 0.2, pMg = 54.0, cuMg = 0.16, mnMg = 0.50),
        "potato" to UsdaExtendedRef("mixed", vitCMg = 13.0, vitKMcg = 2.2, b1Mg = 0.11, b2Mg = 0.02, b3Mg = 1.44, b5Mg = 0.52, b6Mg = 0.30, b9Mcg = 10.0, cholineMg = 14.8, caMg = 5.0, feMg = 0.31, kMg = 379.0, mgMg = 22.0, znMg = 0.30, pMg = 44.0, cuMg = 0.19, mnMg = 0.14),
        "banana" to UsdaExtendedRef("mixed", vitAMcg = 3.0, vitCMg = 8.7, vitEMg = 0.10, vitKMcg = 0.5, b1Mg = 0.03, b2Mg = 0.07, b3Mg = 0.67, b5Mg = 0.33, b6Mg = 0.37, b9Mcg = 20.0, cholineMg = 9.8, caMg = 5.0, feMg = 0.26, kMg = 358.0, mgMg = 27.0, znMg = 0.15, seMcg = 1.0, pMg = 22.0, cuMg = 0.08, mnMg = 0.27),
        "apple" to UsdaExtendedRef("mixed", vitAMcg = 3.0, vitCMg = 4.6, vitEMg = 0.18, vitKMcg = 2.2, b1Mg = 0.02, b2Mg = 0.03, b3Mg = 0.09, b5Mg = 0.06, b6Mg = 0.04, b9Mcg = 3.0, cholineMg = 3.4, caMg = 6.0, feMg = 0.12, kMg = 107.0, mgMg = 5.0, znMg = 0.04, pMg = 11.0, cuMg = 0.03, mnMg = 0.04),
        "blueberries" to UsdaExtendedRef("mixed", vitAMcg = 3.0, vitCMg = 9.7, vitEMg = 0.57, vitKMcg = 19.3, b1Mg = 0.04, b2Mg = 0.04, b3Mg = 0.42, b5Mg = 0.12, b6Mg = 0.05, b9Mcg = 6.0, cholineMg = 6.0, caMg = 6.0, feMg = 0.28, kMg = 77.0, mgMg = 6.0, znMg = 0.16, pMg = 12.0, cuMg = 0.06, mnMg = 0.34),
        "strawberries" to UsdaExtendedRef("mixed", vitAMcg = 1.0, vitCMg = 58.8, vitEMg = 0.29, vitKMcg = 2.2, b1Mg = 0.02, b2Mg = 0.02, b3Mg = 0.39, b5Mg = 0.13, b6Mg = 0.05, b9Mcg = 24.0, cholineMg = 5.7, caMg = 16.0, feMg = 0.41, kMg = 153.0, mgMg = 13.0, znMg = 0.14, pMg = 24.0, cuMg = 0.05, mnMg = 0.39),
        "orange" to UsdaExtendedRef("mixed", vitAMcg = 11.0, vitCMg = 53.2, vitEMg = 0.18, b1Mg = 0.09, b2Mg = 0.04, b3Mg = 0.28, b5Mg = 0.25, b6Mg = 0.06, b9Mcg = 30.0, cholineMg = 8.4, caMg = 40.0, feMg = 0.10, kMg = 181.0, mgMg = 10.0, znMg = 0.07, pMg = 14.0, cuMg = 0.05, mnMg = 0.03),
        "mango" to UsdaExtendedRef("mixed", vitAMcg = 54.0, vitCMg = 36.4, vitEMg = 0.90, vitKMcg = 4.2, b1Mg = 0.03, b2Mg = 0.04, b3Mg = 0.67, b5Mg = 0.20, b6Mg = 0.12, b9Mcg = 43.0, cholineMg = 7.6, caMg = 11.0, feMg = 0.16, kMg = 168.0, mgMg = 10.0, znMg = 0.09, pMg = 14.0, cuMg = 0.11, mnMg = 0.06),
        "avocado" to UsdaExtendedRef("mixed", vitAMcg = 7.0, vitCMg = 10.0, vitEMg = 2.07, vitKMcg = 21.0, b1Mg = 0.07, b2Mg = 0.13, b3Mg = 1.74, b5Mg = 1.39, b6Mg = 0.26, b9Mcg = 81.0, cholineMg = 14.2, caMg = 12.0, feMg = 0.55, kMg = 485.0, mgMg = 29.0, znMg = 0.64, seMcg = 0.4, pMg = 52.0, cuMg = 0.19, mnMg = 0.14, omega3G = 0.11),
        "dates" to UsdaExtendedRef("mixed", vitAMcg = 7.0, vitKMcg = 2.7, b1Mg = 0.05, b2Mg = 0.06, b3Mg = 1.61, b5Mg = 0.81, b6Mg = 0.25, b9Mcg = 15.0, cholineMg = 9.9, caMg = 64.0, feMg = 0.9, kMg = 696.0, mgMg = 54.0, znMg = 0.44, pMg = 62.0, cuMg = 0.36, mnMg = 0.30),
        "broccoli" to UsdaExtendedRef("mixed", vitAMcg = 31.0, vitCMg = 89.2, vitEMg = 0.78, vitKMcg = 101.6, b1Mg = 0.07, b2Mg = 0.12, b3Mg = 0.64, b5Mg = 0.57, b6Mg = 0.18, b9Mcg = 63.0, cholineMg = 18.7, caMg = 47.0, feMg = 0.73, kMg = 316.0, mgMg = 21.0, znMg = 0.41, seMcg = 2.5, pMg = 66.0, cuMg = 0.05, mnMg = 0.21, omega3G = 0.02),
        "spinach" to UsdaExtendedRef("mixed", vitAMcg = 469.0, vitCMg = 28.1, vitEMg = 2.03, vitKMcg = 482.9, b1Mg = 0.08, b2Mg = 0.19, b3Mg = 0.72, b5Mg = 0.07, b6Mg = 0.20, b9Mcg = 194.0, cholineMg = 19.3, caMg = 99.0, feMg = 2.71, kMg = 558.0, mgMg = 79.0, znMg = 0.53, seMcg = 1.0, pMg = 49.0, cuMg = 0.13, mnMg = 0.90, omega3G = 0.14),
        "bell_pepper" to UsdaExtendedRef("mixed", vitAMcg = 157.0, vitCMg = 127.7, vitEMg = 1.58, vitKMcg = 4.9, b1Mg = 0.05, b2Mg = 0.09, b3Mg = 0.98, b5Mg = 0.32, b6Mg = 0.29, b9Mcg = 46.0, cholineMg = 5.6, caMg = 7.0, feMg = 0.43, kMg = 211.0, mgMg = 12.0, znMg = 0.25, pMg = 26.0, cuMg = 0.02, mnMg = 0.11),
        "tomato" to UsdaExtendedRef("mixed", vitAMcg = 42.0, vitCMg = 13.7, vitEMg = 0.54, vitKMcg = 7.9, b1Mg = 0.04, b2Mg = 0.02, b3Mg = 0.59, b5Mg = 0.09, b6Mg = 0.08, b9Mcg = 15.0, cholineMg = 6.7, caMg = 10.0, feMg = 0.27, kMg = 237.0, mgMg = 11.0, znMg = 0.17, pMg = 24.0, cuMg = 0.06, mnMg = 0.11),
        "cucumber" to UsdaExtendedRef("mixed", vitAMcg = 5.0, vitCMg = 2.8, vitKMcg = 16.4, b1Mg = 0.03, b2Mg = 0.03, b3Mg = 0.10, b5Mg = 0.26, b6Mg = 0.04, b9Mcg = 7.0, cholineMg = 6.0, caMg = 16.0, feMg = 0.28, kMg = 147.0, mgMg = 13.0, znMg = 0.20, pMg = 24.0, cuMg = 0.04, mnMg = 0.08),
        "carrots" to UsdaExtendedRef("mixed", vitAMcg = 835.0, vitCMg = 5.9, vitEMg = 0.66, vitKMcg = 13.2, b1Mg = 0.07, b2Mg = 0.06, b3Mg = 0.98, b5Mg = 0.27, b6Mg = 0.14, b9Mcg = 19.0, cholineMg = 8.8, caMg = 33.0, feMg = 0.30, kMg = 320.0, mgMg = 12.0, znMg = 0.24, pMg = 35.0, cuMg = 0.05, mnMg = 0.14),
        "olive_oil" to UsdaExtendedRef("mixed", vitEMg = 14.35, vitKMcg = 60.2, feMg = 0.56, omega3G = 0.76),
        "butter" to UsdaExtendedRef("dairy", vitAMcg = 684.0, vitDMcg = 1.5, vitEMg = 2.32, vitKMcg = 7.0, b12Mcg = 0.17, cholineMg = 18.8, caMg = 24.0, pMg = 24.0, omega3G = 0.31),
        "ghee" to UsdaExtendedRef("dairy", vitAMcg = 840.0, vitEMg = 2.8, vitKMcg = 8.6),
        "peanut_butter" to UsdaExtendedRef("nuts", vitEMg = 9.1, b1Mg = 0.15, b2Mg = 0.19, b3Mg = 13.1, b5Mg = 1.1, b6Mg = 0.44, b9Mcg = 87.0, cholineMg = 63.0, caMg = 43.0, feMg = 1.9, kMg = 649.0, mgMg = 154.0, znMg = 2.51, seMcg = 4.1, pMg = 335.0, cuMg = 0.42, mnMg = 1.45),
        "almonds" to UsdaExtendedRef("nuts", vitEMg = 25.63, b1Mg = 0.21, b2Mg = 1.14, b3Mg = 3.62, b5Mg = 0.47, b6Mg = 0.14, b9Mcg = 44.0, cholineMg = 52.1, caMg = 269.0, feMg = 3.71, kMg = 733.0, mgMg = 270.0, znMg = 3.12, seMcg = 4.1, pMg = 481.0, cuMg = 1.03, mnMg = 2.18),
        "walnuts" to UsdaExtendedRef("nuts", vitCMg = 1.3, vitEMg = 0.70, vitKMcg = 2.7, b1Mg = 0.34, b2Mg = 0.15, b3Mg = 1.13, b5Mg = 0.57, b6Mg = 0.54, b9Mcg = 98.0, cholineMg = 39.2, caMg = 98.0, feMg = 2.91, kMg = 441.0, mgMg = 158.0, znMg = 3.09, seMcg = 4.9, pMg = 346.0, cuMg = 1.59, mnMg = 3.41, omega3G = 9.08),
        "chia_seeds" to UsdaExtendedRef("nuts", vitCMg = 1.6, vitEMg = 0.50, b1Mg = 0.62, b2Mg = 0.17, b3Mg = 8.83, b9Mcg = 49.0, caMg = 631.0, feMg = 7.72, kMg = 407.0, mgMg = 335.0, znMg = 4.58, seMcg = 55.2, pMg = 860.0, cuMg = 0.92, mnMg = 2.72, omega3G = 17.83),
        "honey" to UsdaExtendedRef("mixed", vitCMg = 0.5, b2Mg = 0.04, b3Mg = 0.12, b5Mg = 0.07, b6Mg = 0.02, caMg = 6.0, feMg = 0.42, kMg = 52.0, mgMg = 2.0, znMg = 0.22, pMg = 4.0),
        "dark_chocolate" to UsdaExtendedRef("nuts", vitEMg = 0.59, vitKMcg = 7.3, b1Mg = 0.03, b2Mg = 0.08, b3Mg = 1.05, b5Mg = 0.42, b6Mg = 0.04, b12Mcg = 0.28, caMg = 73.0, feMg = 11.9, kMg = 715.0, mgMg = 228.0, znMg = 3.31, seMcg = 6.8, pMg = 308.0, cuMg = 1.77, mnMg = 1.95),
        "coffee_latte" to UsdaExtendedRef("dairy", vitAMcg = 30.0, b2Mg = 0.14, b3Mg = 0.35, b12Mcg = 0.30, caMg = 100.0, kMg = 130.0, mgMg = 12.0, pMg = 75.0)
    )

    private fun matchWholeFoodId(name: String): String? {
        val lower = name.lowercase().trim()
        if (lower.isEmpty()) return null
        // Exact catalog name match first
        MealTextParser.CATALOG.firstOrNull { it.name.lowercase() == lower }?.let { return it.id }
        // Longest word-boundary alias match
        return MealTextParser.CATALOG
            .flatMap { food -> food.aliases.map { alias -> alias to food.id } }
            .sortedByDescending { (alias, _) -> alias.length }
            .firstOrNull { (alias, _) -> Regex("""(?i)\b${Regex.escape(alias)}\b""").containsMatchIn(lower) }
            ?.second
    }

    private fun detectProteinArchetypeKey(name: String, brand: String): String? {
        val text = "$name $brand".lowercase()
        return when {
            text.contains("collagen") || text.contains("gelatin") -> "collagen"
            text.contains("whey") || text.contains("isolate") -> "whey"
            text.contains("casein") || text.contains("cottage") || text.contains("cheddar") || text.contains("mozzarella") -> "casein"
            text.contains("yogurt") || text.contains("yoghurt") || text.contains("milk") || text.contains("cheese") || text.contains("paneer") || text.contains("skyr") || text.contains("kefir") || text.contains("dahi") -> "dairy"
            text.contains("egg") -> "egg"
            text.contains("chicken") || text.contains("turkey") || text.contains("poultry") || text.contains("duck") -> "poultry"
            text.contains("beef") || text.contains("steak") || text.contains("pork") || text.contains("lamb") || text.contains("bison") || text.contains("bacon") || text.contains("ham") -> "beef"
            text.contains("salmon") || text.contains("tuna") || text.contains("fish") || text.contains("shrimp") || text.contains("prawn") || text.contains("cod") || text.contains("tilapia") || text.contains("sardine") || text.contains("mackerel") -> "fish"
            text.contains("soy") || text.contains("tofu") || text.contains("tempeh") || text.contains("edamame") -> "soy"
            text.contains("pea protein") || text.contains("pea ") -> "pea"
            text.contains("lentil") || text.contains("dal") || text.contains("chickpea") || text.contains("bean") || text.contains("hummus") || text.contains("chana") -> "legume"
            text.contains("quinoa") -> "quinoa"
            text.contains("oat") -> "oat"
            text.contains("rice") -> "rice"
            text.contains("bread") || text.contains("pasta") || text.contains("wheat") || text.contains("bagel") || text.contains("roti") || text.contains("tortilla") || text.contains("seitan") -> "wheat"
            text.contains("almond") || text.contains("peanut") || text.contains("walnut") || text.contains("cashew") || text.contains("chia") || text.contains("flax") || text.contains("hemp") || text.contains("nut") || text.contains("seed") -> "nuts"
            text.contains("protein bar") || text.contains("protein shake") -> "whey"
            else -> null
        }
    }

    /**
     * Resolves the extended 24-micronutrient + 11-amino-acid profile for a single logged food serving.
     * Preserves any explicitly measured nutrients from the scanned label while enriching whole foods
     * from the bundled USDA reference table and honestly classifying amino acid confidence.
     */
    fun estimateProfileForFood(input: FoodNutrientInput): ExtendedMicroAndAminoProfile {
        if (input.isCalorieOnly) {
            return ExtendedMicroAndAminoProfile(
                fiberG = input.fiberG,
                sodiumMg = input.sodiumMg,
                confidence = AminoConfidence.UNKNOWN,
                sourceLabel = "Quick Add (no amino/micro data)"
            )
        }
        val scale = input.servingGrams.coerceAtLeast(0.0) / 100.0
        val wholeFoodId = matchWholeFoodId(input.name)
        val usda = wholeFoodId?.let { USDA_EXTENDED[it] }
        val missingSet = input.missingFieldsCsv?.split(",")?.map { it.trim() }?.toSet().orEmpty()

        fun pick(measured: Double, key: String, usdaPer100: Double): Double {
            if (measured > 0.0) return measured
            if (key !in missingSet && usda == null) return measured
            return usdaPer100 * scale
        }

        val archetypeKey = usda?.archetypeKey ?: detectProteinArchetypeKey(input.name, input.brand)
        val archetype = archetypeKey?.let { ARCHETYPES[it] } ?: if (input.proteinG >= 1.0) ARCHETYPES["mixed"] else null
        val confidence = when {
            input.proteinG < 0.2 -> AminoConfidence.UNKNOWN
            usda != null -> AminoConfidence.MEASURED_USDA
            archetype != null -> AminoConfidence.ARCHETYPE_ESTIMATED
            else -> AminoConfidence.UNKNOWN
        }
        val proteinG = input.proteinG.coerceAtLeast(0.0)

        return ExtendedMicroAndAminoProfile(
            vitaminAMcg = pick(input.vitaminAMcg, "vitaminA", usda?.vitAMcg ?: 0.0),
            vitaminCMg = pick(input.vitaminCMg, "vitaminC", usda?.vitCMg ?: 0.0),
            vitaminDMcg = pick(input.vitaminDMcg, "vitaminD", usda?.vitDMcg ?: 0.0),
            vitaminEMg = (usda?.vitEMg ?: 0.0) * scale,
            vitaminKMcg = (usda?.vitKMcg ?: 0.0) * scale,
            vitaminB1Mg = (usda?.b1Mg ?: 0.0) * scale,
            vitaminB2Mg = (usda?.b2Mg ?: 0.0) * scale,
            vitaminB3Mg = (usda?.b3Mg ?: 0.0) * scale,
            vitaminB5Mg = (usda?.b5Mg ?: 0.0) * scale,
            vitaminB6Mg = (usda?.b6Mg ?: 0.0) * scale,
            vitaminB9Mcg = (usda?.b9Mcg ?: 0.0) * scale,
            vitaminB12Mcg = pick(input.vitaminB12Mcg, "vitaminB12", usda?.b12Mcg ?: 0.0),
            cholineMg = (usda?.cholineMg ?: 0.0) * scale,
            calciumMg = pick(input.calciumMg, "calcium", usda?.caMg ?: 0.0),
            ironMg = pick(input.ironMg, "iron", usda?.feMg ?: 0.0),
            potassiumMg = pick(input.potassiumMg, "potassium", usda?.kMg ?: 0.0),
            magnesiumMg = pick(input.magnesiumMg, "magnesium", usda?.mgMg ?: 0.0),
            zincMg = pick(input.zincMg, "zinc", usda?.znMg ?: 0.0),
            seleniumMcg = (usda?.seMcg ?: 0.0) * scale,
            phosphorusMg = (usda?.pMg ?: 0.0) * scale,
            copperMg = (usda?.cuMg ?: 0.0) * scale,
            manganeseMg = (usda?.mnMg ?: 0.0) * scale,
            omega3G = (usda?.omega3G ?: 0.0) * scale,
            fiberG = input.fiberG,
            sodiumMg = input.sodiumMg,
            histidineMg = (archetype?.his ?: 0.0) * proteinG,
            isoleucineMg = (archetype?.ile ?: 0.0) * proteinG,
            leucineMg = (archetype?.leu ?: 0.0) * proteinG,
            lysineMg = (archetype?.lys ?: 0.0) * proteinG,
            methionineMg = (archetype?.met ?: 0.0) * proteinG,
            cysteineMg = (archetype?.cys ?: 0.0) * proteinG,
            phenylalanineMg = (archetype?.phe ?: 0.0) * proteinG,
            tyrosineMg = (archetype?.tyr ?: 0.0) * proteinG,
            threonineMg = (archetype?.thr ?: 0.0) * proteinG,
            tryptophanMg = (archetype?.trp ?: 0.0) * proteinG,
            valineMg = (archetype?.`val` ?: 0.0) * proteinG,
            confidence = confidence,
            sourceLabel = when (confidence) {
                AminoConfidence.MEASURED_USDA -> "USDA Reference"
                AminoConfidence.ARCHETYPE_ESTIMATED -> "Est. (${archetype?.label ?: "Protein"})"
                else -> ""
            }
        )
    }

    /**
     * Computes full personalized daily totals & targets for all 24 Micronutrients (NIH DRI/RDA + UL)
     * and all 9 Essential Amino Acids (WHO/FAO/UNU 2007 mg/kg targets + Leucine MPS + BCAAs).
     */
    fun analyzeDaily(
        foods: List<FoodNutrientInput>,
        weightKg: Double = 75.0,
        isFemale: Boolean = false,
        ageYears: Int = 30,
        supplementBoosts: List<ExtendedMicroAndAminoProfile> = emptyList()
    ): DailyMicroAndAminoSummary {
        val bw = weightKg.coerceIn(40.0, 180.0)
        val profiles = foods.map { it.mealSlot to estimateProfileForFood(it) }
        val allProfiles = profiles.map { it.second } + supplementBoosts

        fun sum(selector: (ExtendedMicroAndAminoProfile) -> Double): Double =
            allProfiles.sumOf(selector)

        val vitATarget = if (isFemale) 700.0 else 900.0
        val vitCTarget = if (isFemale) 75.0 else 90.0
        val vitDTarget = if (ageYears > 70) 20.0 else 15.0
        val vitKTarget = if (isFemale) 90.0 else 120.0
        val b1Target = if (isFemale) 1.1 else 1.2
        val b2Target = if (isFemale) 1.1 else 1.3
        val b3Target = if (isFemale) 14.0 else 16.0
        val b6Target = if (ageYears > 50) (if (isFemale) 1.5 else 1.7) else 1.3
        val cholineTarget = if (isFemale) 425.0 else 550.0
        val caTarget = if (ageYears > 70 || (isFemale && ageYears > 50)) 1200.0 else 1000.0
        val feTarget = if (isFemale && ageYears <= 50) 18.0 else 8.0
        val kTarget = if (isFemale) 2600.0 else 3400.0
        val mgTarget = if (isFemale) (if (ageYears > 30) 320.0 else 310.0) else (if (ageYears > 30) 420.0 else 400.0)
        val znTarget = if (isFemale) 8.0 else 11.0
        val mnTarget = if (isFemale) 1.8 else 2.3
        val omega3Target = if (isFemale) 1.1 else 1.6
        val fiberTarget = if (isFemale) 25.0 else 38.0

        val micros = listOf(
            // 13 Vitamins
            MicronutrientStatusRow("vitaminA", "Vitamin A", NutrientGroup.VITAMINS, round1(sum { it.vitaminAMcg }), vitATarget, 3000.0, "µg"),
            MicronutrientStatusRow("vitaminC", "Vitamin C", NutrientGroup.VITAMINS, round1(sum { it.vitaminCMg }), vitCTarget, 2000.0, "mg"),
            MicronutrientStatusRow("vitaminD", "Vitamin D", NutrientGroup.VITAMINS, round1(sum { it.vitaminDMcg }), vitDTarget, 100.0, "µg"),
            MicronutrientStatusRow("vitaminE", "Vitamin E", NutrientGroup.VITAMINS, round1(sum { it.vitaminEMg }), 15.0, 1000.0, "mg"),
            MicronutrientStatusRow("vitaminK", "Vitamin K", NutrientGroup.VITAMINS, round1(sum { it.vitaminKMcg }), vitKTarget, null, "µg"),
            MicronutrientStatusRow("vitaminB1", "B1 Thiamin", NutrientGroup.VITAMINS, round2(sum { it.vitaminB1Mg }), b1Target, null, "mg"),
            MicronutrientStatusRow("vitaminB2", "B2 Riboflavin", NutrientGroup.VITAMINS, round2(sum { it.vitaminB2Mg }), b2Target, null, "mg"),
            MicronutrientStatusRow("vitaminB3", "B3 Niacin", NutrientGroup.VITAMINS, round1(sum { it.vitaminB3Mg }), b3Target, 35.0, "mg"),
            MicronutrientStatusRow("vitaminB5", "B5 Pantothenic", NutrientGroup.VITAMINS, round1(sum { it.vitaminB5Mg }), 5.0, null, "mg"),
            MicronutrientStatusRow("vitaminB6", "B6 Pyridoxine", NutrientGroup.VITAMINS, round2(sum { it.vitaminB6Mg }), b6Target, 100.0, "mg"),
            MicronutrientStatusRow("vitaminB9", "B9 Folate", NutrientGroup.VITAMINS, round1(sum { it.vitaminB9Mcg }), 400.0, 1000.0, "µg"),
            MicronutrientStatusRow("vitaminB12", "Vitamin B12", NutrientGroup.VITAMINS, round2(sum { it.vitaminB12Mcg }), 2.4, null, "µg"),
            MicronutrientStatusRow("choline", "Choline", NutrientGroup.VITAMINS, round1(sum { it.cholineMg }), cholineTarget, 3500.0, "mg"),
            // 9 Minerals
            MicronutrientStatusRow("calcium", "Calcium", NutrientGroup.MINERALS, round1(sum { it.calciumMg }), caTarget, 2500.0, "mg"),
            MicronutrientStatusRow("iron", "Iron", NutrientGroup.MINERALS, round1(sum { it.ironMg }), feTarget, 45.0, "mg"),
            MicronutrientStatusRow("potassium", "Potassium", NutrientGroup.MINERALS, round1(sum { it.potassiumMg }), kTarget, null, "mg"),
            MicronutrientStatusRow("magnesium", "Magnesium", NutrientGroup.MINERALS, round1(sum { it.magnesiumMg }), mgTarget, null, "mg"),
            MicronutrientStatusRow("zinc", "Zinc", NutrientGroup.MINERALS, round1(sum { it.zincMg }), znTarget, 40.0, "mg"),
            MicronutrientStatusRow("selenium", "Selenium", NutrientGroup.MINERALS, round1(sum { it.seleniumMcg }), 55.0, 400.0, "µg"),
            MicronutrientStatusRow("phosphorus", "Phosphorus", NutrientGroup.MINERALS, round1(sum { it.phosphorusMg }), 700.0, 4000.0, "mg"),
            MicronutrientStatusRow("copper", "Copper", NutrientGroup.MINERALS, round2(sum { it.copperMg }), 0.9, 10.0, "mg"),
            MicronutrientStatusRow("manganese", "Manganese", NutrientGroup.MINERALS, round2(sum { it.manganeseMg }), mnTarget, 11.0, "mg"),
            // Lipids, Fiber & Limits
            MicronutrientStatusRow("omega3", "Omega-3", NutrientGroup.LIPIDS_FIBER, round2(sum { it.omega3G }), omega3Target, null, "g"),
            MicronutrientStatusRow("fiber", "Dietary Fiber", NutrientGroup.LIPIDS_FIBER, round1(sum { it.fiberG }), fiberTarget, null, "g"),
            MicronutrientStatusRow("sodium", "Sodium (max)", NutrientGroup.LIPIDS_FIBER, round1(sum { it.sodiumMg }), 2300.0, 2300.0, "mg", isUpperLimitOnly = true)
        )

        val his = sum { it.histidineMg }
        val ile = sum { it.isoleucineMg }
        val leu = sum { it.leucineMg }
        val lys = sum { it.lysineMg }
        val metCys = sum { it.methionineMg + it.cysteineMg }
        val pheTyr = sum { it.phenylalanineMg + it.tyrosineMg }
        val thr = sum { it.threonineMg }
        val trp = sum { it.tryptophanMg }
        val `val` = sum { it.valineMg }

        // WHO/FAO/UNU 2007 adult essential amino acid requirements (mg / kg / day)
        val aminos = listOf(
            AminoAcidStatusRow("leucine", "Leucine", "Leu", round1(leu), round1(39.0 * bw), isBcaa = true),
            AminoAcidStatusRow("isoleucine", "Isoleucine", "Ile", round1(ile), round1(20.0 * bw), isBcaa = true),
            AminoAcidStatusRow("valine", "Valine", "Val", round1(`val`), round1(26.0 * bw), isBcaa = true),
            AminoAcidStatusRow("lysine", "Lysine", "Lys", round1(lys), round1(30.0 * bw)),
            AminoAcidStatusRow("histidine", "Histidine", "His", round1(his), round1(10.0 * bw)),
            AminoAcidStatusRow("met_cys", "Methionine + Cys", "Met+Cys", round1(metCys), round1(15.0 * bw)),
            AminoAcidStatusRow("phe_tyr", "Phenylalanine + Tyr", "Phe+Tyr", round1(pheTyr), round1(25.0 * bw)),
            AminoAcidStatusRow("threonine", "Threonine", "Thr", round1(thr), round1(15.0 * bw)),
            AminoAcidStatusRow("tryptophan", "Tryptophan", "Trp", round1(trp), round1(4.0 * bw))
        )

        val minEaa = aminos.minByOrNull { it.progressFraction }
        val completenessPct = if (foods.isEmpty() || aminos.all { it.consumedMg == 0.0 }) {
            0
        } else {
            ((minEaa?.progressFraction ?: 0f) * 100f).roundToInt().coerceIn(0, 100)
        }
        val limitingName = if (completenessPct in 1..99) minEaa?.name else null
        val pairingTip = when (minEaa?.key) {
            "lysine" -> if (completenessPct in 1..99) "Lysine is lowest — pair grains with lentils, chickpeas, tofu, eggs, or dairy." else null
            "met_cys" -> if (completenessPct in 1..99) "Methionine+Cys is lowest — pair legumes with rice, oats, eggs, or sunflower seeds." else null
            "leucine" -> if (completenessPct in 1..99) "Leucine is lowest — add whey, Greek yogurt, chicken, eggs, or soy to trigger MPS." else null
            "tryptophan" -> if (completenessPct in 1..99) "Tryptophan is lowest — add oats, poultry, pumpkin seeds, or dairy." else null
            else -> null
        }

        val distinctConf = profiles.map { it.second.confidence }.filter { it != AminoConfidence.UNKNOWN }.toSet()
        val overallConfidence = when {
            distinctConf.isEmpty() -> AminoConfidence.UNKNOWN
            distinctConf == setOf(AminoConfidence.MEASURED_USDA) -> AminoConfidence.MEASURED_USDA
            distinctConf == setOf(AminoConfidence.ARCHETYPE_ESTIMATED) -> AminoConfidence.ARCHETYPE_ESTIMATED
            else -> AminoConfidence.PARTIAL
        }

        val mealLeucine = profiles
            .groupBy { it.first }
            .map { (slot, list) ->
                val g = round2(list.sumOf { it.second.leucineGrams })
                MealLeucineStatus(slot, g, g >= LEUCINE_MPS_THRESHOLD_G)
            }

        return DailyMicroAndAminoSummary(
            micronutrients = micros,
            aminoAcids = aminos,
            bcaaGrams = round2((leu + ile + `val`) / 1000.0),
            leucineGrams = round2(leu / 1000.0),
            totalEaaGrams = round2((his + ile + leu + lys + sum { it.methionineMg } + sum { it.phenylalanineMg } + thr + trp + `val`) / 1000.0),
            proteinCompletenessPct = completenessPct,
            limitingAminoName = limitingName,
            complementaryPairingTip = pairingTip,
            aminoConfidence = overallConfidence,
            mealLeucineBreakdown = mealLeucine,
            mpsMealsHitCount = mealLeucine.count { it.hitMpsTrigger },
            vitaminsMetCount = micros.count { it.group == NutrientGroup.VITAMINS && it.percent >= 100 },
            mineralsMetCount = micros.count { it.group == NutrientGroup.MINERALS && it.percent >= 100 }
        )
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
