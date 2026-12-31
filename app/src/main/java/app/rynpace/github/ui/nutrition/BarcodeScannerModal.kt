package app.rynpace.github.ui.nutrition

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.rynpace.github.R
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.ScannedProductHistoryEntity
import app.rynpace.github.data.network.AdditiveRiskLevel
import app.rynpace.github.data.network.BarcodeLookupFailureReason
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.ui.components.FeaturePermissionAction
import app.rynpace.github.ui.components.FoodProductThumbnail
import app.rynpace.github.ui.components.PermissionPromptHelper
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.ProteinEmerald
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.Locale
import java.util.concurrent.Executors

@Composable
fun yukaScoreColor(score: Int): Color {
    val extended = app.rynpace.github.ui.theme.RynpaceTheme.colors
    return when {
        score >= 75 -> extended.proteinInk
        score >= 50 -> if (extended.isDark) Color(0xFF34D399) else Color(0xFF15803D)
        score >= 25 -> extended.carbsInk
        else -> extended.fatInk
    }
}

enum class DietaryWarningSeverity {
    CONFIRMED,
    MAY_CONTAIN,
    UNCERTAIN
}

data class DietaryWarning(
    val flagLabel: String,
    val reason: String,
    val severity: DietaryWarningSeverity = DietaryWarningSeverity.CONFIRMED
)

object DietaryAlertEvaluator {

    private data class AlertRuleSpec(
        val key: String,
        val label: String,
        val keywords: List<String>,
        val freeFromLabels: List<String>
    )

    private val alertRules = listOf(
        AlertRuleSpec(
            key = "GLUTEN",
            label = "Gluten-Free Alert",
            keywords = listOf("gluten", "wheat", "barley", "rye", "spelt", "semolina", "malt", "durum"),
            freeFromLabels = listOf("gluten-free", "no-gluten", "without-gluten", "sans-gluten")
        ),
        AlertRuleSpec(
            key = "DAIRY",
            label = "Dairy-Free Alert",
            keywords = listOf("milk", "dairy", "lactose", "whey", "casein", "cheese", "butter", "cream", "yogurt", "ghee"),
            freeFromLabels = listOf("dairy-free", "non-dairy", "milk-free", "lactose-free", "no-dairy", "without-dairy")
        ),
        AlertRuleSpec(
            key = "NUTS",
            label = "Nut-Free Alert",
            keywords = listOf("peanut", "peanuts", "almond", "almonds", "walnut", "walnuts", "cashew", "cashews", "hazelnut", "hazelnuts", "pecan", "pecans", "pistachio", "pistachios", "macadamia", "tree nuts", "nuts"),
            freeFromLabels = listOf("nut-free", "peanut-free", "tree-nut-free", "no-nuts", "without-nuts")
        ),
        AlertRuleSpec(
            key = "SOY",
            label = "Soy-Free Alert",
            keywords = listOf("soy", "soya", "soybean", "soybeans", "tofu", "edamame", "soy lecithin"),
            freeFromLabels = listOf("soy-free", "soya-free", "no-soy", "without-soy")
        ),
        AlertRuleSpec(
            key = "EGGS",
            label = "Egg-Free Alert",
            keywords = listOf("egg", "eggs", "albumin", "ovalbumin", "mayonnaise"),
            freeFromLabels = listOf("egg-free", "no-egg", "no-eggs", "without-egg", "without-eggs")
        ),
        AlertRuleSpec(
            key = "VEGAN",
            label = "Non-Vegan Alert",
            keywords = listOf("milk", "dairy", "whey", "casein", "egg", "eggs", "honey", "gelatin", "beef", "pork", "chicken", "turkey", "fish", "salmon", "tuna", "shrimp", "butter", "cheese", "anchovy"),
            freeFromLabels = listOf("vegan", "100-vegan", "plant-based")
        )
    )

    private val precautionaryClauseRegex = Regex(
        "\\b(?:may\\s+contain|traces?\\s+of|made\\s+in\\s+a\\s+facility|manufactured\\s+in\\s+a\\s+facility|processed\\s+in\\s+a\\s+facility|shared\\s+equipment|same\\s+line|same\\s+facility|cross[-\\s]?contact)\\b",
        RegexOption.IGNORE_CASE
    )

    private val nonDairyCulinaryCompounds = listOf(
        Regex("\\b(?:sunflower(?:\\s+seed)?|pumpkin(?:\\s+seed)?|peanut|almond|cashew|hazelnut|walnut|pecan|pistachio|macadamia|sesame|soy|soya|cocoa|cacao|shea|mango|kokum|apple|fruit|coconut|plant|vegan|dairy[-\\s]?free)\\s+butter\\b"),
        Regex("\\b(?:oat|almond|soy|soya|coconut|rice|hemp|cashew|pea|flax|hazelnut|macadamia|walnut|pistachio|quinoa|plant|vegan|dairy[-\\s]?free)\\s+milk\\b"),
        Regex("\\b(?:coconut|oat|soy|soya|almond|cashew|plant|vegan|dairy[-\\s]?free)\\s+(?:cream|yogurt|yoghurt|cheese)\\b"),
        Regex("\\bbutternut\\b"),
        Regex("\\bcream\\s+of\\s+tartar\\b")
    )

    private val freeFromVocabularyTerms: List<String> = (
        alertRules.flatMap { it.keywords } + listOf(
            "tree nut", "tree nuts", "nut", "nuts", "soybean", "soybeans",
            "wheat gluten", "milk protein", "milk products", "dairy products",
            "egg white", "egg whites", "animal products", "animal ingredients",
            "added sugar", "refined sugar", "sugar", "sugars", "salt", "sodium",
            "corn", "sesame", "yeast", "shellfish", "crustacean",
            "crustaceans", "molluscs", "mollusks", "mustard", "celery", "lupin",
            "sulfites", "sulphites", "gmo", "gmos", "preservative", "preservatives",
            "additive", "additives", "artificial flavors", "artificial flavours",
            "artificial colors", "artificial colours", "artificial sweeteners",
            "palm oil", "trans fat", "trans fats", "cholesterol", "allergen", "allergens",
            "top 8 allergens", "top 9 allergens", "top 8", "top 9", "meat", "animal"
        )
    )
        .map { it.lowercase(Locale.US) }
        .distinct()
        .sortedByDescending { it.length }

    private val freeFromTermPattern: String = freeFromVocabularyTerms.joinToString("|") { term ->
        term.split(" ").joinToString("[-\\s]+") { Regex.escape(it) }
    }

    private val optionalTermModifier = "(?:(?:any|all|added|refined|artificial|common|major)\\s+)?"
    private val singleFreeFromItem = "(?:$optionalTermModifier(?:$freeFromTermPattern))"
    private val coordinator = "(?:and|&|or|nor|/)"

