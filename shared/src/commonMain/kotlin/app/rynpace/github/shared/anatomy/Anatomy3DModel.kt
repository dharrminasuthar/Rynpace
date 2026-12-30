package app.rynpace.github.shared.anatomy

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class MuscleZone(val label: String) {
    CHEST("Chest"),
    BACK("Back"),
    SHOULDERS("Shoulders"),
    BICEPS("Biceps"),
    TRICEPS("Triceps"),
    CORE("Core"),
    QUADS("Quads"),
    HAMSTRINGS("Hamstrings"),
    GLUTES("Glutes"),
    CALVES("Calves"),
    FULL_BODY("Full Body"),
}

data class Vec3(val x: Float, val y: Float, val z: Float)

data class ProjectedPoint(
    val x: Float,
    val y: Float,
    val depth: Float,
    val scale: Float,
)

data class BodySegment3D(
    val id: String,
    val start: Vec3,
    val end: Vec3,
    val radius: Float,
    val muscleZone: MuscleZone?,
)

/**
 * Pure-Kotlin 3D anatomical rig and perspective projection math shared by Android (Skia/Vulkan)
 * and iOS (Skiko/Metal) via Compose Multiplatform.
 */
object Anatomy3DModel {

    fun zoneFromMuscleLabel(muscle: String): MuscleZone {
        val m = muscle.lowercase()
        return when {
            "chest" in m || "pec" in m -> MuscleZone.CHEST
            "back" in m || "lat" in m || "trap" in m || "row" in m -> MuscleZone.BACK
            "shoulder" in m || "delt" in m -> MuscleZone.SHOULDERS
            "bicep" in m -> MuscleZone.BICEPS
            "tricep" in m -> MuscleZone.TRICEPS
            "core" in m || "ab" in m || "oblique" in m -> MuscleZone.CORE
            "quad" in m -> MuscleZone.QUADS
            "hamstring" in m -> MuscleZone.HAMSTRINGS
            "glute" in m || "hip" in m -> MuscleZone.GLUTES
            "cal" in m -> MuscleZone.CALVES
            else -> MuscleZone.FULL_BODY
        }
    }

