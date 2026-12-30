package app.rynpace.github.ui.workout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Female
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Male
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.workout.Exercise3DCatalogStore
import app.rynpace.github.data.workout.RichExerciseEntry
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroObsidianEnd
import app.rynpace.github.ui.theme.HeroObsidianStart
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.talktofit.exerciseplayer.Exercise
import app.talktofit.exerciseplayer.ExercisePlayer
import app.talktofit.exerciseplayer.ExerciseSex
import app.talktofit.exerciseplayer.ExerciseTheme
import kotlin.math.roundToInt

internal fun hasNativeOpenGlStage(): Boolean =
    !android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true) &&
        runCatching { Class.forName("javax.microedition.khronos.egl.EGL10") }.isSuccess

/**
 * Interactive OpenGL ES 3 native 3D exercise player backed by MIT-licensed TalktoFit 3D Exercises.
 * Supports 360° orbit, pinch zoom, Male/Female body swap, playback speed, frame scrubbing,
 * single-muscle isolation, and live Correct vs Common Mistake 3D form comparison.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Rynpace3DExercisePlayer(
    entry: RichExerciseEntry,
    initialGender: AvatarGender = AvatarGender.MALE,
    onSelectGender: (AvatarGender) -> Unit = {},
    modifier: Modifier = Modifier,
    stageHeightDp: Int = 310,
) {
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val canRenderOpenGl = remember { hasNativeOpenGlStage() }
    val reducedMotion = remember(context) {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.45f

    var selectedSex by rememberSaveable(entry.id) {
        mutableStateOf(if (initialGender == AvatarGender.FEMALE) ExerciseSex.FEMALE else ExerciseSex.MALE)
    }
    var playing by rememberSaveable(entry.id) { mutableStateOf(true) }
    var speed by rememberSaveable(entry.id) { mutableFloatStateOf(1f) }
    var currentFrame by remember(entry.id) { mutableIntStateOf(0) }
    var scrubbedFrame by remember(entry.id) { mutableStateOf<Int?>(null) }
    var selectedMuscleIndex by rememberSaveable(entry.id) { mutableIntStateOf(0) }
    var selectedMistakeId by rememberSaveable(entry.id) { mutableStateOf<String?>(null) }
    var showWrongForm by rememberSaveable(entry.id) { mutableStateOf(true) }
    var isReady by remember(entry.id, selectedSex) { mutableStateOf(false) }
    var errorMessage by remember(entry.id, selectedSex) { mutableStateOf<String?>(null) }
    var retryCounter by remember(entry.id) { mutableIntStateOf(0) }

    val activeMistake: Exercise.Mistake? = remember(entry.id, selectedMistakeId) {
        entry.exercise3D.mistakes.firstOrNull { it.id == selectedMistakeId }
    }
    val isOfflineReady = remember(entry.id, selectedSex, retryCounter, isReady) {
        !isInspection && Exercise3DCatalogStore.isLocallyAvailable(context, entry.id, selectedSex)
    }
    val library = remember(context) {
        if (isInspection || !canRenderOpenGl) null else Exercise3DCatalogStore.hybridLibrary(context)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("rynpace_3d_player_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 3D OpenGL ES 3 Stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(stageHeightDp.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        if (isDark) listOf(HeroObsidianStart, HeroObsidianEnd)
                        else listOf(Color(0xFFE7EEF7), Color(0xFFF3F6FA))
                    )
                )
                .semantics {
                    contentDescription = "Interactive 3D demonstration of ${entry.name}. Drag to rotate and pinch to zoom."
                },
        ) {
            if (!isInspection && canRenderOpenGl && library != null && errorMessage == null) {
                androidx.compose.runtime.key(entry.id, selectedSex, retryCounter) {
                    ExercisePlayer(
                        exercise = entry.exercise3D,
                        library = library,
                        modifier = Modifier.fillMaxSize(),
                        sex = selectedSex,
                        playing = playing,
                        speed = speed,
                        frame = scrubbedFrame,
                        mistake = activeMistake,
                        wrong = showWrongForm,
                        muscle = selectedMuscleIndex,
                        theme = if (isDark) ExerciseTheme.DARK else ExerciseTheme.SOFT_BLUE,
                        accent = PlasmaMagenta,
                        onMuscle = { hit -> selectedMuscleIndex = hit },
                        onFrame = { f -> currentFrame = f },
                        onReady = {
                            isReady = true
                            errorMessage = null
                        },
                        onError = { err ->
                            isReady = false
                            errorMessage = err.message ?: "Unable to load exercise guide right now."
                        },
                    )
                }
            } else if (isInspection || !canRenderOpenGl) {
                PreviewAnatomicalCard(entry = entry, isDark = isDark)
            }

            // Loading / Streaming Overlay
            if (!isInspection && canRenderOpenGl && !isReady && errorMessage == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (reducedMotion) {
                            CircularProgressIndicator(
                                progress = { 0.35f },
                                modifier = Modifier.size(32.dp),
                                color = PlasmaMagenta,
                                strokeWidth = 3.dp,
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                color = PlasmaMagenta,
                                strokeWidth = 3.dp,
                            )
                        }
                        Text(
                            text = if (isOfflineReady) "Loading form guide…" else "Streaming exercise clip (~150 KB)…",
                            style = MaterialTheme.typography.labelMedium,
                            color = HeroTextPrimary,
                        )
                    }
                }
            }

            // Offline / Error Fallback Overlay
            errorMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(HeroObsidianStart.copy(alpha = 0.94f))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.CloudDownload, null, tint = PlasmaIce, modifier = Modifier.size(34.dp))
                        Text(
                            text = "Clip needs internet once to save offline",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = HeroTextPrimary,
                        )
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = HeroTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(
                            onClick = {
                                errorMessage = null
                                isReady = false
                                retryCounter++
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry download")
                        }
                    }
                }
            }

            // Top-left status badge
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                shape = RoundedCornerShape(999.dp),
                color = Color(0xBB0B0E17),
                border = BorderStroke(1.dp, HeroBorderRim),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = if (entry.bundledOffline || isOfflineReady) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = if (entry.bundledOffline || isOfflineReady) ProteinEmerald else PlasmaIce,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = if (activeMistake != null) {
                            if (showWrongForm) "Mistake: ${activeMistake.label}" else "Correct form"
                        } else {
                            "Drag to rotate"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = HeroTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Top-right quick controls: Sex + Speed + Play/Pause
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OverlayControlPill(
                    icon = if (selectedSex == ExerciseSex.MALE) Icons.Default.Male else Icons.Default.Female,
                    label = if (selectedSex == ExerciseSex.MALE) "M" else "F",
                    contentDesc = "Switch trainer body model",
                    onClick = {
                        val nextSex = if (selectedSex == ExerciseSex.MALE) ExerciseSex.FEMALE else ExerciseSex.MALE
                        selectedSex = nextSex
                        onSelectGender(if (nextSex == ExerciseSex.FEMALE) AvatarGender.FEMALE else AvatarGender.MALE)
                        isReady = false
                        errorMessage = null
                    },
                )
                OverlayControlPill(
                    icon = Icons.Default.Speed,
                    label = if (speed < 0.75f) "0.5×" else "1×",
                    contentDesc = "Toggle playback speed",
                    onClick = { speed = if (speed < 0.75f) 1f else 0.5f },
                )
                OverlayControlPill(
                    icon = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    label = null,
                    contentDesc = if (playing) "Pause 3D animation" else "Play 3D animation",
                    onClick = {
                        playing = !playing
                        if (playing) scrubbedFrame = null
                    },
                )
            }
        }

        // Frame scrubber when paused
        if (!playing && entry.exercise3D.frames > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Frame ${currentFrame + 1}/${entry.exercise3D.frames}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = currentFrame.toFloat().coerceIn(0f, (entry.exercise3D.frames - 1).toFloat()),
                    onValueChange = { v ->
                        val f = v.roundToInt()
                        currentFrame = f
                        scrubbedFrame = f
                    },
                    valueRange = 0f..(entry.exercise3D.frames - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Live Correct vs Common Mistakes Form Comparison Strip
        if (entry.exercise3D.mistakes.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Form check",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = activeMistake == null,
                        onClick = { selectedMistakeId = null; showWrongForm = true },
                        label = { Text("Full Body") },
                        leadingIcon = {
                            Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(16.dp))
                        },
                    )
                    entry.exercise3D.mistakes.forEach { mistake ->
                        val isSelected = selectedMistakeId == mistake.id
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (isSelected) {
                                    showWrongForm = !showWrongForm
                                } else {
                                    selectedMistakeId = mistake.id
                                    showWrongForm = true
                                }
                            },
                            label = {
                                Text(
                                    if (isSelected) {
                                        if (showWrongForm) "Wrong: ${mistake.label} (Tap for Good)"
                                        else "Good Fix: ${mistake.label}"
                                    } else {
                                        mistake.label
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isSelected && !showWrongForm) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (isSelected && !showWrongForm) ProteinEmerald else CarbsAmber,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
            }
        }

        // Interactive Muscle Activation Chips
        if (entry.exercise3D.muscles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Target muscles (tap to highlight)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    entry.exercise3D.muscles.forEachIndexed { idx, m ->
                        val muscleSlot = idx + 1
                        val pct = (m.share * 100f).roundToInt()
                        val selected = selectedMuscleIndex == muscleSlot
                        FilterChip(
                            selected = selected,
                            onClick = { selectedMuscleIndex = if (selected) 0 else muscleSlot },
                            label = { Text("${m.name} · $pct%") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PlasmaMagenta.copy(alpha = 0.22f),
                                selectedLabelColor = if (isDark) HeroTextPrimary else MaterialTheme.colorScheme.onSurface,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayControlPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String?,
    contentDesc: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xBB0B0E17),
        border = BorderStroke(1.dp, HeroBorderRim),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = contentDesc },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, null, tint = HeroTextPrimary, modifier = Modifier.size(16.dp))
            if (label != null) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = HeroTextPrimary,
                )
            }
        }
    }
}

@Composable
private fun PreviewAnatomicalCard(entry: RichExerciseEntry, isDark: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(PlasmaMagenta.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.FitnessCenter, null, tint = PlasmaMagenta, modifier = Modifier.size(22.dp))
            }
            Column {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isDark) HeroTextPrimary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${entry.equipment} · ${entry.difficulty} · ${entry.exercise3D.frames} frames @ ${entry.exercise3D.fps}fps",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDark) HeroTextSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        entry.exercise3D.muscles.take(4).forEach { m ->
            Column(modifier = Modifier.padding(vertical = 3.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = m.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDark) HeroTextPrimary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${(m.share * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = PlasmaMagenta,
                    )
                }
                LinearProgressIndicator(
                    progress = { m.share.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = PlasmaMagenta,
                    trackColor = HeroBorderRim,
                )
            }
        }
    }
}

/**
 * Clean exercise movement thumbnail for list rows without promotional "3D" text stamps.
 */
@Composable
fun Exercise3DBadgeThumbnail(
    muscleGroup: String,
    bundledOffline: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val accent = when (muscleGroup.lowercase()) {
        "chest" -> inks.accentInk
        "back" -> inks.hydrationInk
        "legs", "glutes", "calves" -> inks.proteinInk
        "shoulders" -> inks.carbsInk
        "arms" -> inks.sleepInk
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        modifier = modifier.size(48.dp),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.FitnessCenter,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
            Icon(
                imageVector = if (bundledOffline) Icons.Default.PlayArrow else Icons.Default.CloudDownload,
                contentDescription = null,
                tint = accent.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .size(11.dp),
            )
        }
    }
}
