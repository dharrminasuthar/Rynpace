package app.rynpace.github.ui.workout

import androidx.compose.ui.graphics.Color
import app.rynpace.github.data.preferences.AvatarGender
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * High-definition 3D sculpted anatomical polygon mesh generator (Ecorche Atlas style).
 * Builds continuous, non-balloon lofted 3D meshes with distinct Male and Female
 * anatomical proportions, athletic attire (compression shorts / sports bra),
 * sculpted head & hair/ponytail, and per-facet muscle-group activation & striations.
 */
object Exercise3DAnatomyMesh {

    fun buildAnatomicalBodyMesh(
        pose: HumanPose3D,
        gender: AvatarGender,
        primaryZones: Set<MuscleZone>,
        secondaryZones: Set<MuscleZone>,
        pulse: Float
    ): List<Primitive3D> {
        val out = ArrayList<Primitive3D>(720)
        val isFemale = gender == AvatarGender.FEMALE

        fun zoneMaterial(zone: MuscleZone, fallback: SurfaceMaterial = SurfaceMaterial.ANATOMY_BODY): SurfaceMaterial =
            when (zone) {
                in primaryZones -> SurfaceMaterial.MUSCLE_PRIMARY
                in secondaryZones -> SurfaceMaterial.MUSCLE_SECONDARY
                else -> fallback
            }

        val fwd = pose.torsoForward.normalized()
        val rawUp = (pose.chest - pose.pelvis).normalized()
        // Guarantee strict orthonormal right-handed torso frame: right.cross(up) == fwd
        val right = rawUp.cross(fwd).let {
            if (it.length() > 1e-4f) it.normalized() else pose.torsoRight.normalized()
        }
        val up = fwd.cross(right).normalized()

        // 1. SCULPTED ANATOMICAL TORSO (12 stations x 16 circumferential vertices)
        addSculptedTorso(
            out = out,
            pose = pose,
            right = right,
            up = up,
            fwd = fwd,
            isFemale = isFemale,
            zoneMaterial = ::zoneMaterial,
            pulse = pulse
        )

        // 2. SCULPTED NECK, HEAD, JAWLINE & MALE/FEMALE HAIR + PONYTAIL
        addSculptedHeadAndNeck(
            out = out,
            pose = pose,
            right = right,
            up = up,
            fwd = fwd,
            isFemale = isFemale,
            upperBackMat = zoneMaterial(MuscleZone.UPPER_BACK),
            pulse = pulse
        )

        // 3. CONTINUOUS SCULPTED ARMS (Deltoid -> Bicep/Tricep -> Elbow -> Forearm -> Sculpted Hand)
        addSculptedArm(
            out = out,
            shoulder = pose.lShoulder,
            elbow = pose.lElbow,
            wrist = pose.lWrist,
            torsoFwd = fwd,
            torsoRight = right,
            isLeft = true,
            isFemale = isFemale,
            deltMat = zoneMaterial(MuscleZone.SHOULDERS),
            biMat = zoneMaterial(MuscleZone.BICEPS),
            triMat = zoneMaterial(MuscleZone.TRICEPS),
            pulse = pulse
        )
        addSculptedArm(
            out = out,
            shoulder = pose.rShoulder,
            elbow = pose.rElbow,
            wrist = pose.rWrist,
            torsoFwd = fwd,
            torsoRight = right,
            isLeft = false,
            isFemale = isFemale,
            deltMat = zoneMaterial(MuscleZone.SHOULDERS),
            biMat = zoneMaterial(MuscleZone.BICEPS),
            triMat = zoneMaterial(MuscleZone.TRICEPS),
            pulse = pulse
        )

        // 4. CONTINUOUS SCULPTED LEGS (Hip/Shorts -> Quads/Hams -> Patellar Knee -> Calves -> Anatomical Foot)
        addSculptedLeg(
            out = out,
            hip = pose.lHip,
            knee = pose.lKnee,
            ankle = pose.lAnkle,
            foot = pose.lFoot,
            torsoFwd = fwd,
            torsoRight = right,
            isLeft = true,
            isFemale = isFemale,
            gluteMat = zoneMaterial(MuscleZone.GLUTES),
            quadMat = zoneMaterial(MuscleZone.QUADS),
            hamMat = zoneMaterial(MuscleZone.HAMSTRINGS),
            calfMat = zoneMaterial(MuscleZone.CALVES),
            pulse = pulse
        )
        addSculptedLeg(
            out = out,
            hip = pose.rHip,
            knee = pose.rKnee,
            ankle = pose.rAnkle,
            foot = pose.rFoot,
            torsoFwd = fwd,
            torsoRight = right,
            isLeft = false,
            isFemale = isFemale,
            gluteMat = zoneMaterial(MuscleZone.GLUTES),
            quadMat = zoneMaterial(MuscleZone.QUADS),
            hamMat = zoneMaterial(MuscleZone.HAMSTRINGS),
            calfMat = zoneMaterial(MuscleZone.CALVES),
            pulse = pulse
        )

        return out
    }

