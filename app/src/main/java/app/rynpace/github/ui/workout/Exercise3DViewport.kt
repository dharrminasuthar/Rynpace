package app.rynpace.github.ui.workout

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import android.content.Context
import android.provider.Settings
import android.util.LruCache
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Female
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Male
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.rynpace.github.data.preferences.AvatarGender
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

private enum class CameraAnglePreset(val label: String) {
    THREE_QUARTER("3/4 View"),
    FRONT("Front"),
    SIDE("Side"),
    BACK("Back")
}

private val StudioBackdropBrush = Brush.radialGradient(
    colors = listOf(
        Color(0xFF1A253B),
        Color(0xFF0D1526),
        Color(0xFF060A14)
    )
)

/**
 * Checks Android's system reduced-motion setting (`ANIMATOR_DURATION_SCALE == 0f`).
 */
internal fun isSystemReducedMotionEnabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)
}

private val FrameValueSaver = Saver<MutableFloatState, Float>(
    save = { it.floatValue },
    restore = { mutableFloatStateOf(it) }
)

internal fun cycleForRepPhase(phase: Float, reversing: Boolean): Float {
    val forward = kotlin.math.acos(1f - 2f * phase.coerceIn(0f, 1f)) / PI.toFloat()
    return if (reversing) 2f - forward else forward
}

internal fun smoothPhaseFromCycle(cycleProgress: Float): Float {
    val isReversing = cycleProgress >= 1f
    val linearPhase = if (isReversing) 2f - cycleProgress else cycleProgress
    return (0.5f - 0.5f * cos(linearPhase * PI.toFloat())).coerceIn(0f, 1f)
}

/**
 * Bounded LRU cache of pre-rendered static 3D exercise thumbnails for Exercise Library scrolling.
 *
 * Keyed by exercise pattern, muscle heat zones, avatar gender, theme flag, and quantized pixel size.
 * Capped strictly at [MAX_CACHE_BYTES] (4 MiB) so scrolling large exercise catalogs stays O(1) blit
 * with predictable, bounded memory usage.
 */
object Mini3DPreviewCache {
    const val MAX_CACHE_BYTES = 4 * 1024 * 1024 // 4 MiB hard cap

    data class Key(
        val pattern: ExerciseMotionPattern,
        val primaryZones: List<MuscleZone>,
        val secondaryZones: List<MuscleZone>,
        val gender: AvatarGender,
        val isDarkTheme: Boolean = true,
        val sizePx: Int
    )

    private val lock = Any()
    private val cache = object : LruCache<Key, ImageBitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: Key, value: ImageBitmap): Int {
            // 4 bytes per ARGB_8888 pixel
            return (value.width * value.height * 4).coerceAtLeast(1)
        }
    }

    fun getIfCached(key: Key): ImageBitmap? = synchronized(lock) { cache.get(key) }

    fun trimMemory() = synchronized(lock) { cache.evictAll() }

    fun getOrRender(
        key: Key,
        density: Density,
        layoutDirection: LayoutDirection
    ): ImageBitmap {
        synchronized(lock) {
            cache.get(key)?.let { return it }
        }

        val clampedSize = key.sizePx.coerceIn(48, 256)
        val imageBitmap = android.graphics.Bitmap.createBitmap(
            clampedSize,
            clampedSize,
            android.graphics.Bitmap.Config.ARGB_8888
        ).asImageBitmap()
        val sceneConfig = Exercise3DKinematics.sceneConfigFor(key.pattern)
        val sceneData = Exercise3DKinematics.buildScenePrimitives(
            pattern = key.pattern,
            phase = 0.68f,
            primaryZones = key.primaryZones,
            secondaryZones = key.secondaryZones,
            gender = key.gender
        )
        val camera = Camera3D(
            yawRad = (sceneConfig.defaultYawDeg * PI / 180.0).toFloat(),
            pitchRad = (sceneConfig.defaultPitchDeg * PI / 180.0).toFloat(),
            targetY = sceneConfig.cameraTargetY,
            distance = sceneConfig.cameraDistance
        )
        val cameraBasis = CameraBasis.from(camera)
        val scratch = Render3DScratchBuffers()
        val drawScope = CanvasDrawScope()
        val canvas = ComposeCanvas(imageBitmap)
        val drawSize = Size(clampedSize.toFloat(), clampedSize.toFloat())
        val center = Offset(drawSize.width * 0.5f, drawSize.height * 0.54f)
        val unitPixels = min(drawSize.width, drawSize.height) * 0.45f

        drawScope.draw(
            density = density,
            layoutDirection = layoutDirection,
            canvas = canvas,
            size = drawSize
        ) {
            drawRect(brush = StudioBackdropBrush, size = drawSize)
            renderScene3D(
                primitives = sceneData.second,
                camera = camera,
                viewportCenter = center,
                unitPixels = unitPixels,
                scratch = scratch,
                cameraBasis = cameraBasis
            )
        }

        synchronized(lock) {
            cache.put(key, imageBitmap)
        }
        return imageBitmap
    }

    internal fun putForTest(key: Key, bitmap: ImageBitmap) = synchronized(lock) { cache.put(key, bitmap) }
    internal fun getForTest(key: Key): ImageBitmap? = synchronized(lock) { cache.get(key) }
    internal fun entryCount(): Int = synchronized(lock) { cache.snapshot().size }
    internal fun sizeBytes(): Int = synchronized(lock) { cache.size() }
    internal fun clearForTest() = synchronized(lock) { cache.evictAll() }
}