    // Suffix-coordinated "-free" / "free" claims:
    // 1. Direct conjunction/slash chain anywhere: "gluten and dairy free", "gluten- and dairy-free", "wheat/soy/dairy-free"
    private val suffixDirectCoordRegex = Regex(
        "\\b$singleFreeFromItem-?(?:\\s*$coordinator\\s*$singleFreeFromItem-?)+[-\\s]+free\\b",
        RegexOption.IGNORE_CASE
    )
    // 2. Suspended-hyphen comma list anywhere: "gluten-, dairy-, and soy-free", "gluten-, dairy-, soy-free"
    private val suffixSuspendedHyphenRegex = Regex(
        "\\b$singleFreeFromItem-(?:,\\s*$singleFreeFromItem-)+(?:,?\\s*$coordinator\\s*$singleFreeFromItem)?[-\\s]+free\\b",
        RegexOption.IGNORE_CASE
    )
    // 3. Anchored comma-separated coordinated list:
    //    "Gluten, dairy, and soy free", "(wheat, soy & dairy-free)", "Certified milk, egg, and nut free",
    //    "Organic gluten, dairy & soy free oats" (does NOT swallow a preceding comma-separated ingredient like "oats, honey, gluten and dairy free chocolate chips")
    private val suffixAnchoredCommaCoordRegex = Regex(
        "(^|[(\\[\\{;\\n]\\s*|\\b(?:certified|100%|naturally|completely|totally|strictly|guaranteed|labeled|labelled|is|are|be|also|organic|pure|raw|vegan|plant[-\\s]?based|whole(?:grain)?|artisan)\\s+)$singleFreeFromItem(?:,\\s*$singleFreeFromItem)+,?\\s*$coordinator\\s*$singleFreeFromItem[-\\s]+free\\b",
        RegexOption.IGNORE_CASE
    )
    // 4. Predicative comma-separated coordinated list ending a clause/parenthetical:
    //    "Oats, water, gluten, dairy, and soy free."
    private val suffixPredicativeCommaCoordRegex = Regex(
        "\\b$singleFreeFromItem(?:,\\s*$singleFreeFromItem)+,?\\s*$coordinator\\s*$singleFreeFromItem[-\\s]+free\\b(?=\\s*(?:\$|[)\\]\\}.;!\\n]|,\\s*(?:vegan|organic|non[-\\s]?gmo|kosher|halal|plant[-\\s]?based|certified|100%|made|produced|free|without|no\\b)))",
        RegexOption.IGNORE_CASE
    )
    // 5. Predicative pure comma-only "-free" list at start of claim/parenthetical:
    //    "(dairy, gluten, soy-free)", "Gluten, dairy, soy free."
    private val suffixPredicativeCommaOnlyRegex = Regex(
        "(^|[(\\[\\{;\\n]\\s*|\\b(?:certified|100%|naturally|completely|totally|strictly|guaranteed)\\s+)$singleFreeFromItem(?:,\\s*$singleFreeFromItem)+[-\\s]+free\\b(?=\\s*(?:\$|[)\\]\\}.;!\\n]))",
        RegexOption.IGNORE_CASE
    )
    // 6. Product-title comma-only "-free" list: "Dairy, Gluten, Soy-Free Crackers"
    private val suffixTitleCommaOnlyRegex = Regex(
        "(^|[(\\[\\{:;\\n]\\s*|\\b(?:certified|100%|naturally|completely|totally|strictly|guaranteed)\\s+)$singleFreeFromItem(?:,\\s*$singleFreeFromItem)+[-\\s]+free\\b",
        RegexOption.IGNORE_CASE
    )

    // Prefix-coordinated free-from / negation claims:
    private val strongNegationPrefix =
        "(?:(?:certified|100%|naturally|completely|totally|strictly)\\s+)?(?:free[-\\s]+(?:of|from)|(?:(?:made|produced|crafted|prepared|baked|formulated)\\s+)?without(?:\\s+any)?|(?:does\\s+not|doesn't|do\\s+not|don't)\\s+contain|contains?\\s+no|containing\\s+no|never\\s+contains?)"
    private val weakNegationPrefix =
        "(?:no|zero|0%)(?:\\s+added)?"
    private val anyNegationPrefix = "(?:$strongNegationPrefix|$weakNegationPrefix)"

    // Prefix + coordinated list with conjunction/slash:
    // "free from dairy, gluten, and soy", "without milk or nuts", "no gluten, dairy, or soy"
    private val prefixCoordRegex = Regex(
        "\\b$anyNegationPrefix(?::\\s*|\\s+)$singleFreeFromItem(?:(?:,\\s*|\\s*/\\s*)$singleFreeFromItem)*,?\\s*$coordinator\\s*$singleFreeFromItem\\b",
        RegexOption.IGNORE_CASE
    )
    // Strong prefix + comma-only list at start of clause/parenthetical: "(free of dairy, gluten, soy)"
    private val prefixStrongCommaOnlyRegex = Regex(
        "(^|[(\\[\\{;\\n]\\s*)$strongNegationPrefix(?::\\s*|\\s+)$singleFreeFromItem(?:,\\s*$singleFreeFromItem)+(?=\\s*(?:\$|[)\\]\\}.;!\\n]))",
        RegexOption.IGNORE_CASE
    )
    // Any negation prefix + colon + comma-only list: "Free from: dairy, gluten, soy"
    private val prefixColonCommaOnlyRegex = Regex(
        "\\b$anyNegationPrefix:\\s*$singleFreeFromItem(?:,\\s*$singleFreeFromItem)+(?=\\s*(?:\$|[)\\]\\}.;!\\n]))",
        RegexOption.IGNORE_CASE
    )
    // Coordinated "non-" prefix: "non-dairy and soy", "non-dairy, non-gluten"
    private val nonPrefixCoordRegex = Regex(
        "\\bnon[-\\s]+$singleFreeFromItem(?:(?:,\\s*(?:non[-\\s]+)?$singleFreeFromItem)*,?\\s*$coordinator\\s*(?:non[-\\s]+)?$singleFreeFromItem)\\b",
        RegexOption.IGNORE_CASE
    )

    private fun stripNegatedClaimsOnly(
        text: String,
        keywords: List<String>,
        isProductTitle: Boolean = false
    ): String {
        var sanitized = text.lowercase(Locale.US)
        // Strip coordinated multi-item free-from phrases first so earlier items in the coordination
        // (e.g. "gluten" in "gluten and dairy free" or "soy" in "free from dairy, gluten, and soy")
        // are removed together with the negation head.
        sanitized = suffixSuspendedHyphenRegex.replace(sanitized, " ")
        sanitized = suffixAnchoredCommaCoordRegex.replace(sanitized) { "${it.groupValues[1]} " }
        sanitized = suffixPredicativeCommaCoordRegex.replace(sanitized, " ")
        sanitized = if (isProductTitle) {
            suffixTitleCommaOnlyRegex.replace(sanitized) { "${it.groupValues[1]} " }
        } else {
            suffixPredicativeCommaOnlyRegex.replace(sanitized) { "${it.groupValues[1]} " }
        }
        sanitized = suffixDirectCoordRegex.replace(sanitized, " ")
        sanitized = prefixCoordRegex.replace(sanitized, " ")
        sanitized = prefixStrongCommaOnlyRegex.replace(sanitized) { "${it.groupValues[1]} " }
        sanitized = prefixColonCommaOnlyRegex.replace(sanitized, " ")
        sanitized = nonPrefixCoordRegex.replace(sanitized, " ")

        for (kw in keywords) {
            val escaped = Regex.escape(kw)
            val patterns = listOf(
                Regex("\\b$escaped[-\\s]+free\\b"),
                Regex("\\bnon[-\\s]+$escaped\\b"),
                Regex("\\bfree[-\\s]+(?:of|from)\\s+$escaped\\b"),
                Regex("\\bwithout\\s+(?:any\\s+)?$escaped\\b"),
                Regex("\\b(?:no|zero|0%)\\s+(?:added\\s+)?$escaped\\b"),
                Regex("\\b(?:does\\s+not\\s+contain|doesn't\\s+contain|contains?\\s+no)\\s+$escaped\\b")
            )
            for (pattern in patterns) {
                sanitized = pattern.replace(sanitized, " ")
            }
        }
        return sanitized
    }

    private fun stripNegatedMentions(text: String, keywords: List<String>, ruleKey: String = ""): String {
        var sanitized = text.lowercase(Locale.US)
        if (ruleKey == "DAIRY" || ruleKey == "VEGAN") {
            for (compound in nonDairyCulinaryCompounds) {
                sanitized = compound.replace(sanitized, " ")
            }
        }
        return stripNegatedClaimsOnly(sanitized, keywords, isProductTitle = false)
    }

