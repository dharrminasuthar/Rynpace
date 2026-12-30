package app.rynpace.github

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.local.*
import app.rynpace.github.data.platform.*
import app.rynpace.github.data.preferences.*
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.workout.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

private val startMs = Instant.parse("2026-05-01T23:45:00Z").toEpochMilli()
private val logged = WorkoutSessionEntity(1,"Rows","2026-05-01",startMs,30,estimatedCaloriesBurned=201)
private val device = DeviceSession("Watch", "a", startMs + 1000, startMs + 1200000, 158)

class BatchEightOverlapTest {
    @Test fun midnightRepeatedRecordsRevisionsAndAdjacentIntervals() {
        val adjacent = device.copy(record = "b", start = startMs + 1800000, end = startMs + 2700000)
        val reviews = overlapReviews(listOf(logged), listOf(device, adjacent, device, device.copy(revision=1, kcal=162)))
        assertEquals(2, reviews.size)
        val pair = reviews.first()
        assertEquals(listOf(logged), pair.matches)
        assertTrue(reviews.last().matches.isEmpty())
        assertEquals(162, pair.preview(EnergyChoice.DEVICE))
        assertEquals(201, pair.preview(EnergyChoice.KEEP_LOCAL))
        assertEquals(201, pair.preview(EnergyChoice.SKIP))
    }

    @Test fun ambiguousAndUnknownReadingsAreNeverApplied() {
        val unknown = overlapReviews(listOf(logged), listOf(device.copy(kcal=null))).single()
        assertFalse(unknown.selectable)
        assertEquals(201, unknown.preview(EnergyChoice.DEVICE))
        assertTrue(overlapReviews(listOf(logged), listOf(device, device.copy(kcal=50))).single().conflict)
        assertTrue(overlapReviews(listOf(logged), listOf(device, device.copy(source="Other"))).all { !it.selectable })
        val many = overlapReviews(listOf(logged, logged.copy(id=2)), listOf(device)).single()
        assertFalse(many.selectable)
        assertNull(many.preview(EnergyChoice.DEVICE))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class BatchEightRestoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private val manager = BackupRestoreManager

    @Test fun encryptedRehearsalKeepsLogSettingsAndVault() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        val writer = SupervisorJob()
        val prefs = UserPreferencesRepository(app, PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + writer),
            produceFile = { folder.root.resolve("live.preferences_pb") }))
        val live = manager.managedProgressPhotosDir(app).resolve("original.png")
        try {
            db.workoutDao().insertSession(logged)
            prefs.setWeightUnit(WeightUnit.LB)
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            live.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            bitmap.recycle()
            val bytes = live.readBytes()
            db.nutritionDao().insertProgressPhoto(ProgressPhotoEntity(dateKey=logged.dateKey, filePath=live.path))
            val json = manager.exportFullBackupJson(db, app, preferences = prefs)
            val encrypted = manager.encryptBackupJson(json, "Rehearsal!test2026")
            prefs.setWeightUnit(WeightUnit.KG)
            val before = prefs.exportBackupJson().toString()
            assertTrue(runCatching { manager.decryptAndInspectBackupJson(encrypted, "incorrect") }.isFailure)
            val plain = manager.decryptAndInspectBackupJson(encrypted, "Rehearsal!test2026").decryptedJson
            org.robolectric.shadows.ShadowStatFs.registerStats(
                app.cacheDir.resolve("restore-check").absolutePath, 131072, 65536, 65536
            )
            val report = BackupRehearsal.verify(app, plain)
            assertTrue(report.settings)
            assertEquals(1, report.photos)
            assertEquals(0, report.unavailable)
            val damaged = JSONObject(plain)
            damaged.getJSONArray("progressPhotos").getJSONObject(0).put("imageBase64", "broken")
            assertEquals(1, BackupRehearsal.verify(app, damaged.toString()).unavailable)
            assertEquals(before, prefs.exportBackupJson().toString())
            assertArrayEquals(bytes, live.readBytes())
            assertEquals(logged, db.workoutDao().getAllSessionsWithSetsOnce().single().session)
            assertFalse(app.cacheDir.resolve("restore-check").exists())
        } finally { writer.cancelAndJoin(); db.close(); live.delete() }
    }

    @Test fun wrongKindSpaceCancellationAndStaleCleanup() = runBlocking {
        val valid = """{"app":"CoreMetric","version":1,"workouts":[],"biometrics":[],"familyGroups":[],"foodLogs":[]}"""
        val dir = app.cacheDir.resolve("restore-check")
        for (invalid in listOf("{", """{"app":"CoreMetric","version":1,"type":"CoreMetricFamilyPack","familyGroup":{"name":"Group"}}"""))
            assertTrue(runCatching { BackupRehearsal.verify(app,invalid) }.isFailure)
        assertTrue(runCatching { BackupRehearsal.verify(app,valid) { 0L } }.exceptionOrNull() is RehearsalSpaceError)
        assertFalse(dir.exists())
        val canceled = runCatching { BackupRehearsal.verify(app, valid) { throw CancellationException("stop") } }
        assertTrue(canceled.exceptionOrNull() is CancellationException)
        assertFalse(dir.exists())
        dir.mkdirs()
        dir.resolve("interrupted").writeText("sample")
        BackupRehearsal.clean(app)
        assertFalse(dir.exists())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatchEightReviewUiTest {
    @get:Rule val ui = createComposeRule()
    @Test fun previewUsesOneEstimateAndDismisses() {
        ui.setContent { CoreMetricTheme { CompareWatch(listOf(WorkoutSessionWithSets(logged, emptyList()))) } }
        ui.onNodeWithTag("watch_compare").performClick()
        ui.onNodeWithText("Minutes · 1–1440").performTextInput("25")
        ui.onNodeWithText("Watch kcal · optional").performTextInput("160")
        ui.onNodeWithTag("preview_energy").assertTextContains("201 kcal", substring = true)
        ui.onNodeWithText("Preview watch estimate").performScrollTo().performClick()
        ui.onNodeWithTag("preview_energy").assertTextContains("160 kcal", substring = true)
        ui.onNodeWithText("Skip").performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithTag("preview_energy").assertDoesNotExist()
        assertEquals(201, logged.estimatedCaloriesBurned)
    }
}
