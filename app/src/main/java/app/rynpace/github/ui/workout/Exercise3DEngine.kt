package app.rynpace.github.ui.workout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin 3D polygonal anatomical mesh engine with real surface-normal
 * 3-point studio lighting, backface culling, anatomical ecorche shading,
 * 3D muscle-fiber striations, and realistic gym equipment rendering.
 */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)

    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-5f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
    }

    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )

    fun lerp(target: Vec3, t: Float): Vec3 = Vec3(
        x + (target.x - x) * t,
        y + (target.y - y) * t,
        z + (target.z - z) * t
    )

    companion object {
        fun midpoint(a: Vec3, b: Vec3) = Vec3((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f, (a.z + b.z) * 0.5f)
    }
}

enum class SurfaceMaterial {
    ANATOMY_BODY,
    ANATOMY_HEAD,
    MUSCLE_PRIMARY,
    MUSCLE_SECONDARY,
    CLOTHING_BLACK,
    HAIR_DARK,
    EQUIPMENT_STEEL,
    EQUIPMENT_FRAME_LIGHT,
    EQUIPMENT_LEATHER,
    EQUIPMENT_PLATE
}

data class Camera3D(
    val yawRad: Float,
    val pitchRad: Float,
    val targetY: Float = 0.92f,
    val distance: Float = 4.15f,
    val fov: Float = 3.65f
)

data class ProjectedPoint(
    val screen: Offset,
    val camPos: Vec3,
    val depthZ: Float,
    val scaleFactor: Float
)

/**
 * Precomputed trigonometric basis for [Camera3D] so per-vertex projections avoid
 * repeating `cos`/`sin` hundreds of times per frame.
 */
data class CameraBasis(
    val cosY: Float,
    val sinY: Float,
    val cosP: Float,
    val sinP: Float,
    val targetY: Float,
    val distance: Float,
    val fov: Float
) {
    companion object {
        fun from(camera: Camera3D): CameraBasis = CameraBasis(
            cosY = cos(camera.yawRad),
            sinY = sin(camera.yawRad),
            cosP = cos(camera.pitchRad),
            sinP = sin(camera.pitchRad),
            targetY = camera.targetY,
            distance = camera.distance,
            fov = camera.fov
        )
    }
}

fun worldToCameraSpace(world: Vec3, basis: CameraBasis): Vec3 {
    val dx = world.x
    val dy = world.y - basis.targetY
    val dz = world.z

    val rx = dx * basis.cosY + dz * basis.sinY
    val rz0 = -dx * basis.sinY + dz * basis.cosY

    val ry = dy * basis.cosP - rz0 * basis.sinP
    val rz = dy * basis.sinP + rz0 * basis.cosP
    return Vec3(rx, ry, rz)
}

fun worldToCameraSpace(world: Vec3, camera: Camera3D): Vec3 =
    worldToCameraSpace(world, CameraBasis.from(camera))

fun projectPoint3D(
    world: Vec3,
    basis: CameraBasis,
    viewportCenter: Offset,
    unitPixels: Float
): ProjectedPoint {
    val cam = worldToCameraSpace(world, basis)
    val persp = basis.fov / (basis.distance - cam.z).coerceAtLeast(1.1f)
    val sx = viewportCenter.x + cam.x * persp * unitPixels
    val sy = viewportCenter.y - cam.y * persp * unitPixels
    return ProjectedPoint(
        screen = Offset(sx, sy),
        camPos = cam,
        depthZ = cam.z,
        scaleFactor = persp * unitPixels
    )
}

fun projectPoint3D(
    world: Vec3,
    camera: Camera3D,
    viewportCenter: Offset,
    unitPixels: Float
): ProjectedPoint = projectPoint3D(world, CameraBasis.from(camera), viewportCenter, unitPixels)

/**
 * Unified 3D polygon & anatomical detail primitives rendered with
 * back-to-front painter sorting and true surface-normal lighting.
 */
sealed interface Primitive3D {
    val sortDepthBias: Float

    /** Sculpted 3D quadrilateral facet with true surface normal & anatomical material. */
    data class QuadFace(
        val v0: Vec3,
        val v1: Vec3,
        val v2: Vec3,
        val v3: Vec3,
        val material: SurfaceMaterial,
        val pulseStrength: Float = 0f,
        val doubleSided: Boolean = false,
        val showContourEdge: Boolean = true,
        val striationDir: Int = 0, // 0 = none, 1 = longitudinal along v0->v3, 2 = horizontal along v0->v1
        override val sortDepthBias: Float = 0f
    ) : Primitive3D