    private data class TorsoStation(
        val tSpine: Float, // 0 = below pelvis/crotch, 0.25 = pelvis, 0.55 = waist, 0.85 = chest, 1.0 = collarbone
        val rx: Float,     // half-width (left-right)
        val rzFront: Float,// anterior depth
        val rzBack: Float, // posterior depth
        val pecBulge: Float = 0f,
        val abSculpt: Float = 0f,
        val gluteShelf: Float = 0f,
        val latFlare: Float = 0f,
        val spineGroove: Float = 0.008f
    )

    private fun addSculptedTorso(
        out: MutableList<Primitive3D>,
        pose: HumanPose3D,
        right: Vec3,
        up: Vec3,
        fwd: Vec3,
        isFemale: Boolean,
        zoneMaterial: (MuscleZone, SurfaceMaterial) -> SurfaceMaterial,
        pulse: Float
    ) {
        val stations = if (isFemale) {
            listOf(
                TorsoStation(-0.10f, 0.145f, 0.088f, 0.122f, gluteShelf = 0.024f), // 0: Lower glute fold
                TorsoStation(0.02f,  0.168f, 0.098f, 0.142f, gluteShelf = 0.032f), // 1: Peak glutes / hips
                TorsoStation(0.16f,  0.162f, 0.096f, 0.124f, gluteShelf = 0.018f), // 2: Upper hip / iliac crest
                TorsoStation(0.32f,  0.128f, 0.086f, 0.092f, abSculpt = 0.008f),   // 3: Lower abdomen
                TorsoStation(0.46f,  0.114f, 0.082f, 0.086f, abSculpt = 0.010f),   // 4: Narrow athletic hourglass waist
                TorsoStation(0.60f,  0.130f, 0.092f, 0.095f, abSculpt = 0.009f, latFlare = 0.010f), // 5: Lower ribcage
                TorsoStation(0.73f,  0.146f, 0.108f, 0.104f, pecBulge = 0.028f, latFlare = 0.016f), // 6: Under-bust / bra band
                TorsoStation(0.84f,  0.156f, 0.126f, 0.112f, pecBulge = 0.044f, latFlare = 0.018f), // 7: Bust apex (sports bra)
                TorsoStation(0.93f,  0.164f, 0.104f, 0.106f, pecBulge = 0.016f, latFlare = 0.010f), // 8: Upper clavicular chest
                TorsoStation(1.02f,  0.148f, 0.082f, 0.088f),                      // 9: Collarbone / trapezius slope
                TorsoStation(1.09f,  0.072f, 0.056f, 0.062f)                       // 10: Base of neck
            )
        } else {
            listOf(
                TorsoStation(-0.10f, 0.136f, 0.090f, 0.112f, gluteShelf = 0.016f), // 0: Lower pelvis
                TorsoStation(0.02f,  0.152f, 0.100f, 0.124f, gluteShelf = 0.022f), // 1: Pelvis / glutes
                TorsoStation(0.16f,  0.148f, 0.098f, 0.112f, gluteShelf = 0.012f), // 2: Iliac crest / shorts waistband
                TorsoStation(0.32f,  0.142f, 0.096f, 0.100f, abSculpt = 0.013f),   // 3: Lower abs / obliques
                TorsoStation(0.46f,  0.138f, 0.098f, 0.098f, abSculpt = 0.015f),   // 4: Athletic tapered waist
                TorsoStation(0.60f,  0.158f, 0.106f, 0.108f, abSculpt = 0.014f, latFlare = 0.018f), // 5: Serratus & lats
                TorsoStation(0.74f,  0.180f, 0.120f, 0.120f, pecBulge = 0.022f, latFlare = 0.026f), // 6: Lower pec line & broad lats
                TorsoStation(0.86f,  0.196f, 0.128f, 0.124f, pecBulge = 0.028f, latFlare = 0.020f), // 7: Full square pectorals
                TorsoStation(0.95f,  0.194f, 0.108f, 0.112f, pecBulge = 0.014f),   // 8: Upper clavicular pecs & delts
                TorsoStation(1.03f,  0.168f, 0.084f, 0.094f),                      // 9: Trapezius slope
                TorsoStation(1.10f,  0.078f, 0.062f, 0.066f)                       // 10: Neck base
            )
        }

        val segCount = 16
        val spineBase = pose.pelvis
        val spineVec = pose.neck - pose.pelvis

        val rings = stations.map { st ->
            val center = spineBase + spineVec * st.tSpine
            List(segCount) { s ->
                val theta = (2.0 * PI * s / segCount).toFloat()
                val sinT = sin(theta) // +right, -left
                val cosT = cos(theta) // +front, -back

                var x = sinT * st.rx
                var z = if (cosT >= 0f) cosT * st.rzFront else cosT * st.rzBack

                // Sculpted anterior chest/pec (two lobes separated by sternal cleft at sinT = 0)
                if (cosT > 0.15f && st.pecBulge > 0f) {
                    val lobe = sin(abs(sinT) * PI.toFloat()).coerceAtLeast(0f)
                    val cleft = if (abs(sinT) < 0.16f) -0.008f else 0f
                    z += (st.pecBulge * lobe * cosT) + cleft
                }

                // Sculpted 6-pack rectus abdominis twin columns with linea alba recess
                if (cosT > 0.35f && st.abSculpt > 0f) {
                    val abCol = sin((abs(sinT) * 2.2f).coerceIn(0f, 1f) * PI.toFloat())
                    val lineaAlba = if (abs(sinT) < 0.12f) -0.007f else 0f
                    z += st.abSculpt * abCol * cosT + lineaAlba
                }

                // Sculpted posterior glute dual domes (separated by gluteal cleft at sinT = 0)
                if (cosT < -0.15f && st.gluteShelf > 0f) {
                    val dome = sin(abs(sinT) * PI.toFloat()).coerceAtLeast(0f)
                    val cleft = if (abs(sinT) < 0.15f) 0.011f else 0f
                    z -= st.gluteShelf * dome * (-cosT) - cleft
                }

                // Posterior-lateral latissimus dorsi flare
                if (cosT < 0.15f && abs(sinT) > 0.55f && st.latFlare > 0f) {
                    x += (if (sinT > 0f) 1f else -1f) * st.latFlare * abs(sinT)
                    z -= st.latFlare * 0.35f
                }

                // Dorsal spinal groove along mid-back
                if (cosT < -0.75f && abs(sinT) < 0.22f) {
                    z += st.spineGroove
                }

                center + right * x + fwd * z
            }
        }

        val chestMat = zoneMaterial(MuscleZone.CHEST, SurfaceMaterial.ANATOMY_BODY)
        val absMat = zoneMaterial(MuscleZone.ABS, SurfaceMaterial.ANATOMY_BODY)
        val ubMat = zoneMaterial(MuscleZone.UPPER_BACK, SurfaceMaterial.ANATOMY_BODY)
        val latMat = zoneMaterial(MuscleZone.LATS, SurfaceMaterial.ANATOMY_BODY)
        val lbMat = zoneMaterial(MuscleZone.LOWER_BACK, SurfaceMaterial.ANATOMY_BODY)
        val gluteMat = zoneMaterial(MuscleZone.GLUTES, SurfaceMaterial.ANATOMY_BODY)

        addLoftedRings(
            out = out,
            rings = rings,
            materialAt = { r, s, count ->
                val theta = (2.0 * PI * (s + 0.5f) / count).toFloat()
                val cosT = cos(theta) // >0 front, <0 back
                val absSin = abs(sin(theta))
                val isFront = cosT > 0.22f
                val isBack = cosT < -0.22f
                val isSideBack = cosT <= 0.22f && absSin > 0.58f

                when {
                    // Athletic compression shorts over pelvis/hips (unless Glutes are actively targeted -> show red glutes on back!)
                    r in 0..1 -> {
                        if (isBack && gluteMat != SurfaceMaterial.ANATOMY_BODY) {
                            gluteMat
                        } else {
                            SurfaceMaterial.CLOTHING_BLACK
                        }
                    }
                    r == 2 -> {
                        when {
                            isBack && gluteMat != SurfaceMaterial.ANATOMY_BODY -> gluteMat
                            isBack && lbMat != SurfaceMaterial.ANATOMY_BODY -> lbMat
                            isFront && absMat != SurfaceMaterial.ANATOMY_BODY -> absMat
                            else -> SurfaceMaterial.CLOTHING_BLACK
                        }
                    }
                    // Mid-torso: Abs (front), Lower Back (lower back), Lats (mid-back/flanks)
                    r in 3..5 -> when {
                        isFront -> absMat
                        r <= 4 && isBack && absSin < 0.55f -> lbMat
                        isBack || isSideBack -> if (r >= 4) latMat else lbMat
                        else -> absMat
                    }
                    // Chest / Bust & Upper-Back / Lats
                    r in 6..7 -> {
                        if (isFemale) {
                            // Female sleek black sports bra wraps bust & mid-back band,
                            // while exposing active chest/lats subtly when targeted
                            when {
                                isFront && r == 6 -> SurfaceMaterial.CLOTHING_BLACK
                                isFront && r == 7 -> SurfaceMaterial.CLOTHING_BLACK
                                isBack && r == 6 && absSin < 0.45f -> if (ubMat != SurfaceMaterial.ANATOMY_BODY) ubMat else SurfaceMaterial.CLOTHING_BLACK
                                isSideBack -> if (latMat != SurfaceMaterial.ANATOMY_BODY) latMat else SurfaceMaterial.CLOTHING_BLACK
                                isBack -> if (latMat != SurfaceMaterial.ANATOMY_BODY) latMat else SurfaceMaterial.CLOTHING_BLACK
                                else -> SurfaceMaterial.CLOTHING_BLACK
                            }
                        } else {
                            when {
                                isFront -> chestMat
                                isSideBack -> latMat
                                isBack -> if (r == 7 && absSin < 0.55f) ubMat else latMat
                                else -> chestMat
                            }
                        }
                    }
                    // Upper clavicular chest (visible above Female sports bra too!) & Upper Traps/Rhomboids
                    r == 8 -> when {
                        isFront -> chestMat
                        isBack -> ubMat
                        else -> if (chestMat != SurfaceMaterial.ANATOMY_BODY) chestMat else ubMat
                    }
                    // Trapezius & Shoulder Girdle top slope
                    else -> if (isBack || absSin > 0.4f) ubMat else SurfaceMaterial.ANATOMY_BODY
                }
            },
            striationAt = { r, s, count, mat ->
                val theta = (2.0 * PI * (s + 0.5f) / count).toFloat()
                val cosT = cos(theta)
                when {
                    mat == SurfaceMaterial.CLOTHING_BLACK -> 0
                    r in 6..8 && cosT > 0.25f -> 2 // Fan-horizontal pectoral fibers
                    r in 3..5 && cosT > 0.25f -> 1 // Vertical ab fiber lines
                    r in 4..8 && cosT < -0.1f -> 1 // Back / lat / trap fibers
                    r in 0..2 && cosT < -0.2f -> 2 // Glute fibers
                    else -> 0
                }
            },
            pulseStrength = pulse,
            capStart = true,
            capEnd = false
        )

        // Subtle anatomical ink lines (linea alba, ab packs, clavicles, dorsal spine) for crisp atlas detail
        val inkColor = Color(0xFF1E293B).copy(alpha = 0.50f)
        // Linea alba vertical center line on abdomen
        for (r in 3..5) {
            out += Primitive3D.SurfaceLine(
                a = rings[r][0] + fwd * 0.004f,
                b = rings[r + 1][0] + fwd * 0.004f,
                color = inkColor,
                widthPx = 1.4f
            )
            // Horizontal abdominal inscription cues
            out += Primitive3D.SurfaceLine(
                a = rings[r][15] + fwd * 0.004f,
                b = rings[r][1] + fwd * 0.004f,
                color = inkColor.copy(alpha = 0.38f),
                widthPx = 1.1f
            )
        }
        // Sternal cleft & clavicles
        if (!isFemale) {
            out += Primitive3D.SurfaceLine(
                a = rings[6][0] + fwd * 0.005f,
                b = rings[8][0] + fwd * 0.005f,
                color = inkColor,
                widthPx = 1.6f
            )
        }
        // Dorsal spine center furrow
        for (r in 3..8) {
            out += Primitive3D.SurfaceLine(
                a = rings[r][8] - fwd * 0.004f,
                b = rings[r + 1][8] - fwd * 0.004f,
                color = inkColor.copy(alpha = 0.42f),
                widthPx = 1.3f
            )
        }
    }

