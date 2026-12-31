package app.rynpace.github.ui.ai

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import kotlin.math.roundToInt

/**
 * Contextual Bottom Sheet combining:
 * - Natural-Language Meal Quick Logger
 * - Vision Photo Meal Macro Estimator (zero-permission Android Photo Picker)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiMealLoggerSheet(
    viewModel: AiCoachViewModel,
    onDismiss: () -> Unit,
    onOpenModelsSetup: () -> Unit,
    onLogged: (String) -> Unit,
    initialDate: String = app.rynpace.github.data.CoreMetricDomain.todayDateKey(),
    initialSlot: MealSlot = MealSlot.LUNCH
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val vault by viewModel.vaultState.collectAsStateWithLifecycle()

    val context = androidx.compose.ui.platform.LocalContext.current
    var mealPrompt by rememberDictationDraft()
    val logDate = rememberSaveable { initialDate }
    var selectedSlot by rememberSaveable { mutableStateOf(initialSlot) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var voiceStatusError by remember { mutableStateOf<String?>(null) }

    val launchMealVoice = rememberVoiceDictationLauncher(
        prompt = "Speak your meal (e.g., 2 eggs, oatmeal, and banana)",
        onTextRecognized = { spoken ->
            voiceStatusError = null
            // Populate draft so user can review/edit voice transcription before sending to AI.
            mealPrompt = if (mealPrompt.isBlank()) spoken else "$mealPrompt, $spoken"
        },
        onUnavailable = { err -> voiceStatusError = err }
    )

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedPhotoUri = uri
            viewModel.estimateFoodFromPhoto(uri, mealPrompt, selectedSlot)
        }
    }

    val cameraCapture = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val captured = pendingCameraUri
        pendingCameraUri = null
        if (success && captured != null) {
            pickedPhotoUri = captured
            viewModel.estimateFoodFromPhoto(captured, mealPrompt, selectedSlot)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(
                        text = "AI Meal & Photo Macro Logger · $logDate",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = vault.activeProfile?.let { "Using ${it.name} (${it.modelId})" } ?: "No AI model configured yet",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (vault.activeProfile == null) {
                Button(
                    onClick = onOpenModelsSetup,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Configure Your AI Key / Ollama First")
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MealSlot.entries) { slot ->
                        FilterChip(
                            selected = selectedSlot == slot,
                            onClick = { selectedSlot = slot },
                            label = { Text(slot.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = mealPrompt,
                    onValueChange = { voiceStatusError = null; mealPrompt = it },
                    label = { Text("Describe meal or tap Mic to speak") },
                    placeholder = { Text("e.g. 2 scrambled eggs, 2 sourdough toast, iced latte") },
                    trailingIcon = {
                        IconButton(
                            onClick = launchMealVoice,
                            modifier = Modifier.testTag("ai_meal_voice_dictation_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Dictate meal with voice",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("ai_meal_prompt_input"),
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp)
                )
                voiceStatusError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = FatRose)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            pickedPhotoUri = null
                            viewModel.parseFoodFromText(mealPrompt, selectedSlot)
                        },
                        enabled = mealPrompt.isNotBlank() && !uiState.isParsingFood,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ai_parse_meal_text_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Parse Text")
                    }
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                val dir = java.io.File(context.cacheDir, "ai_meals").apply { mkdirs() }
                                val file = java.io.File(dir, "meal_${System.currentTimeMillis()}.jpg")
                                androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                            }.onSuccess { uri ->
                                pendingCameraUri = uri
                                cameraCapture.launch(uri)
                            }.onFailure { err ->
                                voiceStatusError = "Camera unavailable: ${err.localizedMessage ?: "use Gallery instead"}"
                            }
                        },
                        enabled = !uiState.isParsingFood,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ai_take_meal_photo_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Camera")
                    }
                }
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = !uiState.isParsingFood,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_pick_meal_photo_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Pick Meal Photo from Gallery")
                }

                if (uiState.isParsingFood) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = if (pickedPhotoUri != null) "Estimating macros from photo..." else "Parsing nutrition macros...",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                uiState.foodParseError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = FatRose)
                }

                if (uiState.parsedFoodItems.isNotEmpty()) {
                    Text(
                        text = "REVIEW & APPROVE (${uiState.parsedFoodItems.size} items)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = ProteinEmerald
                    )
                    uiState.parsedFoodItems.forEachIndexed { idx, item ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                    Text(
                                        text = "${item.calories.roundToInt()} kcal • P ${item.proteinG.roundToInt()}g • C ${item.carbsG.roundToInt()}g • F ${item.fatG.roundToInt()}g (${item.servingGrams.roundToInt()}g)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.removeParsedFoodItem(idx) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove Item", tint = FatRose)
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.commitParsedFoodItems(uiState.parsedFoodItems, onLogged, logDate, selectedSlot) },
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("ai_commit_meal_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Approve & Log All to Fuel")
                    }
                }
            }
        }
    }
}

/**
 * Natural-Language Workout Quick Logger Sheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiWorkoutLoggerSheet(
    viewModel: AiCoachViewModel,
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onOpenModelsSetup: () -> Unit,
    onLogged: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val vault by viewModel.vaultState.collectAsStateWithLifecycle()
    var workoutText by rememberDictationDraft()
    var voiceStatusError by remember { mutableStateOf<String?>(null) }

    val launchWorkoutVoice = rememberVoiceDictationLauncher(
        prompt = "Speak your sets (e.g., Bench press 80kg 3 by 8)",
        onTextRecognized = { spoken ->
            voiceStatusError = null
            // Let user verify spoken weights/reps before submitting to AI.
            workoutText = if (workoutText.isBlank()) spoken else "$workoutText, $spoken"
        },
        onUnavailable = { err -> voiceStatusError = err }
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = "AI Natural-Language Workout Log",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }

            if (vault.activeProfile == null) {
                Button(onClick = onOpenModelsSetup, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Configure Your AI Key / Ollama First")
                }
            } else {
                OutlinedTextField(
                    value = workoutText,
                    onValueChange = { voiceStatusError = null; workoutText = it },
                    label = { Text("Describe sets or tap Mic to dictate") },
                    placeholder = { Text("e.g. Bench press 80kg 3x8, incline DB press 30kg 3x10, lateral raises 12kg 3x15") },
                    trailingIcon = {
                        IconButton(
                            onClick = launchWorkoutVoice,
                            modifier = Modifier.testTag("ai_workout_voice_dictation_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Dictate workout sets with voice",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("ai_workout_prompt_input"),
                    shape = RoundedCornerShape(14.dp)
                )
                voiceStatusError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = FatRose)
                }

                Button(
                    onClick = { viewModel.parseWorkoutFromText(workoutText, prefs) },
                    enabled = workoutText.isNotBlank() && !uiState.isParsingWorkout,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_parse_workout_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isParsingWorkout) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Parsing Sets...")
                    } else {
                        Text("Parse Workout Sets")
                    }
                }

                uiState.workoutParseError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FatRose) }

                uiState.parsedWorkout?.let { parsed ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${parsed.title} • ${parsed.durationMinutes} min",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            parsed.sets.forEachIndexed { i, s ->
                                Text(
                                    text = "${i + 1}. ${s.exerciseName} (${s.muscleGroup}) — ${UnitFormatters.formatWeight(s.weightKg, prefs.weightUnit)} × ${s.reps}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = TelemetryMonoFontFamily)
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.commitParsedWorkout(parsed, onLogged) },
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("ai_commit_workout_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Approve & Save Workout")
                    }
                }
            }
        }
    }
}

/**
 * AI Weekly Split Architect Sheet — generates a complete 7-day split & imports into Rynpace Routines + Schedule
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSplitArchitectSheet(
    viewModel: AiCoachViewModel,
    onDismiss: () -> Unit,
    onOpenModelsSetup: () -> Unit,
    onApplied: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val vault by viewModel.vaultState.collectAsStateWithLifecycle()

    val goals = listOf("Hypertrophy", "Strength", "Fat Loss", "Athletic")
    val equipments = listOf("Full Gym", "Dumbbells Only", "Home Barbell", "Bodyweight")

    var goal by remember { mutableStateOf(goals[0]) }
    var daysPerWeek by remember { mutableIntStateOf(4) }
    var equipment by remember { mutableStateOf(equipments[0]) }
    var minutes by remember { mutableIntStateOf(45) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Schedule, contentDescription = null, tint = CarbsAmber)
                Text(
                    text = "AI Split Architect",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }

            if (vault.activeProfile == null) {
                Button(onClick = onOpenModelsSetup, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Configure Your AI Key / Ollama First")
                }
            } else {
                Text("Training Goal", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(goals) { g ->
                        FilterChip(selected = goal == g, onClick = { goal = g }, label = { Text(g) })
                    }
                }

                Text("Days per Week: $daysPerWeek", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(3, 4, 5, 6)) { d ->
                        FilterChip(selected = daysPerWeek == d, onClick = { daysPerWeek = d }, label = { Text("$d days") })
                    }
                }

                Text("Equipment", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(equipments) { eq ->
                        FilterChip(selected = equipment == eq, onClick = { equipment = eq }, label = { Text(eq) })
                    }
                }

                Text("Session Duration: $minutes min", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(30, 45, 60, 75)) { dur ->
                        FilterChip(selected = minutes == dur, onClick = { minutes = dur }, label = { Text("$dur min") })
                    }
                }

                Button(
                    onClick = { viewModel.generateWeeklySplit(goal, daysPerWeek, equipment, minutes) },
                    enabled = !uiState.isGeneratingSplit,
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("ai_generate_split_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isGeneratingSplit) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Designing Split...")
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Generate Weekly Split")
                    }
                }

                uiState.splitError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FatRose) }

                uiState.generatedSplit?.let { split ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(split.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            if (split.rationale.isNotBlank()) {
                                Text(split.rationale, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            split.days.forEach { d ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "${d.dayOfWeek}: ${if (d.isRestDay) "Rest & Recovery" else d.routineName}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = if (d.isRestDay) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                                        )
                                        if (!d.isRestDay && d.exercises.isNotEmpty()) {
                                            Text(
                                                text = d.exercises.joinToString(" • ") { "${it.name} (${it.targetSets}×)" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.applyGeneratedSplit(split, onApplied) },
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("ai_apply_split_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Approve & Apply to Weekly Schedule")
                    }
                }
            }
        }
    }
}

/**
 * One-Tap AI Tomorrow Meal Plan Builder Sheet — crafts tomorrow's full-day macro-matched menu
 * using the user's BYOK AI model and optionally adds ingredients straight to the grocery list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiTomorrowMealPlanSheet(
    viewModel: AiCoachViewModel,
    prefs: UserPreferences,
    hasConfiguredTargets: Boolean = true,
    onDismiss: () -> Unit,
    onOpenModelsSetup: () -> Unit,
    onApplied: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val vault by viewModel.vaultState.collectAsStateWithLifecycle()

    val styleOptions = listOf("High Protein", "Quick 15-Min Prep", "Budget Friendly", "Low Carb", "Vegetarian")
    var selectedStyle by remember { mutableStateOf(styleOptions[0]) }
    var customNote by remember { mutableStateOf("") }
    var includeGroceries by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Restaurant, contentDescription = null, tint = ProteinEmerald)
                Column {
                    Text(
                        text = "AI Meal Plan for Tomorrow",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = vault.activeProfile?.let {
                            if (hasConfiguredTargets) {
                                "Matched to your targets • ${it.name}"
                            } else {
                                "General balanced menu (targets not set yet) • ${it.name}"
                            }
                        } ?: "Bring your own AI model to generate plans",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (vault.activeProfile == null) {
                Button(
                    onClick = onOpenModelsSetup,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Configure Your AI Key / Ollama First")
                }
            } else {
                Text("Meal Style", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(styleOptions) { style ->
                        FilterChip(
                            selected = selectedStyle == style,
                            onClick = { selectedStyle = style },
                            label = { Text(style) }
                        )
                    }
                }

                OutlinedTextField(
                    value = customNote,
                    onValueChange = { customNote = it },
                    label = { Text("Optional preferences or ingredients to use") },
                    placeholder = { Text("e.g. Use chicken breast & oats, no fish") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ai_meal_plan_note_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                Button(
                    onClick = { viewModel.generateTomorrowMealPlan(prefs, selectedStyle, customNote) },
                    enabled = !uiState.isGeneratingMealPlan,
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("ai_generate_meal_plan_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isGeneratingMealPlan) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Crafting Tomorrow's Menu...")
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Build Tomorrow's Meal Plan")
                    }
                }

                uiState.mealPlanError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = FatRose)
                }

                uiState.generatedMealPlan?.let { plan ->
                    val totalKcal = plan.meals.sumOf { it.calories }.roundToInt()
                    val totalP = plan.meals.sumOf { it.proteinG }.roundToInt()
                    val totalC = plan.meals.sumOf { it.carbsG }.roundToInt()
                    val totalF = plan.meals.sumOf { it.fatG }.roundToInt()

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ),
                        border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = plan.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            if (plan.summary.isNotBlank()) {
                                Text(
                                    text = plan.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ProteinEmerald.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "Total: $totalKcal kcal • P ${totalP}g • C ${totalC}g • F ${totalF}g",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = TelemetryMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ProteinEmerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            plan.meals.forEach { meal ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "${MealSlot.fromKey(meal.mealSlot).label.uppercase()} • ${meal.name}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${meal.calories.roundToInt()} kcal • P ${meal.proteinG.roundToInt()}g • C ${meal.carbsG.roundToInt()}g • F ${meal.fatG.roundToInt()}g (${meal.servingGrams.roundToInt()}g)",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (plan.groceryIngredients.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Checkbox(
                                        checked = includeGroceries,
                                        onCheckedChange = { includeGroceries = it }
                                    )
                                    Text(
                                        text = "Request separate approval for ${plan.groceryIngredients.size} grocery ingredients",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.applyTomorrowMealPlan(plan, includeGroceries, onApplied) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("ai_apply_tomorrow_meal_plan_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Apply to Tomorrow's Diary")
                    }
                }
            }
        }
    }
}