    /** Sculpted 3D triangular facet (for caps, joints, chin, fingertips). */
    data class TriFace(
        val v0: Vec3,
        val v1: Vec3,
        val v2: Vec3,
        val material: SurfaceMaterial,
        val pulseStrength: Float = 0f,
        val doubleSided: Boolean = false,
        val showContourEdge: Boolean = false,
        override val sortDepthBias: Float = 0f
    ) : Primitive3D

    /** Anatomical seam / muscle-separation line or tendon contour in 3D space. */
    data class SurfaceLine(
        val a: Vec3,
        val b: Vec3,
        val color: Color,
        val widthPx: Float = 1.4f,
        override val sortDepthBias: Float = 0.015f
    ) : Primitive3D

    /** Metallic bar, rack upright, or cable rod. */
    data class EquipmentRod(
        val a: Vec3,
        val b: Vec3,
        val radius: Float,
        val baseColor: Color,
        val highlightColor: Color,
        override val sortDepthBias: Float = 0f
    ) : Primitive3D

    /** True 3D Olympic bumper weight plate with oriented circular disc face & metallic edge. */
    data class WeightPlate3D(
        val center: Vec3,
        val axis: Vec3,
        val radius: Float,
        val thickness: Float = 0.032f,
        val isGhost: Boolean = false,
        override val sortDepthBias: Float = 0f
    ) : Primitive3D
}

object StudioColors3D {
    // High-definition Ecorche Anatomical Atlas palette (matches FitnessProgrammer style on dark studio backdrop)
    val AnatomyHighlight = Color(0xFFF3F6FA)
    val AnatomyMidtone = Color(0xFFB4BFCE)
    val AnatomyShadow = Color(0xFF424E61)
    val AnatomyGroove = Color(0xFF1F2735)

    // Head/face slightly warmer anatomical alabaster-grey
    val HeadHighlight = Color(0xFFF5F7FA)
    val HeadMidtone = Color(0xFFBCC6D4)
    val HeadShadow = Color(0xFF4B576A)

    // Primary active muscle: anatomical scarlet-crimson fiber tone
    val PrimaryHighlight = Color(0xFFFF7B6B)
    val PrimaryMidtone = Color(0xFFDC2626)
    val PrimaryShadow = Color(0xFF691218)
    val PrimaryGlow = Color(0xFFFF4D4D)

    // Secondary / synergist active muscle: warm anatomical burnt-orange/amber
    val SecondaryHighlight = Color(0xFFFDBA74)
    val SecondaryMidtone = Color(0xFFEA580C)
    val SecondaryShadow = Color(0xFF7C2D12)
    val SecondaryGlow = Color(0xFFFB923C)

    // Matte-black compression athletic shorts & female sports bra
    val ClothingHighlight = Color(0xFF3E4859)
    val ClothingMidtone = Color(0xFF181E29)
    val ClothingShadow = Color(0xFF0A0D14)

    // Sculpted dark hair
    val HairHighlight = Color(0xFF4B5262)
    val HairMidtone = Color(0xFF1E222B)
    val HairShadow = Color(0xFF0C0E14)

    // Realistic gym hardware (satin-white rack frames, chrome steel bar, black matte plates & leather)
    val FrameLightHighlight = Color(0xFFE5EAF2)
    val FrameLightMid = Color(0xFFAAB6C6)
    val FrameLightShadow = Color(0xFF4F5B6B)

    val SteelLight = Color(0xFFE2E8F0)
    val SteelMid = Color(0xFF94A3B8)
    val SteelDark = Color(0xFF334155)

    val LeatherHighlight = Color(0xFF3B4454)
    val LeatherMid = Color(0xFF1A202C)
    val LeatherShadow = Color(0xFF0B0F17)

    val PlateHighlight = Color(0xFF475569)
    val PlateMid = Color(0xFF1F2733)
    val PlateShadow = Color(0xFF0B0F16)
}