    /**
     * Generates a proportional athletic 3D rig with subtle rep-phase articulation based on the
     * focused muscle group so users see real-time 3D movement without external runtime assets.
     */
    fun buildRig(activeZone: MuscleZone, repPhase: Float): List<BodySegment3D> {
        val wave = sin(repPhase * 2.0 * PI).toFloat()
        val isLower = activeZone in setOf(MuscleZone.QUADS, MuscleZone.HAMSTRINGS, MuscleZone.GLUTES, MuscleZone.CALVES)
        val isPress = activeZone in setOf(MuscleZone.CHEST, MuscleZone.SHOULDERS, MuscleZone.TRICEPS)
        val isPull = activeZone in setOf(MuscleZone.BACK, MuscleZone.BICEPS)

        val hipDrop = if (isLower) (wave * 0.5f + 0.5f) * 0.14f else 0f
        val armLift = when {
            isPress -> (wave * 0.5f + 0.5f) * 0.24f
            isPull -> (wave * 0.5f + 0.5f) * 0.16f
            else -> wave * 0.04f
        }
        val armForward = when {
            isPress -> 0.10f + armLift * 0.75f
            isPull -> 0.14f - armLift * 0.65f
            else -> 0.03f
        }

        val headTop = Vec3(0f, 0.86f - hipDrop, 0f)
        val neck = Vec3(0f, 0.66f - hipDrop, 0f)
        val chestCenter = Vec3(0f, 0.48f - hipDrop, 0.04f)
        val backCenter = Vec3(0f, 0.48f - hipDrop, -0.05f)
        val waist = Vec3(0f, 0.18f - hipDrop, 0.01f)
        val pelvis = Vec3(0f, 0.02f - hipDrop, 0f)

        val lShoulder = Vec3(-0.24f, 0.58f - hipDrop, 0f)
        val rShoulder = Vec3(0.24f, 0.58f - hipDrop, 0f)
        val lElbow = Vec3(-0.34f, 0.30f - hipDrop + armLift * 0.65f, armForward * 0.55f)
        val rElbow = Vec3(0.34f, 0.30f - hipDrop + armLift * 0.65f, armForward * 0.55f)
        val lHand = Vec3(-0.30f, 0.04f - hipDrop + armLift * 1.15f, armForward)
        val rHand = Vec3(0.30f, 0.04f - hipDrop + armLift * 1.15f, armForward)

        val lHip = Vec3(-0.13f, -0.02f - hipDrop, 0f)
        val rHip = Vec3(0.13f, -0.02f - hipDrop, 0f)
        val kneeForward = if (isLower) hipDrop * 1.1f else 0.03f
        val lKnee = Vec3(-0.15f, -0.44f - hipDrop * 0.45f, kneeForward)
        val rKnee = Vec3(0.15f, -0.44f - hipDrop * 0.45f, kneeForward)
        val lAnkle = Vec3(-0.14f, -0.88f, -0.01f)
        val rAnkle = Vec3(0.14f, -0.88f, -0.01f)

        return listOf(
            // Head & Spine
            BodySegment3D("head", neck, headTop, 0.105f, null),
            BodySegment3D("spine_upper", chestCenter, neck, 0.08f, MuscleZone.BACK),
            // Chest & Upper Back slabs
            BodySegment3D("chest_l", Vec3(-0.16f, 0.50f - hipDrop, 0.07f), chestCenter, 0.095f, MuscleZone.CHEST),
            BodySegment3D("chest_r", Vec3(0.16f, 0.50f - hipDrop, 0.07f), chestCenter, 0.095f, MuscleZone.CHEST),
            BodySegment3D("back_l", Vec3(-0.18f, 0.48f - hipDrop, -0.07f), backCenter, 0.10f, MuscleZone.BACK),
            BodySegment3D("back_r", Vec3(0.18f, 0.48f - hipDrop, -0.07f), backCenter, 0.10f, MuscleZone.BACK),
            BodySegment3D("lats_l", Vec3(-0.16f, 0.42f - hipDrop, -0.05f), Vec3(-0.10f, 0.22f - hipDrop, -0.03f), 0.08f, MuscleZone.BACK),
            BodySegment3D("lats_r", Vec3(0.16f, 0.42f - hipDrop, -0.05f), Vec3(0.10f, 0.22f - hipDrop, -0.03f), 0.08f, MuscleZone.BACK),
            // Core
            BodySegment3D("core_upper", Vec3(0f, 0.36f - hipDrop, 0.04f), waist, 0.115f, MuscleZone.CORE),
            BodySegment3D("core_lower", waist, pelvis, 0.11f, MuscleZone.CORE),
            // Shoulders
            BodySegment3D("delt_l", Vec3(-0.19f, 0.58f - hipDrop, 0f), lShoulder, 0.085f, MuscleZone.SHOULDERS),
            BodySegment3D("delt_r", Vec3(0.19f, 0.58f - hipDrop, 0f), rShoulder, 0.085f, MuscleZone.SHOULDERS),
            // Arms (front biceps + back triceps + forearms)
            BodySegment3D("bicep_l", Vec3(lShoulder.x, lShoulder.y, lShoulder.z + 0.02f), Vec3(lElbow.x, lElbow.y, lElbow.z + 0.02f), 0.062f, MuscleZone.BICEPS),
            BodySegment3D("bicep_r", Vec3(rShoulder.x, rShoulder.y, rShoulder.z + 0.02f), Vec3(rElbow.x, rElbow.y, rElbow.z + 0.02f), 0.062f, MuscleZone.BICEPS),
            BodySegment3D("tricep_l", Vec3(lShoulder.x, lShoulder.y, lShoulder.z - 0.03f), Vec3(lElbow.x, lElbow.y, lElbow.z - 0.03f), 0.058f, MuscleZone.TRICEPS),
            BodySegment3D("tricep_r", Vec3(rShoulder.x, rShoulder.y, rShoulder.z - 0.03f), Vec3(rElbow.x, rElbow.y, rElbow.z - 0.03f), 0.058f, MuscleZone.TRICEPS),
            BodySegment3D("forearm_l", lElbow, lHand, 0.046f, null),
            BodySegment3D("forearm_r", rElbow, rHand, 0.046f, null),
            // Glutes
            BodySegment3D("glute_l", Vec3(-0.11f, 0.03f - hipDrop, -0.07f), Vec3(-0.13f, -0.10f - hipDrop, -0.07f), 0.095f, MuscleZone.GLUTES),
            BodySegment3D("glute_r", Vec3(0.11f, 0.03f - hipDrop, -0.07f), Vec3(0.13f, -0.10f - hipDrop, -0.07f), 0.095f, MuscleZone.GLUTES),
            // Quads & Hamstrings
            BodySegment3D("quad_l", Vec3(lHip.x, lHip.y, lHip.z + 0.03f), Vec3(lKnee.x, lKnee.y, lKnee.z + 0.03f), 0.088f, MuscleZone.QUADS),
            BodySegment3D("quad_r", Vec3(rHip.x, rHip.y, rHip.z + 0.03f), Vec3(rKnee.x, rKnee.y, rKnee.z + 0.03f), 0.088f, MuscleZone.QUADS),
            BodySegment3D("ham_l", Vec3(lHip.x, lHip.y, lHip.z - 0.04f), Vec3(lKnee.x, lKnee.y, lKnee.z - 0.03f), 0.080f, MuscleZone.HAMSTRINGS),
            BodySegment3D("ham_r", Vec3(rHip.x, rHip.y, rHip.z - 0.04f), Vec3(rKnee.x, rKnee.y, rKnee.z - 0.03f), 0.080f, MuscleZone.HAMSTRINGS),
            // Calves
            BodySegment3D("calf_l", lKnee, lAnkle, 0.056f, MuscleZone.CALVES),
            BodySegment3D("calf_r", rKnee, rAnkle, 0.056f, MuscleZone.CALVES),
        )
    }

    fun project(
        point: Vec3,
        yawDeg: Float,
        pitchDeg: Float,
        zoom: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): ProjectedPoint {
        val yawRad = yawDeg * (PI / 180.0)
        val pitchRad = pitchDeg * (PI / 180.0)

        val cosY = cos(yawRad).toFloat()
        val sinY = sin(yawRad).toFloat()
        val rx = point.x * cosY + point.z * sinY
        val rz = -point.x * sinY + point.z * cosY

        val cosP = cos(pitchRad).toFloat()
        val sinP = sin(pitchRad).toFloat()
        val ry = point.y * cosP - rz * sinP
        val finalZ = point.y * sinP + rz * cosP

        val cameraDist = 3.2f
        val perspective = cameraDist / (cameraDist - finalZ).coerceAtLeast(0.6f)
        val baseScale = minOf(viewportWidth, viewportHeight) * 0.42f * zoom.coerceIn(0.65f, 1.8f)

        val screenX = viewportWidth * 0.5f + rx * perspective * baseScale
        val screenY = viewportHeight * 0.5f - ry * perspective * baseScale
        return ProjectedPoint(
            x = screenX,
            y = screenY,
            depth = finalZ,
            scale = perspective * baseScale,
        )
    }
}
