package app.rynpace.github.data.nutrition

import kotlin.math.roundToInt

/**
 * Offline USDA-inspired whole-food entry with honest nullable micronutrients
 * (null means "unknown / not measured", never fake 0).
 */
data class OfflineWholeFood(
    val id: String,
    val name: String,
    val aliases: List<String>,
    val defaultUnitLabel: String,
    val defaultServingGrams: Double,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double? = null,
    val ironMgPer100g: Double? = null,
    val calciumMgPer100g: Double? = null,
    val potassiumMgPer100g: Double? = null,
    val vitaminCMgPer100g: Double? = null,
    val magnesiumMgPer100g: Double? = null,
    val gPerMl: Double = 1.0
) {
    /** Grams of protein delivered per 100 kcal — OpenNutrition's signature high-protein filter. */
    val proteinPer100Kcal: Double
        get() = if (kcalPer100g > 1.0) (proteinPer100g / kcalPer100g) * 100.0 else 0.0
}

data class ParsedMealItem(
    val rawClause: String,
    val matchedFood: OfflineWholeFood,
    val servingGrams: Double,
    val quantityLabel: String,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double
)

/**
 * Deterministic, 100% offline "Describe Your Meal" natural-language parser.
 * Parses everyday phrases like "2 eggs, a banana and 200g greek yogurt" with zero AI calls.
 */
object MealTextParser {