// One scene per player. Camera-only changes can reproject the same geometry.
// Scrubbing replaces that scene. Continuous playback bypasses the cache entirely.
internal class PoseSceneCache(
    private val pattern: ExerciseMotionPattern,
    private val primaryZones: List<MuscleZone>,
    private val secondaryZones: List<MuscleZone>,
    private val gender: AvatarGender
) {
    private var lastPhase = Float.NaN
    private var lastScene: Pair<HumanPose3D, List<Primitive3D>>? = null

    fun at(phase: Float): Pair<HumanPose3D, List<Primitive3D>> {
        if (phase == lastPhase) lastScene?.let { return it }
        return Exercise3DKinematics.buildScenePrimitives(
            pattern, phase, primaryZones, secondaryZones, gender
        ).also {
            lastScene = it
            lastPhase = phase
        }
    }
}

/**
 * Real-time interactive 3D human exercise player with glowing primary & secondary muscles,
 * 360-degree touch orbit, camera presets, speed selector, play/pause, and frame scrubbing.
 *
 * Frame state ([cycleProgress], [yawDeg], [pitchDeg]) is read inside the Canvas draw phase
 * and isolated HUD leaf composables so 60 FPS animation never recomposes the control hierarchy.
 * The animation clock automatically suspends when paused, backgrounded, or under reduced-motion.
 */
