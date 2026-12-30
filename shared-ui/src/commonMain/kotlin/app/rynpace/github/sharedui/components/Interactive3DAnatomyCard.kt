package app.rynpace.github.sharedui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.shared.anatomy.Anatomy3DModel
import app.rynpace.github.shared.anatomy.MuscleZone
import app.rynpace.github.sharedui.theme.LocalRynpaceColors

/**
 * Interactive 360-degree anatomical viewport rendered natively at 60 FPS on iOS (Skiko/Metal)
 * and Android (Skia/Vulkan) using shared perspective projection math.
 */
@Composable
fun Interactive3DAnatomyCard(
    exerciseName: String,
    primaryMuscleLabel: String,
    formCue: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalRynpaceColors.current
    val activeZone = remember(primaryMuscleLabel) {
        Anatomy3DModel.zoneFromMuscleLabel(primaryMuscleLabel)
    }

    var yawDeg by rememberSaveable { mutableFloatStateOf(24f) }
    var pitchDeg by rememberSaveable { mutableFloatStateOf(8f) }
    var playing by rememberSaveable { mutableStateOf(true) }

    val transition = rememberInfiniteTransition(label = "anatomy_rep_cycle")
    val animatedPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rep_phase",
    )
    val effectivePhase = if (playing) animatedPhase else 0.12f

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TARGET ANATOMY · ${activeZone.label.uppercase()}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.plasma,
                        letterSpacing = 1.sp,
                    )
                    Text(
                        text = exerciseName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = c.inkPrimary,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "Drag to orbit",
                    fontSize = 11.sp,
                    color = c.inkSecondary,
                )
            }

            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(216.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                c.plasma.copy(alpha = 0.14f),
                                c.canvas,
                            ),
                        ),
                    )
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            yawDeg = (yawDeg + dragAmount.x * 0.65f) % 360f
                            pitchDeg = (pitchDeg - dragAmount.y * 0.35f).coerceIn(-35f, 35f)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Subtle studio floor ring
                    drawOval(
                        color = c.border.copy(alpha = 0.45f),
                        topLeft = Offset(size.width * 0.24f, size.height * 0.84f),
                        size = androidx.compose.ui.geometry.Size(size.width * 0.52f, size.height * 0.09f),
                    )

                    val rig = Anatomy3DModel.buildRig(activeZone, effectivePhase)
                    val projectedSegments = rig.map { seg ->
                        val p1 = Anatomy3DModel.project(seg.start, yawDeg, pitchDeg, 1.04f, size.width, size.height)
                        val p2 = Anatomy3DModel.project(seg.end, yawDeg, pitchDeg, 1.04f, size.width, size.height)
                        val avgDepth = (p1.depth + p2.depth) * 0.5f
                        Triple(seg, p1 to p2, avgDepth)
                    }.sortedBy { it.third }

                    projectedSegments.forEach { (seg, pts, avgDepth) ->
                        val (p1, p2) = pts
                        val highlighted = seg.muscleZone == activeZone ||
                            (activeZone == MuscleZone.FULL_BODY && seg.muscleZone != null)
                        val depthLight = ((avgDepth + 0.8f) / 1.6f).coerceIn(0.45f, 1f)
                        val strokeWidth = (seg.radius * ((p1.scale + p2.scale) * 0.5f) * 1.45f).coerceIn(5f, 44f)

                        if (highlighted) {
                            drawLine(
                                color = c.plasma.copy(alpha = 0.26f),
                                start = Offset(p1.x, p1.y),
                                end = Offset(p2.x, p2.y),
                                strokeWidth = strokeWidth * 1.45f,
                                cap = StrokeCap.Round,
                            )
                        }

                        val baseColor = if (highlighted) {
                            c.plasma.copy(alpha = 0.80f + 0.20f * depthLight)
                        } else {
                            Color(
                                red = (0.36f * depthLight + 0.14f).coerceIn(0f, 1f),
                                green = (0.39f * depthLight + 0.16f).coerceIn(0f, 1f),
                                blue = (0.48f * depthLight + 0.18f).coerceIn(0f, 1f),
                                alpha = 0.94f,
                            )
                        }

                        drawLine(
                            color = baseColor,
                            start = Offset(p1.x, p1.y),
                            end = Offset(p2.x, p2.y),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round,
                        )

                        // Specular studio highlight along segment axis
                        drawLine(
                            color = Color.White.copy(alpha = if (highlighted) 0.34f else 0.14f),
                            start = Offset(p1.x - strokeWidth * 0.12f, p1.y - strokeWidth * 0.12f),
                            end = Offset(p2.x - strokeWidth * 0.12f, p2.y - strokeWidth * 0.12f),
                            strokeWidth = (strokeWidth * 0.24f).coerceAtLeast(2f),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        yawDeg = 18f
                        pitchDeg = 8f
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    border = BorderStroke(1.dp, c.border),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text("Front", fontSize = 12.sp, color = c.inkPrimary, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = {
                        yawDeg = 198f
                        pitchDeg = 8f
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    border = BorderStroke(1.dp, c.border),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text("Back", fontSize = 12.sp, color = c.inkPrimary, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { playing = !playing },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    border = BorderStroke(1.dp, c.plasma.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(
                        text = if (playing) "Pause" else "Play",
                        fontSize = 12.sp,
                        color = c.plasma,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = formCue,
                fontSize = 12.sp,
                color = c.inkSecondary,
            )
        }
    }
}
