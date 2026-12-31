package app.rynpace.github.data.network

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Transparent 0-100 food quality scorer + Open Food Facts micronutrient normalizer.
 * Weighting: Nutritional quality (60%) + Additives safety (30%) + Organic certification bonus (10%).
 */
object YukaHealthScorer {

    const val KJ_PER_KCAL: Double = 4.184
    const val GRAMS_TO_MG: Double = 1_000.0
    const val GRAMS_TO_MCG: Double = 1_000_000.0
    const val SALT_TO_SODIUM_RATIO: Double = 0.4

    private val canonicalOrganicSlugs: Set<String> = setOf(
        "organic",
        "bio",
        "biologique",
        "eu-organic",
        "usda-organic",
        "ab-agriculture-biologique",
        "agriculture-biologique",
        "eu-agriculture-biologique",
        "bio-europe",
        "bio-label-german",
        "bio-suisse",
        "bioland",
        "naturland",
        "demeter",
        "ecocert",
        "soil-association-organic",
        "canada-organic",
        "jas-organic",
        "australian-certified-organic",
        "krav",
        "eg-oko-verordnung",
        "organic-certified",
        "certified-organic",
        "certified-organic-by-ecocert",
        "eu-eco-label-organic"
    )

    private val officialOrganicControlBodyRegex = Regex(
        "^(?:(?:eu|de|fr|es|it|nl|be|at|ch|gb|uk|dk|se|fi|no|ie|pt|pl|cz|hu|ro|gr|bg|hr|lt|lv|ee|si|sk|lu|mt|cy)-(?:bio|org|eko)-\\d+|usda-organic(?:-.+)?)$"
    )

    private val additiveCodeRegex = Regex("^E\\d{3,4}[A-Z0-9]*$")
    private val additiveBaseCodeRegex = Regex("^(E\\d{3,4})")

    private data class AdditiveSpec(
        val name: String,
        val risk: AdditiveRiskLevel,
        val note: String
    )