    private fun hasFreeFromClaim(product: ScannedFoodProduct, rule: AlertRuleSpec): Boolean {
        val normalizedLabels = product.labelsTags.map {
            it.trim().lowercase(Locale.US).substringAfter(":").replace('_', '-')
        }
        if (normalizedLabels.any { label ->
                rule.freeFromLabels.any { claim -> label == claim || label.endsWith(claim) } ||
                    (
                        matchKeywordInText(label.replace('-', ' '), rule.keywords) != null &&
                            matchKeywordInText(
                                stripNegatedClaimsOnly(label.replace('-', ' '), rule.keywords, isProductTitle = true),
                                rule.keywords
                            ) == null
                        )
            }
        ) {
            return true
        }
        val lowName = product.name.lowercase(Locale.US)
        if (rule.freeFromLabels.any { claim ->
                Regex("\\b${Regex.escape(claim.replace("-", "[-\\s]?"))}\\b").containsMatchIn(lowName)
            }
        ) {
            return true
        }
        val matchedBefore = matchKeywordInText(lowName, rule.keywords)
        if (matchedBefore != null) {
            val stripped = stripNegatedClaimsOnly(lowName, rule.keywords, isProductTitle = true)
            if (matchKeywordInText(stripped, rule.keywords) == null) {
                return true
            }
        }
        return false
    }

    private val keywordBoundaryRegexCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()
    private val precautionarySplitRegex = Regex(
        "[.;\\n]+|(?=\\b(?:may\\s+contain|traces?\\s+of|made\\s+in\\s+a\\s+facility|manufactured\\s+in\\s+a\\s+facility|processed\\s+in\\s+a\\s+facility)\\b)",
        RegexOption.IGNORE_CASE
    )

    private fun keywordRegex(kw: String): Regex =
        keywordBoundaryRegexCache.computeIfAbsent(kw) { Regex("\\b${Regex.escape(it)}\\b") }

    private fun matchKeywordInText(text: String, keywords: List<String>): String? {
        val low = text.lowercase(Locale.US)
        return keywords.firstOrNull { kw ->
            keywordRegex(kw).containsMatchIn(low)
        }
    }

    private fun matchKeywordInStructuredTags(tags: List<String>, keywords: List<String>): String? {
        val normalizedTags = tags.map { it.trim().lowercase(Locale.US).substringAfter(":").replace('-', ' ') }
        return keywords.firstOrNull { kw ->
            val kwRegex = keywordRegex(kw)
            normalizedTags.any { tag -> kwRegex.containsMatchIn(tag) || tag.contains(kw) }
        }
    }

    fun evaluate(product: ScannedFoodProduct, activeAlertKeys: Set<String>): List<DietaryWarning> {
        if (activeAlertKeys.isEmpty()) return emptyList()
        val warnings = mutableListOf<DietaryWarning>()
        val hasLabelEvidence = product.allergens.isNotEmpty() ||
            product.traces.isNotEmpty() ||
            product.ingredientsText.isNotBlank()

        for (rule in alertRules) {
            if (rule.key !in activeAlertKeys) continue

            val claimsFreeFrom = hasFreeFromClaim(product, rule)
            val allergenMatch = matchKeywordInStructuredTags(product.allergens, rule.keywords)
            val traceTagMatch = matchKeywordInStructuredTags(product.traces, rule.keywords)

            var ingredientConfirmedMatch: String? = null
            var ingredientTraceMatch: String? = null

            if (product.ingredientsText.isNotBlank()) {
                val clauses = product.ingredientsText
                    .split(precautionarySplitRegex)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }

                for (clause in clauses) {
                    val sanitizedClause = stripNegatedMentions(clause, rule.keywords, rule.key)
                    val matched = matchKeywordInText(sanitizedClause, rule.keywords) ?: continue
                    if (precautionaryClauseRegex.containsMatchIn(clause)) {
                        if (ingredientTraceMatch == null) ingredientTraceMatch = matched
                    } else {
                        if (ingredientConfirmedMatch == null) ingredientConfirmedMatch = matched
                    }
                }
            }

            when {
                allergenMatch != null -> {
                    val suffix = if (claimsFreeFrom) " (conflicts with free-from claim — verify packaging)" else ""
                    warnings.add(
                        DietaryWarning(
                            flagLabel = rule.label,
                            reason = "Declared allergen \"$allergenMatch\"$suffix",
                            severity = DietaryWarningSeverity.CONFIRMED
                        )
                    )
                }
                ingredientConfirmedMatch != null -> {
                    val suffix = if (claimsFreeFrom) " (conflicts with free-from claim — verify packaging)" else ""
                    warnings.add(
                        DietaryWarning(
                            flagLabel = rule.label,
                            reason = "Listed in ingredients: \"$ingredientConfirmedMatch\"$suffix",
                            severity = DietaryWarningSeverity.CONFIRMED
                        )
                    )
                }
                traceTagMatch != null || ingredientTraceMatch != null -> {
                    val traceHit = traceTagMatch ?: ingredientTraceMatch!!
                    val suffix = if (claimsFreeFrom) " (conflicts with free-from claim — verify packaging)" else ""
                    warnings.add(
                        DietaryWarning(
                            flagLabel = rule.label,
                            reason = "May contain traces of \"$traceHit\"$suffix",
                            severity = DietaryWarningSeverity.MAY_CONTAIN
                        )
                    )
                }
                !hasLabelEvidence -> {
                    warnings.add(
                        DietaryWarning(
                            flagLabel = rule.label,
                            reason = "Ingredients and allergen declarations are missing — check packaging",
                            severity = DietaryWarningSeverity.UNCERTAIN
                        )
                    )
                }
            }
        }

        if ("LOW_SODIUM" in activeAlertKeys) {
            val sodium = product.measuredSodiumMgPer100g
            if (sodium == null) {
                warnings.add(
                    DietaryWarning(
                        flagLabel = "Sodium Unknown",
                        reason = "Sodium is missing from label data — check packaging",
                        severity = DietaryWarningSeverity.UNCERTAIN
                    )
                )
            } else if (sodium > 500.0) {
                warnings.add(
                    DietaryWarning(
                        flagLabel = "High Sodium",
                        reason = "${sodium.toInt()} mg sodium per 100 g (> 500 mg limit)",
                        severity = DietaryWarningSeverity.CONFIRMED
                    )
                )
            }
        }
        if ("LOW_SUGAR" in activeAlertKeys) {
            val sugar = product.measuredSugarPer100g
            if (sugar == null) {
                warnings.add(
                    DietaryWarning(
                        flagLabel = "Sugar Unknown",
                        reason = "Sugar is missing from label data — check packaging",
                        severity = DietaryWarningSeverity.UNCERTAIN
                    )
                )
            } else if (sugar > 12.0) {
                warnings.add(
                    DietaryWarning(
                        flagLabel = "High Sugar",
                        reason = String.format(Locale.US, "%.1f g sugar per 100 g (> 12 g limit)", sugar),
                        severity = DietaryWarningSeverity.CONFIRMED
                    )
                )
            }
        }
        return warnings
    }
}

