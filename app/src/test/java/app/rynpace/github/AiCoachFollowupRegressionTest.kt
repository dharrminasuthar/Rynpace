package app.rynpace.github

import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.asImageBitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricAppGraph
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.ExportSafetyPolicy
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiActionProposalParser
import app.rynpace.github.data.ai.AiProposalChannelOptions
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SubscriptionAiBridge
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.network.OpenFoodFactsResponse
import app.rynpace.github.data.network.OpenFoodFactsSearchResponse
import app.rynpace.github.data.platform.BackupEncryptionPolicy
import app.rynpace.github.data.platform.BackupFileKind
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.SecureClipboardHelper
import app.rynpace.github.data.platform.ShareCardGenerator
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.components.BoundedBitmapDecoder
import app.rynpace.github.ui.progress.ProgressViewModel
import app.rynpace.github.ui.workout.ExerciseMotionPattern
import app.rynpace.github.ui.workout.Mini3DPreviewCache
import app.rynpace.github.ui.workout.MuscleZone
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiCoachFollowupRegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var repo: CoreMetricRepository

    private val stubOffApi = object : OpenFoodFactsApi {
        override suspend fun getProductByBarcode(barcode: String, fields: String) =
            OpenFoodFactsResponse(status = 0, code = barcode, product = null)

        override suspend fun searchProducts(
            query: String,
            searchSimple: Int,
            action: String,
            json: Int,
            pageSize: Int,
            fields: String
        ) = OpenFoodFactsSearchResponse(count = 0, products = emptyList())

        override suspend fun findHealthierAlternatives(
            categoryTag: String,
            grades: String,
            sortBy: String,
            pageSize: Int,
            fields: String
        ) = OpenFoodFactsSearchResponse(count = 0, products = emptyList())
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("coremetric_step_sensor_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        CoreMetricAppGraph.resetForTest()
        Mini3DPreviewCache.clearForTest()
        BoundedBitmapDecoder.clearCacheForTest()

        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        repo = CoreMetricRepository(db, stubOffApi, prefsRepo)
    }

    @After
    fun tearDown() {
        CoreMetricAppGraph.resetForTest()
        Mini3DPreviewCache.clearForTest()
        BoundedBitmapDecoder.clearCacheForTest()
        db.close()
    }

    // -------------------------------------------------------------------------
    // Follow-up 1: Spreadsheet-Safe Text & Centralized Filename Normalization
    // -------------------------------------------------------------------------

    @Test
    fun followup01_csvFreeTextNeutralizesFormulasWhileKeepingNumericsPureAndRoundTripping(): Unit = runBlocking {
        val rawTitle = "=SUM(A1:A5) \"Upper\" +Push"
        val rawNote = "   -Felt strong\n@gym café 日本語"
        val rawFood = "+100% Greek Yogurt, \"Plain\""

        val workoutsCsv = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.WORKOUTS,
            workouts = listOf(
                WorkoutSessionWithSets(
                    session = WorkoutSessionEntity(
                        id = 1L,
                        dateKey = "2026-04-02",
                        startedAtEpochMs = 1_743_580_800_000L,
                        title = rawTitle,
                        durationMinutes = 48,
                        notes = rawNote
                    ),
                    sets = listOf(
                        WorkoutSetEntity(
                            id = 1L,
                            sessionId = 1L,
                            exerciseName = "@Bench Press",
                            muscleGroup = "Chest",
                            setOrder = 1,
                            weightKg = 82.5,
                            reps = 8,
                            rpe = 8.5,
                            setType = "NORMAL"
                        )
                    )
                )
            ),
            foodLogs = emptyList()
        )

        // Free text starting with formula trigger (=, @, whitespace+-) is neutralized with leading '
        assertTrue(workoutsCsv.contains("'=SUM(A1:A5)"))
        assertTrue(workoutsCsv.contains("'@Bench Press"))
        assertTrue(workoutsCsv.contains("'   -Felt strong"))

        // Genuine numeric fields remain pure numbers (no leading apostrophe)
        assertTrue(workoutsCsv.contains(",48,"))
        assertTrue(workoutsCsv.contains(",82.5,8,"))

        // Nutrition CSV round-trip restores literal text without apostrophe artifact
        val nutritionCsv = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.NUTRITION,
            workouts = emptyList(),
            foodLogs = listOf(
                FoodLogEntity(
                    id = 1L,
                    dateKey = "2026-04-02",
                    mealSlot = "BREAKFAST",
                    name = rawFood,
                    brand = "=BrandCo",
                    servingGrams = 200.0,
                    calories = 180.0,
                    proteinG = 20.0,
                    carbsG = 8.0,
                    fatG = 4.0
                )
            )
        )
        assertTrue(nutritionCsv.contains("'+100% Greek Yogurt"))
        assertTrue(nutritionCsv.contains("'=BrandCo"))
        assertTrue(nutritionCsv.contains(",200.0,180,20.0,8.0,4.0,"))

        // Restore policy strips exactly one neutralizing prefix only when followed by a trigger
        assertEquals(rawTitle, ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(ExportSafetyPolicy.neutralizeSpreadsheetText(rawTitle)))
        assertEquals(rawNote, ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(ExportSafetyPolicy.neutralizeSpreadsheetText(rawNote)))
        assertEquals(rawFood, ExportSafetyPolicy.restoreNeutralizedSpreadsheetText(ExportSafetyPolicy.neutralizeSpreadsheetText(rawFood)))
        // Ordinary text starting with an apostrophe (e.g. 'Twas) is preserved untouched
        assertEquals("'Twas a good day", ExportSafetyPolicy.restoreNeutralizedSpreadsheetText("'Twas a good day"))

        // Round-trip CSV import restores literal names cleanly into Room
        val importResult = FitnessMigrationImporter.importNutritionCsv(repo, nutritionCsv)
        assertTrue(importResult.isSuccess)
        assertEquals(1, importResult.getOrThrow().rowsImported)
        val importedLogs = repo.getAllFoodLogsOnce()
        assertEquals(1, importedLogs.size)
        assertEquals(rawFood, importedLogs.first().name)
        assertEquals("=BrandCo", importedLogs.first().brand)
    }

    @Test
    fun followup01_filenameNormalizationHandlesQuotesBlankNamesReservedAndUnicode() {
        val blank = ExportSafetyPolicy.familyPackFilename("   ")
        assertEquals("rynpace_family_group.json", blank)

        val nasty = ExportSafetyPolicy.familyPackFilename("../\"CON\":*|?<>\\café 日本語!")
        assertTrue(nasty.endsWith(".json"))
        assertFalse(nasty.contains('/'))
        assertFalse(nasty.contains('\\'))
        assertFalse(nasty.contains('"'))
        assertFalse(nasty.contains(':'))
        assertTrue(nasty.contains("café") || nasty.contains("日本語"))

        val reserved = ExportSafetyPolicy.normalizeExportFilename("CON", "fallback", "csv")
        assertNotEquals("CON.csv", reserved)
        assertTrue(reserved.endsWith(".csv"))

        val veryLong = ExportSafetyPolicy.normalizeExportFilename("a".repeat(200), "fallback", "csv")
        assertTrue(veryLong.removeSuffix(".csv").length <= ExportSafetyPolicy.DEFAULT_MAX_FILENAME_BASE_LENGTH)
        assertTrue(veryLong.endsWith(".csv"))
    }

    // -------------------------------------------------------------------------
    // Follow-up 2: Sensitive Clipboard Copies & Redacted Setup Templates
    // -------------------------------------------------------------------------

    @Test
    fun followup02_defaultSetupSnippetsRedactSecretAndSensitiveClipboardSetsPlatformFlag() {
        val fakeToken = java.util.UUID.randomUUID().toString()
        val mcpRedacted = LocalMcpRestBridgeServer.buildMcpClientConfigSnippet(
            endpointUrl = "https://alex.coremetric.io/mcp",
            bearerToken = fakeToken
        )
        assertFalse(mcpRedacted.contains(fakeToken))
        assertTrue(mcpRedacted.contains(SecureClipboardHelper.REDACTED_TOKEN_PLACEHOLDER))

        val curlRedacted = LocalMcpRestBridgeServer.buildCurlQuickStartSnippet(
            restBaseUrl = "https://alex.coremetric.io/api/v1",
            bearerToken = fakeToken
        )
        assertFalse(curlRedacted.contains(fakeToken))
        assertTrue(curlRedacted.contains(SecureClipboardHelper.REDACTED_TOKEN_PLACEHOLDER))

        val masked = SecureClipboardHelper.maskSecretForDisplay(fakeToken)
        assertFalse(masked.contains(fakeToken.substring(6, 22)))
        assertTrue(masked.contains("•"))

        // Sensitive ClipData marks EXTRA_IS_SENSITIVE = true
        val sensitiveClip = SecureClipboardHelper.buildSensitiveClipData("CoreMetric Bearer Token", fakeToken)
        val extras = sensitiveClip.description.extras
        assertNotNull(extras)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            assertTrue(extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false))
        } else {
            assertTrue(extras!!.getBoolean("android.content.extra.IS_SENSITIVE", false))
        }

        // Public setup copy does not mark EXTRA_IS_SENSITIVE
        SecureClipboardHelper.copyPublicSetupText(context, "Endpoint", "https://alex.coremetric.io/mcp")
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        assertEquals("https://alex.coremetric.io/mcp", cm.primaryClip?.getItemAt(0)?.text?.toString())
        val pubExtras = cm.primaryClip?.description?.extras
        assertFalse(pubExtras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true)
    }

    // -------------------------------------------------------------------------
    // Follow-up 3: Maintainable Backup Encryption Policy & Format Evolution
    // -------------------------------------------------------------------------

    @Test
    fun followup03_backupEncryptionV3BindsHeaderAadSupportsLegacyV2AndRejectsTamperedOrUnsupportedBeforeDb(): Unit = runBlocking {
        repo.addFoodLog(
            FoodLogEntity(
                dateKey = "2026-04-02",
                mealSlot = "LUNCH",
                name = "Existing Protected Meal",
                brand = "CoreMetric",
                servingGrams = 150.0,
                calories = 400.0,
                proteinG = 35.0,
                carbsG = 40.0,
                fatG = 10.0
            )
        )

        val plainBackup = BackupRestoreManager.exportFullBackupJson(db, context)
        val encryptedV3 = BackupRestoreManager.encryptBackupJson(plainBackup, "StrongPass!2026")
        val v3Obj = JSONObject(encryptedV3)
        assertEquals(BackupEncryptionPolicy.CURRENT_ENVELOPE_VERSION, v3Obj.getInt("version"))
        assertEquals(BackupEncryptionPolicy.CURRENT_WRITE_SPEC.policyId, v3Obj.getString("policyId"))
        assertEquals(BackupEncryptionPolicy.CURRENT_WRITE_SPEC.defaultIterations, v3Obj.getInt("iterations"))

        // Valid v3 decrypt & inspect succeeds cleanly
        val decryptedV3 = BackupRestoreManager.decryptAndInspectBackupJson(encryptedV3, "StrongPass!2026")
        assertEquals(3, decryptedV3.envelopeVersion)
        assertFalse(decryptedV3.isLegacyEncryptionFormat)
        assertEquals(1, decryptedV3.inspection.foodLogsCount)

        // Tampering with v3 header metadata (bound by AAD) fails authentication!
        val tamperedV3 = JSONObject(encryptedV3).apply { put("policyId", "tampered-policy") }.toString()
        assertTrue(runCatching { BackupRestoreManager.decryptBackupJson(tamperedV3, "StrongPass!2026") }.isFailure)

        // Unsupported future version fails validation immediately without touching DB
        val futureObj = JSONObject(encryptedV3).apply { put("version", 99) }.toString()
        val inspectedFuture = BackupRestoreManager.inspectBackupJson(futureObj)
        assertEquals(BackupFileKind.UNSUPPORTED_VERSION, inspectedFuture.kind)
        assertTrue(runCatching { BackupRestoreManager.decryptBackupJson(futureObj, "StrongPass!2026") }.isFailure)

        // Unknown KDF or out-of-bounds iterations fail before key derivation
        val badKdf = JSONObject(encryptedV3).apply { put("kdf", "MD5") }.toString()
        assertTrue(BackupEncryptionPolicy.validateEnvelope(JSONObject(badKdf)) is BackupEncryptionPolicy.EnvelopeValidationResult.UnsupportedFormat)
        val hugeIter = JSONObject(encryptedV3).apply { put("iterations", 99_999_999) }.toString()
        assertTrue(BackupEncryptionPolicy.validateEnvelope(JSONObject(hugeIter)) is BackupEncryptionPolicy.EnvelopeValidationResult.UnsupportedFormat)

        // Legacy v2 envelope (no AAD, 120_000 iterations) remains readable and emits migration notice
        val legacySalt = ByteArray(16) { (it + 7).toByte() }
        val legacyIv = ByteArray(12) { (it + 3).toByte() }
        val keySpec = PBEKeySpec("LegacyPass!2".toCharArray(), legacySalt, 120_000, 256)
        val secretKey = SecretKeySpec(
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(keySpec).encoded,
            "AES"
        )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, legacyIv))
        val legacyCt = cipher.doFinal(plainBackup.toByteArray(Charsets.UTF_8))
        val enc = Base64.getEncoder()
        val legacyV2Json = JSONObject().apply {
            put("type", BackupEncryptionPolicy.ENCRYPTED_BACKUP_TYPE)
            put("version", 2)
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iterations", 120_000)
            put("cipher", "AES-256-GCM")
            put("saltB64", enc.encodeToString(legacySalt))
            put("ivB64", enc.encodeToString(legacyIv))
            put("ciphertextB64", enc.encodeToString(legacyCt))
        }.toString()

        val legacyPreview = BackupRestoreManager.decryptAndInspectBackupJson(legacyV2Json, "LegacyPass!2")
        val v1 = JSONObject(legacyV2Json).put("version", 1).toString()
        val legacyV1 = BackupRestoreManager.decryptAndInspectBackupJson(v1, "LegacyPass!2")
        assertEquals(1, legacyV1.envelopeVersion)
        assertEquals(1, legacyV1.inspection.foodLogsCount)
        assertTrue(legacyPreview.isLegacyEncryptionFormat)
        assertNotNull(legacyPreview.encryptionMigrationNotice)

        // Wrong password leaves existing DB data completely untouched
        assertTrue(runCatching { BackupRestoreManager.decryptBackupJson(encryptedV3, "WrongPassword!") }.isFailure)
        assertEquals(1, repo.getAllFoodLogsOnce().size)
    }

    // -------------------------------------------------------------------------
    // Follow-up 4: Dependency Inventory & OkHttp Version Alignment
    // -------------------------------------------------------------------------

    @Test
    fun followup04_dependencyInventoryExistsAndOkHttpAligned() {
        val projectRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "gradle/libs.versions.toml").exists() }
        assertNotNull("Expected to locate project root with gradle/libs.versions.toml", projectRoot)
        val tomlText = File(projectRoot!!, "gradle/libs.versions.toml").readText()
        val version = tomlText.lineSequence().single { it.startsWith("okhttp = \"") }
            .substringAfter('"').substringBefore('"')
        assertEquals("Resolved OkHttp must match the catalog", version, okhttp3.OkHttp.VERSION)
        val inventory = File(projectRoot, "DEPENDENCY_INVENTORY.md").readText()
        assertTrue("Inventory should record declared and resolved versions",
            inventory.contains("| `com.squareup.okhttp3:okhttp` | `$version` | `$version` |"))
    }

    // -------------------------------------------------------------------------
    // Follow-up 5: StepSensorManager Write Coalescing & #104 Continuity
    // -------------------------------------------------------------------------

    @Test
    fun followup05_stepSensorCoalescesRedundantWritesFlushesOnLifecycleAndPreservesRebootContinuity() {
        var fakeClockMs = 1_000L
        val manager = StepSensorManager(context, clockMs = { fakeClockMs })

        // First reading initializes baseline -> 1 persisted write
        val r0 = manager.recordCumulativeReadingDetailed("2026-04-02", 1000)
        assertEquals(0, r0.dailySteps)
        assertEquals(1, manager.persistedWriteCountForTest)

        // Identical duplicate sensor bursts -> 0 extra disk writes
        repeat(10) {
            val dup = manager.recordCumulativeReadingDetailed("2026-04-02", 1000)
            assertEquals(0, dup.dailySteps)
        }
        assertEquals(1, manager.persistedWriteCountForTest)

        // Small step increments (< 25 steps and < 30s) coalesce in memory with 0 disk writes
        fakeClockMs += 5_000L
        assertEquals(10, manager.recordCumulativeReading("2026-04-02", 1010))
        assertEquals(1, manager.persistedWriteCountForTest)

        // Crossing step delta threshold (>= 25) triggers a coalesced checkpoint write
        fakeClockMs += 2_000L
        val r25 = manager.recordCumulativeReadingDetailed("2026-04-02", 1030)
        assertEquals(30, r25.dailySteps)
        assertTrue(r25.persistedCheckpoint)
        assertEquals(2, manager.persistedWriteCountForTest)

        // Small increment followed by lifecycle flushCheckpoint() persists cleanly
        fakeClockMs += 1_000L
        assertEquals(38, manager.recordCumulativeReading("2026-04-02", 1038))
        assertEquals(2, manager.persistedWriteCountForTest)
        assertTrue(manager.flushCheckpoint())
        assertEquals(3, manager.persistedWriteCountForTest)
        // Second flush with no new changes is a no-op
        assertFalse(manager.flushCheckpoint())
        assertEquals(3, manager.persistedWriteCountForTest)

        // Reboot continuity (#104): hardware counter drops to 5 -> preserves prior 38 + 5 = 43 and persists immediately
        fakeClockMs += 1_000L
        val reboot = manager.recordCumulativeReadingDetailed("2026-04-02", 5)
        assertTrue(reboot.resetDetected)
        assertEquals(43, reboot.dailySteps)
        assertEquals(4, manager.persistedWriteCountForTest)
    }

    // -------------------------------------------------------------------------
    // Follow-up 6: Off-Main Disk & Bitmap Work
    // -------------------------------------------------------------------------

    @Test
    fun followup06_progressPhotoDeletionAndShareCardRenderingRunOffMainThreadAndRecycleBitmaps(): Unit = runBlocking {
        val ioThreadName = AtomicReference<String>("")
        val renderThreadName = AtomicReference<String>("")
        val ioExec = Executors.newSingleThreadExecutor { r -> Thread(r, "cm-test-io") }
        val renderExec = Executors.newSingleThreadExecutor { r -> Thread(r, "cm-test-render") }
        val ioDispatcher = ioExec.asCoroutineDispatcher()
        val renderDispatcher = renderExec.asCoroutineDispatcher()

        try {
            // 1. ShareCardGenerator renders on renderDispatcher, writes PNG on ioDispatcher, and recycles bitmap
            var createdBitmap: Bitmap? = null
            val shareResult = ShareCardGenerator.writeCardToShareFileOffMain(
                context = context,
                rawFileBase = "weekly \"report\" / 2026",
                renderDispatcher = renderDispatcher,
                ioDispatcher = ioDispatcher,
                renderBitmap = {
                    renderThreadName.set(Thread.currentThread().name)
                    Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { createdBitmap = it }
                }
            )
            assertTrue(shareResult.isSuccess)
            val file = shareResult.getOrThrow()
            assertTrue(file.exists() && file.length() > 0L)
            assertTrue(file.name.endsWith(".png"))
            assertFalse(file.name.contains('"'))
            assertTrue("Expected render thread cm-test-render, got ${renderThreadName.get()}", renderThreadName.get().startsWith("cm-test-render"))
            assertTrue("Share card bitmap must be recycled after compression", createdBitmap!!.isRecycled)

            // 2. ProgressViewModel deletes managed photo file off main thread via injected ioDispatcher
            val photosDir = File(context.filesDir, "progress_photos").apply { mkdirs() }
            val photoFile = File(photosDir, "test_photo_1.jpg").apply { writeText("synthetic-jpeg") }
            val insertedId = repo.addProgressPhoto(
                ProgressPhotoEntity(
                    dateKey = "2026-04-02",
                    pose = "Front",
                    filePath = photoFile.absolutePath,
                    note = "Test"
                )
            )
            val trackingIoExec = Executors.newSingleThreadExecutor { r ->
                Thread({
                    ioThreadName.set(Thread.currentThread().name)
                    r.run()
                }, "cm-progress-io")
            }
            val progressVm = ProgressViewModel(repository = repo)
            val savedPhoto = repo.observeProgressPhotos().first().first { it.id == insertedId }
            val deletedFile = progressVm.deleteProgressPhotoConfirmed(
                photo = savedPhoto,
                context = context,
                ioDispatcher = trackingIoExec.asCoroutineDispatcher()
            )
            assertTrue("Managed progress photo file should be deleted", deletedFile)
            assertFalse("Managed progress photo file should no longer exist", photoFile.exists())
            assertTrue("DB row should be deleted", repo.observeProgressPhotos().first().isEmpty())
            assertTrue("Expected IO thread cm-progress-io, got ${ioThreadName.get()}", ioThreadName.get().startsWith("cm-progress-io"))
            trackingIoExec.shutdownNow()
        } finally {
            ioExec.shutdownNow()
            renderExec.shutdownNow()
        }
    }

    // -------------------------------------------------------------------------
    // Follow-up 7: 3D Viewport Bounded Preview Cache
    // -------------------------------------------------------------------------

    @Test
    fun followup07_mini3DPreviewCacheEnforcesHardMemoryCapAndKeysByPatternGenderTheme() {
        Mini3DPreviewCache.clearForTest()
        val keyA = Mini3DPreviewCache.Key(
            pattern = ExerciseMotionPattern.BENCH_PRESS,
            primaryZones = listOf(MuscleZone.CHEST),
            secondaryZones = listOf(MuscleZone.TRICEPS),
            gender = AvatarGender.MALE,
            isDarkTheme = true,
            sizePx = 128
        )
        val keyB = keyA.copy(gender = AvatarGender.FEMALE)
        val keyC = keyA.copy(isDarkTheme = false)
        assertNotEquals(keyA, keyB)
        assertNotEquals(keyA, keyC)

        // Insert enough 256x256 bitmaps (~256 KiB each) to exceed the 4 MiB cache cap
        for (i in 0 until 24) {
            val k = keyA.copy(sizePx = 100 + i)
            val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).asImageBitmap()
            Mini3DPreviewCache.putForTest(k, bmp)
        }
        assertTrue(
            "Cache size (${Mini3DPreviewCache.sizeBytes()}) must never exceed MAX_CACHE_BYTES (${Mini3DPreviewCache.MAX_CACHE_BYTES})",
            Mini3DPreviewCache.sizeBytes() <= Mini3DPreviewCache.MAX_CACHE_BYTES
        )
        assertTrue("LRU eviction should have evicted oldest entries", Mini3DPreviewCache.entryCount() < 24)
    }

    // -------------------------------------------------------------------------
    // Follow-up 8: Density-Neutral Drawables & Bounded Decoding
    // -------------------------------------------------------------------------

    @Test
    fun followup08_heroDrawablesResideInNodpiAndInSampleSizeBoundsLargeBitmaps() {
        val projectRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/res").exists() }
        assertNotNull(projectRoot)
        val resDir = File(projectRoot!!, "app/src/main/res")
        val nodpiDir = File(resDir, "drawable-nodpi")
        val mdpiDir = File(resDir, "drawable")

        val expectedNodpiFiles = listOf(
            "img_hero_plasma_hiit_1797720731561.webp",
            "img_hero_plasma_plate_1797720731408.webp",
            "img_hero_plasma_recovery_1797720732537.webp",
            "img_hero_plasma_strength_1797720730739.webp",
            "img_launcher_coremetric_logo.webp"
        )
        expectedNodpiFiles.forEach { name ->
            assertTrue("$name should live in drawable-nodpi", File(nodpiDir, name).exists())
            assertFalse("$name should not remain in default mdpi drawable/", File(mdpiDir, name).exists())
        }

        // Verify power-of-2 downsampling calculation keeps large 4096x2048 photo bounded to card target
        val sampleForCard = BoundedBitmapDecoder.calculateInSampleSize(
            rawWidth = 4096,
            rawHeight = 2048,
            reqWidth = 768,
            reqHeight = 384
        )
        assertEquals(4, sampleForCard)
        assertTrue(4096 / sampleForCard <= BoundedBitmapDecoder.MAX_DECODE_DIMENSION_PX)

        // Verify ceiling applies even when target is huge
        val sampleForHuge = BoundedBitmapDecoder.calculateInSampleSize(
            rawWidth = 6000,
            rawHeight = 4000,
            reqWidth = 3000,
            reqHeight = 2000
        )
        assertTrue(sampleForHuge >= 4)
        assertTrue(6000 / sampleForHuge <= BoundedBitmapDecoder.MAX_DECODE_DIMENSION_PX)
    }

    // -------------------------------------------------------------------------
    // Follow-up 9: Shared App Graph, Shared OkHttp Pool & Idempotent Bridge Config
    // -------------------------------------------------------------------------

    @Test
    fun followup09_appGraphSharesSingletonsAndOkHttpPoolAndBridgeConfigIsIdempotent() {
        val g1 = CoreMetricAppGraph.getInstance(context)
        val g2 = CoreMetricAppGraph.getInstance(context)
        assertSame(g1, g2)
        assertSame(g1.repository, g2.repository)
        assertSame(g1.aiVaultRepository, g2.aiVaultRepository)

        // Derived OkHttpClients share the exact same ConnectionPool and Dispatcher while keeping distinct timeouts
        assertSame(g1.sharedOkHttpClient.connectionPool, g1.aiProviderHttpClient.connectionPool)
        assertSame(g1.sharedOkHttpClient.dispatcher, g1.aiProviderHttpClient.dispatcher)
        assertSame(g1.sharedOkHttpClient.connectionPool, g1.externalMcpHttpClient.connectionPool)
        assertSame(g1.sharedOkHttpClient.connectionPool, g1.localMcpRestBridgeServer.tunnelClient.client.connectionPool)
        assertNotEquals(g1.aiProviderHttpClient.readTimeoutMillis, g1.externalMcpHttpClient.readTimeoutMillis)

        // Bridge applyConfig is idempotent: re-applying identical disabled config does not re-execute teardown
        val bridge = LocalMcpRestBridgeServer(
            repository = repo,
            approvalCoordinator = AgentApprovalCoordinator(repo, prefsRepo),
            baseHttpClient = g1.sharedOkHttpClient
        )
        val disabledCfg = LocalBridgeConfig(enabled = false, port = 8787, bearerToken = "tok_1")
        bridge.applyConfig(disabledCfg)
        assertEquals(1, bridge.configApplyCountForTest)
        bridge.applyConfig(disabledCfg)
        bridge.applyConfig(disabledCfg.copy())
        assertEquals("Re-applying identical bridge config must be a no-op", 1, bridge.configApplyCountForTest)
        bridge.shutdown()
    }

    // -------------------------------------------------------------------------
    // Follow-up 10: Unified AI Action/Proposal Parser Across Coach & Subscription
    // -------------------------------------------------------------------------

    @Test
    fun followup10_unifiedParserHandlesFormattingVariationsErrorsDeduplicationAndZeroDirectDbWrites(): Unit = runBlocking {
        val mixedReply = """
            Great job on your training! Here are your proposed logs:
            <COREMETRIC_PROPOSE   type = 'log_food' >
              {"name":"Oatmeal Bowl","calories":420,"proteinG":18,"carbsG":65,"fatG":9,"mealSlot":"breakfast","groceries":["oats"]}
            </COREMETRIC_PROPOSE >
            <coremetric_propose type="LOG_FOOD">
              {"name":"Oatmeal Bowl","calories":420,"proteinG":18,"carbsG":65,"fatG":9,"mealSlot":"BREAKFAST"}
            </coremetric_propose>
            <coremetric_propose type="LOG_WATER">{"amountMl": 600}</coremetric_propose>
            <coremetric_propose type="LOG_WATER">{malformed json</coremetric_propose>
            <coremetric_propose type="UNKNOWN_ACTION">{"foo":"bar"}</coremetric_propose>
            <mcp_call tool = 'add_note'   server = "MyVault" >{"note":"check macros"}</mcp_call>
        """.trimIndent()

        // Coach channel: parses normalized single-quoted/whitespace tags, strips groceries from LOG_FOOD,
        // deduplicates identical food proposals, captures malformed & unknown errors, and parses order-independent <mcp_call>
        val coachResult = AiActionProposalParser.parse(mixedReply, AiProposalChannelOptions.COACH_DEFAULT)
        assertEquals(2, coachResult.writeProposals.size) // 1 deduplicated LOG_FOOD + 1 LOG_WATER
        assertEquals(PendingWriteActionType.LOG_FOOD, coachResult.writeProposals[0].actionType)
        assertFalse(
            "Embedded groceries must be stripped from LOG_FOOD",
            JSONObject(coachResult.writeProposals[0].payloadJson).has("groceries")
        )
        assertEquals(PendingWriteActionType.LOG_WATER, coachResult.writeProposals[1].actionType)
        assertEquals(1, coachResult.externalMcpCalls.size)
        assertEquals("MyVault", coachResult.externalMcpCalls.first().serverName)
        assertEquals("add_note", coachResult.externalMcpCalls.first().toolName)
        assertEquals(2, coachResult.skippedCount) // malformed LOG_WATER + UNKNOWN_ACTION
        assertEquals(2, coachResult.errors.size)
        assertTrue(coachResult.cleanedText.contains("Great job on your training!"))
        assertFalse(coachResult.cleanedText.contains("<coremetric_propose"))
        assertFalse(coachResult.cleanedText.contains("<mcp_call"))

        // Subscription channel: rejects <mcp_call>, parses valid proposals identically via shared parser
        val subResult = SubscriptionAiBridge.parseExternalReply(mixedReply)
        assertEquals(2, subResult.proposals.size)
        assertEquals(3, subResult.skippedCount) // malformed LOG_WATER + UNKNOWN_ACTION + disallowed mcp_call

        // Strictly zero direct health-record DB writes occurred during parsing!
        assertTrue(repo.getAllFoodLogsOnce().isEmpty())
        assertTrue(repo.observeHydrationForDate(CoreMetricDomain.todayDateKey()).first().isEmpty())
    }

    @Test
    fun v3RequiresRegisteredPolicyAndExactIntegerMetadata() = runBlocking {
        val json = BackupRestoreManager.encryptBackupJson("{}", "SyntheticFixture2026")
        val valid = JSONObject(json)
        val invalid = listOf(
            JSONObject(json).apply { remove("policyId") },
            JSONObject(json).put("policyId", " "),
            JSONObject(json).put("policyId", "unregistered"),
            JSONObject(json).put("version", 3.5),
            JSONObject(json).put("version", "3"),
            JSONObject(json).put("iterations", valid.getInt("iterations") + 0.5),
            JSONObject(json).put("iterations", valid.getInt("iterations").toString())
        )
        invalid.forEach { envelope ->
            assertFalse(BackupEncryptionPolicy.validateEnvelope(envelope) is BackupEncryptionPolicy.EnvelopeValidationResult.Valid)
            assertTrue(runCatching { BackupRestoreManager.decryptBackupJson(envelope.toString(), "SyntheticFixture2026") }.isFailure)
        }
    }

    @Test
    fun reorderedMcpObjectsDeduplicateWithoutReorderingArraysOrChangingTypes() {
        fun call(args: String, tool: String = "save") =
            """<mcp_call server="Example" tool="$tool">$args</mcp_call>"""
        val first = call("""{"a":1,"b":[{"x":2,"y":3},4]}""")
        val reordered = call("""{"b":[{"y":3,"x":2},4],"a":1}""")
        val otherArray = call("""{"a":1,"b":[4,{"x":2,"y":3}]}""")
        val otherType = call("""{"a":"1","b":[{"x":2,"y":3},4]}""")
        val reply = listOf(first, reordered, otherArray, otherType, first.replace("save", "load")).joinToString("\n")
        fun parse(text: String) = AiActionProposalParser.parse(text, AiProposalChannelOptions.COACH_DEFAULT).externalMcpCalls
        assertEquals(4, parse(reply).size)
        assertEquals(parse(first).single().deduplicationKey, parse(reordered).single().deduplicationKey)
        assertEquals(parse(first).single().argumentsJson, parse(reply).first().argumentsJson)
    }

    @Test
    @Config(qualifiers = "xxxhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun heroResourceIsNeutralAndReusesItsBoundedBitmap() {
        val res = context.resources
        val id = R.drawable.img_hero_plasma_strength_1797720730739
        val value = android.util.TypedValue()
        res.getValue(id, value, true)
        assertEquals(android.util.TypedValue.DENSITY_NONE, value.density)
        val bitmap = BoundedBitmapDecoder.decodeBoundedDrawable(res, id, 320, 180)!!
        assertTrue("Expected width in 320..640 but was ${bitmap.width}", bitmap.width in 320..640)
        assertTrue("Expected height in 180..360 but was ${bitmap.height}", bitmap.height in 180..360)
        assertSame(bitmap, BoundedBitmapDecoder.decodeBoundedDrawable(res, id, 320, 180))
    }

    @Test
    fun cameraOnlyRedrawReusesPoseAndScrubbingInvalidatesIt() {
        val cache = app.rynpace.github.ui.workout.PoseSceneCache(
            ExerciseMotionPattern.BENCH_PRESS, listOf(MuscleZone.CHEST), emptyList(), AvatarGender.MALE
        )
        val first = cache.at(0.2f)
        assertSame(first, cache.at(0.2f))
        val next = cache.at(0.8f)
        assertNotEquals(first.first, next.first)
        assertSame(next, cache.at(0.8f))
        assertEquals(first.first, cache.at(0.2f).first)
    }
}
