package app.rynpace.github.shared.platform

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

data class PlatformCapabilities(
    val supportsHealthSync: Boolean,
    val supportsBarcodeCamera: Boolean,
    val supportsBiometricVault: Boolean,
    val supportsInteractive3D: Boolean,
    val platformLabel: String,
)

data class HealthSyncSummary(
    val authorized: Boolean,
    val stepsToday: Int,
    val activeCaloriesKcal: Int,
    val sleepHours: Double,
    val restingHeartRateBpm: Int,
    val latestWeightKg: Double,
    val sourceLabel: String,
    val statusMessage: String,
)

data class BarcodeScanOutcome(
    val found: Boolean,
    val barcode: String,
    val productName: String,
    val brand: String,
    val caloriesKcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val servingLabel: String,
    val sourceLabel: String,
    val errorMessage: String,
)

data class VaultAuthOutcome(
    val authenticated: Boolean,
    val biometryLabel: String,
    val message: String,
)

data class HttpPostOutcome(
    val statusCode: Int,
    val responseBody: String,
    val errorMessage: String,
)

/**
 * Cross-platform native bridge implemented by Apple SDKs on iOS (HealthKit, AVFoundation,
 * LocalAuthentication, Keychain, URLSession) and Android/JVM adapters.
 */
interface RynpacePlatformBridge {
    val capabilities: PlatformCapabilities

    fun requestHealthSync(onResult: (HealthSyncSummary) -> Unit)

    fun launchBarcodeScanner(onResult: (BarcodeScanOutcome) -> Unit)

    fun lookupBarcode(barcode: String, onResult: (BarcodeScanOutcome) -> Unit)

    fun authenticateVault(reason: String, onResult: (VaultAuthOutcome) -> Unit)

    fun saveVaultSecret(key: String, value: String): Boolean

    fun readVaultSecret(key: String): String

    fun deleteVaultSecret(key: String)

    fun performHttpPost(
        url: String,
        headers: Map<String, String>,
        body: String,
        onResult: (HttpPostOutcome) -> Unit,
    )

    fun performHttpGet(
        url: String,
        headers: Map<String, String>,
        onResult: (HttpPostOutcome) -> Unit,
    )

    fun scheduleRestTimerAlert(seconds: Int, exerciseName: String)

    fun cancelRestTimerAlert()
}

/**
 * Pure-Kotlin barcode normalizer, offline staple food catalog, and Open Food Facts v2 JSON parser
 * shared by Android, iOS, and JVM unit tests.
 */
object BarcodeLookupCatalog {
    private val json = Json { ignoreUnknownKeys = true }

    private val offlineStaples: Map<String, BarcodeScanOutcome> = listOf(
        BarcodeScanOutcome(
            found = true,
            barcode = "0038000138416",
            productName = "Rolled Oats",
            brand = "Staple Pantry",
            caloriesKcal = 150,
            proteinG = 5.0,
            carbsG = 27.0,
            fatG = 3.0,
            fiberG = 4.0,
            servingLabel = "40 g dry",
            sourceLabel = "Offline Catalog",
            errorMessage = "",
        ),
        BarcodeScanOutcome(
            found = true,
            barcode = "0894700010045",
            productName = "Plain Nonfat Greek Yogurt",
            brand = "Chobani",
            caloriesKcal = 90,
            proteinG = 16.0,
            carbsG = 6.0,
            fatG = 0.0,
            fiberG = 0.0,
            servingLabel = "170 g",
            sourceLabel = "Offline Catalog",
            errorMessage = "",
        ),
        BarcodeScanOutcome(
            found = true,
            barcode = "0748927028669",
            productName = "Gold Standard 100% Whey",
            brand = "Optimum Nutrition",
            caloriesKcal = 120,
            proteinG = 24.0,
            carbsG = 3.0,
            fatG = 1.5,
            fiberG = 0.0,
            servingLabel = "1 scoop (31 g)",
            sourceLabel = "Offline Catalog",
            errorMessage = "",
        ),
        BarcodeScanOutcome(
            found = true,
            barcode = "0041570054161",
            productName = "Unsweetened Almondmilk",
            brand = "Almond Breeze",
            caloriesKcal = 30,
            proteinG = 1.0,
            carbsG = 1.0,
            fatG = 2.5,
            fiberG = 0.5,
            servingLabel = "240 ml",
            sourceLabel = "Offline Catalog",
            errorMessage = "",
        ),
        BarcodeScanOutcome(
            found = true,
            barcode = "0051500255162",
            productName = "Creamy Peanut Butter",
            brand = "Jif",
            caloriesKcal = 190,
            proteinG = 7.0,
            carbsG = 8.0,
            fatG = 16.0,
            fiberG = 2.0,
            servingLabel = "33 g (2 tbsp)",
            sourceLabel = "Offline Catalog",
            errorMessage = "",
        ),
        BarcodeScanOutcome(
            found = true,
            barcode = "0888849000018",
            productName = "Quest Protein Bar Chocolate Chip",
            brand = "Quest",
            caloriesKcal = 190,
            proteinG = 21.0,
            carbsG = 21.0,
            fatG = 9.0,
            fiberG = 12.0,
            servingLabel = "60 g bar",
            sourceLabel = "Offline Catalog",
            errorMessage = "",
        ),
    ).associateBy { it.barcode }

