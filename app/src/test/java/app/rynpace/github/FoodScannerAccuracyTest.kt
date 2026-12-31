package app.rynpace.github

import app.rynpace.github.data.PackageLabel
import app.rynpace.github.data.network.OpenFoodFactsNutriments
import app.rynpace.github.data.network.OpenFoodFactsProduct
import app.rynpace.github.data.network.YukaHealthScorer
import app.rynpace.github.data.nutrition.NutritionLabelOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FoodScannerAccuracyTest {

    @Test
    fun energy100gIsAlwaysConvertedFromKjEvenWhenEnergyUnitIsKcal() {
        // Real Open Food Facts v2 bug: energy_100g is ALWAYS kJ even when energy_unit == "kcal"
        val nutriments = OpenFoodFactsNutriments(
            energy100g = 1673.6, // 400 kcal in kJ
            energyUnit = "kcal",
            proteins100g = 10.0,
            carbohydrates100g = 70.0,
            fat100g = 9.0
        )
        val kcal = YukaHealthScorer.convertEnergyToKcal(nutriments)
        assertEquals(400.0, kcal!!, 0.5)
    }

    @Test
    fun unqualifiedPerServingEnergyIsNeverUsedAsPer100g() {
        val nutriments = OpenFoodFactsNutriments(
            energyKcal = 120.0, // per-serving unqualified field only
            energyKj = 502.0
        )
        assertNull(YukaHealthScorer.convertEnergyToKcal(nutriments))
    }

    @Test
    fun atwaterAndKjTypoDetectionFixesAndFlagsBadOffEntries() {
        val badEntry = OpenFoodFactsProduct(
            code = "1234567890123",
            productNameEn = "Oat Bar",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = 1674.0, // contributor typed kJ into energy-kcal_100g!
                proteins100g = 10.0,
                carbohydrates100g = 60.0,
                fat100g = 13.0 // Atwater = 40 + 240 + 117 = 397 kcal
            )
        )
        val mapped = YukaHealthScorer.mapProduct(badEntry)
        assertEquals(400.1, mapped.kcalPer100g, 2.0)
        assertTrue(mapped.dataQualityWarnings.any { it.contains("kJ", ignoreCase = true) })
    }

    @Test
    fun sodiumOverflowUsesSaltCrossCheckAndMicroOverflowReturnsUnknown() {
        val buggyProduct = OpenFoodFactsProduct(
            code = "5555555555555",
            productNameEn = "Fortified Cereal",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = 380.0,
                proteins100g = 10.0,
                carbohydrates100g = 75.0,
                fat100g = 4.0,
                sodium100g = 450.0, // contributor typed 450 mg into grams field (450,000 mg!)
                salt100g = 1.125, // 1.125g salt = 450mg sodium
                vitaminD100g = 5.0 // implausible 5,000,000 µg with no unit hint
            )
        )
        val mapped = YukaHealthScorer.mapProduct(buggyProduct)
        assertEquals(450.0, mapped.sodiumMgPer100g, 1.0)
        assertTrue("vitaminD" in mapped.missingMicros)
        assertEquals(0.0, mapped.vitaminDMcgPer100g, 0.001)
        assertTrue(mapped.dataQualityWarnings.any { it.contains("Vitamin D") })
    }

    @Test
    fun servingSizeParsingAndLiquidVolumeBasisDetectionWorkAccurately() {
        // Dual-unit milk label with explicit grams should use gram basis, not volumeBasis
        val dualMilk = OpenFoodFactsProduct(
            code = "1111111111111",
            productNameEn = "Whole Milk",
            servingSize = "1 cup (240 ml / 245 g)"
        )
        val (milkServing, milkVol) = YukaHealthScorer.resolveServingAndBasis(dualMilk)
        assertEquals(245.0, milkServing!!, 0.1)
        assertFalse(milkVol)

        // Pure beverage in fl oz -> volumeBasis = true, converted to ml
        val soda = OpenFoodFactsProduct(
            code = "2222222222222",
            productNameEn = "Sparkling Water",
            servingQuantity = 12.0,
            servingQuantityUnit = "fl oz"
        )
        val (sodaServing, sodaVol) = YukaHealthScorer.resolveServingAndBasis(soda)
        assertEquals(354.88, sodaServing!!, 0.5)
        assertTrue(sodaVol)
    }

    @Test
    fun ocrParserNormalizesUsFdaPerServingAndEuPer100gLabels() {
        val usFdaLabel = """
            Nutrition Facts
            8 servings per container
            Serving size 2/3 cup (55g)
            Calories 230
            Total Fat 8g
            Saturated Fat 1g
            Sodium 160mg
            Total Carbohydrate 37g
            Dietary Fiber 4g
            Total Sugars 12g
            Includes 10g Added Sugars
            Protein 3g
            Vitamin D 2mcg
            Calcium 260mg
            Iron 8mg
            Potassium 235mg
        """.trimIndent()

        val parsedUs = NutritionLabelOcrParser.parse(usFdaLabel)
        assertTrue(parsedUs.isPerServingSource)
        assertFalse(parsedUs.isVolumeBasis)
        assertEquals(55.0, parsedUs.servingAmount!!, 0.1)
        // 230 / 55 * 100 = 418.18 kcal per 100g
        assertEquals(418.18, parsedUs.kcalPer100!!, 0.5)
        assertEquals(5.45, parsedUs.proteinPer100!!, 0.1)
        assertEquals(18.18, parsedUs.addedSugarPer100!!, 0.1)
        assertEquals(290.9, parsedUs.sodiumMgPer100!!, 1.0)
        assertEquals(3.64, parsedUs.vitaminDMcgPer100!!, 0.1)
        assertEquals(472.7, parsedUs.calciumMgPer100!!, 1.0)

        val euLabel = """
            Nutrition information per 100 g
            Energy 1674 kJ
            Fat 12,5 g
            of which saturates 2,0 g
            Carbohydrate 58,0 g
            of which sugars 14,0 g
            Fibre 6,5 g
            Protein 9,2 g
            Salt 1,2 g
        """.trimIndent()

        val parsedEu = NutritionLabelOcrParser.parse(euLabel)
        assertFalse(parsedEu.isPerServingSource)
        assertEquals(400.1, parsedEu.kcalPer100!!, 0.5)
        assertEquals(12.5, parsedEu.fatPer100!!, 0.01)
        assertEquals(9.2, parsedEu.proteinPer100!!, 0.01)
        assertEquals(480.0, parsedEu.sodiumMgPer100!!, 1.0) // 1.2g salt -> 480mg sodium
    }

    @Test
    fun personalLabelCorrectionPreservesUntouchedMicronutrients() {
        val original = YukaHealthScorer.mapProduct(
            OpenFoodFactsProduct(
                code = "0012345678905",
                productNameEn = "Fortified Milk",
                nutriments = OpenFoodFactsNutriments(
                    energyKcal100g = 60.0,
                    proteins100g = 3.2,
                    carbohydrates100g = 4.8,
                    fat100g = 3.3,
                    calcium100g = 0.120, // 120 mg
                    vitaminD100g = 0.000002 // 2 µg
                )
            )
        )
        val edited = PackageLabel.from(original).copy(kcal = 62.0, version = 1, date = "2026-12-30")
        val roundTripped = PackageLabel.read(edited.json()).product()
        assertEquals(62.0, roundTripped.kcalPer100g, 0.01)
        assertEquals(120.0, roundTripped.calciumMgPer100g, 0.1)
        assertEquals(2.0, roundTripped.vitaminDMcgPer100g, 0.01)
        assertFalse("calcium" in roundTripped.missingMicros)
        assertFalse("vitaminD" in roundTripped.missingMicros)
        assertTrue("zinc" in roundTripped.missingMicros)
    }
}