@Composable
fun Exercise3DAnimationPlayer(
    pattern: ExerciseMotionPattern,
    primaryZones: List<MuscleZone>,
    secondaryZones: List<MuscleZone>,
    modifier: Modifier = Modifier,
    gender: AvatarGender = AvatarGender.MALE,
    onSelectGender: ((AvatarGender) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    var inView by remember { mutableStateOf(false) }
    val visible = inView && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val reducedMotion = remember(context, lifecycleState) { isSystemReducedMotionEnabled(context) }
    val sceneConfig = remember(pattern) { Exercise3DKinematics.sceneConfigFor(pattern) }
    val scratchBuffers = remember { Render3DScratchBuffers() }

    var isPlaying by rememberSaveable(pattern, reducedMotion) { mutableStateOf(!reducedMotion) }
    val pausedScene = remember(pattern, primaryZones, secondaryZones, gender, isPlaying) {
        if (isPlaying) null else PoseSceneCache(pattern, primaryZones, secondaryZones, gender)
    }
    var speedMultiplier by rememberSaveable(pattern) { androidx.compose.runtime.mutableFloatStateOf(1.0f) }
    var autoOrbit by rememberSaveable(pattern, reducedMotion) { mutableStateOf(false) }
    val zoom = rememberSaveable(pattern, saver = FrameValueSaver) { mutableFloatStateOf(1f) }
    val yawDegState = rememberSaveable(pattern, saver = FrameValueSaver) { mutableFloatStateOf(sceneConfig.defaultYawDeg) }
    val pitchDegState = rememberSaveable(pattern, saver = FrameValueSaver) { mutableFloatStateOf(sceneConfig.defaultPitchDeg) }
    var activePreset by rememberSaveable(pattern) { mutableStateOf<CameraAnglePreset?>(CameraAnglePreset.THREE_QUARTER) }

    // Continuous 0..2 cycle: 0..1 forward concentric, 1..2 eccentric return
    // Default to mid-contraction (0.5f) when reduced motion starts paused so the static pose is informative
    val cycleProgressState = rememberSaveable(pattern, reducedMotion, saver = FrameValueSaver) {
        mutableFloatStateOf(if (reducedMotion) 0.5f else 0f)
    }

    // Preserve the return stroke through endpoint seeks while playback is paused.
    var reverseSeek by rememberSaveable(pattern) { mutableStateOf(false) }
    LaunchedEffect(lifecycleOwner, visible, isPlaying, speedMultiplier, autoOrbit, pattern) {
        if (!visible || (!isPlaying && !autoOrbit)) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastNanos != 0L) {
                        val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        if (isPlaying) {
                            cycleProgressState.floatValue =
                                (cycleProgressState.floatValue + dt * 0.78f * speedMultiplier) % 2f
                        }
                        if (autoOrbit) {
                            yawDegState.floatValue = (yawDegState.floatValue + dt * 30f) % 360f
                        }
                    }
                    lastNanos = frameNanos
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Dark Studio 3D Stage
        val viewportDescription = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.a11y_3d_exercise_viewport)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(294.dp)
                .onGloballyPositioned { inView = !it.boundsInWindow().isEmpty }
                .semantics { contentDescription = viewportDescription }
                .testTag("exercise_3d_viewport"),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            color = Color(0xFF060A14)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StudioBackdropBrush)
                    .pointerInput(pattern) {
                        // Horizontal-only drag rotates yaw so vertical drags scroll the parent guide sheet naturally
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            autoOrbit = false
                            activePreset = null
                            yawDegState.floatValue = (yawDegState.floatValue + dragAmount * 0.55f) % 360f
                        }
                    }
            ) {
                // Only this Canvas draw phase invalidates on frame ticks — zero parent recomposition
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val smoothPhase = smoothPhaseFromCycle(cycleProgressState.floatValue)
                    val yawRad = (yawDegState.floatValue * PI / 180.0).toFloat()
                    val pitchRad = (pitchDegState.floatValue * PI / 180.0).toFloat()
                    val camera = Camera3D(
                        yawRad = yawRad,
                        pitchRad = pitchRad,
                        targetY = sceneConfig.cameraTargetY,
                        distance = sceneConfig.cameraDistance
                    )
                    val cameraBasis = CameraBasis.from(camera)
                    val viewportCenter = Offset(size.width * 0.5f, size.height * 0.53f)
                    val unitPixels = min(size.width, size.height) * 0.44f * zoom.floatValue

                    val (pose, primitives) = pausedScene?.at(smoothPhase)
                        ?: Exercise3DKinematics.buildScenePrimitives(
                            pattern, smoothPhase, primaryZones, secondaryZones, gender
                        )

                    drawStudioFloorAndShadow(
                        camera = camera,
                        viewportCenter = viewportCenter,
                        unitPixels = unitPixels,
                        shadowCenterWorld = pose.shadowCenter,
                        shadowRadiusX = pose.shadowRadiusX,
                        shadowRadiusZ = pose.shadowRadiusZ,
                        cameraBasis = cameraBasis
                    )
                    renderScene3D(
                        primitives = primitives,
                        camera = camera,
                        viewportCenter = viewportCenter,
                        unitPixels = unitPixels,
                        scratch = scratchBuffers,
                        cameraBasis = cameraBasis
                    )
                }

                Column(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) {
                    FilledTonalIconButton(
                        onClick = { zoom.floatValue = (zoom.floatValue + .15f).coerceAtMost(1.75f) },
                        enabled = zoom.floatValue < 1.75f,
                        modifier = Modifier.testTag("exercise_3d_zoom_in")
                    ) {
                        Icon(Icons.Default.ZoomIn, androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.tr_zoom_in))
                    }
                    FilledTonalIconButton(
                        onClick = { zoom.floatValue = (zoom.floatValue - .15f).coerceAtLeast(.7f) },
                        enabled = zoom.floatValue > .7f,
                        modifier = Modifier.testTag("exercise_3d_zoom_out")
                    ) {
                        Icon(Icons.Default.ZoomOut, androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.tr_zoom_out))
                    }
                }

                // Movement phase and playback state
                Exercise3DPhaseHud(
                    pattern = pattern,
                    isPlaying = isPlaying,
                    reducedMotion = reducedMotion || !visible,
                    cycleProgressState = cycleProgressState,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )

                // Top-right Muscle Heat Legend (completely static)
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF0F172A).copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, Color(0xFF334155))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HudLegendDot("Primary", StudioColors3D.PrimaryMidtone)
                        HudLegendDot("Secondary", StudioColors3D.SecondaryMidtone)
                    }
                }

                // Bottom-center Drag 360 hint pill (isolated leaf reading quantized integer degrees)
                Exercise3DYawPill(
                    yawDegState = yawDegState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                )
            }
        }

        var controls by rememberSaveable(pattern) { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = {
                    isPlaying = !isPlaying
                    if (!isPlaying) autoOrbit = false
                },
                modifier = Modifier.testTag("exercise_3d_play_pause"),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause 3D animation" else "Play 3D animation"
                )
            }
            FilledTonalIconButton(
                onClick = {
                    autoOrbit = false
                    activePreset = CameraAnglePreset.THREE_QUARTER
                    yawDegState.floatValue = sceneConfig.defaultYawDeg
                    pitchDegState.floatValue = sceneConfig.defaultPitchDeg
                    zoom.floatValue = 1f
                },
                modifier = Modifier.semantics {
                    stateDescription = when {
                        autoOrbit -> "Automatic rotation"
                        activePreset != null -> activePreset!!.label
                        else -> "Yaw ${yawDegState.floatValue.roundToInt()}°, tilt ${pitchDegState.floatValue.roundToInt()}°"
                    }
                }.testTag("exercise_3d_reset_camera")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset 3D camera view"
                )
            }
            androidx.compose.material3.TextButton(onClick = { controls = !controls },
                modifier = Modifier.testTag("guide_controls")) {
                Text(androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.ux_guide_controls))
            }
        }
        // Rep-Phase Scrubber (isolated leaf so scrubbing/playback doesn't recompose sibling controls)
        Exercise3DRepScrubber(
            cycleProgressState = cycleProgressState,
            onScrub = { target ->
                val cycle = cycleProgressState.floatValue
                if (isPlaying || cycle != 1f) reverseSeek = cycle >= 1f
                isPlaying = false
                autoOrbit = false
                cycleProgressState.floatValue = cycleForRepPhase(target, reverseSeek)
            }
        )
        if (controls) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = speedMultiplier != 1.0f,
                onClick = {
                    speedMultiplier = when {
                        abs(speedMultiplier - 0.5f) < 0.05f -> 1.0f
                        abs(speedMultiplier - 1.0f) < 0.05f -> 1.5f
                        else -> 0.5f
                    }
                },
                label = {
                    val labelText = when {
                        abs(speedMultiplier - 0.5f) < 0.05f -> "0.5× Slow"
                        abs(speedMultiplier - 1.5f) < 0.05f -> "1.5× Fast"
                        else -> "1.0×"
                    }
                    Text(labelText, style = MaterialTheme.typography.labelMedium)
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("exercise_3d_speed")
            )

            FilterChip(
                selected = autoOrbit,
                onClick = {
                    autoOrbit = !autoOrbit
                    if (autoOrbit) activePreset = null
                },
                label = { Text("360° Spin", style = MaterialTheme.typography.labelMedium) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("exercise_3d_auto_orbit")
            )
        }

        // Male / Female Anatomical Body Model Switcher (persists to UserPreferences)
        if (onSelectGender != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = gender == AvatarGender.MALE,
                    onClick = { onSelectGender(AvatarGender.MALE) },
                    label = { Text("Male Body", style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Male,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("exercise_3d_gender_male")
                )
                FilterChip(
                    selected = gender == AvatarGender.FEMALE,
                    onClick = { onSelectGender(AvatarGender.FEMALE) },
                    label = { Text("Female Body", style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Female,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("exercise_3d_gender_female")
                )
            }
        }

        // Camera Angle Presets
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(CameraAnglePreset.entries.size) { index ->
                val preset = CameraAnglePreset.entries[index]
                FilterChip(
                    selected = activePreset == preset && !autoOrbit,
                    onClick = {
                        autoOrbit = false
                        activePreset = preset
                        when (preset) {
                            CameraAnglePreset.THREE_QUARTER -> {
                                yawDegState.floatValue = sceneConfig.defaultYawDeg
                                pitchDegState.floatValue = sceneConfig.defaultPitchDeg
                            }
                            CameraAnglePreset.FRONT -> {
                                yawDegState.floatValue = 0f
                                pitchDegState.floatValue = 10f
                            }
                            CameraAnglePreset.SIDE -> {
                                yawDegState.floatValue = 78f
                                pitchDegState.floatValue = 12f
                            }
                            CameraAnglePreset.BACK -> {
                                yawDegState.floatValue = 180f
                                pitchDegState.floatValue = 12f
                            }
                        }
                    },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.testTag("exercise_3d_angle_${preset.name.lowercase()}")
                )
            }
        }

        // Explicit Accessible Camera Orbit, Tilt & Reset Controls (non-gesture alternative)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exercise_3d_camera_controls"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = {
                    autoOrbit = false
                    activePreset = null
                    yawDegState.floatValue = (yawDegState.floatValue - 30f) % 360f
                },
                modifier = Modifier.testTag("exercise_3d_rotate_left")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.RotateLeft,
                    contentDescription = "Rotate camera left 30 degrees"
                )
            }
            FilledTonalIconButton(
                onClick = {
                    autoOrbit = false
                    activePreset = null
                    yawDegState.floatValue = (yawDegState.floatValue + 30f) % 360f
                },
                modifier = Modifier.testTag("exercise_3d_rotate_right")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.RotateRight,
                    contentDescription = "Rotate camera right 30 degrees"
                )
            }
            FilledTonalIconButton(
                onClick = {
                    autoOrbit = false
                    activePreset = null
                    pitchDegState.floatValue = (pitchDegState.floatValue + 10f).coerceIn(-8f, 38f)
                },
                modifier = Modifier.testTag("exercise_3d_tilt_up")
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Tilt camera up"
                )
            }
            FilledTonalIconButton(
                onClick = {
                    autoOrbit = false
                    activePreset = null
                    pitchDegState.floatValue = (pitchDegState.floatValue - 10f).coerceIn(-8f, 38f)
                },
                modifier = Modifier.testTag("exercise_3d_tilt_down")
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Tilt camera down"
                )
            }
        }

        }
    }
}