    fun sanitizeBarcode(raw: String): String =
        app.rynpace.github.data.nutrition.BarcodeNormalizer.sanitize(raw)

    fun lookupOffline(rawBarcode: String): BarcodeScanOutcome? {
        val candidates = app.rynpace.github.data.nutrition.BarcodeNormalizer.candidateLookupCodes(rawBarcode)
        for (candidate in candidates) {
            offlineStaples[candidate]?.let { return it }
        }
        return null
    }

    fun sampleBarcodes(): List<BarcodeScanOutcome> = offlineStaples.values.toList()

    fun parseOpenFoodFactsJson(rawBarcode: String, rawJson: String): BarcodeScanOutcome {
        val clean = sanitizeBarcode(rawBarcode)
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val status = root["status"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            val product = root["product"]?.jsonObject
            if (status != 1 || product == null) {
                notFound(clean, "Product not found in Open Food Facts.")
            } else {
                val name = product.stringField("product_name_en")
                    .ifBlank { product.stringField("product_name") }
                    .ifBlank { product.stringField("generic_name") }
                    .ifBlank { "Packaged Food ($clean)" }
                val brand = product.stringField("brands").substringBefore(",").trim()
                val nutriments = product["nutriments"]?.jsonObject
                val servingQty = product.stringField("serving_size").ifBlank { "100 g" }

                // Enforce a single consistent basis: only use _serving if energy AND at least 2 core macros are present on _serving.
                val servingKcal = nutriments?.resolveKcal("_serving")
                val servingProtein = nutriments?.numberField("proteins_serving")
                val servingCarbs = nutriments?.numberField("carbohydrates_serving")
                val servingFat = nutriments?.numberField("fat_serving")
                val servingMacroCount = listOf(servingProtein, servingCarbs, servingFat).count { it != null }
                val useServing = servingKcal != null && servingMacroCount >= 2

                val kcal: Double
                val protein: Double
                val carbs: Double
                val fat: Double
                val fiber: Double
                if (useServing) {
                    kcal = servingKcal
                    protein = servingProtein ?: 0.0
                    carbs = servingCarbs ?: 0.0
                    fat = servingFat ?: 0.0
                    fiber = nutriments.numberField("fiber_serving") ?: 0.0
                } else {
                    kcal = nutriments?.resolveKcal("_100g") ?: 0.0
                    protein = nutriments?.numberField("proteins_100g") ?: 0.0
                    carbs = nutriments?.numberField("carbohydrates_100g") ?: 0.0
                    fat = nutriments?.numberField("fat_100g") ?: 0.0
                    fiber = nutriments?.numberField("fiber_100g") ?: 0.0
                }

                BarcodeScanOutcome(
                    found = true,
                    barcode = clean,
                    productName = name,
                    brand = brand,
                    caloriesKcal = kcal.roundToInt().coerceAtLeast(0),
                    proteinG = (protein * 10.0).roundToInt() / 10.0,
                    carbsG = (carbs * 10.0).roundToInt() / 10.0,
                    fatG = (fat * 10.0).roundToInt() / 10.0,
                    fiberG = (fiber * 10.0).roundToInt() / 10.0,
                    servingLabel = if (useServing) servingQty else "100 g",
                    sourceLabel = "Open Food Facts",
                    errorMessage = "",
                )
            }
        } catch (_: Throwable) {
            notFound(clean, "Could not parse Open Food Facts nutrition response.")
        }
    }