    private val knownAdditives: Map<String, AdditiveSpec> = mapOf(
        "E100" to AdditiveSpec("Curcumin", AdditiveRiskLevel.RISK_FREE, "Natural turmeric colorant"),
        "E101" to AdditiveSpec("Riboflavin (Vit B2)", AdditiveRiskLevel.RISK_FREE, "Vitamin-based colorant"),
        "E102" to AdditiveSpec("Tartrazine", AdditiveRiskLevel.HAZARDOUS, "Synthetic yellow dye linked to hyperactivity"),
        "E104" to AdditiveSpec("Quinoline Yellow", AdditiveRiskLevel.HAZARDOUS, "Synthetic food coloring"),
        "E110" to AdditiveSpec("Sunset Yellow FCF", AdditiveRiskLevel.HAZARDOUS, "Synthetic azo dye"),
        "E122" to AdditiveSpec("Azorubine", AdditiveRiskLevel.HAZARDOUS, "Synthetic red dye"),
        "E129" to AdditiveSpec("Allura Red AC", AdditiveRiskLevel.HAZARDOUS, "Synthetic red dye"),
        "E133" to AdditiveSpec("Brilliant Blue FCF", AdditiveRiskLevel.MODERATE, "Synthetic blue colorant"),
        "E150A" to AdditiveSpec("Plain Caramel", AdditiveRiskLevel.RISK_FREE, "Heat-caramelized sugar colorant"),
        "E150B" to AdditiveSpec("Caustic Sulfite Caramel", AdditiveRiskLevel.LIMITED, "Sulfite-processed caramel colorant"),
        "E150C" to AdditiveSpec("Ammonia Caramel", AdditiveRiskLevel.MODERATE, "Processed caramel coloring"),
        "E150D" to AdditiveSpec("Sulfite Ammonia Caramel", AdditiveRiskLevel.MODERATE, "May contain 4-MEI processing byproduct"),
        "E160A" to AdditiveSpec("Beta-Carotene", AdditiveRiskLevel.RISK_FREE, "Natural provitamin A pigment"),
        "E160C" to AdditiveSpec("Paprika Extract", AdditiveRiskLevel.RISK_FREE, "Natural spice extract"),
        "E171" to AdditiveSpec("Titanium Dioxide", AdditiveRiskLevel.HAZARDOUS, "Banned in EU food due to genotoxicity concerns"),
        "E200" to AdditiveSpec("Sorbic Acid", AdditiveRiskLevel.LIMITED, "Common preservative"),
        "E202" to AdditiveSpec("Potassium Sorbate", AdditiveRiskLevel.LIMITED, "Mild preservative"),
        "E211" to AdditiveSpec("Sodium Benzoate", AdditiveRiskLevel.MODERATE, "Preservative; avoid combining with Vitamin C"),
        "E220" to AdditiveSpec("Sulfur Dioxide", AdditiveRiskLevel.MODERATE, "Sulfite preservative; potential allergen"),
        "E250" to AdditiveSpec("Sodium Nitrite", AdditiveRiskLevel.HAZARDOUS, "Curing preservative associated with nitrosamines"),
        "E251" to AdditiveSpec("Sodium Nitrate", AdditiveRiskLevel.HAZARDOUS, "Curing preservative"),
        "E252" to AdditiveSpec("Potassium Nitrate", AdditiveRiskLevel.HAZARDOUS, "Curing preservative"),
        "E300" to AdditiveSpec("Ascorbic Acid (Vit C)", AdditiveRiskLevel.RISK_FREE, "Antioxidant vitamin"),
        "E306" to AdditiveSpec("Tocopherols (Vit E)", AdditiveRiskLevel.RISK_FREE, "Natural antioxidant"),
        "E320" to AdditiveSpec("BHA", AdditiveRiskLevel.HAZARDOUS, "Synthetic antioxidant with endocrine concerns"),
        "E321" to AdditiveSpec("BHT", AdditiveRiskLevel.HAZARDOUS, "Synthetic antioxidant"),
        "E322" to AdditiveSpec("Lecithins", AdditiveRiskLevel.RISK_FREE, "Natural plant/egg emulsifier"),
        "E322I" to AdditiveSpec("Lecithin", AdditiveRiskLevel.RISK_FREE, "Natural plant/egg emulsifier"),
        "E330" to AdditiveSpec("Citric Acid", AdditiveRiskLevel.RISK_FREE, "Natural acidity regulator"),
        "E331" to AdditiveSpec("Sodium Citrates", AdditiveRiskLevel.RISK_FREE, "Acidity regulator"),
        "E338" to AdditiveSpec("Phosphoric Acid", AdditiveRiskLevel.MODERATE, "Excess phosphate intake can affect kidney/bone balance"),
        "E339" to AdditiveSpec("Sodium Phosphates", AdditiveRiskLevel.MODERATE, "Phosphate additive"),
        "E340" to AdditiveSpec("Potassium Phosphates", AdditiveRiskLevel.MODERATE, "Phosphate stabilizer"),
        "E341" to AdditiveSpec("Calcium Phosphates", AdditiveRiskLevel.LIMITED, "Mineral stabilizer"),
        "E407" to AdditiveSpec("Carrageenan", AdditiveRiskLevel.MODERATE, "Thickener; may irritate gut lining in sensitive people"),
        "E410" to AdditiveSpec("Locust Bean Gum", AdditiveRiskLevel.RISK_FREE, "Natural plant fiber thickener"),
        "E412" to AdditiveSpec("Guar Gum", AdditiveRiskLevel.RISK_FREE, "Natural soluble fiber thickener"),
        "E414" to AdditiveSpec("Acacia Gum", AdditiveRiskLevel.RISK_FREE, "Natural prebiotic gum"),
        "E415" to AdditiveSpec("Xanthan Gum", AdditiveRiskLevel.RISK_FREE, "Fermented polysaccharide thickener"),
        "E420" to AdditiveSpec("Sorbitol", AdditiveRiskLevel.LIMITED, "Sugar alcohol; large doses may cause bloating"),
        "E422" to AdditiveSpec("Glycerol", AdditiveRiskLevel.RISK_FREE, "Humectant"),
        "E440" to AdditiveSpec("Pectins", AdditiveRiskLevel.RISK_FREE, "Natural fruit fiber"),
        "E450" to AdditiveSpec("Diphosphates", AdditiveRiskLevel.MODERATE, "Phosphate raising agent"),
        "E450I" to AdditiveSpec("Disodium Diphosphate", AdditiveRiskLevel.MODERATE, "Phosphate raising agent"),
        "E450III" to AdditiveSpec("Tetrasodium Diphosphate", AdditiveRiskLevel.MODERATE, "Phosphate stabilizer"),
        "E466" to AdditiveSpec("Carboxymethyl Cellulose", AdditiveRiskLevel.MODERATE, "Synthetic emulsifier linked to microbiome shifts"),
        "E471" to AdditiveSpec("Mono- & Diglycerides", AdditiveRiskLevel.LIMITED, "Common industrial emulsifier"),
        "E472E" to AdditiveSpec("DATEM", AdditiveRiskLevel.LIMITED, "Dough conditioner emulsifier"),
        "E476" to AdditiveSpec("PGPR", AdditiveRiskLevel.MODERATE, "Synthetic chocolate emulsifier"),
        "E500" to AdditiveSpec("Sodium Carbonates", AdditiveRiskLevel.RISK_FREE, "Baking soda"),
        "E500I" to AdditiveSpec("Sodium Carbonate", AdditiveRiskLevel.RISK_FREE, "Alkaline leavening agent"),
        "E500II" to AdditiveSpec("Sodium Bicarbonate", AdditiveRiskLevel.RISK_FREE, "Baking soda"),
        "E503" to AdditiveSpec("Ammonium Carbonates", AdditiveRiskLevel.RISK_FREE, "Leavening agent"),
        "E621" to AdditiveSpec("Monosodium Glutamate", AdditiveRiskLevel.MODERATE, "Flavor enhancer"),
        "E950" to AdditiveSpec("Acesulfame K", AdditiveRiskLevel.MODERATE, "Artificial sweetener"),
        "E951" to AdditiveSpec("Aspartame", AdditiveRiskLevel.HAZARDOUS, "Artificial sweetener with safety debate"),
        "E955" to AdditiveSpec("Sucralose", AdditiveRiskLevel.MODERATE, "Artificial chlorinated sweetener"),
        "E960" to AdditiveSpec("Steviol Glycosides", AdditiveRiskLevel.RISK_FREE, "Plant-derived non-caloric sweetener"),
        "E965" to AdditiveSpec("Maltitol", AdditiveRiskLevel.LIMITED, "Sugar alcohol sweetener")
    )

