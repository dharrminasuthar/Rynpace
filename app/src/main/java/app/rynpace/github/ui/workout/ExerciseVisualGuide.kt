package app.rynpace.github.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.ui.theme.ProteinEmerald

enum class ExerciseMotionPattern {
    SQUAT,
    LEG_PRESS,
    HINGE,
    BENCH_PRESS,
    INCLINE_PRESS,
    CABLE_FLY,
    OVERHEAD_PRESS,
    ROW,
    FACE_PULL,
    PULL_UP,
    LAT_PULLDOWN,
    CURL,
    PUSHDOWN,
    OVERHEAD_TRICEP_EXTENSION,
    LATERAL_RAISE,
    LUNGE,
    CORE,
    PLANK
}

enum class MuscleZone(val label: String) {
    CHEST("Chest"),
    SHOULDERS("Shoulders"),
    BICEPS("Biceps"),
    TRICEPS("Triceps"),
    ABS("Abs & Core"),
    QUADS("Quads"),
    UPPER_BACK("Upper Back"),
    LATS("Lats"),
    LOWER_BACK("Lower Back"),
    GLUTES("Glutes"),
    HAMSTRINGS("Hamstrings"),
    CALVES("Calves")
}

data class ExerciseVisualMeta(
    val name: String,
    val muscleGroup: String,
    val equipment: String,
    val difficulty: String,
    val motionPattern: ExerciseMotionPattern?,
    val primaryZones: List<MuscleZone>,
    val secondaryZones: List<MuscleZone>,
    val formSteps: List<String>,
    val breathingCue: String,
    val unavailabilityReason: String? = null
) {
    val hasVerifiedVisualGuide: Boolean get() = motionPattern != null
}