@Composable
private fun Exercise3DPhaseHud(
    pattern: ExerciseMotionPattern,
    isPlaying: Boolean,
    reducedMotion: Boolean,
    cycleProgressState: State<Float>,
    modifier: Modifier = Modifier
) {
    val hudText by remember(pattern, isPlaying, cycleProgressState) {
        derivedStateOf {
            val cycle = cycleProgressState.value
            val isReversing = cycle >= 1f
            val smoothPhase = smoothPhaseFromCycle(cycle)
            if (isPlaying) {
                Exercise3DKinematics.repPhaseLabel(pattern, smoothPhase, isReversing)
            } else {
                "PAUSED · ${(smoothPhase * 100f).roundToInt()}%"
            }
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.82f),
        border = BorderStroke(1.dp, Color(0xFF334155))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LiveStatusDot(isPlaying = isPlaying, reducedMotion = reducedMotion)
            Text(
                text = hudText,
                color = Color(0xFFF1F5F9),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                    fontSize = 11.sp
                )
            )
        }
    }
}

@Composable
private fun LiveStatusDot(isPlaying: Boolean, reducedMotion: Boolean) {
    if (isPlaying && !reducedMotion) {
        val liveDotTransition = rememberInfiniteTransition(label = "live_gif_dot")
        val liveDotAlpha by liveDotTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(750, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(StudioColors3D.PrimaryMidtone.copy(alpha = liveDotAlpha))
        )
    } else {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (isPlaying) StudioColors3D.PrimaryMidtone else Color(0xFF94A3B8))
        )
    }
}