    /**
     * Exact canonical organic label matcher. Rejects unrelated substrings such as
     * "biodegradable-packaging", "probiotic", "antibiotic-free", or "bio-packaging".
     */
    fun isCertifiedOrganicLabels(labelsTags: List<String>): Boolean {
        return labelsTags.any { rawTag ->
            val slug = rawTag
                .trim()
                .lowercase(Locale.US)
                .substringAfter(":")
                .replace('_', '-')
                .replace(' ', '-')
            slug in canonicalOrganicSlugs || officialOrganicControlBodyRegex.matches(slug)
        }
    }

    /**
     * Resolves calories per 100g from explicit per-100g kcal fields first, falling back to
     * per-100g kJ / 4.184 only when kcal is absent.
     *
     * Open Food Facts API v2 guarantees `energy_100g` is ALWAYS in kJ (even when `energy_unit == "kcal"`
     * for display formatting). Never fall back to unqualified per-serving `energy-kcal`/`energy-kj`
     * as if they were per-100g.
     */
    fun convertEnergyToKcal(nutriments: OpenFoodFactsNutriments?): Double? {
        if (nutriments == null) return null
        val explicitKcal = nutriments.energyKcal100g?.takeIf { it.isFinite() && it >= 0.0 }
        if (explicitKcal != null) return explicitKcal

        val explicitKj = nutriments.energyKj100g?.takeIf { it.isFinite() && it >= 0.0 }
        if (explicitKj != null) return explicitKj / KJ_PER_KCAL

        // Open Food Facts `energy_100g` is always canonical kJ per 100g
        val genericEnergyKj = nutriments.energy100g?.takeIf { it.isFinite() && it >= 0.0 }
            ?: return null
        return genericEnergyKj / KJ_PER_KCAL
    }

