package app.rynpace.github.shared

import app.rynpace.github.data.nutrition.BarcodeNormalizer
import app.rynpace.github.data.nutrition.MealTextParser
import app.rynpace.github.shared.platform.BarcodeLookupCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BarcodeAndMealAccuracyTest {

    @Test
    fun barcodeNormalizerValidatesCheckDigitsAndExpandsUpcE() {
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("3017620422003")) // Nutella EAN-13
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("049000028904")) // Coca-Cola UPC-A
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("3017620422004"))

        // Standard GS1 UPC-E -> UPC-A expansion (04252614 -> 042100005264)
        assertEquals("042100005264", BarcodeNormalizer.expandUpcE("04252614"))
        val candidates = BarcodeNormalizer.candidateLookupCodes("04252614")
        assertTrue("0042100005264" in candidates)
        assertTrue("042100005264" in candidates)
        assertTrue("04252614" in candidates)

        // 12-digit UPC-A generates 13-digit 0-padded EAN-13
        assertEquals(listOf("748927028669", "0748927028669"), BarcodeNormalizer.candidateLookupCodes("748927028669"))
        // 13-digit EAN-13 starting with 0 generates 12-digit UPC-A
        assertEquals(listOf("0748927028669", "748927028669"), BarcodeNormalizer.candidateLookupCodes("0748927028669"))
    }

    @Test
    fun sharedOffParserNeverMixesServingAnd100gAndConvertsKjAndCommas() {
        // Only energy-kcal_serving present, macros only in _100g -> must consistently use _100g for ALL fields!
        val mixedBasisJson = """
            {
              "status": 1,
              "product": {
                "product_name": "European Granola",
                "brands": "BioCo",
                "serving_size": "45 g",
                "nutriments": {
                  "energy-kcal_serving": 190,
                  "energy_100g": 1757.28,
                  "proteins_100g": "12,5",
                  "carbohydrates_100g": "60,0",
                  "fat_100g": "14,0"
                }
              }
            }
        """.trimIndent()
        val parsed = BarcodeLookupCatalog.parseOpenFoodFactsJson("3017620422003", mixedBasisJson)
        assertTrue(parsed.found)
        assertEquals("100 g", parsed.servingLabel)
        assertEquals(420, parsed.caloriesKcal) // 1757.28 kJ / 4.184 = 420 kcal (NOT 190 per serving!)
        assertEquals(12.5, parsed.proteinG)
        assertEquals(60.0, parsed.carbsG)
        assertEquals(14.0, parsed.fatG)
    }

    @Test
    fun mealTextParserSeparatesWholeFoodsUsesWordBoundariesAndLiquidDensity() {
        val butter = MealTextParser.parseMealDescription("1 tbsp butter").single()
        assertEquals("butter", butter.matchedFood.id)
        assertTrue(butter.calories in 90.0..115.0, "Expected ~101 kcal for 1 tbsp butter, got ${butter.calories}")

        val ghee = MealTextParser.parseMealDescription("1 tbsp ghee").single()
        assertEquals("ghee", ghee.matchedFood.id)

        val dahi = MealTextParser.parseMealDescription("1 cup dahi").single()
        assertEquals("plain_yogurt", dahi.matchedFood.id)
        assertTrue(dahi.fatG > 5.0, "Whole plain yogurt/dahi must not alias to nonfat Greek yogurt")

        val greek = MealTextParser.parseMealDescription("1 cup greek yogurt").single()
        assertEquals("greek_yogurt", greek.matchedFood.id)

        val bagel = MealTextParser.parseMealDescription("1 bagel").single()
        assertEquals("bagel", bagel.matchedFood.id)
        assertTrue(bagel.servingGrams >= 90.0, "Bagel must not alias to a 35g slice of bread")

        val hummus = MealTextParser.parseMealDescription("2 tbsp hummus").single()
        assertEquals("hummus", hummus.matchedFood.id)

        val bar = MealTextParser.parseMealDescription("1 protein bar").single()
        assertEquals("protein_bar", bar.matchedFood.id)

        val coffee = MealTextParser.parseMealDescription("1 cup coffee with milk").single()
        assertEquals("coffee_latte", coffee.matchedFood.id)

        // Word-boundary protection: "eggplant" must NOT match "egg", "licorice" must NOT match "rice"
        assertTrue(MealTextParser.parseMealDescription("100g eggplant").isEmpty())
        assertTrue(MealTextParser.parseMealDescription("50g licorice").isEmpty())

        // Liquid density: 100 ml olive oil is ~92g, NOT 100g
        val oil = MealTextParser.parseMealDescription("100 ml olive oil").single()
        assertEquals(92.0, oil.servingGrams)
    }
}