@Composable
private fun Exercise3DYawPill(
    yawDegState: State<Float>,
    modifier: Modifier = Modifier
) {
    val normYaw by remember(yawDegState) {
        derivedStateOf { (((yawDegState.value % 360f) + 360f) % 360f).toInt() }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF0F172A).copy(alpha = 0.72f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ViewInAr,
                contentDescription = null,
                tint = Color(0xFF94A3B8),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Swipe ↔ to orbit • $normYaw°",
                color = Color(0xFFCBD5E1),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                modifier = Modifier.testTag("exercise_3d_yaw_readout")
            )
        }
    }
}

@Composable
private fun Exercise3DRepScrubber(
    cycleProgressState: State<Float>,
    onScrub: (Float) -> Unit
) {
    // Quantize UI scrubber updates to integer percent steps to reduce slider recompositions during playback
    val quantizedPercent by remember(cycleProgressState) {
        derivedStateOf { (smoothPhaseFromCycle(cycleProgressState.value) * 100f).roundToInt().coerceIn(0, 100) }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Rep",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = quantizedPercent / 100f,
            onValueChange = onScrub,
            steps = 99,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "Repetition position" }
                .testTag("exercise_3d_scrubber"),
            colors = SliderDefaults.colors(
                thumbColor = StudioColors3D.PrimaryMidtone,
                activeTrackColor = StudioColors3D.PrimaryMidtone
            )
        )
        Text(
            text = "$quantizedPercent%",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun HudLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            color = Color(0xFFE2E8F0),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
        )
    }
}

