package app.rynpace.github.ui.workout

import androidx.compose.ui.graphics.Color
import app.rynpace.github.data.preferences.AvatarGender
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/**
 * Articulated 3D human pose + biomechanically accurate kinematics & realistic
 * gym equipment builder for all 16 CoreMetric exercise motion patterns.
 * Supports distinct Male and Female skeletal proportions & anatomical body meshes.
 */
data class HumanPose3D(
    val pelvis: Vec3,
    val waist: Vec3,
    val chest: Vec3,
    val neck: Vec3,
    val head: Vec3,
    val torsoForward: Vec3,
    val torsoRight: Vec3,
    val lShoulder: Vec3,
    val rShoulder: Vec3,
    val lElbow: Vec3,
    val rElbow: Vec3,
    val lWrist: Vec3,
    val rWrist: Vec3,
    val lHip: Vec3,
    val rHip: Vec3,
    val lKnee: Vec3,
    val rKnee: Vec3,
    val lAnkle: Vec3,
    val rAnkle: Vec3,
    val lFoot: Vec3,
    val rFoot: Vec3,
    val equipment: List<Primitive3D> = emptyList(),
    val shadowCenter: Vec3 = Vec3(0f, 0f, 0f),
    val shadowRadiusX: Float = 0.58f,
    val shadowRadiusZ: Float = 0.48f
)

data class Exercise3DSceneConfig(
    val defaultYawDeg: Float,
    val defaultPitchDeg: Float,
    val cameraTargetY: Float,
    val cameraDistance: Float = 4.20f
)

object Exercise3DKinematics {

    fun sceneConfigFor(pattern: ExerciseMotionPattern): Exercise3DSceneConfig = when (pattern) {
        ExerciseMotionPattern.SQUAT -> Exercise3DSceneConfig(defaultYawDeg = 42f, defaultPitchDeg = 14f, cameraTargetY = 0.88f)
        ExerciseMotionPattern.LEG_PRESS -> Exercise3DSceneConfig(defaultYawDeg = 55f, defaultPitchDeg = 16f, cameraTargetY = 0.72f)
        ExerciseMotionPattern.HINGE -> Exercise3DSceneConfig(defaultYawDeg = 52f, defaultPitchDeg = 12f, cameraTargetY = 0.85f)
        ExerciseMotionPattern.BENCH_PRESS -> Exercise3DSceneConfig(defaultYawDeg = 38f, defaultPitchDeg = 22f, cameraTargetY = 0.68f, cameraDistance = 4.05f)
        ExerciseMotionPattern.INCLINE_PRESS -> Exercise3DSceneConfig(defaultYawDeg = 38f, defaultPitchDeg = 18f, cameraTargetY = 0.78f, cameraDistance = 4.05f)
        ExerciseMotionPattern.CABLE_FLY -> Exercise3DSceneConfig(defaultYawDeg = 22f, defaultPitchDeg = 12f, cameraTargetY = 0.96f)
        ExerciseMotionPattern.OVERHEAD_PRESS -> Exercise3DSceneConfig(defaultYawDeg = 28f, defaultPitchDeg = 12f, cameraTargetY = 1.02f, cameraDistance = 4.45f)
        ExerciseMotionPattern.ROW -> Exercise3DSceneConfig(defaultYawDeg = 56f, defaultPitchDeg = 16f, cameraTargetY = 0.82f)
        ExerciseMotionPattern.FACE_PULL -> Exercise3DSceneConfig(defaultYawDeg = 128f, defaultPitchDeg = 14f, cameraTargetY = 1.05f, cameraDistance = 4.25f)
        ExerciseMotionPattern.PULL_UP -> Exercise3DSceneConfig(defaultYawDeg = 152f, defaultPitchDeg = 12f, cameraTargetY = 1.08f, cameraDistance = 4.45f)
        ExerciseMotionPattern.LAT_PULLDOWN -> Exercise3DSceneConfig(defaultYawDeg = 148f, defaultPitchDeg = 14f, cameraTargetY = 0.95f, cameraDistance = 4.35f)
        ExerciseMotionPattern.CURL -> Exercise3DSceneConfig(defaultYawDeg = 34f, defaultPitchDeg = 12f, cameraTargetY = 0.95f)
        ExerciseMotionPattern.PUSHDOWN -> Exercise3DSceneConfig(defaultYawDeg = 138f, defaultPitchDeg = 14f, cameraTargetY = 0.95f)
        ExerciseMotionPattern.OVERHEAD_TRICEP_EXTENSION -> Exercise3DSceneConfig(defaultYawDeg = 132f, defaultPitchDeg = 14f, cameraTargetY = 1.12f, cameraDistance = 4.40f)
        ExerciseMotionPattern.LATERAL_RAISE -> Exercise3DSceneConfig(defaultYawDeg = 24f, defaultPitchDeg = 12f, cameraTargetY = 0.96f)
        ExerciseMotionPattern.LUNGE -> Exercise3DSceneConfig(defaultYawDeg = 54f, defaultPitchDeg = 14f, cameraTargetY = 0.85f)
        ExerciseMotionPattern.CORE -> Exercise3DSceneConfig(defaultYawDeg = 42f, defaultPitchDeg = 12f, cameraTargetY = 1.02f, cameraDistance = 4.40f)
        ExerciseMotionPattern.PLANK -> Exercise3DSceneConfig(defaultYawDeg = 48f, defaultPitchDeg = 20f, cameraTargetY = 0.36f, cameraDistance = 3.90f)
    }

    fun repPhaseLabel(pattern: ExerciseMotionPattern, phase: Float, isReversing: Boolean): String {
        if (pattern == ExerciseMotionPattern.PLANK) {
            return if (phase > 0.5f) "ISOMETRIC BRACE" else "CORE ENGAGEMENT"
        }
        return when {
            phase > 0.82f -> "PEAK CONTRACTION"
            !isReversing -> "CONCENTRIC • ACTIVE"
            else -> "ECCENTRIC • CONTROL"
        }
    }

    /**
     * Generates the full sculpted 3D anatomical human mesh (Male or Female) +
     * realistic gym equipment for the given exercise & rep phase (0f..1f).
     */
    fun buildScenePrimitives(
        pattern: ExerciseMotionPattern,
        phase: Float,
        primaryZones: List<MuscleZone>,
        secondaryZones: List<MuscleZone>,
        gender: AvatarGender = AvatarGender.MALE
    ): Pair<HumanPose3D, List<Primitive3D>> {
        val p = phase.coerceIn(0f, 1f)
        val pose = computePose(pattern, p, gender)
        val contractionPulse = (0.35f + 0.65f * sin(p * PI.toFloat()).coerceAtLeast(p * 0.85f)).coerceIn(0f, 1f)

        val primitives = ArrayList<Primitive3D>(820)
        primitives.addAll(pose.equipment)
        primitives.addAll(
            Exercise3DAnatomyMesh.buildAnatomicalBodyMesh(
                pose = pose,
                gender = gender,
                primaryZones = primaryZones.toSet(),
                secondaryZones = secondaryZones.toSet(),
                pulse = contractionPulse
            )
        )
        return pose to primitives
    }