@Composable
fun BarcodeScannerDialog(
    initialMealSlot: MealSlot,
    lookupState: BarcodeLookupState,
    scanHistory: List<ScannedProductHistoryEntity>,
    dietaryAlerts: Set<String> = emptySet(),
    isAnalyzingBarcodeAi: Boolean = false,
    barcodeAiAdvice: String? = null,
    barcodeAiError: String? = null,
    onAskBarcodeAi: (ScannedFoodProduct) -> Unit = {},
    onBarcodeDetected: (String) -> Unit,
    onSelectAlternative: (ScannedFoodProduct) -> Unit,
    returningToSearch: Boolean = false,
    onResetLookup: () -> Unit,
    onLogScannedProduct: (MealSlot, ScannedFoodProduct, Double) -> Unit,
    onOpenManualFoodEntry: ((String) -> Unit)? = null,
    onSlotChange: (MealSlot) -> Unit = {},
    portions: androidx.compose.runtime.saveable.SaveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder(),
    labelActions: @Composable () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var hasCameraPermission by remember(permissionTick) {
        mutableStateOf(PermissionPromptHelper.isGranted(context, Manifest.permission.CAMERA))
    }
    var cameraPermissionAction by remember(permissionTick, hasCameraPermission) {
        mutableStateOf(PermissionPromptHelper.resolveActionForContext(context, Manifest.permission.CAMERA))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                permissionTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        PermissionPromptHelper.recordPromptResult(context, Manifest.permission.CAMERA, granted)
        hasCameraPermission = granted
        cameraPermissionAction = PermissionPromptHelper.resolveActionForContext(context, Manifest.permission.CAMERA)
    }

    var manualBarcode by rememberSaveable { mutableStateOf("") }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var cameraBindError by remember { mutableStateOf<String?>(null) }
    var cameraBindAttempt by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (returningToSearch) "Product details" else "Food Quality & Barcode Scanner",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "0-100 health score, additives, NOVA & macros",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = if (returningToSearch) "Back to results" else "Close scanner")
                    }
                }

                val scannerLiveAnnouncement = when {
                    cameraBindError != null -> "Camera unavailable. Retry camera or enter barcode manually."
                    lookupState is BarcodeLookupState.Loading -> "Looking up barcode ${lookupState.barcode}."
                    lookupState is BarcodeLookupState.Error -> "Barcode lookup failed: ${lookupState.message}"
                    lookupState is BarcodeLookupState.Found -> "Product found: ${lookupState.product.name}."
                    else -> ""
                }
                if (scannerLiveAnnouncement.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(1.dp)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = scannerLiveAnnouncement
                            }
                            .testTag("barcode_scanner_live_status")
                    )
                }

                labelActions()
                if (lookupState !is BarcodeLookupState.Found) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        if (hasCameraPermission) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(20.dp))
                            ) {
                                if (cameraBindError == null) {
                                    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                                    CameraBarcodePreview(
                                        hostLifecycleOwner = lifecycleOwner,
                                        bindAttemptKey = cameraBindAttempt,
                                        torchEnabled = torchEnabled && hasFlashUnit,
                                        enabled = lookupState is BarcodeLookupState.Idle,
                                        onHasFlashChanged = { supported ->
                                            hasFlashUnit = supported
                                            if (!supported) torchEnabled = false
                                        },
                                        onBindError = { errMsg ->
                                            cameraBindError = errMsg
                                            hasFlashUnit = false
                                            torchEnabled = false
                                        },
                                        onBarcodeScanned = { code ->
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            manualBarcode = code
                                            onBarcodeDetected(code)
                                        }
                                    )
                                    ScannerReticleOverlay(
                                        accentColor = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (hasFlashUnit) {
                                        IconButton(
                                            onClick = { torchEnabled = !torchEnabled },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(48.dp).testTag("scanner_torch_toggle_button")
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = Color.Black.copy(alpha = 0.55f)
                                            ) {
                                                Icon(
                                                    imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                                    contentDescription = if (torchEnabled) "Turn flash off" else "Turn flash on",
                                                    tint = Color.White,
                                                    modifier = Modifier.padding(8.dp)
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(10.dp)
                                            .semantics(mergeDescendants = true) {
                                                contentDescription = "Barcode viewfinder active. Point camera at an EAN or UPC barcode, or enter a barcode manually below."
                                            }
                                            .testTag("scanner_viewfinder_status"),
                                        shape = RoundedCornerShape(20.dp),
                                        color = Color.Black.copy(alpha = 0.62f)
                                    ) {
                                        Text(
                                            text = "Point camera at EAN or UPC barcode",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(MaterialTheme.colorScheme.surface)
                                            .padding(16.dp)
                                            .testTag("camera_bind_error_card"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Warning,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Text(
                                            text = "Camera unavailable",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = cameraBindError ?: "Could not start the camera preview. Retry or enter the barcode manually below.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    cameraBindError = null
                                                    cameraBindAttempt++
                                                },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("camera_bind_retry_button"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("Retry Camera")
                                            }
                                            if (onOpenManualFoodEntry != null) {
                                                OutlinedButton(
                                                    onClick = { onOpenManualFoodEntry(manualBarcode) },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("camera_bind_manual_entry_button"),
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Text("Log Manually")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val needsAppSettings = cameraPermissionAction == FeaturePermissionAction.OPEN_APP_SETTINGS
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(20.dp)
                                    .testTag("camera_permission_rationale_card"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = if (needsAppSettings) {
                                        stringResource(R.string.permission_denied_settings_hint)
                                    } else {
                                        stringResource(R.string.camera_permission_rationale)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (needsAppSettings) {
                                        Button(
                                            onClick = { PermissionPromptHelper.openAppSettings(context) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("camera_open_settings_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(stringResource(R.string.permission_open_settings))
                                        }
                                    } else {
                                        Button(
                                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("camera_request_permission_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(stringResource(R.string.grant_camera_permission))
                                        }
                                    }
                                    if (onOpenManualFoodEntry != null) {
                                        OutlinedButton(
                                            onClick = { onOpenManualFoodEntry(manualBarcode) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("camera_manual_fallback_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Log Manually")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Manual Barcode Entry
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Or Enter Barcode Manually",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = manualBarcode,
                                    onValueChange = { manualBarcode = it.filter { ch -> ch.isDigit() } },
                                    placeholder = { Text("e.g. 3017620422003") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("manual_barcode_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Button(
                                    onClick = { onBarcodeDetected(manualBarcode) },
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("lookup_barcode_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = "Lookup barcode")
                                }
                            }
                        }
                    }

                    // Recent Barcode Scan History
                    if (scanHistory.isNotEmpty() && lookupState is BarcodeLookupState.Idle) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Recent Scans", style = MaterialTheme.typography.titleSmall)
                                }
                                scanHistory.take(6).forEach { past ->
                                    val scoreCol = past.healthScore?.let { yukaScoreColor(it) }
                                        ?: MaterialTheme.colorScheme.outline
                                    val kcalText = past.kcalPer100g?.let { "${it.toInt()} kcal/100g" } ?: "Unknown kcal"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onBarcodeDetected(past.barcode) }
                                            .padding(vertical = 8.dp, horizontal = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        FoodProductThumbnail(
                                            imageUrl = past.imageUrl,
                                            contentDescription = past.name,
                                            size = 46.dp,
                                            cornerRadius = 11.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = past.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${past.healthRating} • $kcalText • ${past.additivesCount} additive(s)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(scoreCol.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = past.healthScore?.toString() ?: "?",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = scoreCol
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                when (lookupState) {
                    BarcodeLookupState.Idle -> Unit
                    is BarcodeLookupState.Loading -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                Column {
                                    Text("Analyzing ingredients & nutrition...", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Barcode ${lookupState.barcode}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    is BarcodeLookupState.Error -> {
                        val errorHeading = when (lookupState.reason) {
                            BarcodeLookupFailureReason.NOT_FOUND -> "Product Not Found (${lookupState.barcode})"
                            BarcodeLookupFailureReason.RATE_LIMITED -> "Rate Limited — Try Again Shortly"
                            BarcodeLookupFailureReason.OFFLINE_OR_NETWORK -> "Connection Issue (${lookupState.barcode})"
                            BarcodeLookupFailureReason.SERVER_ERROR -> "Service Temporarily Unavailable"
                            BarcodeLookupFailureReason.MALFORMED_RESPONSE -> "Unreadable Product Data"
                            BarcodeLookupFailureReason.INVALID_BARCODE -> "Invalid Barcode"
                        }
                        val canRetry = lookupState.reason in setOf(
                            BarcodeLookupFailureReason.OFFLINE_OR_NETWORK,
                            BarcodeLookupFailureReason.RATE_LIMITED,
                            BarcodeLookupFailureReason.SERVER_ERROR,
                            BarcodeLookupFailureReason.MALFORMED_RESPONSE
                        )
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier.testTag("barcode_lookup_error_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = errorHeading,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = lookupState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (canRetry) {
                                        Button(
                                            onClick = { onBarcodeDetected(lookupState.barcode) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("barcode_retry_lookup_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                    if (onOpenManualFoodEntry != null && lookupState.reason != BarcodeLookupFailureReason.INVALID_BARCODE) {
                                        if (!canRetry) {
                                            Button(
                                                onClick = { onOpenManualFoodEntry(lookupState.barcode) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("barcode_not_found_manual_entry_button"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("Log Manually")
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { onOpenManualFoodEntry(lookupState.barcode) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("barcode_error_manual_entry_button"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("Log Manually")
                                            }
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onResetLookup,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("barcode_try_another_button"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Scan Another")
                                    }
                                }
                            }
                        }
                    }

                    is BarcodeLookupState.Found -> {
                        portions.SaveableStateProvider(lookupState.product.barcode) {
                            androidx.compose.runtime.key(lookupState.product.personalVersion) {
                                YukaProductInspectionView(
                                    onSlotChange = onSlotChange,
                                    product = lookupState.product,
                                    alternatives = lookupState.alternatives,
                                    loadingAlternatives = lookupState.loadingAlternatives,
                                    dietaryAlerts = dietaryAlerts,
                                    initialMealSlot = initialMealSlot,
                                    isAnalyzingBarcodeAi = isAnalyzingBarcodeAi,
                                    barcodeAiAdvice = barcodeAiAdvice,
                                    barcodeAiError = barcodeAiError,
                                    onAskBarcodeAi = { onAskBarcodeAi(lookupState.product) },
                                    onSelectAlternative = onSelectAlternative,
                                    returningToSearch = returningToSearch,
                                    onScanAnother = onResetLookup,
                                    onConfirmLog = { slot, resolvedProduct, grams ->
                                        onLogScannedProduct(slot, resolvedProduct, grams)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun YukaProductInspectionView(
    product: ScannedFoodProduct,
    alternatives: List<ScannedFoodProduct>,
    loadingAlternatives: Boolean,
    dietaryAlerts: Set<String>,
    initialMealSlot: MealSlot,
    isAnalyzingBarcodeAi: Boolean = false,
    barcodeAiAdvice: String? = null,
    barcodeAiError: String? = null,
    onAskBarcodeAi: () -> Unit = {},
    onSelectAlternative: (ScannedFoodProduct) -> Unit,
    returningToSearch: Boolean,
    onScanAnother: () -> Unit,
    onSlotChange: (MealSlot) -> Unit = {},
    onConfirmLog: (MealSlot, ScannedFoodProduct, Double) -> Unit
) {
    var servingInput by rememberSaveable(product.barcode, product.personalVersion) {
        mutableStateOf(product.defaultServingG.prettyAmount())
    }
    var selectedSlot by rememberSaveable(product.barcode, initialMealSlot) { mutableStateOf(initialMealSlot) }
    var hasSubmittedLog by rememberSaveable(product.barcode, initialMealSlot) { mutableStateOf(false) }
    var manualKcalInput by rememberSaveable(product.barcode, product.personalVersion) { mutableStateOf("") }
    var manualProteinInput by rememberSaveable(product.barcode, product.personalVersion) { mutableStateOf("") }
    var manualCarbsInput by rememberSaveable(product.barcode, product.personalVersion) { mutableStateOf("") }
    var manualFatInput by rememberSaveable(product.barcode, product.personalVersion) { mutableStateOf("") }

    val validWeight = servingInput.replace(",", ".").toDoubleOrNull()?.takeIf { it in 0.01..10000.0 }
    val servingGrams = validWeight ?: 0.0
    val factor = servingGrams / 100.0

    val resolvedKcalPer100g = product.measuredKcalPer100g
        ?: manualKcalInput.replace(",", ".").toDoubleOrNull()?.takeIf { it in 0.0..100000.0 }
    val resolvedProteinPer100g = product.measuredProteinPer100g
        ?: manualProteinInput.replace(",", ".").toDoubleOrNull()?.takeIf { it in 0.0..100000.0 }
    val resolvedCarbsPer100g = product.measuredCarbsPer100g
        ?: manualCarbsInput.replace(",", ".").toDoubleOrNull()?.takeIf { it in 0.0..100000.0 }
    val resolvedFatPer100g = product.measuredFatPer100g
        ?: manualFatInput.replace(",", ".").toDoubleOrNull()?.takeIf { it in 0.0..100000.0 }

    var askConsent by rememberSaveable(product.barcode) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(askConsent) {
        if (askConsent) {
            askConsent = false
            onAskBarcodeAi()
        }
    }
    val scoreColor = if (product.hasSufficientRatingData) {
        yukaScoreColor(product.healthScore)
    } else {
        MaterialTheme.colorScheme.outline
    }
    val dietaryWarnings = remember(product, dietaryAlerts) {
        DietaryAlertEvaluator.evaluate(product, dietaryAlerts)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Data Quality / Sanity Warnings Banner (Atwater mismatch, kJ-as-kcal typo, overflow)
        if (product.dataQualityWarnings.isNotEmpty()) {
            val warnInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.carbsInk
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = warnInk.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, warnInk.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().testTag("data_quality_warning_banner")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Verify label warning",
                            tint = warnInk,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Verify Package Label",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = warnInk
                        )
                    }
                    product.dataQualityWarnings.forEach { warning ->
                        Text(
                            text = "• $warning",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Dietary & Allergen Alert Banner
        if (dietaryWarnings.isNotEmpty()) {
            val extendedColors = app.rynpace.github.ui.theme.RynpaceTheme.colors
            val hasConfirmedOrTrace = dietaryWarnings.any { it.severity != DietaryWarningSeverity.UNCERTAIN }
            val bannerAccent = if (hasConfirmedOrTrace) extendedColors.fatInk else extendedColors.carbsInk
            val bannerHeader = if (hasConfirmedOrTrace) {
                "${dietaryWarnings.size} Dietary / Allergen Alert${if (dietaryWarnings.size > 1) "s" else ""}"
            } else {
                "Unverified Dietary Data — Check Packaging"
            }
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = bannerAccent.copy(alpha = 0.14f)),
                border = BorderStroke(1.5.dp, bannerAccent)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .testTag("dietary_alert_banner"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Dietary alert warning",
                            tint = bannerAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = bannerHeader,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = bannerAccent
                        )
                    }
                    dietaryWarnings.forEach { warn ->
                        val severityTag = when (warn.severity) {
                            DietaryWarningSeverity.CONFIRMED -> ""
                            DietaryWarningSeverity.MAY_CONTAIN -> "[May Contain] "
                            DietaryWarningSeverity.UNCERTAIN -> "[Unverified] "
                        }
                        Text(
                            text = "• $severityTag${warn.flagLabel}: ${warn.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        } else if (dietaryAlerts.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ProteinEmerald.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Safe for dietary profile",
                        tint = ProteinEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "No conflicts found in listed label data for your ${dietaryAlerts.size} dietary rule(s). Always verify packaging.",
                        style = MaterialTheme.typography.labelMedium,
                        color = ProteinEmerald
                    )
                }
            }
        }

        // Food Quality 0-100 Score Hero Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.5.dp, scoreColor.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        FoodProductThumbnail(
                            imageUrl = product.imageUrl,
                            contentDescription = product.name,
                            size = 84.dp,
                            cornerRadius = 18.dp
                        )
                        Surface(
                            shape = CircleShape,
                            color = scoreColor,
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.surface)
                        ) {
                            Text(
                                text = if (product.hasSufficientRatingData) "${product.healthScore}" else "?",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = product.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (product.brand.isNotBlank()) {
                            Text(
                                text = product.brand,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.testTag("product_badges_flow_row"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = scoreColor.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = product.healthRating,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = scoreColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    product.nutriScoreGrade?.let { grade ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "Nutri-Score $grade",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    product.novaGroup?.let { nova ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "NOVA $nova",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (product.isOrganic) {
                        Surface(shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer) {
                            Row(Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.Eco, null, Modifier.size(16.dp))
                                Text("Organic", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Smart BYOK AI Ingredient & Allergen Advisor
                FilledTonalButton(
                    onClick = { askConsent = true },
                    enabled = !isAnalyzingBarcodeAi,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("barcode_ask_ai_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (isAnalyzingBarcodeAi) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Analyzing Ingredients & Macros...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (barcodeAiAdvice == null) "Ask AI About Ingredients & Allergens" else "Refresh AI Nutrition Verdict")
                    }
                }

                barcodeAiError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = FatRose
                    )
                }

                if (!barcodeAiAdvice.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "AI Nutrition & Allergen Verdict",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = barcodeAiAdvice,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("How Rynpace scores food · v1", style = MaterialTheme.typography.titleSmall)
                Text(product.scoreExplanation ?: "Source details are unavailable for this saved product. Refresh the product to recalculate.",
                    style = MaterialTheme.typography.bodySmall)
                Text("This app estimate uses Open Food Facts labels. It cannot assess individual medical needs or certify safety.",
                    style = MaterialTheme.typography.bodySmall)
                val sourceLinks = androidx.compose.ui.platform.LocalUriHandler.current
                TextButton(onClick = { sourceLinks.openUri("https://world.openfoodfacts.org/nutriscore") }) {
                    Text("How Open Food Facts describes Nutri-Score")
                }

                // Negatives & Positives Quality Breakdown
                if (product.negatives.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Negatives", style = MaterialTheme.typography.labelLarge, color = FatRose)
                    product.negatives.forEach { factorItem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (factorItem.severity >= 3) FatRose else CarbsAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(factorItem.title, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                text = factorItem.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (product.positives.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Positives", style = MaterialTheme.typography.labelLarge, color = ProteinEmerald)
                    product.positives.forEach { factorItem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = ProteinEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(factorItem.title, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                text = factorItem.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Additives Risk Breakdown
                if (product.additives.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Additives (${product.additives.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    product.additives.take(6).forEach { add ->
                        val riskCol = when (add.risk) {
                            AdditiveRiskLevel.RISK_FREE -> ProteinEmerald
                            AdditiveRiskLevel.LIMITED -> Color(0xFF22C55E)
                            AdditiveRiskLevel.MODERATE -> CarbsAmber
                            AdditiveRiskLevel.HAZARDOUS -> FatRose
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(riskCol)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${add.code} • ${add.name}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "${add.risk.label}: ${add.note}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (product.allergens.isNotEmpty()) {
                    Text(
                        text = "Allergens: ${product.allergens.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = FatRose
                    )
                }
            }
        }

        // Healthier Alternatives Carousel (when score < 65)
        if (loadingAlternatives || alternatives.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = null,
                            tint = ProteinEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Healthier Alternatives",
                            style = MaterialTheme.typography.titleSmall,
                            color = ProteinEmerald
                        )
                    }
                    if (loadingAlternatives) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Finding top-rated swaps in this category...", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(alternatives) { alt ->
                                val altColor = yukaScoreColor(alt.healthScore)
                                Surface(
                                    modifier = Modifier
                                        .width(180.dp)
                                        .clickable { onSelectAlternative(alt) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FoodProductThumbnail(
                                                imageUrl = alt.imageUrl,
                                                contentDescription = alt.name,
                                                size = 44.dp,
                                                cornerRadius = 10.dp
                                            )
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = altColor.copy(alpha = 0.16f)
                                                ) {
                                                    Text(
                                                        text = "${alt.healthScore}/100",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = altColor,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Text(alt.healthRating, style = MaterialTheme.typography.labelSmall, color = altColor)
                                            }
                                        }
                                        Text(
                                            text = alt.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val altKcalLabel = alt.measuredKcalPer100g?.let { "${it.toInt()} kcal" } ?: "Unknown kcal"
                                        val altProteinLabel = alt.measuredProteinPer100g?.let { "P ${it.toInt()}g" } ?: "P —"
                                        Text(
                                            text = "$altKcalLabel • $altProteinLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Portion & Meal Logging Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Log to Food Diary", style = MaterialTheme.typography.titleMedium)

                if (product.hasMissingCoreMacros) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CarbsAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CarbsAmber.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("incomplete_nutrition_notice")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val missingResolvedLabels = buildList {
                                if (resolvedKcalPer100g == null) add("Calories")
                                if (resolvedProteinPer100g == null) add("Protein")
                                if (resolvedCarbsPer100g == null) add("Carbs")
                                if (resolvedFatPer100g == null) add("Fat")
                            }
                            Text(
                                text = if (missingResolvedLabels.isNotEmpty()) {
                                    "Incomplete nutrition data (${missingResolvedLabels.joinToString(", ")} unknown). Enter missing values per 100g below before logging (use 0 for zero)."
                                } else {
                                    "Missing label fields confirmed. Review the scaled macros below before logging."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (product.measuredKcalPer100g == null) {
                                    OutlinedTextField(
                                        value = manualKcalInput,
                                        onValueChange = { manualKcalInput = it },
                                        label = { Text("kcal / 100g") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                                if (product.measuredProteinPer100g == null) {
                                    OutlinedTextField(
                                        value = manualProteinInput,
                                        onValueChange = { manualProteinInput = it },
                                        label = { Text("Protein g") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                            }
                            if (product.measuredCarbsPer100g == null || product.measuredFatPer100g == null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (product.measuredCarbsPer100g == null) {
                                        OutlinedTextField(
                                            value = manualCarbsInput,
                                            onValueChange = { manualCarbsInput = it },
                                            label = { Text("Carbs g") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                    }
                                    if (product.measuredFatPer100g == null) {
                                        OutlinedTextField(
                                            value = manualFatInput,
                                            onValueChange = { manualFatInput = it },
                                            label = { Text("Fat g") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MacroBadge(
                        label = "Calories",
                        value = resolvedKcalPer100g?.let { "${kotlin.math.round(it * factor).toInt()} kcal" } ?: "Unknown",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.widthIn(min = 106.dp)
                    )
                    MacroBadge(
                        label = "Protein",
                        value = resolvedProteinPer100g?.let { String.format(Locale.US, "%.1fg", it * factor) } ?: "—",
                        accent = ProteinEmerald,
                        modifier = Modifier.widthIn(min = 106.dp)
                    )
                    MacroBadge(
                        label = "Carbs",
                        value = resolvedCarbsPer100g?.let { String.format(Locale.US, "%.1fg", it * factor) } ?: "—",
                        accent = CarbsAmber,
                        modifier = Modifier.widthIn(min = 106.dp)
                    )
                    MacroBadge(
                        label = "Fat",
                        value = resolvedFatPer100g?.let { String.format(Locale.US, "%.1fg", it * factor) } ?: "—",
                        accent = FatRose,
                        modifier = Modifier.widthIn(min = 106.dp)
                    )
                }

                val fiberLabel = product.measuredFiberPer100g?.let { String.format(Locale.US, "%.1fg", it * factor) } ?: "—"
                val sugarLabel = product.measuredSugarPer100g?.let { String.format(Locale.US, "%.1fg", it * factor) } ?: "—"
                val satFatLabel = product.measuredSatFatPer100g?.let { String.format(Locale.US, "%.1fg", it * factor) } ?: "—"
                val sodiumLabel = product.measuredSodiumMgPer100g?.let { String.format(Locale.US, "%.0fmg", it * factor) } ?: "—"
                Text(
                    text = "Fiber $fiberLabel • Sugar $sugarLabel • Sat. Fat $satFatLabel • Sodium $sodiumLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val measuredMicroParts = buildList {
                    if ("vitaminA" !in product.missingMicros && product.vitaminAMcgPer100g > 0.0) add("Vit A ${String.format(Locale.US, "%.0fµg", product.vitaminAMcgPer100g * factor)}")
                    if ("vitaminC" !in product.missingMicros && product.vitaminCMgPer100g > 0.0) add("Vit C ${String.format(Locale.US, "%.1fmg", product.vitaminCMgPer100g * factor)}")
                    if ("vitaminD" !in product.missingMicros && product.vitaminDMcgPer100g > 0.0) add("Vit D ${String.format(Locale.US, "%.1fµg", product.vitaminDMcgPer100g * factor)}")
                    if ("vitaminB12" !in product.missingMicros && product.vitaminB12McgPer100g > 0.0) add("B12 ${String.format(Locale.US, "%.1fµg", product.vitaminB12McgPer100g * factor)}")
                    if ("calcium" !in product.missingMicros && product.calciumMgPer100g > 0.0) add("Ca ${String.format(Locale.US, "%.0fmg", product.calciumMgPer100g * factor)}")
                    if ("iron" !in product.missingMicros && product.ironMgPer100g > 0.0) add("Fe ${String.format(Locale.US, "%.1fmg", product.ironMgPer100g * factor)}")
                    if ("potassium" !in product.missingMicros && product.potassiumMgPer100g > 0.0) add("K ${String.format(Locale.US, "%.0fmg", product.potassiumMgPer100g * factor)}")
                    if ("magnesium" !in product.missingMicros && product.magnesiumMgPer100g > 0.0) add("Mg ${String.format(Locale.US, "%.0fmg", product.magnesiumMgPer100g * factor)}")
                    if ("zinc" !in product.missingMicros && product.zincMgPer100g > 0.0) add("Zn ${String.format(Locale.US, "%.1fmg", product.zincMgPer100g * factor)}")
                }
                if (measuredMicroParts.isNotEmpty()) {
                    Text(
                        text = "Micros: ${measuredMicroParts.joinToString(" • ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = app.rynpace.github.ui.theme.RynpaceTheme.colors.hydrationInk
                    )
                }

                val unitSym = if (product.volumeBasis) "ml" else "g"
                OutlinedTextField(
                    value = servingInput,
                    onValueChange = { servingInput = it },
                    label = { Text(if (product.volumeBasis) "Serving Volume (ml)" else "Serving Weight (g)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("scanned_portion"),
                    shape = RoundedCornerShape(12.dp)
                )

                val declaredSrv = product.declaredServing?.takeIf { it in 5.0..2000.0 }
                val portionPresets: List<Pair<String, String>> = remember(declaredSrv, unitSym) {
                    buildList {
                        if (declaredSrv != null && declaredSrv != 100.0) {
                            add("½ srv" to (declaredSrv * 0.5).prettyAmount())
                            add("1 srv (${declaredSrv.prettyAmount()}$unitSym)" to declaredSrv.prettyAmount())
                            add("2 srv" to (declaredSrv * 2.0).prettyAmount())
                        }
                        if (product.volumeBasis) {
                            add("100 ml" to "100")
                            add("240 ml" to "240")
                            add("355 ml" to "355")
                        } else {
                            add("50 g" to "50")
                            add("100 g" to "100")
                            add("150 g" to "150")
                            add("200 g" to "200")
                        }
                    }.distinctBy { it.second }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(portionPresets) { (chipLabel, chipVal) ->
                        FilterChip(
                            selected = servingInput == chipVal,
                            onClick = { servingInput = chipVal },
                            label = { Text(chipLabel) }
                        )
                    }
                }

                Text(
                    text = "Meal slot: ${selectedSlot.label} (tap to change)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("scanner_selected_meal_slot_label")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MealSlot.entries) { slot ->
                        FilterChip(
                            selected = selectedSlot == slot,
                            onClick = { selectedSlot = slot; onSlotChange(slot) },
                            label = { Text(slot.label) },
                            modifier = Modifier.testTag("scanner_meal_slot_chip_${slot.key.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onScanAnother,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (returningToSearch) "Back to results" else "Scan Another")
                    }
                    val allCoreMacrosResolved = resolvedKcalPer100g != null &&
                        resolvedProteinPer100g != null &&
                        resolvedCarbsPer100g != null &&
                        resolvedFatPer100g != null
                    Button(
                        onClick = {
                            if (hasSubmittedLog) return@Button
                            val kcalConfirmed = resolvedKcalPer100g ?: return@Button
                            val proteinConfirmed = resolvedProteinPer100g ?: return@Button
                            val carbsConfirmed = resolvedCarbsPer100g ?: return@Button
                            val fatConfirmed = resolvedFatPer100g ?: return@Button
                            hasSubmittedLog = true
                            val resolvedProduct = product.copy(
                                kcalPer100g = kcalConfirmed,
                                proteinPer100g = proteinConfirmed,
                                carbsPer100g = carbsConfirmed,
                                fatPer100g = fatConfirmed,
                                measuredKcalPer100g = kcalConfirmed,
                                measuredProteinPer100g = proteinConfirmed,
                                measuredCarbsPer100g = carbsConfirmed,
                                measuredFatPer100g = fatConfirmed
                            )
                            onConfirmLog(selectedSlot, resolvedProduct, servingGrams)
                        },
                        enabled = validWeight != null && allCoreMacrosResolved && !hasSubmittedLog,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("confirm_scanned_food_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (allCoreMacrosResolved) "Log to ${selectedSlot.label}" else "Enter Macros")
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroBadge(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.1f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Session-scoped controller for CameraX barcode analysis (#106):
 * - Stops accepting new frames immediately on teardown
 * - Guarantees every ImageProxy is closed at most once (even across sync exceptions or races)
 * - Defers scanner close until all in-flight frames finish so ML Kit never processes on a closed client
 * - Scopes unbinding strictly to this session's use cases so rapid reopen never clobbers a new binding
 * - Gates torch requests on camera flash-unit capability
 */
internal class BarcodeScannerSessionController(
    private val onCloseScanner: () -> Unit,
    private val onShutdownExecutor: () -> Unit
) {
    private val acceptingFrames = AtomicBoolean(true)
    private val disposed = AtomicBoolean(false)
    private val scannerClosed = AtomicBoolean(false)
    private val inFlightFrames = AtomicInteger(0)

    @Volatile
    var hasFlashUnit: Boolean = false
        private set

    fun updateFlashCapability(supported: Boolean) {
        hasFlashUnit = supported
    }

    fun canEnableTorch(requested: Boolean): Boolean = requested && hasFlashUnit && !disposed.get()

    fun isDisposed(): Boolean = disposed.get()

    /**
     * Wraps a single camera frame so `closeProxy` is ALWAYS invoked exactly once, and
     * scanner teardown waits until the last in-flight frame releases.
     */
    fun dispatchFrame(
        enabled: Boolean,
        closeProxy: () -> Unit,
        processFrame: (onComplete: () -> Unit) -> Unit
    ) {
        val proxyClosed = AtomicBoolean(false)
        val closeOnce = {
            if (proxyClosed.compareAndSet(false, true)) {
                runCatching { closeProxy() }
            }
        }
        if (!enabled || !acceptingFrames.get() || disposed.get()) {
            closeOnce()
            return
        }
        inFlightFrames.incrementAndGet()
        if (!acceptingFrames.get() || disposed.get()) {
            closeOnce()
            finishInFlightFrame()
            return
        }
        var handoffSucceeded = false
        try {
            processFrame {
                closeOnce()
                finishInFlightFrame()
            }
            handoffSucceeded = true
        } catch (err: Throwable) {
            Log.w("BarcodeScanner", "Frame analysis failed: ${err.localizedMessage}")
        } finally {
            if (!handoffSucceeded) {
                closeOnce()
                finishInFlightFrame()
            }
        }
    }

    private fun finishInFlightFrame() {
        val remaining = inFlightFrames.decrementAndGet()
        if (remaining <= 0 && disposed.get()) {
            closeScannerOnce()
        }
    }

    fun dispose(unbindScopedUseCases: () -> Unit) {
        acceptingFrames.set(false)
        if (!disposed.compareAndSet(false, true)) return
        runCatching { unbindScopedUseCases() }
        if (inFlightFrames.get() <= 0) {
            closeScannerOnce()
        }
        runCatching { onShutdownExecutor() }
    }

    private fun closeScannerOnce() {
        if (scannerClosed.compareAndSet(false, true)) {
            runCatching { onCloseScanner() }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraBarcodePreview(
    hostLifecycleOwner: androidx.lifecycle.LifecycleOwner,
    bindAttemptKey: Int,
    torchEnabled: Boolean,
    enabled: Boolean,
    onHasFlashChanged: (Boolean) -> Unit,
    onBindError: (String?) -> Unit,
    onBarcodeScanned: (String) -> Unit
) {
    val context = LocalContext.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            // COMPATIBLE (TextureView) avoids SurfaceView Z-order / detach crashes inside Compose Dialogs & scroll containers.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var lastDetectedCode by remember { mutableStateOf<String?>(null) }
    var lastDetectedAtMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var pendingCode by remember { mutableStateOf<String?>(null) }
    var pendingHits by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    val currentEnabled by rememberUpdatedState(enabled)
    val currentTorchEnabled by rememberUpdatedState(torchEnabled)
    val currentOnBarcodeScanned by rememberUpdatedState(onBarcodeScanned)
    val currentOnHasFlashChanged by rememberUpdatedState(onHasFlashChanged)
    val currentOnBindError by rememberUpdatedState(onBindError)

    DisposableEffect(boundCamera, previewView) {
        val cam = boundCamera
        if (cam != null) {
            previewView.setOnTouchListener { v, event ->
                if (event.action == android.view.MotionEvent.ACTION_UP) {
                    runCatching {
                        val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                        val action = androidx.camera.core.FocusMeteringAction.Builder(point)
                            .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
                            .build()
                        cam.cameraControl.startFocusAndMetering(action)
                    }
                    v.performClick()
                }
                true
            }
        }
        onDispose { previewView.setOnTouchListener(null) }
    }

    DisposableEffect(torchEnabled, boundCamera) {
        val cam = boundCamera
        if (cam != null && cam.cameraInfo.hasFlashUnit()) {
            runCatching { cam.cameraControl.enableTorch(torchEnabled) }
        }
        onDispose {}
    }

    DisposableEffect(hostLifecycleOwner, bindAttemptKey) {
        val cameraExecutor = Executors.newSingleThreadExecutor()
        val barcodeScannerResult = runCatching {
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(
                        Barcode.FORMAT_EAN_13,
                        Barcode.FORMAT_EAN_8,
                        Barcode.FORMAT_UPC_A,
                        Barcode.FORMAT_UPC_E,
                        Barcode.FORMAT_CODE_128
                    )
                    .build()
            )
        }
        val barcodeScanner = barcodeScannerResult.getOrNull()
        if (barcodeScanner == null) {
            val err = barcodeScannerResult.exceptionOrNull()
            Log.w("BarcodeScanner", "ML Kit scanner init failed: ${err?.localizedMessage}")
            cameraExecutor.shutdown()
            currentOnHasFlashChanged(false)
            currentOnBindError(
                err?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Barcode scanner could not initialize on this device. Enter the barcode manually below."
            )
            return@DisposableEffect onDispose {}
        }

        val controller = BarcodeScannerSessionController(
            onCloseScanner = { barcodeScanner.close() },
            onShutdownExecutor = { cameraExecutor.shutdown() }
        )

        val cameraProviderFutureResult = runCatching {
            ProcessCameraProvider.getInstance(context.applicationContext)
        }
        val cameraProviderFuture = cameraProviderFutureResult.getOrNull()
        if (cameraProviderFuture == null) {
            val err = cameraProviderFutureResult.exceptionOrNull()
            Log.w("BarcodeScanner", "ProcessCameraProvider init failed: ${err?.localizedMessage}")
            controller.dispose {}
            currentOnHasFlashChanged(false)
            currentOnBindError(
                err?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Unable to initialize camera service. Try again or enter the barcode manually."
            )
            return@DisposableEffect onDispose {}
        }

        val mainExecutor = ContextCompat.getMainExecutor(context)
        var boundProvider: ProcessCameraProvider? = null
        var boundUseCases: List<UseCase> = emptyList()
        var activeAnalysis: ImageAnalysis? = null

        cameraProviderFuture.addListener(
            {
                runCatching {
                    val cameraProvider = cameraProviderFuture.get()
                    if (controller.isDisposed()) {
                        return@runCatching
                    }
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val resolutionSelector = androidx.camera.core.resolutionselector.ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            androidx.camera.core.resolutionselector.ResolutionStrategy(
                                android.util.Size(1280, 720),
                                androidx.camera.core.resolutionselector.ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    activeAnalysis = analysis

                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        val mediaImage = runCatching { imageProxy.image }.getOrNull()
                        if (mediaImage == null) {
                            runCatching { imageProxy.close() }
                            return@setAnalyzer
                        }
                        controller.dispatchFrame(
                            enabled = currentEnabled,
                            closeProxy = { imageProxy.close() },
                            processFrame = { onComplete ->
                                val inputImage = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees
                                )
                                barcodeScanner.process(inputImage)
                                    .addOnSuccessListener { barcodes ->
                                        val code = barcodes.firstOrNull()?.rawValue?.trim()
                                        val now = System.currentTimeMillis()
                                        if (!controller.isDisposed() && !code.isNullOrBlank()) {
                                            if (code == pendingCode) {
                                                pendingHits += 1
                                            } else {
                                                pendingCode = code
                                                pendingHits = 1
                                            }
                                            if (pendingHits >= 2 &&
                                                (code != lastDetectedCode || now - lastDetectedAtMs > 3000L)
                                            ) {
                                                lastDetectedCode = code
                                                lastDetectedAtMs = now
                                                pendingHits = 0
                                                currentOnBarcodeScanned(code)
                                            }
                                        }
                                    }
                                    .addOnFailureListener { err ->
                                        Log.w("BarcodeScanner", "Barcode decode failed: ${err.localizedMessage}")
                                    }
                                    .addOnCompleteListener {
                                        onComplete()
                                    }
                            }
                        )
                    }

                    val useCases = listOf<UseCase>(preview, analysis)
                    if (boundUseCases.isNotEmpty()) {
                        runCatching { cameraProvider.unbind(*boundUseCases.toTypedArray()) }
                    }
                    val camera = cameraProvider.bindToLifecycle(
                        hostLifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                    if (controller.isDisposed()) {
                        runCatching { cameraProvider.unbind(*useCases.toTypedArray()) }
                        return@runCatching
                    }
                    boundProvider = cameraProvider
                    boundUseCases = useCases
                    boundCamera = camera
                    val flashSupported = camera.cameraInfo.hasFlashUnit()
                    controller.updateFlashCapability(flashSupported)
                    currentOnHasFlashChanged(flashSupported)
                    currentOnBindError(null)
                    if (controller.canEnableTorch(currentTorchEnabled)) {
                        runCatching { camera.cameraControl.enableTorch(true) }
                    }
                }.onFailure { err ->
                    Log.w("BarcodeScanner", "CameraX bind failed: ${err.localizedMessage}")
                    if (!controller.isDisposed()) {
                        boundCamera = null
                        controller.updateFlashCapability(false)
                        currentOnHasFlashChanged(false)
                        currentOnBindError(
                            err.localizedMessage?.takeIf { it.isNotBlank() }
                                ?: "Unable to initialize camera preview. Try again or enter the barcode manually."
                        )
                    }
                }
            },
            mainExecutor
        )

        onDispose {
            boundCamera = null
            runCatching { activeAnalysis?.clearAnalyzer() }
            controller.dispose {
                val provider = boundProvider
                val useCases = boundUseCases
                if (provider != null && useCases.isNotEmpty()) {
                    provider.unbind(*useCases.toTypedArray())
                }
            }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun ScannerReticleOverlay(
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val boxW = size.width * 0.72f
        val boxH = size.height * 0.54f
        val left = (size.width - boxW) / 2f
        val top = (size.height - boxH) / 2f
        val right = left + boxW
        val bottom = top + boxH
        val corner = 24.dp.toPx()
        val stroke = 3.5.dp.toPx()

        drawLine(accentColor, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(left, top), Offset(left, top + corner), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(right - corner, top), Offset(right, top), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(left, bottom - corner), Offset(left, bottom), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(right, bottom - corner), Offset(right, bottom), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(right - corner, bottom), Offset(right, bottom), stroke, StrokeCap.Round)

        drawLine(
            color = accentColor.copy(alpha = 0.65f),
            start = Offset(left + 12.dp.toPx(), size.height / 2f),
            end = Offset(right - 12.dp.toPx(), size.height / 2f),
            strokeWidth = 2.dp.toPx()
        )
    }
}