    private fun JsonObject.resolveKcal(suffix: String): Double? {
        val directKcal = numberField("energy-kcal$suffix")?.takeIf { it.isFinite() && it >= 0.0 }
        if (directKcal != null) return directKcal
        val directKj = numberField("energy-kj$suffix")?.takeIf { it.isFinite() && it >= 0.0 }
        if (directKj != null) return directKj / 4.184
        // In Open Food Facts API v2, energy_100g and energy_serving are ALWAYS stored in kJ.
        val genericEnergyKj = numberField("energy$suffix")?.takeIf { it.isFinite() && it >= 0.0 }
        if (genericEnergyKj != null) return genericEnergyKj / 4.184
        return null
    }

    fun notFound(barcode: String, reason: String): BarcodeScanOutcome = BarcodeScanOutcome(
        found = false,
        barcode = barcode,
        productName = "",
        brand = "",
        caloriesKcal = 0,
        proteinG = 0.0,
        carbsG = 0.0,
        fatG = 0.0,
        fiberG = 0.0,
        servingLabel = "",
        sourceLabel = "Lookup",
        errorMessage = reason,
    )

    private fun JsonObject.stringField(key: String): String =
        this[key]?.jsonPrimitive?.content?.trim().orEmpty()

    private fun JsonObject.numberField(key: String): Double? {
        val prim = this[key]?.jsonPrimitive ?: return null
        prim.doubleOrNull?.let { return it }
        val raw = prim.content.trim().replace(',', '.')
        return raw.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}

/**
 * Pure offline fallback bridge for JVM previews, unit tests, and non-hardware environments.
 */
class DefaultOfflinePlatformBridge(
    platformLabel: String = "Offline KMP Runtime",
) : RynpacePlatformBridge {
    private val memorySecrets = mutableMapOf<String, String>()

    override val capabilities = PlatformCapabilities(
        supportsHealthSync = false,
        supportsBarcodeCamera = false,
        supportsBiometricVault = true,
        supportsInteractive3D = true,
        platformLabel = platformLabel,
    )

    override fun requestHealthSync(onResult: (HealthSyncSummary) -> Unit) {
        onResult(
            HealthSyncSummary(
                authorized = false,
                stepsToday = 0,
                activeCaloriesKcal = 0,
                sleepHours = 0.0,
                restingHeartRateBpm = 0,
                latestWeightKg = 0.0,
                sourceLabel = "Local device",
                statusMessage = "Health bridge unavailable in offline runtime. Log steps and vitals locally.",
            ),
        )
    }

    override fun launchBarcodeScanner(onResult: (BarcodeScanOutcome) -> Unit) {
        onResult(
            BarcodeLookupCatalog.notFound(
                barcode = "",
                reason = "Camera barcode scanning requires a physical phone camera. Enter a barcode manually below.",
            ),
        )
    }

    override fun lookupBarcode(barcode: String, onResult: (BarcodeScanOutcome) -> Unit) {
        val clean = BarcodeLookupCatalog.sanitizeBarcode(barcode)
        val offline = BarcodeLookupCatalog.lookupOffline(clean)
        onResult(
            offline ?: BarcodeLookupCatalog.notFound(
                barcode = clean,
                reason = "Barcode $clean not in offline staple catalog.",
            ),
        )
    }

    override fun authenticateVault(reason: String, onResult: (VaultAuthOutcome) -> Unit) {
        onResult(
            VaultAuthOutcome(
                authenticated = true,
                biometryLabel = "Local Passcode",
                message = "Unlocked locally.",
            ),
        )
    }

    override fun saveVaultSecret(key: String, value: String): Boolean {
        if (key.isBlank()) return false
        memorySecrets[key] = value
        return true
    }

    override fun readVaultSecret(key: String): String = memorySecrets[key].orEmpty()

    override fun deleteVaultSecret(key: String) {
        memorySecrets.remove(key)
    }

    override fun performHttpPost(
        url: String,
        headers: Map<String, String>,
        body: String,
        onResult: (HttpPostOutcome) -> Unit,
    ) {
        onResult(
            HttpPostOutcome(
                statusCode = 0,
                responseBody = "",
                errorMessage = "Network bridge unavailable in offline runtime.",
            ),
        )
    }

    override fun performHttpGet(
        url: String,
        headers: Map<String, String>,
        onResult: (HttpPostOutcome) -> Unit,
    ) {
        onResult(
            HttpPostOutcome(
                statusCode = 0,
                responseBody = "",
                errorMessage = "Network bridge unavailable in offline runtime.",
            ),
        )
    }

    override fun scheduleRestTimerAlert(seconds: Int, exerciseName: String) {
        // No-op in headless/offline runtime.
    }

    override fun cancelRestTimerAlert() {
        // No-op in headless/offline runtime.
    }
}