    val CATALOG: List<OfflineWholeFood> = listOf(
        // Proteins & Eggs
        OfflineWholeFood("egg", "Whole Egg", listOf("egg", "eggs", "boiled egg", "poached egg", "fried egg", "scrambled egg"), "egg", 50.0, 143.0, 12.6, 0.7, 9.5, 0.0, 1.75, 56.0, 138.0, 0.0, 12.0),
        OfflineWholeFood("egg_white", "Egg White", listOf("egg white", "egg whites"), "white", 33.0, 52.0, 10.9, 0.7, 0.2, 0.0, 0.08, 7.0, 163.0, 0.0, 11.0),
        OfflineWholeFood("chicken_breast", "Chicken Breast (Cooked)", listOf("chicken breast", "chicken", "grilled chicken", "baked chicken"), "serving", 150.0, 165.0, 31.0, 0.0, 3.6, 0.0, 1.04, 15.0, 256.0, 0.0, 29.0),
        OfflineWholeFood("chicken_thigh", "Chicken Thigh (Cooked)", listOf("chicken thigh", "chicken thighs"), "thigh", 110.0, 209.0, 26.0, 0.0, 10.9, 0.0, 1.3, 12.0, 240.0, 0.0, 24.0),
        OfflineWholeFood("turkey_breast", "Turkey Breast", listOf("turkey", "turkey breast", "ground turkey"), "serving", 150.0, 147.0, 30.1, 0.0, 2.1, 0.0, 1.1, 14.0, 249.0, 0.0, 28.0),
        OfflineWholeFood("salmon", "Atlantic Salmon", listOf("salmon", "grilled salmon", "baked salmon"), "fillet", 150.0, 208.0, 20.4, 0.0, 13.4, 0.0, 0.8, 12.0, 363.0, 0.0, 29.0),
        OfflineWholeFood("tuna", "Tuna (In Water)", listOf("tuna", "canned tuna", "tuna fish"), "can", 120.0, 116.0, 25.5, 0.0, 0.8, 0.0, 1.5, 11.0, 237.0, 0.0, 27.0),
        OfflineWholeFood("shrimp", "Shrimp (Cooked)", listOf("shrimp", "prawns", "prawn"), "serving", 120.0, 99.0, 24.0, 0.2, 0.3, 0.0, 0.5, 70.0, 259.0, 0.0, 39.0),
        OfflineWholeFood("cod", "Cod / White Fish", listOf("cod", "tilapia", "white fish", "haddock"), "fillet", 150.0, 105.0, 22.8, 0.0, 0.9, 0.0, 0.5, 14.0, 244.0, 0.0, 42.0),
        OfflineWholeFood("lean_beef", "Lean Ground Beef (93/7)", listOf("beef", "ground beef", "steak", "sirloin", "lean beef"), "serving", 150.0, 196.0, 26.2, 0.0, 9.6, 0.0, 2.6, 12.0, 340.0, 0.0, 23.0),
        OfflineWholeFood("tofu", "Firm Tofu", listOf("tofu", "firm tofu", "silken tofu"), "serving", 150.0, 144.0, 17.3, 2.8, 8.7, 2.3, 2.7, 683.0, 237.0, 0.2, 58.0),
        OfflineWholeFood("tempeh", "Tempeh", listOf("tempeh"), "serving", 100.0, 192.0, 20.3, 7.6, 10.8, null, 2.7, 111.0, 412.0, 0.0, 81.0),
        OfflineWholeFood("paneer", "Paneer", listOf("paneer", "cottage cheese indian"), "serving", 100.0, 265.0, 18.3, 1.2, 20.8, 0.0, 0.2, 208.0, 100.0, 0.0, 12.0),
        OfflineWholeFood("whey_protein", "Whey Protein Powder", listOf("whey", "whey protein", "protein shake", "protein powder"), "scoop", 32.0, 385.0, 78.0, 7.5, 4.5, 1.0, 1.2, 420.0, 500.0, 0.0, 60.0),
        OfflineWholeFood("protein_bar", "Protein Bar", listOf("protein bar", "protein bars"), "bar", 60.0, 365.0, 33.3, 35.0, 11.7, 10.0, 1.8, 220.0, 280.0, 0.0, 55.0),
        OfflineWholeFood("edamame", "Edamame (Shelled)", listOf("edamame", "soybeans"), "cup", 155.0, 121.0, 11.9, 8.9, 5.2, 5.2, 2.3, 63.0, 436.0, 6.1, 64.0),

        // Dairy & Alternatives
        OfflineWholeFood("greek_yogurt", "Greek Yogurt (Nonfat)", listOf("greek yogurt", "greek yoghurt", "skyr"), "cup", 170.0, 59.0, 10.2, 3.6, 0.4, 0.0, 0.07, 110.0, 141.0, 0.0, 11.0, 1.04),
        OfflineWholeFood("plain_yogurt", "Plain Yogurt / Dahi (Whole)", listOf("yogurt", "yoghurt", "plain yogurt", "curd", "dahi"), "cup", 245.0, 61.0, 3.5, 4.7, 3.3, 0.0, 0.05, 121.0, 155.0, 0.5, 12.0, 1.03),
        OfflineWholeFood("cottage_cheese", "Cottage Cheese (Low Fat)", listOf("cottage cheese"), "cup", 113.0, 82.0, 11.1, 4.3, 2.3, 0.0, 0.14, 83.0, 104.0, 0.0, 8.0),
        OfflineWholeFood("milk", "Milk (2% Reduced Fat)", listOf("milk", "dairy milk", "cow milk"), "cup", 244.0, 50.0, 3.3, 4.8, 2.0, 0.0, 0.02, 120.0, 140.0, 0.2, 11.0, 1.03),
        OfflineWholeFood("soy_milk", "Soy Milk (Unsweetened)", listOf("soy milk", "soymilk"), "cup", 240.0, 33.0, 3.3, 1.6, 1.6, 0.6, 0.4, 123.0, 118.0, 0.0, 19.0, 1.01),
        OfflineWholeFood("almond_milk", "Almond Milk (Unsweetened)", listOf("almond milk"), "cup", 240.0, 15.0, 0.6, 0.6, 1.2, 0.3, 0.3, 184.0, 67.0, 0.0, 7.0, 1.0),
        OfflineWholeFood("cheddar", "Cheddar Cheese", listOf("cheddar", "cheddar cheese", "cheese"), "slice", 28.0, 403.0, 24.9, 1.3, 33.1, 0.0, 0.68, 721.0, 98.0, 0.0, 28.0),
        OfflineWholeFood("mozzarella", "Mozzarella Cheese (Part-Skim)", listOf("mozzarella", "mozzarella cheese"), "serving", 28.0, 280.0, 27.5, 3.1, 17.1, 0.0, 0.22, 731.0, 84.0, 0.0, 24.0),
        OfflineWholeFood("feta", "Feta Cheese", listOf("feta", "feta cheese"), "serving", 28.0, 265.0, 14.2, 4.1, 21.3, 0.0, 0.65, 493.0, 62.0, 0.0, 19.0),

        // Grains, Breads & Legumes
        OfflineWholeFood("oats", "Rolled Oats (Dry)", listOf("oats", "oatmeal", "rolled oats", "porridge"), "cup", 80.0, 389.0, 16.9, 66.3, 6.9, 10.6, 4.72, 54.0, 429.0, 0.0, 177.0, 0.40),
        OfflineWholeFood("white_rice", "White Rice (Cooked)", listOf("white rice", "rice", "basmati rice", "jasmine rice"), "cup", 158.0, 130.0, 2.7, 28.2, 0.3, 0.4, 0.2, 10.0, 35.0, 0.0, 12.0),
        OfflineWholeFood("brown_rice", "Brown Rice (Cooked)", listOf("brown rice"), "cup", 195.0, 112.0, 2.6, 23.5, 0.9, 1.8, 0.42, 10.0, 43.0, 0.0, 43.0),
        OfflineWholeFood("quinoa", "Quinoa (Cooked)", listOf("quinoa"), "cup", 185.0, 120.0, 4.4, 21.3, 1.9, 2.8, 1.49, 17.0, 172.0, 0.0, 64.0),
        OfflineWholeFood("pasta", "Pasta (Cooked)", listOf("pasta", "spaghetti", "penne", "noodles", "macaroni"), "cup", 140.0, 158.0, 5.8, 30.9, 0.9, 1.8, 1.28, 7.0, 44.0, 0.0, 18.0),
        OfflineWholeFood("whole_wheat_bread", "Whole Wheat Bread", listOf("bread", "toast", "whole wheat bread", "sourdough"), "slice", 35.0, 247.0, 13.0, 41.3, 3.4, 7.0, 2.5, 107.0, 248.0, 0.0, 82.0),
        OfflineWholeFood("bagel", "Plain Bagel", listOf("bagel", "bagels"), "bagel", 98.0, 257.0, 10.0, 50.5, 1.6, 2.3, 3.6, 74.0, 101.0, 0.0, 29.0),
        OfflineWholeFood("roti", "Whole Wheat Roti / Chapati", listOf("roti", "chapati", "phulka", "tortilla", "wrap"), "piece", 40.0, 297.0, 9.8, 55.8, 3.7, 9.7, 3.0, 32.0, 210.0, 0.0, 72.0),
        OfflineWholeFood("lentils", "Cooked Lentils / Dal", listOf("lentils", "lentil", "dal", "daal", "moong dal"), "cup", 198.0, 116.0, 9.0, 20.1, 0.4, 7.9, 3.33, 19.0, 369.0, 1.5, 36.0),
        OfflineWholeFood("chickpeas", "Cooked Chickpeas / Chana", listOf("chickpeas", "chickpea", "chana", "garbanzo"), "cup", 164.0, 164.0, 8.9, 27.4, 2.6, 7.6, 2.89, 49.0, 291.0, 1.3, 48.0),
        OfflineWholeFood("hummus", "Hummus", listOf("hummus"), "serving", 30.0, 166.0, 7.9, 14.3, 9.6, 6.0, 2.44, 38.0, 228.0, 0.0, 71.0, 1.05),
        OfflineWholeFood("black_beans", "Black Beans (Cooked)", listOf("black beans", "beans", "kidney beans", "rajma"), "cup", 172.0, 132.0, 8.9, 23.7, 0.5, 8.7, 2.1, 27.0, 355.0, 0.0, 70.0),
        OfflineWholeFood("sweet_potato", "Sweet Potato (Baked)", listOf("sweet potato", "sweet potatoes"), "medium", 130.0, 90.0, 2.0, 20.7, 0.15, 3.3, 0.69, 38.0, 475.0, 19.6, 27.0),
        OfflineWholeFood("potato", "Potato (Boiled / Baked)", listOf("potato", "potatoes"), "medium", 150.0, 87.0, 1.9, 20.1, 0.1, 1.8, 0.31, 5.0, 379.0, 13.0, 22.0),

        // Fruits
        OfflineWholeFood("banana", "Banana", listOf("banana", "bananas"), "medium", 118.0, 89.0, 1.1, 22.8, 0.3, 2.6, 0.26, 5.0, 358.0, 8.7, 27.0),
        OfflineWholeFood("apple", "Apple", listOf("apple", "apples"), "medium", 182.0, 52.0, 0.3, 13.8, 0.2, 2.4, 0.12, 6.0, 107.0, 4.6, 5.0),
        OfflineWholeFood("blueberries", "Blueberries", listOf("blueberries", "blueberry", "berries"), "cup", 148.0, 57.0, 0.7, 14.5, 0.3, 2.4, 0.28, 6.0, 77.0, 9.7, 6.0),
        OfflineWholeFood("strawberries", "Strawberries", listOf("strawberries", "strawberry"), "cup", 150.0, 32.0, 0.7, 7.7, 0.3, 2.0, 0.41, 16.0, 153.0, 58.8, 13.0),
        OfflineWholeFood("orange", "Orange", listOf("orange", "oranges", "mandarin", "clementine"), "medium", 131.0, 47.0, 0.9, 11.8, 0.1, 2.4, 0.1, 40.0, 181.0, 53.2, 10.0),
        OfflineWholeFood("mango", "Mango", listOf("mango", "mangoes"), "cup", 165.0, 60.0, 0.8, 15.0, 0.4, 1.6, 0.16, 11.0, 168.0, 36.4, 10.0),
        OfflineWholeFood("avocado", "Avocado", listOf("avocado", "avocados", "guacamole"), "half", 100.0, 160.0, 2.0, 8.5, 14.7, 6.7, 0.55, 12.0, 485.0, 10.0, 29.0),
        OfflineWholeFood("dates", "Medjool Dates", listOf("date", "dates"), "piece", 24.0, 277.0, 1.8, 75.0, 0.2, 6.7, 0.9, 64.0, 696.0, 0.0, 54.0),

        // Vegetables
        OfflineWholeFood("broccoli", "Broccoli", listOf("broccoli"), "cup", 91.0, 34.0, 2.8, 6.6, 0.4, 2.6, 0.73, 47.0, 316.0, 89.2, 21.0),
        OfflineWholeFood("spinach", "Spinach", listOf("spinach", "palak", "greens", "salad"), "cup", 60.0, 23.0, 2.9, 3.6, 0.4, 2.2, 2.71, 99.0, 558.0, 28.1, 79.0),
        OfflineWholeFood("bell_pepper", "Bell Pepper", listOf("bell pepper", "pepper", "capsicum"), "medium", 120.0, 31.0, 1.0, 6.0, 0.3, 2.1, 0.43, 7.0, 211.0, 127.7, 12.0),
        OfflineWholeFood("tomato", "Tomato", listOf("tomato", "tomatoes"), "medium", 123.0, 18.0, 0.9, 3.9, 0.2, 1.2, 0.27, 10.0, 237.0, 13.7, 11.0),
        OfflineWholeFood("cucumber", "Cucumber", listOf("cucumber", "cucumbers"), "cup", 104.0, 15.0, 0.7, 3.6, 0.1, 0.5, 0.28, 16.0, 147.0, 2.8, 13.0),
        OfflineWholeFood("carrots", "Carrots", listOf("carrot", "carrots"), "medium", 61.0, 41.0, 0.9, 9.6, 0.2, 2.8, 0.3, 33.0, 320.0, 5.9, 12.0),

        // Healthy Fats, Nuts & Seeds
        OfflineWholeFood("olive_oil", "Extra Virgin Olive Oil", listOf("olive oil", "avocado oil", "cooking oil", "oil"), "tbsp", 13.5, 884.0, 0.0, 0.0, 100.0, 0.0, 0.56, 1.0, 1.0, 0.0, 0.0, 0.92),
        OfflineWholeFood("butter", "Butter (Unsalted)", listOf("butter", "unsalted butter", "salted butter"), "tbsp", 14.2, 717.0, 0.85, 0.06, 81.1, 0.0, 0.02, 24.0, 24.0, 0.0, 2.0, 0.95),
        OfflineWholeFood("ghee", "Ghee (Clarified Butter)", listOf("ghee", "clarified butter"), "tbsp", 14.0, 900.0, 0.0, 0.0, 99.5, 0.0, 0.0, 4.0, 5.0, 0.0, 0.0, 0.93),
        OfflineWholeFood("peanut_butter", "Peanut Butter", listOf("peanut butter", "pb", "almond butter"), "tbsp", 16.0, 588.0, 25.1, 20.0, 50.4, 6.0, 1.9, 43.0, 649.0, 0.0, 154.0, 1.08),
        OfflineWholeFood("almonds", "Almonds", listOf("almonds", "almond", "nuts", "mixed nuts"), "handful", 28.0, 579.0, 21.2, 21.6, 49.9, 12.5, 3.71, 269.0, 733.0, 0.0, 270.0),
        OfflineWholeFood("walnuts", "Walnuts", listOf("walnuts", "walnut"), "handful", 28.0, 654.0, 15.2, 13.7, 65.2, 6.7, 2.91, 98.0, 441.0, 1.3, 158.0),
        OfflineWholeFood("chia_seeds", "Chia Seeds", listOf("chia", "chia seeds", "flax", "flaxseed"), "tbsp", 12.0, 486.0, 16.5, 42.1, 30.7, 34.4, 7.72, 631.0, 407.0, 1.6, 335.0),
        OfflineWholeFood("honey", "Raw Honey", listOf("honey", "maple syrup"), "tbsp", 21.0, 304.0, 0.3, 82.4, 0.0, 0.2, 0.42, 6.0, 52.0, 0.5, 2.0, 1.42),
        OfflineWholeFood("dark_chocolate", "Dark Chocolate (70%+)", listOf("dark chocolate", "chocolate"), "square", 20.0, 598.0, 7.8, 45.9, 42.6, 10.9, 11.9, 73.0, 715.0, 0.0, 228.0),
        OfflineWholeFood("coffee_latte", "Coffee Latte (Milk)", listOf("latte", "cappuccino", "iced coffee", "coffee with milk"), "cup", 240.0, 42.0, 2.8, 4.1, 1.6, 0.0, 0.05, 100.0, 130.0, 0.0, 12.0, 1.02)
    )