private data class AnatomyFramePair(
    val dim: ImageBitmap,
    val bright: ImageBitmap
)

private fun renderAnatomyFrame(
    yawDeg: Float,
    primaryZones: List<MuscleZone>,
    secondaryZones: List<MuscleZone>,
    gender: AvatarGender,
    pulse: Float,
    widthPx: Int,
    heightPx: Int,
    density: Density,
    layoutDirection: LayoutDirection
): ImageBitmap {
    val w = widthPx.coerceIn(64, 512)
    val h = heightPx.coerceIn(64, 640)
    val bitmap = android.graphics.Bitmap.createBitmap(
        w,
        h,
        android.graphics.Bitmap.Config.ARGB_8888
    ).asImageBitmap()
    val camera = Camera3D(
        yawRad = (yawDeg * PI / 180.0).toFloat(),
        pitchRad = (8f * PI / 180.0).toFloat(),
        targetY = 0.90f,
        distance = 4.15f
    )
    val cameraBasis = CameraBasis.from(camera)
    val scratch = Render3DScratchBuffers()
    val drawScope = CanvasDrawScope()
    val canvas = ComposeCanvas(bitmap)
    val drawSize = Size(w.toFloat(), h.toFloat())
    val center = Offset(drawSize.width * 0.5f, drawSize.height * 0.50f)
    val unitPixels = min(drawSize.width, drawSize.height) * 0.44f

    val (pose, primitives) = Exercise3DKinematics.buildNeutralAnatomyPrimitives(
        primaryZones = primaryZones,
        secondaryZones = secondaryZones,
        pulse = pulse,
        gender = gender
    )

    drawScope.draw(
        density = density,
        layoutDirection = layoutDirection,
        canvas = canvas,
        size = drawSize
    ) {
        drawStudioFloorAndShadow(
            camera = camera,
            viewportCenter = center,
            unitPixels = unitPixels,
            shadowCenterWorld = pose.shadowCenter,
            shadowRadiusX = pose.shadowRadiusX,
            shadowRadiusZ = pose.shadowRadiusZ,
            cameraBasis = cameraBasis
        )
        renderScene3D(
            primitives = primitives,
            camera = camera,
            viewportCenter = center,
            unitPixels = unitPixels,
            scratch = scratch,
            cameraBasis = cameraBasis
        )
    }
    return bitmap
}

