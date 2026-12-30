package app.rynpace.github

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.workout.*
import java.time.LocalDate
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w411dp-h915dp-mdpi")
class TrainingGuideRegressionTest {
    @get:Rule val ui = createComposeRule()
    private val resolver get() = ApplicationProvider.getApplicationContext<Context>().contentResolver
    @Before fun pauseMotion() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }
    @After fun restoreMotion() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    @Test fun eachCatalogLiftHasMovingGeometryAndTechniqueInBothThemes() {
        assertEquals(18, CoreMetricDomain.exerciseCatalog.size)
        assertEquals(19, guideExercises.map { it.name }.distinct().size)
        var index by mutableIntStateOf(0)
        var dark by mutableStateOf(true)
        ui.setContent {
            CoreMetricTheme(darkTheme = dark) {
                val ex = guideExercises[index]
                key(index, dark) {
                    ExerciseFormGuideContent(ex.name, ex.muscleGroup, onDismiss = {})
                }
            }
        }
        for (mode in listOf(true, false)) {
            guideExercises.forEachIndexed { i, ex ->
                val meta = ExerciseGuideCatalog.resolve(ex.name, ex.muscleGroup)
                assertTrue(ex.name, meta.hasVerifiedVisualGuide && meta.formSteps.isNotEmpty())
                val gender = if (mode) AvatarGender.MALE else AvatarGender.FEMALE
                fun scene(phase: Float) = Exercise3DKinematics.buildScenePrimitives(
                    meta.motionPattern!!, phase, meta.primaryZones, meta.secondaryZones, gender)
                val first = scene(.05f)
                assertTrue(ex.name, first.second.isNotEmpty())
                assertNotEquals(ex.name, first.first, scene(.50f).first)
                ui.runOnIdle { index = i; dark = mode }
                for (tag in listOf("exercise_3d_viewport", "exercise_3d_scrubber", "exercise_muscle_roles_list", "exercise_technique"))
                    ui.onNodeWithTag(tag).assertExists()
            }
        }
        assertFalse(ExerciseGuideCatalog.resolve("Barbell Bench Press", "Glutes").hasVerifiedVisualGuide)
        for (custom in listOf("Bench step overs", "My own movement"))
            assertFalse(ExerciseGuideCatalog.resolve(custom, "Legs").hasVerifiedVisualGuide)
    }

    @Test fun chestPickerKeepsFilterAfterCameraControlsAndTouchNavigation() {
        var model by mutableStateOf(AvatarGender.MALE)
        ui.setContent {
            CoreMetricTheme {
                ExercisePickerModalContent(emptyList(), model, { model = it }, {}, {}, {})
            }
        }
        fun tap(tag: String) { ui.onNodeWithTag(tag).performScrollTo().performClick() }
        ui.onNodeWithTag("exercise_search_input").performTextInput("Bench")
        tap("picker_muscle_chest")
        tap("inspect_exercise_barbell_bench_press")
        val viewport = ui.onNodeWithTag("exercise_3d_viewport")
        viewport.performScrollTo().performTouchInput { swipeLeft() }
        viewport.performTouchInput { swipeUp() }
        tap("guide_controls")
        for (id in listOf("gender_female", "rotate_right", "zoom_in", "zoom_out", "tilt_up", "reset_camera",
            "angle_side", "speed")) tap("exercise_3d_$id")
        // Explicit playback and orbit run until stopped. Drive their frames deterministically.
        for (id in listOf("auto_orbit", "play_pause")) {
            val node = ui.onNodeWithTag("exercise_3d_$id").performScrollTo()
            ui.mainClock.autoAdvance = false
            try {
                node.performClick()
                ui.mainClock.advanceTimeBy(350)
                node.performClick()
                ui.mainClock.advanceTimeBy(100)
            } finally {
                ui.mainClock.autoAdvance = true
            }
        }
        assertEquals(AvatarGender.FEMALE, model)
        ui.onNodeWithTag("exercise_3d_scrubber").performScrollTo().performTouchInput { swipeRight() }
        tap("guide_back_to_picker_button")
        ui.onNodeWithTag("exercise_search_input").assertTextContains("Bench")
        ui.onNodeWithTag("inspect_exercise_barbell_bench_press").assertExists()
        ui.onNodeWithTag("exercise_3d_viewport").assertDoesNotExist()
    }

    @Test fun searchableNinthRoutineAndScopeSurviveSavedStateRestoration() {
        val catalog = (1L..12L).map { PlanRoutine("saved:$it", "Routine $it", emptyList(), it) }
        val tester = StateRestorationTester(ui)
        var result: Pair<PlanSlot, Boolean>? = null
        tester.setContent {
            CoreMetricTheme {
                RoutineChooser(catalog, LocalDate.parse("2026-05-31"), PlanSlot()) { choice, repeat ->
                    result = choice to repeat
                }
            }
        }
        ui.onNodeWithTag("routine_search").performTextInput("Routine 9")
        ui.onNodeWithTag("assign_once").performClick()
        tester.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("routine_search").assertTextContains("Routine 9")
        ui.onNodeWithTag("assign_saved:9").performClick()
        assertEquals(PlanSlot("saved:9", "Routine 9") to false, result)
    }
}