fun DrawScope.drawStudioFloorAndShadow(
    camera: Camera3D,
    viewportCenter: Offset,
    unitPixels: Float,
    shadowCenterWorld: Vec3 = Vec3(0f, 0f, 0f),
    shadowRadiusX: Float = 0.58f,
    shadowRadiusZ: Float = 0.48f,
    cameraBasis: CameraBasis = CameraBasis.from(camera)
) {
    // Subtle dark architectural floor grid on y = 0
    val gridColor = Color(0xFF334155).copy(alpha = 0.28f)
    val gridExtent = 1.40f
    val gridStep = 0.46f

    var g = -gridExtent
    while (g <= gridExtent + 0.01f) {
        val xStart = projectPoint3D(Vec3(g, 0f, -gridExtent), cameraBasis, viewportCenter, unitPixels)
        val xEnd = projectPoint3D(Vec3(g, 0f, gridExtent), cameraBasis, viewportCenter, unitPixels)
        drawLine(gridColor, xStart.screen, xEnd.screen, strokeWidth = 1.2f)

        val zStart = projectPoint3D(Vec3(-gridExtent, 0f, g), cameraBasis, viewportCenter, unitPixels)
        val zEnd = projectPoint3D(Vec3(gridExtent, 0f, g), cameraBasis, viewportCenter, unitPixels)
        drawLine(gridColor, zStart.screen, zEnd.screen, strokeWidth = 1.2f)
        g += gridStep
    }

    // Soft grounded ambient occlusion shadow
    val pCenter = projectPoint3D(shadowCenterWorld, cameraBasis, viewportCenter, unitPixels)
    val rx = shadowRadiusX * pCenter.scaleFactor
    val ry = shadowRadiusZ * pCenter.scaleFactor * 0.42f
    if (rx > 4f && ry > 2f) {
        // Two concentric translucent ovals avoid allocating a Brush.radialGradient Shader every frame (#264).
        drawOval(
            color = Color.Black.copy(alpha = 0.20f),
            topLeft = Offset(pCenter.screen.x - rx, pCenter.screen.y - ry),
            size = Size(rx * 2f, ry * 2f)
        )
        drawOval(
            color = Color.Black.copy(alpha = 0.42f),
            topLeft = Offset(pCenter.screen.x - rx * 0.65f, pCenter.screen.y - ry * 0.65f),
            size = Size(rx * 1.30f, ry * 1.30f)
        )
    }
}

private val KeyLightCam = Vec3(-0.42f, 0.68f, 0.60f).normalized()
private val FillLightCam = Vec3(0.65f, 0.18f, 0.40f).normalized()
private val RimLightCam = Vec3(0.45f, 0.55f, -0.70f).normalized()
private val KeyHalfVecCam = (KeyLightCam + Vec3(0f, 0f, 1f)).normalized()

private val ContourStroke = Stroke(width = 0.85f, join = StrokeJoin.Round)
private val SeamStroke = Stroke(width = 0.7f, join = StrokeJoin.Round)
private val PlateRimStroke = Stroke(width = 2.0f)
private val LongStriationU = floatArrayOf(0.33f, 0.67f)
private val HorizStriationV = floatArrayOf(0.35f, 0.68f)

private const val PLATE_SEGMENTS = 16
private val PlateCosTable = FloatArray(PLATE_SEGMENTS) { i ->
    cos((2.0 * PI * i / PLATE_SEGMENTS)).toFloat()
}
private val PlateSinTable = FloatArray(PLATE_SEGMENTS) { i ->
    sin((2.0 * PI * i / PLATE_SEGMENTS)).toFloat()
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    val c = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * c,
        green = a.green + (b.green - a.green) * c,
        blue = a.blue + (b.blue - a.blue) * c,
        alpha = a.alpha + (b.alpha - a.alpha) * c
    )
}