    /**
     * Parses declared serving weight/volume from `serving_quantity` + `serving_quantity_unit`,
     * falling back to parsing `serving_size` text (e.g. "1 bar (60 g)", "250 ml", "12 fl oz (355ml)", "2 oz").
     * Returns Pair(amountInGramsOrMl, isVolumeBasis).
     */
    internal fun resolveServingAndBasis(product: OpenFoodFactsProduct): Pair<Double?, Boolean> {
        val rawSize = product.servingSize.orEmpty()
        val per = product.nutritionDataPer?.trim()?.lowercase(Locale.US).orEmpty()
        val unitField = product.servingQuantityUnit?.trim()?.lowercase(Locale.US).orEmpty()

        val hasExplicitGramsInSize = Regex("""(?i)\b\d+(?:[.,]\d+)?\s*g\b""").containsMatchIn(rawSize)
        val hasLiquidUnitInSize = Regex("""(?i)\b\d+(?:[.,]\d+)?\s*(?:ml|cl|dl|l|fl\.?\s*oz)\b""").containsMatchIn(rawSize)
        val isVolumeUnitField = unitField in setOf("ml", "cl", "dl", "l", "fl oz", "fl. oz", "fl.oz")

        val isVolumeBasis = when {
            per == "100ml" || per == "100 ml" -> true
            per == "100g" || per == "100 g" -> false
            hasExplicitGramsInSize -> false // Dual-unit labels like "240 ml (245 g)" use gram basis
            isVolumeUnitField -> true
            hasLiquidUnitInSize -> true
            else -> false
        }

        val qty = product.servingQuantity?.takeIf { it.isFinite() && it > 0.0 }
        val fromQtyField: Double? = qty?.let { q ->
            when (unitField) {
                "oz" -> q * 28.3495
                "fl oz", "fl. oz", "fl.oz" -> q * 29.5735
                "cl" -> q * 10.0
                "dl" -> q * 100.0
                "l" -> q * 1000.0
                "kg" -> q * 1000.0
                else -> q
            }
        }?.takeIf { it in 0.5..5000.0 }

        if (fromQtyField != null) {
            return fromQtyField to isVolumeBasis
        }

        // Fallback: extract quantity from serving_size string
        val gMatch = Regex("""(?i)(\d+(?:[.,]\d+)?)\s*g\b""").find(rawSize)
        if (!isVolumeBasis && gMatch != null) {
            val v = gMatch.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.5..5000.0 }
            if (v != null) return v to false
        }
        val mlMatch = Regex("""(?i)(\d+(?:[.,]\d+)?)\s*(ml|cl|dl|l)\b""").find(rawSize)
        if (mlMatch != null) {
            val rawNum = mlMatch.groupValues[1].replace(',', '.').toDoubleOrNull()
            val u = mlMatch.groupValues[2].lowercase(Locale.US)
            val ml = rawNum?.let {
                when (u) {
                    "cl" -> it * 10.0
                    "dl" -> it * 100.0
                    "l" -> it * 1000.0
                    else -> it
                }
            }?.takeIf { it in 0.5..5000.0 }
            if (ml != null) return ml to isVolumeBasis
        }
        val flOzMatch = Regex("""(?i)(\d+(?:[.,]\d+)?)\s*fl\.?\s*oz\b""").find(rawSize)
        if (flOzMatch != null) {
            val ml = flOzMatch.groupValues[1].replace(',', '.').toDoubleOrNull()?.times(29.5735)?.takeIf { it in 0.5..5000.0 }
            if (ml != null) return ml to true
        }
        val ozMatch = Regex("""(?i)(\d+(?:[.,]\d+)?)\s*oz\b""").find(rawSize)
        if (ozMatch != null) {
            val grams = ozMatch.groupValues[1].replace(',', '.').toDoubleOrNull()?.times(28.3495)?.takeIf { it in 0.5..5000.0 }
            if (grams != null) return grams to false
        }
        return null to isVolumeBasis
    }

    fun mapProduct(product: OpenFoodFactsProduct, fallbackBarcode: String = ""): ScannedFoodProduct {
        val code = product.code?.takeIf { it.isNotBlank() } ?: fallbackBarcode
        val name = product.productNameEn?.takeIf { it.isNotBlank() }
            ?: product.productName?.takeIf { it.isNotBlank() }
            ?: "Food Item ($code)"

        val n = product.nutriments
        val dataQualityWarnings = mutableListOf<String>()
        var measuredKcal = convertEnergyToKcal(n)
        val measuredProtein = n?.proteins100g?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val measuredCarbs = n?.carbohydrates100g?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val measuredFat = n?.fat100g?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val measuredFiber = n?.fiber100g?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val measuredSugar = n?.sugars100g?.takeIf { it.isFinite() && it in 0.0..100.0 }
        val measuredSatFat = n?.saturatedFat100g?.takeIf { it.isFinite() && it in 0.0..100.0 }

        // Physical bounds & Atwater 4/4/9 sanity validation
        if (measuredProtein != null && measuredCarbs != null && measuredFat != null) {
            val macroSum = measuredProtein + measuredCarbs + measuredFat
            if (macroSum > 105.0) {
                dataQualityWarnings += "Macros sum to ${format1(macroSum)}g / 100g (> 100g) — verify package label"
            }
            val atwaterKcal = measuredProtein * 4.0 + measuredCarbs * 4.0 + measuredFat * 9.0
            if (measuredKcal != null) {
                if (measuredKcal > 920.0) {
                    val dividedByKj = measuredKcal / KJ_PER_KCAL
                    if (atwaterKcal > 20.0 && kotlin.math.abs(dividedByKj - atwaterKcal) / atwaterKcal <= 0.25) {
                        dataQualityWarnings += "Label calories (${measuredKcal.roundToInt()}) looked like kJ and were converted to ${dividedByKj.roundToInt()} kcal — verify package"
                        measuredKcal = dividedByKj
                    } else {
                        dataQualityWarnings += "Calories (${measuredKcal.roundToInt()} kcal / 100g) exceed physical maximum (900 kcal) — verify package label"
                    }
                } else if (atwaterKcal >= 40.0 && measuredKcal >= 20.0) {
                    val ratioDiff = kotlin.math.abs(measuredKcal - atwaterKcal) / kotlin.math.max(measuredKcal, atwaterKcal)
                    if (ratioDiff > 0.35) {
                        dataQualityWarnings += "Calories (${measuredKcal.roundToInt()} kcal) differ from macros (~${atwaterKcal.roundToInt()} kcal) — verify package label"
                    }
                }
            }
        } else if (measuredKcal != null && measuredKcal > 920.0) {
            dataQualityWarnings += "Calories (${measuredKcal.roundToInt()} kcal / 100g) exceed physical maximum — verify package label"
        }

        if (measuredSugar != null && measuredCarbs != null && measuredSugar > measuredCarbs + 1.0) {
            dataQualityWarnings += "Sugars (${format1(measuredSugar)}g) exceed total carbs (${format1(measuredCarbs)}g) — verify label"
        }
        if (measuredSatFat != null && measuredFat != null && measuredSatFat > measuredFat + 1.0) {
            dataQualityWarnings += "Saturated fat (${format1(measuredSatFat)}g) exceeds total fat (${format1(measuredFat)}g) — verify label"
        }

        // Open Food Facts reports sodium_100g / salt_100g in GRAMS per 100g -> continuous conversion to mg,
        // with cross-checking against salt_100g / 2.5 to catch 1000x mg-entered-as-g typos.
        val rawSodiumG = n?.sodium100g?.takeIf { it.isFinite() && it >= 0.0 }
        val rawSaltG = n?.salt100g?.takeIf { it.isFinite() && it >= 0.0 }
        val saltImpliedSodiumMg = rawSaltG?.times(SALT_TO_SODIUM_RATIO)?.times(GRAMS_TO_MG)?.takeIf { it <= 40_000.0 }
        val measuredSodiumMg: Double? = when {
            rawSodiumG != null -> {
                val asMg = rawSodiumG * GRAMS_TO_MG
                when {
                    asMg <= 40_000.0 -> asMg
                    saltImpliedSodiumMg != null -> {
                        dataQualityWarnings += "Sodium field looked out of range; used salt-equivalent (${saltImpliedSodiumMg.roundToInt()} mg / 100g)"
                        saltImpliedSodiumMg
                    }
                    else -> {
                        dataQualityWarnings += "Implausible sodium value (${format1(asMg)} mg / 100g) excluded — verify package label"
                        null
                    }
                }
            }
            saltImpliedSodiumMg != null -> saltImpliedSodiumMg
            else -> null
        }

        val kcal = measuredKcal ?: 0.0
        val protein = measuredProtein ?: 0.0
        val carbs = measuredCarbs ?: 0.0
        val fat = measuredFat ?: 0.0
        val fiber = measuredFiber ?: 0.0
        val sugar = measuredSugar ?: 0.0
        val satFat = measuredSatFat ?: 0.0
        val sodiumMg = measuredSodiumMg ?: 0.0

        // Unit-aware micronutrient conversion: returns null (marked unknown + warning) on negative/NaN/implausible overflows
        val measuredVitAMcg = convertMicroToTargetUnit(n?.vitaminA100g, n?.vitaminAUnit, TargetMicroUnit.MCG, 5_000.0, "Vitamin A", dataQualityWarnings)
        val measuredVitCMg = convertMicroToTargetUnit(n?.vitaminC100g, n?.vitaminCUnit, TargetMicroUnit.MG, 2_000.0, "Vitamin C", dataQualityWarnings)
        val measuredVitDMcg = convertMicroToTargetUnit(n?.vitaminD100g, n?.vitaminDUnit, TargetMicroUnit.MCG, 200.0, "Vitamin D", dataQualityWarnings)
        val measuredVitB12Mcg = convertMicroToTargetUnit(n?.vitaminB12100g, n?.vitaminB12Unit, TargetMicroUnit.MCG, 200.0, "Vitamin B12", dataQualityWarnings)
        val measuredCalciumMg = convertMicroToTargetUnit(n?.calcium100g, n?.calciumUnit, TargetMicroUnit.MG, 3_000.0, "Calcium", dataQualityWarnings)
        val measuredIronMg = convertMicroToTargetUnit(n?.iron100g, n?.ironUnit, TargetMicroUnit.MG, 150.0, "Iron", dataQualityWarnings)
        val measuredPotassiumMg = convertMicroToTargetUnit(n?.potassium100g, n?.potassiumUnit, TargetMicroUnit.MG, 6_000.0, "Potassium", dataQualityWarnings)
        val measuredMagnesiumMg = convertMicroToTargetUnit(n?.magnesium100g, n?.magnesiumUnit, TargetMicroUnit.MG, 1_500.0, "Magnesium", dataQualityWarnings)
        val measuredZincMg = convertMicroToTargetUnit(n?.zinc100g, n?.zincUnit, TargetMicroUnit.MG, 100.0, "Zinc", dataQualityWarnings)

        val vitAMcg = measuredVitAMcg ?: 0.0
        val vitCMg = measuredVitCMg ?: 0.0
        val vitDMcg = measuredVitDMcg ?: 0.0
        val vitB12Mcg = measuredVitB12Mcg ?: 0.0
        val calciumMg = measuredCalciumMg ?: 0.0
        val ironMg = measuredIronMg ?: 0.0
        val potassiumMg = measuredPotassiumMg ?: 0.0
        val magnesiumMg = measuredMagnesiumMg ?: 0.0
        val zincMg = measuredZincMg ?: 0.0

        val additives = parseAdditives(product.additivesTags.orEmpty())
        val isOrganic = isCertifiedOrganicLabels(product.labelsTags.orEmpty())
        val nutriGrade = product.nutriScoreGrade?.uppercase(Locale.US)?.takeIf { it in listOf("A", "B", "C", "D", "E") }
        val nova = product.novaGroup?.takeIf { it in 1..4 }

        // Require Nutri-Score grade OR calories + at least 2 known nutrition markers before assigning a confident rating (#30)
        val knownHeuristicMarkers = listOf(
            measuredProtein,
            measuredSugar,
            measuredSatFat,
            measuredSodiumMg,
            measuredFiber
        ).count { it != null }
        val hasSufficientRatingData = nutriGrade != null || (measuredKcal != null && knownHeuristicMarkers >= 2)

        // --- 0-100 Food Quality Score Calculation ---
        val additivePenalty = additives.sumOf { it.risk.penalty }.coerceAtMost(30)
        val hasHazardousAdditive = additives.any { it.risk == AdditiveRiskLevel.HAZARDOUS }
        val scoreExplanation: String
        val rawScore: Int
        val rating: String
        if (!hasSufficientRatingData) {
            rawScore = 0
            rating = "Incomplete Data"
            scoreExplanation = "Insufficient data. A Nutri-Score grade or energy and two nutrient measures per 100 g are needed."
        } else {
            val nutritionPoints = when (nutriGrade) {
                "A" -> 58.0
                "B" -> 48.0
                "C" -> 36.0
                "D" -> 20.0
                "E" -> 8.0
                else -> computeHeuristicNutritionPoints(
                    kcal = measuredKcal,
                    satFat = measuredSatFat,
                    sugar = measuredSugar,
                    sodiumMg = measuredSodiumMg,
                    fiber = measuredFiber,
                    protein = measuredProtein
                )
            }
            val additivePoints = (30 - additivePenalty).coerceAtLeast(0).toDouble()
            val organicPoints = if (isOrganic) 10.0 else 4.0
            val total = nutritionPoints + additivePoints + organicPoints
            val rounded = total.roundToInt().coerceIn(0, 100)
            var computed = rounded
            val adjustments = mutableListOf<String>()
            if (hasHazardousAdditive && computed > 49) {
                adjustments += "Highest additive risk category caps the result at 49."
                computed = 49
            }
            if (nova == 4 && computed > 74 && !isOrganic) {
                adjustments += "NOVA 4 without an organic label above 74 subtracts 6."
                computed = (computed - 6).coerceAtLeast(0)
            }
            scoreExplanation = buildString {
                val source = nutriGrade?.let { "Nutri-Score $it" } ?: "Fallback estimate per 100 g"
                appendLine("$source gives $nutritionPoints nutrition points.")
                appendLine("Additives give 30 − $additivePenalty = ${additivePoints.toInt()} points. " +
                    (if (isOrganic) "Organic label +10." else "No confirmed organic label +4."))
                appendLine("Sum $total rounds to $rounded. " + adjustments.joinToString(" "))
                append("Final score $computed/100.")
                val missing = listOfNotNull(
                    "calories".takeIf { measuredKcal == null }, "sugars".takeIf { measuredSugar == null },
                    "saturated fat".takeIf { measuredSatFat == null }, "sodium".takeIf { measuredSodiumMg == null },
                    "fiber".takeIf { measuredFiber == null }, "protein".takeIf { measuredProtein == null },
                    "additive data".takeIf { product.additivesTags == null },
                    "labels".takeIf { product.labelsTags == null }, "NOVA".takeIf { nova == null }
                )
                if (missing.isNotEmpty()) append(" Missing ${missing.joinToString()}. Missing inputs can affect this estimate.")
            }
            rawScore = computed
            rating = ratingLabelForScore(computed)
        }

        val positives = mutableListOf<HealthFactorItem>()
        val negatives = mutableListOf<HealthFactorItem>()

        // Evaluate Positives & Negatives ONLY from explicitly measured nutrients (#30)
        if (measuredProtein != null) {
            if (measuredProtein >= 10.0) {
                positives += HealthFactorItem("High Protein", "${format1(measuredProtein)} g / 100g", true, 0)
            } else if (measuredProtein >= 5.0) {
                positives += HealthFactorItem("Good Protein", "${format1(measuredProtein)} g / 100g", true, 0)
            }
        }
        if (measuredFiber != null) {
            if (measuredFiber >= 5.0) {
                positives += HealthFactorItem("Excellent Fiber", "${format1(measuredFiber)} g / 100g", true, 0)
            } else if (measuredFiber >= 3.0) {
                positives += HealthFactorItem("Good Fiber", "${format1(measuredFiber)} g / 100g", true, 0)
            }
        }
        if (isOrganic) {
            positives += HealthFactorItem("Organic Certified", "Free of synthetic pesticides", true, 0)
        }
        if (measuredSugar != null && measuredKcal != null && measuredSugar <= 5.0 && measuredKcal > 10.0) {
            positives += HealthFactorItem("Low Sugar", "${format1(measuredSugar)} g / 100g", true, 0)
        }
        if (measuredSatFat != null && measuredKcal != null && measuredSatFat <= 1.5 && measuredKcal > 10.0) {
            positives += HealthFactorItem("Low Saturated Fat", "${format1(measuredSatFat)} g / 100g", true, 0)
        }
        if (measuredSodiumMg != null && measuredKcal != null && measuredSodiumMg <= 120.0 && measuredKcal > 10.0) {
            positives += HealthFactorItem("Low Sodium", "${measuredSodiumMg.roundToInt()} mg / 100g", true, 0)
        }
        if (additives.isEmpty() && product.additivesTags != null) {
            positives += HealthFactorItem("No Additives", "Clean ingredient list", true, 0)
        }

        if (measuredSugar != null) {
            if (measuredSugar >= 22.5) {
                negatives += HealthFactorItem("Too Sweet", "${format1(measuredSugar)} g sugar / 100g", false, 3)
            } else if (measuredSugar >= 12.5) {
                negatives += HealthFactorItem("High Sugar", "${format1(measuredSugar)} g sugar / 100g", false, 2)
            }
        }
        if (measuredSatFat != null) {
            if (measuredSatFat >= 6.0) {
                negatives += HealthFactorItem("High Saturated Fat", "${format1(measuredSatFat)} g / 100g", false, 3)
            } else if (measuredSatFat >= 3.5) {
                negatives += HealthFactorItem("Moderate Saturated Fat", "${format1(measuredSatFat)} g / 100g", false, 2)
            }
        }
        if (measuredSodiumMg != null) {
            if (measuredSodiumMg >= 600.0) {
                negatives += HealthFactorItem("Too Salty", "${measuredSodiumMg.roundToInt()} mg sodium / 100g", false, 3)
            } else if (measuredSodiumMg >= 350.0) {
                negatives += HealthFactorItem("Notable Sodium", "${measuredSodiumMg.roundToInt()} mg sodium / 100g", false, 2)
            }
        }
        if (measuredKcal != null && measuredKcal >= 450.0) {
            negatives += HealthFactorItem("Calorie Dense", "${measuredKcal.roundToInt()} kcal / 100g", false, 2)
        }
        if (nova == 4) {
            negatives += HealthFactorItem("Ultra-Processed (NOVA 4)", "Industrial formulation", false, 2)
        }
        val riskyAdditives = additives.filter { it.risk == AdditiveRiskLevel.HAZARDOUS || it.risk == AdditiveRiskLevel.MODERATE }
        if (riskyAdditives.isNotEmpty()) {
            negatives += HealthFactorItem(
                "${riskyAdditives.size} Concerning Additive(s)",
                riskyAdditives.take(3).joinToString(", ") { it.code },
                false,
                if (hasHazardousAdditive) 3 else 2
            )
        }

        val cleanAllergens = product.allergensTags.orEmpty()
            .mapNotNull { raw ->
                val cleaned = raw.substringAfter(":").replace("-", " ").trim()
                cleaned.takeIf { it.isNotBlank() }?.replaceFirstChar { ch -> ch.uppercase() }
            }
            .distinct()

        val cleanTraces = product.tracesTags.orEmpty()
            .mapNotNull { raw ->
                val cleaned = raw.substringAfter(":").replace("-", " ").trim()
                cleaned.takeIf { it.isNotBlank() }?.replaceFirstChar { ch -> ch.uppercase() }
            }
            .distinct()

        val primaryCategory = product.categoriesTags.orEmpty()
            .lastOrNull { it.startsWith("en:") }
            ?.removePrefix("en:")
            ?: product.categoriesTags.orEmpty().lastOrNull()?.substringAfter(":")

        val (resolvedServing, isVolumeBasis) = resolveServingAndBasis(product)

        return ScannedFoodProduct(
            barcode = code,
            name = name.trim(),
            brand = product.brands?.trim().orEmpty(),
            defaultServingG = resolvedServing ?: 100.0,
            declaredServing = resolvedServing,
            volumeBasis = isVolumeBasis,
            measuredAddedSugar = n?.addedSugars100g?.takeIf { it in 0.0..100.0 },
            missingMicros = setOfNotNull(
                if (measuredVitAMcg == null) "vitaminA" else null,
                if (measuredVitCMg == null) "vitaminC" else null,
                if (measuredVitDMcg == null) "vitaminD" else null,
                if (measuredVitB12Mcg == null) "vitaminB12" else null,
                if (measuredCalciumMg == null) "calcium" else null,
                if (measuredIronMg == null) "iron" else null,
                if (measuredPotassiumMg == null) "potassium" else null,
                if (measuredMagnesiumMg == null) "magnesium" else null,
                if (measuredZincMg == null) "zinc" else null
            ),
            kcalPer100g = kcal,
            proteinPer100g = protein,
            carbsPer100g = carbs,
            fatPer100g = fat,
            fiberPer100g = fiber,
            sugarPer100g = sugar,
            satFatPer100g = satFat,
            sodiumMgPer100g = sodiumMg,
            vitaminAMcgPer100g = vitAMcg,
            vitaminCMgPer100g = vitCMg,
            vitaminDMcgPer100g = vitDMcg,
            vitaminB12McgPer100g = vitB12Mcg,
            calciumMgPer100g = calciumMg,
            ironMgPer100g = ironMg,
            potassiumMgPer100g = potassiumMg,
            magnesiumMgPer100g = magnesiumMg,
            zincMgPer100g = zincMg,
            nutriScoreGrade = nutriGrade,
            novaGroup = nova,
            isOrganic = isOrganic,
            healthScore = rawScore,
            scoreExplanation = scoreExplanation,
            healthRating = rating,
            additives = additives,
            positives = positives,
            negatives = negatives,
            allergens = cleanAllergens,
            traces = cleanTraces,
            labelsTags = product.labelsTags.orEmpty(),
            primaryCategoryTag = primaryCategory,
            ingredientsText = product.ingredientsText?.trim().orEmpty(),
            imageUrl = IntegrationTransportPolicy.sanitizePublicFoodImageUrl(
                product.imageFrontUrl?.takeIf { it.isNotBlank() }
                    ?: product.imageFrontSmallUrl?.takeIf { it.isNotBlank() }
                    ?: product.imageUrl?.takeIf { it.isNotBlank() }
            ),
            measuredKcalPer100g = measuredKcal,
            measuredProteinPer100g = measuredProtein,
            measuredCarbsPer100g = measuredCarbs,
            measuredFatPer100g = measuredFat,
            measuredFiberPer100g = measuredFiber,
            measuredSugarPer100g = measuredSugar,
            measuredSatFatPer100g = measuredSatFat,
            measuredSodiumMgPer100g = measuredSodiumMg,
            hasSufficientRatingData = hasSufficientRatingData,
            dataQualityWarnings = dataQualityWarnings.toList(),
            hasAllergenMetadata = product.allergensTags != null,
            hasLabelsMetadata = product.labelsTags != null
        )
    }

    fun ratingLabelForScore(score: Int): String = when {
        score >= 75 -> "Excellent"
        score >= 50 -> "Good"
        score >= 25 -> "Poor"
        else -> "Bad"
    }

    private fun computeHeuristicNutritionPoints(
        kcal: Double?,
        satFat: Double?,
        sugar: Double?,
        sodiumMg: Double?,
        fiber: Double?,
        protein: Double?
    ): Double {
        var pts = 46.0
        sugar?.let { pts -= (it * 0.9).coerceAtMost(22.0) }
        satFat?.let { pts -= (it * 2.2).coerceAtMost(18.0) }
        sodiumMg?.let { pts -= ((it / 100.0) * 1.6).coerceAtMost(15.0) }
        if (kcal != null && kcal > 380.0) pts -= ((kcal - 380.0) / 30.0).coerceAtMost(10.0)
        fiber?.let { pts += (it * 2.2).coerceAtMost(12.0) }
        protein?.let { pts += (it * 1.1).coerceAtMost(10.0) }
        return pts.coerceIn(5.0, 58.0)
    }

    internal fun parseAdditives(tags: List<String>): List<AdditiveInfo> {
        return tags.mapNotNull { raw ->
            val code = raw
                .trim()
                .substringAfter(":")
                .uppercase(Locale.US)
                .replace("-", "")
                .replace(" ", "")
            if (!additiveCodeRegex.matches(code)) return@mapNotNull null

            val exactSpec = knownAdditives[code]
            if (exactSpec != null) {
                return@mapNotNull AdditiveInfo(
                    code = code,
                    name = exactSpec.name,
                    risk = exactSpec.risk,
                    note = exactSpec.note
                )
            }

            val baseCode = additiveBaseCodeRegex.find(code)?.groupValues?.getOrNull(1)
            val parentSpec = if (baseCode != null && baseCode != code) knownAdditives[baseCode] else null
            if (parentSpec != null) {
                val conservativeRisk = if (parentSpec.risk.penalty >= AdditiveRiskLevel.LIMITED.penalty) {
                    parentSpec.risk
                } else {
                    AdditiveRiskLevel.LIMITED
                }
                AdditiveInfo(
                    code = code,
                    name = "${parentSpec.name} variant ($code)",
                    risk = conservativeRisk,
                    note = "Unverified subcode of $baseCode (${parentSpec.note})"
                )
            } else {
                AdditiveInfo(
                    code = code,
                    name = "Food Additive $code",
                    risk = AdditiveRiskLevel.LIMITED,
                    note = "Listed industrial food additive"
                )
            }
        }.distinctBy { it.code }.sortedByDescending { it.risk.penalty }
    }

    internal enum class TargetMicroUnit(val symbol: String) { MG("mg"), MCG("µg") }

    /**
     * Unit-aware micronutrient normalizer for Open Food Facts `*_100g` fields.
     * OFF stores `*_100g` in grams (g); if an implausible crowd-entry overflow occurs (e.g. mg or µg
     * accidentally typed directly into `*_100g`), we cross-check `*_unit` and return null (unknown +
     * data quality warning) rather than logging a fake megadose cap.
     */
    internal fun convertMicroToTargetUnit(
        rawValue100g: Double?,
        unitHint: String?,
        target: TargetMicroUnit,
        maxPlausibleTarget: Double,
        nutrientLabel: String,
        warnings: MutableList<String>
    ): Double? {
        val v = rawValue100g ?: return null
        if (!v.isFinite() || v < 0.0) {
            warnings += "Invalid $nutrientLabel value in source data — marked unknown"
            return null
        }
        if (v == 0.0) return 0.0

        val factorFromGrams = if (target == TargetMicroUnit.MG) GRAMS_TO_MG else GRAMS_TO_MCG
        val fromGrams = v * factorFromGrams
        if (fromGrams <= maxPlausibleTarget) return fromGrams

        // If the raw grams conversion overflows plausible human-food bounds, check if `*_unit`
        // indicates the contributor entered the value directly in target units (e.g., mg or µg)
        val normUnit = unitHint?.trim()?.lowercase(Locale.US).orEmpty()
        val unitMatchesTarget = when (target) {
            TargetMicroUnit.MG -> normUnit == "mg"
            TargetMicroUnit.MCG -> normUnit in setOf("µg", "ug", "mcg")
        }
        if (unitMatchesTarget && v <= maxPlausibleTarget) {
            warnings += "$nutrientLabel source value looked entered in ${target.symbol} instead of g; verify package"
            return v
        }
        warnings += "Implausible $nutrientLabel value (${format1(fromGrams)} ${target.symbol} / 100g) excluded — verify package label"
        return null
    }

    internal fun convertGramsToMilligrams(
        rawGrams: Double?,
        maxPlausibleMg: Double,
        nutrientLabel: String = "nutrient",
        warnings: MutableList<String> = mutableListOf()
    ): Double {
        val v = rawGrams ?: return 0.0
        if (!v.isFinite() || v < 0.0) {
            warnings += "Invalid $nutrientLabel value in source data"
            return 0.0
        }
        if (v == 0.0) return 0.0
        val mg = v * GRAMS_TO_MG
        if (mg > maxPlausibleMg) {
            warnings += "Implausible $nutrientLabel value (${format1(mg)} mg / 100g capped at ${format1(maxPlausibleMg)} mg)"
            return maxPlausibleMg
        }
        return mg
    }

    internal fun convertGramsToMicrograms(
        rawGrams: Double?,
        maxPlausibleMcg: Double,
        nutrientLabel: String = "nutrient",
        warnings: MutableList<String> = mutableListOf()
    ): Double {
        val v = rawGrams ?: return 0.0
        if (!v.isFinite() || v < 0.0) {
            warnings += "Invalid $nutrientLabel value in source data"
            return 0.0
        }
        if (v == 0.0) return 0.0
        val mcg = v * GRAMS_TO_MCG
        if (mcg > maxPlausibleMcg) {
            warnings += "Implausible $nutrientLabel value (${format1(mcg)} µg / 100g capped at ${format1(maxPlausibleMcg)} µg)"
            return maxPlausibleMcg
        }
        return mcg
    }

    private fun format1(v: Double): String = String.format(Locale.US, "%.1f", v)
}
