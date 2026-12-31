@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.rynpace.github.ui.nutrition

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.R
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import java.time.LocalDate

import org.json.JSONObject

private val measures = listOf("Energy · kcal", "Protein · g", "Carbs · g", "Fat · g", "Sugar · g",
    "Fiber · g", "Saturated · g", "Sodium · mg", "Added sugar · g")
private val LabelBasis.unit get() = if (this == LabelBasis.GRAMS) "g" else "ml"

private fun PackageLabel.portionLabel() = serving?.let { "${it.prettyAmount()} ${basis.unit}" } ?: "Unknown serving"

/** Deliberately narrow parser. Require matching units and explicit review of every extracted value. */
internal fun captureNumbers(text: String): Map<Int, String> {
    val names = listOf("energy|calories", "protein", "carbs|(?:total )?carbohydrates?", "fat|total fat",
        "sugars?|total sugars?", "(?:dietary )?fib(?:er|re)", "saturated fat|saturates", "sodium", "added sugars?")
    return buildMap {
        names.forEachIndexed { index, name ->
            val unit = when (index) { 0 -> "kcal"; 7 -> "mg"; else -> "g" }
            val pattern = Regex("""(?i)^(?:$name)\s*:?\s*(\d+(?:[.,]\d+)?)\s*$unit$""")
            val match = text.lineSequence().mapNotNull { pattern.matchEntire(it.trim()) }.singleOrNull()
            if (match != null) put(index, match.groupValues[1].replace(',', '.'))
        }
    }
}

@Composable
internal fun LabelReview(lookup: BarcodeLookupState, records: List<FuelRecordEntity>, vm: NutritionViewModel,
    onChanged: () -> Unit) {
    val first by vm.comparing.collectAsStateWithLifecycle()
    val product = (lookup as? BarcodeLookupState.Found)?.product
    val code = product?.barcode ?: (lookup as? BarcodeLookupState.Error)?.barcode
    val prior = first
    if (prior != null) {
        TextButton(onClick = { vm.comparing.value = null }) { Text("Comparing with ${prior.name} · Cancel") }
    }
    if (code == null || !code.matches(Regex("[0-9]{6,32}"))) return
    val current = product?.let(PackageLabel::from) ?: PackageLabel(code, "", null, LabelBasis.GRAMS,
        null, null, null, null, null, null, null, null, "", "", "Package")
    var editing by rememberSaveable(code) { mutableStateOf(false) }
    var reverting by rememberSaveable(code) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val source = if (current.version > 0) "Personal v${current.version} · ${current.date} · ${current.source}" else current.source
            Text("$source · $code", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            if (product != null) {
                Text("${current.name} · per 100 ${current.basis.unit} · ${current.portionLabel()}")
                Text("Check the package for ingredients and allergens. Missing fields are unknown.",
                    style = MaterialTheme.typography.bodySmall)
                if (product.volumeBasis) {
                    Text(
                        "Liquid label (per 100 ml). Log portions directly in ml below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { editing = true }, modifier = Modifier.testTag("correct_label")) {
                    Text(if (product == null) "Add / Scan label" else "Edit / Scan label")
                }
                if (product != null && prior == null) {
                    Button(onClick = { vm.comparing.value = current; onChanged(); vm.clearBarcodeState() }) {
                        Text("Compare")
                    }
                }
                if (current.version > 0) TextButton(onClick = { reverting = true }) { Text("Revert") }
            }
            if (prior != null && product != null && code != prior.code) {
                val key = FuelStore.preferenceKey(code, prior.code)
                Comparison(prior, current, records.find { it.recordKey == key }) { choice, reason ->
                    vm.changeFuel { prefer(prior.code, code, choice, reason) }
                }
            }
        }
    }
    if (editing) PersonalLabelEditor(current, { editing = false }) { edited ->
        vm.changeFuel {
            val saved = correct(edited)
            editing = false
            if (vm.barcodeState.value.productCode() == code) {
                onChanged()
                vm.inspectProductDirectly(saved.product())
            }
        }
    }
    if (reverting) FuelDialog("Revert this label?", "Revert", true, { reverting = false }, {
        reverting = false
        vm.changeFuel {
            revert(code, current.version)
            if (vm.barcodeState.value.productCode() == code) {
                onChanged()
                vm.lookupBarcode(code)
            }
        }
    }) { Text("Removes your local correction and requests the public record. Your previous diary entries stay unchanged.") }
}

