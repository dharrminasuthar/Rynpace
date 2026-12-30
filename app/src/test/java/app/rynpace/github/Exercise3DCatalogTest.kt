package app.rynpace.github

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.workout.Exercise3DCatalogStore
import app.talktofit.exerciseplayer.ExerciseSex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Exercise3DCatalogTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun bundledCatalogLoads682ExercisesWithOfflineStaples() {
        val all = Exercise3DCatalogStore.getAll(context)
        assertTrue("Expected 650+ 3D exercises, found ${all.size}", all.size >= 650)
        val offline = all.filter { it.bundledOffline }
        assertTrue("Expected at least 40 bundled offline staples, found ${offline.size}", offline.size >= 40)
        // Core staples must actually exist in bundled APK assets
        assertTrue(Exercise3DCatalogStore.isLocallyAvailable(context, "barbell-bench-press", ExerciseSex.MALE))
        assertTrue(Exercise3DCatalogStore.isLocallyAvailable(context, "barbell-squat", ExerciseSex.FEMALE))
    }

    @Test
    fun resolvesCommonGymAliasesAndAbbreviations() {
        assertEquals("barbell-romanian-deadlift", Exercise3DCatalogStore.resolveByName(context, "RDL")?.id)
        assertEquals("barbell-overhead-press", Exercise3DCatalogStore.resolveByName(context, "OHP")?.id)
        assertEquals("barbell-squat", Exercise3DCatalogStore.resolveByName(context, "Barbell Back Squat")?.id)
        assertEquals("dumbbell-incline-bench-press", Exercise3DCatalogStore.resolveByName(context, "Incline Dumbbell Press")?.id)
        assertEquals("barbell-bench-press", Exercise3DCatalogStore.resolveByName(context, "Flat Bench Press")?.id)

        val dbResults = Exercise3DCatalogStore.search(context, query = "db press", muscleGroup = "Chest")
        assertTrue("Expected 'db press' search to expand to dumbbell chest presses", dbResults.isNotEmpty())
        assertTrue(dbResults.all { it.muscleGroup.equals("Chest", ignoreCase = true) })
    }

    @Test
    fun filtersByEquipmentAndMuscleAndBlocksPathTraversal() {
        val kettlebellLegs = Exercise3DCatalogStore.search(
            context = context,
            muscleGroup = "Legs",
            equipment = "Kettlebell",
        )
        assertTrue("Expected kettlebell leg exercises in catalog", kettlebellLegs.isNotEmpty())
        assertTrue(kettlebellLegs.all { it.equipment.equals("Kettlebell", ignoreCase = true) })

        val stats = Exercise3DCatalogStore.cacheStats(context)
        assertEquals(Exercise3DCatalogStore.getAll(context).size, stats.totalCatalogCount)
        assertNotNull(Exercise3DCatalogStore.hybridLibrary(context))

        // Security: strict allowlist blocks path traversal and arbitrary URLs
        assertTrue(Exercise3DCatalogStore.isAllowedAssetPath("clips/barbell-squat-male.bin"))
        assertTrue(Exercise3DCatalogStore.isAllowedAssetPath("equipment/barbell.bin"))
        assertFalse(Exercise3DCatalogStore.isAllowedAssetPath("../secrets.txt"))
        assertFalse(Exercise3DCatalogStore.isAllowedAssetPath("clips/../../etc/passwd"))
        assertFalse(Exercise3DCatalogStore.isAllowedAssetPath("https://evil.example/payload.bin"))
    }
}