    /**
     * Generates a neutral athletic standing A-pose 3D human mesh for side-by-side
     * Front (0 deg) and Back (180 deg) anatomical muscle inspection.
     */
    fun buildNeutralAnatomyPrimitives(
        primaryZones: List<MuscleZone>,
        secondaryZones: List<MuscleZone>,
        pulse: Float,
        gender: AvatarGender = AvatarGender.MALE
    ): Pair<HumanPose3D, List<Primitive3D>> {
        val isFemale = gender == AvatarGender.FEMALE
        val shX = if (isFemale) 0.175f else 0.212f
        val hipX = if (isFemale) 0.118f else 0.105f
        val pose = HumanPose3D(
            pelvis = Vec3(0f, 0.90f, 0f),
            waist = Vec3(0f, 1.08f, 0f),
            chest = Vec3(0f, 1.32f, 0f),
            neck = Vec3(0f, 1.44f, 0f),
            head = Vec3(0f, 1.57f, 0f),
            torsoForward = Vec3(0f, 0f, 1f),
            torsoRight = Vec3(1f, 0f, 0f),
            lShoulder = Vec3(-shX, 1.34f, 0f),
            rShoulder = Vec3(shX, 1.34f, 0f),
            lElbow = Vec3(-(shX + 0.09f), 1.07f, 0.01f),
            rElbow = Vec3(shX + 0.09f, 1.07f, 0.01f),
            lWrist = Vec3(-(shX + 0.16f), 0.82f, 0.04f),
            rWrist = Vec3(shX + 0.16f, 0.82f, 0.04f),
            lHip = Vec3(-hipX, 0.90f, 0f),
            rHip = Vec3(hipX, 0.90f, 0f),
            lKnee = Vec3(-(hipX + 0.02f), 0.49f, 0.02f),
            rKnee = Vec3(hipX + 0.02f, 0.49f, 0.02f),
            lAnkle = Vec3(-(hipX + 0.03f), 0.08f, 0f),
            rAnkle = Vec3(hipX + 0.03f, 0.08f, 0f),
            lFoot = Vec3(-(hipX + 0.04f), 0.03f, 0.16f),
            rFoot = Vec3(hipX + 0.04f, 0.03f, 0.16f),
            equipment = emptyList(),
            shadowCenter = Vec3(0f, 0f, 0f),
            shadowRadiusX = 0.46f,
            shadowRadiusZ = 0.36f
        )
        val primitives = Exercise3DAnatomyMesh.buildAnatomicalBodyMesh(
            pose = pose,
            gender = gender,
            primaryZones = primaryZones.toSet(),
            secondaryZones = secondaryZones.toSet(),
            pulse = pulse.coerceIn(0f, 1f)
        )
        return pose to primitives
    }

    private fun solveTwoBoneIK(
        root: Vec3,
        target: Vec3,
        len1: Float,
        len2: Float,
        poleHint: Vec3
    ): Vec3 {
        val diff = target - root
        val rawDist = diff.length().coerceAtLeast(0.01f)
        val clampedDist = rawDist.coerceIn(kotlin.math.abs(len1 - len2) + 0.02f, len1 + len2 - 0.01f)
        val dir = diff * (1f / rawDist)

        val cosAngle = ((len1 * len1 + clampedDist * clampedDist - len2 * len2) / (2f * len1 * clampedDist))
            .coerceIn(-1f, 1f)
        val angle = acos(cosAngle)

        val poleProj = poleHint - dir * poleHint.dot(dir)
        val bendDir = if (poleProj.length() > 1e-4f) poleProj.normalized() else Vec3(0f, 0f, 1f)

        return root + dir * (cos(angle) * len1) + bendDir * (sin(angle) * len1)
    }

    private fun addOlympicBarbell(
        out: MutableList<Primitive3D>,
        leftHand: Vec3,
        rightHand: Vec3,
        barHalfWidth: Float = 0.78f,
        plateRadius: Float = 0.19f,
        ghostOffset: Vec3? = null
    ) {
        val center = Vec3.midpoint(leftHand, rightHand)
        val axis = (rightHand - leftHand).let { if (it.length() > 0.05f) it.normalized() else Vec3(1f, 0f, 0f) }
        val leftEnd = center - axis * barHalfWidth
        val rightEnd = center + axis * barHalfWidth
        val leftPlate = center - axis * (barHalfWidth * 0.76f)
        val rightPlate = center + axis * (barHalfWidth * 0.76f)

        // Subtle translucent ghost plates showing start/peak range-of-motion (FitnessProgrammer style)
        if (ghostOffset != null) {
            out += Primitive3D.WeightPlate3D(
                center = leftPlate + ghostOffset,
                axis = axis,
                radius = plateRadius,
                isGhost = true,
                sortDepthBias = -0.25f
            )
            out += Primitive3D.WeightPlate3D(
                center = rightPlate + ghostOffset,
                axis = axis,
                radius = plateRadius,
                isGhost = true,
                sortDepthBias = -0.25f
            )
        }

        // Olympic steel shaft
        out += Primitive3D.EquipmentRod(
            a = leftEnd,
            b = rightEnd,
            radius = 0.016f,
            baseColor = StudioColors3D.SteelMid,
            highlightColor = StudioColors3D.SteelLight
        )
        // Realistic thin matte-black 3D bumper plates
        out += Primitive3D.WeightPlate3D(center = leftPlate, axis = axis, radius = plateRadius)
        out += Primitive3D.WeightPlate3D(center = rightPlate, axis = axis, radius = plateRadius)
    }

    private fun addRealisticDumbbell(
        out: MutableList<Primitive3D>,
        hand: Vec3,
        axis: Vec3 = Vec3(1f, 0f, 0f)
    ) {
        val dir = axis.normalized()
        val pA = hand - dir * 0.09f
        val pB = hand + dir * 0.09f
        out += Primitive3D.EquipmentRod(pA, pB, 0.014f, StudioColors3D.SteelMid, StudioColors3D.SteelLight)
        out += Primitive3D.WeightPlate3D(center = pA, axis = dir, radius = 0.068f, thickness = 0.036f)
        out += Primitive3D.WeightPlate3D(center = pB, axis = dir, radius = 0.068f, thickness = 0.036f)
    }