    private val PRIMARY_SPLIT_REGEX = Regex("""\s*(?:,|\+|&|\n|\band\b)\s*""", RegexOption.IGNORE_CASE)
    private val WITH_SPLIT_REGEX = Regex("""\s+\bwith\b\s+""", RegexOption.IGNORE_CASE)
    private val QUANTITY_UNIT_REGEX = Regex(
        """^\s*(\d+(?:\.\d+)?|1/2|1/4|3/4|half|a|an)\s*(kg|g|grams?|oz|fl\s*oz|lb|lbs|ml|l|cups?|tbsp|tablespoons?|tsp|teaspoons?|scoops?|slices?|pieces?|handfuls?|cans?|fillets?|bars?|medium|large|small)?\b\s*(?:of\s+)?(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val ALIAS_MATCHERS: List<Pair<Regex, OfflineWholeFood>> by lazy {
        CATALOG
            .flatMap { food -> food.aliases.map { alias -> alias to food } }
            .sortedByDescending { (alias, _) -> alias.length }
            .map { (alias, food) ->
                Regex("""(?i)\b${Regex.escape(alias)}\b""") to food
            }
    }

    fun parseMealDescription(input: String): List<ParsedMealItem> {
        val cleaned = input.trim()
        if (cleaned.isEmpty()) return emptyList()

        val primaryClauses = cleaned.split(PRIMARY_SPLIT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
        // Only split on "with" if the clause as a whole does NOT match a compound alias like "coffee with milk"
        val clauses = primaryClauses.flatMap { clause ->
            val hasCompoundWithAlias = clause.contains("with", ignoreCase = true) &&
                CATALOG.any { food ->
                    food.aliases.any { alias ->
                        alias.contains("with", ignoreCase = true) &&
                            Regex("""(?i)\b${Regex.escape(alias)}\b""").containsMatchIn(clause)
                    }
                }
            if (hasCompoundWithAlias) listOf(clause)
            else clause.split(WITH_SPLIT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
        }
        val results = mutableListOf<ParsedMealItem>()

        for (clause in clauses) {
            val match = QUANTITY_UNIT_REGEX.find(clause)
            val qtyToken = match?.groupValues?.getOrNull(1)?.lowercase()?.trim().orEmpty()
            val unitToken = match?.groupValues?.getOrNull(2)?.lowercase()?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            val remainder = match?.groupValues?.getOrNull(3)?.trim().takeIf { !it.isNullOrBlank() } ?: clause

            val qty = parseQuantityToken(qtyToken)
            val food = findBestFoodMatch(remainder) ?: findBestFoodMatch(clause) ?: continue

            val grams = resolveServingGrams(food, qty, unitToken)
            val scale = grams / 100.0
            val label = buildQuantityLabel(qty, unitToken, grams, food.defaultUnitLabel)

            results.add(
                ParsedMealItem(
                    rawClause = clause,
                    matchedFood = food,
                    servingGrams = (grams * 10.0).roundToInt() / 10.0,
                    quantityLabel = label,
                    calories = (food.kcalPer100g * scale * 10.0).roundToInt() / 10.0,
                    proteinG = (food.proteinPer100g * scale * 10.0).roundToInt() / 10.0,
                    carbsG = (food.carbsPer100g * scale * 10.0).roundToInt() / 10.0,
                    fatG = (food.fatPer100g * scale * 10.0).roundToInt() / 10.0,
                    fiberG = ((food.fiberPer100g ?: 0.0) * scale * 10.0).roundToInt() / 10.0
                )
            )
        }
        return results
    }

    fun searchCatalog(
        query: String,
        sortByProteinDensity: Boolean = false
    ): List<OfflineWholeFood> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            CATALOG
        } else {
            CATALOG.filter { food ->
                food.name.lowercase().contains(q) || food.aliases.any { it.contains(q) }
            }
        }
        return if (sortByProteinDensity) {
            filtered.sortedByDescending { it.proteinPer100Kcal }
        } else {
            filtered
        }
    }

    /** Recommends foods that fit inside remaining kcal and maximize protein density. */
    fun whatFitsNow(
        remainingKcal: Int,
        remainingProteinG: Int,
        limit: Int = 5
    ): List<Pair<OfflineWholeFood, Double>> {
        val kcalCap = remainingKcal.coerceAtLeast(80).toDouble()
        val prioritized = if (remainingProteinG >= 15) {
            CATALOG.sortedByDescending { it.proteinPer100Kcal }
        } else {
            CATALOG.sortedByDescending { (it.fiberPer100g ?: 0.0) + it.proteinPer100Kcal * 0.3 }
        }

        return prioritized
            .mapNotNull { food ->
                val defaultKcal = food.kcalPer100g * (food.defaultServingGrams / 100.0)
                if (defaultKcal in 35.0..kcalCap) {
                    food to food.defaultServingGrams
                } else {
                    null
                }
            }
            .take(limit)
    }

    private fun findBestFoodMatch(text: String): OfflineWholeFood? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        // ALIAS_MATCHERS is sorted longest-alias-first and uses strict word-boundary regexes
        return ALIAS_MATCHERS.firstOrNull { (regex, _) -> regex.containsMatchIn(clean) }?.second
    }

    private fun parseQuantityToken(token: String): Double = when (token) {
        "", "a", "an" -> 1.0
        "half", "1/2" -> 0.5
        "1/4" -> 0.25
        "3/4" -> 0.75
        else -> token.toDoubleOrNull()?.coerceIn(0.1, 2000.0) ?: 1.0
    }

    private fun resolveServingGrams(food: OfflineWholeFood, qty: Double, unit: String): Double {
        return when (unit) {
            "g", "gram", "grams" -> qty
            "kg" -> qty * 1000.0
            "oz" -> qty * 28.3495
            "fl oz" -> qty * 29.5735 * food.gPerMl
            "lb", "lbs" -> qty * 453.592
            "ml" -> qty * food.gPerMl
            "l" -> qty * 1000.0 * food.gPerMl
            "tbsp", "tablespoon", "tablespoons" -> qty * 14.7868 * food.gPerMl
            "tsp", "teaspoon", "teaspoons" -> qty * 4.9289 * food.gPerMl
            "cup", "cups" -> qty * if (food.defaultUnitLabel == "cup") food.defaultServingGrams else 236.588 * food.gPerMl
            "scoop", "scoops" -> qty * 32.0
            "slice", "slices" -> qty * 35.0
            "bar", "bars" -> qty * if (food.defaultUnitLabel == "bar") food.defaultServingGrams else 60.0
            "handful", "handfuls" -> qty * 28.0
            "large" -> qty * food.defaultServingGrams * 1.25
            "small" -> qty * food.defaultServingGrams * 0.75
            else -> qty * food.defaultServingGrams
        }.coerceIn(2.0, 2500.0)
    }

    private fun buildQuantityLabel(qty: Double, unit: String, grams: Double, defaultUnit: String): String {
        val qStr = if (qty == qty.toLong().toDouble()) qty.toLong().toString() else qty.toString()
        return when {
            unit in setOf("g", "gram", "grams", "ml") -> "${grams.roundToInt()} $unit"
            unit.isNotBlank() -> "$qStr $unit (${grams.roundToInt()}g)"
            else -> "$qStr $defaultUnit (${grams.roundToInt()}g)"
        }
    }
}
