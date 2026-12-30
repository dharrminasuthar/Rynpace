package app.rynpace.github

import app.rynpace.github.data.local.sourceLabel
import app.rynpace.github.data.local.knownSource
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.local.durationSourceLabel
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.CsvRecordReader
import kotlinx.coroutines.flow.first
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvDuplicateHandling
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FavoriteFoodEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.platform.BackupFileKind
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.PreferenceRestoreFailedException
import app.rynpace.github.data.platform.PreferenceRestoreStage
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.nutrition.MacroGapRecommendationStatus
import app.rynpace.github.ui.nutrition.MacroGapRecommender
import app.rynpace.github.ui.progress.BiometricFormInput
import app.rynpace.github.ui.progress.BiometricFormValidator
import app.rynpace.github.ui.progress.ProgressViewModel
import app.rynpace.github.ui.progress.isProgressPhotoViewable
import app.rynpace.github.ui.wellness.WellnessViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Date
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Comprehensive regression tests covering Batch 3 P1 issues:
 * #35, #38, #39, #75, #165, #163, #87, #117, #118, #112.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricP1Batch3RegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(
            database = db,
            openFoodFactsApi = app.rynpace.github.data.network.OpenFoodFactsApi.create()
        )
        BackupRestoreManager.managedProgressPhotosDir(context).listFiles()?.forEach { it.delete() }
    }

    @After
    fun tearDown() {
        if (db.isOpen) {
            db.close()
        }
        BackupRestoreManager.managedProgressPhotosDir(context).listFiles()?.forEach { it.delete() }
    }

    private fun createValidJpegBase64(): String {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLUE)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
        bmp.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun sleepRecord(
        start: Instant,
        end: Instant,
        zoneOffset: ZoneOffset = ZoneOffset.UTC
    ): SleepSessionRecord {
        return SleepSessionRecord(
            startTime = start,
            startZoneOffset = zoneOffset,
            endTime = end,
            endZoneOffset = zoneOffset,
            metadata = Metadata.activelyRecorded(
                device = Device(type = Device.TYPE_RING)
            )
        )
    }

    // -------------------------------------------------------------------------
    // #35 — Detect repeated and overlapping CSV imports
    // -------------------------------------------------------------------------
    @Test
    fun issue35_repeatedAndOverlappingWorkoutCsv_skipsDuplicatesAndImportsOnlyNew(): Unit = runBlocking {
        val csvDay1And2 = """
            Date,Workout Name,Exercise Name,Set Order,Weight,Reps
            2026-04-01 08:00:00,Push Day,Bench Press,1,80,8
            2026-04-01 08:00:00,Push Day,Bench Press,2,80,8
            2026-04-02 09:00:00,Pull Day,Barbell Row,1,70,10
        """.trimIndent()

        val first = FitnessMigrationImporter.importWorkoutsCsv(repository, csvDay1And2).getOrThrow()
        assertEquals(2, first.sessionsOrDaysImported)
        assertEquals(3, first.rowsImported)
        assertEquals(0, first.duplicatesSkipped)

        // Exact re-import skips everything cleanly
        val preview = FitnessMigrationImporter.previewWorkoutsCsvDuplicates(repository, csvDay1And2).getOrThrow()
        assertEquals(2, preview.totalCandidateItems)
        assertEquals(0, preview.newItems)
        assertEquals(2, preview.duplicateItems)

        val repeat = FitnessMigrationImporter.importWorkoutsCsv(repository, csvDay1And2).getOrThrow()
        assertEquals(0, repeat.sessionsOrDaysImported)
        assertEquals(0, repeat.rowsImported)
        assertEquals(2, repeat.duplicatesSkipped)
        assertEquals(2, repository.getWorkoutsOnce().size)

        // Overlapping CSV (Day 2 repeated + Day 3 new) imports ONLY Day 3
        val csvDay2And3 = """
            Date,Workout Name,Exercise Name,Set Order,Weight,Reps
            2026-04-02 09:00:00,Pull Day,Barbell Row,1,70,10
            2026-04-03 10:30:00,Leg Day,Back Squat,1,100,5
        """.trimIndent()

        val overlap = FitnessMigrationImporter.importWorkoutsCsv(repository, csvDay2And3).getOrThrow()
        assertEquals(1, overlap.sessionsOrDaysImported)
        assertEquals(1, overlap.rowsImported)
        assertEquals(1, overlap.duplicatesSkipped)
        assertEquals(3, repository.getWorkoutsOnce().size)

        // Explicit opt-in IMPORT_ALL imports duplicates if requested
        val forced = FitnessMigrationImporter.importWorkoutsCsv(
            repository = repository,
            csvText = csvDay2And3,
            duplicateHandling = CsvDuplicateHandling.IMPORT_ALL
        ).getOrThrow()
        assertEquals(2, forced.sessionsOrDaysImported)
        assertEquals(0, forced.duplicatesSkipped)
        assertEquals(5, repository.getWorkoutsOnce().size)
    }

    @Test
    fun issue35_nutritionCsvOccurrenceCounting_preservesLegitimateRepeatsWhileSkippingReimports(): Unit = runBlocking {
        // Two legitimate identical Banana snacks on the same day
        val csv1 = """
            Date,Meal,Food,Calories,Protein,Carbs,Fat
            2026-04-10,Snacks,Banana,105,1.3,27,0.4
            2026-04-10,Snacks,Banana,105,1.3,27,0.4
        """.trimIndent()

        val first = FitnessMigrationImporter.importNutritionCsv(repository, csv1).getOrThrow()
        assertEquals(2, first.rowsImported)
        assertEquals(0, first.duplicatesSkipped)

        // Re-importing the same CSV skips both already-imported Bananas
        val second = FitnessMigrationImporter.importNutritionCsv(repository, csv1).getOrThrow()
        assertEquals(0, second.rowsImported)
        assertEquals(2, second.duplicatesSkipped)
        assertEquals(2, repository.getAllFoodLogsOnce().size)

        // Overlapping CSV with 3 Bananas on Apr 10 + 1 Chicken on Apr 11 imports only the 3rd Banana and Chicken
        val csvOverlap = """
            Date,Meal,Food,Calories,Protein,Carbs,Fat
            2026-04-10,Snacks,Banana,105,1.3,27,0.4
            2026-04-10,Snacks,Banana,105,1.3,27,0.4
            2026-04-10,Snacks,Banana,105,1.3,27,0.4
            2026-04-11,Lunch,Chicken Breast,245,46,0,5.5
        """.trimIndent()

        val overlapPreview = FitnessMigrationImporter.previewNutritionCsvDuplicates(repository, csvOverlap).getOrThrow()
        assertEquals(4, overlapPreview.totalCandidateItems)
        assertEquals(2, overlapPreview.duplicateItems)
        assertEquals(2, overlapPreview.newItems)

        val overlap = FitnessMigrationImporter.importNutritionCsv(repository, csvOverlap).getOrThrow()
        assertEquals(2, overlap.rowsImported)
        assertEquals(2, overlap.duplicatesSkipped)
        assertEquals(4, repository.getAllFoodLogsOnce().size)
    }

    @Test
    fun issue35_distinctBarcodesAndLeadingZeros_notSkippedAndUncertainMatchesFlagged(): Unit = runBlocking {
        // Exact repro from issue #35 verification:
        // Two yogurts on same date/meal/name/macros with DIFFERENT brands and barcodes
        val yogurtA = """
            Date,Meal,Food,Brand,Barcode,ServingGrams,Calories,Protein,Carbs,Fat
            2026-02-15,Snacks,Yogurt,A,12345670,100,100,9,12,2
        """.trimIndent()
        val yogurtB = """
            Date,Meal,Food,Brand,Barcode,ServingGrams,Calories,Protein,Carbs,Fat
            2026-02-15,Snacks,Yogurt,B,98765430,100,100,9,12,2
        """.trimIndent()

        val resA = FitnessMigrationImporter.importNutritionCsv(repository, yogurtA).getOrThrow()
        assertEquals(1, resA.rowsImported)
        assertEquals(0, resA.duplicatesSkipped)
        assertEquals(1, repository.getAllFoodLogsOnce().size)

        // Preview B must show 1 new, 0 duplicates, and MUST NOT mutate DB
        val previewB = FitnessMigrationImporter.previewNutritionCsvDuplicates(repository, yogurtB).getOrThrow()
        assertEquals(1, previewB.newItems)
        assertEquals(0, previewB.duplicateItems)
        assertEquals(0, previewB.uncertainMatchCount)
        assertEquals(1, repository.getAllFoodLogsOnce().size)

        // Importing B saves BOTH rows
        val resB = FitnessMigrationImporter.importNutritionCsv(repository, yogurtB).getOrThrow()
        assertEquals(1, resB.rowsImported)
        assertEquals(0, resB.duplicatesSkipped)
        assertEquals(2, repository.getAllFoodLogsOnce().size)

        // Replaying either A or B adds 0 rows
        val replayA = FitnessMigrationImporter.importNutritionCsv(repository, yogurtA).getOrThrow()
        assertEquals(0, replayA.rowsImported)
        assertEquals(1, replayA.duplicatesSkipped)
        val replayB = FitnessMigrationImporter.importNutritionCsv(repository, yogurtB).getOrThrow()
        assertEquals(0, replayB.rowsImported)
        assertEquals(1, replayB.duplicatesSkipped)
        assertEquals(2, repository.getAllFoodLogsOnce().size)

        // Overlapping file with 2 servings of A imports only the 2nd (new) serving
        val overlapTwoA = """
            Date,Meal,Food,Brand,Barcode,ServingGrams,Calories,Protein,Carbs,Fat
            2026-02-15,Snacks,Yogurt,A,12345670,100,100,9,12,2
            2026-02-15,Snacks,Yogurt,A,12345670,100,100,9,12,2
        """.trimIndent()
        val resOverlapA = FitnessMigrationImporter.importNutritionCsv(repository, overlapTwoA).getOrThrow()
        assertEquals(1, resOverlapA.rowsImported)
        assertEquals(1, resOverlapA.duplicatesSkipped)
        assertEquals(3, repository.getAllFoodLogsOnce().size)

        // Leading-zero barcodes MUST remain distinct (01234567 != 1234567)
        val leadingZeroCsv = """
            Date,Meal,Food,Brand,Barcode,ServingGrams,Calories,Protein,Carbs,Fat
            2026-02-15,Snacks,Yogurt,C,01234567,100,100,9,12,2
            2026-02-15,Snacks,Yogurt,C,1234567,100,100,9,12,2
        """.trimIndent()
        val leadingRes = FitnessMigrationImporter.importNutritionCsv(repository, leadingZeroCsv).getOrThrow()
        assertEquals(2, leadingRes.rowsImported)
        assertEquals(0, leadingRes.duplicatesSkipped)
        assertEquals(5, repository.getAllFoodLogsOnce().size)

        // Uncertain/partial match: missing barcode & brand on incoming row while DB has Yogurt on same date/macros
        // Must be flagged for review rather than silently skipped
        val missingIdentityCsv = """
            Date,Meal,Food,Calories,Protein,Carbs,Fat
            2026-02-15,Snacks,Yogurt,100,9,12,2
        """.trimIndent()
        val uncertainPreview = FitnessMigrationImporter.previewNutritionCsvDuplicates(repository, missingIdentityCsv).getOrThrow()
        assertEquals(1, uncertainPreview.newItems)
        assertEquals(0, uncertainPreview.duplicateItems)
        assertEquals(1, uncertainPreview.uncertainMatchCount)
        assertTrue(uncertainPreview.uncertainMatchExamples.isNotEmpty())
        assertEquals(5, repository.getAllFoodLogsOnce().size) // Preview never writes
    }

    // -------------------------------------------------------------------------
    // #38 & #165 — Unavailable progress photos & app-managed media ownership
    // -------------------------------------------------------------------------
    @Test
    fun issue78_projectionKeepsBothLocalBoundariesAndRealZeros(): Unit = runBlocking {
        val today = "2026-03-09"
        val first = CoreMetricDomain.shiftDateKey(today, -90)
        val dao = db.nutritionDao()
        fun meal(offset: Int, kcal: Double) = FoodLogEntity(dateKey = CoreMetricDomain.shiftDateKey(today, offset),
            mealSlot = "LUNCH", name = "Oats", servingGrams = 100.0, calories = kcal,
            proteinG = 2.0, carbsG = 7.0, fatG = 0.0)
        for (days in listOf(30, 365, 1825)) {
            dao.deleteAllFoodLogs()
            dao.insertFoodLogs((0 until days).flatMap { d ->
                listOf(meal(-d, if (d == 1) 0.0 else 100.25), meal(-d, if (d == 1) 0.0 else 20.5))
            } + meal(1, 900.0))
            val start = System.nanoTime()
            val all = dao.getAllFoodLogsOnce()
            val expected = all.filter { it.dateKey in first..today }.groupBy { it.dateKey }
                .mapValues { (_, rows) -> rows.sumOf { it.calories } }
            val projectedStart = System.nanoTime()
            val actual = repository.observeDailyEnergy(first, today).first().associate { it.dateKey to it.calories }
            val end = System.nanoTime()
            assertEquals(expected, actual)
            assertEquals(minOf(91, days), actual.size)
            assertEquals(0.0, actual[CoreMetricDomain.shiftDateKey(today, -1)]!!, 0.0)
            println("BENCH78 days=$days rows=${all.size}->${actual.size} oldUs=${(projectedStart-start)/1000} newUs=${(end-projectedStart)/1000}")
        }
        dao.insertFoodLogs(listOf(meal(-90, 10.0)))
        assertEquals(130.75, repository.observeDailyEnergy(first, today).first().first().calories, 0.0)
    }

    @Test
    fun issue80_oneChronologicalReadAtEveryExerciseCount(): Unit = runBlocking {
        val queries = java.util.concurrent.CopyOnWriteArrayList<String>()
        val countedDb = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCallback({ sql, _ -> queries.add(sql) }, java.util.concurrent.Executor { it.run() })
            .build()
        try {
            val repo = CoreMetricRepository(countedDb, app.rynpace.github.data.network.OpenFoodFactsApi.create())
            for (count in listOf(1, 10, 30)) {
                fun sets(kg: Double) = (1..count).map { WorkoutSetEntity(sessionId = 0,
                    exerciseName = "Lift $it", muscleGroup = "Back", setOrder = it, weightKg = kg, reps = 5) }
                repo.saveWorkout("Baseline", "2021-05-01", 30, "", sets(25.0), startedAtEpochMs = 1L)
                queries.clear()
                val start = System.nanoTime()
                val saved = repo.saveWorkout("Training", "2026-05-01", 40, "", sets(count + 30.0),
                    startedAtEpochMs = 100L + count)
                val reads = queries.count { it.contains("LEFT JOIN workout_sets", true) }
                println("BENCH80 exercises=$count reads=$reads saveUs=${(System.nanoTime()-start)/1000}")
                assertEquals(1, reads)
                assertEquals(count, saved.newPrExercises.size)
                val oldStart = System.nanoTime()
                val full = countedDb.workoutDao().getAllSessionsWithSetsOnce().sortedWith(
                    compareBy({ it.session.startedAtEpochMs }, { it.session.id }))
                val best = mutableMapOf<String, Double>()
                val expected = full.associate { session ->
                    val records = session.sets.filter { it.completed && !it.setType.equals("WARMUP", true) }
                        .groupBy { it.exerciseName.trim().lowercase() }.mapNotNull { (key, sets) ->
                            val score = sets.maxOf { CoreMetricDomain.estimateOneRepMaxKg(it.weightKg, it.reps) }
                            val before = best[key]
                            if (score > 0) best[key] = maxOf(before ?: 0.0, score)
                            sets.first().exerciseName.takeIf { before != null && score > before + 0.1 }
                        }
                    session.session.id to records.toSet()
                }
                val newStart = System.nanoTime()
                val actual = repo.recomputeChronologicalPrCounts().mapValues { it.value.toSet() }
                assertEquals(expected, actual)
                println("BENCH80 replay count=$count previousUs=${(newStart-oldStart)/1000} nowUs=${(System.nanoTime()-newStart)/1000}")
            }
        } finally {
            countedDb.close()
        }
    }

    private fun heapHighWaterKiB(): Long = java.lang.management.ManagementFactory.getMemoryPoolMXBeans()
        .filter { it.type == java.lang.management.MemoryType.HEAP }
        .sumOf { it.peakUsage.used } / 1024

    private fun resetHighWater() {
        java.lang.management.ManagementFactory.getMemoryPoolMXBeans()
            .filter { it.type == java.lang.management.MemoryType.HEAP }
            .forEach { it.resetPeakUsage() }
    }

    @Test
    fun issue84_workoutImportsRetainSessionBoundariesAcrossChunks(): Unit = runBlocking {
        val sizes = if (System.getenv("COREMETRIC_BENCH") == "1") listOf(1000, 10000, 100000) else listOf(1000)
        for (size in sizes) {
            db.workoutDao().deleteAllSessions()
            resetHighWater()
            val input = buildString {
                append("Date,Workout Name,Exercise Name,Set Order,Weight,Reps\n")
                repeat(size) {
                    append("2026-04-01 08:00:00,Session ${it / 1000},Row,${it % 1000 + 1},70,8\n")
                }
            }
            val start = System.nanoTime()
            val preview = FitnessMigrationImporter.previewWorkoutsCsvTyped(repository, input).getOrThrow()
            val elapsed = (System.nanoTime() - start) / 1_000_000
            assertEquals(size / 1000, preview.preparedWorkouts.size)
            assertTrue(preview.preparedWorkouts.all { it.sets.size == 1000 })
            val saved = FitnessMigrationImporter.commitTypedPreview(repository, preview).getOrThrow()
            assertEquals(size, saved.rowsImported)
            assertEquals(size / 1000, saved.sessionsOrDaysImported)
            println("BENCH84 workout rows=$size previewMs=$elapsed totalMs=${(System.nanoTime()-start)/1000000} poolPeaksKiB=${heapHighWaterKiB()}")
        }
    }

    @Test
    fun issue84_largeCsvLimitsCancellationAndMalformedTail(): Unit = runBlocking {
        val header = "Date,Meal,Food,Calories,Protein,Carbs,Fat\n"
        val sizes = if (System.getenv("COREMETRIC_BENCH") == "1") listOf(1000, 10000, 100000) else listOf(1000)
        for (size in sizes) {
            resetHighWater()
            val input = buildString {
                append(header)
                repeat(size) { append("2026-04-10,Snacks,Oats$it,105,1.3,27,0.4\n") }
            }
            val start = System.nanoTime()
            val preview = FitnessMigrationImporter.previewNutritionCsvTyped(repository, input).getOrThrow()
            val elapsed = (System.nanoTime() - start) / 1_000_000
            assertEquals(size, preview.preparedNewFoods.size)
            println("BENCH84 poolPeaksKiB=${heapHighWaterKiB()} rows=$size chars=${input.length} previewMs=$elapsed")
            assertTrue(FitnessMigrationImporter.previewNutritionCsvTyped(repository, input + "\"broken").isFailure)
            assertTrue(db.nutritionDao().getAllFoodLogsOnce().isEmpty())
            if (size == sizes.first()) {
                val sqlite = db.openHelper.writableDatabase
                sqlite.execSQL("""CREATE TRIGGER stop_import BEFORE INSERT ON food_logs
                    WHEN NEW.name = 'Oats501'
                    BEGIN SELECT RAISE(ABORT, 'Simulated storage failure'); END""")
                try {
                    assertTrue(FitnessMigrationImporter.commitTypedPreview(repository, preview).isFailure)
                    assertTrue(db.nutritionDao().getAllFoodLogsOnce().isEmpty())
                } finally {
                    sqlite.execSQL("DROP TRIGGER stop_import")
                }
            }
            if (size == sizes.last()) {
                val saved = FitnessMigrationImporter.commitTypedPreview(repository, preview).getOrThrow()
                assertEquals(size, saved.rowsImported)
                assertEquals(size, db.nutritionDao().getAllFoodLogsOnce().size)
            }
        }
        var calls = 0
        val interrupted = runCatching {
            CsvRecordReader.readRecords("a,b\nc,d\n") {
                if (++calls == 2) throw kotlinx.coroutines.CancellationException("Stopped")
            }
        }.exceptionOrNull()
        assertTrue(interrupted is kotlinx.coroutines.CancellationException)
        assertTrue(runCatching { CsvRecordReader.readDocument("abcde".reader(), 4) }.isFailure)
    }

    @Test
    fun issue77_photoBudgetRejectsOverflowAndTruncationLeavesSourcesIntact(): Unit = runBlocking {
        val mib = 1024L * 1024
        for ((heap, expected) in listOf(128L to 8L, 256L to 16L, 512L to 32L, 1024L to 32L)) {
            val budget = BackupRestoreManager.BackupPhotoBudget(heap * mib)
            assertEquals(expected * mib, budget.limit)
            budget.reserve((budget.limit - 1L).toInt())
            assertTrue(runCatching { budget.reserve(Int.MAX_VALUE) }.isFailure)
            assertEquals(1L, budget.remaining)
            budget.reserve(1)
            assertTrue(runCatching { budget.reserve(1) }.isFailure)
            assertEquals(0L, budget.remaining)
        }
        val file = File(context.cacheDir, "interrupted_fixture.jpg")
        val bytes = Base64.decode(createValidJpegBase64(), Base64.NO_WRAP)
        file.writeBytes(bytes)
        val dao = db.nutritionDao()
        dao.insertProgressPhoto(ProgressPhotoEntity(dateKey = "2026-04-01", filePath = file.absolutePath))
        val original = dao.getAllProgressPhotosOnce()
        val json = BackupRestoreManager.exportFullBackupJson(db, context)
        val result = runCatching {
            BackupRestoreManager.restoreFullBackupJson(db, json.take(json.length / 2), context)
        }
        assertTrue(result.isFailure)
        assertEquals(original, dao.getAllProgressPhotosOnce())
        assertTrue(bytes.contentEquals(file.readBytes()))
    }

    @Test
    fun issue77_manyPhotosRoundTripWithBoundedDecoding(): Unit = runBlocking {
        val dao = db.nutritionDao()
        val source = File(context.cacheDir, "source_for_backup.jpg")
        source.writeBytes(Base64.decode(createValidJpegBase64(), Base64.NO_WRAP))
        val sizes = if (System.getenv("COREMETRIC_BENCH") == "1") listOf(0, 50, 500) else listOf(0, 5)
        for (size in sizes) {
            resetHighWater()
            val old = dao.getAllProgressPhotosOnce().size
            repeat(size - old) { dao.insertProgressPhoto(ProgressPhotoEntity(dateKey = "2026-04-01",
                filePath = source.absolutePath, note = "Synthetic ${it + old}")) }
            val start = System.nanoTime()
            val json = BackupRestoreManager.exportFullBackupJson(db, context)
            val encrypted = BackupRestoreManager.encryptBackupJson(json, "disposable-fixture")
            val summary = BackupRestoreManager.restoreFullBackupJson(db, json, context, allowEmptyBackup = true)
            assertEquals(size, summary.progressPhotosRestored)
            assertEquals(size, dao.getAllProgressPhotosOnce().count { File(it.filePath).length() > 0 })
            println("BENCH77 poolPeaksKiB=${heapHighWaterKiB()} count=$size jsonChars=${json.length} encryptedChars=${encrypted.length} restored=${summary.progressPhotosRestored} ms=${(System.nanoTime()-start)/1000000}")
        }
    }

    @Test
    fun issue133_removeEditorPreservesAuthorshipAndSeparateGroups(): Unit = runBlocking {
        val group = repository.createFamilyGroup("One", "Ann").getOrThrow()
        val other = repository.createFamilyGroup("Two", "Ben").getOrThrow()
        repository.addFamilyMember(group.id, "Cat").getOrThrow()
        val dao = db.familyDao()
        val editor = dao.getMembersForGroupOnce(group.id).first { it.isActiveProfile }
        val plan = app.rynpace.github.data.local.SharedMealPlanEntity(groupId = group.id, dayOfWeek = "Mon",
            mealSlot = "DINNER", title = "Stew", updatedByName = "Cat")
        dao.upsertMealPlan(plan)
        dao.upsertWorkoutGoal(app.rynpace.github.data.local.SharedWorkoutGoalEntity(groupId = group.id,
            title = "Walk", category = "CARDIO", targetValue = 10.0, assignedToName = "Cat", updatedByName = "Cat"))
        assertFalse(repository.removeFamilyMember(other.id, editor.id))
        assertTrue(repository.removeFamilyMember(group.id, editor.id))
        val remaining = dao.getMembersForGroupOnce(group.id).single()
        assertTrue(remaining.isActiveProfile && remaining.displayName == "Ann")
        assertFalse(repository.removeFamilyMember(group.id, remaining.id))
        assertEquals("Ben", dao.getMembersForGroupOnce(other.id).single().displayName)
        assertEquals("Cat", dao.getWorkoutGoalsForGroupOnce(group.id).single().assignedToName)
        assertEquals("Cat", dao.getAllSharedMealPlansOnce().single().updatedByName)
        assertEquals(0, repository.generateGroceriesFromMealPlansAndRecipes(emptyList()))
        assertEquals(1, repository.generateGroceriesFromMealPlansAndRecipes(listOf(plan)))
    }

    @Test
    fun issue92_missingObservationTimeAndSourceAreNotInvented(): Unit = runBlocking {
        val row = app.rynpace.github.data.local.BiometricLogEntity(
            dateKey = "2026-03-04", weightKg = 72.5, recordedAtEpochMs = 0L
        )
        assertEquals("Source unknown", row.sourceLabel())
        repository.addBiometricLog(row)
        repository.addBiometricLog(row.copy(dateKey = "2026-03-05", recordedAtEpochMs = 123456L, sourceType = "AI_APPROVED"))
        val backup = org.json.JSONObject(BackupRestoreManager.exportFullBackupJson(db, context))
        val rows = backup.getJSONArray("biometrics")
        for (i in 0 until rows.length()) {
            val obj = rows.getJSONObject(i)
            if (obj.getString("dateKey") == row.dateKey) {
                assertEquals("UNKNOWN", obj.getString("sourceType"))
                obj.remove("sourceType")
                obj.remove("recordedAtEpochMs")
            }
        }
        BackupRestoreManager.restoreFullBackupJson(db, backup.toString(), context)
        val restored = repository.getAllBiometricsOnce()
        val legacy = restored.single { it.dateKey == row.dateKey }
        assertEquals(0L, legacy.recordedAtEpochMs)
        assertEquals("UNKNOWN", legacy.knownSource())
        val approved = restored.single { it.dateKey != row.dateKey }
        assertEquals(123456L, approved.recordedAtEpochMs)
        assertEquals("Approved AI entry", approved.sourceLabel())
    }

    @Test
    fun issue92_importMethodSurvivesJsonAndCsvWithoutRelabellingAnEstimate(): Unit = runBlocking {
        val csv = "Date,Workout Name,Exercise Name,Set Order,Weight,Reps\n2026-04-01,Push,Bench Press,1,70,8"
        FitnessMigrationImporter.importWorkoutsCsv(repository, csv).getOrThrow()
        val session = repository.getWorkoutsOnce().single().session
        assertTrue(session.durationSourceLabel().contains("estimated from sets"))
        assertEquals("CSV", session.origin)
        val json = BackupRestoreManager.exportFullBackupJson(db, context)
        BackupRestoreManager.restoreFullBackupJson(db, json, context)
        assertEquals(session.durationMethod, repository.getWorkoutsOnce().single().session.durationMethod)
        val exported = CsvExportHelper.buildCsvContent(CsvExportScope.WORKOUTS, repository.getWorkoutsOnce(), emptyList())
        db.workoutDao().deleteAllSessions()
        val preview = FitnessMigrationImporter.previewWorkoutsCsvTyped(repository, exported).getOrThrow()
        FitnessMigrationImporter.commitTypedPreview(repository, preview).getOrThrow()
        assertEquals(session.durationMethod, repository.getWorkoutsOnce().single().session.durationMethod)
    }

    @Test
    fun issue83_repeatedRestoresAndRollbackPreserveReferencedFiles(): Unit = runBlocking {
        val dao = db.nutritionDao()
        val dir = BackupRestoreManager.managedProgressPhotosDir(context)
        val source = File(context.cacheDir, "selected.jpg")
        source.writeBytes(Base64.decode(createValidJpegBase64(), Base64.NO_WRAP))
        val image = ProgressPhotoEntity(dateKey = "2026-04-01", filePath = source.absolutePath, pose = "Front")
        dao.insertProgressPhoto(image)
        val json = BackupRestoreManager.exportFullBackupJson(db, context)
        val before = dir.listFiles().orEmpty().toSet()
        repeat(3) {
            BackupRestoreManager.restoreFullBackupJson(db, json, context)
            val live = File(dao.getAllProgressPhotosOnce().single().filePath)
            assertTrue(live.isFile && source.isFile)
            assertEquals(setOf(live), dir.listFiles().orEmpty().toSet() - before)
        }
        val previous = dao.getAllProgressPhotosOnce().single()
        val original = File(previous.filePath)
        val bytes = original.readBytes()
        val failure = runCatching {
            BackupRestoreManager.restoreFullBackupJson(db, json, context,
                onBeforeRestoreCommitForTest = { error("Simulated failure") })
        }.exceptionOrNull()
        assertEquals("Simulated failure", failure?.message)
        assertEquals(previous, dao.getAllProgressPhotosOnce().single())
        assertTrue(bytes.contentEquals(original.readBytes()))
        assertEquals(setOf(original), dir.listFiles().orEmpty().toSet() - before)
        dao.insertProgressPhoto(previous.copy(id = 0L, pose = "Back"))
        dao.deleteProgressPhoto(previous.id)
        assertFalse(BackupRestoreManager.retireUnreferencedPhotos(db, context, listOf(previous.filePath)))
        assertTrue(original.exists() && source.exists())
    }

    @Test
    fun issue38And165_restoreCountsOnlyViewableManagedPhotosAndIgnoresExternalPaths(): Unit = runBlocking {
        val externalDecoy = File(context.cacheDir, "external_private_camera_photo.jpg")
        externalDecoy.writeText("DO_NOT_DELETE_OR_OVERWRITE")

        val validBase64 = createValidJpegBase64()
        val backupJson = JSONObject().apply {
            put("app", "CoreMetric")
            put("type", "CoreMetricFullBackup")
            put("version", 2)
            put("workouts", JSONArray())
            put("foodLogs", JSONArray())
            put("biometrics", JSONArray())
            put("familyGroups", JSONArray())
            put(
                "progressPhotos",
                JSONArray().apply {
                    // 1. Valid embedded image paired with a hostile external filePath
                    put(
                        JSONObject().apply {
                            put("dateKey", "2026-04-01")
                            put("filePath", externalDecoy.absolutePath)
                            put("pose", "Front")
                            put("weightKg", 78.5)
                            put("note", "Valid embedded")
                            put("createdAtEpochMs", 1_743_500_000_000L)
                            put("imageBase64", validBase64)
                        }
                    )
                    // 2. Missing embedded image payload pointing to external path
                    put(
                        JSONObject().apply {
                            put("dateKey", "2026-04-02")
                            put("filePath", "/storage/emulated/0/DCIM/Camera/IMG_001.jpg")
                            put("pose", "Side")
                            put("note", "Missing bytes")
                            put("createdAtEpochMs", 1_743_600_000_000L)
                        }
                    )
                    // 3. Corrupted non-image base64 payload
                    put(
                        JSONObject().apply {
                            put("dateKey", "2026-04-03")
                            put("filePath", "../../evil.jpg")
                            put("pose", "Back")
                            put("note", "Corrupted payload")
                            put("createdAtEpochMs", 1_743_700_000_000L)
                            put("imageBase64", Base64.encodeToString("not-a-real-image".toByteArray(), Base64.NO_WRAP))
                        }
                    )
                }
            )
        }.toString()

        val summary = BackupRestoreManager.restoreFullBackupJson(
            db = db,
            jsonString = backupJson,
            context = context
        )

        assertEquals(1, summary.progressPhotosRestored)
        assertEquals(2, summary.progressPhotosUnavailable)
        assertEquals(2, summary.unavailablePhotoReasons.size)
        assertEquals(PreferenceRestoreStage.ABSENT_IN_BACKUP, summary.preferencesStage)
        assertFalse(summary.preferencesRestored)

        // External decoy file must remain completely untouched
        assertTrue(externalDecoy.exists())
        assertEquals("DO_NOT_DELETE_OR_OVERWRITE", externalDecoy.readText())

        val storedPhotos = db.nutritionDao().getAllProgressPhotosOnce().sortedBy { it.dateKey }
        assertEquals(3, storedPhotos.size)

        val validPhoto = storedPhotos[0]
        assertTrue(BackupRestoreManager.isManagedProgressPhotoPath(context, validPhoto.filePath))
        assertNotEquals(externalDecoy.absolutePath, validPhoto.filePath)
        assertTrue(isProgressPhotoViewable(context, validPhoto))

        val missingPhoto = storedPhotos[1]
        assertEquals("", missingPhoto.filePath)
        assertFalse(isProgressPhotoViewable(context, missingPhoto))

        val corruptPhoto = storedPhotos[2]
        assertEquals("", corruptPhoto.filePath)
        assertFalse(isProgressPhotoViewable(context, corruptPhoto))

        // Deleting a legacy row that points to an external file MUST NOT delete the external file
        val vm = ProgressViewModel(repository)
        val externalRowId = repository.addProgressPhoto(
            ProgressPhotoEntity(
                dateKey = "2026-04-04",
                filePath = externalDecoy.absolutePath,
                pose = "Front"
            )
        )
        val externalRow = db.nutritionDao().getAllProgressPhotosOnce().first { it.id == externalRowId }
        val deletedExternalFile = vm.deleteProgressPhotoConfirmed(externalRow, context)
        assertFalse(deletedExternalFile)
        assertTrue("External file must never be deleted by ProgressViewModel", externalDecoy.exists())

        // Deleting a managed photo DOES remove its managed file
        val managedFile = File(validPhoto.filePath)
        assertTrue(managedFile.exists())
        val deletedManagedFile = vm.deleteProgressPhotoConfirmed(validPhoto, context)
        assertTrue(deletedManagedFile)
        assertFalse(managedFile.exists())

        externalDecoy.delete()
    }

    // -------------------------------------------------------------------------
    // #39 — Report and recover from preference failures during restore
    // -------------------------------------------------------------------------
    @Test
    fun issue39_preferenceWriteFailure_rollsBackDatabaseAndStagedPhotosAndThrows(): Unit = runBlocking {
        // Seed existing pre-restore data that MUST survive if preference restore fails
        repository.addBiometricLog(
            BiometricLogEntity(dateKey = "2026-03-01", weightKg = 81.5, notes = "Pre-existing")
        )

        val validBase64 = createValidJpegBase64()
        val backupWithPrefs = JSONObject().apply {
            put("app", "CoreMetric")
            put("type", "CoreMetricFullBackup")
            put("version", 2)
            put("workouts", JSONArray())
            put("foodLogs", JSONArray())
            put(
                "biometrics",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("dateKey", "2026-04-15")
                            put("weightKg", 75.0)
                            put("recordedAtEpochMs", 1_744_700_000_000L)
                            put("notes", "From backup")
                        }
                    )
                }
            )
            put("familyGroups", JSONArray())
            put(
                "progressPhotos",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("dateKey", "2026-04-15")
                            put("filePath", "")
                            put("pose", "Front")
                            put("createdAtEpochMs", 1_744_700_000_000L)
                            put("imageBase64", validBase64)
                        }
                    )
                }
            )
            put(
                "userPreferences",
                JSONObject().apply {
                    put("weightUnit", "LB")
                    put("themeMode", "DARK")
                }
            )
        }.toString()

        var thrown: Throwable? = null
        try {
            BackupRestoreManager.restoreFullBackupJson(
                db = db,
                jsonString = backupWithPrefs,
                context = context,
                preferencesWriter = { throw java.io.IOException("Simulated DataStore write failure") }
            )
        } catch (t: Throwable) {
            thrown = t
        }

        assertTrue("Expected PreferenceRestoreFailedException but got $thrown", thrown is PreferenceRestoreFailedException)

        // Pre-existing DB state MUST be rolled back intact
        val biometricsAfter = repository.getAllBiometricsOnce()
        assertEquals(1, biometricsAfter.size)
        assertEquals(81.5, biometricsAfter.first().weightKg!!, 0.01)
        assertEquals("Pre-existing", biometricsAfter.first().notes)

        // No staged photo files should be leaked on disk
        val remainingFiles = BackupRestoreManager.managedProgressPhotosDir(context).listFiles().orEmpty()
        assertEquals(0, remainingFiles.size)

        // Succeeding preferencesWriter reports APPLIED
        var appliedObj: JSONObject? = null
        val okSummary = BackupRestoreManager.restoreFullBackupJson(
            db = db,
            jsonString = backupWithPrefs,
            context = context,
            preferencesWriter = { appliedObj = it }
        )
        assertTrue(okSummary.preferencesRestored)
        assertEquals(PreferenceRestoreStage.APPLIED, okSummary.preferencesStage)
        assertEquals("LB", appliedObj?.optString("weightUnit"))
        assertEquals(1, okSummary.progressPhotosRestored)
    }

    // -------------------------------------------------------------------------
    // #75 — Keep backup file access and processing off the main thread
    // -------------------------------------------------------------------------
    @Test
    fun issue75_backupInspectionAndExportRunOnWorkerDispatcherAndRespectCancellation(): Unit = runBlocking {
        val workerExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "cm-backup-worker-test") }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        try {
            val backupJson = BackupRestoreManager.exportFullBackupJson(db, context)
            val callerThread = Thread.currentThread().name

            // Verify inspectBackupJsonOffMain runs on worker thread and parses validly
            val observedThread = AtomicReference<String>()
            val inspection = withContext(workerDispatcher) {
                observedThread.set(Thread.currentThread().name)
                BackupRestoreManager.inspectBackupJsonOffMain(backupJson, cpuDispatcher = workerDispatcher)
            }
            assertTrue(
                "Expected worker thread prefix, got ${observedThread.get()}",
                observedThread.get().startsWith("cm-backup-worker-test")
            )
            assertNotEquals(callerThread, observedThread.get())
            assertEquals(BackupFileKind.FULL_BACKUP, inspection.kind)

            // Verify cancellation is respected cleanly
            var cancelled = false
            val job = launch(workerDispatcher) {
                cancel()
                try {
                    BackupRestoreManager.inspectBackupJsonOffMain(backupJson, cpuDispatcher = workerDispatcher)
                } catch (_: CancellationException) {
                    cancelled = true
                }
            }
            job.join()
            assertTrue("Expected CancellationException during cancelled backup inspection", cancelled)
        } finally {
            workerDispatcher.close()
            workerExecutor.shutdownNow()
        }
    }

    @Test
    fun issue75_decryptAndInspectBackupJson_runsDecryptionAndInspectionOffCallerThread(): Unit = runBlocking {
        val workerExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "cm-decrypt-worker-test") }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        try {
            val callerThread = Thread.currentThread().name
            val plainBackup = BackupRestoreManager.exportFullBackupJson(db, context)
            val password = "StrongPassword!2026"
            val encryptedBackup = BackupRestoreManager.encryptBackupJson(plainBackup, password)

            // 1. Both decryption AND full JSON inspection execute strictly off caller thread
            val inspectorThread = AtomicReference<String>()
            val decryptedPreview = BackupRestoreManager.decryptAndInspectBackupJson(
                encryptedJson = encryptedBackup,
                password = password,
                cpuDispatcher = workerDispatcher,
                inspector = { decrypted ->
                    inspectorThread.set(Thread.currentThread().name)
                    BackupRestoreManager.inspectBackupJson(decrypted)
                }
            )
            assertNotNull(inspectorThread.get())
            assertTrue(
                "Expected inspector to execute on worker thread, got ${inspectorThread.get()}",
                inspectorThread.get().startsWith("cm-decrypt-worker-test")
            )
            assertNotEquals(callerThread, inspectorThread.get())
            assertEquals(BackupFileKind.FULL_BACKUP, decryptedPreview.inspection.kind)
            assertEquals(plainBackup, decryptedPreview.decryptedJson)

            // 2. Wrong password fails cleanly without exposing a preview
            var wrongPasswordFailed = false
            try {
                BackupRestoreManager.decryptAndInspectBackupJson(
                    encryptedJson = encryptedBackup,
                    password = "WrongPassword!",
                    cpuDispatcher = workerDispatcher
                )
            } catch (_: Throwable) {
                wrongPasswordFailed = true
            }
            assertTrue("Wrong password must fail decryption", wrongPasswordFailed)

            // 3. Valid password wrapping malformed JSON returns INVALID inspection (still off caller thread)
            val encryptedInvalidJson = BackupRestoreManager.encryptBackupJson("{not-valid-backup", password)
            val invalidInspectorThread = AtomicReference<String>()
            val invalidPreview = BackupRestoreManager.decryptAndInspectBackupJson(
                encryptedJson = encryptedInvalidJson,
                password = password,
                cpuDispatcher = workerDispatcher,
                inspector = { decrypted ->
                    invalidInspectorThread.set(Thread.currentThread().name)
                    BackupRestoreManager.inspectBackupJson(decrypted)
                }
            )
            assertNotEquals(callerThread, invalidInspectorThread.get())
            assertEquals(BackupFileKind.INVALID, invalidPreview.inspection.kind)
            assertNotNull(invalidPreview.inspection.errorMessage)

            // 4. Cancellation is propagated cleanly
            var cancelled = false
            val job = launch(workerDispatcher) {
                cancel()
                try {
                    BackupRestoreManager.decryptAndInspectBackupJson(
                        encryptedJson = encryptedBackup,
                        password = password,
                        cpuDispatcher = workerDispatcher
                    )
                } catch (_: CancellationException) {
                    cancelled = true
                }
            }
            job.join()
            assertTrue("Expected CancellationException during cancelled decrypt+inspect", cancelled)
        } finally {
            workerDispatcher.close()
            workerExecutor.shutdownNow()
        }
    }

    // -------------------------------------------------------------------------
    // #163 — Refresh cached date formatters after timezone changes
    // -------------------------------------------------------------------------
    @Test
    fun issue163_dateAndTimeFormattersReflectTimezoneChangesAcrossMainAndWorkerThreads(): Unit = runBlocking {
        val originalTz = TimeZone.getDefault()
        val workerExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "cm-tz-worker") }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        try {
            // Fixed UTC instant: 2026-06-15T12:30:00Z
            // In Pacific/Pago_Pago (UTC-11): 2026-06-15 01:30:00
            // In Pacific/Kiritimati (UTC+14): 2026-06-16 02:30:00
            val fixedInstant = Instant.parse("2026-06-15T12:30:00Z")
            val fixedDate = Date(fixedInstant.toEpochMilli())

            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Pago_Pago"))
            // Warm up on BOTH caller thread and worker thread
            assertEquals("2026-06-15", CoreMetricDomain.formatDateKey(fixedDate))
            assertEquals("01:30:00", CoreMetricDomain.formatTimeHms(fixedInstant.toEpochMilli()))
            val workerBefore = withContext(workerDispatcher) {
                CoreMetricDomain.formatDateKey(fixedDate) to CoreMetricDomain.formatTimeHms(fixedInstant.toEpochMilli())
            }
            assertEquals("2026-06-15" to "01:30:00", workerBefore)

            // Simulate user crossing the International Date Line
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            assertEquals("2026-06-16", CoreMetricDomain.formatDateKey(fixedDate))
            assertEquals("02:30:00", CoreMetricDomain.formatTimeHms(fixedInstant.toEpochMilli()))
            assertEquals("16", CoreMetricDomain.formatDayNumber(fixedDate))

            // Same worker thread must immediately see the new timezone (no stale ThreadLocal SimpleDateFormat!)
            val workerAfter = withContext(workerDispatcher) {
                CoreMetricDomain.formatDateKey(fixedDate) to CoreMetricDomain.formatTimeHms(fixedInstant.toEpochMilli())
            }
            assertEquals("2026-06-16" to "02:30:00", workerAfter)

            // Midday epoch ms also updates to new timezone
            val middayKiritimati = CoreMetricDomain.dateKeyToMiddayEpochMs("2026-06-16")
            assertEquals("12:00:00", CoreMetricDomain.formatTimeHms(middayKiritimati))
        } finally {
            TimeZone.setDefault(originalTz)
            workerDispatcher.close()
            workerExecutor.shutdownNow()
        }
    }

    // -------------------------------------------------------------------------
    // #87 — Distinguish overnight sleep from naps and rolling daily totals
    // -------------------------------------------------------------------------
    @Test
    fun issue87_distinguishesPrimarySleepFromNaps_handlesShiftWorkAndDst() {
        val utc = ZoneId.of("UTC")
        val now = Instant.parse("2026-04-15T18:00:00Z")

        // 1. Overnight sleep (23:00–06:30 = 7.5h) + afternoon nap (14:00–14:45 = 0.75h)
        val overnight = sleepRecord(
            start = Instant.parse("2026-04-14T23:00:00Z"),
            end = Instant.parse("2026-04-15T06:30:00Z")
        )
        val nap = sleepRecord(
            start = Instant.parse("2026-04-15T14:00:00Z"),
            end = Instant.parse("2026-04-15T14:45:00Z")
        )
        val overnightWithNap = HealthConnectManager.mapRecentSleep(
            records = listOf(overnight, nap),
            now = now,
            fallbackZoneId = utc
        )!!
        assertEquals(7.5, overnightWithNap.primarySleepHours!!, 0.02)
        assertEquals(7.5, overnightWithNap.hours, 0.02)
        assertEquals(0.75, overnightWithNap.napHours, 0.02)
        assertEquals(8.25, overnightWithNap.rolling24hTotalHours, 0.02)
        assertEquals(2, overnightWithNap.episodeCount)
        assertEquals("2026-04-15", overnightWithNap.localDateKey)

        // 2. Split overnight sleep with 25-minute midnight awakening -> 1 consolidated episode (awake gap excluded)
        val part1 = sleepRecord(
            start = Instant.parse("2026-04-14T23:00:00Z"),
            end = Instant.parse("2026-04-15T02:30:00Z")
        )
        val part2 = sleepRecord(
            start = Instant.parse("2026-04-15T02:55:00Z"),
            end = Instant.parse("2026-04-15T06:55:00Z")
        )
        val consolidated = HealthConnectManager.mapRecentSleep(
            records = listOf(part1, part2),
            now = now,
            fallbackZoneId = utc
        )!!
        assertEquals(7.5, consolidated.primarySleepHours!!, 0.02)
        assertEquals(0.0, consolidated.napHours, 0.01)
        assertEquals(1, consolidated.episodeCount)

        // 3. Daytime shift-worker primary sleep (08:30–16:00 = 7.5h) + short evening nap (17:45? no, >90m gap: 20:00–20:30)
        val shiftNow = Instant.parse("2026-04-15T22:00:00Z")
        val shiftPrimary = sleepRecord(
            start = Instant.parse("2026-04-15T08:30:00Z"),
            end = Instant.parse("2026-04-15T16:00:00Z")
        )
        val shiftNap = sleepRecord(
            start = Instant.parse("2026-04-15T20:00:00Z"),
            end = Instant.parse("2026-04-15T20:30:00Z")
        )
        val shiftMapped = HealthConnectManager.mapRecentSleep(
            records = listOf(shiftPrimary, shiftNap),
            now = shiftNow,
            fallbackZoneId = utc
        )!!
        assertEquals(7.5, shiftMapped.primarySleepHours!!, 0.02)
        assertEquals(0.5, shiftMapped.napHours, 0.02)
        assertEquals(8.0, shiftMapped.rolling24hTotalHours, 0.02)

        // 4. Spring-forward DST transition in America/New_York (2026-03-08 02:00 -> 03:00 skipped):
        // Sleeping 23:00 EST -> 07:00 EDT is exactly 7.0 elapsed hours, NOT 8.0.
        val nyZone = ZoneId.of("America/New_York")
        val dstStart = ZonedDateTime.of(2026, 3, 7, 23, 0, 0, 0, nyZone)
        val dstEnd = ZonedDateTime.of(2026, 3, 8, 7, 0, 0, 0, nyZone)
        val dstRec = SleepSessionRecord(
            startTime = dstStart.toInstant(),
            startZoneOffset = dstStart.offset,
            endTime = dstEnd.toInstant(),
            endZoneOffset = dstEnd.offset,
            metadata = Metadata.activelyRecorded(
                device = Device(type = Device.TYPE_WATCH)
            )
        )
        val dstMapped = HealthConnectManager.mapRecentSleep(
            records = listOf(dstRec),
            now = dstEnd.toInstant().plus(Duration.ofHours(2)),
            fallbackZoneId = nyZone
        )!!
        assertEquals(7.0, dstMapped.primarySleepHours!!, 0.02)
        assertEquals("2026-03-08", dstMapped.localDateKey)

        // 5. Nap-only day -> primarySleepHours is null, napHours is 0.75
        val napOnly = HealthConnectManager.mapRecentSleep(
            records = listOf(nap),
            now = now,
            fallbackZoneId = utc
        )!!
        assertNull(napOnly.primarySleepHours)
        assertEquals(0.75, napOnly.napHours, 0.02)
        assertEquals(0.75, napOnly.rolling24hTotalHours, 0.02)
    }

    @Test
    fun issue87_rolling24hSleepTotals_returnsTrueZeroOutsideWindowAndClipsBoundaries() {
        val utc = ZoneId.of("UTC")
        // Fixed reference: 2026-01-01T10:00:00Z -> 24h cutoff is 2025-12-31T10:00:00Z
        val now = Instant.parse("2026-01-01T10:00:00Z")

        // 1. Exact repro from issue #87: 7h session ending 26h before now -> rolling24hTotalHours MUST be 0.0
        val oldSession = sleepRecord(
            start = Instant.parse("2025-12-31T01:00:00Z"),
            end = Instant.parse("2025-12-31T08:00:00Z")
        )
        val oldMapped = HealthConnectManager.mapRecentSleep(
            records = listOf(oldSession),
            now = now,
            fallbackZoneId = utc
        )!!
        assertEquals(0.0, oldMapped.rolling24hTotalHours, 0.001)
        assertEquals(0.0, oldMapped.napHours, 0.001)
        assertEquals(7.0, oldMapped.primarySleepHours!!, 0.01)

        // 2. Episode ending EXACTLY at the 24h cutoff -> rolling24hTotalHours MUST be 0.0
        val exactCutoffSession = sleepRecord(
            start = Instant.parse("2025-12-31T03:00:00Z"),
            end = Instant.parse("2025-12-31T10:00:00Z")
        )
        val cutoffMapped = HealthConnectManager.mapRecentSleep(
            records = listOf(exactCutoffSession),
            now = now,
            fallbackZoneId = utc
        )!!
        assertEquals(0.0, cutoffMapped.rolling24hTotalHours, 0.001)

        // 3. Episode spanning the 24h cutoff by exactly 30 minutes -> rolling24hTotalHours MUST be 0.5
        val spanningSession = sleepRecord(
            start = Instant.parse("2025-12-31T03:30:00Z"),
            end = Instant.parse("2025-12-31T10:30:00Z")
        )
        val spanningMapped = HealthConnectManager.mapRecentSleep(
            records = listOf(spanningSession),
            now = now,
            fallbackZoneId = utc
        )!!
        assertEquals(0.5, spanningMapped.rolling24hTotalHours, 0.01)

        // 4. Overlapping wearables + 7h overnight + 1h nap inside rolling 24h -> deduplicated 8.0h
        val overnightWatch = sleepRecord(
            start = Instant.parse("2025-12-31T23:00:00Z"),
            end = Instant.parse("2026-01-01T06:00:00Z")
        )
        val overnightOverlapPhone = sleepRecord(
            start = Instant.parse("2025-12-31T23:15:00Z"),
            end = Instant.parse("2026-01-01T05:45:00Z")
        )
        val afternoonNap = sleepRecord(
            start = Instant.parse("2025-12-31T14:00:00Z"),
            end = Instant.parse("2025-12-31T15:00:00Z")
        )
        val dedupMapped = HealthConnectManager.mapRecentSleep(
            records = listOf(overnightWatch, overnightOverlapPhone, afternoonNap),
            now = now,
            fallbackZoneId = utc
        )!!
        assertEquals(7.0, dedupMapped.primarySleepHours!!, 0.02)
        assertEquals(1.0, dedupMapped.napHours, 0.02)
        assertEquals(8.0, dedupMapped.rolling24hTotalHours, 0.02)
    }

    // -------------------------------------------------------------------------
    // #117 — Confirm biometric saves only after validation and persistence
    // -------------------------------------------------------------------------
    @Test
    fun issue117_biometricValidationRejectsMixedInvalidAndConfirmsPersistenceOnlyOnSuccess(): Unit = runBlocking {
        // 1. Blank form rejected
        val blank = BiometricFormValidator.validate(BiometricFormInput(), WeightUnit.KG, LengthUnit.CM)
        assertFalse(blank.isValid)
        assertNotNull(blank.generalError)

        // 2. Mixed valid + invalid input rejected completely (no silent drop of invalid bodyFat)
        val mixed = BiometricFormValidator.validate(
            BiometricFormInput(weight = "80.5", bodyFat = "not-a-num", rhr = "58"),
            WeightUnit.KG,
            LengthUnit.CM
        )
        assertFalse(mixed.isValid)
        assertTrue(mixed.fieldErrors.containsKey("bodyFat"))
        assertNull(mixed.values)

        // 3. Out-of-range values rejected
        val outOfRange = BiometricFormValidator.validate(
            BiometricFormInput(weight = "500", sleep = "28", rhr = "12"),
            WeightUnit.KG,
            LengthUnit.CM
        )
        assertFalse(outOfRange.isValid)
        assertTrue(outOfRange.fieldErrors.containsKey("weight"))
        assertTrue(outOfRange.fieldErrors.containsKey("sleep"))
        assertTrue(outOfRange.fieldErrors.containsKey("rhr"))

        // 4. Valid comma decimal input passes and converts units accurately
        val valid = BiometricFormValidator.validate(
            BiometricFormInput(weight = "79,5", bodyFat = "14,2", sleep = "7,5", rhr = "54"),
            WeightUnit.KG,
            LengthUnit.CM
        )
        assertTrue(valid.isValid)
        val validValues = valid.values!!
        assertEquals(79.5, validValues.weightKg!!, 0.01)
        assertEquals(14.2, validValues.bodyFatPct!!, 0.01)
        assertEquals(7.5, validValues.sleepHours!!, 0.01)
        assertEquals(54, validValues.restingHrBpm)

        // 5. ViewModel persists valid record and rejects invalid without DB writes
        val vm = ProgressViewModel(repository)
        val invalidResult = vm.validateAndSaveBiometric(
            BiometricFormInput(weight = "80", bodyFat = "bad"),
            WeightUnit.KG,
            LengthUnit.CM
        )
        assertTrue(invalidResult.isFailure)
        assertEquals(0, repository.getAllBiometricsOnce().size)

        val validResult = vm.validateAndSaveBiometric(
            BiometricFormInput(weight = "79,5", rhr = "54", notes = "Morning check"),
            WeightUnit.KG,
            LengthUnit.CM
        )
        assertTrue(validResult.isSuccess)
        assertEquals(1, repository.getAllBiometricsOnce().size)

        // 6. Persistence failure (closed DB) returns Result.failure rather than false confirmation
        db.close()
        val failedPersist = vm.saveBiometric(validValues)
        assertTrue("Expected failure when DB persistence fails", failedPersist.isFailure)
    }

    // -------------------------------------------------------------------------
    // #118 — Keep seven-day weight change within the selected week
    // -------------------------------------------------------------------------
    @Test
    fun issue118_sevenDayWeightDelta_neverFallsBackToHistoricalOrSameDayWeighIns() {
        val anchor = "2026-04-15"

        // 1. Only 1 weigh-in in the selected 7-day window + 2 old weigh-ins from months ago -> MUST return null
        val sparseWithHistory = listOf(
            BiometricLogEntity(id = 1, dateKey = "2025-11-01", weightKg = 90.0, recordedAtEpochMs = 1_000L),
            BiometricLogEntity(id = 2, dateKey = "2026-02-01", weightKg = 84.0, recordedAtEpochMs = 2_000L),
            BiometricLogEntity(id = 3, dateKey = "2026-04-14", weightKg = 80.0, recordedAtEpochMs = 3_000L)
        )
        assertNull(
            "Must NOT fall back to months-old history when <2 distinct days exist in the 7-day window",
            WellnessViewModel.computeSevenDayWeightDelta(sparseWithHistory, anchor)
        )

        // 2. Two weigh-ins on the SAME calendar day inside the 7-day window -> MUST return null
        val sameDayOnly = listOf(
            BiometricLogEntity(id = 1, dateKey = "2026-04-15", weightKg = 79.8, recordedAtEpochMs = 10_000L),
            BiometricLogEntity(id = 2, dateKey = "2026-04-15", weightKg = 81.1, recordedAtEpochMs = 20_000L)
        )
        assertNull(
            "Same-day weigh-ins must not be treated as a 7-day weight trend",
            WellnessViewModel.computeSevenDayWeightDelta(sameDayOnly, anchor)
        )

        // 3. Valid multi-day weigh-ins inside the 7-day window (plus older noise outside the window)
        // Window is 2026-04-09..2026-04-15. Day 2026-04-08 is outside!
        val multiDay = listOf(
            BiometricLogEntity(id = 1, dateKey = "2026-04-08", weightKg = 85.0, recordedAtEpochMs = 1_000L), // outside window
            BiometricLogEntity(id = 2, dateKey = "2026-04-10", weightKg = 81.0, recordedAtEpochMs = 2_000L),
            BiometricLogEntity(id = 3, dateKey = "2026-04-10", weightKg = 80.6, recordedAtEpochMs = 3_000L), // latest on Apr 10
            BiometricLogEntity(id = 4, dateKey = "2026-04-15", weightKg = 79.9, recordedAtEpochMs = 4_000L)
        )
        val delta = WellnessViewModel.computeSevenDayWeightDelta(multiDay, anchor)
        assertNotNull(delta)
        assertEquals(-0.7, delta!!, 0.001)
    }

    // -------------------------------------------------------------------------
    // #112 — Respect remaining energy and carbohydrate goals in food suggestions
    // -------------------------------------------------------------------------
    @Test
    fun issue112_macroGapRecommender_enforcesStrictEnergyAndCarbCeilings() {
        val highCarbFav = FavoriteFoodEntity(
            id = 1,
            name = "Loaded Bagel",
            servingGrams = 120.0,
            calories = 280.0,
            proteinG = 10.0,
            carbsG = 56.0,
            fatG = 2.0
        )

        // 1. Unconfigured targets -> no suggestions
        val unconfigured = MacroGapRecommender.recommend(
            hasConfiguredTargets = false,
            remainingCalories = 400,
            remainingProteinG = 40,
            remainingCarbsG = 50
        )
        assertEquals(MacroGapRecommendationStatus.TARGETS_NOT_CONFIGURED, unconfigured.status)
        assertTrue(unconfigured.suggestions.isEmpty())

        // 2. Over calorie target with protein gap -> NO default food suggestions, clear conflict note + opt-in alternatives
        val overKcal = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = -150,
            remainingProteinG = 35,
            remainingCarbsG = 10,
            favorites = listOf(highCarbFav)
        )
        assertEquals(MacroGapRecommendationStatus.OVER_CALORIE_BUDGET, overKcal.status)
        assertTrue("Must NOT suggest calorie-bearing foods by default when over calorie target", overKcal.suggestions.isEmpty())
        assertNotNull(overKcal.proteinConflictNote)
        assertTrue(overKcal.optInLeanProteinAlternatives.isNotEmpty())
        assertTrue(overKcal.optInLeanProteinAlternatives.all { it.carbsG <= 2.0 })

        // 3. Tight calorie ceiling (100 kcal) -> NEVER exceeds 100 kcal (no +90 overshoot or 180 floor)
        val tightKcal = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 100,
            remainingProteinG = 20,
            remainingCarbsG = 30
        )
        assertEquals(MacroGapRecommendationStatus.HAS_SUGGESTIONS, tightKcal.status)
        assertTrue(tightKcal.suggestions.isNotEmpty())
        assertTrue(
            "Every suggestion must stay <= 100 kcal",
            tightKcal.suggestions.all { it.calories <= 100.0 }
        )

        // 4. Low remaining carbs (5g) -> excludes high-carb favorites and whole foods (oats, banana, tuna+crackers)
        val lowCarb = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 350,
            remainingProteinG = 30,
            remainingCarbsG = 5,
            favorites = listOf(highCarbFav)
        )
        assertEquals(MacroGapRecommendationStatus.HAS_SUGGESTIONS, lowCarb.status)
        assertTrue(lowCarb.suggestions.isNotEmpty())
        assertTrue(
            "Every suggestion must respect remainingCarbsG <= 5g",
            lowCarb.suggestions.all { it.carbsG <= 5.0 && it.calories <= 350.0 }
        )

        // 5. Over carb target (-15g) with calories still remaining -> ONLY strict 0g-carb foods suggested
        val overCarbs = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 300,
            remainingProteinG = 30,
            remainingCarbsG = -15,
            favorites = listOf(highCarbFav)
        )
        assertEquals(MacroGapRecommendationStatus.HAS_SUGGESTIONS, overCarbs.status)
        assertTrue(overCarbs.suggestions.isNotEmpty())
        assertTrue(
            "When already over carbs, default suggestions MUST have 0.0g carbs",
            overCarbs.suggestions.all { it.carbsG == 0.0 && it.calories <= 300.0 }
        )

        // 6. Too tight for any food (40 kcal left, protein gap still open) -> NO_FITTING_FOODS
        val impossible = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 40,
            remainingProteinG = 25,
            remainingCarbsG = 0
        )
        assertEquals(MacroGapRecommendationStatus.NO_FITTING_FOODS, impossible.status)
        assertTrue(impossible.suggestions.isEmpty())
    }

    @Test
    fun issue112_zeroAndFractionalCarbBudgets_neverExceedAllowanceInDefaultSuggestions() {
        val twoGramShake = FavoriteFoodEntity(
            id = 10,
            name = "Shake",
            servingGrams = 30.0,
            calories = 120.0,
            proteinG = 24.0,
            carbsG = 2.0,
            fatG = 1.0
        )
        val tinyCarbFav = FavoriteFoodEntity(
            id = 11,
            name = "Egg White Omelette",
            servingGrams = 150.0,
            calories = 85.0,
            proteinG = 18.0,
            carbsG = 0.2,
            fatG = 0.3
        )
        val halfGramFav = FavoriteFoodEntity(
            id = 12,
            name = "Deli Turkey Slice",
            servingGrams = 80.0,
            calories = 80.0,
            proteinG = 16.0,
            carbsG = 0.5,
            fatG = 0.5
        )
        val highCarbRecipe = SavedRecipeEntity(
            id = 20,
            name = "Post-Workout Rice Bowl",
            servings = 1,
            servingGrams = 400.0,
            caloriesPerServing = 320.0,
            proteinPerServingG = 32.0,
            carbsPerServingG = 38.0,
            fatPerServingG = 4.0
        )

        // 1. Exact repro from issue #112: remainingCarbsG = 0 -> Shake (2g), Whey (2g), Eggs (1.5g), Turkey (0.5g) MUST be excluded
        val zeroCarb = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 300,
            remainingProteinG = 40,
            remainingCarbsG = 0.0,
            favorites = listOf(twoGramShake),
            savedRecipes = listOf(highCarbRecipe)
        )
        assertEquals(MacroGapRecommendationStatus.HAS_SUGGESTIONS, zeroCarb.status)
        assertTrue(zeroCarb.suggestions.isNotEmpty())
        assertTrue(
            "All default suggestions at 0g remaining carbs MUST have 0.0g carbs: ${zeroCarb.suggestions.map { "${it.name}=${it.carbsG}g" }}",
            zeroCarb.suggestions.all { it.carbsG == 0.0 && it.calories <= 300.0 }
        )
        assertFalse(zeroCarb.suggestions.any { it.name == "Shake" })

        // 2. Fractional carb budget (e.g., 100.0g target - 99.8g consumed = 0.2g remaining)
        val fractionalCarb = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 250,
            remainingProteinG = 30,
            remainingCarbsG = 100.0 - 99.8,
            favorites = listOf(tinyCarbFav, halfGramFav, twoGramShake)
        )
        assertEquals(MacroGapRecommendationStatus.HAS_SUGGESTIONS, fractionalCarb.status)
        assertTrue(fractionalCarb.suggestions.any { it.name == "Egg White Omelette" })
        assertFalse(fractionalCarb.suggestions.any { it.name == "Deli Turkey Slice" })
        assertFalse(fractionalCarb.suggestions.any { it.name == "Shake" })
        assertTrue(fractionalCarb.suggestions.all { it.carbsG <= 0.2 + 1e-6 })

        // 3. No 0g-carb food fits under 90 kcal -> NO_FITTING_FOODS with opt-in lean alternatives kept separate
        val noZeroCarbFits = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 90,
            remainingProteinG = 25,
            remainingCarbsG = 0.0,
            favorites = listOf(twoGramShake)
        )
        assertEquals(MacroGapRecommendationStatus.NO_FITTING_FOODS, noZeroCarbFits.status)
        assertTrue(noZeroCarbFits.suggestions.isEmpty())
        assertTrue(noZeroCarbFits.optInLeanProteinAlternatives.isNotEmpty())

        // 4. Saved recipe included only when BOTH calories and carbs fit
        val recipeFits = MacroGapRecommender.recommend(
            hasConfiguredTargets = true,
            remainingCalories = 350,
            remainingProteinG = 30,
            remainingCarbsG = 40.0,
            savedRecipes = listOf(highCarbRecipe)
        )
        assertTrue(recipeFits.suggestions.any { it.name == "Post-Workout Rice Bowl" })
    }
}
