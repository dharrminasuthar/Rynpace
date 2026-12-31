package app.rynpace.github.shared.store

data class SharedExerciseItem(
    val id: String,
    val name: String,
    val split: String,
    val equipment: String,
    val primaryMuscles: List<String>,
    val secondaryMuscles: List<String>,
    val formCue: String,
    val muscleGroup: String = primaryMuscles.firstOrNull() ?: split,
    val difficulty: String = "Intermediate",
)

/**
 * Rynpace's offline exercise catalog shared across Android and iOS:
 * 49 curated core staples plus the complete 682-exercise offline library.
 */
object SharedExerciseCatalog {
    val CORE_STAPLES: List<SharedExerciseItem> = listOf(
        SharedExerciseItem("barbell-bench-press", "Barbell Bench Press", "Push", "Barbell", listOf("Chest"), listOf("Front Delts", "Triceps"), "Retract shoulder blades, lower under control to mid-chest, drive feet into floor.", "Chest", "Intermediate"),
        SharedExerciseItem("dumbbell-bench-press", "Dumbbell Bench Press", "Push", "Dumbbells", listOf("Chest"), listOf("Front Delts", "Triceps"), "Keep elbows at ~45° from torso and press in a slight inward arc.", "Chest", "Beginner"),
        SharedExerciseItem("dumbbell-incline-bench-press", "Incline Dumbbell Press", "Push", "Dumbbells", listOf("Upper Chest"), listOf("Front Delts", "Triceps"), "Set bench to 30°, pause softly near upper chest, avoid flaring elbows.", "Chest", "Beginner"),
        SharedExerciseItem("cable-pec-fly", "Cable Pec Fly", "Push", "Cable", listOf("Chest"), listOf("Front Delts"), "Maintain a slight elbow bend and squeeze hands together at sternum height.", "Chest", "Beginner"),
        SharedExerciseItem("dumbbell-chest-fly", "Dumbbell Chest Fly", "Push", "Dumbbells", listOf("Chest"), listOf("Front Delts"), "Open arms wide until a controlled pec stretch, then hug up cleanly.", "Chest", "Beginner"),
        SharedExerciseItem("push-up", "Push-Up", "Push", "Bodyweight", listOf("Chest"), listOf("Triceps", "Core"), "Hold a rigid plank line from heels to shoulders; touch chest cleanly.", "Chest", "Beginner"),
        SharedExerciseItem("parallel-bar-dips", "Parallel Bar Dips", "Push", "Bodyweight", listOf("Lower Chest", "Triceps"), listOf("Front Delts"), "Lean slightly forward for chest bias; descend until shoulders are level with elbows.", "Chest", "Intermediate"),
        SharedExerciseItem("barbell-overhead-press", "Barbell Overhead Press", "Push", "Barbell", listOf("Front Delts"), listOf("Side Delts", "Triceps", "Core"), "Brace glutes and abs, press straight over midfoot, finish with head through.", "Shoulders", "Intermediate"),
        SharedExerciseItem("dumbbell-seated-overhead-press", "Seated Dumbbell Overhead Press", "Push", "Dumbbells", listOf("Front Delts"), listOf("Side Delts", "Triceps"), "Keep wrists stacked over elbows and avoid arching lower back.", "Shoulders", "Beginner"),
        SharedExerciseItem("dumbbell-lateral-raise", "Dumbbell Lateral Raise", "Push", "Dumbbells", listOf("Side Delts"), listOf("Traps"), "Lead with elbows to shoulder height; pause briefly without swinging.", "Shoulders", "Beginner"),
        SharedExerciseItem("cable-bar-pushdown", "Cable Bar Pushdown", "Push", "Cable", listOf("Triceps"), listOf("Forearms"), "Pin elbows to ribs and extend fully without leaning over the bar.", "Arms", "Beginner"),
        SharedExerciseItem("cable-rope-pushdown", "Cable Rope Pushdown", "Push", "Cable", listOf("Triceps"), listOf("Forearms"), "Spread the rope ends apart at lockout while keeping upper arms still.", "Arms", "Beginner"),
        SharedExerciseItem("cable-rope-overhead-tricep-extension", "Overhead Rope Tricep Extension", "Push", "Cable", listOf("Triceps Long Head"), listOf("Core"), "Keep elbows high and narrow; get a full stretch behind the head.", "Arms", "Beginner"),
        SharedExerciseItem("ez-bar-skullcrusher", "EZ-Bar Skullcrusher", "Push", "EZ-Bar", listOf("Triceps"), listOf("Forearms"), "Angle upper arms slightly back behind vertical to keep tension at lockout.", "Arms", "Intermediate"),
        SharedExerciseItem("pull-ups", "Pull-Ups", "Pull", "Bodyweight", listOf("Lats"), listOf("Biceps", "Upper Back"), "Initiate by pulling shoulder blades down, drive elbows toward hips.", "Back", "Intermediate"),
        SharedExerciseItem("lat-pulldown", "Lat Pulldown", "Pull", "Cable", listOf("Lats"), listOf("Biceps", "Upper Back"), "Pull bar to upper collarbone with chest proud and zero momentum.", "Back", "Beginner"),
        SharedExerciseItem("barbell-bent-over-row", "Barbell Bent-Over Row", "Pull", "Barbell", listOf("Upper Back", "Lats"), listOf("Rear Delts", "Biceps"), "Hinge to ~45°, keep spine neutral, row bar smoothly to lower ribs.", "Back", "Intermediate"),
        SharedExerciseItem("dumbbell-single-arm-row", "Single-Arm Dumbbell Row", "Pull", "Dumbbells", listOf("Lats"), listOf("Upper Back", "Biceps"), "Pull elbow back toward hip pocket rather than straight up to the shoulder.", "Back", "Beginner"),
        SharedExerciseItem("machine-seated-cable-row", "Seated Cable Row", "Pull", "Cable", listOf("Mid Back", "Lats"), listOf("Biceps", "Rear Delts"), "Sit tall, pull handle to navel, pause 1 second with scapulae retracted.", "Back", "Beginner"),
        SharedExerciseItem("dumbbell-rear-delt-fly", "Dumbbell Rear Delt Fly", "Pull", "Dumbbells", listOf("Rear Delts"), listOf("Upper Back"), "Hinge deeply and sweep weights out wide without shrugging traps.", "Shoulders", "Beginner"),
        SharedExerciseItem("suspension-face-pull", "Face Pull", "Pull", "Cable / Straps", listOf("Rear Delts", "External Rotators"), listOf("Mid Traps"), "Pull toward forehead while externally rotating thumbs backward.", "Shoulders", "Beginner"),
        SharedExerciseItem("barbell-shrug", "Barbell Shrug", "Pull", "Barbell", listOf("Upper Traps"), listOf("Forearms"), "Elevate shoulders straight toward ears, hold 1 second, lower slowly.", "Back", "Beginner"),
        SharedExerciseItem("barbell-curl", "Barbell Curl", "Pull", "Barbell", listOf("Biceps"), listOf("Forearms"), "Keep elbows anchored near ribs; lower for a full 2-second eccentric.", "Arms", "Beginner"),
        SharedExerciseItem("dumbbell-curl", "Dumbbell Curl", "Pull", "Dumbbells", listOf("Biceps"), listOf("Forearms"), "Supinate pinky up through the curl and avoid swinging torso.", "Arms", "Beginner"),
        SharedExerciseItem("dumbbell-hammer-curl", "Dumbbell Hammer Curl", "Pull", "Dumbbells", listOf("Brachialis", "Forearms"), listOf("Biceps"), "Hold neutral thumb-up grip and curl cleanly across the elbow.", "Arms", "Beginner"),
        SharedExerciseItem("dumbbell-preacher-curl", "Dumbbell Preacher Curl", "Pull", "Dumbbells", listOf("Biceps"), listOf("Brachialis"), "Keep triceps flat against pad; stop just short of harsh hyperextension.", "Arms", "Beginner"),
        SharedExerciseItem("barbell-squat", "Barbell Back Squat", "Legs", "Barbell", listOf("Quads", "Glutes"), listOf("Adductors", "Core"), "Brace 360° around waist, track knees over toes, squat to parallel or below.", "Legs", "Intermediate"),
        SharedExerciseItem("dumbbell-goblet-squat", "Dumbbell Goblet Squat", "Legs", "Dumbbells", listOf("Quads", "Glutes"), listOf("Core"), "Hold weight close to sternum and keep torso upright between knees.", "Legs", "Beginner"),
        SharedExerciseItem("bodyweight-squat", "Bodyweight Squat", "Legs", "Bodyweight", listOf("Quads", "Glutes"), listOf("Core"), "Distribute weight across whole foot and maintain steady tempo.", "Legs", "Beginner"),
        SharedExerciseItem("barbell-deadlift", "Barbell Deadlift", "Legs", "Barbell", listOf("Hamstrings", "Glutes", "Back"), listOf("Quads", "Forearms"), "Pull slack out of the bar before lifting, keep bar dragging close to shins.", "Legs", "Intermediate"),
        SharedExerciseItem("barbell-romanian-deadlift", "Barbell Romanian Deadlift", "Legs", "Barbell", listOf("Hamstrings", "Glutes"), listOf("Lower Back"), "Soft knee bend, push hips straight back until deep hamstring stretch.", "Legs", "Intermediate"),
        SharedExerciseItem("barbell-hip-thrust", "Barbell Hip Thrust", "Legs", "Barbell", listOf("Glutes"), listOf("Hamstrings"), "Tuck chin, drive through heels, lock out with ribs down and full glute squeeze.", "Glutes", "Intermediate"),
        SharedExerciseItem("bulgarian-split-squat", "Bulgarian Split Squat", "Legs", "Dumbbells", listOf("Quads", "Glutes"), listOf("Adductors"), "Drop back knee smoothly toward floor; keep front foot planted flat.", "Legs", "Intermediate"),
        SharedExerciseItem("walking-lunge", "Walking Lunge", "Legs", "Dumbbells", listOf("Quads", "Glutes"), listOf("Calves", "Core"), "Step into rail-track stance (not tightrope) and drive through front heel.", "Legs", "Beginner"),
        SharedExerciseItem("machine-leg-press", "45° Leg Press", "Legs", "Machine", listOf("Quads", "Glutes"), listOf("Hamstrings"), "Keep lower back glued to pad throughout the full knee flexion range.", "Legs", "Beginner"),
        SharedExerciseItem("machine-leg-extension", "Leg Extension", "Legs", "Machine", listOf("Quads"), listOf(), "Align knee joint with machine pivot and pause briefly at full extension.", "Legs", "Beginner"),
        SharedExerciseItem("lying-leg-curl", "Lying Leg Curl", "Legs", "Machine", listOf("Hamstrings"), listOf("Calves"), "Keep hips pressed into the bench; curl smoothly without jerking.", "Legs", "Beginner"),
        SharedExerciseItem("standing-calf-raise-machine", "Standing Calf Raise", "Legs", "Machine", listOf("Calves"), listOf(), "Pause 2 seconds at the bottom stretch before pressing onto big toes.", "Calves", "Beginner"),
        SharedExerciseItem("single-leg-standing-calf-raise", "Single-Leg Calf Raise", "Legs", "Bodyweight", listOf("Calves"), listOf(), "Full stretch at bottom, controlled peak squeeze at top.", "Calves", "Beginner"),
        SharedExerciseItem("kettlebell-swing", "Kettlebell Swing", "Legs", "Kettlebell", listOf("Glutes", "Hamstrings"), listOf("Core", "Back"), "Explosive hip hinge snap — arms stay relaxed hooks, never squat the swing.", "Glutes", "Intermediate"),
        SharedExerciseItem("back-extension", "Back Extension", "Legs", "Bodyweight", listOf("Erectors", "Glutes"), listOf("Hamstrings"), "Hinge at hips rather than rounding lumbar spine; stop at neutral alignment.", "Back", "Beginner"),
        SharedExerciseItem("hanging-leg-raise", "Hanging Leg Raise", "Core", "Bodyweight", listOf("Lower Abs"), listOf("Hip Flexors", "Forearms"), "Posteriorly tilt pelvis to curl hips upward rather than just swinging legs.", "Core", "Intermediate"),
        SharedExerciseItem("kneeling-cable-crunch", "Kneeling Cable Crunch", "Core", "Cable", listOf("Abs"), listOf("Obliques"), "Keep hips stationary and flex thoracic spine down toward knees.", "Core", "Beginner"),
        SharedExerciseItem("rkc-plank", "RKC Plank", "Core", "Bodyweight", listOf("Core"), listOf("Glutes", "Shoulders"), "Squeeze glutes hard and pull elbows toward toes for maximal tension.", "Core", "Beginner"),
        SharedExerciseItem("dead-bug", "Dead Bug", "Core", "Bodyweight", listOf("Deep Core"), listOf("Hip Flexors"), "Keep lower back flattened against the floor while extending opposite limbs.", "Core", "Beginner"),
        SharedExerciseItem("dumbbell-russian-twist", "Russian Twist", "Core", "Dumbbells", listOf("Obliques"), listOf("Abs"), "Rotate ribcage cleanly side to side with braced core.", "Core", "Beginner"),
        SharedExerciseItem("suspension-kneeling-rollout", "Ab Rollout", "Core", "Wheel / Straps", listOf("Abs"), listOf("Lats", "Shoulders"), "Tuck pelvis under before extending forward; never let lower back sag.", "Core", "Intermediate"),
        SharedExerciseItem("mountain-climber", "Mountain Climber", "Core", "Bodyweight", listOf("Core", "Conditioning"), listOf("Shoulders"), "Keep hips level and drive knees rapidly beneath chest.", "Core", "Beginner"),
        SharedExerciseItem("burpee", "Burpee", "Core", "Bodyweight", listOf("Full Body", "Conditioning"), listOf("Chest", "Quads"), "Step or jump cleanly into tight plank, press up, and spring tall.", "Core", "Intermediate"),
    )