private fun shadeMaterial(
    material: SurfaceMaterial,
    normalCam: Vec3,
    pulseStrength: Float
): Color {
    // 3-point studio lighting: key diffuse + soft fill + rim highlight + subtle specular
    val n = normalCam.normalized()
    val keyDiff = n.dot(KeyLightCam).coerceAtLeast(0f)
    val fillDiff = n.dot(FillLightCam).coerceAtLeast(0f) * 0.30f
    val spec = n.dot(KeyHalfVecCam).coerceAtLeast(0f).pow(16f) * 0.28f
    // Fresnel rim lighting makes the silhouette crisp against the black background
    val rim = (1f - abs(n.z)).coerceIn(0f, 1f).pow(2.4f) * (0.28f + 0.35f * n.dot(RimLightCam).coerceAtLeast(0f))

    val lum = (0.14f + keyDiff * 0.72f + fillDiff + spec).coerceIn(0f, 1f)

    // Avoid allocating a Triple per polygon (~700 polygons/frame = ~42k allocations/sec eliminated, #264).
    val hi: Color
    val mid: Color
    val sh: Color
    when (material) {
        SurfaceMaterial.ANATOMY_BODY -> {
            hi = StudioColors3D.AnatomyHighlight
            mid = StudioColors3D.AnatomyMidtone
            sh = StudioColors3D.AnatomyShadow
        }
        SurfaceMaterial.ANATOMY_HEAD -> {
            hi = StudioColors3D.HeadHighlight
            mid = StudioColors3D.HeadMidtone
            sh = StudioColors3D.HeadShadow
        }
        SurfaceMaterial.MUSCLE_PRIMARY -> {
            val boost = (pulseStrength * 0.30f).coerceIn(0f, 0.34f)
            hi = lerpColor(StudioColors3D.PrimaryHighlight, Color(0xFFFFC8B8), boost)
            mid = lerpColor(StudioColors3D.PrimaryMidtone, Color(0xFFEF4444), boost)
            sh = StudioColors3D.PrimaryShadow
        }
        SurfaceMaterial.MUSCLE_SECONDARY -> {
            val boost = (pulseStrength * 0.24f).coerceIn(0f, 0.28f)
            hi = lerpColor(StudioColors3D.SecondaryHighlight, Color(0xFFFEF08A), boost)
            mid = StudioColors3D.SecondaryMidtone
            sh = StudioColors3D.SecondaryShadow
        }
        SurfaceMaterial.CLOTHING_BLACK -> {
            hi = StudioColors3D.ClothingHighlight
            mid = StudioColors3D.ClothingMidtone
            sh = StudioColors3D.ClothingShadow
        }
        SurfaceMaterial.HAIR_DARK -> {
            hi = StudioColors3D.HairHighlight
            mid = StudioColors3D.HairMidtone
            sh = StudioColors3D.HairShadow
        }
        SurfaceMaterial.EQUIPMENT_STEEL -> {
            hi = StudioColors3D.SteelLight
            mid = StudioColors3D.SteelMid
            sh = StudioColors3D.SteelDark
        }
        SurfaceMaterial.EQUIPMENT_FRAME_LIGHT -> {
            hi = StudioColors3D.FrameLightHighlight
            mid = StudioColors3D.FrameLightMid
            sh = StudioColors3D.FrameLightShadow
        }
        SurfaceMaterial.EQUIPMENT_LEATHER -> {
            hi = StudioColors3D.LeatherHighlight
            mid = StudioColors3D.LeatherMid
            sh = StudioColors3D.LeatherShadow
        }
        SurfaceMaterial.EQUIPMENT_PLATE -> {
            hi = StudioColors3D.PlateHighlight
            mid = StudioColors3D.PlateMid
            sh = StudioColors3D.PlateShadow
        }
    }

    val baseLit = if (lum < 0.5f) {
        lerpColor(sh, mid, lum * 2f)
    } else {
        lerpColor(mid, hi, (lum - 0.5f) * 2f)
    }

    val rimColor = when (material) {
        SurfaceMaterial.MUSCLE_PRIMARY -> Color(0xFFFF8A80)
        SurfaceMaterial.MUSCLE_SECONDARY -> Color(0xFFFED7AA)
        SurfaceMaterial.CLOTHING_BLACK, SurfaceMaterial.HAIR_DARK -> Color(0xFF64748B)
        else -> Color(0xFFE2E8F0)
    }
    return lerpColor(baseLit, rimColor, (rim * 0.45f).coerceIn(0f, 0.42f))
}

internal sealed class ProjectedDrawCommand(val depthZ: Float) {
    class Quad(
        depthZ: Float,
        val p0: Offset,
        val p1: Offset,
        val p2: Offset,
        val p3: Offset,
        val fillColor: Color,
        val edgeColor: Color,
        val showContourEdge: Boolean,
        val striationDir: Int,
        val isActiveMuscle: Boolean,
        val pulseStrength: Float
    ) : ProjectedDrawCommand(depthZ)

    class Tri(
        depthZ: Float,
        val p0: Offset,
        val p1: Offset,
        val p2: Offset,
        val fillColor: Color,
        val showContourEdge: Boolean
    ) : ProjectedDrawCommand(depthZ)

    class Line(
        depthZ: Float,
        val a: Offset,
        val b: Offset,
        val color: Color,
        val widthPx: Float
    ) : ProjectedDrawCommand(depthZ)

    class Rod(
        depthZ: Float,
        val a: Offset,
        val b: Offset,
        val baseColor: Color,
        val highlightColor: Color,
        val strokeW: Float
    ) : ProjectedDrawCommand(depthZ)

    class Plate(
        depthZ: Float,
        val outerFront: Array<Offset>,
        val outerBack: Array<Offset>,
        val innerFront: Array<Offset>,
        val alphaMul: Float
    ) : ProjectedDrawCommand(depthZ)
}