object ExerciseGuideCatalog {
    private val catalogMap: Map<String, ExerciseVisualMeta> = listOf(
        ExerciseVisualMeta(
            name = "Barbell Back Squat",
            muscleGroup = "Legs",
            equipment = "Barbell & Rack",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.SQUAT,
            primaryZones = listOf(MuscleZone.QUADS, MuscleZone.GLUTES),
            secondaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.LOWER_BACK, MuscleZone.ABS),
            formSteps = listOf(
                "Set the bar across your upper traps and brace your core before unracking.",
                "Stand shoulder-width with toes slightly turned out; sit hips back and down.",
                "Descend until thighs reach at least parallel while keeping knees tracking over toes.",
                "Drive evenly through mid-foot to stand tall and lock out hips."
            ),
            breathingCue = "Inhale deeply and brace before descending; exhale past the sticking point."
        ),
        ExerciseVisualMeta(
            name = "Romanian Deadlift",
            muscleGroup = "Legs",
            equipment = "Barbell",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.HINGE,
            primaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.GLUTES),
            secondaryZones = listOf(MuscleZone.LOWER_BACK, MuscleZone.UPPER_BACK),
            formSteps = listOf(
                "Hold the bar at hip height with a slight, fixed bend in your knees.",
                "Push your hips straight back while sliding the bar close along your thighs and shins.",
                "Stop when you feel a strong hamstring stretch with a flat, neutral spine.",
                "Squeeze glutes forcefully to drive hips forward to standing."
            ),
            breathingCue = "Inhale as you hinge back; exhale while driving hips through."
        ),
        ExerciseVisualMeta(
            name = "Leg Press",
            muscleGroup = "Legs",
            equipment = "Leg Press Machine",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.LEG_PRESS,
            primaryZones = listOf(MuscleZone.QUADS, MuscleZone.GLUTES),
            secondaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.CALVES),
            formSteps = listOf(
                "Plant feet shoulder-width on the center of the sled and keep lower back pressed into the pad.",
                "Unlock safety handles and lower the sled with control toward your chest.",
                "Press powerfully through your heels without locking out knees aggressively."
            ),
            breathingCue = "Inhale on the controlled descent; exhale as you press the sled away."
        ),
        ExerciseVisualMeta(
            name = "Bulgarian Split Squat",
            muscleGroup = "Legs",
            equipment = "Dumbbells & Bench",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.LUNGE,
            primaryZones = listOf(MuscleZone.QUADS, MuscleZone.GLUTES),
            secondaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.ABS),
            formSteps = listOf(
                "Elevate your rear foot laces-down on a bench behind you with front foot two steps forward.",
                "Lean torso slightly forward and drop your back knee smoothly toward the floor.",
                "Drive through the front foot to return upright without bouncing at the bottom."
            ),
            breathingCue = "Inhale lowering down; exhale driving up through the front leg."
        ),
        ExerciseVisualMeta(
            name = "Barbell Bench Press",
            muscleGroup = "Chest",
            equipment = "Barbell & Flat Bench",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.BENCH_PRESS,
            primaryZones = listOf(MuscleZone.CHEST),
            secondaryZones = listOf(MuscleZone.SHOULDERS, MuscleZone.TRICEPS),
            formSteps = listOf(
                "Retract shoulder blades into the bench, plant feet firmly, and grip slightly wider than shoulders.",
                "Lower the bar with control to your lower-mid sternum with elbows angled ~45°.",
                "Press smoothly up and slightly back toward your shoulders until arms extend."
            ),
            breathingCue = "Inhale while lowering to chest; exhale strongly during the press."
        ),
        ExerciseVisualMeta(
            name = "Incline Dumbbell Press",
            muscleGroup = "Chest",
            equipment = "Dumbbells & Incline Bench",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.INCLINE_PRESS,
            primaryZones = listOf(MuscleZone.CHEST, MuscleZone.SHOULDERS),
            secondaryZones = listOf(MuscleZone.TRICEPS),
            formSteps = listOf(
                "Set bench to 30° incline and brace shoulder blades firmly against the pad.",
                "Lower dumbbells to outer upper chest with forearms vertical.",
                "Press upward in a gentle arc without clanging weights together."
            ),
            breathingCue = "Inhale during the stretch; exhale pressing dumbbells up."
        ),
        ExerciseVisualMeta(
            name = "Cable Chest Fly",
            muscleGroup = "Chest",
            equipment = "Dual Cable Machine",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.CABLE_FLY,
            primaryZones = listOf(MuscleZone.CHEST),
            secondaryZones = listOf(MuscleZone.SHOULDERS),
            formSteps = listOf(
                "Step forward into a staggered stance with a soft bend in both elbows.",
                "Sweep handles together in front of your chest like hugging a wide tree.",
                "Pause for 1 second at peak squeeze, then open back under control."
            ),
            breathingCue = "Exhale as hands come together; inhale opening arms."
        ),
        ExerciseVisualMeta(
            name = "Conventional Deadlift",
            muscleGroup = "Back",
            equipment = "Barbell",
            difficulty = "Advanced",
            motionPattern = ExerciseMotionPattern.HINGE,
            primaryZones = listOf(MuscleZone.LOWER_BACK, MuscleZone.GLUTES, MuscleZone.HAMSTRINGS),
            secondaryZones = listOf(MuscleZone.UPPER_BACK, MuscleZone.LATS, MuscleZone.QUADS),
            formSteps = listOf(
                "Stand with mid-foot under the bar, grip outside knees, and pull slack out of the bar.",
                "Engage lats (protect armpits), flatten spine, and push the floor away with your legs.",
                "Lock hips and knees smoothly at the top without hyperextending your lower back.",
                "Hinge hips back first to return the bar cleanly over mid-foot."
            ),
            breathingCue = "Big belly brace before lifting; exhale at lockout or reset."
        ),
        ExerciseVisualMeta(
            name = "Barbell Bent-Over Row",
            muscleGroup = "Back",
            equipment = "Barbell",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.ROW,
            primaryZones = listOf(MuscleZone.UPPER_BACK, MuscleZone.LATS),
            secondaryZones = listOf(MuscleZone.BICEPS, MuscleZone.LOWER_BACK),
            formSteps = listOf(
                "Hinge forward to roughly a 45° torso angle with a braced, neutral back.",
                "Pull the barbell toward your lower ribs by driving elbows back and squeezing shoulder blades.",
                "Lower smoothly to full arm extension without jerking your torso."
            ),
            breathingCue = "Exhale as you row to ribs; inhale lowering under control."
        ),
        ExerciseVisualMeta(
            name = "Pull-Ups",
            muscleGroup = "Back",
            equipment = "Pull-Up Bar",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.PULL_UP,
            primaryZones = listOf(MuscleZone.LATS, MuscleZone.UPPER_BACK),
            secondaryZones = listOf(MuscleZone.BICEPS, MuscleZone.ABS),
            formSteps = listOf(
                "Hang with an overhand grip slightly wider than shoulders and depress your shoulder blades.",
                "Drive elbows down toward your hips until your chin clears the bar.",
                "Lower slowly to a controlled dead hang without swinging."
            ),
            breathingCue = "Exhale pulling up; inhale on the slow descent."
        ),
        ExerciseVisualMeta(
            name = "Lat Pulldown",
            muscleGroup = "Back",
            equipment = "Cable Machine",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.LAT_PULLDOWN,
            primaryZones = listOf(MuscleZone.LATS),
            secondaryZones = listOf(MuscleZone.UPPER_BACK, MuscleZone.BICEPS),
            formSteps = listOf(
                "Secure knees under the pad and lean torso back slightly (~15°).",
                "Pull the bar down to your upper chest while driving elbows toward your sides.",
                "Control the weight back up until lats reach a full overhead stretch."
            ),
            breathingCue = "Exhale pulling the bar down; inhale controlling back up."
        ),
        ExerciseVisualMeta(
            name = "Overhead Barbell Press",
            muscleGroup = "Shoulders",
            equipment = "Barbell",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.OVERHEAD_PRESS,
            primaryZones = listOf(MuscleZone.SHOULDERS),
            secondaryZones = listOf(MuscleZone.TRICEPS, MuscleZone.UPPER_BACK, MuscleZone.ABS),
            formSteps = listOf(
                "Rest bar across front delts with forearms vertical, glutes squeezed, and ribs stacked.",
                "Press bar straight up, tucking chin slightly so the bar clears your face.",
                "Lock out directly over mid-foot with biceps framing your ears."
            ),
            breathingCue = "Brace core with an inhale; exhale locking out overhead."
        ),
        ExerciseVisualMeta(
            name = "Dumbbell Lateral Raise",
            muscleGroup = "Shoulders",
            equipment = "Dumbbells",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.LATERAL_RAISE,
            primaryZones = listOf(MuscleZone.SHOULDERS),
            secondaryZones = listOf(MuscleZone.UPPER_BACK),
            formSteps = listOf(
                "Stand tall with dumbbells at your sides and a slight soft bend in elbows.",
                "Raise arms out in a slight forward plane (30°) until parallel with the floor.",
                "Pause briefly at shoulder height and lower slowly over 2–3 seconds."
            ),
            breathingCue = "Exhale raising arms to shoulder height; inhale lowering."
        ),
        ExerciseVisualMeta(
            name = "Face Pull",
            muscleGroup = "Shoulders",
            equipment = "Cable Rope",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.FACE_PULL,
            primaryZones = listOf(MuscleZone.SHOULDERS, MuscleZone.UPPER_BACK),
            secondaryZones = listOf(MuscleZone.BICEPS),
            formSteps = listOf(
                "Set rope at forehead height and step back with arms extended.",
                "Pull rope handles toward your temples while rotating thumbs backward.",
                "Hold the rear-delt squeeze for a beat before extending smoothly."
            ),
            breathingCue = "Exhale pulling toward face; inhale extending."
        ),
        ExerciseVisualMeta(
            name = "Barbell Bicep Curl",
            muscleGroup = "Arms",
            equipment = "Barbell / EZ-Bar",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.CURL,
            primaryZones = listOf(MuscleZone.BICEPS),
            secondaryZones = listOf(MuscleZone.SHOULDERS),
            formSteps = listOf(
                "Pin elbows gently near your ribs and keep torso still without swinging.",
                "Curl the bar toward your shoulders, squeezing biceps hard at the top.",
                "Lower fully over 2 seconds to achieve a complete stretch."
            ),
            breathingCue = "Exhale curling upward; inhale lowering down."
        ),
        ExerciseVisualMeta(
            name = "Tricep Rope Pushdown",
            muscleGroup = "Arms",
            equipment = "Cable Rope",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.PUSHDOWN,
            primaryZones = listOf(MuscleZone.TRICEPS),
            secondaryZones = listOf(MuscleZone.SHOULDERS),
            formSteps = listOf(
                "Lock upper arms tightly by your sides with a slight athletic forward lean.",
                "Extend elbows fully downward and pull the rope ends slightly apart at the bottom.",
                "Control back up until forearms pass parallel without letting elbows drift."
            ),
            breathingCue = "Exhale pressing downward; inhale returning to start."
        ),
        ExerciseVisualMeta(
            name = "Overhead Tricep Extension",
            muscleGroup = "Arms",
            equipment = "Dumbbell / Cable",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.OVERHEAD_TRICEP_EXTENSION,
            primaryZones = listOf(MuscleZone.TRICEPS),
            secondaryZones = listOf(MuscleZone.SHOULDERS),
            formSteps = listOf(
                "Raise the weight overhead with upper arms tucked close beside your ears.",
                "Bend elbows smoothly to lower the weight behind your head into a deep tricep stretch.",
                "Extend forearms upward to full lockout without flaring elbows or arching your lower back."
            ),
            breathingCue = "Inhale lowering behind head; exhale extending overhead."
        ),
        ExerciseVisualMeta(
            name = "Hanging Leg Raise",
            muscleGroup = "Core",
            equipment = "Pull-Up Bar",
            difficulty = "Intermediate",
            motionPattern = ExerciseMotionPattern.CORE,
            primaryZones = listOf(MuscleZone.ABS),
            secondaryZones = listOf(MuscleZone.QUADS, MuscleZone.LATS),
            formSteps = listOf(
                "Hang smoothly from the bar with shoulders engaged to stop swinging.",
                "Curl your pelvis upward and raise knees or straight legs toward chest height.",
                "Lower slowly with full core control between every rep."
            ),
            breathingCue = "Exhale strongly while curling legs up; inhale lowering."
        ),
        ExerciseVisualMeta(
            name = "Weighted Plank",
            muscleGroup = "Core",
            equipment = "Bodyweight / Plate",
            difficulty = "Beginner",
            motionPattern = ExerciseMotionPattern.PLANK,
            primaryZones = listOf(MuscleZone.ABS),
            secondaryZones = listOf(MuscleZone.SHOULDERS, MuscleZone.GLUTES, MuscleZone.LOWER_BACK),
            formSteps = listOf(
                "Stack elbows directly beneath shoulders and form a straight line from head to heels.",
                "Tuck your tailbone slightly, brace abs tightly, and squeeze glutes.",
                "Maintain steady, controlled breathing without letting hips sag."
            ),
            breathingCue = "Take steady, braced nasal breaths throughout the hold."
        )
    ).associateBy { it.name.lowercase() }

    private val lowerBodyCueRegex = Regex(
        "\\b(?:leg|legs|hamstring|hamstrings|quad|quads|quadricep|quadriceps|glute|glutes|calf|calves|hip|hips|thigh|thighs|adductor|abductor|nordic|donkey|tibialis|ankle|knee)\\b"
    )
    private val nonArmIsolationCueRegex = Regex(
        "\\b(?:wrist|forearm|neck|back\\s+extension|hyperextension|reverse\\s+hyper|roman\\s+chair)\\b"
    )

    fun resolve(exerciseName: String, muscleGroup: String): ExerciseVisualMeta {
        val trimmedName = exerciseName.trim()
        val lowerName = trimmedName.lowercase()
        val group = muscleGroup.trim()
        val lowerGroup = group.lowercase()
        val isArmGroup = lowerGroup in setOf("arms", "biceps", "triceps")
        val isLowerBodyGroup = lowerGroup in setOf(
            "legs", "glutes", "hamstrings", "quads", "calves", "lower body", "hips"
        )
        catalogMap[lowerName]?.let { exact ->
            if (isLowerBodyGroup && exact.muscleGroup == "Chest") {
                return exact.copy(name = trimmedName, muscleGroup = muscleGroup, motionPattern = null,
                    formSteps = emptyList(), primaryZones = emptyList(), secondaryZones = emptyList(),
                    breathingCue = "", equipment = "Unspecified", unavailabilityReason = "The recorded muscle group does not match this guide.")
            }
            return exact
        }

        val hasLowerBodyCue = isLowerBodyGroup || lowerBodyCueRegex.containsMatchIn(lowerName)
        val hasNonArmCue = hasLowerBodyCue || nonArmIsolationCueRegex.containsMatchIn(lowerName)

        val isTricepCue = !hasNonArmCue && (
            "tricep" in lowerName ||
                "pushdown" in lowerName ||
                "skull crusher" in lowerName ||
                "skullcrusher" in lowerName ||
                "french press" in lowerName ||
                ("kickback" in lowerName && (isArmGroup || "arm" in lowerName || "dumbbell" in lowerName)) ||
                ("extension" in lowerName && (isArmGroup || "overhead" in lowerName || "arm" in lowerName))
            )
        val isOverheadTricepCue = isTricepCue && (
            "overhead" in lowerName || "french press" in lowerName || "behind" in lowerName
            )
        val isBicepCue = !hasNonArmCue && (
            "bicep" in lowerName ||
                (
                    "curl" in lowerName && (
                        isArmGroup ||
                            lowerGroup.isBlank() ||
                            "hammer" in lowerName ||
                            "preacher" in lowerName ||
                            "concentration" in lowerName ||
                            "barbell" in lowerName ||
                            "dumbbell" in lowerName ||
                            "ez" in lowerName ||
                            "spider" in lowerName ||
                            "zottman" in lowerName ||
                            "incline" in lowerName
                        )
                    )
            )
        val isChestFlyCue = !hasLowerBodyCue &&
            !lowerGroup.equals("shoulders", ignoreCase = true) &&
            !lowerGroup.equals("back", ignoreCase = true) &&
            "rear" !in lowerName &&
            "reverse" !in lowerName &&
            ("fly" in lowerName || "pec deck" in lowerName)
        val isBackRowCue = !hasLowerBodyCue &&
            "row" in lowerName &&
            "upright" !in lowerName

        val isChestBenchPressCue = !hasLowerBodyCue &&
            !nonArmIsolationCueRegex.containsMatchIn(lowerName) &&
            !isArmGroup &&
            !lowerGroup.equals("back", ignoreCase = true) &&
            !lowerGroup.equals("core", ignoreCase = true) &&
            !lowerGroup.equals("abs", ignoreCase = true) &&
            "curl" !in lowerName &&
            "dip" !in lowerName &&
            "row" !in lowerName &&
            "kickback" !in lowerName &&
            "extension" !in lowerName &&
            "pullover" !in lowerName &&
            "bridge" !in lowerName &&
            "thrust" !in lowerName &&
            "step" !in lowerName &&
            "jump" !in lowerName &&
            "hop" !in lowerName &&
            "crunch" !in lowerName &&
            "raise" !in lowerName &&
            (
                "bench press" in lowerName ||
                    "chest press" in lowerName ||
                    "push-up" in lowerName ||
                    "pushup" in lowerName ||
                    ("bench" in lowerName && (lowerGroup.isBlank() || lowerGroup in setOf("chest", "push", "upper body")))
                )
        val isInclineBenchPressCue = isChestBenchPressCue &&
            "incline" in lowerName &&
            ("press" in lowerName || "bench" in lowerName)

        return when {
            "face pull" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Shoulders" },
                equipment = "Cable Rope",
                difficulty = "Beginner",
                motionPattern = ExerciseMotionPattern.FACE_PULL,
                primaryZones = listOf(MuscleZone.SHOULDERS, MuscleZone.UPPER_BACK),
                secondaryZones = listOf(MuscleZone.BICEPS),
                formSteps = listOf(
                    "Set the cable pulley at forehead height and step back with arms extended.",
                    "Pull the rope toward your temples while externally rotating your shoulders.",
                    "Pause at peak rear-delt contraction before extending back under control."
                ),
                breathingCue = "Exhale pulling toward your face; inhale extending."
            )
            isOverheadTricepCue -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Arms" },
                equipment = "Dumbbell / Cable",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.OVERHEAD_TRICEP_EXTENSION,
                primaryZones = listOf(MuscleZone.TRICEPS),
                secondaryZones = listOf(MuscleZone.SHOULDERS),
                formSteps = listOf(
                    "Position upper arms overhead close beside your ears with core braced.",
                    "Bend elbows smoothly behind your head to stretch the long head of the triceps.",
                    "Extend arms back overhead to lockout without flaring elbows outward."
                ),
                breathingCue = "Inhale lowering behind head; exhale extending overhead."
            )
            isTricepCue -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Arms" },
                equipment = "Cable / Gym Equipment",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.PUSHDOWN,
                primaryZones = listOf(MuscleZone.TRICEPS),
                secondaryZones = listOf(MuscleZone.SHOULDERS),
                formSteps = listOf(
                    "Keep upper arms pinned steadily near your sides throughout each rep.",
                    "Extend elbows smoothly to full tricep contraction without using momentum.",
                    "Control the return until forearms pass parallel."
                ),
                breathingCue = "Exhale during elbow extension; inhale returning to start."
            )
            isBicepCue -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Arms" },
                equipment = "Barbell / Dumbbells / Cable",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.CURL,
                primaryZones = listOf(MuscleZone.BICEPS),
                secondaryZones = listOf(MuscleZone.SHOULDERS),
                formSteps = listOf(
                    "Keep elbows close to your ribs and avoid swinging your torso.",
                    "Curl smoothly toward your shoulders, squeezing biceps at the top.",
                    "Lower through a full controlled range of motion."
                ),
                breathingCue = "Exhale curling upward; inhale lowering down."
            )
            "plank" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Core" },
                equipment = "Bodyweight / Mat",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.PLANK,
                primaryZones = listOf(MuscleZone.ABS),
                secondaryZones = listOf(MuscleZone.SHOULDERS, MuscleZone.GLUTES, MuscleZone.LOWER_BACK),
                formSteps = listOf(
                    "Stack elbows directly under shoulders with body in a rigid line.",
                    "Brace abs and squeeze glutes to prevent lower-back sagging.",
                    "Hold steadily while maintaining smooth, controlled breathing."
                ),
                breathingCue = "Maintain steady braced nasal breaths throughout the hold."
            )
            "leg raise" in lowerName || "crunch" in lowerName || "sit-up" in lowerName || "situp" in lowerName || "ab wheel" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Core" },
                equipment = "Bodyweight / Gym",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.CORE,
                primaryZones = listOf(MuscleZone.ABS),
                secondaryZones = listOf(MuscleZone.LOWER_BACK),
                formSteps = listOf(
                    "Brace your midsection gently before initiating each repetition.",
                    "Curl through the trunk with steady control rather than swinging momentum.",
                    "Lower slowly back to the starting position while keeping tension on your abs."
                ),
                breathingCue = "Exhale during trunk flexion; inhale returning to start."
            )
            isChestFlyCue -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Chest" },
                equipment = "Cables / Dumbbells",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.CABLE_FLY,
                primaryZones = listOf(MuscleZone.CHEST),
                secondaryZones = listOf(MuscleZone.SHOULDERS),
                formSteps = listOf(
                    "Maintain a soft fixed bend in both elbows throughout the arc.",
                    "Sweep hands smoothly together across your midline and squeeze chest.",
                    "Open back under control to a comfortable pectoral stretch."
                ),
                breathingCue = "Exhale squeezing inward; inhale opening arms."
            )
            "pulldown" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Back" },
                equipment = "Cable Machine",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.LAT_PULLDOWN,
                primaryZones = listOf(MuscleZone.LATS),
                secondaryZones = listOf(MuscleZone.UPPER_BACK, MuscleZone.BICEPS),
                formSteps = listOf(
                    "Sit tall with a slight lean back and shoulders depressed.",
                    "Drive elbows downward toward your ribs until the bar reaches upper chest.",
                    "Control back overhead into a full lat stretch."
                ),
                breathingCue = "Exhale pulling downward; inhale controlling up."
            )
            "pull-up" in lowerName || "pullup" in lowerName || "chin-up" in lowerName || "chinup" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Back" },
                equipment = "Pull-Up Bar",
                difficulty = "Intermediate",
                motionPattern = ExerciseMotionPattern.PULL_UP,
                primaryZones = listOf(MuscleZone.LATS, MuscleZone.UPPER_BACK),
                secondaryZones = listOf(MuscleZone.BICEPS, MuscleZone.ABS),
                formSteps = listOf(
                    "Hang with shoulders engaged and depress shoulder blades before pulling.",
                    "Drive elbows down toward your hips until chin clears the bar.",
                    "Lower under full control to a dead hang."
                ),
                breathingCue = "Exhale pulling upward; inhale lowering down."
            )
            isBackRowCue -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Back" },
                equipment = "Gym Equipment",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.ROW,
                primaryZones = listOf(MuscleZone.UPPER_BACK, MuscleZone.LATS),
                secondaryZones = listOf(MuscleZone.BICEPS, MuscleZone.LOWER_BACK),
                formSteps = listOf(
                    "Maintain a neutral, braced spine and initiate each pull by squeezing shoulder blades.",
                    "Drive elbows smoothly behind your torso rather than pulling only with hands.",
                    "Control the return to full stretch on every rep."
                ),
                breathingCue = "Exhale during the pull; inhale extending back."
            )
            "leg press" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Legs" },
                equipment = "Leg Press Machine",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.LEG_PRESS,
                primaryZones = listOf(MuscleZone.QUADS, MuscleZone.GLUTES),
                secondaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.CALVES),
                formSteps = listOf(
                    "Keep lower back and hips pinned firmly into the seat pad.",
                    "Lower the sled smoothly until knees reach roughly 90 degrees.",
                    "Press through mid-foot without snapping knees into hard lockout."
                ),
                breathingCue = "Inhale lowering the sled; exhale pressing away."
            )
            "lunge" in lowerName || "split squat" in lowerName || "step-up" in lowerName || "step up" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Legs" },
                equipment = "Dumbbells / Bodyweight",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.LUNGE,
                primaryZones = listOf(MuscleZone.QUADS, MuscleZone.GLUTES),
                secondaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.ABS),
                formSteps = listOf(
                    "Brace your core and keep front knee tracking smoothly over toes.",
                    "Lower rear knee under control until front thigh nears parallel.",
                    "Drive evenly through front foot to return to start."
                ),
                breathingCue = "Inhale lowering down; exhale driving upward."
            )
            "deadlift" in lowerName || "rdl" in lowerName || "hinge" in lowerName || "good morning" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Legs" },
                equipment = "Barbell / Dumbbells",
                difficulty = "Intermediate",
                motionPattern = ExerciseMotionPattern.HINGE,
                primaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.GLUTES),
                secondaryZones = listOf(MuscleZone.LOWER_BACK, MuscleZone.UPPER_BACK),
                formSteps = listOf(
                    "Keep a braced, neutral spine and hinge hips straight back.",
                    "Maintain close weight path near your thighs and shins.",
                    "Drive hips forward by squeezing glutes cleanly to lockout."
                ),
                breathingCue = "Inhale and brace before hinging; exhale driving hips through."
            )
            "squat" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Legs" },
                equipment = "Barbell / Dumbbells / Bodyweight",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.SQUAT,
                primaryZones = listOf(MuscleZone.QUADS, MuscleZone.GLUTES),
                secondaryZones = listOf(MuscleZone.HAMSTRINGS, MuscleZone.ABS),
                formSteps = listOf(
                    "Brace your core and keep feet rooted evenly across heel and forefoot.",
                    "Track knees in line with toes while descending with control.",
                    "Drive up evenly through mid-foot while keeping chest proud."
                ),
                breathingCue = "Inhale and brace on the descent; exhale standing up."
            )
            isInclineBenchPressCue -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Chest" },
                equipment = "Bench & Weights",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.INCLINE_PRESS,
                primaryZones = listOf(MuscleZone.CHEST, MuscleZone.SHOULDERS),
                secondaryZones = listOf(MuscleZone.TRICEPS),
                formSteps = listOf(
                    "Set bench to a moderate incline and retract shoulder blades firmly.",
                    "Lower weight under control toward upper chest with elbows angled comfortably.",
                    "Press smoothly upward without losing upper-back tension."
                ),
                breathingCue = "Inhale on the eccentric stretch; exhale driving through the press."
            )
            isChestBenchPressCue -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Chest" },
                equipment = "Bench / Bodyweight",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.BENCH_PRESS,
                primaryZones = listOf(MuscleZone.CHEST),
                secondaryZones = listOf(MuscleZone.SHOULDERS, MuscleZone.TRICEPS),
                formSteps = listOf(
                    "Set shoulder blades firmly back and down before initiating each rep.",
                    "Lower the load under control to a comfortable chest stretch.",
                    "Press smoothly to lockout without losing torso stability."
                ),
                breathingCue = "Inhale on the eccentric stretch; exhale driving through the press."
            )
            "lateral raise" in lowerName || "front raise" in lowerName || ("raise" in lowerName && group.equals("shoulders", ignoreCase = true)) -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Shoulders" },
                equipment = "Dumbbells / Cable",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.LATERAL_RAISE,
                primaryZones = listOf(MuscleZone.SHOULDERS),
                secondaryZones = listOf(MuscleZone.UPPER_BACK),
                formSteps = listOf(
                    "Stand tall with ribs stacked and a soft bend in both elbows.",
                    "Raise weights smoothly to shoulder height without shrugging traps.",
                    "Lower slowly over 2–3 seconds under full control."
                ),
                breathingCue = "Exhale raising arms; inhale lowering under control."
            )
            "overhead press" in lowerName || "shoulder press" in lowerName || "military press" in lowerName || "arnold press" in lowerName -> ExerciseVisualMeta(
                name = trimmedName,
                muscleGroup = group.ifBlank { "Shoulders" },
                equipment = "Barbell / Dumbbells",
                difficulty = "All Levels",
                motionPattern = ExerciseMotionPattern.OVERHEAD_PRESS,
                primaryZones = listOf(MuscleZone.SHOULDERS),
                secondaryZones = listOf(MuscleZone.TRICEPS, MuscleZone.UPPER_BACK),
                formSteps = listOf(
                    "Keep ribs stacked over pelvis and avoid leaning back excessively.",
                    "Press smoothly overhead into a stable lockout above mid-foot.",
                    "Lower slowly back to shoulder level with full control."
                ),
                breathingCue = "Inhale and brace; exhale pressing overhead."
            )
            else -> ExerciseVisualMeta(
                name = trimmedName.ifBlank { "Custom Exercise" },
                muscleGroup = group.ifBlank { "Custom" },
                equipment = "Custom / Unspecified",
                difficulty = "Unverified Guide",
                motionPattern = null,
                primaryZones = emptyList(),
                secondaryZones = emptyList(),
                formSteps = emptyList(),
                breathingCue = "",
                unavailabilityReason = "A verified motion demo and anatomical muscle map are not available for \"${trimmedName.ifBlank { "this exercise" }}\" yet."
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExerciseFormGuideSheet(
    exerciseName: String,
    muscleGroup: String,
    avatarGender: AvatarGender = AvatarGender.MALE,
    onSelectAvatarGender: (AvatarGender) -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        ExerciseFormGuideContent(
            exerciseName = exerciseName,
            muscleGroup = muscleGroup,
            avatarGender = avatarGender,
            onSelectAvatarGender = onSelectAvatarGender,
            onNavigateBack = null,
            onDismiss = onDismiss
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseFormGuideContent(
    exerciseName: String,
    muscleGroup: String,
    avatarGender: AvatarGender = AvatarGender.MALE,
    onSelectAvatarGender: (AvatarGender) -> Unit = {},
    onNavigateBack: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val meta = remember(exerciseName, muscleGroup) { ExerciseGuideCatalog.resolve(exerciseName, muscleGroup) }
    val explicitMismatch = !meta.hasVerifiedVisualGuide && meta.unavailabilityReason != null
    val canRenderNative3D = remember { hasNativeOpenGlStage() }
    val rich3D = remember(context, exerciseName, muscleGroup, explicitMismatch) {
        if (explicitMismatch) null else app.rynpace.github.data.workout.Exercise3DCatalogStore.resolveByName(context, exerciseName, muscleGroup)
    }
    val activeRich3D = if (canRenderNative3D) rich3D else null
    if (onNavigateBack != null) {
        BackHandler(enabled = true) { onNavigateBack() }
    }

    val displayTitle = activeRich3D?.name ?: meta.name
    val displayGroup = activeRich3D?.muscleGroup ?: meta.muscleGroup
    val displayEquipment = activeRich3D?.equipment ?: meta.equipment
    val displayDifficulty = activeRich3D?.difficulty ?: meta.difficulty
    val displaySteps = activeRich3D?.instructions?.takeIf { it.isNotEmpty() } ?: meta.formSteps

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp)
            .testTag("exercise_form_guide_content"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (onNavigateBack != null) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("guide_back_to_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to exercise picker"
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$displayGroup • $displayEquipment • $displayDifficulty",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_exercise_guide_button")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close exercise guide")
            }
        }

        if (activeRich3D != null) {
            // Native OpenGL ES 3 Skinned 3D Exercise Player (TalktoFit MIT)
            Rynpace3DExercisePlayer(
                entry = activeRich3D,
                initialGender = avatarGender,
                onSelectGender = onSelectAvatarGender,
                stageHeightDp = 310,
            )

            val primaryRoles = remember(activeRich3D, meta) {
                if (meta.hasVerifiedVisualGuide && meta.primaryZones.isNotEmpty()) {
                    (meta.primaryZones.map { it.label } + activeRich3D.primaryMuscle)
                        .distinctBy { it.lowercase() }
                } else {
                    listOf(activeRich3D.primaryMuscle)
                }
            }
            val secondaryRoles = remember(activeRich3D, meta) {
                if (meta.hasVerifiedVisualGuide && meta.secondaryZones.isNotEmpty()) {
                    (meta.secondaryZones.map { it.label } + activeRich3D.secondaryMuscles)
                        .distinctBy { it.lowercase() }
                } else {
                    activeRich3D.secondaryMuscles
                }
            }

            // Qualitative Primary / Secondary muscle role breakdown
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .padding(14.dp)
                        .testTag("exercise_muscle_roles_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    primaryRoles.forEach { pri ->
                        MuscleRoleRow(
                            label = pri,
                            roleBadge = "Primary",
                            color = StudioColors3D.PrimaryMidtone
                        )
                    }
                    secondaryRoles.forEach { sec ->
                        MuscleRoleRow(
                            label = sec,
                            roleBadge = "Secondary",
                            color = StudioColors3D.SecondaryMidtone
                        )
                    }
                }
            }

            // Step-by-Step Coaching Cues
            if (displaySteps.isNotEmpty()) {
                Text(
                    androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.tr_technique),
                    modifier = Modifier.testTag("exercise_technique"),
                    style = MaterialTheme.typography.bodyMedium
                )
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Step-by-Step Form Guide",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        displaySteps.forEachIndexed { idx, step ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val verifiedPattern = meta.motionPattern
            if (verifiedPattern == null) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exercise_guide_unavailable_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ViewInAr,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Visual Form Guide Unavailable",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = meta.unavailabilityReason
                                ?: "A verified motion demo and anatomy breakdown are not available for this custom movement yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "You can still log sets, weight, reps, and personal records normally for this exercise.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Fallback when running without assets in isolated JVM tests
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        meta.formSteps.firstOrNull()?.let { cue ->
                            Text(cue, style = MaterialTheme.typography.bodyMedium)
                        }
                        Exercise3DAnimationPlayer(
                            pattern = verifiedPattern,
                            primaryZones = meta.primaryZones,
                            secondaryZones = meta.secondaryZones,
                            gender = avatarGender,
                            onSelectGender = onSelectAvatarGender
                        )
                    }
                }

                if (meta.primaryZones.isNotEmpty() || meta.secondaryZones.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(14.dp)
                                .testTag("exercise_muscle_roles_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            meta.primaryZones.forEach { zone ->
                                MuscleRoleRow(
                                    label = zone.label,
                                    roleBadge = "Primary",
                                    color = StudioColors3D.PrimaryMidtone
                                )
                            }
                            meta.secondaryZones.forEach { zone ->
                                MuscleRoleRow(
                                    label = zone.label,
                                    roleBadge = "Secondary",
                                    color = StudioColors3D.SecondaryMidtone
                                )
                            }
                        }
                    }
                }

                // Step-by-Step Coaching Cues
                if (meta.formSteps.isNotEmpty()) {
                    Text(
                        androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.tr_technique),
                        modifier = Modifier.testTag("exercise_technique"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "How to Perform",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            meta.formSteps.forEachIndexed { idx, step ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Text(
                                        text = step,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            if (meta.breathingCue.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ProteinEmerald.copy(alpha = 0.10f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Air,
                                            contentDescription = null,
                                            tint = ProteinEmerald,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = meta.breathingCue,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MuscleRoleRow(
    label: String,
    roleBadge: String,
    color: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = color.copy(alpha = 0.14f)
        ) {
            Text(
                text = roleBadge,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = color,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