/**
 * Dual 3D-shaded Front & Back anatomical muscle diagram using pre-rendered static bitmaps
 * cross-faded on the GPU via `graphicsLayer` so zero 3D geometry is rebuilt per frame (#264).
 */
@Composable
fun AnatomyMuscleMap3D(
    primaryZones: List<MuscleZone>,
    secondaryZones: List<MuscleZone>,
    modifier: Modifier = Modifier,
    gender: AvatarGender = AvatarGender.MALE,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    var inView by remember { mutableStateOf(false) }
    val visible = inView && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val reducedMotion = app.rynpace.github.ui.theme.RynpaceTheme.reducedMotion ||
        remember(context, lifecycleState) { isSystemReducedMotionEnabled(context) }

    val pulseAlphaState: State<Float> = if (visible && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "anatomy_pulse_alpha")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "anatomy_bright_alpha"
        )
    } else {
        remember(reducedMotion) { mutableFloatStateOf(if (reducedMotion) 0.75f else 0.25f) }
    }

    val muscleDescription = remember(primaryZones, secondaryZones) {
        val primary = primaryZones.joinToString(", ") { it.name.lowercase().replace('_', ' ') }.ifBlank { "general" }
        val secondary = secondaryZones.joinToString(", ") { it.name.lowercase().replace('_', ' ') }
        if (secondary.isNotBlank()) "Front and back muscle map highlighting primary $primary and secondary $secondary"
        else "Front and back muscle map highlighting $primary"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(252.dp)
            .onGloballyPositioned { inView = !it.boundsInWindow().isEmpty }
            .semantics { contentDescription = muscleDescription }
            .testTag("anatomy_muscle_map_3d"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF334155)),
        color = Color(0xFF060A14)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioBackdropBrush)
        ) {
            AnatomySideViewport3D(
                label = "FRONT VIEW",
                yawDeg = 6f,
                primaryZones = primaryZones,
                secondaryZones = secondaryZones,
                gender = gender,
                pulseAlphaState = pulseAlphaState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .padding(vertical = 16.dp)
                    .background(Color(0xFF334155).copy(alpha = 0.65f))
            )
            AnatomySideViewport3D(
                label = "BACK VIEW",
                yawDeg = 186f,
                primaryZones = primaryZones,
                secondaryZones = secondaryZones,
                gender = gender,
                pulseAlphaState = pulseAlphaState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    }
}

private object AnatomyFrameCache {
    private val cache = object : LruCache<String, AnatomyFramePair>(12) {}

    fun get(key: String): AnatomyFramePair? = synchronized(cache) { cache.get(key) }

    fun put(key: String, pair: AnatomyFramePair) {
        synchronized(cache) { cache.put(key, pair) }
    }
}