/**
 * Reusable per-viewport draw scratch buffers to avoid allocating `Path`, `ArrayList`,
 * `Stroke`, or closure objects per face during 60 FPS rendering.
 */
class Render3DScratchBuffers {
    internal val commands = ArrayList<ProjectedDrawCommand>(512)
    internal val scratchPath = Path()
    internal val scratchPath2 = Path()
    internal val scratchPath3 = Path()
}

private val DepthComparator = Comparator<ProjectedDrawCommand> { a, b ->
    a.depthZ.compareTo(b.depthZ)
}

fun DrawScope.renderScene3D(
    primitives: List<Primitive3D>,
    camera: Camera3D,
    viewportCenter: Offset,
    unitPixels: Float,
    scratch: Render3DScratchBuffers = Render3DScratchBuffers(),
    cameraBasis: CameraBasis = CameraBasis.from(camera)
) {
    val commands = scratch.commands
    commands.clear()
    commands.ensureCapacity(primitives.size)

    for (prim in primitives) {
        when (prim) {
            is Primitive3D.QuadFace -> {
                val p0 = projectPoint3D(prim.v0, cameraBasis, viewportCenter, unitPixels)
                val p1 = projectPoint3D(prim.v1, cameraBasis, viewportCenter, unitPixels)
                val p2 = projectPoint3D(prim.v2, cameraBasis, viewportCenter, unitPixels)
                val p3 = projectPoint3D(prim.v3, cameraBasis, viewportCenter, unitPixels)

                val e1 = p1.camPos - p0.camPos
                val e2 = p3.camPos - p0.camPos
                var normalCam = e1.cross(e2)
                val nLen = normalCam.length()
                if (nLen < 1e-6f) continue
                normalCam = normalCam * (1f / nLen)

                // Backface culling in camera space (camera looks toward -Z from +Z)
                if (!prim.doubleSided && normalCam.z < -0.14f) continue
                if (prim.doubleSided && normalCam.z < 0f) normalCam = -normalCam

                val fillColor = shadeMaterial(prim.material, normalCam, prim.pulseStrength)
                val depth = (p0.depthZ + p1.depthZ + p2.depthZ + p3.depthZ) * 0.25f + prim.sortDepthBias

                val contourColor = when (prim.material) {
                    SurfaceMaterial.MUSCLE_PRIMARY -> Color(0xFF4C080E).copy(alpha = 0.40f)
                    SurfaceMaterial.MUSCLE_SECONDARY -> Color(0xFF5A1E08).copy(alpha = 0.36f)
                    SurfaceMaterial.CLOTHING_BLACK, SurfaceMaterial.HAIR_DARK -> Color(0xFF05070B).copy(alpha = 0.45f)
                    SurfaceMaterial.EQUIPMENT_FRAME_LIGHT, SurfaceMaterial.EQUIPMENT_STEEL -> Color(0xFF334155).copy(alpha = 0.32f)
                    else -> Color(0xFF283244).copy(alpha = 0.24f)
                }

                val isActive = prim.material == SurfaceMaterial.MUSCLE_PRIMARY ||
                    prim.material == SurfaceMaterial.MUSCLE_SECONDARY

                commands += ProjectedDrawCommand.Quad(
                    depthZ = depth,
                    p0 = p0.screen,
                    p1 = p1.screen,
                    p2 = p2.screen,
                    p3 = p3.screen,
                    fillColor = fillColor,
                    edgeColor = if (prim.showContourEdge) contourColor else fillColor,
                    showContourEdge = prim.showContourEdge,
                    striationDir = prim.striationDir,
                    isActiveMuscle = isActive,
                    pulseStrength = prim.pulseStrength
                )
            }

            is Primitive3D.TriFace -> {
                val p0 = projectPoint3D(prim.v0, cameraBasis, viewportCenter, unitPixels)
                val p1 = projectPoint3D(prim.v1, cameraBasis, viewportCenter, unitPixels)
                val p2 = projectPoint3D(prim.v2, cameraBasis, viewportCenter, unitPixels)

                var normalCam = (p1.camPos - p0.camPos).cross(p2.camPos - p0.camPos)
                val nLen = normalCam.length()
                if (nLen < 1e-6f) continue
                normalCam = normalCam * (1f / nLen)

                if (!prim.doubleSided && normalCam.z < -0.14f) continue
                if (prim.doubleSided && normalCam.z < 0f) normalCam = -normalCam

                val fillColor = shadeMaterial(prim.material, normalCam, prim.pulseStrength)
                val depth = (p0.depthZ + p1.depthZ + p2.depthZ) / 3f + prim.sortDepthBias
                commands += ProjectedDrawCommand.Tri(
                    depthZ = depth,
                    p0 = p0.screen,
                    p1 = p1.screen,
                    p2 = p2.screen,
                    fillColor = fillColor,
                    showContourEdge = prim.showContourEdge
                )
            }

            is Primitive3D.SurfaceLine -> {
                val pa = projectPoint3D(prim.a, cameraBasis, viewportCenter, unitPixels)
                val pb = projectPoint3D(prim.b, cameraBasis, viewportCenter, unitPixels)
                val depth = (pa.depthZ + pb.depthZ) * 0.5f + prim.sortDepthBias
                commands += ProjectedDrawCommand.Line(
                    depthZ = depth,
                    a = pa.screen,
                    b = pb.screen,
                    color = prim.color,
                    widthPx = prim.widthPx
                )
            }

            is Primitive3D.EquipmentRod -> {
                val pa = projectPoint3D(prim.a, cameraBasis, viewportCenter, unitPixels)
                val pb = projectPoint3D(prim.b, cameraBasis, viewportCenter, unitPixels)
                val depth = (pa.depthZ + pb.depthZ) * 0.5f + prim.sortDepthBias
                val strokeW = (prim.radius * (pa.scaleFactor + pb.scaleFactor)).coerceIn(2.2f, 18f)
                commands += ProjectedDrawCommand.Rod(
                    depthZ = depth,
                    a = pa.screen,
                    b = pb.screen,
                    baseColor = prim.baseColor,
                    highlightColor = prim.highlightColor,
                    strokeW = strokeW
                )
            }

            is Primitive3D.WeightPlate3D -> {
                val axisN = prim.axis.normalized()
                // Construct orthonormal basis (u, v) perpendicular to plate axis
                val ref = if (abs(axisN.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
                val uAxis = axisN.cross(ref).normalized()
                val vAxis = axisN.cross(uAxis).normalized()

                val pCenter = projectPoint3D(prim.center, cameraBasis, viewportCenter, unitPixels)
                val halfT = prim.thickness * 0.5f

                val frontCenterWorld = prim.center + axisN * halfT
                val backCenterWorld = prim.center - axisN * halfT
                val pFront = projectPoint3D(frontCenterWorld, cameraBasis, viewportCenter, unitPixels)
                val pBack = projectPoint3D(backCenterWorld, cameraBasis, viewportCenter, unitPixels)

                // Pick whichever disc face is closer to camera
                val nearCenter = if (pFront.depthZ >= pBack.depthZ) frontCenterWorld else backCenterWorld
                val farCenter = if (pFront.depthZ >= pBack.depthZ) backCenterWorld else frontCenterWorld

                val outerPtsFront = Array(PLATE_SEGMENTS) { Offset.Zero }
                val outerPtsBack = Array(PLATE_SEGMENTS) { Offset.Zero }
                val innerPtsFront = Array(PLATE_SEGMENTS) { Offset.Zero }

                for (i in 0 until PLATE_SEGMENTS) {
                    val offsetDir = uAxis * PlateCosTable[i] + vAxis * PlateSinTable[i]
                    outerPtsFront[i] = projectPoint3D(nearCenter + offsetDir * prim.radius, cameraBasis, viewportCenter, unitPixels).screen
                    outerPtsBack[i] = projectPoint3D(farCenter + offsetDir * prim.radius, cameraBasis, viewportCenter, unitPixels).screen
                    innerPtsFront[i] = projectPoint3D(nearCenter + offsetDir * (prim.radius * 0.24f), cameraBasis, viewportCenter, unitPixels).screen
                }

                val depth = pCenter.depthZ + prim.sortDepthBias
                val alphaMul = if (prim.isGhost) 0.22f else 1.0f

                commands += ProjectedDrawCommand.Plate(
                    depthZ = depth,
                    outerFront = outerPtsFront,
                    outerBack = outerPtsBack,
                    innerFront = innerPtsFront,
                    alphaMul = alphaMul
                )
            }
        }
    }

    commands.sortWith(DepthComparator)

    val path = scratch.scratchPath
    val path2 = scratch.scratchPath2
    val path3 = scratch.scratchPath3
    val triContour = Color(0xFF1E293B).copy(alpha = 0.25f)

    for (i in 0 until commands.size) {
        when (val cmd = commands[i]) {
            is ProjectedDrawCommand.Quad -> {
                path.reset()
                path.moveTo(cmd.p0.x, cmd.p0.y)
                path.lineTo(cmd.p1.x, cmd.p1.y)
                path.lineTo(cmd.p2.x, cmd.p2.y)
                path.lineTo(cmd.p3.x, cmd.p3.y)
                path.close()

                drawPath(path = path, color = cmd.fillColor)
                drawPath(
                    path = path,
                    color = cmd.edgeColor,
                    style = if (cmd.showContourEdge) ContourStroke else SeamStroke
                )

                if (cmd.striationDir != 0) {
                    val fiberColor = if (cmd.isActiveMuscle) {
                        Color.White.copy(alpha = 0.26f + 0.14f * cmd.pulseStrength)
                    } else {
                        Color(0xFF334155).copy(alpha = 0.24f)
                    }
                    if (cmd.striationDir == 1) {
                        for (u in LongStriationU) {
                            val sA = Offset(
                                cmd.p0.x + (cmd.p1.x - cmd.p0.x) * u,
                                cmd.p0.y + (cmd.p1.y - cmd.p0.y) * u
                            )
                            val sB = Offset(
                                cmd.p3.x + (cmd.p2.x - cmd.p3.x) * u,
                                cmd.p3.y + (cmd.p2.y - cmd.p3.y) * u
                            )
                            drawLine(fiberColor, sA, sB, strokeWidth = if (cmd.isActiveMuscle) 1.05f else 0.75f)
                        }
                    } else if (cmd.striationDir == 2) {
                        for (v in HorizStriationV) {
                            val sA = Offset(
                                cmd.p0.x + (cmd.p3.x - cmd.p0.x) * v,
                                cmd.p0.y + (cmd.p3.y - cmd.p0.y) * v
                            )
                            val sB = Offset(
                                cmd.p1.x + (cmd.p2.x - cmd.p1.x) * v,
                                cmd.p1.y + (cmd.p2.y - cmd.p1.y) * v
                            )
                            drawLine(fiberColor, sA, sB, strokeWidth = if (cmd.isActiveMuscle) 1.1f else 0.75f)
                        }
                    }
                }
            }

            is ProjectedDrawCommand.Tri -> {
                path.reset()
                path.moveTo(cmd.p0.x, cmd.p0.y)
                path.lineTo(cmd.p1.x, cmd.p1.y)
                path.lineTo(cmd.p2.x, cmd.p2.y)
                path.close()
                drawPath(path = path, color = cmd.fillColor)
                drawPath(
                    path = path,
                    color = if (cmd.showContourEdge) triContour else cmd.fillColor,
                    style = SeamStroke
                )
            }

            is ProjectedDrawCommand.Line -> {
                drawLine(
                    color = cmd.color,
                    start = cmd.a,
                    end = cmd.b,
                    strokeWidth = cmd.widthPx,
                    cap = StrokeCap.Round
                )
            }

            is ProjectedDrawCommand.Rod -> {
                drawLine(
                    color = cmd.baseColor,
                    start = cmd.a,
                    end = cmd.b,
                    strokeWidth = cmd.strokeW,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = cmd.highlightColor.copy(alpha = 0.72f),
                    start = cmd.a,
                    end = cmd.b,
                    strokeWidth = (cmd.strokeW * 0.30f).coerceAtLeast(1.1f),
                    cap = StrokeCap.Round
                )
            }

            is ProjectedDrawCommand.Plate -> {
                path.reset()
                path.moveTo(cmd.outerBack[0].x, cmd.outerBack[0].y)
                for (j in 1 until PLATE_SEGMENTS) path.lineTo(cmd.outerBack[j].x, cmd.outerBack[j].y)
                path.close()

                path2.reset()
                path2.moveTo(cmd.outerFront[0].x, cmd.outerFront[0].y)
                for (j in 1 until PLATE_SEGMENTS) path2.lineTo(cmd.outerFront[j].x, cmd.outerFront[j].y)
                path2.close()

                path3.reset()
                path3.moveTo(cmd.innerFront[0].x, cmd.innerFront[0].y)
                for (j in 1 until PLATE_SEGMENTS) path3.lineTo(cmd.innerFront[j].x, cmd.innerFront[j].y)
                path3.close()

                drawPath(path, color = StudioColors3D.PlateShadow.copy(alpha = cmd.alphaMul))
                drawPath(path2, color = StudioColors3D.PlateMid.copy(alpha = cmd.alphaMul))
                drawPath(
                    path2,
                    color = StudioColors3D.PlateHighlight.copy(alpha = 0.85f * cmd.alphaMul),
                    style = PlateRimStroke
                )
                drawPath(path3, color = StudioColors3D.SteelLight.copy(alpha = 0.90f * cmd.alphaMul))
            }
        }
    }
}

/**
 * Helper to generate a sculpted 3D lofted surface mesh from ordered rings of 3D vertices.
 * Guarantees outward-facing normals for backface culling & crisp studio shading.
 */
fun addLoftedRings(
    out: MutableList<Primitive3D>,
    rings: List<List<Vec3>>,
    materialAt: (ringIdx: Int, segIdx: Int, segCount: Int) -> SurfaceMaterial,
    striationAt: (ringIdx: Int, segIdx: Int, segCount: Int, mat: SurfaceMaterial) -> Int = { _, _, _, _ -> 0 },
    pulseStrength: Float = 0f,
    capStart: Boolean = false,
    capEnd: Boolean = false,
    showContourEdge: Boolean = true
) {
    if (rings.size < 2) return
    val segCount = rings[0].size
    if (segCount < 3) return

    for (r in 0 until rings.size - 1) {
        val ringA = rings[r]
        val ringB = rings[r + 1]
        for (s in 0 until segCount) {
            val sNext = (s + 1) % segCount
            val mat = materialAt(r, s, segCount)
            val striation = striationAt(r, s, segCount, mat)
            // Counter-clockwise winding viewed from outside -> outward normal = (v1-v0) x (v3-v0)
            out += Primitive3D.QuadFace(
                v0 = ringA[s],
                v1 = ringA[sNext],
                v2 = ringB[sNext],
                v3 = ringB[s],
                material = mat,
                pulseStrength = pulseStrength,
                showContourEdge = showContourEdge,
                striationDir = striation
            )
        }
    }

    if (capStart) {
        val first = rings.first()
        val center = first.fold(Vec3(0f, 0f, 0f)) { acc, v -> acc + v } * (1f / segCount)
        val mat = materialAt(0, 0, segCount)
        for (s in 0 until segCount) {
            val sNext = (s + 1) % segCount
            out += Primitive3D.TriFace(
                v0 = center,
                v1 = first[sNext],
                v2 = first[s],
                material = mat,
                pulseStrength = pulseStrength
            )
        }
    }

    if (capEnd) {
        val last = rings.last()
        val center = last.fold(Vec3(0f, 0f, 0f)) { acc, v -> acc + v } * (1f / segCount)
        val mat = materialAt(rings.size - 2, 0, segCount)
        for (s in 0 until segCount) {
            val sNext = (s + 1) % segCount
            out += Primitive3D.TriFace(
                v0 = center,
                v1 = last[s],
                v2 = last[sNext],
                material = mat,
                pulseStrength = pulseStrength
            )
        }
    }
}

/**
 * Helper to build a solid 3D rectangular box (for bench cushions, power rack posts, J-hooks).
 */
fun addOrientedBox3D(
    out: MutableList<Primitive3D>,
    center: Vec3,
    axisX: Vec3,
    axisY: Vec3,
    axisZ: Vec3,
    halfX: Float,
    halfY: Float,
    halfZ: Float,
    material: SurfaceMaterial,
    sortDepthBias: Float = 0f
) {
    val ux = axisX.normalized() * halfX
    val uy = axisY.normalized() * halfY
    val uz = axisZ.normalized() * halfZ

    val v000 = center - ux - uy - uz
    val v100 = center + ux - uy - uz
    val v110 = center + ux + uy - uz
    val v010 = center - ux + uy - uz
    val v001 = center - ux - uy + uz
    val v101 = center + ux - uy + uz
    val v111 = center + ux + uy + uz
    val v011 = center - ux + uy + uz

    // 6 outward-facing faces (CCW from outside)
    out += Primitive3D.QuadFace(v001, v101, v111, v011, material, sortDepthBias = sortDepthBias) // +Z
    out += Primitive3D.QuadFace(v100, v000, v010, v110, material, sortDepthBias = sortDepthBias) // -Z
    out += Primitive3D.QuadFace(v101, v100, v110, v111, material, sortDepthBias = sortDepthBias) // +X
    out += Primitive3D.QuadFace(v000, v001, v011, v010, material, sortDepthBias = sortDepthBias) // -X
    out += Primitive3D.QuadFace(v011, v111, v110, v010, material, sortDepthBias = sortDepthBias) // +Y
    out += Primitive3D.QuadFace(v000, v100, v101, v001, material, sortDepthBias = sortDepthBias) // -Y
}