    private fun addSculptedHeadAndNeck(
        out: MutableList<Primitive3D>,
        pose: HumanPose3D,
        right: Vec3,
        up: Vec3,
        fwd: Vec3,
        isFemale: Boolean,
        upperBackMat: SurfaceMaterial,
        pulse: Float
    ) {
        val neckSegs = 10
        val neckBase = pose.neck - up * 0.045f
        val neckTop = pose.neck + up * 0.055f
        val neckScale = if (isFemale) 0.84f else 1.0f

        // 1. Sculpted Neck
        val neckStations = listOf(
            Triple(0.0f, 0.068f * neckScale, 0.062f * neckScale),
            Triple(0.45f, 0.056f * neckScale, 0.055f * neckScale),
            Triple(1.0f, 0.054f * neckScale, 0.058f * neckScale)
        )
        val neckRings = neckStations.map { (t, rx, rz) ->
            val c = neckBase.lerp(neckTop, t)
            List(neckSegs) { s ->
                val ang = (2.0 * PI * s / neckSegs).toFloat()
                c + right * (sin(ang) * rx) + fwd * (cos(ang) * rz)
            }
        }
        addLoftedRings(
            out = out,
            rings = neckRings,
            materialAt = { r, s, count ->
                val ang = (2.0 * PI * (s + 0.5f) / count).toFloat()
                if (r == 0 && cos(ang) < -0.25f) upperBackMat else SurfaceMaterial.ANATOMY_HEAD
            },
            pulseStrength = pulse,
            showContourEdge = false
        )

        // 2. Sculpted Anatomical Head (real chin, jawline, nose bridge, brow, cranium — NOT a sphere!)
        val headSegs = 12
        val headAxis = (pose.head - pose.neck).normalized()
        val headRight = headAxis.cross(fwd).let { if (it.length() > 1e-4f) it.normalized() else right }
        val headFwd = headRight.cross(headAxis).normalized()
        val headScale = if (isFemale) 0.93f else 1.0f
        val chinBase = pose.head - headAxis * (0.105f * headScale)

        // (heightFrac, halfWidth, frontDepth, backDepth, noseTipBoost)
        data class HeadRingSpec(val h: Float, val rx: Float, val rf: Float, val rb: Float, val nose: Float = 0f, val jawShift: Float = 0f)
        val headSpecs = listOf(
            HeadRingSpec(0.00f, 0.026f, 0.044f, 0.020f, jawShift = 0.016f), // 0: Chin tip
            HeadRingSpec(0.14f, 0.054f, 0.074f, 0.050f, jawShift = 0.010f), // 1: Jawline / mouth
            HeadRingSpec(0.32f, 0.068f, 0.082f, 0.078f, nose = 0.016f),     // 2: Nose / cheekbones
            HeadRingSpec(0.50f, 0.073f, 0.080f, 0.092f, nose = 0.010f),     // 3: Brow ridge / eyes
            HeadRingSpec(0.70f, 0.076f, 0.078f, 0.096f),                    // 4: Forehead / temples
            HeadRingSpec(0.88f, 0.064f, 0.066f, 0.082f),                    // 5: Upper cranium
            HeadRingSpec(1.00f, 0.032f, 0.034f, 0.042f)                     // 6: Crown
        )

        val headHeight = 0.215f * headScale
        val headRings = headSpecs.map { sp ->
            val c = chinBase + headAxis * (sp.h * headHeight) + headFwd * (sp.jawShift * headScale)
            List(headSegs) { s ->
                val ang = (2.0 * PI * s / headSegs).toFloat()
                val sinA = sin(ang)
                val cosA = cos(ang)
                val rx = sp.rx * headScale * (if (isFemale && sp.h < 0.25f) 0.90f else 1f)
                var z = if (cosA >= 0f) cosA * sp.rf * headScale else cosA * sp.rb * headScale
                if (cosA > 0.85f && sp.nose > 0f) {
                    z += sp.nose * headScale * cosA.pow(4f)
                }
                c + headRight * (sinA * rx) + headFwd * z
            }
        }

        addLoftedRings(
            out = out,
            rings = headRings,
            materialAt = { r, s, count ->
                val ang = (2.0 * PI * (s + 0.5f) / count).toFloat()
                val cosA = cos(ang)
                val isHair = when {
                    r >= 4 -> true // Top & crown hair
                    r == 3 && cosA < 0.45f -> true // Sides & back
                    r == 2 && cosA < -0.25f -> true // Occipital back hair
                    isFemale && r == 1 && cosA < -0.35f -> true // Female lower back hair
                    else -> false
                }
                if (isHair) SurfaceMaterial.HAIR_DARK else SurfaceMaterial.ANATOMY_HEAD
            },
            capStart = true,
            capEnd = true,
            showContourEdge = false
        )

        // 3. Female sculpted 3D ponytail trailing naturally behind the head!
        if (isFemale) {
            val ponyRoot = pose.head - headFwd * 0.095f + headAxis * 0.015f
            val ponyPts = listOf(
                ponyRoot,
                ponyRoot - headFwd * 0.055f - headAxis * 0.020f,
                ponyRoot - headFwd * 0.092f - headAxis * 0.075f,
                ponyRoot - headFwd * 0.105f - headAxis * 0.145f,
                ponyRoot - headFwd * 0.090f - headAxis * 0.215f
            )
            val ponyRadii = floatArrayOf(0.022f, 0.032f, 0.030f, 0.021f, 0.008f)
            val ponySegs = 8
            val ponyRings = ponyPts.indices.map { i ->
                val tangent = when {
                    i == 0 -> (ponyPts[1] - ponyPts[0]).normalized()
                    i == ponyPts.lastIndex -> (ponyPts[i] - ponyPts[i - 1]).normalized()
                    else -> (ponyPts[i + 1] - ponyPts[i - 1]).normalized()
                }
                val pRight = tangent.cross(headFwd).let { if (it.length() > 1e-4f) it.normalized() else headRight }
                val pFwd = pRight.cross(tangent).normalized()
                val rad = ponyRadii[i]
                List(ponySegs) { s ->
                    val a = (2.0 * PI * s / ponySegs).toFloat()
                    ponyPts[i] + pRight * (sin(a) * rad) + pFwd * (cos(a) * rad * 0.92f)
                }
            }
            addLoftedRings(
                out = out,
                rings = ponyRings,
                materialAt = { _, _, _ -> SurfaceMaterial.HAIR_DARK },
                capStart = true,
                capEnd = true,
                showContourEdge = false
            )
        }
    }

