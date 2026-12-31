package app.rynpace.github.shared

import app.rynpace.github.data.nutrition.AminoConfidence
import app.rynpace.github.data.nutrition.FoodNutrientInput
import app.rynpace.github.data.nutrition.MicronutrientAndAminoEngine
import app.rynpace.github.data.nutrition.NutrientGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MicronutrientAndAminoEngineTest {

    @Test
    fun nihDriTargetsPersonalizeBySexAndAge() {
        val female30 = MicronutrientAndAminoEngine.analyzeDaily(
            foods = emptyList(),
            weightKg = 62.0,
            isFemale = true,
            ageYears = 30
        )
        val male30 = MicronutrientAndAminoEngine.analyzeDaily(
            foods = emptyList(),
            weightKg = 80.0,
            isFemale = false,
            ageYears = 30
        )
        val senior75 = MicronutrientAndAminoEngine.analyzeDaily(
            foods = emptyList(),
            weightKg = 70.0,
            isFemale = true,
            ageYears = 75
        )

        assertEquals(13, female30.micronutrients.count { it.group == NutrientGroup.VITAMINS })
        assertEquals(9, female30.micronutrients.count { it.group == NutrientGroup.MINERALS })
        assertEquals(18.0, female30.micronutrients.first { it.key == "iron" }.target)
        assertEquals(8.0, male30.micronutrients.first { it.key == "iron" }.target)
        assertEquals(8.0, senior75.micronutrients.first { it.key == "iron" }.target)
        assertEquals(1200.0, senior75.micronutrients.first { it.key == "calcium" }.target)
        assertEquals(20.0, senior75.micronutrients.first { it.key == "vitaminD" }.target)
        assertEquals(700.0, female30.micronutrients.first { it.key == "vitaminA" }.target)
        assertEquals(900.0, male30.micronutrients.first { it.key == "vitaminA" }.target)
    }

    @Test
    fun whoBodyWeightEaaTargetsAndLeucineMpsTrigger() {
        val summary = MicronutrientAndAminoEngine.analyzeDaily(
            foods = listOf(
                FoodNutrientInput(
                    name = "Whey Protein Isolate",
                    mealSlot = "BREAKFAST",
                    servingGrams = 35.0,
                    proteinG = 30.0
                ),
                FoodNutrientInput(
                    name = "Chicken Breast",
                    mealSlot = "LUNCH",
                    servingGrams = 200.0,
                    proteinG = 62.0
                )
            ),
            weightKg = 80.0
        )

        assertEquals(9, summary.aminoAcids.size)
        val leuRow = summary.aminoAcids.first { it.key == "leucine" }
        assertEquals(3120.0, leuRow.targetMg) // 39 mg/kg * 80 kg
        assertEquals(2, summary.mpsMealsHitCount)
        assertTrue(summary.leucineGrams > 7.5, "Expected >7.5g leucine across 30g whey + 62g chicken")
        assertTrue(summary.bcaaGrams > 15.0)
        assertEquals(100, summary.proteinCompletenessPct)
    }

    @Test
    fun collagenHasZeroTryptophanAndZeroCompleteness() {
        val summary = MicronutrientAndAminoEngine.analyzeDaily(
            foods = listOf(
                FoodNutrientInput(
                    name = "Hydrolyzed Collagen Peptides",
                    mealSlot = "SNACK",
                    servingGrams = 20.0,
                    proteinG = 18.0
                )
            ),
            weightKg = 70.0
        )

        val trp = summary.aminoAcids.first { it.key == "tryptophan" }
        assertEquals(0.0, trp.consumedMg)
        assertEquals(0, summary.proteinCompletenessPct)
        assertEquals(AminoConfidence.ARCHETYPE_ESTIMATED, summary.aminoConfidence)
    }

    @Test
    fun wheatOnlyFlagsLysineAndComplementaryLentilsRaiseCompleteness() {
        val wheatOnly = MicronutrientAndAminoEngine.analyzeDaily(
            foods = listOf(
                FoodNutrientInput(
                    name = "Whole Wheat Bread",
                    mealSlot = "LUNCH",
                    servingGrams = 200.0,
                    proteinG = 26.0
                )
            ),
            weightKg = 75.0
        )
        assertEquals("Lysine", wheatOnly.limitingAminoName)
        assertNotNull(wheatOnly.complementaryPairingTip)
        assertTrue(wheatOnly.complementaryPairingTip!!.contains("Lysine"))

        val paired = MicronutrientAndAminoEngine.analyzeDaily(
            foods = listOf(
                FoodNutrientInput(
                    name = "Whole Wheat Bread",
                    mealSlot = "LUNCH",
                    servingGrams = 200.0,
                    proteinG = 26.0
                ),
                FoodNutrientInput(
                    name = "Lentils",
                    mealSlot = "LUNCH",
                    servingGrams = 250.0,
                    proteinG = 22.5
                )
            ),
            weightKg = 75.0
        )
        assertTrue(paired.proteinCompletenessPct > wheatOnly.proteinCompletenessPct)
    }

    @Test
    fun calorieOnlyQuickAddNeverFabricatesAminos() {
        val summary = MicronutrientAndAminoEngine.analyzeDaily(
            foods = listOf(
                FoodNutrientInput(
                    name = "Quick Add Calories",
                    mealSlot = "SNACK",
                    servingGrams = 0.0,
                    proteinG = 20.0,
                    isCalorieOnly = true
                )
            ),
            weightKg = 75.0
        )

        assertEquals(AminoConfidence.UNKNOWN, summary.aminoConfidence)
        assertEquals(0, summary.proteinCompletenessPct)
        assertEquals(0.0, summary.leucineGrams)
    }

    @Test
    fun usdaWholeFoodEnrichesExtendedVitaminsAndOmega3() {
        val summary = MicronutrientAndAminoEngine.analyzeDaily(
            foods = listOf(
                FoodNutrientInput(
                    name = "Salmon",
                    mealSlot = "DINNER",
                    servingGrams = 150.0,
                    proteinG = 30.0
                )
            ),
            weightKg = 75.0
        )
        val omega3 = summary.micronutrients.first { it.key == "omega3" }
        val selenium = summary.micronutrients.first { it.key == "selenium" }
        val b12 = summary.micronutrients.first { it.key == "vitaminB12" }

        assertEquals(AminoConfidence.MEASURED_USDA, summary.aminoConfidence)
        assertTrue(omega3.consumed >= 3.0, "150g salmon should supply >3g omega-3, got ${omega3.consumed}")
        assertTrue(selenium.consumed >= 50.0)
        assertTrue(b12.consumed >= 4.0)
    }
}
