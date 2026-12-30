package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.viewModelScope
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.preferences.*
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.ui.progress.*
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class StatsRegressionTest {
    private lateinit var db: CoreMetricDatabase
    private lateinit var repo: CoreMetricRepository
    private val today = LocalDate.now()
    private val end = today.toString()
    private val week = StatsPeriod.ending(today, 7)
    private val metric = UserPreferences()
    private val imperial = metric.copy(weightUnit = WeightUnit.LB, lengthUnit = LengthUnit.IN, distanceUnit = DistanceUnit.MI)
    private val zero = FoodLogEntity(dateKey = end, mealSlot = "BREAKFAST", name = "Zero", servingGrams = 50.0,
        calories = 0.0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0, missingFields = "")
    private fun ago(n: Long) = today.minusDays(n).toString()

    @Before fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
    }

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    @Test fun yearIncludesFirstSessionDuplicateValuesDatesAndPriorPeriod(): Unit = runBlocking {
        val annual = StatsPeriod.ending(today, 365)
        val first = annual.first.toString()
        repeat(15) { i ->
            repo.saveWorkout("Session", when (i) { 0 -> first; 13, 14 -> end; else -> ago(i + 1L) }, 20, "",
                listOf(WorkoutSetEntity(0, 0, "Squat", "Legs", 1, if (i == 1) 0.0 else 50.0, 5)),
                startedAtEpochMs = 500L + i)
        }
        repo.saveWorkout("Before", annual.previous.last.toString(), 20, "",
            listOf(WorkoutSetEntity(0, 0, "Squat", "Legs", 1, 25.0, 4)))
        val ledger = repo.stats(annual).first()
        val current = ledger.trend(Stat.VOLUME, metric, "Squat", null)
        assertEquals(15, current.logCount)
        assertEquals(14, current.covered)
        assertEquals(annual.count + 1, current.timeline.size)
        assertEquals(first, current.timeline.first().date)
        assertEquals(2, current.byDay.getValue(end).map { it.key }.distinct().size)
        assertEquals(0.0, current.byDay.getValue(ago(2)).single().value!!, 0.0)
        assertNull(current.timeline.first { it.date == ago(1) }.value)
        assertEquals(current.points(metric).map { it.recordKey }, current.points(imperial).map { it.recordKey })
        assertEquals(100.0, ledger.trend(Stat.VOLUME, metric, null, null, annual.previous).average!!, 0.0)
        assertEquals(1, ledger.trend(Stat.LOAD, metric, "Squat", null, StatsPeriod(today.minusDays(3), today.minusDays(3))).timeline.size)
    }

    @Test fun calendarUsesLocalDatesAcrossLeapDayAndDst() {
        val zone = ZoneId.of("America/New_York")
        val leap = StatsPeriod.ending(LocalDate.parse("2024-02-29"), 365)
        assertEquals(366, leap.count)
        val dst = StatsPeriod(LocalDate.parse("2024-03-09"), LocalDate.parse("2024-03-11"), zone)
        assertEquals(3, dst.count)
        assertEquals(zone, dst.previous.zone)
        assertEquals("2024-03-08", dst.previous.days.last())
        assertTrue(runCatching { StatsPeriod(today, today.minusDays(1)) }.isFailure)
    }

    @Test fun recapAndRecordsExcludeWarmupsAndUnfinishedSets(): Unit = runBlocking {
        val set = WorkoutSetEntity(0, 0, "Press", "Chest", 1, 50.0, 8)
        repo.saveWorkout("First", ago(1), 20, "", listOf(set, set.copy(setType = "WARMUP", weightKg = 900.0),
            set.copy(completed = false, reps = 999)))
        repo.saveWorkout("Next", end, 12, "", listOf(set.copy(weightKg = 55.0, reps = 1)))
        val stats = repo.stats(week).first()
        val pr = stats.records.single()
        assertEquals(55.0, pr.bestWeightKg, 0.0)
        assertEquals(8, pr.bestReps)
        assertEquals(CoreMetricDomain.estimateOneRepMaxKg(50.0, 8), pr.bestEstimated1RmKg, 0.0)
        assertEquals(2, stats.workingSets.size)
        assertEquals(455.0, stats.sessions.sumOf { it.session.totalVolumeKg }, 0.0)
        assertEquals(455.0, stats.sessions.sumOf { it.volume }, 0.0)
        assertEquals(2, stats.trend(Stat.MAX, metric, "Press", null).logCount)
    }

    @Test fun paceUsesTimedDistanceOnlyAndSplitsSurviveBackup(): Unit = runBlocking {
        repo.logCardioSession("Run", 10, 2.0, avgHeartRateBpm = 112, elapsedSeconds = 615, splitTimeline = "300,1.0|615,2.0")
        repo.logCardioSession("Run", 6, 1.0)
        repo.logCardioSession("Run", 12, 0.0)
        repo.logCardioSession("Cycle", 30, 22.0)
        val json = BackupRestoreManager.exportFullBackupJson(db)
        BackupRestoreManager.restoreFullBackupJson(db, json)
        val stats = repo.stats(StatsPeriod.ending(today, 30)).first()
        val pace = stats.trend(Stat.PACE, metric, null, "Run")
        assertEquals(2, pace.logCount)
        assertEquals(325.0, pace.average!!, 0.0001)
        assertEquals(1, pace.rows.count { it.value == null })
        assertEquals(1, stats.trend(Stat.HEART, metric, null, "Run").logCount)
        assertEquals(3, stats.trend(Stat.TIME, metric, null, "Run").logCount)
        assertEquals("5:25 /km", Stat.PACE.format(pace.average, metric))
        assertEquals("8:43 /mi", Stat.PACE.format(pace.average, imperial))
        val run = stats.cardio.single { it.elapsedSeconds == 615 }
        assertTrue(run.splits(metric).last().contains("5:15"))
        assertTrue(run.copy(splitTimeline = "1,NaN").splits(metric).isEmpty())
        assertTrue(stats.cardio.first { it.elapsedSeconds == null }.splits(metric).isEmpty())
    }

    @Test fun waistOnlyAndUndoKeepIndependentWeightAndHiddenGoal(): Unit = runBlocking {
        val vm = ProgressViewModel(repo)
        try {
            repo.addBiometricLog(BiometricLogEntity(dateKey = ago(1), weightKg = 72.0))
            val id = vm.validateAndSaveBiometric(BiometricFormInput(waist = "76.2"), WeightUnit.KG, LengthUnit.CM).getOrThrow()
            val data = repo.stats(week).first()
            assertNull(data.measurements.last().weightKg)
            assertEquals("30 in", Stat.WAIST.format(data.measurements.last().waistCm, imperial))
            assertEquals("72 kg", Stat.WEIGHT.format(data.measurements.first().weightKg, metric))
            val hidden = metric.copy(goalWeightKg = 69.0, hideWeightGoal = true)
            assertNull(Stat.WEIGHT.goal(hidden, null, 0))
            assertEquals(69.0, Stat.WEIGHT.goal(hidden.copy(hideWeightGoal = false), null, 0)!!, 0.0)
            val deleted = vm.deleteBiometricSuspend(id)!!
            assertTrue(vm.undoBiometricDeletionSuspend(deleted.token))
            assertEquals(2, repo.stats(week).first().measurements.size)
        } finally { vm.viewModelScope.cancel() }
    }

    @Test fun sparseAndStaleMeasurementsSuppressProjection() {
        val rows = listOf(12L, 6L, 0L).map { BiometricLogEntity(dateKey = ago(it), weightKg = 76.0) }
        val state = ProgressUiState(biometrics = rows, weightWeeklyRateKg = 0.0)
        assertNull(supportedRate(state.copy(biometrics = rows.takeLast(2)), today))
        assertNull(supportedRate(state, today.plusDays(10)))
        assertEquals(0.0, supportedRate(state, today)!!, 0.0)
    }


    @Test fun historicalHeatmapUsesRealGoalBeyondFourteenDaysAndCountsZeroMeals(): Unit = runBlocking {
        repeat(22) { repo.updateDailySteps(ago(it.toLong()), 6500, if (it == 21) 6000 else 8000) }
        assertEquals(6000, repo.observeStepsForDate(ago(21)).first().goalSteps)
        db.nutritionDao().insertFoodLog(zero.copy(dateKey = ago(24)))
        val vm = ProgressViewModel(repo)
        try {
            val calendar = withTimeout(8000) { vm.uiState.first { it.activityHeatmap90Days.size == 91 } }.activityHeatmap90Days
            assertEquals("✓", calendar.single { it.dateKey == ago(21) }.stepMark)
            assertEquals("–", calendar.last().stepMark)
            assertTrue(calendar.single { it.dateKey == ago(24) }.summary.contains("Nutrition logged"))
            assertTrue(stepLabel(null, 6000).contains("No step data"))
            assertTrue(stepLabel(DailyStepEntity(end, 0, 0), 0).contains("0 steps measured · no goal"))
            assertTrue(stepLabel(DailyStepEntity(end, 6500, 0), 6000).contains("current fallback"))
        } finally { vm.viewModelScope.cancel() }
    }

    @Test fun labelsDistinguishMeasuredZeroUnknownPartialAndAbsent(): Unit = runBlocking {
        val dao = db.nutritionDao()
        dao.insertFoodLog(zero)
        dao.insertFoodLog(zero.copy(dateKey = ago(1), name = "Unknown", missingFields = "sodium,iron"))
        dao.insertFoodLog(zero.copy(dateKey = ago(2), name = "Meal", sodiumMg = 250.0, calories = 300.0))
        dao.insertFoodLog(zero.copy(dateKey = ago(2), name = "Old", missingFields = null))
        val data = repo.stats(week).first()
        val sodium = data.trend(Stat.SODIUM, metric, null, null)
        assertEquals(2, sodium.covered)
        assertEquals(2, sodium.partial)
        assertEquals(250.0, sodium.byDay.getValue(ago(2)).single().value!!, 0.0)
        assertTrue(sodium.byDay.getValue(ago(2)).single().sources.first().contains("Meal"))
        assertNull(sodium.byDay.getValue(ago(1)).single().value)
        assertEquals(0.0, sodium.byDay.getValue(end).single().value!!, 0.0)
        assertEquals(100.0, data.intake!!, 0.0)
        assertNull(Stat.ENERGY.goal(metric, data.profile, 0))
        assertEquals(3, data.trend(Stat.ENERGY, metric, null, null).covered)
        assertNull(Stat.PROTEIN.nutrient(zero.copy(servingType = FoodServingType.CALORIE_ONLY)))
        val portion = zero.copy(servingType = FoodServingType.CALORIE_ONLY, servingGrams = 0.0,
            missingFields = "carbs,fat,vitaminA", proteinG = 18.0)
        assertEquals(18.0, Stat.PROTEIN.nutrient(portion)!!, 0.0)
        assertNull(Stat.CARBS.nutrient(portion))
        assertEquals(0.0, Stat.ENERGY.nutrient(portion)!!, 0.0)
    }

    @Test fun recoveryOverlaysOnlyActualReadingsAndPreservesSource(): Unit = runBlocking {
        repeat(3) { n ->
            repo.addBiometricLog(BiometricLogEntity(dateKey = ago(n * 2L), sleepHours = 7.0 + n, sourceType = "HEALTH_CONNECT"))
        }
        db.wellnessDao().upsertReadiness(ReadinessLogEntity(ago(20), 5, 3, 2, 3, 78))
        val data = repo.stats(StatsPeriod.ending(today, 30)).first()
        val sleep = data.trend(Stat.SLEEP, metric, null, null, week)
        assertEquals(3, sleep.covered)
        assertEquals(7, sleep.timeline.size)
        assertEquals(8.0, sleep.average!!, 0.0)
        assertTrue(sleep.rows.first().sources.single().contains("Health Connect"))
        assertEquals(2.0, data.trend(Stat.SORENESS, metric, null, null).average!!, 0.0)
        assertEquals(0, data.trend(Stat.RHR, metric, null, null).covered)
    }

    @Test fun reportIsAllowlistedAndPreviewEqualsOnlyTextPayload(): Unit = runBlocking {
        val canary = "PRIVATE_TEST_42"
        repo.saveWorkout(canary, end, 15, canary, emptyList())
        repo.addBiometricLog(BiometricLogEntity(dateKey = end, weightKg = 87.65, sleepHours = 8.0, notes = canary))
        repo.addBiometricLog(BiometricLogEntity(dateKey = ago(1), weightKg = 80.0, notes = canary))
        db.wellnessDao().upsertInjury(InjuryPainLogEntity(dateKey = end, bodyRegion = "Ankle", notes = canary))
        db.wellnessDao().insertCycleLog(CycleLogEntity(dateKey = end, isPeriodStart = true, symptomsCsv = canary))
        db.wellnessDao().insertMobilityRomLog(MobilityRomLogEntity(dateKey = end, jointMetric = "Hip", scoreValue = 50.0, notes = canary))
        db.nutritionDao().insertFoodLog(zero.copy(name = canary))
        val filter = ReportFilter(StatsPeriod.ending(today, 28))
        val private = repo.report(filter.copy(sections = Section.entries.toSet()), metric)
        listOf("87.65", "Change", "Ankle", "Hip", "Cycle").forEach { assertTrue(it, it in private.text) }
        assertFalse(canary in private.text)
        val safe = repo.report(filter, metric)
        assertTrue("Active Target: Not configured" in safe.text)
        listOf("87.65", "weight", "Ankle", "Hip", "Cycle", canary, "2400").forEach { assertFalse(it, it in safe.text) }
        val intent = safe.shareIntent()
        assertEquals(safe.text, intent.getStringExtra(android.content.Intent.EXTRA_TEXT))
        assertEquals(2, intent.extras!!.size())
        assertEquals("text/plain", intent.type)
        assertNull(intent.data)
        assertNull(intent.clipData)
        assertEquals(0, intent.flags)
        val food = repo.report(ReportFilter(week, setOf(Section.FOOD)), metric)
        assertFalse("Training" in food.text || "Recovery" in food.text)
        assertFalse(canary in food.text)
    }

    @Test fun upgradeFromPopulatedV15PreservesCardioHistoryWithoutInventingSplitTimes(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "stats-migrate-15.db"
        context.deleteDatabase(name)
        val schema = "schemas/app.rynpace.github.data.local.CoreMetricDatabase/15.json"
        val file = java.io.File(schema).takeIf { it.exists() } ?: java.io.File("app/$schema")
        val old = org.json.JSONObject(file.readText()).getJSONObject("database")
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { sqlite ->
                val tables = old.getJSONArray("entities")
                repeat(tables.length()) { index ->
                    val table = tables.getJSONObject(index)
                    fun create(definition: org.json.JSONObject) {
                        sqlite.execSQL(definition.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
                    }
                    create(table)
                    table.optJSONArray("indices")?.let { indexes ->
                        repeat(indexes.length()) { create(indexes.getJSONObject(it)) }
                    }
                }
                sqlite.execSQL("INSERT INTO cardio_sessions VALUES (19,'2026-04-12','Run',32,5.0,300,NULL,'2 split(s)',12345)")
                sqlite.version = old.getInt("version")
            }
            val migrated = Room.databaseBuilder(context, CoreMetricDatabase::class.java, name)
                .addMigrations(*CoreMetricDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
            try {
                val saved = migrated.workoutDao().getAllCardioSessionsOnce().single()
                assertEquals(19L, saved.id)
                assertEquals("2 split(s)", saved.notes)
                assertNull(saved.elapsedSeconds)
                assertNull(saved.splitTimeline)
                assertEquals(384.0, saved.pace!!, 0.0)
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }
}