    private fun addBenchPressRackFrame(
        out: MutableList<Primitive3D>,
        uprightZ: Float,
        topY: Float
    ) {
        val xHalf = 0.50f
        // Satin-white upright steel beams (just like FitnessProgrammer / GymVisual benches!)
        for (sign in floatArrayOf(-1f, 1f)) {
            val ux = sign * xHalf
            // Vertical main rack post
            addOrientedBox3D(
                out = out,
                center = Vec3(ux, topY * 0.5f, uprightZ),
                axisX = Vec3(1f, 0f, 0f),
                axisY = Vec3(0f, 1f, 0f),
                axisZ = Vec3(0f, 0f, 1f),
                halfX = 0.024f,
                halfY = topY * 0.5f,
                halfZ = 0.026f,
                material = SurfaceMaterial.EQUIPMENT_FRAME_LIGHT,
                sortDepthBias = -0.04f
            )
            // Angled rear stabilizing strut
            out += Primitive3D.EquipmentRod(
                a = Vec3(ux, topY * 0.84f, uprightZ),
                b = Vec3(ux, 0.03f, uprightZ - 0.36f),
                radius = 0.020f,
                baseColor = StudioColors3D.FrameLightMid,
                highlightColor = StudioColors3D.FrameLightHighlight
            )
            // Floor base runner
            out += Primitive3D.EquipmentRod(
                a = Vec3(ux, 0.025f, uprightZ - 0.38f),
                b = Vec3(ux, 0.025f, uprightZ + 0.34f),
                radius = 0.022f,
                baseColor = StudioColors3D.FrameLightMid,
                highlightColor = StudioColors3D.FrameLightHighlight
            )
            // Matte-black J-hook bar catchers
            addOrientedBox3D(
                out = out,
                center = Vec3(ux, topY * 0.72f, uprightZ + 0.04f),
                axisX = Vec3(1f, 0f, 0f),
                axisY = Vec3(0f, 1f, 0f),
                axisZ = Vec3(0f, 0f, 1f),
                halfX = 0.018f,
                halfY = 0.038f,
                halfZ = 0.024f,
                material = SurfaceMaterial.EQUIPMENT_LEATHER
            )
        }
        // Rear horizontal tie beam connecting left & right uprights
        out += Primitive3D.EquipmentRod(
            a = Vec3(-xHalf, 0.14f, uprightZ - 0.20f),
            b = Vec3(xHalf, 0.14f, uprightZ - 0.20f),
            radius = 0.020f,
            baseColor = StudioColors3D.FrameLightMid,
            highlightColor = StudioColors3D.FrameLightHighlight
        )
    }

    private fun computePose(pattern: ExerciseMotionPattern, p: Float, gender: AvatarGender): HumanPose3D {
        val equip = ArrayList<Primitive3D>(48)
        val isFemale = gender == AvatarGender.FEMALE
        val shX = if (isFemale) 0.174f else 0.206f
        val hipX = if (isFemale) 0.118f else 0.106f
        val upperArm = if (isFemale) 0.275f else 0.292f
        val foreArm = if (isFemale) 0.255f else 0.272f
        val thighLen = 0.42f
        val shinLen = 0.41f

        return when (pattern) {
            ExerciseMotionPattern.SQUAT -> {
                val lAnkle = Vec3(-0.17f, 0.07f, 0.0f)
                val rAnkle = Vec3(0.17f, 0.07f, 0.0f)
                val lFoot = Vec3(-0.19f, 0.03f, 0.16f)
                val rFoot = Vec3(0.19f, 0.03f, 0.16f)

                val hipY = 0.89f - 0.36f * p
                val hipZ = -0.02f - 0.24f * p
                val pelvis = Vec3(0f, hipY, hipZ)
                val lHip = Vec3(-hipX, hipY, hipZ)
                val rHip = Vec3(hipX, hipY, hipZ)

                val leanRad = 0.08f + 0.44f * p
                val torsoUp = Vec3(0f, cos(leanRad), sin(leanRad)).normalized()
                val torsoForward = Vec3(0f, -sin(leanRad), cos(leanRad)).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.42f
                val neck = pelvis + torsoUp * 0.54f
                val head = pelvis + torsoUp * 0.67f + torsoForward * 0.02f

                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX

                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(-0.22f, 0.2f, 1.0f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0.22f, 0.2f, 1.0f))

                val barCenter = neck - torsoForward * 0.07f + Vec3(0f, 0.01f, 0f)
                val lWrist = barCenter - torsoRight * (shX + 0.14f)
                val rWrist = barCenter + torsoRight * (shX + 0.14f)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.4f, -0.8f, -0.5f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.4f, -0.8f, -0.5f))