@Composable
private fun AnatomySideViewport3D(
    label: String,
    yawDeg: Float,
    primaryZones: List<MuscleZone>,
    secondaryZones: List<MuscleZone>,
    gender: AvatarGender,
    pulseAlphaState: State<Float>,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isInspection = androidx.compose.ui.platform.LocalInspectionMode.current

    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.roundToPx() }.coerceIn(96, 480)
        val heightPx = with(density) { maxHeight.roundToPx() }.coerceIn(96, 600)
        val cacheKey = remember(yawDeg, primaryZones, secondaryZones, gender, widthPx, heightPx, layoutDirection) {
            "$yawDeg|${primaryZones.joinToString(",")}|${secondaryZones.joinToString(",")}|$gender|$widthPx|$heightPx|$layoutDirection"
        }

        val initialFrames = remember(cacheKey, isInspection, density) {
            AnatomyFrameCache.get(cacheKey) ?: if (isInspection) {
                AnatomyFramePair(
                    dim = renderAnatomyFrame(yawDeg, primaryZones, secondaryZones, gender, 0.25f, widthPx, heightPx, density, layoutDirection),
                    bright = renderAnatomyFrame(yawDeg, primaryZones, secondaryZones, gender, 0.95f, widthPx, heightPx, density, layoutDirection)
                ).also { AnatomyFrameCache.put(cacheKey, it) }
            } else {
                null
            }
        }

        val framePair by androidx.compose.runtime.produceState<AnatomyFramePair?>(
            initialValue = initialFrames,
            cacheKey, density, layoutDirection
        ) {
            if (value == null) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    AnatomyFrameCache.get(cacheKey) ?: AnatomyFramePair(
                        dim = renderAnatomyFrame(yawDeg, primaryZones, secondaryZones, gender, 0.25f, widthPx, heightPx, density, layoutDirection),
                        bright = renderAnatomyFrame(yawDeg, primaryZones, secondaryZones, gender, 0.95f, widthPx, heightPx, density, layoutDirection)
                    ).also { AnatomyFrameCache.put(cacheKey, it) }
                }
            }
        }

        framePair?.let { frames ->
            Image(
                bitmap = frames.dim,
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
            Image(
                bitmap = frames.bright,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = pulseAlphaState.value
                    }
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            shape = RoundedCornerShape(6.dp),
            color = Color(0xFF0F172A).copy(alpha = 0.8f)
        ) {
            Text(
                text = label,
                color = Color(0xFFCBD5E1),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    fontSize = 11.sp
                ),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

/**
 * Lightweight static-frame exercise thumbnail rendered mid-rep with glowing muscles for
 * Exercise Library rows, backed by [Mini3DPreviewCache] and rendered off the Main Thread
 * via `Dispatchers.Default` so LazyColumn scrolling stays jank-free (#264).
 */
@Composable
fun MiniExercise3DPreview(
    pattern: ExerciseMotionPattern,
    primaryZones: List<MuscleZone>,
    secondaryZones: List<MuscleZone>,
    modifier: Modifier = Modifier,
    gender: AvatarGender = AvatarGender.MALE,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val sizePx = remember(density) {
        with(density) { 56.dp.roundToPx() }.coerceIn(56, 224)
    }

    // Studio backdrop is always dark; constant isDarkTheme doubles effective cache capacity (#264).
    val cacheKey = remember(pattern, primaryZones, secondaryZones, gender, sizePx) {
        Mini3DPreviewCache.Key(
            pattern = pattern,
            primaryZones = primaryZones,
            secondaryZones = secondaryZones,
            gender = gender,
            isDarkTheme = true,
            sizePx = sizePx
        )
    }
    val isInspection = androidx.compose.ui.platform.LocalInspectionMode.current
    val initialBitmap = remember(cacheKey, isInspection, density, layoutDirection) {
        Mini3DPreviewCache.getIfCached(cacheKey) ?: if (isInspection) {
            Mini3DPreviewCache.getOrRender(
                key = cacheKey,
                density = density,
                layoutDirection = layoutDirection
            )
        } else {
            null
        }
    }
    val cachedBitmap by androidx.compose.runtime.produceState<ImageBitmap?>(
        initialValue = initialBitmap,
        cacheKey, density, layoutDirection
    ) {
        if (value == null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                Mini3DPreviewCache.getOrRender(
                    key = cacheKey,
                    density = density,
                    layoutDirection = layoutDirection
                )
            }
        }
    }

    Box(
        modifier = modifier
            .size(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(StudioBackdropBrush)
    ) {
        cachedBitmap?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