    private fun addSculptedArm(
        out: MutableList<Primitive3D>,
        shoulder: Vec3,
        elbow: Vec3,
        wrist: Vec3,
        torsoFwd: Vec3,
        torsoRight: Vec3,
        isLeft: Boolean,
        isFemale: Boolean,
        deltMat: SurfaceMaterial,
        biMat: SurfaceMaterial,
        triMat: SurfaceMaterial,
        pulse: Float
    ) {
        val scale = if (isFemale) 0.78f else 1.0f
        val segCount = 10

        // Build Upper Arm orthonormal frame (upAxis = elbow -> shoulder so ring winding is strictly outward)
        val upperAxis = (shoulder - elbow).normalized()
        val foreDir = (wrist - elbow).normalized()
        // Anterior bicep direction points toward elbow flexion plane (foreDir projected perp to upperAxis)
        val rawBicepFwd = (foreDir - upperAxis * foreDir.dot(upperAxis)).let {
            if (it.length() > 0.12f) it.normalized()
            else (torsoFwd - upperAxis * torsoFwd.dot(upperAxis)).let { tf ->
                if (tf.length() > 0.1f) tf.normalized() else Vec3(0f, 0f, 1f)
            }
        }
        val upperRight = upperAxis.cross(rawBicepFwd).normalized()
        val upperFwd = upperRight.cross(upperAxis).normalized()

        // Upper arm stations from elbow (t=0) up to deltoid cap (t=1.08)
        data class LimbRing(val t: Float, val rx: Float, val rf: Float, val rb: Float)
        val upperSpecs = listOf(
            LimbRing(0.00f, 0.036f, 0.034f, 0.036f), // 0: Elbow joint pinch
            LimbRing(0.22f, 0.044f, 0.046f, 0.044f), // 1: Lower bicep / brachialis
            LimbRing(0.48f, 0.050f, 0.056f, 0.054f), // 2: Bicep peak & tricep horseshoe belly
            LimbRing(0.74f, 0.054f, 0.052f, 0.056f), // 3: Upper arm / lower deltoid taper
            LimbRing(0.92f, 0.064f, 0.058f, 0.058f), // 4: Full lateral deltoid cap
            LimbRing(1.06f, 0.042f, 0.038f, 0.038f)  // 5: Acromion shoulder dome top
        )

        val upperRings = upperSpecs.map { sp ->
            val center = elbow.lerp(shoulder, sp.t)
            List(segCount) { s ->
                val a = (2.0 * PI * s / segCount).toFloat()
                val sinA = sin(a)
                val cosA = cos(a)
                val z = if (cosA >= 0f) cosA * sp.rf else cosA * sp.rb
                center + upperRight * (sinA * sp.rx * scale) + upperFwd * (z * scale)
            }
        }

        addLoftedRings(
            out = out,
            rings = upperRings,
            materialAt = { r, s, count ->
                val a = (2.0 * PI * (s + 0.5f) / count).toFloat()
                val cosA = cos(a) // >0 bicep anterior, <0 tricep posterior
                when {
                    r >= 3 -> deltMat
                    cosA >= 0.08f -> biMat
                    else -> triMat
                }
            },
            striationAt = { r, _, _, mat ->
                if (mat == SurfaceMaterial.MUSCLE_PRIMARY || mat == SurfaceMaterial.MUSCLE_SECONDARY || r in 1..4) 1 else 0
            },
            pulseStrength = pulse,
            capStart = false,
            capEnd = true
        )

        // Forearm stations from wrist (t=0) up to elbow (t=1.02)
        val foreAxis = (elbow - wrist).normalized()
        val foreRight = foreAxis.cross(upperFwd).let {
            if (it.length() > 1e-4f) it.normalized() else upperRight
        }
        val foreFwd = foreRight.cross(foreAxis).normalized()

        val foreSpecs = listOf(
            LimbRing(0.00f, 0.025f, 0.021f, 0.021f), // 0: Slender bony wrist
            LimbRing(0.32f, 0.031f, 0.028f, 0.028f), // 1: Lower forearm tendons
            LimbRing(0.68f, 0.042f, 0.040f, 0.039f), // 2: Brachioradialis belly flare
            LimbRing(0.90f, 0.043f, 0.041f, 0.040f), // 3: Upper forearm
            LimbRing(1.03f, 0.036f, 0.034f, 0.036f)  // 4: Seamless elbow blend
        )
        val foreRings = foreSpecs.map { sp ->
            val center = wrist.lerp(elbow, sp.t)
            List(segCount) { s ->
                val a = (2.0 * PI * s / segCount).toFloat()
                val sinA = sin(a)
                val cosA = cos(a)
                val z = if (cosA >= 0f) cosA * sp.rf else cosA * sp.rb
                center + foreRight * (sinA * sp.rx * scale) + foreFwd * (z * scale)
            }
        }
        addLoftedRings(
            out = out,
            rings = foreRings,
            materialAt = { _, _, _ -> SurfaceMaterial.ANATOMY_BODY },
            striationAt = { r, _, _, _ -> if (r in 1..2) 1 else 0 },
            capStart = true,
            capEnd = true
        )

        // Sculpted anatomical hand + gripping knuckles (box-tapered palm instead of a ball!)
        val handDir = (-foreAxis).normalized()
        val palmCenter = wrist + handDir * (0.042f * scale)
        addOrientedBox3D(
            out = out,
            center = palmCenter,
            axisX = foreRight,
            axisY = handDir,
            axisZ = foreFwd,
            halfX = 0.028f * scale,
            halfY = 0.040f * scale,
            halfZ = 0.017f * scale,
            material = SurfaceMaterial.ANATOMY_BODY
        )
        val knuckleCenter = palmCenter + handDir * (0.034f * scale) + foreFwd * (0.012f * scale)
        addOrientedBox3D(
            out = out,
            center = knuckleCenter,
            axisX = foreRight,
            axisY = handDir,
            axisZ = foreFwd,
            halfX = 0.026f * scale,
            halfY = 0.020f * scale,
            halfZ = 0.021f * scale,
            material = SurfaceMaterial.ANATOMY_BODY
        )
    }

