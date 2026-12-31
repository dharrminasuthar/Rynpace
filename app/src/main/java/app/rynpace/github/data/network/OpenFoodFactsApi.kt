package app.rynpace.github.data.network

import com.squareup.moshi.FromJson
import com.squareup.moshi.Json
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * Distinct failure categories for Open Food Facts barcode lookups (#107) so UI can
 * distinguish missing products (manual entry) from transient network/rate-limit errors (retry).
 */
enum class BarcodeLookupFailureReason {
    INVALID_BARCODE,
    NOT_FOUND,
    RATE_LIMITED,
    OFFLINE_OR_NETWORK,
    SERVER_ERROR,
    MALFORMED_RESPONSE
}

class BarcodeLookupException(
    val reason: BarcodeLookupFailureReason,
    val barcode: String,
    val httpStatusCode: Int? = null,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Lenient Moshi adapter for Open Food Facts payloads where numeric fields frequently arrive
 * as JSON numbers, numeric strings ("12.5", "12,5"), empty strings (""), or malformed tokens ("N/A").
 * Preserves explicit 0.0 as 0.0 and maps blank/malformed/missing values to null (#30, #107).
 */
internal class LenientNullableDoubleAdapter {
    @FromJson
    fun fromJson(reader: JsonReader): Double? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                null
            }
            JsonReader.Token.NUMBER -> {
                val value = runCatching { reader.nextDouble() }.getOrNull()
                value?.takeIf { it.isFinite() }
            }
            JsonReader.Token.STRING -> {
                val raw = reader.nextString().trim()
                if (raw.isEmpty()) return null
                raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    @ToJson
    fun toJson(writer: JsonWriter, value: Double?) {
        if (value == null || !value.isFinite()) writer.nullValue() else writer.value(value)
    }
}

internal class LenientNullableIntAdapter {
    @FromJson
    fun fromJson(reader: JsonReader): Int? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                null
            }
            JsonReader.Token.NUMBER -> {
                val value = runCatching { reader.nextDouble() }.getOrNull()
                value?.takeIf { it.isFinite() }?.toInt()
            }
            JsonReader.Token.STRING -> {
                val raw = reader.nextString().trim()
                if (raw.isEmpty()) return null
                raw.toIntOrNull() ?: raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    @ToJson
    fun toJson(writer: JsonWriter, value: Int?) {
        if (value == null) writer.nullValue() else writer.value(value)
    }
}

@JsonClass(generateAdapter = true)
data class OpenFoodFactsResponse(
    val status: Int = 0,
    val code: String? = null,
    val product: OpenFoodFactsProduct? = null
)

@JsonClass(generateAdapter = true)
data class OpenFoodFactsSearchResponse(
    val count: Int = 0,
    val products: List<OpenFoodFactsProduct> = emptyList()
)

data class OpenFoodFactsProduct(
    val code: String? = null,
    @Json(name = "product_name") val productName: String? = null,
    @Json(name = "product_name_en") val productNameEn: String? = null,
    val brands: String? = null,
    @Json(name = "serving_quantity") val servingQuantity: Double? = null,
    @Json(name = "serving_quantity_unit") val servingQuantityUnit: String? = null,
    @Json(name = "serving_size") val servingSize: String? = null,
    @Json(name = "nutrition_data_per") val nutritionDataPer: String? = null,
    @Json(name = "nutriscore_grade") val nutriScoreGrade: String? = null,
    @Json(name = "nova_group") val novaGroup: Int? = null,
    @Json(name = "additives_tags") val additivesTags: List<String>? = null,
    @Json(name = "labels_tags") val labelsTags: List<String>? = null,
    @Json(name = "categories_tags") val categoriesTags: List<String>? = null,
    @Json(name = "allergens_tags") val allergensTags: List<String>? = null,
    @Json(name = "traces_tags") val tracesTags: List<String>? = null,
    @Json(name = "ingredients_text") val ingredientsText: String? = null,
    @Json(name = "image_front_url") val imageFrontUrl: String? = null,
    @Json(name = "image_front_small_url") val imageFrontSmallUrl: String? = null,
    @Json(name = "image_url") val imageUrl: String? = null,
    val nutriments: OpenFoodFactsNutriments? = null
)

/**
 * Field-aware Moshi adapter for [OpenFoodFactsProduct] (#107).
 * - Requires the product payload itself to be a JSON object (rejecting malformed top-level values).
 * - Leniently parses optional tag arrays (`labels_tags`, `additives_tags`, `categories_tags`,
 *   `allergens_tags`, `traces_tags`): accepts valid string arrays (preserving explicit `[]`),
 *   skips non-string array items, and treats `null`, blank/scalar strings (`""`), objects,
 *   numbers, or booleans as `null` (unavailable metadata) rather than failing the lookup.
 * - Leniently parses optional string/number metadata fields so valid nutrition data survives.
 */
internal class OpenFoodFactsProductAdapterFactory : JsonAdapter.Factory {
    override fun create(
        type: java.lang.reflect.Type,
        annotations: MutableSet<out Annotation>,
        moshi: Moshi
    ): JsonAdapter<*>? {
        if (type != OpenFoodFactsProduct::class.java || annotations.isNotEmpty()) return null
        val nutrimentsAdapter = moshi.adapter(OpenFoodFactsNutriments::class.java)
        val doubleAdapter = LenientNullableDoubleAdapter()
        val intAdapter = LenientNullableIntAdapter()
        return OpenFoodFactsProductAdapter(nutrimentsAdapter, doubleAdapter, intAdapter).nullSafe()
    }
}

private class OpenFoodFactsProductAdapter(
    private val nutrimentsAdapter: JsonAdapter<OpenFoodFactsNutriments>,
    private val doubleAdapter: LenientNullableDoubleAdapter,
    private val intAdapter: LenientNullableIntAdapter
) : JsonAdapter<OpenFoodFactsProduct>() {

    private val options = JsonReader.Options.of(
        "code",
        "product_name",
        "product_name_en",
        "brands",
        "serving_quantity",
        "serving_quantity_unit",
        "serving_size",
        "nutrition_data_per",
        "nutriscore_grade",
        "nova_group",
        "additives_tags",
        "labels_tags",
        "categories_tags",
        "allergens_tags",
        "traces_tags",
        "ingredients_text",
        "image_front_url",
        "image_front_small_url",
        "image_url",
        "nutriments"
    )

    override fun fromJson(reader: JsonReader): OpenFoodFactsProduct {
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            throw JsonDataException("Expected BEGIN_OBJECT for OpenFoodFactsProduct but was ${reader.peek()} at ${reader.path}")
        }
        var code: String? = null
        var productName: String? = null
        var productNameEn: String? = null
        var brands: String? = null
        var servingQuantity: Double? = null
        var servingQuantityUnit: String? = null
        var servingSize: String? = null
        var nutritionDataPer: String? = null
        var nutriScoreGrade: String? = null
        var novaGroup: Int? = null
        var additivesTags: List<String>? = null
        var labelsTags: List<String>? = null
        var categoriesTags: List<String>? = null
        var allergensTags: List<String>? = null
        var tracesTags: List<String>? = null
        var ingredientsText: String? = null
        var imageFrontUrl: String? = null
        var imageFrontSmallUrl: String? = null
        var imageUrl: String? = null
        var nutriments: OpenFoodFactsNutriments? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.selectName(options)) {
                0 -> code = readOptionalString(reader)
                1 -> productName = readOptionalString(reader)
                2 -> productNameEn = readOptionalString(reader)
                3 -> brands = readOptionalString(reader)
                4 -> servingQuantity = doubleAdapter.fromJson(reader)
                5 -> servingQuantityUnit = readOptionalString(reader)
                6 -> servingSize = readOptionalString(reader)
                7 -> nutritionDataPer = readOptionalString(reader)
                8 -> nutriScoreGrade = readOptionalString(reader)
                9 -> novaGroup = intAdapter.fromJson(reader)
                10 -> additivesTags = readOptionalTagList(reader)
                11 -> labelsTags = readOptionalTagList(reader)
                12 -> categoriesTags = readOptionalTagList(reader)
                13 -> allergensTags = readOptionalTagList(reader)
                14 -> tracesTags = readOptionalTagList(reader)
                15 -> ingredientsText = readOptionalString(reader)
                16 -> imageFrontUrl = readOptionalString(reader)
                17 -> imageFrontSmallUrl = readOptionalString(reader)
                18 -> imageUrl = readOptionalString(reader)
                19 -> nutriments = when (reader.peek()) {
                    JsonReader.Token.BEGIN_OBJECT -> nutrimentsAdapter.fromJson(reader)
                    JsonReader.Token.NULL -> {
                        reader.nextNull<Unit>()
                        null
                    }
                    else -> {
                        reader.skipValue()
                        null
                    }
                }
                else -> {
                    reader.skipName()
                    reader.skipValue()
                }
            }
        }
        reader.endObject()

        return OpenFoodFactsProduct(
            code = code,
            productName = productName,
            productNameEn = productNameEn,
            brands = brands,
            servingQuantity = servingQuantity,
            servingQuantityUnit = servingQuantityUnit,
            servingSize = servingSize,
            nutritionDataPer = nutritionDataPer,
            nutriScoreGrade = nutriScoreGrade,
            novaGroup = novaGroup,
            additivesTags = additivesTags,
            labelsTags = labelsTags,
            categoriesTags = categoriesTags,
            allergensTags = allergensTags,
            tracesTags = tracesTags,
            ingredientsText = ingredientsText,
            imageFrontUrl = imageFrontUrl,
            imageFrontSmallUrl = imageFrontSmallUrl,
            imageUrl = imageUrl,
            nutriments = nutriments
        )
    }

    private fun readOptionalString(reader: JsonReader): String? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                null
            }
            JsonReader.Token.STRING, JsonReader.Token.NUMBER -> {
                runCatching { reader.nextString() }.getOrNull()
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readOptionalTagList(reader: JsonReader): List<String>? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                null
            }
            JsonReader.Token.BEGIN_ARRAY -> {
                val items = mutableListOf<String>()
                var sawAnyElement = false
                reader.beginArray()
                while (reader.hasNext()) {
                    sawAnyElement = true
                    when (reader.peek()) {
                        JsonReader.Token.STRING -> {
                            val token = reader.nextString().trim()
                            if (token.isNotEmpty()) items += token
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endArray()
                when {
                    !sawAnyElement -> emptyList()
                    items.isNotEmpty() -> items
                    else -> null
                }
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    override fun toJson(writer: JsonWriter, value: OpenFoodFactsProduct?) {
        if (value == null) {
            writer.nullValue()
            return
        }
        writer.beginObject()
        writer.name("code").value(value.code)
        writer.name("product_name").value(value.productName)
        writer.name("product_name_en").value(value.productNameEn)
        writer.name("brands").value(value.brands)
        writer.name("serving_quantity")
        doubleAdapter.toJson(writer, value.servingQuantity)
        writer.name("serving_quantity_unit").value(value.servingQuantityUnit)
        writer.name("serving_size").value(value.servingSize)
        writer.name("nutrition_data_per").value(value.nutritionDataPer)
        writer.name("nutriscore_grade").value(value.nutriScoreGrade)
        writer.name("nova_group")
        intAdapter.toJson(writer, value.novaGroup)
        writeOptionalTagList(writer, "additives_tags", value.additivesTags)
        writeOptionalTagList(writer, "labels_tags", value.labelsTags)
        writeOptionalTagList(writer, "categories_tags", value.categoriesTags)
        writeOptionalTagList(writer, "allergens_tags", value.allergensTags)
        writeOptionalTagList(writer, "traces_tags", value.tracesTags)
        writer.name("ingredients_text").value(value.ingredientsText)
        writer.name("image_front_url").value(value.imageFrontUrl)
        writer.name("image_front_small_url").value(value.imageFrontSmallUrl)
        writer.name("image_url").value(value.imageUrl)
        writer.name("nutriments")
        nutrimentsAdapter.toJson(writer, value.nutriments)
        writer.endObject()
    }

    private fun writeOptionalTagList(writer: JsonWriter, name: String, tags: List<String>?) {
        writer.name(name)
        if (tags == null) {
            writer.nullValue()
        } else {
            writer.beginArray()
            tags.forEach { writer.value(it) }
            writer.endArray()
        }
    }
}

@JsonClass(generateAdapter = true)
data class OpenFoodFactsNutriments(
    @Json(name = "energy-kcal_100g") val energyKcal100g: Double? = null,
    @Json(name = "energy-kcal") val energyKcal: Double? = null,
    @Json(name = "energy-kj_100g") val energyKj100g: Double? = null,
    @Json(name = "energy-kj") val energyKj: Double? = null,
    @Json(name = "energy_100g") val energy100g: Double? = null,
    @Json(name = "energy_unit") val energyUnit: String? = null,
    @Json(name = "proteins_100g") val proteins100g: Double? = null,
    @Json(name = "carbohydrates_100g") val carbohydrates100g: Double? = null,
    @Json(name = "fat_100g") val fat100g: Double? = null,
    @Json(name = "saturated-fat_100g") val saturatedFat100g: Double? = null,
    @Json(name = "sugars_100g") val sugars100g: Double? = null,
    @Json(name = "fiber_100g") val fiber100g: Double? = null,
    @Json(name = "sodium_100g") val sodium100g: Double? = null,
    @Json(name = "sodium_unit") val sodiumUnit: String? = null,
    @Json(name = "salt_100g") val salt100g: Double? = null,
    @Json(name = "salt_unit") val saltUnit: String? = null,
    // Micronutrients + unit metadata (Open Food Facts normalizes *_100g to g, except crowd typos caught via *_unit / sanity bounds)
    @Json(name = "vitamin-a_100g") val vitaminA100g: Double? = null,
    @Json(name = "vitamin-a_unit") val vitaminAUnit: String? = null,
    @Json(name = "vitamin-c_100g") val vitaminC100g: Double? = null,
    @Json(name = "vitamin-c_unit") val vitaminCUnit: String? = null,
    @Json(name = "vitamin-d_100g") val vitaminD100g: Double? = null,
    @Json(name = "vitamin-d_unit") val vitaminDUnit: String? = null,
    @Json(name = "vitamin-b12_100g") val vitaminB12100g: Double? = null,
    @Json(name = "vitamin-b12_unit") val vitaminB12Unit: String? = null,
    @Json(name = "calcium_100g") val calcium100g: Double? = null,
    @Json(name = "calcium_unit") val calciumUnit: String? = null,
    @Json(name = "iron_100g") val iron100g: Double? = null,
    @Json(name = "iron_unit") val ironUnit: String? = null,
    @Json(name = "potassium_100g") val potassium100g: Double? = null,
    @Json(name = "potassium_unit") val potassiumUnit: String? = null,
    @Json(name = "magnesium_100g") val magnesium100g: Double? = null,
    @Json(name = "magnesium_unit") val magnesiumUnit: String? = null,
    @Json(name = "zinc_100g") val zinc100g: Double? = null,
    @Json(name = "zinc_unit") val zincUnit: String? = null,
    @Json(name = "added-sugars_100g") val addedSugars100g: Double? = null
)

enum class AdditiveRiskLevel(val label: String, val penalty: Int) {
    RISK_FREE("Risk-Free", 0),
    LIMITED("Limited Risk", 6),
    MODERATE("Moderate Risk", 14),
    HAZARDOUS("High Risk", 28)
}

data class AdditiveInfo(
    val code: String,
    val name: String,
    val risk: AdditiveRiskLevel,
    val note: String
)

data class HealthFactorItem(
    val title: String,
    val detail: String,
    val isPositive: Boolean,
    val severity: Int // 0 = good, 1 = mild, 2 = warning, 3 = high
)

data class ScannedFoodProduct(
    val barcode: String,
    val name: String,
    val brand: String,
    val defaultServingG: Double,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    // Extended nutrient & micronutrient profile (per 100g)
    val fiberPer100g: Double = 0.0,
    val sugarPer100g: Double = 0.0,
    val satFatPer100g: Double = 0.0,
    val sodiumMgPer100g: Double = 0.0,
    val vitaminAMcgPer100g: Double = 0.0,
    val vitaminCMgPer100g: Double = 0.0,
    val vitaminDMcgPer100g: Double = 0.0,
    val vitaminB12McgPer100g: Double = 0.0,
    val calciumMgPer100g: Double = 0.0,
    val ironMgPer100g: Double = 0.0,
    val potassiumMgPer100g: Double = 0.0,
    val magnesiumMgPer100g: Double = 0.0,
    val zincMgPer100g: Double = 0.0,
    // Food quality & additive analysis
    val nutriScoreGrade: String? = null,
    val novaGroup: Int? = null,
    val isOrganic: Boolean = false,
    val healthScore: Int = 50,
    val healthRating: String = "Good",
    val additives: List<AdditiveInfo> = emptyList(),
    val positives: List<HealthFactorItem> = emptyList(),
    val negatives: List<HealthFactorItem> = emptyList(),
    val allergens: List<String> = emptyList(),
    val traces: List<String> = emptyList(),
    val labelsTags: List<String> = emptyList(),
    val primaryCategoryTag: String? = null,
    val ingredientsText: String = "",
    val imageUrl: String? = null,
    // Null indicates missing/unknown in source; 0.0 indicates an explicit measured zero (#30)
    val measuredKcalPer100g: Double? = kcalPer100g,
    val measuredProteinPer100g: Double? = proteinPer100g,
    val measuredCarbsPer100g: Double? = carbsPer100g,
    val measuredFatPer100g: Double? = fatPer100g,
    val measuredFiberPer100g: Double? = fiberPer100g,
    val measuredSugarPer100g: Double? = sugarPer100g,
    val measuredSatFatPer100g: Double? = satFatPer100g,
    val measuredSodiumMgPer100g: Double? = sodiumMgPer100g,
    val hasSufficientRatingData: Boolean = true,
    val dataQualityWarnings: List<String> = emptyList(),
    // Distinguishes omitted/unreadable optional metadata from a confirmed empty tag array (#107)
    val hasAllergenMetadata: Boolean = true,
    val hasLabelsMetadata: Boolean = true,
    val scoreExplanation: String? = null,
    val declaredServing: Double? = defaultServingG,
    val volumeBasis: Boolean = false,
    val personalVersion: Int = 0,
    val labelDate: String = "",
    val measuredAddedSugar: Double? = null,
    val missingMicros: Set<String> = emptySet()
) {
    val hasMissingCoreMacros: Boolean
        get() = measuredKcalPer100g == null ||
            measuredProteinPer100g == null ||
            measuredCarbsPer100g == null ||
            measuredFatPer100g == null

    val missingCoreMacroLabels: List<String>
        get() = buildList {
            if (measuredKcalPer100g == null) add("Calories")
            if (measuredProteinPer100g == null) add("Protein")
            if (measuredCarbsPer100g == null) add("Carbs")
            if (measuredFatPer100g == null) add("Fat")
        }
}

interface OpenFoodFactsApi {

    @GET("api/v2/product/{barcode}.json")
    suspend fun getProductByBarcode(
        @Path("barcode") barcode: String,
        @Query("fields") fields: String = PRODUCT_FIELDS
    ): OpenFoodFactsResponse

    @GET("cgi/search.pl?sort_by=unique_scans_n")
    suspend fun searchProducts(
        @Query("search_terms") query: String,
        @Query("search_simple") searchSimple: Int = 1,
        @Query("action") action: String = "process",
        @Query("json") json: Int = 1,
        @Query("page_size") pageSize: Int = 20,
        @Query("fields") fields: String = PRODUCT_FIELDS
    ): OpenFoodFactsSearchResponse

    @GET("api/v2/search")
    suspend fun findHealthierAlternatives(
        @Query("categories_tags_en") categoryTag: String,
        @Query("nutrition_grades_tags") grades: String = "a,b",
        @Query("sort_by") sortBy: String = "unique_scans_n",
        @Query("page_size") pageSize: Int = 8,
        @Query("fields") fields: String = PRODUCT_FIELDS
    ): OpenFoodFactsSearchResponse

    companion object {
        const val BASE_URL = "https://world.openfoodfacts.org/"

        /**
         * Open Food Facts requires a descriptive User-Agent identifying app name, version,
         * platform, and project contact details.
         */
        const val USER_AGENT = "Rynpace/1.0.0 (Android; https://rynpace.pages.dev)"

        const val PRODUCT_FIELDS =
            "code,product_name,product_name_en,brands,serving_quantity,serving_quantity_unit,serving_size,nutrition_data_per," +
                "nutriscore_grade,nova_group,additives_tags,labels_tags,categories_tags," +
                "allergens_tags,traces_tags,ingredients_text,image_front_url,image_front_small_url,image_url,nutriments"

        fun createMoshi(): Moshi = Moshi.Builder()
            .add(OpenFoodFactsProductAdapterFactory())
            .add(LenientNullableDoubleAdapter())
            .add(LenientNullableIntAdapter())
            .build()

        fun create(
            baseUrl: String = BASE_URL,
            customClient: OkHttpClient? = null
        ): OpenFoodFactsApi {
            IntegrationTransportPolicy.validateHttpEndpoint(
                rawUrl = baseUrl,
                kind = IntegrationTransportPolicy.EndpointKind.OPEN_FOOD_FACTS,
                allowLocalCleartext = false
            ).getOrElse { throw it }

            val normalizedBaseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
            val userAgentInterceptor = Interceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .build()
                chain.proceed(request)
            }

            val baseClient = (customClient?.newBuilder() ?: OkHttpClient.Builder())
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .apply { interceptors().add(0, userAgentInterceptor) }
                .build()
            val client = IntegrationTransportPolicy.hardenReadOnlyPublicClient(
                baseClient = baseClient,
                allowedHostSuffixes = setOf("openfoodfacts.org")
            )

            val moshi = createMoshi()

            return Retrofit.Builder()
                .baseUrl(normalizedBaseUrl)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(OpenFoodFactsApi::class.java)
        }
    }
}