@Composable
private fun NumericTable(a: PackageLabel, b: PackageLabel?) {
    var byServing by rememberSaveable(a.code, b?.code) { mutableStateOf(false) }
    if (b != null && a.basis != b.basis) {
        Text("Different units · weight and volume cannot be compared without density.")
        return
    }
    FuelChoices(listOf(false, true), byServing, { if (it) "Per serving" else "Per 100 ${a.basis.unit}" }) { byServing = it }
    val left = a.values(byServing)
    val right = b?.values(byServing)
    fun format(value: Double?): String = value?.let {
        val rounded = java.math.BigDecimal.valueOf(it).setScale(2, java.math.RoundingMode.HALF_UP)
        if (it > 0 && rounded.signum() == 0) "<0.01" else rounded.stripTrailingZeros().toPlainString()
    } ?: "Unknown"
    Row(Modifier.fillMaxWidth()) {
        Text("Measure", Modifier.weight(1.5f))
        Text("A", Modifier.weight(1f))
        if (b != null) Text("B", Modifier.weight(1f))
    }
    measures.forEachIndexed { i, title ->
        Row(Modifier.fillMaxWidth()) {
            Text(title, Modifier.weight(1.5f), style = MaterialTheme.typography.bodySmall)
            Text(format(left[i]), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (right != null) Text(format(right[i]), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Comparison(a: PackageLabel, b: PackageLabel, saved: FuelRecordEntity?, choose: (String, String) -> Unit) {
    var reason by rememberSaveable(a.code, b.code) { mutableStateOf("") }
    HorizontalDivider()
    listOf(a, b).forEachIndexed { i, item ->
        Text("${if (i == 0) "A" else "B"} · ${item.name} · ${item.portionLabel()}", style = MaterialTheme.typography.titleMedium)
        Text("${item.code} · ${item.source} · 100 ${item.basis.unit}", style = MaterialTheme.typography.bodySmall)
        Text("Ingredients · ${item.ingredients.ifBlank { "Unknown" }}", style = MaterialTheme.typography.bodySmall)
        Text("Allergens · ${item.allergens.ifBlank { "Unknown" }}", style = MaterialTheme.typography.bodySmall)
    }
    NumericTable(a, b)
    if (saved != null) {
        val obj = JSONObject(saved.payload)
        Text("Preferred · ${if (obj.getString("choice") == a.code) a.name else b.name} · ${obj.getString("reason")}")
    }
    FuelField("My reason for choosing", reason) { reason = it }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(a, b).forEachIndexed { i, item ->
            OutlinedButton(onClick = { choose(item.code, reason) }, enabled = reason.isNotBlank()) {
                Text(if (i == 0) "Prefer A" else "Prefer B")
            }
        }
    }
}

@Composable
private fun PersonalLabelEditor(label: PackageLabel, dismiss: () -> Unit, save: (PackageLabel) -> Unit) {
    var name by rememberSaveable { mutableStateOf(label.name) }
    var source by rememberSaveable { mutableStateOf(if (label.version == 0) "Package" else label.source) }
    var serving by rememberSaveable { mutableStateOf(label.serving?.prettyAmount().orEmpty()) }
    var basis by rememberSaveable { mutableStateOf(label.basis) }
    var ingredients by rememberSaveable { mutableStateOf(label.ingredients) }
    var allergens by rememberSaveable { mutableStateOf(label.allergens) }
    var capture by rememberSaveable { mutableStateOf("") }
    var ocrStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var inputs by rememberSaveable { mutableStateOf(label.numbers.map { it?.prettyAmount().orEmpty() }.toTypedArray()) }
    var extraMicros by remember { mutableStateOf(label.preservedMicros) }
    var missingMicros by remember { mutableStateOf(label.preservedMissingMicros) }

    fun applyParsedLabel(parsed: app.rynpace.github.data.nutrition.ParsedNutritionLabel) {
        if (parsed.isVolumeBasis) basis = LabelBasis.MILLILITRES else basis = LabelBasis.GRAMS
        parsed.servingAmount?.let { serving = it.prettyAmount() }
        val fields = parsed.toEditorFieldMap()
        if (fields.isNotEmpty()) {
            inputs = inputs.copyOf().also { arr -> fields.forEach { (idx, value) -> arr[idx] = value } }
        }
        val nextMicros = extraMicros.toMutableMap()
        val nextMissing = missingMicros.toMutableSet()
        parsed.vitaminDMcgPer100?.let { nextMicros["vitaminD"] = it; nextMissing.remove("vitaminD") }
        parsed.calciumMgPer100?.let { nextMicros["calcium"] = it; nextMissing.remove("calcium") }
        parsed.ironMgPer100?.let { nextMicros["iron"] = it; nextMissing.remove("iron") }
        parsed.potassiumMgPer100?.let { nextMicros["potassium"] = it; nextMissing.remove("potassium") }
        extraMicros = nextMicros
        missingMicros = nextMissing
        ocrStatus = if (fields.isNotEmpty()) {
            val scaleNote = if (parsed.isPerServingSource && parsed.servingAmount != null) {
                " (normalized from ${parsed.servingAmount.prettyAmount()}${if (parsed.isVolumeBasis) "ml" else "g"} serving to per-100)"
            } else {
                ""
            }
            "Extracted ${fields.size} fields$scaleNote — review before saving."
        } else {
            "No nutrition rows recognized. Retake a clear flat photo of the Nutrition Facts box."
        }
    }

    val ocrPhotoLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap == null) return@rememberLauncherForActivityResult
        ocrStatus = "Reading nutrition facts on-device..."
        val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
            com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
        )
        val image = com.google.mlkit.vision.common.InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val raw = visionText.text
                capture = raw
                applyParsedLabel(app.rynpace.github.data.nutrition.NutritionLabelOcrParser.parse(raw))
                recognizer.close()
            }
            .addOnFailureListener { err ->
                ocrStatus = "OCR failed: ${err.localizedMessage ?: "try again"}"
                recognizer.close()
            }
    }

    val numbers = inputs.map { it.replace(',', '.').toDoubleOrNull()?.takeIf { n -> n in 0.0..100000.0 } }
    val size = serving.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.01..10000.0 }
    val valid = name.isNotBlank() && source.isNotBlank() && (serving.isBlank() || size != null) &&
        inputs.indices.all { inputs[it].isBlank() || numbers[it] != null }
    FuelDialog("My label · ${label.code}", "Save locally", valid, dismiss, {
        save(label.copy(name = name.trim(), source = source.trim(), serving = size, basis = basis,
            ingredients = ingredients, allergens = allergens, kcal = numbers[0], protein = numbers[1],
            carbs = numbers[2], fat = numbers[3], sugar = numbers[4], fiber = numbers[5], saturated = numbers[6],
            sodium = numbers[7], addedSugar = numbers[8],
            preservedMicros = extraMicros, preservedMissingMicros = missingMicros))
    }) {
        FuelField("Product name", name) { name = it }
        FuelField("Source", source) { source = it }
        FilledTonalButton(
            onClick = { ocrPhotoLauncher.launch(null) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("scan_nutrition_label_ocr_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Scan Nutrition Label (On-Device OCR)")
        }
        ocrStatus?.let { msg ->
            Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        FuelChoices(LabelBasis.entries, basis, { "Per 100 ${it.unit}" }) {
            if (basis != it) {
                basis = it
                serving = ""
                inputs = Array(measures.size) { "" }
                capture = ""
            }
        }
        FuelField("Serving · ${basis.unit}", serving, true) { serving = it }
        Text("Enter values per 100 ${basis.unit}. Leave missing values blank. Check extracted text before saving.")
        FuelField("Paste label lines, e.g. Protein 5 g", capture) { capture = it }
        if (capture.isNotBlank()) {
            val strictMatches = remember(capture) { captureNumbers(capture) }
            val fullParsed = remember(capture) { app.rynpace.github.data.nutrition.NutritionLabelOcrParser.parse(capture) }
            val count = maxOf(strictMatches.size, fullParsed.populatedFieldCount)
            TextButton(onClick = {
                if (fullParsed.populatedFieldCount > strictMatches.size) {
                    applyParsedLabel(fullParsed)
                } else {
                    inputs = inputs.copyOf().also { fields -> strictMatches.forEach { fields[it.key] = it.value } }
                }
            }, enabled = count > 0) { Text("Fill $count matching fields") }
        }
        measures.forEachIndexed { i, title ->
            FuelField(title, inputs[i], true) { text -> inputs = inputs.copyOf().also { it[i] = text } }
        }
        FuelField("Ingredients", ingredients) { ingredients = it }
        FuelField("Allergens and traces", allergens) { allergens = it }
    }
}

private fun BarcodeLookupState.productCode(): String? = when (this) {
    is BarcodeLookupState.Found -> product.barcode
    is BarcodeLookupState.Error -> barcode
    else -> null
}