    private fun addSculptedLeg(
        out: MutableList<Primitive3D>,
        hip: Vec3,
        knee: Vec3,
        ankle: Vec3,
        foot: Vec3,
        torsoFwd: Vec3,
        torsoRight: Vec3,
        isLeft: Boolean,
        isFemale: Boolean,
        gluteMat: SurfaceMaterial,
        quadMat: SurfaceMaterial,
        hamMat: SurfaceMaterial,
        calfMat: SurfaceMaterial,
        pulse: Float
    ) {
        val segCount = 10
        val thighScale = if (isFemale) 0.96f else 1.0f
        val calfScale = if (isFemale) 0.88f else 1.0f
        val lateralSign = if (isLeft) -1f else 1f

        // 1. Sculpted Thigh (from knee t=0 up to hip t=1.06)
        val thighAxis = (hip - knee).normalized()
        val rawLegFwd = (torsoFwd - thighAxis * torsoFwd.dot(thighAxis)).let {
            if (it.length() > 0.12f) it.normalized() else Vec3(0f, 0f, 1f)
        }
        val thighRight = thighAxis.cross(rawLegFwd).normalized()
        val thighFwd = thighRight.cross(thighAxis).normalized()

        data class LegSpec(val t: Float, val rx: Float, val rf: Float, val rb: Float, val latSweep: Float = 0f)
        val thighSpecs = listOf(
            LegSpec(0.00f, 0.050f, 0.052f, 0.048f), // 0: Sculpted patellar knee
            LegSpec(0.18f, 0.058f, 0.064f, 0.056f), // 1: Vastus medialis teardrop above knee
            LegSpec(0.45f, 0.072f, 0.078f, 0.072f, latSweep = 0.010f), // 2: Full quad & hamstring sweep
            LegSpec(0.74f, 0.082f, 0.084f, 0.084f, latSweep = 0.012f), // 3: Upper thigh (compression shorts edge)
            LegSpec(0.96f, 0.088f, 0.086f, 0.094f, latSweep = 0.008f), // 4: Hip / glute wrap
            LegSpec(1.08f, 0.078f, 0.074f, 0.080f)  // 5: Pelvis socket blend
        )

        val thighRings = thighSpecs.map { sp ->
            val center = knee.lerp(hip, sp.t) + thighRight * (lateralSign * sp.latSweep * thighScale)
            List(segCount) { s ->
                val a = (2.0 * PI * s / segCount).toFloat()
                val sinA = sin(a)
                val cosA = cos(a)
                val z = if (cosA >= 0f) cosA * sp.rf else cosA * sp.rb
                center + thighRight * (sinA * sp.rx * thighScale) + thighFwd * (z * thighScale)
            }
        }

        addLoftedRings(
            out = out,
            rings = thighRings,
            materialAt = { r, s, count ->
                val a = (2.0 * PI * (s + 0.5f) / count).toFloat()
                val cosA = cos(a) // >0 front quads, <0 rear hamstrings/glutes
                when {
                    // Upper thigh covered by sleek matte-black compression shorts
                    r >= 3 -> {
                        if (r >= 4 && cosA < -0.25f && gluteMat != SurfaceMaterial.ANATOMY_BODY) {
                            gluteMat
                        } else {
                            SurfaceMaterial.CLOTHING_BLACK
                        }
                    }
                    cosA >= -0.05f -> quadMat
                    else -> hamMat
                }
            },
            striationAt = { r, _, _, mat ->
                if (mat == SurfaceMaterial.CLOTHING_BLACK) 0
                else if (r in 1..2) 1 else 0
            },
            pulseStrength = pulse,
            capStart = false,
            capEnd = true
        )

        // 2. Sculpted Lower Leg / Gastrocnemius Calf / Slender Ankle (from ankle t=0 up to knee t=1.03)
        val shinAxis = (knee - ankle).normalized()
        val shinRight = shinAxis.cross(thighFwd).let {
            if (it.length() > 1e-4f) it.normalized() else thighRight
        }
        val shinFwd = shinRight.cross(shinAxis).normalized()

        val shinSpecs = listOf(
            LegSpec(0.00f, 0.032f, 0.034f, 0.033f), // 0: Slender anatomical ankle & Achilles
            LegSpec(0.24f, 0.036f, 0.036f, 0.042f), // 1: Soleus taper
            LegSpec(0.56f, 0.050f, 0.044f, 0.062f), // 2: Pronounced gastrocnemius calf belly (rear!)
            LegSpec(0.76f, 0.052f, 0.046f, 0.058f), // 3: Upper calf heads
            LegSpec(0.94f, 0.048f, 0.048f, 0.046f), // 4: Below knee
            LegSpec(1.04f, 0.050f, 0.052f, 0.048f)  // 5: Seamless patellar knee blend
        )

        val shinRings = shinSpecs.map { sp ->
            val center = ankle.lerp(knee, sp.t)
            List(segCount) { s ->
                val a = (2.0 * PI * s / segCount).toFloat()
                val sinA = sin(a)
                val cosA = cos(a)
                val z = if (cosA >= 0f) cosA * sp.rf else cosA * sp.rb
                center + shinRight * (sinA * sp.rx * calfScale) + shinFwd * (z * calfScale)
            }
        }

        addLoftedRings(
            out = out,
            rings = shinRings,
            materialAt = { r, s, count ->
                val a = (2.0 * PI * (s + 0.5f) / count).toFloat()
                val cosA = cos(a)
                if (r in 1..3 && cosA < -0.05f) calfMat else SurfaceMaterial.ANATOMY_BODY
            },
            striationAt = { r, s, count, _ ->
                val a = (2.0 * PI * (s + 0.5f) / count).toFloat()
                if (r in 1..3 && cos(a) < 0f) 1 else 0
            },
            pulseStrength = pulse,
            capStart = true,
            capEnd = true
        )

        // 3. Sculpted Anatomical Foot (heel + arched midfoot + tapered forefoot in anatomical silver-grey!)
        val footFwd = (foot - ankle).let {
            val horiz = Vec3(it.x, it.y * 0.35f, it.z)
            if (horiz.length() > 0.04f) horiz.normalized() else shinFwd
        }
        val footUp = Vec3(0f, 1f, 0f)
        val footSide = footFwd.cross(footUp).let {
            if (it.length() > 1e-4f) it.normalized() else shinRight
        }
        val footTrueUp = footSide.cross(footFwd).normalized()

        val heelPos = ankle - footTrueUp * 0.036f - footFwd * 0.025f
        val toePos = foot
        val footStations = listOf(
            Triple(0.00f, 0.030f, 0.028f), // Heel
            Triple(0.35f, 0.032f, 0.025f), // Instep arch
            Triple(0.75f, 0.037f, 0.018f), // Ball of foot
            Triple(1.00f, 0.030f, 0.011f)  // Tapered toes
        )
        val footSegs = 8
        val footRings = footStations.map { (t, rw, rh) ->
            val c = heelPos.lerp(toePos, t)
            List(footSegs) { s ->
                val a = (2.0 * PI * s / footSegs).toFloat()
                val sinA = sin(a)
                val cosA = cos(a)
                c + footSide * (sinA * rw * calfScale) + footTrueUp * (cosA * rh * calfScale)
            }
        }
        addLoftedRings(
            out = out,
            rings = footRings,
            materialAt = { _, _, _ -> SurfaceMaterial.ANATOMY_BODY },
            capStart = true,
            capEnd = true,
            showContourEdge = false
        )
    }
}
