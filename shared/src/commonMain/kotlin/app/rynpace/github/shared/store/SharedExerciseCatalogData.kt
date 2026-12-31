package app.rynpace.github.shared.store

/**
 * Compact offline catalog of 682 exercises shared across Android and iOS.
 * Chunked into small string tables to stay well under JVM method bytecode limits.
 */
internal object SharedExerciseCatalogData {
    fun loadAll(): List<SharedExerciseItem> {
        val result = ArrayList<SharedExerciseItem>(682)
        appendEncoded(result, chunk0())
        appendEncoded(result, chunk1())
        appendEncoded(result, chunk2())
        appendEncoded(result, chunk3())
        appendEncoded(result, chunk4())
        return result
    }

    private fun appendEncoded(dest: MutableList<SharedExerciseItem>, encoded: String) {
        encoded.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val parts = line.split('|')
            if (parts.size < 9) return@forEach
            dest.add(
                SharedExerciseItem(
                    id = parts[0],
                    name = parts[1],
                    split = parts[2],
                    muscleGroup = parts[3],
                    equipment = parts[4],
                    difficulty = parts[5],
                    primaryMuscles = parts[6].split(',').map { it.trim() }.filter { it.isNotEmpty() },
                    secondaryMuscles = parts[7].split(',').map { it.trim() }.filter { it.isNotEmpty() },
                    formCue = parts[8],
                ),
            )
        }
    }

    private fun chunk0(): String = """
bodyweight-squat|Bodyweight Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Adductors,Hamstrings|Stand with your feet shoulder width apart. You can place your hands behind your head. This will be your starting position.
barbell-squat|Barbell Squat|Legs|Legs|Barbell|Beginner|Quads|Glutes,Adductors,Lower Back|This exercise is best performed inside a squat rack for safety purposes. To begin, first set the bar on a rack to just below shoulder level. Once...
pause-squat|Pause Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Adductors,Lower Back|Set up with bodyweight in a stable, braced stance targeting quads.
front-squat|Front Squat|Legs|Legs|Barbell|Advanced|Quads|Glutes,Adductors,Core|This exercise is best performed inside a squat rack for safety purposes. To begin, first set the bar on a rack that best matches your height. Once...
barbell-banded-back-squat|Barbell Banded Back Squat|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Adductors,Lower Back|Set up with barbell in a stable, braced stance targeting quads.
barbell-box-squats|Barbell Box Squats|Legs|Glutes|Barbell|Intermediate|Glutes|Quads,Hamstrings,Adductors|Set up with barbell in a stable, braced stance targeting glutes.
bodyweight-box-squat|Bodyweight Box Squat|Legs|Legs|Accessory|Beginner|Quads|Glutes,Adductors,Hamstrings|Stand with your feet shoulder width apart. You can place your hands behind your head. This will be your starting position.
barbell-hack-squat|Barbell Hack Squat|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Hamstrings,Forearms|Stand up straight while holding a barbell behind you at arms length and your feet at shoulder width. Tip: A shoulder width grip is best with the...
barbell-thruster|Barbell Thruster|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Front Delts,Triceps|Set up with barbell in a stable, braced stance targeting quads.
belt-squat|Belt Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Adductors,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
bodyweight-squat-to-stand|Bodyweight Squat to Stand|Legs|Legs|Bodyweight|Beginner|Hamstrings|Glutes,Quads,Adductors|Set up with bodyweight in a stable, braced stance targeting hamstrings.
dumbbell-squat|Dumbbell Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Adductors,Forearms|Stand up straight while holding a dumbbell on each hand (palms facing the side of your legs).
dumbbell-sumo-squat|Dumbbell Sumo Squat|Legs|Legs|Dumbbell|Beginner|Adductors|Glutes,Quads,Hamstrings|Stand up straight while holding a dumbbell on each hand (palms facing the side of your legs).
dumbbell-front-squat|Dumbbell Front Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Adductors,Core|Stand up straight while holding a dumbbell on each hand (palms facing the side of your legs).
dumbbell-front-squat-tempo|Dumbbell Front Squat (Tempo)|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Adductors,Core|Set up with dumbbell in a stable, braced stance targeting quads.
heel-elevated-dumbbell-front-squat|Heel Elevated Dumbbell Front Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Adductors,Core|Set up with dumbbell in a stable, braced stance targeting quads.
dumbbell-goblet-squat|Dumbbell Goblet Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Adductors,Core|Stand up straight while holding a dumbbell on each hand (palms facing the side of your legs).
kettlebell-goblet-squat|Kettlebell Goblet Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Adductors,Core|Stand holding a light kettlebell by the horns close to your chest. This will be your starting position.
goblet-squat-prying-hold|Goblet Squat Prying Hold|Legs|Legs|Dumbbell|Beginner|Adductors|Glutes,Quads,Hip Flexors|Set up with dumbbell in a stable, braced stance targeting adductors.
prying-goblet-squat|Prying Goblet Squat|Legs|Legs|Dumbbell|Beginner|Adductors|Glutes,Quads,Hip Flexors|Stand holding a light kettlebell by the horns close to your chest. This will be your starting position.
dumbbell-overhead-squat|Dumbbell Overhead Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Side Delts,Core|Stand up straight while holding a dumbbell on each hand (palms facing the side of your legs).
kettlebell-thruster|Kettlebell Thruster|Legs|Legs|Kettlebell|Intermediate|Quads|Glutes,Front Delts,Triceps|Clean two kettlebells to your shoulders. Clean the kettlebells to your shoulders by extending through the legs and hips as you pull the...
dumbbell-thruster|Dumbbell Thruster|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Front Delts,Triceps|Set up with dumbbell in a stable, braced stance targeting quads.
band-squat|Band Squat|Legs|Legs|Band|Beginner|Quads|Glutes,Adductors,Hamstrings|Set up with band in a stable, braced stance targeting quads.
zercher-squat|Zercher Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Core,Upper Back|Set up with bodyweight in a stable, braced stance targeting quads.
smith-machine-squat|Smith Machine Squat|Legs|Legs|Smith Machine|Beginner|Quads|Glutes,Adductors,Hamstrings|To begin, first set the bar on the height that best matches your height. Once the correct height is chosen and the bar is loaded, step under the...
smith-machine-front-squat|Smith Machine Front Squat|Legs|Legs|Smith Machine|Beginner|Quads|Glutes,Adductors,Core|To begin, first set the bar on the height that best matches your height. Once the correct height is chosen and the bar is loaded, step under the...
squat-to-calf-raise|Squat to Calf Raise|Legs|Legs|Bodyweight|Beginner|Quads|Calves,Glutes|Set up with bodyweight in a stable, braced stance targeting quads.
wall-sit|Wall Sit|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Adductors,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
alternating-barbell-forward-lunges|Alternating Barbell Forward Lunges|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Hamstrings,Adductors|Set up with barbell in a stable, braced stance targeting quads.
forward-lunge|Forward Lunge|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
dumbbell-alternating-forward-lunge|Dumbbell Alternating Forward Lunge|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
dumbbell-goblet-forward-lunge|Dumbbell Goblet Forward Lunge|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
plate-forward-lunge|Plate Forward Lunge|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
barbell-reverse-lunge|Barbell Reverse Lunge|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Hamstrings,Adductors|This exercise is best performed inside a squat rack for safety purposes. To begin, first set the bar on a rack just below shoulder level. Once the...
bodyweight-reverse-lunge|Bodyweight Reverse Lunge|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
bodyweight-alternating-reverse-lunges|Bodyweight Alternating Reverse Lunges|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
dumbbell-reverse-lunge|Dumbbell Reverse Lunge|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
dumbbell-goblet-reverse-lunge|Dumbbell Goblet Reverse Lunge|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
bodyweight-deficit-reverse-lunge|Bodyweight Deficit Reverse Lunge|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
dumbbell-goblet-alternating-curtsy-lunge|Dumbbell Goblet Alternating Curtsy Lunge|Legs|Glutes|Dumbbell|Beginner|Glutes|Quads,Abductors,Adductors|Set up with dumbbell in a stable, braced stance targeting glutes.
kettlebell-alternating-curtsy-lunge|Kettlebell Alternating Curtsy Lunge|Legs|Glutes|Kettlebell|Intermediate|Glutes|Quads,Abductors,Adductors|Set up with kettlebell in a stable, braced stance targeting glutes.
walking-lunge|Walking Lunge|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Begin standing with your feet shoulder width apart and a barbell across your upper back.
barbell-walking-lunge|Barbell Walking Lunge|Legs|Legs|Barbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Begin standing with your feet shoulder width apart and a barbell across your upper back.
dumbbell-walking-lunges|Dumbbell Walking Lunges|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Stand with your torso upright holding two dumbbells in your hands by your sides. This will be your starting position.
kettlebell-walking-lunges|Kettlebell Walking Lunges|Legs|Legs|Kettlebell|Intermediate|Quads|Glutes,Hamstrings,Adductors|Set up with kettlebell in a stable, braced stance targeting quads.
walking-lunge-with-twist|Walking Lunge with Twist|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
barbell-split-squat|Barbell Split Squat|Legs|Legs|Barbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Stand up straight while holding a barbell placed on the back of your shoulders (slightly below the neck). Your feet should be placed wide apart...
dumbbell-goblet-split-squat|Dumbbell Goblet Split Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
split-squat-isometric-hold|Split Squat Isometric Hold|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
front-foot-elevated-split-squat|Front-Foot-Elevated Split Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
barbell-bulgarian-split-squat|Barbell Bulgarian Split Squat|Legs|Legs|Barbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Stand up straight while holding a barbell placed on the back of your shoulders (slightly below the neck). Your feet should be placed wide apart...
bulgarian-split-squat|Bulgarian Split Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
dumbbell-bulgarian-split-squat|Dumbbell Bulgarian Split Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
dumbbell-goblet-bulgarian-split-squat|Dumbbell Goblet Bulgarian Split Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
kettlebell-assisted-bulgarian-split-squat|Kettlebell Assisted Bulgarian Split Squat|Legs|Legs|Kettlebell|Intermediate|Quads|Glutes,Hamstrings,Adductors|Set up with kettlebell in a stable, braced stance targeting quads.
smith-machine-bulgarian-split-squat|Smith Machine Bulgarian Split Squat|Legs|Legs|Smith Machine|Beginner|Quads|Glutes,Hamstrings,Adductors|To begin, first set the bar on the height that best matches your height. Once the correct height is chosen and the bar is loaded, step under the...
bodyweight-step-up|Bodyweight Step-Up|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
dumbbell-step-up-low|Dumbbell Step-Up (Low)|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
dumbbell-step-up-high|Dumbbell Step-Up High|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Hamstrings,Adductors|Set up with dumbbell in a stable, braced stance targeting quads.
step-up-with-knee-drive|Step-Up with Knee Drive|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Adductors|Stand facing a box or bench of an appropriate height with your feet together. This will be your starting position.
barbell-step-up-knee-drive|Barbell Step Up Knee Drive|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Hamstrings,Adductors|Set up with barbell in a stable, braced stance targeting quads.
barbell-front-rack-step-up-knee-drive|Barbell Front Rack Step Up Knee Drive|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Hamstrings,Adductors|Set up with barbell in a stable, braced stance targeting quads.
pistol-squat|Pistol Squat|Legs|Legs|Kettlebell|Advanced|Quads|Glutes,Adductors,Hip Flexors|Pick up a kettlebell with two hands and hold it by the horns. Hold one leg off of the floor and squat down on the other.
assisted-pistol-squat|Assisted Pistol Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Adductors,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting quads.
single-leg-barbell-squat-low-box|Single-Leg Barbell Squat (Low Box)|Legs|Legs|Barbell|Intermediate|Quads|Glutes,Adductors,Hamstrings|Set up with barbell in a stable, braced stance targeting quads.
single-leg-step-down|Single-Leg Step-Down|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Abductors,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
bodyweight-alternating-lateral-lunge|Bodyweight Alternating Lateral Lunge|Legs|Legs|Bodyweight|Beginner|Adductors|Glutes,Quads,Hamstrings|Set up with bodyweight in a stable, braced stance targeting adductors.
dumbbell-lateral-lunge|Dumbbell Lateral Lunge|Legs|Legs|Dumbbell|Beginner|Adductors|Glutes,Quads,Hamstrings|Set up with dumbbell in a stable, braced stance targeting adductors.
cossack-squat|Cossack Squat|Legs|Legs|Bodyweight|Beginner|Adductors|Quads,Glutes,Hamstrings|Set up with bodyweight in a stable, braced stance targeting adductors.
dumbbell-cossack-squat|Dumbbell Cossack Squat|Legs|Legs|Dumbbell|Beginner|Adductors|Quads,Glutes,Hamstrings|Stand up straight while holding a dumbbell on each hand (palms facing the side of your legs).
machine-leg-press|Machine Leg Press|Legs|Legs|Machine|Intermediate|Quads|Glutes,Adductors,Hamstrings|Position a Smith machine bar a couple feet off of the ground. Ensure that it is resting on the safeties. After loading the bar to an appropriate...
machine-45-degree-single-leg-press|Machine 45 Degree Single Leg Press|Legs|Legs|Machine|Beginner|Quads|Glutes,Adductors,Hamstrings|Set up with machine in a stable, braced stance targeting quads.
machine-horizontal-leg-press|Machine Horizontal Leg Press|Legs|Legs|Machine|Intermediate|Quads|Glutes,Adductors,Hamstrings|Position a Smith machine bar a couple feet off of the ground. Ensure that it is resting on the safeties. After loading the bar to an appropriate...
single-leg-press|Single-Leg Press|Legs|Legs|Machine|Beginner|Quads|Glutes,Adductors,Hamstrings|Using a leg press machine, sit down on the machine and place your legs on the platform directly in front of you at a medium (shoulder width) foot...
calf-press|Calf Press|Legs|Calves|Machine|Beginner|Calves||Adjust the seat so that your legs are only slightly bent in the start position. The balls of your feet should be firmly on the platform.
machine-hack-squat|Machine Hack Squat|Legs|Legs|Machine|Beginner|Quads|Glutes,Adductors|Place the back of your torso against the back pad of the machine and hook your shoulders under the shoulder pads provided.
reverse-hack-squat|Reverse Hack Squat|Legs|Glutes|Machine|Beginner|Glutes|Quads,Hamstrings|Place the back of your torso against the back pad of the machine and hook your shoulders under the shoulder pads provided.
pendulum-squat-v-squat|Pendulum Squat / V-Squat|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Adductors|Set up with bodyweight in a stable, braced stance targeting quads.
sissy-squat|Sissy Squat|Legs|Legs|Barbell|Advanced|Quads|Hip Flexors,Core|Standing upright, with feet at shoulder width and toes raised, use one hand to hold onto the beams of a squat rack and the opposite arm to hold a...
machine-goblet-sissy-squat|Machine Goblet Sissy Squat|Legs|Legs|Dumbbell|Beginner|Quads|Glutes,Core|Set up with dumbbell in a stable, braced stance targeting quads.
machine-leg-extension|Machine Leg Extension|Legs|Legs|Machine|Beginner|Quads||Set up with machine in a stable, braced stance targeting quads.
machine-plate-loaded-leg-extension|Machine Plate Loaded Leg Extension|Legs|Legs|Machine|Beginner|Quads||Set up with machine in a stable, braced stance targeting quads.
seated-leg-curl|Seated Leg Curl|Legs|Legs|Machine|Beginner|Hamstrings|Calves|Adjust the machine lever to fit your height and sit on the machine with your back against the back support pad.
lying-leg-curl|Lying Leg Curl|Legs|Legs|Machine|Beginner|Hamstrings|Calves,Glutes|Set up with machine in a stable, braced stance targeting hamstrings.
hamstring-curl|Hamstring Curl|Legs|Legs|Accessory|Beginner|Hamstrings|Calves|Set up with accessory in a stable, braced stance targeting hamstrings.
dumbbell-leg-curl|Dumbbell Leg Curl|Legs|Legs|Dumbbell|Beginner|Hamstrings|Calves,Glutes|Set up with dumbbell in a stable, braced stance targeting hamstrings.
band-leg-curl|Band Leg Curl|Legs|Legs|Band|Beginner|Hamstrings|Calves,Glutes|Set up with band in a stable, braced stance targeting hamstrings.
cable-single-leg-laying-leg-curl|Cable Single Leg Laying Leg Curl|Legs|Legs|Cable|Beginner|Hamstrings|Calves,Glutes|Set up with cable in a stable, braced stance targeting hamstrings.
nordic-hamstring-curl|Nordic Hamstring Curl|Legs|Legs|Accessory|Beginner|Hamstrings|Glutes,Calves,Lower Back|Set up with accessory in a stable, braced stance targeting hamstrings.
eccentric-nordic-assisted|Eccentric Nordic Assisted|Legs|Legs|Bodyweight|Beginner|Hamstrings|Glutes,Calves,Lower Back|Set up with bodyweight in a stable, braced stance targeting hamstrings.
towel-slide-leg-curl|Towel Slide Leg Curl|Legs|Legs|Machine|Beginner|Hamstrings|Glutes,Calves,Lower Back|Set up with machine in a stable, braced stance targeting hamstrings.
dumbbell-curl|Dumbbell Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Stand up straight with a dumbbell in each hand at arm's length. Keep your elbows close to your torso and rotate the palms of your hands until they...
barbell-deadlift|Barbell Deadlift|Legs|Glutes|Barbell|Intermediate|Glutes|Hamstrings,Lower Back,Quads|Stand in front of a loaded barbell.
barbell-rack-pull|Barbell Rack Pull|Pull|Back|Barbell|Intermediate|Lower Back|Glutes,Hamstrings,Traps|Set up with barbell in a stable, braced stance targeting lower back.
snatch-grip-deadlift|Snatch-Grip Deadlift|Legs|Glutes|Barbell|Intermediate|Glutes|Hamstrings,Upper Back,Lower Back|The snatch deadlift strengthens the first pull of the snatch. Begin with a wide snatch grip with the barbell placed on the platform. The feet...
deficit-deadlift|Deficit Deadlift|Legs|Glutes|Barbell|Intermediate|Glutes|Hamstrings,Lower Back,Quads|Begin by having a platform or weight plates that you can stand on, usually 1-3 inches in height. Approach the bar so that it is centered over your...
sumo-deadlift|Sumo Deadlift|Legs|Glutes|Barbell|Intermediate|Glutes|Adductors,Quads,Hamstrings|Begin with a bar loaded on the ground. Approach the bar so that the bar intersects the middle of the feet. The feet should be set very wide, near...
barbell-romanian-deadlift|Barbell Romanian Deadlift|Legs|Legs|Barbell|Intermediate|Hamstrings|Glutes,Lower Back,Adductors|Stand in front of a loaded barbell.
barbell-stiff-leg-deadlifts|Barbell Stiff Leg Deadlifts|Legs|Legs|Barbell|Intermediate|Hamstrings|Glutes,Lower Back,Adductors|Set up with barbell in a stable, braced stance targeting hamstrings.
hip-hinge-speed-romanian-deadlift|Hip Hinge Speed Romanian Deadlift|Legs|Legs|Bodyweight|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with bodyweight in a stable, braced stance targeting hamstrings.
deficit-barbell-romanian-deadlift|Deficit Barbell Romanian Deadlift|Legs|Legs|Barbell|Intermediate|Hamstrings|Glutes,Lower Back,Adductors|Begin standing while holding a bar at arm's length in front of you. You can stand on a raised platform to increase the range of motion.
smith-machine-sumo-romanian-deadlift|Smith Machine Sumo Romanian Deadlift|Legs|Glutes|Smith Machine|Beginner|Glutes|Hamstrings,Adductors,Lower Back|Set up with smith machine in a stable, braced stance targeting glutes.
dumbbell-stiff-leg-deadlift|Dumbbell Stiff Leg Deadlift|Legs|Legs|Dumbbell|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Grasp a couple of dumbbells holding them by your side at arm's length.
deficit-dumbbell-romanian-deadlift|Deficit Dumbbell Romanian Deadlift|Legs|Legs|Dumbbell|Intermediate|Hamstrings|Glutes,Lower Back,Adductors|Begin standing while holding a bar at arm's length in front of you. You can stand on a raised platform to increase the range of motion.
kettlebell-romanian-deadlift|Kettlebell Romanian Deadlift|Legs|Legs|Kettlebell|Intermediate|Hamstrings|Glutes,Lower Back,Adductors|Put a barbell in front of you on the ground and grab it using a pronated (palms facing down) grip that a little wider than shoulder width. Tip:...
dumbbell-deadlift|Dumbbell Deadlift|Legs|Glutes|Dumbbell|Beginner|Glutes|Hamstrings,Lower Back,Quads|Set up with dumbbell in a stable, braced stance targeting glutes.
bodyweight-deadlift|Bodyweight Deadlift|Legs|Legs|Bodyweight|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with bodyweight in a stable, braced stance targeting hamstrings.
dumbbell-cross-body-romanian-deadlift|Dumbbell Cross Body Romanian Deadlift|Legs|Legs|Dumbbell|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with dumbbell in a stable, braced stance targeting hamstrings.
kickstand-dumbbell-romanian-deadlift|Kickstand Dumbbell Romanian Deadlift|Legs|Legs|Dumbbell|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with dumbbell in a stable, braced stance targeting hamstrings.
single-legged-romanian-deadlifts|Single Legged Romanian Deadlifts|Legs|Legs|Bodyweight|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with bodyweight in a stable, braced stance targeting hamstrings.
single-leg-dumbbell-romanian-deadlift|Single-Leg Dumbbell Romanian Deadlift|Legs|Legs|Dumbbell|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with dumbbell in a stable, braced stance targeting hamstrings.
single-leg-dumbbell-romanian-deadlift-deficit|Single-Leg Dumbbell Romanian Deadlift (Deficit)|Legs|Legs|Dumbbell|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with dumbbell in a stable, braced stance targeting hamstrings.
barbell-spinal-jefferson-curl|Barbell Spinal Jefferson Curl|Pull|Back|Barbell|Intermediate|Lower Back|Hamstrings,Glutes,Core|Set up with barbell in a stable, braced stance targeting lower back.
bodyweight-spinal-jefferson-curl|Bodyweight Spinal Jefferson Curl|Pull|Back|Bodyweight|Beginner|Lower Back|Hamstrings,Glutes,Core|Set up with bodyweight in a stable, braced stance targeting lower back.
dumbbell-spinal-jefferson-curl|Dumbbell Spinal Jefferson Curl|Pull|Back|Dumbbell|Beginner|Lower Back|Hamstrings,Glutes,Core|Set up with dumbbell in a stable, braced stance targeting lower back.
kettlebell-spinal-jefferson-curl|Kettlebell Spinal Jefferson Curl|Pull|Back|Kettlebell|Intermediate|Lower Back|Hamstrings,Glutes,Core|Set up with kettlebell in a stable, braced stance targeting lower back.
good-mornings|Good Mornings|Legs|Legs|Barbell|Intermediate|Hamstrings|Glutes,Lower Back,Upper Back|Set up a box in a power rack. The pins should be set at an appropriate height. Begin by stepping under the bar and placing it across the back of...
dumbbell-good-morning|Dumbbell Good Morning|Legs|Legs|Dumbbell|Intermediate|Hamstrings|Glutes,Lower Back,Upper Back|Begin with a bar on a rack at shoulder height. Rack the bar across the rear of your shoulders as you would a power squat, not on top of your...
band-good-morning|Band Good Morning|Legs|Legs|Band|Beginner|Hamstrings|Glutes,Lower Back,Upper Back|Using a 41 inch band, stand on one end, spreading your feet a small amount. Bend at the hips to loop the end of the band behind your neck. This...
band-romanian-deadlift|Band Romanian Deadlift|Legs|Legs|Band|Intermediate|Hamstrings|Glutes,Lower Back,Adductors|Put a barbell in front of you on the ground and grab it using a pronated (palms facing down) grip that a little wider than shoulder width. Tip:...
hip-hinge-drill|Hip Hinge Drill|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings,Lower Back|Set up with bodyweight in a stable, braced stance targeting glutes.
romanian-deadlift-hamstring-sweeps|Romanian Deadlift Hamstring Sweeps|Legs|Legs|Accessory|Beginner|Hamstrings|Glutes,Calves,Lower Back|Set up with accessory in a stable, braced stance targeting hamstrings.
kettlebell-sumo-deadlift|Kettlebell Sumo Deadlift|Legs|Glutes|Kettlebell|Intermediate|Glutes|Adductors,Quads,Hamstrings|Begin with a bar loaded on the ground. Approach the bar so that the bar intersects the middle of the feet. The feet should be set very wide, near...
kettlebell-swing|Kettlebell Swing|Legs|Glutes|Kettlebell|Intermediate|Glutes|Hamstrings,Lower Back,Core|Set up with kettlebell in a stable, braced stance targeting glutes.
trap-bar-deadlift|Trap Bar Deadlift|Legs|Legs|Barbell|Beginner|Quads|Glutes,Hamstrings,Traps|For this exercise load a trap bar, also known as a hex bar, to an appropriate weight resting on the ground. Stand in the center of the apparatus...
dumbbell-farmer-carry|Dumbbell Farmer Carry|Pull|Arms|Dumbbell|Beginner|Forearms|Traps,Core,Glutes|Set up with dumbbell in a stable, braced stance targeting forearms.
kettlebell-farmers-carry|Kettlebell Farmers Carry|Pull|Arms|Kettlebell|Intermediate|Forearms|Traps,Core,Glutes|Set up with kettlebell in a stable, braced stance targeting forearms.
trap-bar-carry|Trap Bar Carry|Pull|Arms|Barbell|Intermediate|Forearms|Traps,Core,Glutes|Set up with barbell in a stable, braced stance targeting forearms.
dumbbell-suitcase-carry|Dumbbell Suitcase Carry|Core|Core|Dumbbell|Beginner|Obliques|Forearms,Core,Traps|Set up with dumbbell in a stable, braced stance targeting obliques.
kettlebell-suitcase-carry|Kettlebell Suitcase Carry|Core|Core|Kettlebell|Intermediate|Obliques|Forearms,Core,Traps|Set up with kettlebell in a stable, braced stance targeting obliques.
cable-pull-through|Cable Pull Through|Legs|Glutes|Cable|Beginner|Glutes|Hamstrings,Lower Back|Begin standing a few feet in front of a low pulley with a rope or handle attached. Face away from the machine, straddling the cable, with your...
band-pull-through|Band Pull Through|Legs|Glutes|Band|Beginner|Glutes|Hamstrings,Lower Back|Begin standing a few feet in front of a low pulley with a rope or handle attached. Face away from the machine, straddling the cable, with your...
lever-romanian-deadlift-plate-loaded|Lever Romanian Deadlift Plate Loaded|Legs|Legs|Bodyweight|Beginner|Hamstrings|Glutes,Lower Back,Adductors|Set up with bodyweight in a stable, braced stance targeting hamstrings.
glute-bridge|Glute Bridge|Legs|Glutes|Bodyweight|Intermediate|Glutes|Hamstrings,Quads,Core|Begin seated on the ground with a loaded barbell over your legs. Using a fat bar or having a pad on the bar can greatly reduce the discomfort...
barbell-glute-bridge|Barbell Glute Bridge|Legs|Glutes|Barbell|Intermediate|Glutes|Hamstrings,Quads,Core|Begin seated on the ground with a loaded barbell over your legs. Using a fat bar or having a pad on the bar can greatly reduce the discomfort...
band-glute-bridge|Band Glute Bridge|Legs|Glutes|Band|Beginner|Glutes|Hamstrings,Quads,Core|Set up with band in a stable, braced stance targeting glutes.
frog-pump|Frog Pump|Legs|Glutes|Bodyweight|Beginner|Glutes|Abductors,Adductors|Set up with bodyweight in a stable, braced stance targeting glutes.
single-leg-glute-bridge|Single Leg Glute Bridge|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings,Core,Abductors|Lay on the floor with your feet flat and knees bent.
barbell-hip-thrust|Barbell Hip Thrust|Legs|Glutes|Barbell|Intermediate|Glutes|Hamstrings,Quads,Core|Begin seated on the ground with a bench directly behind you. Have a loaded barbell over your legs. Using a fat bar or having a pad on the bar can...
    """.trimIndent()

    private fun chunk1(): String = """
b-stance-hip-thrust|B-Stance Hip Thrust|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings,Quads,Core|Set up with bodyweight in a stable, braced stance targeting glutes.
single-leg-hip-thrust|Single-Leg Hip Thrust|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings,Core|Set up with bodyweight in a stable, braced stance targeting glutes.
dumbbell-single-leg-hip-thrust|Dumbbell Single Leg Hip Thrust|Legs|Glutes|Dumbbell|Beginner|Glutes|Hamstrings,Core|Set up with dumbbell in a stable, braced stance targeting glutes.
kettlebell-hip-thrust|Kettlebell Hip Thrust|Legs|Glutes|Kettlebell|Intermediate|Glutes|Hamstrings,Quads,Core|Set up with kettlebell in a stable, braced stance targeting glutes.
dumbbell-heels-elevated-hip-thrust|Dumbbell Heels Elevated Hip Thrust|Legs|Glutes|Dumbbell|Beginner|Glutes|Hamstrings|Set up with dumbbell in a stable, braced stance targeting glutes.
dumbbell-figure-four-heels-elevated-hip-thrust|Dumbbell Figure Four Heels Elevated Hip Thrust|Legs|Glutes|Dumbbell|Beginner|Glutes|Hamstrings,Abductors|Set up with dumbbell in a stable, braced stance targeting glutes.
dumbbell-feet-elevated-glute-bridge|Dumbbell Feet Elevated Glute Bridge|Legs|Glutes|Dumbbell|Beginner|Glutes|Hamstrings,Core|Set up with dumbbell in a stable, braced stance targeting glutes.
machine-hip-thrust|Machine Hip Thrust|Legs|Glutes|Machine|Beginner|Glutes|Hamstrings,Quads,Core|Set up with machine in a stable, braced stance targeting glutes.
single-leg-slider-leg-curl|Single-Leg Slider Leg Curl|Legs|Legs|Machine|Beginner|Hamstrings|Glutes,Calves,Lower Back|Set up with machine in a stable, braced stance targeting hamstrings.
stability-ball-leg-curl|Stability Ball Leg Curl|Legs|Legs|Machine|Beginner|Hamstrings|Glutes,Calves,Core|Begin on the floor laying on your back with your feet on top of the ball.
machine-45-degree-back-extension|Machine 45 Degree Back Extension|Pull|Back|Machine|Beginner|Lower Back|Glutes,Hamstrings|Set up with machine in a stable, braced stance targeting lower back.
back-extension|Back Extension|Pull|Back|Bodyweight|Beginner|Lower Back|Glutes,Hamstrings|Set up with bodyweight in a stable, braced stance targeting lower back.
b-stance-back-extension|B-stance Back Extension|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings,Lower Back|Set up with bodyweight in a stable, braced stance targeting glutes.
dumbbell-back-extension|Dumbbell Back Extension|Pull|Back|Dumbbell|Beginner|Lower Back|Glutes,Hamstrings|Set up with dumbbell in a stable, braced stance targeting lower back.
machine-back-extension|Machine Back Extension|Pull|Back|Machine|Beginner|Lower Back|Glutes,Hamstrings|Set up with machine in a stable, braced stance targeting lower back.
reverse-hyperextension|Reverse Hyperextension|Legs|Glutes|Machine|Intermediate|Glutes|Hamstrings,Lower Back|Place your feet between the pads after loading an appropriate weight. Lay on the top pad, allowing your hips to hang off the back, while grasping...
roman-chair-45-degree-side-bend|Roman Chair 45 Degree Side Bend|Core|Core|Bodyweight|Beginner|Obliques|Core,Lower Back|Set up with bodyweight in a stable, braced stance targeting obliques.
supermans|Supermans|Pull|Back|Bodyweight|Beginner|Lower Back|Glutes,Upper Back,Hamstrings|Set up with bodyweight in a stable, braced stance targeting lower back.
dumbbell-superman|Dumbbell Superman|Pull|Back|Dumbbell|Beginner|Lower Back|Glutes,Upper Back,Hamstrings|Set up with dumbbell in a stable, braced stance targeting lower back.
banded-clamshell|Banded Clamshell|Legs|Legs|Band|Beginner|Abductors|Glutes|Set up with band in a stable, braced stance targeting abductors.
bodyweight-hip-abduction|Bodyweight Hip Abduction|Legs|Legs|Bodyweight|Beginner|Abductors|Glutes|Set up with bodyweight in a stable, braced stance targeting abductors.
band-hip-abduction|Band Hip Abduction|Legs|Legs|Band|Beginner|Abductors|Glutes|Set up with band in a stable, braced stance targeting abductors.
cable-hip-abduction|Cable Hip Abduction|Legs|Legs|Cable|Beginner|Abductors|Glutes|Set up with cable in a stable, braced stance targeting abductors.
standing-cable-hip-abduction|Standing Cable Hip Abduction|Legs|Legs|Cable|Beginner|Abductors|Glutes|Set up with cable in a stable, braced stance targeting abductors.
cable-kickback|Cable Kickback|Legs|Glutes|Cable|Beginner|Glutes|Hamstrings|Set up with cable in a stable, braced stance targeting glutes.
cable-bench-straight-leg-kickback|Cable Bench Straight Leg Kickback|Legs|Glutes|Cable|Beginner|Glutes|Hamstrings|Set up with cable in a stable, braced stance targeting glutes.
glute-kickback-machine|Glute Kickback Machine|Legs|Glutes|Machine|Beginner|Glutes|Hamstrings|Kneel on the floor or an exercise mat and bend at the waist with your arms extended in front of you (perpendicular to the torso) in order to get...
fire-hydrants|Fire Hydrants|Legs|Legs|Bodyweight|Beginner|Abductors|Glutes|Set up with bodyweight in a stable, braced stance targeting abductors.
quadruped-bent-knee-hip-extension|Quadruped Bent Knee Hip Extension|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings|Set up with bodyweight in a stable, braced stance targeting glutes.
hip-circles|Hip Circles|Legs|Legs|Bodyweight|Beginner|Abductors|Hip Flexors,Glutes|Position yourself on your hands and knees on the ground. Maintaining good posture, raise one bent knee off of the ground. This will be your...
machine-hip-abduction|Machine Hip Abduction|Legs|Legs|Machine|Beginner|Abductors|Glutes|Set up with machine in a stable, braced stance targeting abductors.
machine-hip-adduction|Machine Hip Adduction|Legs|Legs|Machine|Beginner|Adductors||Set up with machine in a stable, braced stance targeting adductors.
slider-adductor-slide|Slider Adductor Slide|Legs|Legs|Bodyweight|Beginner|Adductors|Quads,Glutes|Set up with bodyweight in a stable, braced stance targeting adductors.
banded-monster-walk|Banded Monster Walk|Legs|Legs|Band|Beginner|Abductors|Glutes,Quads|Place a band around both ankles and another around both knees. There should be enough tension that they are tight when your feet are shoulder...
kettlebell-calf-raise|Kettlebell Calf Raise|Legs|Calves|Kettlebell|Intermediate|Calves||Set up with kettlebell in a stable, braced stance targeting calves.
single-leg-standing-calf-raise|Single-Leg Standing Calf Raise|Legs|Calves|Bodyweight|Beginner|Calves||Set up with bodyweight in a stable, braced stance targeting calves.
dumbbell-single-leg-calf-raise|Dumbbell Single Leg Calf Raise|Legs|Calves|Dumbbell|Beginner|Calves||With a wide stance, hold a dumbbell with both hands, grasping the head of the dumbbell instead of the handle. Your arms should be extended and...
eccentric-calf-lowers|Eccentric Calf Lowers|Legs|Calves|Bodyweight|Beginner|Calves||Set up with bodyweight in a stable, braced stance targeting calves.
standing-calf-raise-machine|Standing Calf Raise (Machine)|Legs|Calves|Machine|Beginner|Calves||This exercise is best performed inside a squat rack for safety purposes. To begin, first set the bar on a rack that best matches your height. Once...
standing-calf-raise-machine-shrug|Standing Calf Raise Machine Shrug|Pull|Back|Machine|Beginner|Traps|Upper Back|Set up with machine in a stable, braced stance targeting traps.
smith-machine-calf-raise|Smith Machine Calf Raise|Legs|Calves|Smith Machine|Beginner|Calves||Place a block or weight plate below the bar on the Smith machine. Set the bar to a position that best matches your height. Once the correct height...
bent-knee-soleus-raise|Bent Knee Soleus Raise|Legs|Calves|Bodyweight|Beginner|Calves||Lay flat on the floor with your arms next to your sides.
bodyweight-donkey-calf-raise|Bodyweight Donkey Calf Raise|Legs|Calves|Bodyweight|Beginner|Calves||Set up with bodyweight in a stable, braced stance targeting calves.
machine-seated-calf-raise|Machine Seated Calf Raise|Legs|Calves|Machine|Beginner|Calves||Sit on the machine and place your toes on the lower portion of the platform provided with the heels extending off. Choose the toe positioning of...
seated-calf-raise|Seated Calf Raise|Legs|Calves|Machine|Beginner|Calves||Sit on the machine and place your toes on the lower portion of the platform provided with the heels extending off. Choose the toe positioning of...
tibialis-raise|Tibialis Raise|Legs|Legs|Bodyweight|Beginner|Tibialis||Set up with bodyweight in a stable, braced stance targeting tibialis.
dumbbell-tibialis-raise|Dumbbell Tibialis Raise|Legs|Legs|Dumbbell|Beginner|Tibialis||Grab a dumbbell in each arm and stand up straight with your arms extended by your sides with a slight bend at the elbows and your back straight....
banded-eccentric-tibialis-raise|Banded Eccentric Tibialis Raise|Legs|Legs|Band|Beginner|Tibialis||Set up with band in a stable, braced stance targeting tibialis.
barbell-bench-press|Barbell Bench Press|Push|Chest|Barbell|Intermediate|Chest|Front Delts,Triceps|Using a medium width grip (a grip that creates a 90-degree angle in the middle of the movement between the forearms and the upper arms), lift the...
wide-grip-barbell-bench-press|Wide-Grip Barbell Bench Press|Push|Chest|Barbell|Intermediate|Chest|Front Delts,Triceps|Lie back on a flat bench with feet firm on the floor. Using a wide, pronated (palms forward) grip that is around 3 inches away from shoulder width...
barbell-close-grip-bench-press|Barbell Close Grip Bench Press|Push|Arms|Barbell|Beginner|Triceps|Chest,Front Delts|Lie back on a flat bench. Using a close grip (around shoulder width), lift the bar from the rack and hold it straight over you with your arms...
reverse-grip-barbell-bench-press|Reverse-Grip Barbell Bench Press|Push|Chest|Barbell|Beginner|Chest|Triceps,Front Delts|Lie back on a flat bench. Using a medium width grip (a grip that creates a 90-degree angle in the middle of the movement between the forearms and...
barbell-incline-bench-press|Barbell Incline Bench Press|Push|Chest|Barbell|Beginner|Chest|Front Delts,Triceps|Lie back on an incline bench. Using a medium-width grip (a grip that creates a 90-degree angle in the middle of the movement between the forearms...
barbell-high-incline-bench-press|Barbell High Incline Bench Press|Push|Shoulders|Barbell|Intermediate|Front Delts|Chest,Triceps|Set up with barbell in a stable, braced stance targeting front delts.
decline-barbell-bench-press|Decline Barbell Bench Press|Push|Chest|Barbell|Beginner|Chest|Triceps,Front Delts|Secure your legs at the end of the decline bench and slowly lay down on the bench.
smith-machine-bench-press|Smith Machine Bench Press|Push|Chest|Smith Machine|Beginner|Chest|Front Delts,Triceps|Place a flat bench underneath the smith machine. Now place the barbell at a height that you can reach when lying down and your arms are almost...
smith-machine-close-grip-bench-press|Smith Machine Close Grip Bench Press|Push|Arms|Smith Machine|Beginner|Triceps|Chest,Front Delts|Place a flat bench underneath the smith machine. Place the barbell at a height that you can reach when lying down and your arms are almost fully...
smith-machine-incline-bench-press|Smith Machine Incline Bench Press|Push|Chest|Smith Machine|Beginner|Chest|Front Delts,Triceps|Place an incline bench underneath the smith machine. Place the barbell at a height that you can reach when lying down and your arms are almost...
smith-machine-decline-bench-press|Smith Machine Decline Bench Press|Push|Chest|Smith Machine|Beginner|Chest|Triceps,Front Delts|Place a flat bench underneath the smith machine. Now place the barbell at a height that you can reach when lying down and your arms are almost...
jm-press|JM Press|Push|Arms|Barbell|Beginner|Triceps|Chest,Front Delts|Start the exercise the same way you would a close grip bench press. You will lie on a flat bench while holding a barbell at arms length (fully...
barbell-floor-press|Barbell Floor Press|Push|Arms|Barbell|Intermediate|Triceps|Chest,Front Delts|Adjust the j-hooks so they are at the appropriate height to rack the bar. Begin lying on the floor with your head near the end of a power rack....
dumbbell-bench-press|Dumbbell Bench Press|Push|Chest|Dumbbell|Beginner|Chest|Front Delts,Triceps|Lie down on a flat bench with a dumbbell in each hand resting on top of your thighs. The palms of your hands will be facing each other.
dumbbell-incline-bench-press|Dumbbell Incline Bench Press|Push|Chest|Dumbbell|Beginner|Chest|Front Delts,Triceps|Lie down on a flat bench with a dumbbell in each hand resting on top of your thighs. The palms of your hands will be facing each other.
dumbbell-decline-bench-press|Dumbbell Decline Bench Press|Push|Chest|Dumbbell|Beginner|Chest|Triceps,Front Delts|Secure your legs at the end of the decline bench and lie down with a dumbbell on each hand on top of your thighs. The palms of your hand will be...
neutral-grip-dumbbell-bench-press|Neutral-Grip Dumbbell Bench Press|Push|Chest|Dumbbell|Beginner|Chest|Triceps,Front Delts|Take a dumbbell in each hand and lay back onto a flat bench. Your feet should be flat on the floor and your shoulder blades retracted.
dumbbell-neutral-high-incline-bench-press|Dumbbell Neutral High Incline Bench Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Chest,Triceps|Set up with dumbbell in a stable, braced stance targeting front delts.
floor-press|Floor Press|Push|Arms|Barbell|Intermediate|Triceps|Chest,Front Delts|Adjust the j-hooks so they are at the appropriate height to rack the bar. Begin lying on the floor with your head near the end of a power rack....
dumbbell-single-arm-chest-press|Dumbbell Single Arm Chest Press|Push|Chest|Dumbbell|Beginner|Chest|Front Delts,Triceps,Core|Set up with dumbbell in a stable, braced stance targeting chest.
kettlebell-bench-press|Kettlebell Bench Press|Push|Chest|Kettlebell|Intermediate|Chest|Front Delts,Triceps|Set up with kettlebell in a stable, braced stance targeting chest.
kettlebell-incline-bench-press|Kettlebell Incline Bench Press|Push|Chest|Kettlebell|Intermediate|Chest|Front Delts,Triceps|Set up with kettlebell in a stable, braced stance targeting chest.
kettlebell-floor-press|Kettlebell Floor Press|Push|Arms|Kettlebell|Intermediate|Triceps|Chest,Front Delts|Adjust the j-hooks so they are at the appropriate height to rack the bar. Begin lying on the floor with your head near the end of a power rack....
dumbbell-chest-fly|Dumbbell Chest Fly|Push|Chest|Dumbbell|Beginner|Chest|Front Delts,Biceps|Set up with dumbbell in a stable, braced stance targeting chest.
dumbbell-incline-chest-fly|Dumbbell Incline Chest Fly|Push|Chest|Dumbbell|Beginner|Chest|Front Delts,Biceps|Set up with dumbbell in a stable, braced stance targeting chest.
dumbbell-decline-chest-fly|Dumbbell Decline Chest Fly|Push|Chest|Dumbbell|Beginner|Chest|Front Delts,Biceps|Set up with dumbbell in a stable, braced stance targeting chest.
incline-dumbbell-fly-with-twist|Incline Dumbbell Fly with Twist|Push|Chest|Dumbbell|Beginner|Chest|Front Delts,Biceps|Set up with dumbbell in a stable, braced stance targeting chest.
cable-bench-chest-fly|Cable Bench Chest Fly|Push|Chest|Cable|Beginner|Chest|Front Delts,Biceps|Set up with cable in a stable, braced stance targeting chest.
cable-bench-press|Cable Bench Press|Push|Chest|Cable|Beginner|Chest|Front Delts,Triceps|Set up with cable in a stable, braced stance targeting chest.
cable-incline-bench-press|Cable Incline Bench Press|Push|Chest|Cable|Beginner|Chest|Front Delts,Triceps|Adjust the weight to an appropriate amount and be seated, grasping the handles. Your upper arms should be about 45 degrees to the body, with your...
cable-decline-bench-press|Cable Decline Bench Press|Push|Chest|Cable|Beginner|Chest|Triceps,Front Delts|Secure your legs at the end of the decline bench and slowly lay down on the bench.
barbell-pullover|Barbell Pullover|Pull|Back|Barbell|Intermediate|Lats|Chest,Triceps|Set up with barbell in a stable, braced stance targeting lats.
dumbbell-pullover|Dumbbell Pullover|Pull|Back|Dumbbell|Beginner|Lats|Chest,Triceps|Set up with dumbbell in a stable, braced stance targeting lats.
front-raise-and-pullover|Front Raise and Pullover|Pull|Back|Barbell|Beginner|Lats|Chest,Front Delts|Lie on a flat bench while holding a barbell using a palms down grip that is about 15 inches apart.
band-pullover|Band Pullover|Pull|Back|Band|Beginner|Lats|Core,Triceps|Set up with band in a stable, braced stance targeting lats.
barbell-skullcrusher|Barbell Skullcrusher|Push|Arms|Barbell|Intermediate|Triceps||Set up with barbell in a stable, braced stance targeting triceps.
ez-bar-skullcrusher|EZ Bar Skullcrusher|Push|Arms|EZ Bar|Beginner|Triceps||Using a close grip, lift the EZ bar and hold it with your elbows in as you lie on the bench. Your arms should be perpendicular to the floor. This...
dumbbell-skullcrusher|Dumbbell Skullcrusher|Push|Arms|Dumbbell|Beginner|Triceps||Set up with dumbbell in a stable, braced stance targeting triceps.
dumbbell-decline-skullcrusher|Dumbbell Decline Skullcrusher|Push|Arms|Dumbbell|Beginner|Triceps||Set up with dumbbell in a stable, braced stance targeting triceps.
tate-press|Tate Press|Push|Arms|Dumbbell|Intermediate|Triceps|Chest|Lie down on a flat bench with a dumbbell in each hand on top of your thighs. The palms of your hand will be facing each other.
push-up|Push Up|Push|Chest|Bodyweight|Intermediate|Chest|Triceps,Front Delts,Core|Move into a prone position on the floor, supporting your weight on your hands and toes.
wide-push-up|Wide Push-Up|Push|Chest|Bodyweight|Beginner|Chest|Front Delts,Triceps,Core|With your hands wide apart, support your body on your toes and hands in a plank position. Your elbows should be extended and your body straight....
bodyweight-knee-push-ups|Bodyweight Knee Push Ups|Push|Chest|Bodyweight|Beginner|Chest|Triceps,Front Delts,Core|Set up with bodyweight in a stable, braced stance targeting chest.
diamond-push-ups|Diamond Push Ups|Push|Arms|Bodyweight|Beginner|Triceps|Chest,Front Delts,Core|Set up with bodyweight in a stable, braced stance targeting triceps.
incline-push-up|Incline Push Up|Push|Chest|Bodyweight|Beginner|Chest|Triceps,Front Delts,Core|Stand facing bench or sturdy elevated platform. Place hands on edge of bench or platform, slightly wider than shoulder width.
bodyweight-elevated-push-up|Bodyweight Elevated Push Up|Push|Chest|Bodyweight|Beginner|Chest|Triceps,Front Delts,Core|Set up with bodyweight in a stable, braced stance targeting chest.
close-grip-incline-push-up|Close Grip Incline Push-Up|Push|Arms|Bodyweight|Beginner|Triceps|Chest,Front Delts|Stand facing a Smith machine bar or sturdy elevated platform at an appropriate height.
wide-incline-push-up|Wide Incline Push-Up|Push|Chest|Bodyweight|Beginner|Chest|Front Delts,Triceps|Stand facing a Smith machine bar or sturdy elevated platform at an appropriate height.
decline-push-up|Decline Push Up|Push|Chest|Bodyweight|Beginner|Chest|Front Delts,Triceps,Core|Lie on the floor face down and place your hands about 36 inches apart while holding your torso up at arms length. Move your feet up to a box or...
stability-ball-feet-elevated-push-up|Stability Ball Feet Elevated Push-Up|Push|Chest|Accessory|Beginner|Chest|Front Delts,Triceps,Core|Set up with accessory in a stable, braced stance targeting chest.
dumbbell-close-grip-push-up|Dumbbell Close Grip Push-Up|Push|Arms|Dumbbell|Beginner|Triceps|Chest,Front Delts,Core|Stand facing a Smith machine bar or sturdy elevated platform at an appropriate height.
plyometric-kettlebell-push-up|Plyometric Kettlebell Push-Up|Push|Chest|Kettlebell|Intermediate|Chest|Triceps,Front Delts,Core|Set up with kettlebell in a stable, braced stance targeting chest.
reverse-grip-incline-push-up|Reverse Grip Incline Push-Up|Push|Chest|Bodyweight|Beginner|Chest|Biceps,Front Delts,Triceps|Stand facing a Smith machine bar or sturdy elevated platform at an appropriate height.
archer-push-up|Archer Push-Up|Push|Chest|Bodyweight|Beginner|Chest|Triceps,Front Delts,Core|Set up with bodyweight in a stable, braced stance targeting chest.
push-up-plus|Push-Up Plus|Push|Shoulders|Bodyweight|Beginner|Front Delts|Chest,Core,Upper Back|Set up with bodyweight in a stable, braced stance targeting front delts.
plyometric-push-up-test|Plyometric Push-Up Test|Push|Chest|Bodyweight|Beginner|Chest|Triceps,Front Delts,Core|Set up with bodyweight in a stable, braced stance targeting chest.
incline-push-up-depth-jump|Incline Push-Up Depth Jump|Push|Chest|Bodyweight|Beginner|Chest|Triceps,Front Delts,Core|For this drill you will need a box about 12 inches high, and two thick mats or aerobics steps.
pike-push-up|Pike Push-Up|Push|Shoulders|Bodyweight|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with bodyweight in a stable, braced stance targeting front delts.
parallel-bar-dips|Parallel Bar Dips|Push|Chest|Bodyweight|Beginner|Chest|Triceps,Front Delts|Set up with bodyweight in a stable, braced stance targeting chest.
parallel-bar-support-hold|Parallel Bar Support Hold|Push|Arms|Bodyweight|Beginner|Triceps|Front Delts,Lats,Core|Set up with bodyweight in a stable, braced stance targeting triceps.
bench-dips|Bench Dips|Push|Arms|Bodyweight|Beginner|Triceps|Front Delts,Chest|For this exercise you will need to place a bench behind your back. With the bench perpendicular to your body, and while looking away from it, hold...
machine-dips|Machine Dips|Push|Arms|Machine|Beginner|Triceps|Chest,Front Delts|Set up with machine in a stable, braced stance targeting triceps.
machine-chest-press|Machine Chest Press|Push|Chest|Machine|Beginner|Chest|Front Delts,Triceps|Set up with machine in a stable, braced stance targeting chest.
incline-machine-chest-press|Incline Machine Chest Press|Push|Chest|Machine|Beginner|Chest|Front Delts,Triceps|Adjust the weight to an appropriate amount and be seated, grasping the handles. Your upper arms should be about 45 degrees to the body, with your...
decline-machine-chest-press|Decline Machine Chest Press|Push|Chest|Machine|Beginner|Chest|Triceps,Front Delts|Load an appropriate weight onto the pins and adjust the seat for your height. The handles should be near the bottom of the pectorals at the...
lever-incline-single-arm-chest-press|Lever Incline Single Arm Chest Press|Push|Chest|Bodyweight|Beginner|Chest|Front Delts,Triceps,Core|Set up with bodyweight in a stable, braced stance targeting chest.
lever-lying-chest-press-plate-loaded|Lever Lying Chest Press Plate Loaded|Push|Chest|Bodyweight|Beginner|Chest|Front Delts,Triceps|Set up with bodyweight in a stable, braced stance targeting chest.
machine-pec-fly|Machine Pec Fly|Push|Chest|Machine|Beginner|Chest|Front Delts|Set up with machine in a stable, braced stance targeting chest.
reverse-pec-deck|Reverse Pec Deck|Push|Shoulders|Machine|Beginner|Rear Delts|Upper Back,Traps|Set up with machine in a stable, braced stance targeting rear delts.
cable-pec-fly|Cable Pec Fly|Push|Chest|Cable|Beginner|Chest|Front Delts|Set up with cable in a stable, braced stance targeting chest.
cable-high-to-low-fly|Cable High-to-Low Fly|Push|Chest|Cable|Beginner|Chest|Front Delts|Set up with cable in a stable, braced stance targeting chest.
cable-low-to-high-fly|Cable Low-to-High Fly|Push|Chest|Cable|Beginner|Chest|Front Delts|Set up with cable in a stable, braced stance targeting chest.
single-arm-cable-fly|Single-Arm Cable Fly|Push|Chest|Cable|Beginner|Chest|Front Delts,Core|Begin by moving the pulleys to the high position, select the resistance to be used, and take a handle in each hand.
cable-chest-press|Cable Chest Press|Push|Chest|Cable|Beginner|Chest|Front Delts,Triceps|Adjust the weight to an appropriate amount and be seated, grasping the handles. Your upper arms should be about 45 degrees to the body, with your...
cable-standing-single-arm-chest-press|Cable Standing Single Arm Chest Press|Push|Chest|Cable|Beginner|Chest|Front Delts,Triceps,Core|Position dual pulleys to chest height and select an appropriate weight. Stand a foot or two in front of the cables, holding one in each hand. You...
barbell-overhead-press|Barbell Overhead Press|Push|Shoulders|Barbell|Intermediate|Front Delts|Side Delts,Triceps,Traps|Set up with barbell in a stable, braced stance targeting front delts.
seated-barbell-military-press|Seated Barbell Military Press|Push|Shoulders|Barbell|Intermediate|Front Delts|Side Delts,Triceps,Traps|Sit on a Military Press Bench with a bar behind your head and either have a spotter give you the bar (better on the rotator cuff this way) or pick...
z-press|Z Press|Push|Shoulders|Bodyweight|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with bodyweight in a stable, braced stance targeting front delts.
smith-machine-seated-overhead-press|Smith Machine Seated Overhead Press|Push|Shoulders|Smith Machine|Beginner|Front Delts|Side Delts,Triceps,Traps|To begin, place a flat bench (or preferably one with back support) underneath a smith machine. Position the barbell at a height so that when...
behind-the-neck-press|Behind-the-Neck Press|Push|Shoulders|Barbell|Intermediate|Front Delts|Side Delts,Triceps,Traps|Standing with the weight racked on the back of the shoulders, begin with the dip. With your feet directly under your hips, flex the knees without...
bradford-press|Bradford Press|Push|Shoulders|Barbell|Beginner|Front Delts|Side Delts,Triceps,Traps|Place a loaded bar at shoulder level in a rack. With a pronated grip at shoulder width, begin with the bar racked across the front of your...
standing-dumbbell-overhead-press|Standing Dumbbell Overhead Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Triceps,Traps|Standing with your feet shoulder width apart, take a dumbbell in each hand. Raise the dumbbells to head height, the elbows out and about 90...
dumbbell-seated-overhead-press|Dumbbell Seated Overhead Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Triceps,Traps|Grab a couple of dumbbells and sit on a military press bench or a utility bench that has a back support on it as you place the dumbbells upright...
standing-neutral-grip-dumbbell-overhead-press|Standing Neutral Grip Dumbbell Overhead Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with dumbbell in a stable, braced stance targeting front delts.
single-arm-dumbbell-overhead-press|Single-Arm Dumbbell Overhead Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with dumbbell in a stable, braced stance targeting front delts.
dumbbell-single-arm-neutral-overhead-press|Dumbbell Single Arm Neutral Overhead Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with dumbbell in a stable, braced stance targeting front delts.
standing-alternating-dumbbell-overhead-press|Standing Alternating Dumbbell Overhead Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Triceps,Traps|Stand with a dumbbell in each hand. Raise the dumbbells to your shoulders with your palms facing forward and your elbows pointed out. This will be...
two-arm-kettlebell-military-press|Two Arm Kettlebell Military Press|Push|Shoulders|Kettlebell|Intermediate|Front Delts|Side Delts,Triceps,Traps|Clean two kettlebells to your shoulders. Clean the kettlebells to your shoulders by extending through the legs and hips as you swing the...
kettlebell-seated-overhead-press|Kettlebell Seated Overhead Press|Push|Shoulders|Kettlebell|Intermediate|Front Delts|Side Delts,Triceps,Traps|Sit on the floor and spread your legs out comfortably.
single-arm-kettlebell-military-press-to-side|Single Arm Kettlebell Military Press to Side|Push|Shoulders|Kettlebell|Intermediate|Front Delts|Side Delts,Triceps,Traps|Clean a kettlebell to your shoulder. Clean the kettlebell to your shoulder by extending through the legs and hips as you pull the kettlebell...
arnold-press|Arnold Press|Push|Shoulders|Dumbbell|Intermediate|Front Delts|Side Delts,Triceps,Traps|Sit on an exercise bench with back support and hold two dumbbells in front of you at about upper chest level with your palms facing your body and...
dumbbell-push-press|Dumbbell Push Press|Push|Shoulders|Dumbbell|Advanced|Front Delts|Side Delts,Triceps,Quads|Start with the bar resting across the front of the shoulders and the feet about hip-width apart.
    """.trimIndent()

    private fun chunk2(): String = """
kettlebell-push-press|Kettlebell Push Press|Push|Shoulders|Kettlebell|Intermediate|Front Delts|Side Delts,Triceps,Quads|Clean two kettlebells to your shoulders.
selectorized-overhead-press-machine|Selectorized Overhead Press Machine|Push|Shoulders|Machine|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with machine in a stable, braced stance targeting front delts.
machine-plate-loaded-front-military-press|Machine Plate Loaded Front Military Press|Push|Shoulders|Machine|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with machine in a stable, braced stance targeting front delts.
cable-overhead-press|Cable Overhead Press|Push|Shoulders|Cable|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with cable in a stable, braced stance targeting front delts.
band-overhead-press|Band Overhead Press|Push|Shoulders|Band|Beginner|Front Delts|Side Delts,Triceps,Traps|Set up with band in a stable, braced stance targeting front delts.
dumbbell-lateral-raise|Dumbbell Lateral Raise|Push|Shoulders|Dumbbell|Beginner|Side Delts|Front Delts,Traps|Grab a dumbbell in each arm and stand up straight with your arms extended by your sides with a slight bend at the elbows and your back straight....
dumbbell-seated-lateral-raises|Dumbbell Seated Lateral Raises|Push|Shoulders|Dumbbell|Beginner|Side Delts|Front Delts,Traps|Set up with dumbbell in a stable, braced stance targeting side delts.
dumbbell-seated-full-lateral-raise|Dumbbell Seated Full Lateral Raise|Push|Shoulders|Dumbbell|Beginner|Side Delts|Front Delts,Traps|Set up with dumbbell in a stable, braced stance targeting side delts.
band-lateral-raise|Band Lateral Raise|Push|Shoulders|Band|Beginner|Side Delts|Front Delts,Traps|Set up with band in a stable, braced stance targeting side delts.
band-single-arm-lateral-raise|Band Single Arm Lateral Raise|Push|Shoulders|Band|Beginner|Side Delts|Front Delts,Traps|Set up with band in a stable, braced stance targeting side delts.
cable-low-single-arm-lateral-raise|Cable Low Single Arm Lateral Raise|Push|Shoulders|Cable|Beginner|Side Delts|Front Delts,Traps|Set up with cable in a stable, braced stance targeting side delts.
leaning-single-arm-dumbbell-lateral-raise|Leaning Single Arm Dumbbell Lateral Raise|Push|Shoulders|Dumbbell|Beginner|Side Delts|Front Delts,Traps|Set up with dumbbell in a stable, braced stance targeting side delts.
leaning-cable-lateral-raise|Leaning Cable Lateral Raise|Push|Shoulders|Cable|Beginner|Side Delts|Front Delts,Traps|Stand in the middle of two low pulleys that are opposite to each other and place a flat bench right behind you (in perpendicular fashion to you;...
machine-lateral-raise|Machine Lateral Raise|Push|Shoulders|Machine|Beginner|Side Delts|Front Delts,Traps|Set up with machine in a stable, braced stance targeting side delts.
lying-single-arm-lateral-raise|Lying Single Arm Lateral Raise|Push|Shoulders|Dumbbell|Intermediate|Side Delts|Front Delts,Traps|While holding a dumbbell in one hand, lay with your chest down on a flat bench. The other hand can be used to hold to the leg of the bench for...
dumbbell-lying-single-arm-rear-lateral-raise|Dumbbell Lying Single Arm Rear Lateral Raise|Push|Shoulders|Dumbbell|Intermediate|Rear Delts|Upper Back,Side Delts|While holding a dumbbell in one hand, lay with your chest down on a slightly inclined (around 15 degrees when measured from the floor) adjustable...
single-arm-incline-lateral-raise|Single Arm Incline Lateral Raise|Push|Shoulders|Dumbbell|Beginner|Side Delts|Front Delts,Traps|Lie down sideways on an incline bench press with a dumbbell in the hand. Make sure the shoulder is pressing against the incline bench and the arm...
dumbbell-front-raise|Dumbbell Front Raise|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Chest|Pick a couple of dumbbells and stand with a straight torso and the dumbbells on front of your thighs at arms length with the palms of the hand...
barbell-front-raise|Barbell Front Raise|Push|Shoulders|Barbell|Intermediate|Front Delts|Side Delts,Chest|Set up with barbell in a stable, braced stance targeting front delts.
kettlebell-front-raise|Kettlebell Front Raise|Push|Shoulders|Kettlebell|Intermediate|Front Delts|Side Delts,Chest|Set up with kettlebell in a stable, braced stance targeting front delts.
plate-front-raise|Plate Front Raise|Push|Shoulders|Bodyweight|Intermediate|Front Delts|Side Delts,Chest|While standing straight, hold a barbell plate in both hands at the 3 and 9 o'clock positions. Your palms should be facing each other and your arms...
lateral-raise-to-front-raise|Lateral Raise to Front Raise|Push|Shoulders|Bodyweight|Beginner|Side Delts|Front Delts,Traps|Set up with bodyweight in a stable, braced stance targeting side delts.
cable-front-raise|Cable Front Raise|Push|Shoulders|Cable|Beginner|Front Delts|Side Delts,Chest|Select the weight on a low pulley machine and grasp the single hand cable attachment that is attached to the low pulley with your left hand.
dumbbell-incline-front-raise|Dumbbell Incline Front Raise|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Upper Back|Sit down on an incline bench with the incline set anywhere between 30 to 60 degrees while holding a dumbbell on each hand. Tip: You can change the...
dumbbell-laying-reverse-fly|Dumbbell Laying Reverse Fly|Push|Shoulders|Dumbbell|Beginner|Rear Delts|Upper Back,Traps,Side Delts|Set up with dumbbell in a stable, braced stance targeting rear delts.
dumbbell-rear-delt-fly|Dumbbell Rear Delt Fly|Push|Shoulders|Dumbbell|Beginner|Rear Delts|Upper Back,Traps,Side Delts|Adjust the pulleys to the appropriate height and adjust the weight. The pulleys should be above your head.
dumbbell-seated-rear-delt-fly|Dumbbell Seated Rear Delt Fly|Push|Shoulders|Dumbbell|Beginner|Rear Delts|Upper Back,Traps,Side Delts|Set up with dumbbell in a stable, braced stance targeting rear delts.
cable-crossover-rear-delt-fly|Cable Crossover Rear Delt Fly|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back,Traps,Side Delts|Adjust the pulleys to the appropriate height and adjust the weight. The pulleys should be above your head.
prone-y-t-raises|Prone Y T Raises|Pull|Back|Bodyweight|Beginner|Traps|Rear Delts,Upper Back|Set up with bodyweight in a stable, braced stance targeting traps.
anti-gravity-press|Anti Gravity Press|Push|Shoulders|Barbell|Beginner|Front Delts|Rear Delts,Traps,Upper Back|Place a bar on the ground behind the head of an incline bench.
barbell-upright-row|Barbell Upright Row|Push|Shoulders|Barbell|Beginner|Side Delts|Traps,Front Delts,Biceps|Grasp a barbell with an overhand grip that is slightly less than shoulder width. The bar should be resting on the top of your thighs with your...
ez-bar-upright-row|EZ Bar Upright Row|Push|Shoulders|EZ Bar|Beginner|Side Delts|Traps,Front Delts,Biceps|Set up with ez bar in a stable, braced stance targeting side delts.
dumbbell-upright-row|Dumbbell Upright Row|Push|Shoulders|Dumbbell|Beginner|Side Delts|Traps,Front Delts,Biceps|Grasp a dumbbell in each hand with a pronated (palms forward) grip that is slightly less than shoulder width. The dumbbells should be resting on...
dumbbell-single-arm-upright-row|Dumbbell Single Arm Upright Row|Push|Shoulders|Dumbbell|Intermediate|Side Delts|Traps,Front Delts,Biceps|Grab a dumbbell and stand up straight with your arm extended in front of you with a slight bend at the elbows and your back straight. This will be...
cable-upright-row|Cable Upright Row|Push|Shoulders|Cable|Intermediate|Side Delts|Traps,Front Delts,Biceps|Grasp a straight bar cable attachment that is attached to a low pulley with a pronated (palms facing your thighs) grip that is slightly less than...
cable-rope-upright-row|Cable Rope Upright Row|Push|Shoulders|Cable|Intermediate|Side Delts|Traps,Front Delts,Biceps|Grasp a straight bar cable attachment that is attached to a low pulley with a pronated (palms facing your thighs) grip that is slightly less than...
cuban-press|Cuban Press|Push|Shoulders|Dumbbell|Intermediate|Front Delts|Side Delts,Rear Delts,Triceps|Take a dumbbell in each hand with a pronated grip in a standing position. Raise your upper arms so that they are parallel to the floor, allowing...
barbell-shrug|Barbell Shrug|Pull|Back|Barbell|Beginner|Traps|Upper Back,Forearms|Stand up straight with your feet at shoulder width as you hold a barbell with both hands in front of you using a pronated grip (palms facing the...
dumbbell-shrug|Dumbbell Shrug|Pull|Back|Dumbbell|Beginner|Traps|Upper Back,Forearms|Stand erect with a dumbbell on each hand (palms facing your torso), arms extended on the sides.
kettlebell-shrug|Kettlebell Shrug|Pull|Back|Kettlebell|Intermediate|Traps|Upper Back,Forearms|Set up with kettlebell in a stable, braced stance targeting traps.
trap-bar-shrug|Trap Bar Shrug|Pull|Back|Barbell|Intermediate|Traps|Upper Back,Forearms|Set up with barbell in a stable, braced stance targeting traps.
smith-machine-standing-shrugs|Smith Machine Standing Shrugs|Pull|Back|Smith Machine|Beginner|Traps|Upper Back,Forearms|Set up with smith machine in a stable, braced stance targeting traps.
dumbbell-seated-shrug|Dumbbell Seated Shrug|Pull|Back|Dumbbell|Beginner|Traps|Upper Back,Forearms|Stand erect with a dumbbell on each hand (palms facing your torso), arms extended on the sides.
band-shrug|Band Shrug|Pull|Back|Band|Beginner|Traps|Upper Back,Forearms|Set up with band in a stable, braced stance targeting traps.
barbell-behind-the-back-30-degree-shrug|Barbell Behind The Back 30 Degree Shrug|Pull|Back|Barbell|Beginner|Traps|Upper Back,Rear Delts|Stand up straight with your feet at shoulder width as you hold a barbell with both hands behind your back using a pronated grip (palms facing...
cable-30-degree-shrug|Cable 30 Degree Shrug|Pull|Back|Cable|Beginner|Traps|Upper Back,Rear Delts|Set up with cable in a stable, braced stance targeting traps.
band-external-rotation|Band External Rotation|Push|Shoulders|Band|Beginner|Rear Delts|Upper Back|Choke the band around a post. The band should be at the same height as your elbow. Stand with your left side to the band a couple of feet away.
cable-external-rotation|Cable External Rotation|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back|Adjust the cable to the same height as your elbow. Stand with your left side to the band a couple of feet away.
band-internal-rotation-endurance-test|Band Internal Rotation Endurance Test|Push|Shoulders|Band|Beginner|Front Delts|Chest,Lats|Set up with band in a stable, braced stance targeting front delts.
dumbbell-halo|Dumbbell Halo|Push|Shoulders|Dumbbell|Beginner|Front Delts|Side Delts,Core,Triceps|Set up with dumbbell in a stable, braced stance targeting front delts.
kettlebell-halo|Kettlebell Halo|Push|Shoulders|Kettlebell|Beginner|Front Delts|Side Delts,Core,Triceps|Stand tall with your feet hip-width apart. Hold a kettlebell upside down by the horns, with the bell above your hands and close to your chest....
landmine-press|Landmine Press|Push|Shoulders|Bodyweight|Beginner|Front Delts|Chest,Triceps,Core|Set up with bodyweight in a stable, braced stance targeting front delts.
single-arm-landmine-press|Single-Arm Landmine Press|Push|Shoulders|Bodyweight|Beginner|Front Delts|Chest,Triceps,Core|Set up with bodyweight in a stable, braced stance targeting front delts.
overhead-hold-with-load|Overhead Hold with Load|Push|Shoulders|Bodyweight|Beginner|Front Delts|Side Delts,Traps,Core|Set up with bodyweight in a stable, braced stance targeting front delts.
smith-machine-single-arm-shoulder-press-seated-side-on|Smith Machine Single Arm Shoulder Press Seated Side On|Push|Shoulders|Smith Machine|Beginner|Front Delts|Side Delts,Triceps,Core|Set up with smith machine in a stable, braced stance targeting front delts.
broomstick-pass-throughs|Broomstick Pass Throughs|Push|Shoulders|Bodyweight|Beginner|Front Delts|Rear Delts,Chest,Upper Back|Set up with bodyweight in a stable, braced stance targeting front delts.
band-shoulder-dislocates|Band Shoulder Dislocates|Push|Shoulders|Band|Beginner|Front Delts|Rear Delts,Chest,Upper Back|Set up with band in a stable, braced stance targeting front delts.
arm-circles-front-back|Arm Circles Front / Back|Push|Shoulders|Bodyweight|Beginner|Side Delts|Front Delts,Rear Delts,Traps|Set up with bodyweight in a stable, braced stance targeting side delts.
plate-pinch|Plate Pinch|Pull|Arms|Bodyweight|Intermediate|Forearms|Traps|Grab two wide-rimmed plates and put them together with the smooth sides facing outward
barbell-curl|Barbell Curl|Pull|Arms|Barbell|Beginner|Biceps|Forearms|Stand up with your torso upright while holding a barbell at a shoulder-width grip. The palm of your hands should be facing forward and the elbows...
close-grip-barbell-curl|Close-Grip Barbell Curl|Pull|Arms|Barbell|Beginner|Biceps|Forearms|Hold a barbell with both hands, palms up and a few inches apart.
wide-grip-barbell-curl|Wide-Grip Barbell Curl|Pull|Arms|Barbell|Beginner|Biceps|Forearms|Stand up with your torso upright while holding a barbell at the wide outer handle. The palm of your hands should be facing forward. The elbows...
reverse-grip-barbell-curl|Reverse Grip Barbell Curl|Pull|Arms|Barbell|Beginner|Forearms|Biceps|Stand up with your torso upright while holding a barbell at shoulder width with the elbows close to the torso. The palm of your hands should be...
ez-bar-curl|EZ Bar Curl|Pull|Arms|EZ Bar|Beginner|Biceps|Forearms|Stand up straight while holding an EZ curl bar at the wide outer handle. The palms of your hands should be facing forward and slightly tilted...
barbell-drag-curl|Barbell Drag Curl|Pull|Arms|Barbell|Beginner|Biceps|Forearms|Stand up with your torso upright while holding a barbell at a shoulder-width grip. The palm of your hands should be facing forward and the elbows...
dumbbell-hammer-curl|Dumbbell Hammer Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Place the upper part of both arms on top of the preacher bench as you hold a dumbbell in each hand with the palms facing each other (neutral grip).
seated-dumbbell-curl|Seated Dumbbell Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Sit on a flat bench with a dumbbell on each hand being held at arms length. The elbows should be close to the torso.
alternating-hammer-curl|Alternating Hammer Curl|Pull|Arms|Bodyweight|Beginner|Biceps|Forearms|Set up with bodyweight in a stable, braced stance targeting biceps.
cross-body-hammer-curl|Cross-Body Hammer Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Stand up straight with a dumbbell in each hand. Your hands should be down at your side with your palms facing in.
dumbbell-standing-single-arm-curl|Dumbbell Standing Single Arm Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Set up with dumbbell in a stable, braced stance targeting biceps.
dumbbell-standing-single-arm-hammer-curl|Dumbbell Standing Single Arm Hammer Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Set up with dumbbell in a stable, braced stance targeting biceps.
zottman-curl|Zottman Curl|Pull|Arms|Dumbbell|Intermediate|Biceps|Forearms|Stand up with your torso upright and a dumbbell in each hand being held at arms length. The elbows should be close to the torso.
kettlebell-curl|Kettlebell Curl|Pull|Arms|Kettlebell|Intermediate|Biceps|Forearms|Set up with kettlebell in a stable, braced stance targeting biceps.
kettlebell-goblet-curl|Kettlebell Goblet Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Set up with dumbbell in a stable, braced stance targeting biceps.
backpack-curls|Backpack Curls|Pull|Arms|Bodyweight|Beginner|Biceps|Forearms|Set up with bodyweight in a stable, braced stance targeting biceps.
band-curl|Band Curl|Pull|Arms|Band|Beginner|Biceps|Forearms|Set up with band in a stable, braced stance targeting biceps.
cable-bar-curl|Cable Bar Curl|Pull|Arms|Cable|Beginner|Biceps|Forearms|Set up with cable in a stable, braced stance targeting biceps.
cable-bar-reverse-grip-curl|Cable Bar Reverse Grip Curl|Pull|Arms|Cable|Beginner|Forearms|Biceps|Stand up with your torso upright while holding a bar attachment that is attached to a low pulley using a pronated (palms down) and shoulder width...
cable-rope-hammer-curl|Cable Rope Hammer Curl|Pull|Arms|Cable|Beginner|Biceps|Forearms|Set up with cable in a stable, braced stance targeting biceps.
bayesian-curl|Bayesian Curl|Pull|Arms|Bodyweight|Beginner|Biceps|Forearms|Set up with bodyweight in a stable, braced stance targeting biceps.
dumbbell-incline-curl|Dumbbell Incline Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Sit back on an incline bench with a dumbbell in each hand held at arms length. Keep your elbows close to your torso and rotate the palms of your...
dumbbell-incline-hammer-curl|Dumbbell Incline Hammer Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Sit back on an incline bench with a dumbbell in each hand held at arms length. Keep your elbows close to your torso and rotate the palms of your...
spider-curl|Spider Curl|Pull|Arms|EZ Bar|Beginner|Biceps|Forearms|Start out by setting the bar on the part of the preacher bench that you would normally sit on. Make sure to align the barbell properly so that it...
dumbbell-concentration-curl|Dumbbell Concentration Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Set up with dumbbell in a stable, braced stance targeting biceps.
ez-bar-preacher-curl|EZ Bar Preacher Curl|Pull|Arms|EZ Bar|Beginner|Biceps|Forearms|Stand up straight while holding an EZ curl bar at the wide outer handle. The palms of your hands should be facing forward and slightly tilted...
ez-bar-reverse-preacher-curl|EZ Bar Reverse Preacher Curl|Pull|Arms|EZ Bar|Beginner|Forearms|Biceps|Stand up straight while holding an EZ curl bar at the wide outer handle. The palms of your hands should be facing forward and slightly tilted...
dumbbell-preacher-curl|Dumbbell Preacher Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Place the upper part of both arms on top of the preacher bench as you hold a dumbbell in each hand with the palms facing each other (neutral grip).
dumbbell-hammer-preacher-curl|Dumbbell Hammer Preacher Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Place the upper part of both arms on top of the preacher bench as you hold a dumbbell in each hand with the palms facing each other (neutral grip).
machine-preacher-curl|Machine Preacher Curl|Pull|Arms|Machine|Beginner|Biceps|Forearms|To perform this movement you will need a preacher bench and an E-Z bar. Grab the E-Z curl bar at the close inner handle (either have someone hand...
dumbbell-single-arm-incline-bench-preacher-curl|Dumbbell Single Arm Incline Bench Preacher Curl|Pull|Arms|Dumbbell|Beginner|Biceps|Forearms|Set up with dumbbell in a stable, braced stance targeting biceps.
towel-isometric-curls|Towel Isometric Curls|Pull|Arms|Bodyweight|Beginner|Biceps|Forearms|Set up with bodyweight in a stable, braced stance targeting biceps.
cable-bar-pushdown|Cable Bar Pushdown|Push|Arms|Cable|Beginner|Triceps|Forearms|Set up with cable in a stable, braced stance targeting triceps.
reverse-grip-tricep-pushdown|Reverse-Grip Tricep Pushdown|Push|Arms|Cable|Beginner|Triceps|Forearms|Start by setting a bar attachment (straight or e-z) on a high pulley machine.
cable-rope-pushdown|Cable Rope Pushdown|Push|Arms|Cable|Beginner|Triceps|Forearms|Set up with cable in a stable, braced stance targeting triceps.
machine-cable-v-bar-push-downs|Machine Cable V Bar Push Downs|Push|Arms|Cable|Beginner|Triceps|Forearms|Set up with cable in a stable, braced stance targeting triceps.
cable-single-arm-rope-pushdown|Cable Single Arm Rope Pushdown|Push|Arms|Cable|Beginner|Triceps|Forearms|Set up with cable in a stable, braced stance targeting triceps.
cross-body-cable-tricep-extension|Cross Body Cable Tricep Extension|Push|Arms|Cable|Beginner|Triceps||Set up with cable in a stable, braced stance targeting triceps.
cable-rope-overhead-tricep-extension|Cable Rope Overhead Tricep Extension|Push|Arms|Cable|Beginner|Triceps||Attach a rope to the bottom pulley of the pulley machine.
cable-overhead-straight-bar-extensions|Cable Overhead Straight Bar Extensions|Push|Arms|Cable|Beginner|Triceps||Set up with cable in a stable, braced stance targeting triceps.
cable-overhead-tricep-press|Cable Overhead Tricep Press|Push|Arms|Cable|Beginner|Triceps||Set up with cable in a stable, braced stance targeting triceps.
single-arm-overhead-cable-extension|Single-Arm Overhead Cable Extension|Push|Arms|Cable|Beginner|Triceps||Set up with cable in a stable, braced stance targeting triceps.
single-arm-tricep-extension|Single-Arm Tricep Extension|Push|Arms|Bodyweight|Beginner|Triceps||Set up with bodyweight in a stable, braced stance targeting triceps.
dumbbell-seated-overhead-tricep-extension|Dumbbell Seated Overhead Tricep Extension|Push|Arms|Dumbbell|Beginner|Triceps||Set up with dumbbell in a stable, braced stance targeting triceps.
dumbbell-tricep-kickback|Dumbbell Tricep Kickback|Push|Arms|Dumbbell|Beginner|Triceps|Rear Delts|Start with a dumbbell in each hand and your palms facing your torso. Keep your back straight with a slight bend in the knees and bend forward at...
band-tricep-kickbacks|Band Tricep Kickbacks|Push|Arms|Band|Beginner|Triceps|Rear Delts|Set up with band in a stable, braced stance targeting triceps.
cable-tricep-kickback|Cable Tricep Kickback|Push|Arms|Cable|Beginner|Triceps|Rear Delts|Set up with cable in a stable, braced stance targeting triceps.
machine-tricep-extension|Machine Tricep Extension|Push|Arms|Machine|Beginner|Triceps||Set up with machine in a stable, braced stance targeting triceps.
barbell-wrist-curl|Barbell Wrist Curl|Pull|Arms|Barbell|Beginner|Forearms||Stand up with your torso upright while holding a barbell at a shoulder-width grip. The palm of your hands should be facing forward and the elbows...
dumbbell-wrist-curl|Dumbbell Wrist Curl|Pull|Arms|Dumbbell|Beginner|Forearms||Set up with dumbbell in a stable, braced stance targeting forearms.
dumbbell-wrist-extension|Dumbbell Wrist Extension|Pull|Arms|Dumbbell|Beginner|Forearms||Set up with dumbbell in a stable, braced stance targeting forearms.
loaded-wrist-flexor-eccentric|Loaded Wrist Flexor Eccentric|Pull|Arms|Bodyweight|Beginner|Forearms||Set up with bodyweight in a stable, braced stance targeting forearms.
loaded-wrist-extensor-eccentric|Loaded Wrist Extensor Eccentric|Pull|Arms|Bodyweight|Beginner|Forearms||Set up with bodyweight in a stable, braced stance targeting forearms.
cable-wrist-curl|Cable Wrist Curl|Pull|Arms|Cable|Beginner|Forearms||Start out by placing a flat bench in front of a low pulley cable that has a straight bar attachment.
controlled-forearm-pronation-supination|Controlled Forearm Pronation Supination|Pull|Arms|Bodyweight|Beginner|Forearms||Set up with bodyweight in a stable, braced stance targeting forearms.
wrist-roller|Wrist Roller|Pull|Arms|Bodyweight|Beginner|Forearms|Front Delts|To begin, stand straight up grabbing a wrist roller using a pronated grip (palms facing down). Your feet should be shoulder width apart.
barbell-bent-over-row|Barbell Bent Over Row|Pull|Back|Barbell|Beginner|Upper Back|Lats,Rear Delts,Biceps|Holding a barbell with a pronated grip (palms facing down), bend your knees slightly and bring your torso forward, by bending at the waist, while...
barbell-bent-over-row-overhand|Barbell Bent Over Row - Overhand|Pull|Back|Barbell|Beginner|Upper Back|Rear Delts,Lats,Biceps|Holding a barbell with a pronated grip (palms facing down), bend your knees slightly and bring your torso forward, by bending at the waist, while...
underhand-barbell-row|Underhand Barbell Row|Pull|Back|Barbell|Intermediate|Lats|Upper Back,Biceps,Rear Delts|Set up with barbell in a stable, braced stance targeting lats.
yates-row|Yates Row|Pull|Back|Bodyweight|Beginner|Lats|Upper Back,Biceps,Traps|Set up with bodyweight in a stable, braced stance targeting lats.
barbell-rear-delt-row|Barbell Rear Delt Row|Push|Shoulders|Barbell|Beginner|Rear Delts|Upper Back,Traps,Biceps|Stand up straight while holding a barbell using a wide (higher than shoulder width) and overhand (palms facing your body) grip.
smith-machine-bent-over-row|Smith Machine Bent-Over Row|Pull|Back|Smith Machine|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set the barbell attached to the smith machine to a height that is about 2 inches below your knees.
pendlay-row|Pendlay Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting upper back.
dumbbell-row-bilateral|Dumbbell Row Bilateral|Pull|Back|Dumbbell|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with dumbbell in a stable, braced stance targeting upper back.
kettlebell-row|Kettlebell Row|Pull|Back|Kettlebell|Intermediate|Upper Back|Lats,Rear Delts,Biceps|Place two kettlebells in front of your feet. Bend your knees slightly and push your butt out as much as possible. As you bend over to get into the...
backpack-row|Backpack Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting upper back.
band-row|Band Row|Pull|Back|Band|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with band in a stable, braced stance targeting upper back.
kettlebell-gorilla-row|Kettlebell Gorilla Row|Pull|Back|Kettlebell|Intermediate|Upper Back|Lats,Rear Delts,Biceps|Set up with kettlebell in a stable, braced stance targeting upper back.
dumbbell-single-arm-row|Dumbbell Single Arm Row|Pull|Back|Dumbbell|Beginner|Upper Back|Lats,Rear Delts,Biceps|Choose a flat bench and place a dumbbell on each side of it.
kettlebell-single-arm-row|Kettlebell Single Arm Row|Pull|Back|Kettlebell|Intermediate|Upper Back|Lats,Rear Delts,Biceps|Place a kettlebell in front of your feet. Bend your knees slightly and then push your butt out as much as possible as you bend over to get in the...
dumbbell-row-unilateral|Dumbbell Row Unilateral|Pull|Back|Dumbbell|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with dumbbell in a stable, braced stance targeting upper back.
kettlebell-row-single|Kettlebell Row (Single)|Pull|Back|Kettlebell|Intermediate|Upper Back|Lats,Rear Delts,Biceps|Set up with kettlebell in a stable, braced stance targeting upper back.
single-arm-landmine-row|Single-Arm Landmine Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting upper back.
meadows-row|Meadows Row|Pull|Back|Bodyweight|Beginner|Upper Back|Rear Delts,Lats,Traps|Set up with bodyweight in a stable, braced stance targeting upper back.
landmine-t-bar-rows|Landmine T Bar Rows|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting upper back.
chest-supported-dumbbell-row|Chest-Supported Dumbbell Row|Pull|Back|Dumbbell|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with dumbbell in a stable, braced stance targeting upper back.
dumbbell-incline-row-elbows-in|Dumbbell Incline Row (Elbows In)|Pull|Back|Dumbbell|Beginner|Lats|Upper Back,Rear Delts,Biceps|Using a neutral grip, lean into an incline bench.
chest-supported-t-bar-row|Chest-Supported T-Bar Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting upper back.
machine-plate-loaded-t-bar-row|Machine Plate Loaded T Bar Row|Pull|Back|Machine|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with machine in a stable, braced stance targeting upper back.
seal-row|Seal Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Traps|Set up with bodyweight in a stable, braced stance targeting upper back.
lying-cambered-barbell-row|Lying Cambered Barbell Row|Pull|Back|Barbell|Beginner|Upper Back|Lats,Rear Delts,Traps|Place a cambered bar underneath an exercise bench.
    """.trimIndent()

    private fun chunk3(): String = """
inverted-row|Inverted Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Position a bar in a rack to about waist height. You can also use a smith machine.
towel-doorframe-row|Towel Doorframe Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Biceps,Rear Delts|Set up with bodyweight in a stable, braced stance targeting upper back.
kettlebell-renegade-rows|Kettlebell Renegade Rows|Pull|Back|Kettlebell|Intermediate|Upper Back|Lats,Core,Triceps|Set up with kettlebell in a stable, braced stance targeting upper back.
machine-seated-cable-row|Machine Seated Cable Row|Pull|Back|Cable|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with cable in a stable, braced stance targeting upper back.
wide-grip-seated-cable-row|Wide-Grip Seated Cable Row|Pull|Back|Cable|Beginner|Upper Back|Rear Delts,Lats,Biceps|Set up with cable in a stable, braced stance targeting upper back.
straight-bar-bench-mid-row|Straight Bar Bench Mid Row|Pull|Back|Barbell|Beginner|Upper Back|Lats,Rear Delts,Biceps|Place a loaded barbell on the end of a bench. Standing on the bench behind the bar, take a medium, pronated grip. Stand with your hips back and...
cable-supinating-row|Cable Supinating Row|Pull|Back|Cable|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with cable in a stable, braced stance targeting upper back.
cable-seated-single-arm-row|Cable Seated Single Arm Row|Pull|Back|Cable|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with cable in a stable, braced stance targeting upper back.
cable-single-arm-underhand-grip-row|Cable Single Arm Underhand Grip Row|Pull|Back|Cable|Beginner|Lats|Upper Back,Biceps,Rear Delts|Set up with cable in a stable, braced stance targeting lats.
cable-row-bar-standing-row|Cable Row Bar Standing Row|Pull|Back|Cable|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with cable in a stable, braced stance targeting upper back.
cable-single-arm-neutral-grip-row|Cable Single Arm Neutral Grip Row|Pull|Back|Cable|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with cable in a stable, braced stance targeting upper back.
cable-single-arm-rear-delt-row|Cable Single Arm Rear Delt Row|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back,Traps,Biceps|Set up with cable in a stable, braced stance targeting rear delts.
cable-single-arm-high-row-bench-supported|Cable Single Arm High Row Bench Supported|Pull|Back|Cable|Beginner|Lats|Upper Back,Rear Delts,Biceps|Set up with cable in a stable, braced stance targeting lats.
hammer-strength-high-row|Hammer Strength High Row|Pull|Back|Bodyweight|Beginner|Lats|Upper Back,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting lats.
hammer-strength-single-arm-high-row|Hammer Strength Single Arm High Row|Pull|Back|Bodyweight|Beginner|Lats|Upper Back,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting lats.
hammer-strength-iso-lateral-row|Hammer Strength Iso-Lateral Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting upper back.
hammer-strength-single-arm-iso-lateral-row|Hammer Strength Single Arm Iso Lateral Row|Pull|Back|Bodyweight|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting upper back.
machine-neutral-row|Machine Neutral Row|Pull|Back|Machine|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with machine in a stable, braced stance targeting upper back.
machine-underhand-row|Machine Underhand Row|Pull|Back|Machine|Beginner|Lats|Upper Back,Biceps,Rear Delts|Set up with machine in a stable, braced stance targeting lats.
cable-rope-face-pulls|Cable Rope Face Pulls|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back,Traps,Biceps|Set up with cable in a stable, braced stance targeting rear delts.
cable-bar-face-pull|Cable Bar Face Pull|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back,Traps,Biceps|Set up with cable in a stable, braced stance targeting rear delts.
cable-rope-kneeling-face-pull|Cable Rope Kneeling Face Pull|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back,Traps,Biceps|Set up with cable in a stable, braced stance targeting rear delts.
cable-seated-rope-face-pull|Cable Seated Rope Face Pull|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back,Traps,Biceps|Set up with cable in a stable, braced stance targeting rear delts.
band-high-face-pull|Band High Face Pull|Push|Shoulders|Cable|Beginner|Rear Delts|Upper Back,Traps,Biceps|Set up with cable in a stable, braced stance targeting rear delts.
pull-ups|Pull Ups|Pull|Back|Bodyweight|Intermediate|Lats|Upper Back,Biceps,Rear Delts|Attach a weight to a dip belt and secure it around your waist. Grab the pull-up bar with the palms of your hands facing forward. For a medium...
wide-grip-pull-up|Wide-Grip Pull-Up|Pull|Back|Bodyweight|Intermediate|Lats|Upper Back,Biceps,Rear Delts|Grab the pull-up bar with the palms facing forward using a wide grip.
chin-ups|Chin Ups|Pull|Back|Bodyweight|Beginner|Lats|Biceps,Upper Back,Forearms|Set up with bodyweight in a stable, braced stance targeting lats.
neutral-grip-pull-up|Neutral-Grip Pull-Up|Pull|Back|Bodyweight|Beginner|Lats|Biceps,Upper Back,Forearms|Set up with bodyweight in a stable, braced stance targeting lats.
weighted-pull-ups|Weighted Pull Ups|Pull|Back|Bodyweight|Intermediate|Lats|Upper Back,Biceps,Rear Delts|Attach a weight to a dip belt and secure it around your waist. Grab the pull-up bar with the palms of your hands facing forward. For a medium...
band-assisted-pull-up|Band Assisted Pull-Up|Pull|Back|Band|Beginner|Lats|Upper Back,Biceps,Rear Delts|Choke the band around the center of the pullup bar. You can use different bands to provide varying levels of assistance.
foot-assisted-pull-up|Foot Assisted Pull-Up|Pull|Back|Bodyweight|Beginner|Lats|Upper Back,Biceps,Rear Delts|Choke the band around the center of the pullup bar. You can use different bands to provide varying levels of assistance.
machine-assisted-pull-up|Machine Assisted Pull Up|Pull|Back|Machine|Beginner|Lats|Upper Back,Biceps,Rear Delts|Choke the band around the center of the pullup bar. You can use different bands to provide varying levels of assistance.
l-sit-pull-up|L-Sit Pull-Up|Pull|Back|Bodyweight|Beginner|Lats|Upper Back,Biceps,Rear Delts|Set up with bodyweight in a stable, braced stance targeting lats.
dead-hang|Dead Hang|Pull|Arms|Bodyweight|Beginner|Forearms|Lats,Upper Back|Set up with bodyweight in a stable, braced stance targeting forearms.
scapular-pull-up|Scapular Pull-Up|Pull|Back|Bodyweight|Beginner|Traps|Upper Back,Lats|Take a pronated grip on a pull-up bar.
towel-hang|Towel Hang|Pull|Arms|Bodyweight|Beginner|Forearms|Lats,Upper Back|Set up with bodyweight in a stable, braced stance targeting forearms.
muscle-up|Muscle Up|Pull|Back|Bodyweight|Intermediate|Lats|Triceps,Chest,Upper Back|Grip the rings using a false grip, with the base of your palms on top of the rings. Initiate a pull up by pulling the elbows down to your side,...
lat-pulldown|Lat Pulldown|Pull|Back|Cable|Beginner|Lats|Upper Back,Biceps,Rear Delts|Set up with cable in a stable, braced stance targeting lats.
wide-grip-lat-pulldown|Wide-Grip Lat Pulldown|Pull|Back|Cable|Beginner|Lats|Upper Back,Rear Delts,Biceps|Sit down on a pull-down machine with a wide bar attached to the top pulley. Make sure that you adjust the knee pad of the machine to fit your...
narrow-pulldown|Narrow Pulldown|Pull|Back|Cable|Beginner|Lats|Biceps,Upper Back,Forearms|Set up with cable in a stable, braced stance targeting lats.
neutral-grip-lat-pulldown|Neutral-Grip Lat Pulldown|Pull|Back|Cable|Beginner|Lats|Biceps,Upper Back,Forearms|Sit down on a pull-down machine with a wide bar attached to the top pulley. Make sure that you adjust the knee pad of the machine to fit your...
single-arm-lat-pulldown|Single-Arm Lat Pulldown|Pull|Back|Cable|Beginner|Lats|Upper Back,Biceps,Core|Select an appropriate weight and adjust the knee pad to help keep you down. Grasp the handle with a pronated grip. This will be your starting...
band-seated-pulldown|Band Seated Pulldown|Pull|Back|Cable|Beginner|Lats|Upper Back,Biceps,Rear Delts|Set up with cable in a stable, braced stance targeting lats.
band-kneeling-pulldown|Band Kneeling Pulldown|Pull|Back|Cable|Beginner|Lats|Upper Back,Biceps,Rear Delts|Set up with cable in a stable, braced stance targeting lats.
machine-pulldown|Machine Pulldown|Pull|Back|Cable|Beginner|Lats|Upper Back,Biceps,Rear Delts|Set up with cable in a stable, braced stance targeting lats.
lever-lateral-wide-pulldown|Lever Lateral Wide Pulldown|Pull|Back|Cable|Beginner|Lats|Upper Back,Rear Delts,Biceps|Set up with cable in a stable, braced stance targeting lats.
machine-lat-pullover|Machine Lat Pullover|Pull|Back|Machine|Beginner|Lats|Chest,Triceps,Upper Back|Set up with machine in a stable, braced stance targeting lats.
straight-arm-lat-pulldown|Straight-Arm Lat Pulldown|Pull|Back|Cable|Beginner|Lats|Triceps,Chest,Rear Delts|You will start by grabbing the wide bar from the top pulley of a pulldown machine and using a wider than shoulder-width pronated (palms down)...
cable-rope-pullover|Cable Rope Pullover|Pull|Back|Cable|Beginner|Lats|Triceps,Chest,Rear Delts|Set up with cable in a stable, braced stance targeting lats.
crunches|Crunches|Core|Core|Bodyweight|Beginner|Core|Obliques|Lie flat on your back with your feet flat on the ground, or resting on a bench with your knees bent at a 90 degree angle. If you are resting your...
sit-up|Sit-Up|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Obliques|Lie down on the floor placing your feet either under something that will not move or by having a partner hold them. Your legs should be bent at...
dumbbell-situp|Dumbbell Situp|Core|Core|Dumbbell|Beginner|Core|Hip Flexors,Obliques|Set up with dumbbell in a stable, braced stance targeting core.
press-sit-up|Press Sit-Up|Core|Core|Barbell|Advanced|Core|Hip Flexors,Obliques,Chest|To begin, lie down on a bench with a barbell resting on your chest. Position your legs so they are secure on the extension of the abdominal bench....
v-up|V-Up|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Obliques,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
hollow-body-hold|Hollow Body Hold|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Obliques,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
lying-straight-leg-raise|Lying Straight Leg Raise|Core|Core|Bodyweight|Beginner|Core|Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
reverse-crunch|Reverse Crunch|Core|Core|Bodyweight|Beginner|Core|Hip Flexors|Lie down on the floor with your legs fully extended and arms to the side of your torso with the palms on the floor. Your arms should be stationary...
bicycle-crunches|Bicycle Crunches|Core|Core|Bodyweight|Beginner|Core|Obliques,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
dead-bug|Dead Bug|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Front Delts|Begin lying on your back with your hands extended above you toward the ceiling.
dead-bug-weighted|Dead Bug Weighted|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Front Delts|Begin lying on your back with your hands extended above you toward the ceiling.
dumbbell-russian-twist|Dumbbell Russian Twist|Core|Core|Dumbbell|Intermediate|Obliques|Core,Hip Flexors|Lie down on the floor placing your feet either under something that will not move or by having a partner hold them. Your legs should be bent at...
bodyweight-russian-twist|Bodyweight Russian Twist|Core|Core|Bodyweight|Intermediate|Obliques|Core,Hip Flexors|Lie down on the floor placing your feet either under something that will not move or by having a partner hold them. Your legs should be bent at...
decline-crunch|Decline Crunch|Core|Core|Bodyweight|Intermediate|Core|Obliques|Secure your legs at the end of the decline bench and lie down.
decline-sit-up|Decline Sit-Up|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Obliques|Lie down on the floor placing your feet either under something that will not move or by having a partner hold them. Your legs should be bent at...
dumbbell-decline-crunch-behind-head|Dumbbell Decline Crunch Behind Head|Core|Core|Dumbbell|Beginner|Core|Obliques|Set up with dumbbell in a stable, braced stance targeting core.
bench-dragon-flag|Bench Dragon Flag|Core|Core|Bodyweight|Beginner|Core|Lats,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
kneeling-cable-crunch|Kneeling Cable Crunch|Core|Core|Cable|Beginner|Core|Obliques|Kneel below a high pulley that contains a rope attachment.
machine-crunch|Machine Crunch|Core|Core|Machine|Intermediate|Core|Obliques|Select a light resistance and sit down on the ab machine placing your feet under the pads provided and grabbing the top handles. Your arms should...
selectorized-torso-rotation-machine|Selectorized Torso Rotation Machine|Core|Core|Machine|Beginner|Obliques|Core|Set up with machine in a stable, braced stance targeting obliques.
front-plank-on-elbows|Front Plank on Elbows|Core|Core|Bodyweight|Beginner|Core|Front Delts,Glutes,Quads|Set up with bodyweight in a stable, braced stance targeting core.
rkc-plank|RKC Plank|Core|Core|Bodyweight|Beginner|Core|Glutes,Quads,Front Delts|Set up with bodyweight in a stable, braced stance targeting core.
body-saw|Body Saw|Core|Core|Bodyweight|Beginner|Core|Front Delts,Lats,Glutes|Set up with bodyweight in a stable, braced stance targeting core.
hand-plank|Hand Plank|Core|Core|Bodyweight|Beginner|Core|Front Delts,Triceps,Glutes|Set up with bodyweight in a stable, braced stance targeting core.
mountain-climber|Mountain Climber|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Front Delts,Quads|Set up with bodyweight in a stable, braced stance targeting core.
bird-dog|Bird Dog|Core|Core|Bodyweight|Beginner|Core|Glutes,Lower Back,Front Delts|Set up with bodyweight in a stable, braced stance targeting core.
bear-crawl|Bear Crawl|Core|Core|Bodyweight|Beginner|Core|Front Delts,Quads,Triceps|Set up with bodyweight in a stable, braced stance targeting core.
elbow-side-plank|Elbow Side Plank|Core|Core|Bodyweight|Beginner|Obliques|Core,Glutes,Abductors|Set up with bodyweight in a stable, braced stance targeting obliques.
dumbbell-side-plank|Dumbbell Side Plank|Core|Core|Dumbbell|Beginner|Obliques|Core,Side Delts,Abductors|Set up with dumbbell in a stable, braced stance targeting obliques.
side-plank-lateral-raise|Side Plank Lateral Raise|Core|Core|Bodyweight|Beginner|Obliques|Core,Side Delts,Abductors|Pick a couple of dumbbells and stand with a straight torso and the dumbbells by your side at arms length with the palms of the hand facing you....
copenhagen-plank|Copenhagen Plank|Legs|Legs|Bodyweight|Beginner|Adductors|Obliques,Core,Glutes|Set up with bodyweight in a stable, braced stance targeting adductors.
hanging-knee-raises|Hanging Knee Raises|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Forearms|Hang from a pull-up bar using a pronated grip. Your arms and legs should be extended. This will be your starting position.
hanging-leg-raise|Hanging Leg Raise|Core|Core|Bodyweight|Advanced|Core|Hip Flexors,Forearms|Hang from a chin-up bar with both arms extended at arms length in top of you using either a wide grip or a medium grip. The legs should be...
toes-to-bar|Toes-to-Bar|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Lats,Forearms|Set up with bodyweight in a stable, braced stance targeting core.
dip-bar-knee-raise|Dip Bar Knee Raise|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Triceps|Set up with bodyweight in a stable, braced stance targeting core.
weighted-parallel-bar-straight-leg-raise|Weighted Parallel Bar Straight Leg Raise|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Quads,Triceps|Set up with bodyweight in a stable, braced stance targeting core.
l-sit-hold-parallel-bars|L-Sit Hold Parallel Bars|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Quads,Triceps|Set up with bodyweight in a stable, braced stance targeting core.
captains-chair-knee-raise|Captain's Chair Knee Raise|Core|Core|Bodyweight|Beginner|Core|Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
cable-wood-chopper|Cable Wood Chopper|Core|Core|Cable|Beginner|Obliques|Core,Front Delts,Lats|Set up with cable in a stable, braced stance targeting obliques.
standing-high-to-low-cable-chop|Standing High-to-Low Cable Chop|Core|Core|Cable|Beginner|Obliques|Core,Front Delts,Lats|Set up with cable in a stable, braced stance targeting obliques.
cable-standing-low-to-high-wood-chopper|Cable Standing Low To High Wood Chopper|Core|Core|Cable|Beginner|Obliques|Core,Front Delts,Lats|Set up with cable in a stable, braced stance targeting obliques.
band-wood-chopper|Band Wood Chopper|Core|Core|Band|Beginner|Obliques|Core,Front Delts,Lats|Set up with band in a stable, braced stance targeting obliques.
pallof-press|Pallof Press|Core|Core|Cable|Beginner|Obliques|Core,Front Delts|Connect a standard handle to a tower, and—if possible—position the cable to shoulder height. If not, a low pulley will suffice.
cable-pallof-press|Cable Pallof Press|Core|Core|Cable|Beginner|Obliques|Core,Front Delts|Connect a standard handle to a tower, and—if possible—position the cable to shoulder height. If not, a low pulley will suffice.
dumbbell-side-bend|Dumbbell Side Bend|Core|Core|Dumbbell|Beginner|Obliques|Core,Lower Back|Stand up straight while holding a dumbbell on the left hand (palms facing the torso) as you have the right hand holding your waist. Your feet...
cable-side-bend|Cable Side Bend|Core|Core|Cable|Beginner|Obliques|Core,Lower Back|Set up with cable in a stable, braced stance targeting obliques.
power-clean-no-overhead-press|Power Clean - no overhead press|Legs|Glutes|Bodyweight|Beginner|Glutes|Quads,Hamstrings,Traps|Set up with bodyweight in a stable, braced stance targeting glutes.
hang-power-clean|Hang Power Clean|Legs|Glutes|Barbell|Intermediate|Glutes|Quads,Hamstrings,Traps|Begin with a shoulder width, double overhand or hook grip, with the bar hanging at the mid thigh position. Your back should be straight and...
hang-clean|Hang Clean|Legs|Glutes|Barbell|Intermediate|Glutes|Quads,Hamstrings,Traps|Begin with a shoulder width, double overhand or hook grip, with the bar hanging at the mid thigh position. Your back should be straight and...
barbell-clean-and-press|Barbell Clean And Press|Legs|Glutes|Barbell|Intermediate|Glutes|Quads,Hamstrings,Traps|Assume a shoulder-width stance, with knees inside the arms. Now while keeping the back flat, bend at the knees and hips so that you can grab the...
barbell-clean-and-jerk|Barbell Clean and Jerk|Legs|Glutes|Barbell|Advanced|Glutes|Quads,Hamstrings,Traps|With a barbell on the floor close to the shins, take an overhand or hook grip just outside the legs. Lower your hips with the weight focused on...
push-jerk|Push Jerk|Push|Shoulders|Bodyweight|Beginner|Front Delts|Side Delts,Triceps,Quads|Set up with bodyweight in a stable, braced stance targeting front delts.
split-jerk|Split Jerk|Push|Shoulders|Barbell|Intermediate|Front Delts|Side Delts,Triceps,Quads|Standing with the weight racked on the front of the shoulders, begin with the dip. With your feet directly under your hips, flex the knees without...
barbell-snatch|Barbell Snatch|Legs|Glutes|Barbell|Intermediate|Glutes|Quads,Hamstrings,Traps|Set up with barbell in a stable, braced stance targeting glutes.
barbell-power-snatch|Barbell Power Snatch|Legs|Glutes|Barbell|Advanced|Glutes|Quads,Hamstrings,Traps|Begin with a loaded barbell on the floor. The bar should be close to or touching the shins, and a wide grip should be taken on the bar. The feet...
hang-snatch|Hang Snatch|Legs|Glutes|Barbell|Advanced|Glutes|Quads,Hamstrings,Traps|Begin with a wide grip on the bar, with an overhand or hook grip. The feet should be directly below the hips with the feet turned out. Your knees...
barbell-muscle-snatch|Barbell Muscle Snatch|Legs|Glutes|Barbell|Intermediate|Glutes|Quads,Hamstrings,Traps|Begin with a loaded barbell held at the mid thigh position with a wide grip. The feet should be directly below the hips, with the feet turned out...
snatch-pull|Snatch Pull|Legs|Glutes|Barbell|Intermediate|Glutes|Hamstrings,Quads,Traps|With a barbell on the floor close to the shins, take a wide snatch grip. Set your feet so you are balanced across each whole foot, brace your...
snatch-grip-high-pull|Snatch-Grip High Pull|Pull|Back|Bodyweight|Beginner|Traps|Glutes,Side Delts,Upper Back|Set up with bodyweight in a stable, braced stance targeting traps.
single-arm-dumbbell-snatch|Single Arm Dumbbell Snatch|Legs|Glutes|Dumbbell|Beginner|Glutes|Side Delts,Traps,Hamstrings|Set up with dumbbell in a stable, braced stance targeting glutes.
dumbbell-single-arm-clean-and-press|Dumbbell Single Arm Clean And Press|Push|Shoulders|Dumbbell|Beginner|Front Delts|Glutes,Side Delts,Quads|Set up with dumbbell in a stable, braced stance targeting front delts.
double-kettlebell-clean-and-press|Double Kettlebell Clean and Press|Push|Shoulders|Kettlebell|Intermediate|Front Delts|Glutes,Side Delts,Triceps|Assume a shoulder-width stance, with knees inside the arms. Now while keeping the back flat, bend at the knees and hips so that you can grab the...
burpee|Burpee|Legs|Legs|Bodyweight|Beginner|Quads|Chest,Front Delts,Core|Set up with bodyweight in a stable, braced stance targeting quads.
squat-thrusts|Squat Thrusts|Legs|Legs|Bodyweight|Beginner|Quads|Core,Front Delts,Glutes|Set up with bodyweight in a stable, braced stance targeting quads.
devil-press|Devil Press|Push|Shoulders|Bodyweight|Beginner|Front Delts|Glutes,Chest,Hamstrings|Set up with bodyweight in a stable, braced stance targeting front delts.
man-maker|Man Maker|Push|Shoulders|Bodyweight|Beginner|Front Delts|Upper Back,Chest,Quads|Set up with bodyweight in a stable, braced stance targeting front delts.
dumbbell-turkish-get-up|Dumbbell Turkish Get-Up|Push|Shoulders|Dumbbell|Beginner|Side Delts|Core,Glutes,Quads|Set up with dumbbell in a stable, braced stance targeting side delts.
kettlebell-turkish-get-up|Kettlebell Turkish Get-Up|Push|Shoulders|Kettlebell|Intermediate|Side Delts|Core,Glutes,Quads|Lie on your back on the floor and press a kettlebell to the top position by extending the elbow. Bend the knee on the same side as the kettlebell.
dumbbell-windmill|Dumbbell Windmill|Core|Core|Dumbbell|Beginner|Obliques|Glutes,Hamstrings,Side Delts|Set up with dumbbell in a stable, braced stance targeting obliques.
kettlebell-windmill|Kettlebell Windmill|Core|Core|Kettlebell|Intermediate|Obliques|Glutes,Hamstrings,Side Delts|Place a kettlebell in front of your lead foot and clean and press it overhead with your opposite arm. Clean the kettlebell to your shoulder by...
wall-ball|Wall Ball|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Front Delts,Side Delts|Set up with bodyweight in a stable, braced stance targeting quads.
medicine-ball-throw|Medicine Ball Throw|Push|Chest|Accessory|Beginner|Chest|Triceps,Front Delts,Core|This exercise is best done with a partner. If you lack a partner, the ball can be thrown and retrieved or thrown against a wall.
vertical-jump|Vertical Jump|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Calves,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
jump-squats|Jump Squats|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Calves,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
pogo-hops|Pogo Hops|Legs|Calves|Bodyweight|Beginner|Calves|Quads|Set up with bodyweight in a stable, braced stance targeting calves.
tuck-jump|Tuck Jump|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Calves,Hamstrings|Begin in a comfortable standing position with your knees slightly bent. Hold your hands in front of you, palms down with your fingertips together...
snap-down-landing|Snap Down Landing|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Calves,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
jumping-jack|Jumping Jack|Legs|Calves|Bodyweight|Beginner|Calves|Side Delts,Abductors,Quads|Set up with bodyweight in a stable, braced stance targeting calves.
jump-rope|Jump Rope|Legs|Calves|Bodyweight|Beginner|Calves|Quads,Forearms,Core|Set up with bodyweight in a stable, braced stance targeting calves.
box-jump|Box Jump|Legs|Legs|Accessory|Beginner|Quads|Glutes,Calves,Hamstrings|Begin with a box of an appropriate height 1-2 feet in front of you. Stand with your feet should width apart. This will be your starting position.
broad-jump|Broad Jump|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Calves,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
single-leg-hop|Single Leg Hop|Legs|Calves|Bodyweight|Beginner|Calves|Quads,Glutes,Abductors|Arrange a line of cones in front of you. Assume a relaxed standing position, balanced on one leg. Raise the knee of your opposite leg. This will...
timed-side-hop-test|Timed Side Hop Test|Legs|Calves|Bodyweight|Beginner|Calves|Abductors,Quads,Glutes|Set up with bodyweight in a stable, braced stance targeting calves.
skater-bound|Skater Bound|Legs|Glutes|Bodyweight|Beginner|Glutes|Abductors,Quads,Adductors|Set up with bodyweight in a stable, braced stance targeting glutes.
2-to-1-landing|2-to-1 Landing|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Calves,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
suspension-row|Suspension Row|Pull|Back|Accessory|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with accessory in a stable, braced stance targeting upper back.
suspension-biceps-curl|Suspension Biceps Curl|Pull|Arms|Accessory|Beginner|Biceps|Forearms,Core|Set up with accessory in a stable, braced stance targeting biceps.
suspension-reverse-biceps-curl|Suspension Reverse Biceps Curl|Pull|Arms|Accessory|Beginner|Forearms|Biceps,Core|Set up with accessory in a stable, braced stance targeting forearms.
suspension-face-pull|Suspension Face Pull|Push|Shoulders|Cable|Intermediate|Rear Delts|Upper Back,Traps,Core|Facing a high pulley with a rope or dual handles attached, pull the weight directly towards your face, separating your hands as you do so. Keep...
suspension-y-raise|Suspension Y Raise|Push|Shoulders|Accessory|Beginner|Rear Delts|Upper Back,Traps,Core|Set up with accessory in a stable, braced stance targeting rear delts.
suspension-t-fly|Suspension T Fly|Push|Shoulders|Accessory|Beginner|Rear Delts|Upper Back,Traps,Core|Set up with accessory in a stable, braced stance targeting rear delts.
    """.trimIndent()

    private fun chunk4(): String = """
suspension-i-raise|Suspension I Raise|Pull|Back|Accessory|Beginner|Traps|Upper Back,Rear Delts,Core|Set up with accessory in a stable, braced stance targeting traps.
suspension-w-fly|Suspension W Fly|Push|Shoulders|Accessory|Beginner|Rear Delts|Upper Back,Traps,Core|Set up with accessory in a stable, braced stance targeting rear delts.
suspension-shoulder-scarecrow|Suspension Shoulder Scarecrow|Push|Shoulders|Accessory|Beginner|Rear Delts|Upper Back,Traps,Core|Set up with accessory in a stable, braced stance targeting rear delts.
suspension-single-arm-row|Suspension Single Arm Row|Pull|Back|Accessory|Beginner|Upper Back|Lats,Rear Delts,Biceps|Set up with accessory in a stable, braced stance targeting upper back.
suspension-single-arm-biceps-curl|Suspension Single Arm Biceps Curl|Pull|Arms|Accessory|Beginner|Biceps|Forearms,Core|Set up with accessory in a stable, braced stance targeting biceps.
suspension-power-pull|Suspension Power Pull|Pull|Back|Accessory|Beginner|Upper Back|Front Delts,Obliques,Lats|Set up with accessory in a stable, braced stance targeting upper back.
suspension-inverted-row|Suspension Inverted Row|Pull|Back|Accessory|Beginner|Upper Back|Lats,Rear Delts,Biceps|Position a bar in a rack to about waist height. You can also use a smith machine.
suspension-inverted-biceps-curl|Suspension Inverted Biceps Curl|Pull|Arms|Accessory|Beginner|Biceps|Forearms,Upper Back,Core|Set up with accessory in a stable, braced stance targeting biceps.
suspension-squat|Suspension Squat|Legs|Legs|Accessory|Beginner|Quads|Glutes,Hamstrings|Set up with accessory in a stable, braced stance targeting quads.
suspension-squat-row|Suspension Squat Row|Legs|Legs|Accessory|Beginner|Quads|Glutes,Hamstrings,Upper Back|Set up with accessory in a stable, braced stance targeting quads.
suspension-assisted-hip-hinge|Suspension Assisted Hip Hinge|Legs|Legs|Accessory|Beginner|Hamstrings|Glutes,Lower Back|Set up with accessory in a stable, braced stance targeting hamstrings.
suspension-assisted-jump-squat|Suspension Assisted Jump Squat|Legs|Legs|Accessory|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with accessory in a stable, braced stance targeting quads.
suspension-assisted-lateral-lunge|Suspension Assisted Lateral Lunge|Legs|Legs|Accessory|Beginner|Adductors|Quads,Glutes,Abductors|Set up with accessory in a stable, braced stance targeting adductors.
suspension-assisted-reverse-lunge|Suspension Assisted Reverse Lunge|Legs|Legs|Accessory|Beginner|Quads|Glutes,Hamstrings|Set up with accessory in a stable, braced stance targeting quads.
suspension-assisted-single-leg-squat|Suspension Assisted Single Leg Squat|Legs|Legs|Accessory|Beginner|Quads|Glutes,Hamstrings,Abductors|Set up with accessory in a stable, braced stance targeting quads.
suspension-assisted-single-leg-hinge|Suspension Assisted Single Leg Hinge|Legs|Legs|Accessory|Beginner|Hamstrings|Glutes,Abductors,Lower Back|Set up with accessory in a stable, braced stance targeting hamstrings.
suspension-crossing-balance-lunge|Suspension Crossing Balance Lunge|Legs|Glutes|Accessory|Beginner|Glutes|Abductors,Quads,Hamstrings|Set up with accessory in a stable, braced stance targeting glutes.
suspension-resisted-rotation|Suspension Resisted Rotation|Core|Core|Accessory|Beginner|Obliques|Core,Front Delts,Upper Back|Set up with accessory in a stable, braced stance targeting obliques.
suspension-chest-press|Suspension Chest Press|Push|Chest|Accessory|Beginner|Chest|Triceps,Front Delts,Core|Set up with accessory in a stable, braced stance targeting chest.
suspension-chest-fly|Suspension Chest Fly|Push|Chest|Accessory|Beginner|Chest|Front Delts,Core|Set up with accessory in a stable, braced stance targeting chest.
suspension-split-fly|Suspension Split Fly|Push|Chest|Accessory|Beginner|Chest|Front Delts,Core|Set up with accessory in a stable, braced stance targeting chest.
suspension-single-leg-chest-press|Suspension Single Leg Chest Press|Push|Chest|Accessory|Beginner|Chest|Triceps,Front Delts,Core|Set up with accessory in a stable, braced stance targeting chest.
suspension-clock-press|Suspension Clock Press|Push|Chest|Accessory|Beginner|Chest|Triceps,Front Delts,Core|Set up with accessory in a stable, braced stance targeting chest.
suspension-standing-triceps-extension|Suspension Standing Triceps Extension|Push|Arms|Accessory|Beginner|Triceps|Core,Chest|To begin, stand up with a dumbbell held by both hands. Your feet should be about shoulder width apart from each other. Slowly use both hands to...
suspension-kneeling-triceps-extension|Suspension Kneeling Triceps Extension|Push|Arms|Accessory|Intermediate|Triceps|Core,Chest|Place a bench sideways in front of a high pulley machine.
suspension-kneeling-rollout|Suspension Kneeling Rollout|Core|Core|Accessory|Beginner|Core|Lats,Triceps,Front Delts|Set up with accessory in a stable, braced stance targeting core.
suspension-single-arm-chest-press|Suspension Single Arm Chest Press|Push|Chest|Accessory|Beginner|Chest|Triceps,Front Delts,Core|Set up with accessory in a stable, braced stance targeting chest.
suspension-chest-stretch|Suspension Chest Stretch|Push|Chest|Accessory|Beginner|Chest|Front Delts,Biceps|Set up with accessory in a stable, braced stance targeting chest.
suspension-high-plank|Suspension High Plank|Core|Core|Accessory|Beginner|Core|Front Delts,Triceps,Glutes|Set up with accessory in a stable, braced stance targeting core.
suspension-feet-elevated-push-up|Suspension Feet Elevated Push-Up|Push|Chest|Accessory|Beginner|Chest|Front Delts,Triceps,Core|Set up with accessory in a stable, braced stance targeting chest.
suspension-knee-tuck|Suspension Knee Tuck|Core|Core|Accessory|Beginner|Core|Hip Flexors,Front Delts|Set up with accessory in a stable, braced stance targeting core.
suspension-pike|Suspension Pike|Core|Core|Accessory|Beginner|Core|Hip Flexors,Front Delts|Set up with accessory in a stable, braced stance targeting core.
suspension-atomic-push-up|Suspension Atomic Push-Up|Core|Core|Accessory|Beginner|Core|Chest,Triceps,Front Delts|Set up with accessory in a stable, braced stance targeting core.
suspension-mountain-climber|Suspension Mountain Climber|Core|Core|Accessory|Beginner|Core|Hip Flexors,Front Delts|Set up with accessory in a stable, braced stance targeting core.
suspension-body-saw|Suspension Body Saw|Core|Core|Accessory|Beginner|Core|Front Delts,Lats,Glutes|Set up with accessory in a stable, braced stance targeting core.
suspension-inverted-shoulder-press|Suspension Inverted Shoulder Press|Push|Shoulders|Accessory|Beginner|Front Delts|Side Delts,Triceps,Core|Set up with accessory in a stable, braced stance targeting front delts.
suspension-hamstring-curl|Suspension Hamstring Curl|Legs|Legs|Accessory|Beginner|Hamstrings|Glutes,Calves,Core|Set up with accessory in a stable, braced stance targeting hamstrings.
suspension-hip-press|Suspension Hip Press|Legs|Glutes|Accessory|Beginner|Glutes|Hamstrings,Core|Set up with accessory in a stable, braced stance targeting glutes.
suspension-hamstring-stretch|Suspension Hamstring Stretch|Legs|Legs|Accessory|Beginner|Hamstrings|Calves|Lie on your back with one leg extended above you, with the hip at ninety degrees. Keep the other leg flat on the floor.
suspension-lunge|Suspension Lunge|Legs|Legs|Accessory|Beginner|Quads|Glutes,Hamstrings,Abductors|Set up with accessory in a stable, braced stance targeting quads.
suspension-sprinter-start|Suspension Sprinter Start|Legs|Legs|Accessory|Beginner|Quads|Glutes,Hip Flexors,Calves|Set up with accessory in a stable, braced stance targeting quads.
suspension-half-kneeling-hip-flexor-stretch|Suspension Half Kneeling Hip Flexor Stretch|Legs|Legs|Accessory|Beginner|Hip Flexors|Quads|Set up with accessory in a stable, braced stance targeting hip flexors.
suspension-side-plank|Suspension Side Plank|Core|Core|Accessory|Beginner|Obliques|Core,Abductors,Glutes|Set up with accessory in a stable, braced stance targeting obliques.
suspension-burpee|Suspension Burpee|Legs|Legs|Accessory|Beginner|Quads|Chest,Core,Glutes|Set up with accessory in a stable, braced stance targeting quads.
90-90-hip-switches|90/90 Hip Switches|Legs|Glutes|Bodyweight|Beginner|Glutes|Abductors,Adductors,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting glutes.
pilates-mermaid|Pilates Mermaid|Core|Core|Bodyweight|Beginner|Obliques|Lats,Core|Set up with bodyweight in a stable, braced stance targeting obliques.
knee-flexion-extension-range-of-motion|Knee Flexion Extension Range of Motion|Legs|Legs|Bodyweight|Beginner|Quads|Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
supine-overhead-shoulder-flexion-test|Supine Overhead Shoulder Flexion Test|Pull|Back|Bodyweight|Beginner|Lats|Front Delts,Traps|Set up with bodyweight in a stable, braced stance targeting lats.
abdominals-stretch-variation-four|Abdominals Stretch Variation Four|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Lats|Set up with bodyweight in a stable, braced stance targeting core.
thomas-test-hip-extension|Thomas Test Hip Extension|Legs|Legs|Bodyweight|Beginner|Hip Flexors|Quads|Set up with bodyweight in a stable, braced stance targeting hip flexors.
thoracic-extension-over-foam-roller|Thoracic Extension over Foam Roller|Pull|Back|Bodyweight|Beginner|Lower Back|Upper Back,Chest|Set up with bodyweight in a stable, braced stance targeting lower back.
open-book-rotation|Open Book Rotation|Core|Core|Bodyweight|Beginner|Obliques|Upper Back,Chest|Set up with bodyweight in a stable, braced stance targeting obliques.
cat-camel|Cat Camel|Core|Core|Bodyweight|Beginner|Core|Lower Back,Upper Back|Set up with bodyweight in a stable, braced stance targeting core.
quadruped-thoracic-rotation|Quadruped Thoracic Rotation|Core|Core|Bodyweight|Beginner|Obliques|Upper Back,Rear Delts|Set up with bodyweight in a stable, braced stance targeting obliques.
frog-rock-backs|Frog Rock Backs|Legs|Legs|Bodyweight|Beginner|Adductors|Glutes,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting adductors.
prone-press-up-spinal-extension|Prone Press Up Spinal Extension|Pull|Back|Bodyweight|Beginner|Lower Back|Triceps,Core|Set up with bodyweight in a stable, braced stance targeting lower back.
abdominals-stretch-variation-one|Abdominals Stretch Variation One|Core|Core|Bodyweight|Beginner|Core|Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
abdominals-stretch-variation-three|Abdominals Stretch Variation Three|Core|Core|Bodyweight|Beginner|Core|Hip Flexors|Set up with bodyweight in a stable, braced stance targeting core.
abdominals-stretch-variation-two|Abdominals Stretch Variation Two|Core|Core|Bodyweight|Beginner|Core|Hip Flexors,Front Delts|Set up with bodyweight in a stable, braced stance targeting core.
half-kneeling-hip-flexor-rock|Half Kneeling Hip Flexor Rock|Legs|Legs|Bodyweight|Beginner|Hip Flexors|Quads,Glutes|Kneel on a mat and bring your right knee up so the bottom of your foot is on the floor and extend your left leg out behind you so the top of your...
banded-ankle-dorsiflexion-mobilization|Banded Ankle Dorsiflexion Mobilization|Legs|Calves|Band|Beginner|Calves|Tibialis|Set up with band in a stable, braced stance targeting calves.
knee-to-wall-ankle-dorsiflexion-test|Knee to Wall Ankle Dorsiflexion Test|Legs|Calves|Bodyweight|Beginner|Calves|Tibialis|Set up with bodyweight in a stable, braced stance targeting calves.
adductor-groin-stretch|Adductor Groin Stretch|Legs|Legs|Bodyweight|Intermediate|Adductors|Hamstrings|Lie on your back with your feet raised towards the ceiling.
leg-swings-front-to-back|Leg Swings (Front to Back)|Legs|Legs|Bodyweight|Beginner|Hip Flexors|Hamstrings,Glutes|Set up with bodyweight in a stable, braced stance targeting hip flexors.
single-leg-balance|Single Leg Balance|Legs|Glutes|Bodyweight|Beginner|Glutes|Calves,Abductors,Core|Set up with bodyweight in a stable, braced stance targeting glutes.
single-leg-balance-reach|Single Leg Balance Reach|Legs|Glutes|Bodyweight|Beginner|Glutes|Quads,Abductors,Hamstrings|Set up with bodyweight in a stable, braced stance targeting glutes.
walking-knee-hugs|Walking Knee Hugs|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting glutes.
standing-wall-shoulder-opening-stretch|Standing Wall Shoulder Opening Stretch|Push|Chest|Bodyweight|Beginner|Chest|Front Delts,Biceps|Set up with bodyweight in a stable, braced stance targeting chest.
spiderman-stretch|Spiderman Stretch|Legs|Legs|Bodyweight|Beginner|Hip Flexors|Adductors,Glutes,Core|Set up with bodyweight in a stable, braced stance targeting hip flexors.
worlds-greatest-stretch|World’s Greatest Stretch|Legs|Legs|Bodyweight|Intermediate|Hip Flexors|Adductors,Glutes,Core|This is a three-part stretch. Begin by lunging forward, with your front foot flat on the ground and on the toes of your back foot. With your knees...
seated-ankle-circles|Seated Ankle Circles|Legs|Legs|Bodyweight|Beginner|Tibialis|Calves|Use a sturdy object like a squat rack to hold yourself.
seated-chin-tuck-neck-retraction|Seated Chin Tuck Neck Retraction|Pull|Back|Bodyweight|Beginner|Neck|Upper Back|Set up with bodyweight in a stable, braced stance targeting neck.
seated-lateral-neck-flexion-hold|Seated Lateral Neck Flexion Hold|Pull|Back|Bodyweight|Beginner|Neck|Traps|Set up with bodyweight in a stable, braced stance targeting neck.
seated-pelvic-tilt-anterior-posterior|Seated Pelvic Tilt Anterior Posterior|Pull|Back|Bodyweight|Beginner|Lower Back|Core,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting lower back.
seated-shoulder-rolls-scapular-retraction|Seated Shoulder Rolls Scapular Retraction|Pull|Back|Bodyweight|Beginner|Traps|Upper Back|Set up with bodyweight in a stable, braced stance targeting traps.
seated-thoracic-extension-chest-opener|Seated Thoracic Extension Chest Opener|Pull|Back|Bodyweight|Beginner|Upper Back|Chest,Lower Back|Set up with bodyweight in a stable, braced stance targeting upper back.
seated-wrist-extensor-stretch|Seated Wrist Extensor Stretch|Pull|Arms|Bodyweight|Beginner|Forearms||Set up with bodyweight in a stable, braced stance targeting forearms.
seated-wrist-flexor-stretch|Seated Wrist Flexor Stretch|Pull|Arms|Bodyweight|Beginner|Forearms||Set up with bodyweight in a stable, braced stance targeting forearms.
seated-hip-rotation-range-test|Seated Hip Rotation Range Test|Legs|Glutes|Bodyweight|Beginner|Glutes|Abductors,Adductors|Set up with bodyweight in a stable, braced stance targeting glutes.
neck-curl|Neck Curl|Pull|Back|Bodyweight|Beginner|Neck||Set up with bodyweight in a stable, braced stance targeting neck.
neck-extension|Neck Extension|Pull|Back|Bodyweight|Beginner|Neck|Traps,Upper Back|Set up with bodyweight in a stable, braced stance targeting neck.
heel-and-toe-walks|Heel and Toe Walks|Legs|Calves|Bodyweight|Beginner|Calves|Tibialis|Set up with bodyweight in a stable, braced stance targeting calves.
treadmill-run|Treadmill Run|Legs|Legs|Machine|Beginner|Quads|Hamstrings,Glutes,Calves|Set up with machine in a stable, braced stance targeting quads.
incline-treadmill-walk|Incline Treadmill Walk|Legs|Legs|Machine|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with machine in a stable, braced stance targeting quads.
long-run|Long Run|Legs|Legs|Bodyweight|Beginner|Quads|Hamstrings,Glutes,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
tempo-run|Tempo Run|Legs|Legs|Bodyweight|Beginner|Quads|Hamstrings,Glutes,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
running-intervals|Running Intervals|Legs|Legs|Bodyweight|Beginner|Quads|Hamstrings,Glutes,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
running-cooldown|Running Cooldown|Legs|Legs|Bodyweight|Beginner|Quads|Hamstrings,Glutes,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
hill-climb-repeats|Hill Climb Repeats|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
trail-run|Trail Run|Legs|Legs|Bodyweight|Beginner|Quads|Hamstrings,Glutes,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
high-knees-running|High Knees Running|Legs|Legs|Bodyweight|Beginner|Hip Flexors|Quads,Calves,Glutes|Stand upright with your feet hip-width apart. Run in place, driving one knee up toward your chest as high as possible while pumping the opposite arm.
bounds|Bounds|Legs|Glutes|Bodyweight|Beginner|Glutes|Hamstrings,Quads,Calves|Set up with bodyweight in a stable, braced stance targeting glutes.
hiking|Hiking|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Calves|Wearing supportive footwear, walk on natural terrain such as trails, hills, or uneven ground, using trekking poles if desired for stability and to...
single-leg-bound|Single Leg Bound|Legs|Glutes|Bodyweight|Beginner|Glutes|Calves,Quads,Hamstrings|Set up with bodyweight in a stable, braced stance targeting glutes.
lunge-sprint|Lunge Sprint|Legs|Legs|Bodyweight|Intermediate|Quads|Glutes,Calves,Hamstrings|Adjust a bar in a Smith machine to an appropriate height. Position yourself under the bar, racking it across the back of your shoulders. Unrack...
indoor-cycling-spin-bike|Indoor Cycling (Spin Bike)|Legs|Legs|Machine|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with machine in a stable, braced stance targeting quads.
steady-state-ride|Steady State Ride|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
upright-stationary-bike|Upright Stationary Bike|Legs|Legs|Machine|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with machine in a stable, braced stance targeting quads.
cycling-warmup|Cycling Warmup|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
cycling-cooldown|Cycling Cooldown|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
cycling-intervals|Cycling Intervals|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
cycling-sprint|Cycling Sprint|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting quads.
assault-bike|Assault Bike|Legs|Legs|Machine|Beginner|Quads|Glutes,Hamstrings,Chest|Set up with machine in a stable, braced stance targeting quads.
elliptical|Elliptical|Legs|Legs|Machine|Beginner|Quads|Glutes,Hamstrings,Calves|Set up with machine in a stable, braced stance targeting quads.
arc-trainer|Arc Trainer|Legs|Glutes|Bodyweight|Beginner|Glutes|Quads,Hamstrings,Calves|Set up with bodyweight in a stable, braced stance targeting glutes.
stair-climber|Stair Climber|Legs|Glutes|Machine|Beginner|Glutes|Quads,Hamstrings,Calves|Set up with machine in a stable, braced stance targeting glutes.
versaclimber|VersaClimber|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Lats,Front Delts|Set up with bodyweight in a stable, braced stance targeting quads.
steady-state-rowing-machine|Steady-State Rowing Machine|Legs|Legs|Machine|Beginner|Quads|Upper Back,Lats,Hamstrings|Set up with machine in a stable, braced stance targeting quads.
rowing-intervals|Rowing Intervals|Legs|Legs|Bodyweight|Beginner|Quads|Upper Back,Lats,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
rowing-sprint|Rowing Sprint|Legs|Legs|Bodyweight|Beginner|Quads|Upper Back,Lats,Hamstrings|Set up with bodyweight in a stable, braced stance targeting quads.
ski-erg|Ski Erg|Pull|Back|Bodyweight|Beginner|Lats|Triceps,Core,Hamstrings|Set up with bodyweight in a stable, braced stance targeting lats.
battle-ropes|Battle Ropes|Push|Shoulders|Accessory|Beginner|Front Delts|Side Delts,Triceps,Forearms|Set up with accessory in a stable, braced stance targeting front delts.
sled-push-pull|Sled Push/Pull|Legs|Legs|Machine|Beginner|Quads|Glutes,Calves,Hamstrings|Load your pushing sled with the desired weight.
sled-pull|Sled Pull|Legs|Legs|Machine|Beginner|Quads|Glutes,Upper Back,Calves|Set up with machine in a stable, braced stance targeting quads.
shadow-boxing|Shadow Boxing|Push|Shoulders|Accessory|Beginner|Front Delts|Side Delts,Triceps,Core|Stand in a boxing stance with your hands guarding your face and knees slightly bent. Throw combinations of punches into the open air, such as...
freestyle-swim|Freestyle Swim|Pull|Back|Bodyweight|Beginner|Lats|Front Delts,Triceps,Upper Back|Set up with bodyweight in a stable, braced stance targeting lats.
swim-sprint-intervals|Swim Sprint Intervals|Pull|Back|Bodyweight|Beginner|Lats|Front Delts,Triceps,Upper Back|Set up with bodyweight in a stable, braced stance targeting lats.
swim-pull-drill|Swim Pull Drill|Pull|Back|Bodyweight|Beginner|Lats|Triceps,Front Delts,Upper Back|Set up with bodyweight in a stable, braced stance targeting lats.
swim-kick-drill|Swim Kick Drill|Legs|Legs|Bodyweight|Beginner|Quads|Glutes,Hamstrings,Hip Flexors|Set up with bodyweight in a stable, braced stance targeting quads.
backstroke-swim|Backstroke Swim|Pull|Back|Bodyweight|Beginner|Lats|Rear Delts,Upper Back,Front Delts|Set up with bodyweight in a stable, braced stance targeting lats.
breaststroke-swim|Breaststroke Swim|Push|Chest|Bodyweight|Beginner|Chest|Lats,Adductors,Quads|Set up with bodyweight in a stable, braced stance targeting chest.
butterfly-swim|Butterfly Swim|Pull|Back|Bodyweight|Beginner|Lats|Front Delts,Chest,Triceps|Set up with bodyweight in a stable, braced stance targeting lats.
    """.trimIndent()

}
