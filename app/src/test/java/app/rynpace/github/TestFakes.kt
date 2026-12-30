package app.rynpace.github

import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.network.OpenFoodFactsNutriments
import app.rynpace.github.data.network.OpenFoodFactsProduct
import app.rynpace.github.data.network.OpenFoodFactsResponse
import app.rynpace.github.data.network.OpenFoodFactsSearchResponse

/**
 * Deterministic in-memory fake for OpenFoodFactsApi so E2E tests exercise
 * real barcode parsing, Yuka scoring, healthier swap filtering, and food search
 * without network flakiness.
 */
class FakeOpenFoodFactsApi(
    private val productsByBarcode: Map<String, OpenFoodFactsProduct> = defaultProducts(),
    private val alternativesByCategory: Map<String, List<OpenFoodFactsProduct>> = defaultAlternatives()
) : OpenFoodFactsApi {

    override suspend fun getProductByBarcode(
        barcode: String,
        fields: String
    ): OpenFoodFactsResponse {
        val product = productsByBarcode[barcode]
        return if (product != null) {
            OpenFoodFactsResponse(status = 1, code = barcode, product = product)
        } else {
            OpenFoodFactsResponse(status = 0, code = barcode, product = null)
        }
    }

    override suspend fun searchProducts(
        query: String,
        searchSimple: Int,
        action: String,
        json: Int,
        pageSize: Int,
        fields: String
    ): OpenFoodFactsSearchResponse {
        val q = query.trim().lowercase()
        val matches = (productsByBarcode.values + alternativesByCategory.values.flatten())
            .distinctBy { it.code }
            .filter {
                (it.productNameEn ?: it.productName).orEmpty().lowercase().contains(q) ||
                    it.brands.orEmpty().lowercase().contains(q)
            }
            .take(pageSize)
        return OpenFoodFactsSearchResponse(count = matches.size, products = matches)
    }

    override suspend fun findHealthierAlternatives(
        categoryTag: String,
        grades: String,
        sortBy: String,
        pageSize: Int,
        fields: String
    ): OpenFoodFactsSearchResponse {
        val list = alternativesByCategory[categoryTag].orEmpty().take(pageSize)
        return OpenFoodFactsSearchResponse(count = list.size, products = list)
    }

    companion object {
        const val BARCODE_CLEAN_OATS = "5010029000016"
        const val BARCODE_HAZARDOUS_SODA = "5449000000996"

        fun defaultProducts(): Map<String, OpenFoodFactsProduct> = mapOf(
            BARCODE_CLEAN_OATS to OpenFoodFactsProduct(
                code = BARCODE_CLEAN_OATS,
                productNameEn = "Organic Rolled Oats",
                brands = "PureGrain",
                servingQuantity = 50.0,
                nutriScoreGrade = "a",
                novaGroup = 1,
                additivesTags = emptyList(),
                labelsTags = listOf("en:organic", "en:eu-organic"),
                categoriesTags = listOf("en:breakfast-cereals", "en:oats"),
                allergensTags = listOf("en:gluten"),
                ingredientsText = "100% organic wholegrain rolled oats",
                nutriments = OpenFoodFactsNutriments(
                    energyKcal100g = 370.0,
                    proteins100g = 13.5,
                    carbohydrates100g = 60.0,
                    fat100g = 7.0,
                    saturatedFat100g = 1.2,
                    sugars100g = 1.1,
                    fiber100g = 10.0,
                    sodium100g = 0.005,
                    iron100g = 0.0045,
                    magnesium100g = 0.14
                )
            ),
            BARCODE_HAZARDOUS_SODA to OpenFoodFactsProduct(
                code = BARCODE_HAZARDOUS_SODA,
                productNameEn = "Neon Citrus Soda",
                brands = "FizzCorp",
                servingQuantity = 330.0,
                nutriScoreGrade = "e",
                novaGroup = 4,
                additivesTags = listOf("en:e102", "en:e951", "en:e211"),
                labelsTags = emptyList(),
                categoriesTags = listOf("en:beverages", "en:sodas"),
                allergensTags = emptyList(),
                ingredientsText = "Carbonated water, sugar, E102, aspartame, sodium benzoate",
                nutriments = OpenFoodFactsNutriments(
                    energyKcal100g = 45.0,
                    proteins100g = 0.0,
                    carbohydrates100g = 11.2,
                    fat100g = 0.0,
                    saturatedFat100g = 0.0,
                    sugars100g = 24.0,
                    fiber100g = 0.0,
                    sodium100g = 0.04
                )
            )
        )

        fun defaultAlternatives(): Map<String, List<OpenFoodFactsProduct>> = mapOf(
            "sodas" to listOf(
                OpenFoodFactsProduct(
                    code = "5449000111222",
                    productNameEn = "Sparkling Lemon Water",
                    brands = "ClearSpring",
                    servingQuantity = 330.0,
                    nutriScoreGrade = "a",
                    novaGroup = 1,
                    additivesTags = emptyList(),
                    labelsTags = listOf("en:organic"),
                    categoriesTags = listOf("en:beverages", "en:sodas"),
                    nutriments = OpenFoodFactsNutriments(
                        energyKcal100g = 2.0,
                        proteins100g = 0.0,
                        carbohydrates100g = 0.2,
                        fat100g = 0.0,
                        sugars100g = 0.0,
                        sodium100g = 0.002
                    )
                )
            )
        )
    }
}