                addOlympicBarbell(
                    equip, lWrist, rWrist,
                    barHalfWidth = 0.80f,
                    plateRadius = 0.20f,
                    ghostOffset = Vec3(0f, (0.34f * p), 0f)
                )

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowCenter = Vec3(0f, 0f, -0.05f * p)
                )
            }

            ExerciseMotionPattern.LEG_PRESS -> {
                val seatBackBottom = Vec3(0f, 0.36f, -0.22f)
                val seatBackTop = Vec3(0f, 0.86f, -0.52f)
                val torsoUp = (seatBackTop - seatBackBottom).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)
                val torsoForward = torsoRight.cross(torsoUp).normalized()

                // Padded leather backrest + light steel sled frame
                addOrientedBox3D(
                    equip,
                    center = Vec3.midpoint(seatBackBottom, seatBackTop) - torsoForward * 0.03f,
                    axisX = torsoRight,
                    axisY = torsoUp,
                    axisZ = torsoForward,
                    halfX = 0.20f, halfY = 0.32f, halfZ = 0.035f,
                    material = SurfaceMaterial.EQUIPMENT_LEATHER
                )
                equip += Primitive3D.EquipmentRod(Vec3(-0.20f, 0.35f, -0.22f), Vec3(-0.20f, 0f, -0.22f), 0.024f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0.20f, 0.35f, -0.22f), Vec3(0.20f, 0f, -0.22f), 0.024f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(-0.26f, 0.25f, -0.10f), Vec3(-0.26f, 1.35f, 0.82f), 0.022f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0.26f, 0.25f, -0.10f), Vec3(0.26f, 1.35f, 0.82f), 0.022f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                val pelvis = seatBackBottom + torsoForward * 0.11f + torsoUp * 0.05f
                val waist = pelvis + torsoUp * 0.17f
                val chest = pelvis + torsoUp * 0.40f
                val neck = pelvis + torsoUp * 0.52f
                val head = pelvis + torsoUp * 0.65f

                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX
                val lWrist = pelvis - torsoRight * 0.24f + Vec3(0f, 0.04f, 0.14f)
                val rWrist = pelvis + torsoRight * 0.24f + Vec3(0f, 0.04f, 0.14f)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.5f, -0.6f, -0.2f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.5f, -0.6f, -0.2f))

                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val sledDist = 0.42f + 0.36f * p
                val railDir = Vec3(0f, 0.72f, 0.69f).normalized()
                val sledCenter = pelvis + railDir * sledDist + Vec3(0f, 0.12f, 0.12f)
                val lAnkle = sledCenter + Vec3(-0.15f, -0.04f, -0.03f)
                val rAnkle = sledCenter + Vec3(0.15f, -0.04f, -0.03f)
                val lFoot = lAnkle + Vec3(0f, 0.12f, 0.03f)
                val rFoot = rAnkle + Vec3(0f, 0.12f, 0.03f)

                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(-0.15f, 0.85f, -0.35f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0.15f, 0.85f, -0.35f))

                addOrientedBox3D(
                    equip,
                    center = sledCenter + Vec3(0f, 0.06f, 0.05f),
                    axisX = Vec3(1f, 0f, 0f),
                    axisY = Vec3(0f, 0.92f, -0.38f).normalized(),
                    axisZ = Vec3(0f, 0.38f, 0.92f).normalized(),
                    halfX = 0.28f, halfY = 0.18f, halfZ = 0.025f,
                    material = SurfaceMaterial.EQUIPMENT_STEEL
                )
                equip += Primitive3D.WeightPlate3D(sledCenter + Vec3(-0.34f, 0.08f, 0.04f), Vec3(1f, 0f, 0f), 0.17f)
                equip += Primitive3D.WeightPlate3D(sledCenter + Vec3(0.34f, 0.08f, 0.04f), Vec3(1f, 0f, 0f), 0.17f)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowCenter = Vec3(0f, 0f, 0f), shadowRadiusX = 0.65f
                )
            }

            ExerciseMotionPattern.HINGE -> {
                val lAnkle = Vec3(-0.14f, 0.07f, 0.0f)
                val rAnkle = Vec3(0.14f, 0.07f, 0.0f)
                val lFoot = Vec3(-0.14f, 0.03f, 0.16f)
                val rFoot = Vec3(0.14f, 0.03f, 0.16f)

                val hingeAmount = 1f - p
                val hipY = 0.90f - 0.16f * hingeAmount
                val hipZ = -0.01f - 0.26f * hingeAmount
                val pelvis = Vec3(0f, hipY, hipZ)
                val lHip = Vec3(-hipX, hipY, hipZ)
                val rHip = Vec3(hipX, hipY, hipZ)

                val leanRad = 0.05f + 1.12f * hingeAmount
                val torsoUp = Vec3(0f, cos(leanRad), sin(leanRad)).normalized()
                val torsoForward = Vec3(0f, -sin(leanRad), cos(leanRad)).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.43f
                val neck = pelvis + torsoUp * 0.55f
                val head = pelvis + torsoUp * 0.68f

                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX

                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(-0.08f, 0.15f, 1.0f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0.08f, 0.15f, 1.0f))

                val barZ = 0.14f + 0.05f * hingeAmount
                val barY = (lShoulder.y - (upperArm + foreArm) * 0.94f).coerceAtLeast(0.24f)
                val lWrist = Vec3(-(shX + 0.02f), barY, barZ)
                val rWrist = Vec3(shX + 0.02f, barY, barZ)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.2f, 0.1f, -0.6f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.2f, 0.1f, -0.6f))

                addOlympicBarbell(equip, lWrist, rWrist, barHalfWidth = 0.80f, plateRadius = 0.21f)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowCenter = Vec3(0f, 0f, 0.04f)
                )
            }

            ExerciseMotionPattern.BENCH_PRESS -> {
                val benchY = 0.44f
                // Realistic flat Olympic bench with satin-white rack & black leather cushion (matching reference!)
                addBenchPressRackFrame(equip, uprightZ = -0.34f, topY = 1.24f)
                addOrientedBox3D(
                    equip,
                    center = Vec3(0f, benchY - 0.028f, -0.02f),
                    axisX = Vec3(1f, 0f, 0f),
                    axisY = Vec3(0f, 1f, 0f),
                    axisZ = Vec3(0f, 0f, 1f),
                    halfX = 0.16f, halfY = 0.032f, halfZ = 0.58f,
                    material = SurfaceMaterial.EQUIPMENT_LEATHER,
                    sortDepthBias = -0.06f
                )
                equip += Primitive3D.EquipmentRod(Vec3(0f, benchY - 0.04f, 0.42f), Vec3(0f, 0.02f, 0.42f), 0.026f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0f, benchY - 0.04f, -0.42f), Vec3(0f, 0.02f, -0.42f), 0.026f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(-0.22f, 0.02f, 0.42f), Vec3(0.22f, 0.02f, 0.42f), 0.022f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                // Supine athlete lying along Z (head toward -Z, feet planted toward +Z)
                val torsoUp = Vec3(0f, 0f, -1f)
                val torsoForward = Vec3(0f, 1f, 0f)
                val torsoRight = Vec3(-1f, 0f, 0f)

                val bodyY = benchY + 0.11f
                val pelvis = Vec3(0f, bodyY, 0.24f)
                val waist = Vec3(0f, bodyY + 0.02f, 0.06f)
                val chest = Vec3(0f, bodyY + 0.03f, -0.18f)
                val neck = Vec3(0f, bodyY + 0.01f, -0.32f)
                val head = Vec3(0f, bodyY + 0.02f, -0.45f)

                // Note: supine athlete's left shoulder is at +X when head points -Z, or mirror symmetrically:
                val lShoulder = chest + Vec3(-shX, -0.02f, 0f)
                val rShoulder = chest + Vec3(shX, -0.02f, 0f)

                val lHip = pelvis + Vec3(-hipX, -0.01f, 0f)
                val rHip = pelvis + Vec3(hipX, -0.01f, 0f)
                val lAnkle = Vec3(-0.20f, 0.07f, 0.64f)
                val rAnkle = Vec3(0.20f, 0.07f, 0.64f)
                val lFoot = Vec3(-0.22f, 0.03f, 0.78f)
                val rFoot = Vec3(0.22f, 0.03f, 0.78f)
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(-0.2f, 1.0f, 0.35f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0.2f, 1.0f, 0.35f))

                val barY = chest.y + 0.15f + 0.37f * p
                val barZ = chest.z + 0.05f - 0.06f * p
                val gripX = shX + 0.14f
                val lWrist = Vec3(-gripX, barY, barZ)
                val rWrist = Vec3(gripX, barY, barZ)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.9f, -0.45f, 0.45f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.9f, -0.45f, 0.45f))

                addOlympicBarbell(
                    equip, lWrist, rWrist,
                    barHalfWidth = 0.80f,
                    plateRadius = 0.19f,
                    ghostOffset = Vec3(0f, (0.37f * (1f - p)), -0.05f * (1f - p))
                )

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowCenter = Vec3(0f, 0f, 0.06f), shadowRadiusX = 0.62f, shadowRadiusZ = 0.72f
                )
            }

            ExerciseMotionPattern.INCLINE_PRESS -> {
                val seatY = 0.42f
                val backStart = Vec3(0f, seatY, 0.02f)
                val backEnd = Vec3(0f, seatY + 0.46f, -0.52f)
                val torsoUp = (backEnd - backStart).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)
                val torsoForward = torsoRight.cross(torsoUp).normalized()

                // Realistic Olympic incline bench + rack uprights (matches reference video & image 2!)
                addBenchPressRackFrame(equip, uprightZ = -0.34f, topY = 1.48f)
                addOrientedBox3D(
                    equip,
                    center = Vec3.midpoint(backStart, backEnd) - torsoForward * 0.03f,
                    axisX = torsoRight,
                    axisY = torsoUp,
                    axisZ = torsoForward,
                    halfX = 0.155f, halfY = 0.36f, halfZ = 0.032f,
                    material = SurfaceMaterial.EQUIPMENT_LEATHER,
                    sortDepthBias = -0.05f
                )
                equip += Primitive3D.EquipmentRod(Vec3(0f, seatY, 0.02f), Vec3(0f, 0f, 0.02f), 0.026f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0f, seatY + 0.25f, -0.30f), Vec3(0f, 0f, -0.35f), 0.024f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                val pelvis = backStart + torsoForward * 0.10f + Vec3(0f, 0.02f, 0.08f)
                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.42f
                val neck = pelvis + torsoUp * 0.54f
                val head = pelvis + torsoUp * 0.67f

                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX

                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val lAnkle = Vec3(-0.19f, 0.07f, 0.54f)
                val rAnkle = Vec3(0.19f, 0.07f, 0.54f)
                val lFoot = Vec3(-0.21f, 0.03f, 0.68f)
                val rFoot = Vec3(0.21f, 0.03f, 0.68f)
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(-0.15f, 1.0f, 0.4f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0.15f, 1.0f, 0.4f))

                val spreadX = shX + 0.13f - 0.11f * p
                val pressY = chest.y + 0.09f + 0.40f * p
                val pressZ = chest.z + 0.14f + 0.03f * p
                val lWrist = Vec3(-spreadX, pressY, pressZ)
                val rWrist = Vec3(spreadX, pressY, pressZ)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.85f, -0.55f, 0.2f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.85f, -0.55f, 0.2f))

                addRealisticDumbbell(equip, lWrist, Vec3(1f, 0f, 0.15f))
                addRealisticDumbbell(equip, rWrist, Vec3(1f, 0f, -0.15f))

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowCenter = Vec3(0f, 0f, 0.08f), shadowRadiusZ = 0.66f
                )
            }

            ExerciseMotionPattern.CABLE_FLY -> {
                equip += Primitive3D.EquipmentRod(Vec3(-0.84f, 0f, -0.25f), Vec3(-0.84f, 1.68f, -0.25f), 0.030f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0.84f, 0f, -0.25f), Vec3(0.84f, 1.68f, -0.25f), 0.030f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                val lAnkle = Vec3(-0.15f, 0.07f, 0.16f)
                val rAnkle = Vec3(0.15f, 0.07f, -0.18f)
                val lFoot = Vec3(-0.15f, 0.03f, 0.31f)
                val rFoot = Vec3(0.15f, 0.03f, -0.03f)
                val pelvis = Vec3(0f, 0.88f, 0.02f)
                val torsoUp = Vec3(0f, 0.96f, 0.26f).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)
                val torsoForward = Vec3(0f, -0.26f, 0.96f).normalized()

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.42f
                val neck = pelvis + torsoUp * 0.54f
                val head = pelvis + torsoUp * 0.67f
                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX
                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(-0.1f, 0.2f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0.1f, 0.2f, 1f))

                val sweepAngle = 0.08f + p * 1.25f
                val reach = 0.45f
                val lWrist = lShoulder + Vec3(-cos(sweepAngle) * reach, -0.08f * p, sin(sweepAngle) * reach)
                val rWrist = rShoulder + Vec3(cos(sweepAngle) * reach, -0.08f * p, sin(sweepAngle) * reach)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.8f, -0.2f, -0.4f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.8f, -0.2f, -0.4f))

                equip += Primitive3D.EquipmentRod(Vec3(-0.84f, 1.38f, -0.25f), lWrist, 0.007f, StudioColors3D.SteelLight, Color.White)
                equip += Primitive3D.EquipmentRod(Vec3(0.84f, 1.38f, -0.25f), rWrist, 0.007f, StudioColors3D.SteelLight, Color.White)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.OVERHEAD_PRESS -> {
                val lAnkle = Vec3(-0.15f, 0.07f, 0f)
                val rAnkle = Vec3(0.15f, 0.07f, 0f)
                val lFoot = Vec3(-0.16f, 0.03f, 0.16f)
                val rFoot = Vec3(0.16f, 0.03f, 0.16f)
                val pelvis = Vec3(0f, 0.90f, 0f)
                val waist = Vec3(0f, 1.08f, 0f)
                val chest = Vec3(0f, 1.32f, 0f)
                val neck = Vec3(0f, 1.44f, 0f)
                val head = Vec3(0f, 1.57f, -0.04f * (1f - p))
                val torsoForward = Vec3(0f, 0f, 1f)
                val torsoRight = Vec3(1f, 0f, 0f)

                val lShoulder = Vec3(-shX, 1.34f, 0f)
                val rShoulder = Vec3(shX, 1.34f, 0f)
                val lHip = Vec3(-hipX, 0.90f, 0f)
                val rHip = Vec3(hipX, 0.90f, 0f)
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))

                val barY = 1.37f + 0.44f * p
                val barZ = 0.16f - 0.14f * p
                val lWrist = Vec3(-(shX + 0.09f), barY, barZ)
                val rWrist = Vec3(shX + 0.09f, barY, barZ)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.45f, -0.4f, 0.85f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.45f, -0.4f, 0.85f))

                addOlympicBarbell(
                    equip, lWrist, rWrist,
                    barHalfWidth = 0.74f,
                    plateRadius = 0.17f,
                    ghostOffset = Vec3(0f, 0.44f * (1f - p), -0.14f * (1f - p))
                )

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.ROW -> {
                val lAnkle = Vec3(-0.15f, 0.07f, 0f)
                val rAnkle = Vec3(0.15f, 0.07f, 0f)
                val lFoot = Vec3(-0.16f, 0.03f, 0.16f)
                val rFoot = Vec3(0.16f, 0.03f, 0.16f)

                val pelvis = Vec3(0f, 0.80f, -0.18f)
                val lHip = Vec3(-hipX, 0.80f, -0.18f)
                val rHip = Vec3(hipX, 0.80f, -0.18f)
                val leanRad = 0.88f
                val torsoUp = Vec3(0f, cos(leanRad), sin(leanRad)).normalized()
                val torsoForward = Vec3(0f, -sin(leanRad), cos(leanRad)).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.43f
                val neck = pelvis + torsoUp * 0.55f
                val head = pelvis + torsoUp * 0.68f
                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX

                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.2f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.2f, 1f))

                val barY = 0.56f + 0.34f * p
                val barZ = 0.26f - 0.14f * p
                val lWrist = Vec3(-(shX + 0.08f), barY, barZ)
                val rWrist = Vec3(shX + 0.08f, barY, barZ)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.45f, 0.85f, -0.65f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.45f, 0.85f, -0.65f))

                addOlympicBarbell(equip, lWrist, rWrist, barHalfWidth = 0.74f, plateRadius = 0.18f)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.FACE_PULL -> {
                // High cable tower in front (+Z) at face/forehead height; standing split stance pulling rope to temples
                equip += Primitive3D.EquipmentRod(Vec3(0f, 0f, 0.72f), Vec3(0f, 1.82f, 0.72f), 0.032f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                val pulley = Vec3(0f, 1.50f, 0.64f)

                val lAnkle = Vec3(-0.14f, 0.07f, -0.06f)
                val rAnkle = Vec3(0.14f, 0.07f, 0.08f)
                val lFoot = Vec3(-0.15f, 0.03f, 0.10f)
                val rFoot = Vec3(0.15f, 0.03f, 0.24f)
                val pelvis = Vec3(0f, 0.89f, -0.04f)
                val torsoUp = Vec3(0f, 0.98f, -0.14f).normalized()
                val torsoForward = Vec3(0f, 0.14f, 0.98f).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.42f
                val neck = pelvis + torsoUp * 0.54f
                val head = pelvis + torsoUp * 0.67f
                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX
                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.12f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.12f, 1f))

                // Hands travel from extended forward near pulley back toward temples with external rotation
                val handZ = 0.50f - 0.36f * p
                val handX = 0.08f + 0.19f * p
                val handY = 1.44f + 0.08f * p
                val lWrist = Vec3(-handX, handY, handZ)
                val rWrist = Vec3(handX, handY, handZ)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.95f, 0.25f, -0.20f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.95f, 0.25f, -0.20f))
                val ropeKnot = Vec3(0f, handY - 0.02f, handZ + 0.10f)

                equip += Primitive3D.EquipmentRod(pulley, ropeKnot, 0.007f, StudioColors3D.SteelLight, Color.White)
                equip += Primitive3D.EquipmentRod(ropeKnot, lWrist, 0.014f, Color(0xFF1E293B), Color(0xFF64748B))
                equip += Primitive3D.EquipmentRod(ropeKnot, rWrist, 0.014f, Color(0xFF1E293B), Color(0xFF64748B))

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.PULL_UP -> {
                val barY = 1.88f
                equip += Primitive3D.EquipmentRod(Vec3(-0.62f, barY, 0f), Vec3(0.62f, barY, 0f), 0.024f, StudioColors3D.SteelDark, StudioColors3D.SteelLight)
                equip += Primitive3D.EquipmentRod(Vec3(-0.62f, barY, 0f), Vec3(-0.62f, 0f, -0.18f), 0.026f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0.62f, barY, 0f), Vec3(0.62f, 0f, -0.18f), 0.026f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                val lift = 0.36f * p
                val chestY = 1.24f + lift
                val torsoForward = Vec3(0f, 0.12f * p, 1f).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)
                val chest = Vec3(0f, chestY, -0.02f + 0.04f * p)
                val neck = chest + Vec3(0f, 0.12f, 0f)
                val head = chest + Vec3(0f, 0.25f, 0.01f)
                val waist = chest - Vec3(0f, 0.24f, 0.02f)
                val pelvis = chest - Vec3(0f, 0.42f, 0.03f)

                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX
                val lWrist = Vec3(-(shX + 0.14f), barY, 0f)
                val rWrist = Vec3(shX + 0.14f, barY, 0f)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.9f, -0.35f, 0.2f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.9f, -0.35f, 0.2f))

                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val lKnee = lHip + Vec3(-0.02f, -0.36f, 0.08f)
                val rKnee = rHip + Vec3(0.02f, -0.36f, 0.08f)
                val lAnkle = lKnee + Vec3(0.04f, -0.32f, -0.20f)
                val rAnkle = rKnee + Vec3(-0.04f, -0.32f, -0.20f)
                val lFoot = lAnkle + Vec3(0f, -0.06f, -0.10f)
                val rFoot = rAnkle + Vec3(0f, -0.06f, -0.10f)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowRadiusX = 0.42f
                )
            }

            ExerciseMotionPattern.LAT_PULLDOWN -> {
                val seatY = 0.46f
                addOrientedBox3D(
                    equip,
                    center = Vec3(0f, seatY - 0.02f, 0f),
                    axisX = Vec3(1f, 0f, 0f), axisY = Vec3(0f, 1f, 0f), axisZ = Vec3(0f, 0f, 1f),
                    halfX = 0.17f, halfY = 0.03f, halfZ = 0.18f,
                    material = SurfaceMaterial.EQUIPMENT_LEATHER
                )
                equip += Primitive3D.EquipmentRod(Vec3(0f, seatY, 0f), Vec3(0f, 0f, 0f), 0.028f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0f, 0f, 0.48f), Vec3(0f, 1.92f, 0.48f), 0.032f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0f, 1.92f, 0.48f), Vec3(0f, 1.92f, 0.08f), 0.024f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                val pelvis = Vec3(0f, seatY + 0.10f, 0f)
                val torsoUp = Vec3(0f, 0.96f, -0.22f).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)
                val torsoForward = Vec3(0f, 0.22f, 0.96f).normalized()

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.42f
                val neck = pelvis + torsoUp * 0.54f
                val head = pelvis + torsoUp * 0.67f
                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX

                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val lAnkle = Vec3(-0.14f, 0.07f, 0.34f)
                val rAnkle = Vec3(0.14f, 0.07f, 0.34f)
                val lFoot = Vec3(-0.14f, 0.03f, 0.49f)
                val rFoot = Vec3(0.14f, 0.03f, 0.49f)
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.6f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.6f, 1f))

                val barY = 1.56f - 0.50f * p
                val barZ = 0.08f + 0.10f * p
                val lWrist = Vec3(-(shX + 0.19f), barY, barZ)
                val rWrist = Vec3(shX + 0.19f, barY, barZ)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.9f, -0.5f, -0.2f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.9f, -0.5f, -0.2f))

                equip += Primitive3D.EquipmentRod(Vec3(0f, 1.92f, 0.08f), Vec3(0f, barY, barZ), 0.007f, StudioColors3D.SteelLight, Color.White)
                equip += Primitive3D.EquipmentRod(lWrist + Vec3(-0.08f, -0.02f, 0f), rWrist + Vec3(0.08f, -0.02f, 0f), 0.018f, StudioColors3D.SteelMid, StudioColors3D.SteelLight)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.CURL -> {
                val lAnkle = Vec3(-0.14f, 0.07f, 0f)
                val rAnkle = Vec3(0.14f, 0.07f, 0f)
                val lFoot = Vec3(-0.15f, 0.03f, 0.16f)
                val rFoot = Vec3(0.15f, 0.03f, 0.16f)
                val pelvis = Vec3(0f, 0.90f, 0f)
                val waist = Vec3(0f, 1.08f, 0f)
                val chest = Vec3(0f, 1.32f, 0f)
                val neck = Vec3(0f, 1.44f, 0f)
                val head = Vec3(0f, 1.57f, 0f)
                val torsoForward = Vec3(0f, 0f, 1f)
                val torsoRight = Vec3(1f, 0f, 0f)

                val lShoulder = Vec3(-shX, 1.33f, 0f)
                val rShoulder = Vec3(shX, 1.33f, 0f)
                val lHip = Vec3(-hipX, 0.90f, 0f)
                val rHip = Vec3(hipX, 0.90f, 0f)
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))

                val lElbow = Vec3(-(shX + 0.02f), 1.05f, 0.04f + 0.03f * p)
                val rElbow = Vec3(shX + 0.02f, 1.05f, 0.04f + 0.03f * p)
                val curlAngle = -1.35f + p * 2.45f
                val lWrist = lElbow + Vec3(0f, sin(curlAngle) * foreArm, cos(curlAngle) * foreArm)
                val rWrist = rElbow + Vec3(0f, sin(curlAngle) * foreArm, cos(curlAngle) * foreArm)

                addOlympicBarbell(equip, lWrist, rWrist, barHalfWidth = 0.56f, plateRadius = 0.13f)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.PUSHDOWN -> {
                equip += Primitive3D.EquipmentRod(Vec3(0f, 0f, 0.56f), Vec3(0f, 1.85f, 0.56f), 0.034f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0f, 1.80f, 0.56f), Vec3(0f, 1.80f, 0.34f), 0.020f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                val lAnkle = Vec3(-0.14f, 0.07f, -0.05f)
                val rAnkle = Vec3(0.14f, 0.07f, -0.05f)
                val lFoot = Vec3(-0.15f, 0.03f, 0.11f)
                val rFoot = Vec3(0.15f, 0.03f, 0.11f)
                val pelvis = Vec3(0f, 0.89f, -0.06f)
                val torsoUp = Vec3(0f, 0.98f, 0.18f).normalized()
                val torsoForward = Vec3(0f, -0.18f, 0.98f).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.42f
                val neck = pelvis + torsoUp * 0.54f
                val head = pelvis + torsoUp * 0.67f
                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX
                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.15f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.15f, 1f))

                val lElbow = lShoulder + Vec3(-0.02f, -0.27f, 0.07f)
                val rElbow = rShoulder + Vec3(0.02f, -0.27f, 0.07f)
                val extAngle = 0.45f - p * 1.85f
                val flareX = 0.07f * p
                val lWrist = lElbow + Vec3(-flareX, sin(extAngle) * foreArm, cos(extAngle) * foreArm)
                val rWrist = rElbow + Vec3(flareX, sin(extAngle) * foreArm, cos(extAngle) * foreArm)
                val ropeKnot = Vec3.midpoint(lWrist, rWrist) + Vec3(0f, 0.09f, 0.05f)

                equip += Primitive3D.EquipmentRod(Vec3(0f, 1.80f, 0.34f), ropeKnot, 0.007f, StudioColors3D.SteelLight, Color.White)
                equip += Primitive3D.EquipmentRod(ropeKnot, lWrist, 0.014f, Color(0xFF1E293B), Color(0xFF64748B))
                equip += Primitive3D.EquipmentRod(ropeKnot, rWrist, 0.014f, Color(0xFF1E293B), Color(0xFF64748B))

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.OVERHEAD_TRICEP_EXTENSION -> {
                val lAnkle = Vec3(-0.14f, 0.07f, 0f)
                val rAnkle = Vec3(0.14f, 0.07f, 0f)
                val lFoot = Vec3(-0.15f, 0.03f, 0.16f)
                val rFoot = Vec3(0.15f, 0.03f, 0.16f)
                val pelvis = Vec3(0f, 0.90f, 0f)
                val waist = Vec3(0f, 1.08f, 0f)
                val chest = Vec3(0f, 1.32f, 0f)
                val neck = Vec3(0f, 1.44f, 0f)
                val head = Vec3(0f, 1.57f, 0.02f)
                val torsoForward = Vec3(0f, 0f, 1f)
                val torsoRight = Vec3(1f, 0f, 0f)

                val lShoulder = Vec3(-shX, 1.34f, 0f)
                val rShoulder = Vec3(shX, 1.34f, 0f)
                val lHip = Vec3(-hipX, 0.90f, 0f)
                val rHip = Vec3(hipX, 0.90f, 0f)
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))

                // Upper arms fixed high beside ears; forearms hinge behind head (p=0) to overhead lockout (p=1)
                val lElbow = lShoulder + Vec3(0.05f, upperArm * 0.94f, 0.02f)
                val rElbow = rShoulder + Vec3(-0.05f, upperArm * 0.94f, 0.02f)
                val extAngle = -1.25f + p * 2.55f // behind head -> straight overhead
                val lWrist = lElbow + Vec3(0.06f, sin(extAngle) * foreArm, -cos(extAngle) * foreArm)
                val rWrist = rElbow + Vec3(-0.06f, sin(extAngle) * foreArm, -cos(extAngle) * foreArm)
                val gripCenter = Vec3.midpoint(lWrist, rWrist)

                // Dumbbell held overhead with both hands
                equip += Primitive3D.EquipmentRod(
                    gripCenter + Vec3(0f, -0.10f, 0f),
                    gripCenter + Vec3(0f, 0.10f, 0f),
                    0.018f,
                    StudioColors3D.SteelMid,
                    StudioColors3D.SteelLight
                )
                equip += Primitive3D.WeightPlate3D(
                    center = gripCenter + Vec3(0f, 0.09f, 0f),
                    axis = Vec3(0f, 1f, 0f),
                    radius = 0.10f
                )
                equip += Primitive3D.WeightPlate3D(
                    center = gripCenter + Vec3(0f, -0.09f, 0f),
                    axis = Vec3(0f, 1f, 0f),
                    radius = 0.09f
                )

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.LATERAL_RAISE -> {
                val lAnkle = Vec3(-0.14f, 0.07f, 0f)
                val rAnkle = Vec3(0.14f, 0.07f, 0f)
                val lFoot = Vec3(-0.15f, 0.03f, 0.16f)
                val rFoot = Vec3(0.15f, 0.03f, 0.16f)
                val pelvis = Vec3(0f, 0.90f, 0f)
                val waist = Vec3(0f, 1.08f, 0f)
                val chest = Vec3(0f, 1.32f, 0f)
                val neck = Vec3(0f, 1.44f, 0f)
                val head = Vec3(0f, 1.57f, 0f)
                val torsoForward = Vec3(0f, 0f, 1f)
                val torsoRight = Vec3(1f, 0f, 0f)

                val lShoulder = Vec3(-shX, 1.34f, 0f)
                val rShoulder = Vec3(shX, 1.34f, 0f)
                val lHip = Vec3(-hipX, 0.90f, 0f)
                val rHip = Vec3(hipX, 0.90f, 0f)
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0f, 0.1f, 1f))

                val angle = -1.40f + p * 1.42f
                val reach = upperArm + foreArm - 0.03f
                val lWrist = lShoulder + Vec3(-cos(angle) * reach * 0.94f, sin(angle) * reach, cos(angle) * reach * 0.28f)
                val rWrist = rShoulder + Vec3(cos(angle) * reach * 0.94f, sin(angle) * reach, cos(angle) * reach * 0.28f)
                val lElbow = solveTwoBoneIK(lShoulder, lWrist, upperArm, foreArm, Vec3(-0.3f, 0.2f, -0.8f))
                val rElbow = solveTwoBoneIK(rShoulder, rWrist, upperArm, foreArm, Vec3(0.3f, 0.2f, -0.8f))

                addRealisticDumbbell(equip, lWrist, Vec3(0f, 0f, 1f))
                addRealisticDumbbell(equip, rWrist, Vec3(0f, 0f, 1f))

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.LUNGE -> {
                val drop = 0.28f * p
                val pelvis = Vec3(0f, 0.86f - drop, 0.04f * p)
                val torsoUp = Vec3(0f, 0.97f, 0.22f * p).normalized()
                val torsoForward = Vec3(0f, -0.22f * p, 0.97f).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)

                val waist = pelvis + torsoUp * 0.18f
                val chest = pelvis + torsoUp * 0.42f
                val neck = pelvis + torsoUp * 0.54f
                val head = pelvis + torsoUp * 0.67f
                val lShoulder = chest - torsoRight * shX
                val rShoulder = chest + torsoRight * shX
                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX

                val rAnkle = Vec3(0.14f, 0.07f, 0.36f)
                val rFoot = Vec3(0.14f, 0.03f, 0.52f)
                val lAnkle = Vec3(-0.14f, 0.10f, -0.44f)
                val lFoot = Vec3(-0.14f, 0.04f, -0.52f)
                val rKnee = solveTwoBoneIK(rHip, rAnkle, thighLen, shinLen, Vec3(0.08f, 0.3f, 1.0f))
                val lKnee = solveTwoBoneIK(lHip, lAnkle, thighLen, shinLen, Vec3(-0.08f, -0.2f, 1.0f))

                val lWrist = lShoulder + Vec3(-0.05f, -0.52f, 0.02f)
                val rWrist = rShoulder + Vec3(0.05f, -0.52f, 0.02f)
                val lElbow = Vec3.midpoint(lShoulder, lWrist) + Vec3(-0.03f, 0f, -0.02f)
                val rElbow = Vec3.midpoint(rShoulder, rWrist) + Vec3(0.03f, 0f, -0.02f)

                addRealisticDumbbell(equip, lWrist, Vec3(0f, 0f, 1f))
                addRealisticDumbbell(equip, rWrist, Vec3(0f, 0f, 1f))

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowRadiusZ = 0.68f
                )
            }

            ExerciseMotionPattern.CORE -> {
                val barY = 1.92f
                equip += Primitive3D.EquipmentRod(Vec3(-0.56f, barY, 0f), Vec3(0.56f, barY, 0f), 0.024f, StudioColors3D.SteelDark, StudioColors3D.SteelLight)
                equip += Primitive3D.EquipmentRod(Vec3(-0.56f, barY, 0f), Vec3(-0.56f, 0f, -0.14f), 0.026f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)
                equip += Primitive3D.EquipmentRod(Vec3(0.56f, barY, 0f), Vec3(0.56f, 0f, -0.14f), 0.026f, StudioColors3D.FrameLightMid, StudioColors3D.FrameLightHighlight)

                val chest = Vec3(0f, 1.38f, 0f)
                val neck = Vec3(0f, 1.50f, 0f)
                val head = Vec3(0f, 1.62f, 0.02f)
                val waist = Vec3(0f, 1.16f, 0.04f * p)
                val pelvis = Vec3(0f, 0.97f, 0.08f * p)
                val torsoForward = Vec3(0f, 0.18f * p, 1f).normalized()
                val torsoRight = Vec3(1f, 0f, 0f)

                val lShoulder = Vec3(-shX, 1.40f, 0f)
                val rShoulder = Vec3(shX, 1.40f, 0f)
                val lWrist = Vec3(-(shX + 0.05f), barY, 0f)
                val rWrist = Vec3(shX + 0.05f, barY, 0f)
                val lElbow = Vec3.midpoint(lShoulder, lWrist) + Vec3(-0.02f, 0f, 0.02f)
                val rElbow = Vec3.midpoint(rShoulder, rWrist) + Vec3(0.02f, 0f, 0.02f)

                val lHip = pelvis - torsoRight * hipX
                val rHip = pelvis + torsoRight * hipX
                val legAngle = -1.52f + p * 1.65f
                val lKnee = lHip + Vec3(0f, sin(legAngle) * thighLen, cos(legAngle) * thighLen)
                val rKnee = rHip + Vec3(0f, sin(legAngle) * thighLen, cos(legAngle) * thighLen)
                val shinAngle = legAngle - 0.18f * p
                val lAnkle = lKnee + Vec3(0f, sin(shinAngle) * shinLen, cos(shinAngle) * shinLen)
                val rAnkle = rKnee + Vec3(0f, sin(shinAngle) * shinLen, cos(shinAngle) * shinLen)
                val lFoot = lAnkle + Vec3(0f, -0.05f, 0.12f)
                val rFoot = rAnkle + Vec3(0f, -0.05f, 0.12f)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip
                )
            }

            ExerciseMotionPattern.PLANK -> {
                addOrientedBox3D(
                    equip,
                    center = Vec3(0f, 0.01f, 0f),
                    axisX = Vec3(1f, 0f, 0f), axisY = Vec3(0f, 1f, 0f), axisZ = Vec3(0f, 0f, 1f),
                    halfX = 0.36f, halfY = 0.01f, halfZ = 0.92f,
                    material = SurfaceMaterial.EQUIPMENT_LEATHER,
                    sortDepthBias = -0.22f
                )

                val brace = 0.024f * sin(p * PI.toFloat())
                val torsoForward = Vec3(0f, -0.98f, 0.15f).normalized()
                val torsoRight = Vec3(-1f, 0f, 0f)

                val pelvis = Vec3(0f, 0.34f + brace, -0.08f)
                val waist = Vec3(0f, 0.36f + brace * 1.2f, 0.10f)
                val chest = Vec3(0f, 0.40f + brace, 0.34f)
                val neck = Vec3(0f, 0.42f + brace, 0.46f)
                val head = Vec3(0f, 0.43f + brace, 0.59f)

                val lShoulder = chest + Vec3(-shX, -0.04f, 0f)
                val rShoulder = chest + Vec3(shX, -0.04f, 0f)
                val lElbow = Vec3(-shX, 0.08f, 0.36f)
                val rElbow = Vec3(shX, 0.08f, 0.36f)
                val lWrist = Vec3(-(shX - 0.06f), 0.06f, 0.62f)
                val rWrist = Vec3(shX - 0.06f, 0.06f, 0.62f)

                val lHip = pelvis + Vec3(-hipX, 0f, 0f)
                val rHip = pelvis + Vec3(hipX, 0f, 0f)
                val lKnee = Vec3(-0.12f, 0.22f + brace * 0.5f, -0.46f)
                val rKnee = Vec3(0.12f, 0.22f + brace * 0.5f, -0.46f)
                val lAnkle = Vec3(-0.12f, 0.12f, -0.82f)
                val rAnkle = Vec3(0.12f, 0.12f, -0.82f)
                val lFoot = Vec3(-0.12f, 0.03f, -0.86f)
                val rFoot = Vec3(0.12f, 0.03f, -0.86f)

                HumanPose3D(
                    pelvis, waist, chest, neck, head, torsoForward, torsoRight,
                    lShoulder, rShoulder, lElbow, rElbow, lWrist, rWrist,
                    lHip, rHip, lKnee, rKnee, lAnkle, rAnkle, lFoot, rFoot,
                    equipment = equip, shadowCenter = Vec3(0f, 0f, -0.05f), shadowRadiusX = 0.48f, shadowRadiusZ = 0.85f
                )
            }
        }
    }
}