    val ALL_EXERCISES: List<SharedExerciseItem> by lazy {
        val byId = LinkedHashMap<String, SharedExerciseItem>(700)
        CORE_STAPLES.forEach { byId[it.id] = it }
        SharedExerciseCatalogData.loadAll().forEach { item ->
            if (!byId.containsKey(item.id)) {
                byId[item.id] = item
            }
        }
        byId.values.toList()
    }

    val EQUIPMENT_FILTERS: List<String> = listOf(
        "All",
        "Barbell",
        "Dumbbell",
        "Bodyweight",
        "Cable",
        "Machine",
        "Kettlebell",
        "Band",
    )

    fun findById(id: String): SharedExerciseItem? = ALL_EXERCISES.firstOrNull { it.id == id }

    fun search(
        query: String,
        splitFilter: String = "All",
        equipmentFilter: String = "All",
        includeFullCatalog: Boolean = true,
    ): List<SharedExerciseItem> {
        val q = query.trim().lowercase()
        val equipQ = equipmentFilter.trim().lowercase()
        val source = if (includeFullCatalog) ALL_EXERCISES else CORE_STAPLES
        return source.filter { ex ->
            val matchesSplit = splitFilter == "All" ||
                ex.split.equals(splitFilter, ignoreCase = true) ||
                ex.muscleGroup.equals(splitFilter, ignoreCase = true)
            val matchesEquipment = equipmentFilter == "All" ||
                ex.equipment.lowercase().contains(equipQ)
            val matchesQuery = q.isEmpty() ||
                ex.name.lowercase().contains(q) ||
                ex.equipment.lowercase().contains(q) ||
                ex.muscleGroup.lowercase().contains(q) ||
                ex.difficulty.lowercase().contains(q) ||
                ex.primaryMuscles.any { it.lowercase().contains(q) } ||
                ex.secondaryMuscles.any { it.lowercase().contains(q) }
            matchesSplit && matchesEquipment && matchesQuery
        }
    }
}
