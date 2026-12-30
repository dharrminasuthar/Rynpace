package app.rynpace.github

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.workout.Exercise3DAnimationPlayer
import app.rynpace.github.ui.workout.ExerciseMotionPattern
import app.rynpace.github.ui.workout.MuscleZone
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ViewportRestorationTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun scrubPausesPlaybackAndRestoresTheSelectedPose() {
        val restoration = StateRestorationTester(rule)
        rule.mainClock.autoAdvance = false
        restoration.setContent {
            CoreMetricTheme {
                Exercise3DAnimationPlayer(
                    ExerciseMotionPattern.BENCH_PRESS, listOf(MuscleZone.CHEST), emptyList()
                )
            }
        }
        rule.mainClock.advanceTimeBy(100)
        fun slider() = rule.onNodeWithTag("exercise_3d_scrubber")
        fun progress() = slider().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        slider().performSemanticsAction(SemanticsActions.SetProgress) { it(0.75f) }
        rule.mainClock.advanceTimeBy(100)
        val paused = progress()
        assertEquals(0.75f, paused, 0.001f)
        rule.mainClock.advanceTimeBy(300)
        assertEquals(paused, progress(), 0.001f)
        restoration.emulateSavedInstanceStateRestore()
        rule.mainClock.advanceTimeBy(300)
        assertEquals(paused, progress(), 0.001f)
    }
}
