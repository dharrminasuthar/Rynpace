package app.rynpace.github.data.platform

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import androidx.room.withTransaction
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.CustomExerciseEntity
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.local.DailyStepEntity
import app.rynpace.github.data.local.FamilyGroupEntity
import app.rynpace.github.data.local.FamilyMemberEntity
import app.rynpace.github.data.local.FastingSessionEntity
import app.rynpace.github.data.local.FavoriteFoodEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.FoodServingType
import app.rynpace.github.data.local.GroceryItemEntity
import app.rynpace.github.data.local.HabitCompletionEntity
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.local.HydrationLogEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.local.ScannedProductHistoryEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.data.local.WorkoutRoutineEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.local.knownSource
import app.rynpace.github.data.preferences.UserPreferencesRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class PreferenceRestoreStage {
    APPLIED,
    ABSENT_IN_BACKUP,
    SKIPPED_NO_CONTEXT
}

class PreferenceRestoreFailedException(
    message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

data class RestoreSummary(
    val workoutsRestored: Int,
    val foodLogsRestored: Int,
    val familyGroupsRestored: Int,
    val customExercisesRestored: Int,
    val progressPhotosRestored: Int = 0,
    val progressPhotosUnavailable: Int = 0,
    val unavailablePhotoReasons: List<String> = emptyList(),
    val clinicalLogsRestored: Int = 0,
    val preferencesRestored: Boolean = false,
    val preferencesStage: PreferenceRestoreStage = if (preferencesRestored) {
        PreferenceRestoreStage.APPLIED
    } else {
        PreferenceRestoreStage.ABSENT_IN_BACKUP
    }
)

enum class BackupFileKind {
    FULL_BACKUP,
    ENCRYPTED_BACKUP,
    FAMILY_PACK,
    UNSUPPORTED_VERSION,
    INVALID
}

data class BackupSectionDiffRow(
    val key: String,
    val label: String,
    val currentLocalCount: Int,
    val incomingBackupCount: Int
) {
    val willErasePopulatedSection: Boolean
        get() = currentLocalCount > 0 && incomingBackupCount == 0
}

data class LocalDataSnapshot(
    val sectionCounts: Map<String, Int>,
    val totalRecords: Int
)

data class BackupRestoreDiff(
    val sectionRows: List<BackupSectionDiffRow>,
    val sectionsAtRiskOfWipe: List<String>,
    val totalLocalRecords: Int,
    val totalIncomingRecords: Int
) {
    val hasDataLossRisk: Boolean
        get() = sectionsAtRiskOfWipe.isNotEmpty()
}

data class FullBackupInspection(
    val kind: BackupFileKind,
    val version: Int = 0,
    val totalRecords: Int = 0,
    val workoutsCount: Int = 0,
    val foodLogsCount: Int = 0,
    val familyGroupsCount: Int = 0,
    val errorMessage: String? = null,
    val exportedAtEpochMs: Long? = null,
    val biometricsCount: Int = 0,
    val habitsCount: Int = 0,
    val cardioSessionsCount: Int = 0,
    val routinesCount: Int = 0,
    val customExercisesCount: Int = 0,
    val progressPhotosCount: Int = 0,
    val missingMediaPhotosCount: Int = 0,
    val wellnessRecoveryCount: Int = 0,
    val sectionCounts: Map<String, Int> = emptyMap(),
    val hasPreferencesSection: Boolean = false
) {
    val isEmptyValidBackup: Boolean
        get() = kind == BackupFileKind.FULL_BACKUP && totalRecords == 0
}

data class DecryptedBackupPreview(
    val decryptedJson: String,
    val inspection: FullBackupInspection,
    val envelopeVersion: Int = BackupEncryptionPolicy.CURRENT_ENVELOPE_VERSION,
    val isLegacyEncryptionFormat: Boolean = false,
    val encryptionMigrationNotice: String? = null
)

class EmptyBackupConfirmationRequiredException(
    message: String = "This backup contains 0 records. Confirm explicitly before replacing your current data with an empty backup."
) : IllegalStateException(message)

/**
 * 100% local-first JSON backup & restore + portable Family Pack transfer.
 * Users save and open `.json` files directly via Android's Storage Access Framework (SAF)
 * to their own Google Drive, OneDrive, Dropbox, iCloud Drive, or device storage.
 */
object BackupRestoreManager {

    private const val BACKUP_FORMAT_VERSION = 2
    private const val FULL_BACKUP_TYPE = "CoreMetricFullBackup"
    private const val FAMILY_PACK_TYPE = "CoreMetricFamilyPack"
    private const val ENCRYPTED_BACKUP_TYPE = "CoreMetricEncryptedBackup"
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val AES_KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val REQUIRED_FULL_BACKUP_ARRAYS = listOf(
        "workouts",
        "foodLogs",
        "biometrics",
        "familyGroups"
    )

    private val OPTIONAL_FULL_BACKUP_ARRAYS = listOf(
        "routines",
        "customExercises",
        "cardioSessions",
        "favoriteFoods",
        "hydrationLogs",
        "scanHistory",
        "fuelRecords",
        "savedRecipes",
        "groceryItems",
        "fastingSessions",
        "progressPhotos",
        "dailySteps",
        "habits",
        "readinessLogs",
        "injuryLogs",
        "cycleLogs",
        "mobilityRomLogs"
    )

    fun managedProgressPhotosDir(context: Context?): File {
        val base = context?.filesDir ?: File(System.getProperty("java.io.tmpdir") ?: ".")
        return File(base, "progress_photos").apply { mkdirs() }
    }

    /**
     * Enforces app-managed media ownership (#165): returns true only when [path] points to a
     * real file canonically contained inside [managedDir]. Prevents restored or legacy records
     * from referencing or deleting unrelated external/host files.
     */
    fun isManagedPhotoFile(managedDir: File, path: String): Boolean {
        if (path.isBlank() || path.startsWith("content://") || path.startsWith("file://")) return false
        return runCatching {
            val dirCanon = managedDir.canonicalPath
            val file = File(path)
            val fileCanon = file.canonicalPath
            fileCanon.startsWith(dirCanon + File.separator) && file.exists() && file.isFile && file.length() > 0L
        }.getOrDefault(false)
    }

    // The candidates must come from rows read before this operation, never from a backup.
    internal suspend fun retireUnreferencedPhotos(
        db: CoreMetricDatabase,
        context: Context?,
        candidates: Collection<String>
    ): Boolean {
        val dir = managedProgressPhotosDir(context)
        val owned = candidates.distinct().filter { isManagedPhotoFile(dir, it) }
        if (owned.isEmpty()) return false
        return db.withTransaction {
            val used = db.nutritionDao().getAllProgressPhotosOnce().mapNotNull { photo ->
                val path = photo.filePath
                when {
                    path.isBlank() || path.startsWith("content://") -> null
                    path.startsWith("file://") -> path.toUri().path?.let { File(it).canonicalPath }
                    else -> File(path).canonicalPath
                }
            }.toSet()
            var deleted = false
            for (path in owned) {
                val file = File(path)
                if (file.canonicalPath !in used && isManagedPhotoFile(dir, path) && file.delete()) deleted = true
            }
            deleted
        }
    }

    fun isManagedProgressPhotoPath(context: Context?, path: String): Boolean {
        val dir = managedProgressPhotosDir(context)
        return isManagedPhotoFile(dir, path)
    }

    /**
     * Validates that decoded image bytes represent a real supported raster image (JPEG, PNG,
     * WebP, or GIF) and can be parsed by [BitmapFactory] without corruption (#38, #165).
     */
    fun isValidImagePayload(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val isJpeg = (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        val isPng = (bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1].toInt() == 0x50 &&
            bytes[2].toInt() == 0x4E &&
            bytes[3].toInt() == 0x47
        val isWebp = bytes[0].toInt() == 'R'.code &&
            bytes[1].toInt() == 'I'.code &&
            bytes[2].toInt() == 'F'.code &&
            bytes[3].toInt() == 'F'.code &&
            bytes[8].toInt() == 'W'.code &&
            bytes[9].toInt() == 'E'.code &&
            bytes[10].toInt() == 'B'.code &&
            bytes[11].toInt() == 'P'.code
        val isGif = bytes[0].toInt() == 'G'.code &&
            bytes[1].toInt() == 'I'.code &&
            bytes[2].toInt() == 'F'.code &&
            bytes[3].toInt() == '8'.code
        if (!isJpeg && !isPng && !isWebp && !isGif) return false

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    /**
     * Reads UTF-8 text from a SAF document URI strictly off the main thread (#75),
     * checking coroutine cancellation and closing streams reliably.
     */
    suspend fun readDocumentTextOffMain(
        contentResolver: ContentResolver,
        uri: Uri,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ): String = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        contentResolver.openInputStream(uri)?.use { input ->
            // Allow the existing 64 MiB encrypted payload plus Base64 and JSON overhead.
            val maxBytes = 96 * 1024 * 1024
            val bytes = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(32 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(chunk)
                currentCoroutineContext().ensureActive()
                if (count < 0) break
                require(count > 0) { "Cannot read selected file." }
                require(count <= maxBytes - bytes.size()) { "Selected file exceeds the 96 MiB import limit." }
                bytes.write(chunk, 0, count)
            }
            bytes.toString(Charsets.UTF_8.name())
        } ?: throw IllegalStateException("Cannot read selected file.")
    }

    /**
     * Writes UTF-8 text to a SAF document URI strictly off the main thread (#75),
     * propagating cancellation and write failures without reporting success.
     */
    suspend fun writeDocumentTextOffMain(
        contentResolver: ContentResolver,
        uri: Uri,
        content: String,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        contentResolver.openOutputStream(uri)?.use { out ->
            currentCoroutineContext().ensureActive()
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
            currentCoroutineContext().ensureActive()
        } ?: throw IllegalStateException("Cannot open destination file.")
    }

    suspend fun inspectBackupJsonOffMain(
        rawJson: String,
        cpuDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): FullBackupInspection = withContext(cpuDispatcher) {
        currentCoroutineContext().ensureActive()
        inspectBackupJson(rawJson)
    }

    suspend fun readAndInspectBackupFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        cpuDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): Pair<String, FullBackupInspection> {
        val rawJson = readDocumentTextOffMain(contentResolver, uri, ioDispatcher)
        val inspection = inspectBackupJsonOffMain(rawJson, cpuDispatcher)
        return rawJson to inspection
    }

    suspend fun exportAndWriteBackupToUri(
        exportJsonProvider: suspend () -> String,
        contentResolver: ContentResolver,
        uri: Uri,
        password: String?,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        cpuDispatcher: CoroutineDispatcher = Dispatchers.Default
    ) {
        require(password == null || password.isNotBlank()) { "A password is required for encrypted backups." }
        currentCoroutineContext().ensureActive()
        val plainJson = exportJsonProvider()
        currentCoroutineContext().ensureActive()
        val payload = if (password != null) {
            withContext(cpuDispatcher) {
                currentCoroutineContext().ensureActive()
                encryptBackupJson(plainJson, password)
            }
        } else {
            plainJson
        }
        writeDocumentTextOffMain(contentResolver, uri, payload, ioDispatcher)
    }

    fun inspectBackupJson(rawJson: String): FullBackupInspection {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return FullBackupInspection(
                kind = BackupFileKind.INVALID,
                errorMessage = "This file is truncated or not valid JSON."
            )

        if (root.optString("app") != "CoreMetric") {
            return FullBackupInspection(
                kind = BackupFileKind.INVALID,
                errorMessage = "This file is not a Rynpace backup."
            )
        }

        val type = root.optString("type", "")
        if (type == ENCRYPTED_BACKUP_TYPE) {
            return when (val check = BackupEncryptionPolicy.validateEnvelope(root)) {
                is BackupEncryptionPolicy.EnvelopeValidationResult.Valid -> FullBackupInspection(
                    kind = BackupFileKind.ENCRYPTED_BACKUP,
                    version = check.envelope.envelopeVersion
                )
                is BackupEncryptionPolicy.EnvelopeValidationResult.UnsupportedFormat -> FullBackupInspection(
                    kind = BackupFileKind.UNSUPPORTED_VERSION,
                    version = check.version,
                    errorMessage = check.reason
                )
                is BackupEncryptionPolicy.EnvelopeValidationResult.Malformed -> FullBackupInspection(
                    kind = BackupFileKind.INVALID,
                    version = root.optInt("version", 0),
                    errorMessage = check.reason
                )
            }
        }

        if (type == FAMILY_PACK_TYPE) {
            val version = root.optInt("version", 1)
            if (version > BACKUP_FORMAT_VERSION) {
                return FullBackupInspection(
                    kind = BackupFileKind.UNSUPPORTED_VERSION,
                    version = version,
                    errorMessage = "This Family Pack uses a newer format (v$version) that is not supported yet."
                )
            }
            val groupObj = root.optJSONObject("familyGroup")
                ?: return FullBackupInspection(
                    kind = BackupFileKind.INVALID,
                    errorMessage = "This Family Pack is missing its familyGroup data."
                )
            val malformed = listOf("members", "mealPlans", "workoutGoals", "shopping").any { key ->
                groupObj.has(key) && groupObj.optJSONArray(key)?.let { rows ->
                    (0 until rows.length()).all { rows.optJSONObject(it) != null }
                } != true
            }
            if (malformed || version < 1 || groupObj.optString("name", "").isBlank()) {
                return FullBackupInspection(
                    kind = BackupFileKind.INVALID,
                    errorMessage = "This Family Pack has an invalid family group."
                )
            }
            return FullBackupInspection(
                kind = BackupFileKind.FAMILY_PACK,
                version = version,
                totalRecords = 1,
                familyGroupsCount = 1,
                errorMessage = "This file is a Family Pack, not a full backup."
            )
        }

        // Full backup must either explicitly declare CoreMetricFullBackup or be a legacy v1 backup without familyGroup
        if (type.isNotBlank() && type != FULL_BACKUP_TYPE) {
            return FullBackupInspection(
                kind = BackupFileKind.INVALID,
                errorMessage = "Unsupported Rynpace file type: \"$type\"."
            )
        }
        if (root.has("familyGroup") && !root.has("familyGroups")) {
            return FullBackupInspection(
                kind = BackupFileKind.FAMILY_PACK,
                version = root.optInt("version", 1),
                errorMessage = "This file is a Family Pack, not a full backup."
            )
        }

        val version = if (root.has("version")) root.optInt("version", -1) else -1
        if (version > BACKUP_FORMAT_VERSION) {
            return FullBackupInspection(
                kind = BackupFileKind.UNSUPPORTED_VERSION,
                version = version,
                errorMessage = "This backup was created by a newer Rynpace format (v$version). Update the app before restoring."
            )
        }
        if (version < 1) {
            return FullBackupInspection(
                kind = BackupFileKind.INVALID,
                errorMessage = "This backup is missing a valid format version."
            )
        }

        // Validate required array sections exist and contain valid JSON objects
        for (key in REQUIRED_FULL_BACKUP_ARRAYS) {
            if (!root.has(key) || root.isNull(key)) {
                return FullBackupInspection(
                    kind = BackupFileKind.INVALID,
                    version = version,
                    errorMessage = "Backup is missing required \"$key\" section."
                )
            }
            val arr = root.optJSONArray(key)
                ?: return FullBackupInspection(
                    kind = BackupFileKind.INVALID,
                    version = version,
                    errorMessage = "Backup section \"$key\" is malformed."
                )
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i)
                    ?: return FullBackupInspection(
                        kind = BackupFileKind.INVALID,
                        version = version,
                        errorMessage = "Backup entry #$i in \"$key\" is corrupted."
                    )
                if (key == "workouts" && item.has("sets") && !item.isNull("sets")) {
                    val setsArr = item.optJSONArray("sets")
                        ?: return FullBackupInspection(
                            kind = BackupFileKind.INVALID,
                            version = version,
                            errorMessage = "Workout #$i has malformed sets data."
                        )
                    for (j in 0 until setsArr.length()) {
                        if (setsArr.optJSONObject(j) == null) {
                            return FullBackupInspection(
                                kind = BackupFileKind.INVALID,
                                version = version,
                                errorMessage = "Workout #$i set #$j is corrupted."
                            )
                        }
                    }
                }
                if (key == "familyGroups") {
                    for (childKey in listOf("members", "mealPlans", "workoutGoals", "shopping")) {
                        if (item.has(childKey) && !item.isNull(childKey)) {
                            val childArr = item.optJSONArray(childKey)
                                ?: return FullBackupInspection(
                                    kind = BackupFileKind.INVALID,
                                    version = version,
                                    errorMessage = "Family group #$i has malformed \"$childKey\"."
                                )
                            for (j in 0 until childArr.length()) {
                                if (childArr.optJSONObject(j) == null) {
                                    return FullBackupInspection(
                                        kind = BackupFileKind.INVALID,
                                        version = version,
                                        errorMessage = "Family group #$i entry #$j in \"$childKey\" is corrupted."
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Validate optional array sections when present
        var totalRecords = 0
        for (key in REQUIRED_FULL_BACKUP_ARRAYS) {
            totalRecords += root.optJSONArray(key)?.length() ?: 0
        }
        for (key in OPTIONAL_FULL_BACKUP_ARRAYS) {
            if (root.has(key) && !root.isNull(key)) {
                val arr = root.optJSONArray(key)
                    ?: return FullBackupInspection(
                        kind = BackupFileKind.INVALID,
                        version = version,
                        errorMessage = "Backup section \"$key\" is malformed."
                    )
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)
                        ?: return FullBackupInspection(
                            kind = BackupFileKind.INVALID,
                            version = version,
                            errorMessage = "Backup entry #$i in \"$key\" is corrupted."
                        )
                    if (key == "habits" && item.has("completions") && !item.isNull("completions")) {
                        val compArr = item.optJSONArray("completions")
                            ?: return FullBackupInspection(
                                kind = BackupFileKind.INVALID,
                                version = version,
                                errorMessage = "Habit #$i has malformed completions."
                            )
                        for (j in 0 until compArr.length()) {
                            if (compArr.optJSONObject(j) == null) {
                                return FullBackupInspection(
                                    kind = BackupFileKind.INVALID,
                                    version = version,
                                    errorMessage = "Habit #$i completion #$j is corrupted."
                                )
                            }
                        }
                    }
                }
                totalRecords += arr.length()
            }
        }

        if (root.has("nutritionProfile") && !root.isNull("nutritionProfile")) {
            if (root.optJSONObject("nutritionProfile") == null) {
                return FullBackupInspection(
                    kind = BackupFileKind.INVALID,
                    version = version,
                    errorMessage = "Backup section \"nutritionProfile\" is malformed."
                )
            }
            totalRecords += 1
        }
        if (root.has("userPreferences") && !root.isNull("userPreferences")) {
            if (root.optJSONObject("userPreferences") == null) {
                return FullBackupInspection(
                    kind = BackupFileKind.INVALID,
                    version = version,
                    errorMessage = "Backup section \"userPreferences\" is malformed."
                )
            }
        }

        val workoutsCount = root.optJSONArray("workouts")?.length() ?: 0
        val foodLogsCount = root.optJSONArray("foodLogs")?.length() ?: 0
        val biometricsCount = root.optJSONArray("biometrics")?.length() ?: 0
        val familyGroupsCount = root.optJSONArray("familyGroups")?.length() ?: 0
        val habitsCount = root.optJSONArray("habits")?.length() ?: 0
        val cardioSessionsCount = root.optJSONArray("cardioSessions")?.length() ?: 0
        val routinesCount = root.optJSONArray("routines")?.length() ?: 0
        val customExercisesCount = root.optJSONArray("customExercises")?.length() ?: 0
        val photosArr = root.optJSONArray("progressPhotos")
        val progressPhotosCount = photosArr?.length() ?: 0
        var missingMediaPhotosCount = 0
        if (photosArr != null) {
            for (i in 0 until photosArr.length()) {
                val photoObj = photosArr.optJSONObject(i) ?: continue
                val embeddedB64 = photoObj.optString("imageBase64", "")
                val hasValidImage = embeddedB64.isNotBlank() && runCatching {
                    val decoded = Base64.decode(embeddedB64, Base64.DEFAULT)
                    isValidImagePayload(decoded)
                }.getOrDefault(false)
                if (!hasValidImage) {
                    missingMediaPhotosCount++
                }
            }
        }
        val wellnessRecoveryCount =
            (root.optJSONArray("readinessLogs")?.length() ?: 0) +
                (root.optJSONArray("injuryLogs")?.length() ?: 0) +
                (root.optJSONArray("cycleLogs")?.length() ?: 0) +
                (root.optJSONArray("mobilityRomLogs")?.length() ?: 0) +
                (root.optJSONArray("dailySteps")?.length() ?: 0)

        val exportedAtMs = if (root.has("exportedAtEpochMs") && !root.isNull("exportedAtEpochMs")) {
            root.optLong("exportedAtEpochMs", 0L).takeIf { it > 0L }
        } else {
            null
        }
        val hasPrefs = root.has("userPreferences") && !root.isNull("userPreferences")
        val sectionMap = linkedMapOf(
            "workouts" to workoutsCount,
            "foodLogs" to foodLogsCount,
            "biometrics" to biometricsCount,
            "habits" to habitsCount,
            "cardio" to cardioSessionsCount,
            "routines" to routinesCount,
            "familyGroups" to familyGroupsCount,
            "progressPhotos" to progressPhotosCount,
            "wellness" to wellnessRecoveryCount
        )

        return FullBackupInspection(
            kind = BackupFileKind.FULL_BACKUP,
            version = version,
            totalRecords = totalRecords,
            workoutsCount = workoutsCount,
            foodLogsCount = foodLogsCount,
            familyGroupsCount = familyGroupsCount,
            exportedAtEpochMs = exportedAtMs,
            biometricsCount = biometricsCount,
            habitsCount = habitsCount,
            cardioSessionsCount = cardioSessionsCount,
            routinesCount = routinesCount,
            customExercisesCount = customExercisesCount,
            progressPhotosCount = progressPhotosCount,
            missingMediaPhotosCount = missingMediaPhotosCount,
            wellnessRecoveryCount = wellnessRecoveryCount,
            sectionCounts = sectionMap,
            hasPreferencesSection = hasPrefs
        )
    }

    /**
     * Strictly read-only snapshot of local database section totals for Audit 13 restore diff preview.
     * Performs ZERO mutations.
     */
    suspend fun inspectLocalDataSnapshot(
        db: CoreMetricDatabase,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ): LocalDataSnapshot = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val workoutDao = db.workoutDao()
        val nutritionDao = db.nutritionDao()
        val wellnessDao = db.wellnessDao()
        val familyDao = db.familyDao()

        val workouts = workoutDao.getAllSessionsWithSetsOnce().size
        val foodLogs = nutritionDao.getAllFoodLogsOnce().size
        val biometrics = nutritionDao.getAllBiometricsOnce().size
        val habits = wellnessDao.getAllHabitsOnce().size
        val cardio = workoutDao.getAllCardioSessionsOnce().size
        val routines = workoutDao.getAllRoutinesOnce().size
        val familyGroups = familyDao.getAllGroupsOnce().size
        val progressPhotos = nutritionDao.getAllProgressPhotosOnce().size
        val wellness = wellnessDao.getAllReadinessOnce().size +
            wellnessDao.getAllInjuriesOnce().size +
            wellnessDao.getAllCycleLogsOnce().size +
            wellnessDao.getAllMobilityRomLogsOnce().size +
            wellnessDao.getAllStepsOnce().size

        val counts = linkedMapOf(
            "workouts" to workouts,
            "foodLogs" to foodLogs,
            "biometrics" to biometrics,
            "habits" to habits,
            "cardio" to cardio,
            "routines" to routines,
            "familyGroups" to familyGroups,
            "progressPhotos" to progressPhotos,
            "wellness" to wellness
        )
        LocalDataSnapshot(
            sectionCounts = counts,
            totalRecords = counts.values.sum()
        )
    }

    fun buildRestoreDiff(
        local: LocalDataSnapshot,
        inspection: FullBackupInspection
    ): BackupRestoreDiff {
        val labels = listOf(
            "workouts" to "Workouts",
            "foodLogs" to "Food Logs",
            "biometrics" to "Biometrics",
            "habits" to "Habits",
            "cardio" to "Cardio & HIIT",
            "routines" to "Routines",
            "familyGroups" to "Family Groups",
            "progressPhotos" to "Progress Photos",
            "wellness" to "Wellness & Steps"
        )
        val rows = labels.map { (key, label) ->
            BackupSectionDiffRow(
                key = key,
                label = label,
                currentLocalCount = local.sectionCounts[key] ?: 0,
                incomingBackupCount = inspection.sectionCounts[key] ?: 0
            )
        }
        val atRisk = rows.filter { it.willErasePopulatedSection }.map { it.label }
        return BackupRestoreDiff(
            sectionRows = rows,
            sectionsAtRiskOfWipe = atRisk,
            totalLocalRecords = local.totalRecords,
            totalIncomingRecords = inspection.totalRecords
        )
    }

    fun isEncryptedBackupJson(rawJson: String): Boolean {
        return runCatching {
            JSONObject(rawJson).optString("type") == ENCRYPTED_BACKUP_TYPE
        }.getOrDefault(false)
    }

    suspend fun encryptBackupJson(plainJson: String, password: String): String = withContext(Dispatchers.Default) {
        val spec = BackupEncryptionPolicy.CURRENT_WRITE_SPEC
        require(password.length >= BackupEncryptionPolicy.MIN_PASSWORD_LENGTH) {
            "Backup password must be at least ${BackupEncryptionPolicy.MIN_PASSWORD_LENGTH} characters."
        }
        val rng = SecureRandom()
        val salt = ByteArray(spec.defaultSaltBytes).also { rng.nextBytes(it) }
        val iv = ByteArray(spec.requiredIvBytes).also { rng.nextBytes(it) }
        val aad = if (spec.bindsHeaderAad) {
            BackupEncryptionPolicy.buildHeaderAad(
                envelopeVersion = spec.envelopeVersion,
                policyId = spec.policyId,
                kdfAlgorithm = spec.kdfAlgorithm,
                cipherAlgorithm = spec.cipherAlgorithm,
                iterations = spec.defaultIterations
            )
        } else null

        val keyBytes = deriveAesKey(password, salt, spec.defaultIterations)
        val ciphertext = try {
            val cipher = Cipher.getInstance(BackupEncryptionPolicy.JCA_AES_GCM_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(spec.gcmTagBits, iv))
            if (aad != null) cipher.updateAAD(aad)
            cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        } finally {
            keyBytes.fill(0)
        }

        JSONObject().apply {
            put("app", "CoreMetric")
            put("type", ENCRYPTED_BACKUP_TYPE)
            put("version", spec.envelopeVersion)
            put("policyId", spec.policyId)
            put("kdf", spec.kdfAlgorithm)
            put("iterations", spec.defaultIterations)
            put("cipher", spec.cipherAlgorithm)
            put("saltB64", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("ivB64", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ciphertextB64", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }.toString(2)
    }

    suspend fun decryptBackupJson(
        encryptedJson: String,
        password: String,
        cpuDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): String = decryptBackupWithMetadata(encryptedJson, password, cpuDispatcher).first

    private suspend fun decryptBackupWithMetadata(
        encryptedJson: String,
        password: String,
        cpuDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): Pair<String, BackupEncryptionPolicy.ValidatedEncryptedEnvelope> = withContext(cpuDispatcher) {
        currentCoroutineContext().ensureActive()
        require(password.isNotEmpty()) { "Enter your backup password." }
        val rawEnvelope = runCatching { JSONObject(encryptedJson) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid encrypted backup file.")

        val validated = when (val check = BackupEncryptionPolicy.validateEnvelope(rawEnvelope)) {
            is BackupEncryptionPolicy.EnvelopeValidationResult.Valid -> check.envelope
            is BackupEncryptionPolicy.EnvelopeValidationResult.UnsupportedFormat ->
                throw IllegalArgumentException(check.reason)
            is BackupEncryptionPolicy.EnvelopeValidationResult.Malformed ->
                throw IllegalArgumentException(check.reason)
        }

        currentCoroutineContext().ensureActive()
        val keyBytes = deriveAesKey(password, validated.salt, validated.iterations)
        val plaintext = try {
            currentCoroutineContext().ensureActive()
            val cipher = Cipher.getInstance(BackupEncryptionPolicy.JCA_AES_GCM_TRANSFORM)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(validated.spec.gcmTagBits, validated.iv)
            )
            validated.aadBytes?.let { cipher.updateAAD(it) }
            String(cipher.doFinal(validated.ciphertext), Charsets.UTF_8)
        } catch (_: AEADBadTagException) {
            throw IllegalArgumentException("Incorrect backup password or corrupted file.")
        } finally {
            keyBytes.fill(0)
        }
        plaintext to validated
    }

    /**
     * Decrypts an encrypted backup AND parses/inspects the full decrypted JSON document
     * strictly off the UI thread (#75), returning both together once complete along with
     * versioned encryption format metadata and any legacy migration guidance.
     */
    suspend fun decryptAndInspectBackupJson(
        encryptedJson: String,
        password: String,
        cpuDispatcher: CoroutineDispatcher = Dispatchers.Default,
        inspector: (String) -> FullBackupInspection = ::inspectBackupJson
    ): DecryptedBackupPreview = withContext(cpuDispatcher) {
        currentCoroutineContext().ensureActive()
        val (decrypted, validatedEnvelope) = decryptBackupWithMetadata(encryptedJson, password, cpuDispatcher)
        currentCoroutineContext().ensureActive()
        val inspection = inspector(decrypted)
        currentCoroutineContext().ensureActive()
        DecryptedBackupPreview(
            decryptedJson = decrypted,
            inspection = inspection,
            envelopeVersion = validatedEnvelope.envelopeVersion,
            isLegacyEncryptionFormat = validatedEnvelope.isLegacyFormat,
            encryptionMigrationNotice = validatedEnvelope.migrationNotice
        )
    }

    private fun deriveAesKey(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val passwordChars = password.toCharArray()
        val spec = try {
            PBEKeySpec(passwordChars, salt, iterations, AES_KEY_BITS)
        } finally {
            passwordChars.fill('\u0000')
        }
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** Budget for encoded photo characters only. JSON and encrypted copies also need headroom. */
    internal class BackupPhotoBudget(heapBytes: Long) {
        val limit = (heapBytes.coerceAtLeast(0L) / 16).coerceAtMost(32L * 1024 * 1024)
        var remaining = limit
            private set

        fun reserve(chars: Int) {
            require(chars >= 0)
            check(chars <= remaining) {
                "This photo library exceeds the " + (limit / (1024 * 1024)) +
                    " MiB photo allowance for this JSON backup. No backup was written. " +
                    "Keep the original photos. Export your diary as CSV separately if needed."
            }
            remaining -= chars
        }
    }

    suspend fun exportFullBackupJson(
        db: CoreMetricDatabase,
        context: Context? = null,
        embedPhotos: Boolean = true,
        preferences: UserPreferencesRepository? = null
    ): String = withContext(Dispatchers.IO) {
        val workoutDao = db.workoutDao()
        val nutritionDao = db.nutritionDao()
        val wellnessDao = db.wellnessDao()
        val familyDao = db.familyDao()

        val root = JSONObject().apply {
            put("app", "CoreMetric")
            put("type", "CoreMetricFullBackup")
            put("version", BACKUP_FORMAT_VERSION)
            put("exportedAtEpochMs", System.currentTimeMillis())
        }

        // Workouts + sets
        val workoutsArr = JSONArray()
        workoutDao.getAllSessionsWithSetsOnce().forEach { sws ->
            val s = sws.session
            val setsArr = JSONArray()
            sws.sets.forEach { set ->
                setsArr.put(JSONObject().apply {
                    put("exerciseName", set.exerciseName)
                    put("muscleGroup", set.muscleGroup)
                    put("setOrder", set.setOrder)
                    put("weightKg", set.weightKg)
                    put("reps", set.reps)
                    put("completed", set.completed)
                    put("setType", set.setType)
                    if (set.rpe != null) put("rpe", set.rpe)
                    if (set.supersetGroup != null) put("supersetGroup", set.supersetGroup)
                })
            }
            workoutsArr.put(JSONObject().apply {
                put("title", s.title)
                put("dateKey", s.dateKey)
                put("startedAtEpochMs", s.startedAtEpochMs)
                put("durationMinutes", s.durationMinutes)
                put("origin", s.origin)
                put("durationMethod", s.durationMethod)
                put("notes", s.notes)
                put("totalVolumeKg", s.totalVolumeKg)
                put("estimatedCaloriesBurned", s.estimatedCaloriesBurned)
                put("prCount", s.prCount)
                put("sets", setsArr)
            })
        }
        root.put("workouts", workoutsArr)

        // Routines
        val routinesArr = JSONArray()
        workoutDao.getAllRoutinesOnce().forEach { r ->
            routinesArr.put(JSONObject().apply {
                put("id", r.id)
                put("name", r.name)
                put("splitTag", r.splitTag)
                put("exercisesSpec", r.exercisesSpec)
                put("createdAtEpochMs", r.createdAtEpochMs)
            })
        }
        root.put("routines", routinesArr)

        // Custom exercises
        val customExArr = JSONArray()
        workoutDao.getAllCustomExercisesOnce().forEach { ex ->
            customExArr.put(JSONObject().apply {
                put("name", ex.name)
                put("muscleGroup", ex.muscleGroup)
                put("equipment", ex.equipment)
                put("notes", ex.notes)
                put("createdAtEpochMs", ex.createdAtEpochMs)
            })
        }
        root.put("customExercises", customExArr)

        // Cardio
        val cardioArr = JSONArray()
        workoutDao.getAllCardioSessionsOnce().forEach { c ->
            cardioArr.put(JSONObject().apply {
                put("dateKey", c.dateKey)
                put("activityType", c.activityType)
                put("durationMinutes", c.durationMinutes)
                put("distanceKm", c.distanceKm)
                c.elapsedSeconds?.let { put("elapsedSeconds", it) }
                c.splitTimeline?.let { put("splitTimeline", it) }
                put("caloriesBurned", c.caloriesBurned)
                if (c.avgHeartRateBpm != null) put("avgHeartRateBpm", c.avgHeartRateBpm)
                put("notes", c.notes)
                put("startedAtEpochMs", c.startedAtEpochMs)
            })
        }
        root.put("cardioSessions", cardioArr)

        // Nutrition Profile
        nutritionDao.getProfileOnce()?.let { p ->
            root.put("nutritionProfile", JSONObject().apply {
                put("heightCm", p.heightCm)
                put("weightKg", p.weightKg)
                put("ageYears", p.ageYears)
                put("sex", p.sex)
                put("activityLevel", p.activityLevel)
                put("goalType", p.goalType)
                put("calorieTarget", p.calorieTarget)
                put("proteinTargetG", p.proteinTargetG)
                put("carbsTargetG", p.carbsTargetG)
                put("fatTargetG", p.fatTargetG)
                put("waterTargetMl", p.waterTargetMl)
            })
        }

        // Food logs
        val foodsArr = JSONArray()
        nutritionDao.getAllFoodLogsOnce().forEach { f ->
            foodsArr.put(JSONObject().apply {
                put("dateKey", f.dateKey)
                put("mealSlot", f.mealSlot)
                put("name", f.name)
                put("brand", f.brand)
                if (f.barcode != null) put("barcode", f.barcode)
                put("servingGrams", f.servingGrams)
                put("calories", f.calories)
                put("proteinG", f.proteinG)
                put("carbsG", f.carbsG)
                put("fatG", f.fatG)
                put("fiberG", f.fiberG)
                put("sugarG", f.sugarG)
                put("satFatG", f.satFatG)
                put("sodiumMg", f.sodiumMg)
                put("vitaminAMcg", f.vitaminAMcg)
                put("vitaminCMg", f.vitaminCMg)
                put("vitaminDMcg", f.vitaminDMcg)
                put("vitaminB12Mcg", f.vitaminB12Mcg)
                put("calciumMg", f.calciumMg)
                put("ironMg", f.ironMg)
                put("potassiumMg", f.potassiumMg)
                put("magnesiumMg", f.magnesiumMg)
                put("zincMg", f.zincMg)
                if (f.healthScore != null) put("healthScore", f.healthScore)
                if (f.imageUrl != null) put("imageUrl", f.imageUrl)
                put("labelSource", f.labelSource)
                put("missingFields", f.missingFields)
                put("createdAtEpochMs", f.createdAtEpochMs)
                put("servingType", f.servingType)
            })
        }
        root.put("foodLogs", foodsArr)

        // Favorite foods
        val favsArr = JSONArray()
        nutritionDao.getAllFavoriteFoodsOnce().forEach { f ->
            favsArr.put(JSONObject().apply {
                put("name", f.name)
                put("brand", f.brand)
                put("servingGrams", f.servingGrams)
                put("calories", f.calories)
                put("proteinG", f.proteinG)
                put("carbsG", f.carbsG)
                put("fatG", f.fatG)
                put("fiberG", f.fiberG)
                put("sugarG", f.sugarG)
                put("satFatG", f.satFatG)
                put("sodiumMg", f.sodiumMg)
                put("vitaminAMcg", f.vitaminAMcg)
                put("vitaminCMg", f.vitaminCMg)
                put("vitaminDMcg", f.vitaminDMcg)
                put("vitaminB12Mcg", f.vitaminB12Mcg)
                put("calciumMg", f.calciumMg)
                put("ironMg", f.ironMg)
                put("potassiumMg", f.potassiumMg)
                put("magnesiumMg", f.magnesiumMg)
                put("zincMg", f.zincMg)
                if (f.healthScore != null) put("healthScore", f.healthScore)
                if (f.imageUrl != null) put("imageUrl", f.imageUrl)
                put("barcode", f.barcode)
                put("labelSource", f.labelSource)
                put("missingFields", f.missingFields)
                put("createdAtEpochMs", f.createdAtEpochMs)
            })
        }
        root.put("favoriteFoods", favsArr)

        // Hydration
        val hydArr = JSONArray()
        nutritionDao.getAllHydrationOnce().forEach { h ->
            hydArr.put(JSONObject().apply {
                put("dateKey", h.dateKey)
                put("amountMl", h.amountMl)
                put("timeLabel", h.timeLabel)
                put("createdAtEpochMs", h.createdAtEpochMs)
            })
        }
        root.put("hydrationLogs", hydArr)

        // Scan history
        val scanArr = JSONArray()
        nutritionDao.getAllScanHistoryOnce().forEach { s ->
            scanArr.put(JSONObject().apply {
                put("barcode", s.barcode)
                put("name", s.name)
                put("brand", s.brand)
                if (s.healthScore != null) put("healthScore", s.healthScore)
                put("healthRating", s.healthRating)
                if (s.nutriScoreGrade != null) put("nutriScoreGrade", s.nutriScoreGrade)
                if (s.novaGroup != null) put("novaGroup", s.novaGroup)
                put("additivesCount", s.additivesCount)
                if (s.kcalPer100g != null) put("kcalPer100g", s.kcalPer100g)
                if (s.proteinPer100g != null) put("proteinPer100g", s.proteinPer100g)
                if (s.carbsPer100g != null) put("carbsPer100g", s.carbsPer100g)
                if (s.fatPer100g != null) put("fatPer100g", s.fatPer100g)
                if (s.imageUrl != null) put("imageUrl", s.imageUrl)
                put("nutrientsNullable", true)
                put("scannedAtEpochMs", s.scannedAtEpochMs)
            })
        }
        root.put("scanHistoryNullableNutrients", true)
        root.put("scanHistory", scanArr)

        // Saved recipes
        val recipesArr = JSONArray()
        nutritionDao.getSavedRecipesOnce().forEach { r ->
            recipesArr.put(JSONObject().apply {
                put("name", r.name)
                put("ingredientsSummary", r.ingredientsSummary)
                put("servings", r.servings)
                put("servingGrams", r.servingGrams)
                put("caloriesPerServing", r.caloriesPerServing)
                put("proteinPerServingG", r.proteinPerServingG)
                put("carbsPerServingG", r.carbsPerServingG)
                put("fatPerServingG", r.fatPerServingG)
                put("fiberPerServingG", r.fiberPerServingG)
                put("sugarPerServingG", r.sugarPerServingG)
                put("sodiumPerServingMg", r.sodiumPerServingMg)
                put("createdAtEpochMs", r.createdAtEpochMs)
            })
        }
        root.put("savedRecipes", recipesArr)
        val fuel = JSONArray()
        nutritionDao.fuelRecords().forEach { record ->
            fuel.put(JSONObject().put("key", record.recordKey).put("value", JSONObject(record.payload)))
        }
        root.put("fuelRecords", fuel)

        // Groceries
        val grocArr = JSONArray()
        nutritionDao.getAllGroceryItemsOnce().forEach { g ->
            grocArr.put(JSONObject().apply {
                put("name", g.name)
                put("quantityLabel", g.quantityLabel)
                put("aisle", g.aisle)
                put("checked", g.checked)
                put("sourceLabel", g.sourceLabel)
                put("createdAtEpochMs", g.createdAtEpochMs)
            })
        }
        root.put("groceryItems", grocArr)

        // Fasting
        val fastArr = JSONArray()
        nutritionDao.getAllFastingsOnce().forEach { f ->
            fastArr.put(JSONObject().apply {
                put("protocolLabel", f.protocolLabel)
                put("targetHours", f.targetHours)
                put("startedAtEpochMs", f.startedAtEpochMs)
                if (f.endedAtEpochMs != null) put("endedAtEpochMs", f.endedAtEpochMs)
            })
        }
        root.put("fastingSessions", fastArr)

        // Biometrics
        val bioArr = JSONArray()
        nutritionDao.getAllBiometricsOnce().forEach { b ->
            bioArr.put(JSONObject().apply {
                put("dateKey", b.dateKey)
                if (b.weightKg != null) put("weightKg", b.weightKg)
                if (b.bodyFatPct != null) put("bodyFatPct", b.bodyFatPct)
                if (b.waistCm != null) put("waistCm", b.waistCm)
                if (b.chestCm != null) put("chestCm", b.chestCm)
                if (b.armsCm != null) put("armsCm", b.armsCm)
                if (b.thighsCm != null) put("thighsCm", b.thighsCm)
                if (b.shouldersCm != null) put("shouldersCm", b.shouldersCm)
                if (b.restingHrBpm != null) put("restingHrBpm", b.restingHrBpm)
                if (b.sleepHours != null) put("sleepHours", b.sleepHours)
                put("notes", b.notes)
                put("recordedAtEpochMs", b.recordedAtEpochMs)
                put("sourceType", b.knownSource())
                if (!b.externalRecordId.isNullOrBlank()) put("externalRecordId", b.externalRecordId)
            })
        }
        root.put("biometrics", bioArr)

        // Progress photos (with compressed JPEG payloads embedded when source file is readable)
        val photosArr = JSONArray()
        // The JSON and encrypted envelopes briefly coexist. Reserve room for encoding,
        // encryption, and the rest of the diary before adding each photo.
        val mediaBudget = BackupPhotoBudget(Runtime.getRuntime().maxMemory())
        nutritionDao.getAllProgressPhotosOnce().forEach { photo ->
            currentCoroutineContext().ensureActive()
            photosArr.put(JSONObject().apply {
                put("dateKey", photo.dateKey)
                put("filePath", photo.filePath)
                put("pose", photo.pose)
                if (photo.weightKg != null) put("weightKg", photo.weightKg)
                put("note", photo.note)
                put("createdAtEpochMs", photo.createdAtEpochMs)
                if (embedPhotos) {
                    encodeCompressedPhotoBase64(photo.filePath, context)?.let { b64 ->
                        mediaBudget.reserve(b64.length)
                        put("imageBase64", b64)
                    }
                }
            })
        }
        root.put("progressPhotos", photosArr)

        // Daily steps
        val stepsArr = JSONArray()
        wellnessDao.getAllStepsOnce().forEach { st ->
            stepsArr.put(JSONObject().apply {
                put("dateKey", st.dateKey)
                put("steps", st.steps)
                put("goalSteps", st.goalSteps)
                put("updatedAtEpochMs", st.updatedAtEpochMs)
            })
        }
        root.put("dailySteps", stepsArr)

        // Habits & completions
        val habitsArr = JSONArray()
        val allCompletions = wellnessDao.getAllHabitCompletionsOnce().groupBy { it.habitId }
        wellnessDao.getAllHabitsOnce().forEach { h ->
            val compArr = JSONArray()
            allCompletions[h.id].orEmpty().forEach { c ->
                compArr.put(JSONObject().apply {
                    put("dateKey", c.dateKey)
                    put("completedAtEpochMs", c.completedAtEpochMs)
                })
            }
            habitsArr.put(JSONObject().apply {
                put("name", h.name)
                put("category", h.category)
                put("targetLabel", h.targetLabel)
                put("sortOrder", h.sortOrder)
                put("completions", compArr)
            })
        }
        root.put("habits", habitsArr)

        // Readiness
        val readinessArr = JSONArray()
        wellnessDao.getAllReadinessOnce().forEach { r ->
            readinessArr.put(JSONObject().apply {
                put("dateKey", r.dateKey)
                put("sleepQuality", r.sleepQuality)
                put("energyLevel", r.energyLevel)
                put("sorenessLevel", r.sorenessLevel)
                put("stressLevel", r.stressLevel)
                put("readinessScore", r.readinessScore)
                put("notes", r.notes)
                put("updatedAtEpochMs", r.updatedAtEpochMs)
            })
        }
        root.put("readinessLogs", readinessArr)

        // Injury / Pain logs
        val injuriesArr = JSONArray()
        wellnessDao.getAllInjuriesOnce().forEach { inj ->
            injuriesArr.put(JSONObject().apply {
                put("dateKey", inj.dateKey)
                put("bodyRegion", inj.bodyRegion)
                put("side", inj.side)
                put("painScale", inj.painScale)
                put("painType", inj.painType)
                put("active", inj.active)
                put("notes", inj.notes)
                put("createdAtEpochMs", inj.createdAtEpochMs)
            })
        }
        root.put("injuryLogs", injuriesArr)

        // Cycle tracking logs
        val cycleArr = JSONArray()
        wellnessDao.getAllCycleLogsOnce().forEach { cyc ->
            cycleArr.put(JSONObject().apply {
                put("dateKey", cyc.dateKey)
                put("isPeriodStart", cyc.isPeriodStart)
                put("phaseOverride", cyc.phaseOverride)
                put("symptomsCsv", cyc.symptomsCsv)
                if (cyc.energyMood in 1..5) put("energyMood", cyc.energyMood)
                put("energyMoodRecorded", cyc.energyMoodRecorded && cyc.energyMood in 1..5)
                put("notes", cyc.notes)
                put("createdAtEpochMs", cyc.createdAtEpochMs)
            })
        }
        root.put("cycleLogs", cycleArr)

        // Mobility ROM logs
        val romArr = JSONArray()
        wellnessDao.getAllMobilityRomLogsOnce().forEach { rom ->
            romArr.put(JSONObject().apply {
                put("dateKey", rom.dateKey)
                put("jointMetric", rom.jointMetric)
                put("scoreValue", rom.scoreValue)
                put("unit", rom.unit)
                put("side", rom.side)
                put("notes", rom.notes)
                put("createdAtEpochMs", rom.createdAtEpochMs)
            })
        }
        root.put("mobilityRomLogs", romArr)

        // Family groups
        val famArr = JSONArray()
        familyDao.getAllGroupsOnce().forEach { group ->
            famArr.put(serializeFamilyGroup(db, group))
        }
        root.put("familyGroups", famArr)

        // User Preferences (Custom Reminders, Units, Split Schedule, Goal Weight, Privacy Lock, etc.)
        if (context != null) {
            runCatching {
                root.put("userPreferences", (preferences ?: UserPreferencesRepository(context.applicationContext)).exportBackupJson())
            }
        }

        root.toString(2)
    }

    suspend fun restoreFullBackupJson(
        db: CoreMetricDatabase,
        jsonString: String,
        context: Context? = null,
        allowEmptyBackup: Boolean = false,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        preferencesWriter: (suspend (JSONObject) -> Unit)? = null,
        preferences: UserPreferencesRepository? = null,
        onAfterTransactionBeforeCommitForTest: (suspend () -> Unit)? = null,
        onBeforeRestoreCommitForTest: (suspend () -> Unit)? = null
    ): RestoreSummary =
        withContext(ioDispatcher) {
            currentCoroutineContext().ensureActive()
            val inspection = inspectBackupJson(jsonString)
            when (inspection.kind) {
                BackupFileKind.FAMILY_PACK -> throw IllegalArgumentException(
                    "This file is a Family Pack, not a full backup. Use Family Pack import to keep your personal logs intact."
                )
                BackupFileKind.ENCRYPTED_BACKUP -> throw IllegalArgumentException(
                    "This backup is password-encrypted. Decrypt it before restoring."
                )
                BackupFileKind.UNSUPPORTED_VERSION, BackupFileKind.INVALID -> throw IllegalArgumentException(
                    inspection.errorMessage ?: "This file is not a valid Rynpace full backup."
                )
                BackupFileKind.FULL_BACKUP -> {
                    if (inspection.isEmptyValidBackup && !allowEmptyBackup) {
                        throw EmptyBackupConfirmationRequiredException()
                    }
                }
            }

            val root = JSONObject(jsonString)
            val prefsJsonToApply: JSONObject? = if (root.has("userPreferences") && !root.isNull("userPreferences")) {
                root.optJSONObject("userPreferences")
                    ?: throw IllegalArgumentException("Backup section \"userPreferences\" is malformed.")
            } else {
                null
            }

            var workoutsRestored = 0
            var foodLogsRestored = 0
            var familyGroupsRestored = 0
            var customExercisesRestored = 0
            var progressPhotosRestored = 0
            var progressPhotosUnavailable = 0
            val unavailablePhotoReasons = mutableListOf<String>()
            var clinicalLogsRestored = 0
            var preferencesRestored = false
            var preferencesStage = PreferenceRestoreStage.ABSENT_IN_BACKUP

            val workoutDao = db.workoutDao()
            val nutritionDao = db.nutritionDao()
            val wellnessDao = db.wellnessDao()
            val familyDao = db.familyDao()

            // Stage embedded photo files in isolated app-managed storage and capture pre-restore snapshots (#38, #165)
            val photosBaseDir = managedProgressPhotosDir(context)
            val stageToken = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
            val stagingDir = File(photosBaseDir, ".staging_$stageToken")
            val stagedPhotos = mutableMapOf<Int, Pair<File, File>>() // index -> (stagedFile, finalDestFile)
            val unavailablePhotoByIndex = mutableMapOf<Int, String>()

            var previousPrefsJson: JSONObject? = null
            var oldPaths: List<String> = emptyList()
            var failedDuringPreferences = false
            val caller = currentCoroutineContext()
            val committedPhotoFiles = mutableListOf<File>()
            try {
                // Stage and validate all embedded photo payloads before modifying DB or preferences.
                // Historical filePath text from the backup is treated as non-authoritative (#165):
                // only validated image bytes are written to new app-generated identities.
                root.optJSONArray("progressPhotos")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        currentCoroutineContext().ensureActive()
                        val o = arr.getJSONObject(i)
                        val rawDateKey = o.optString("dateKey", "")
                        val pose = o.optString("pose", "Front").ifBlank { "Front" }
                        val label = "${rawDateKey.ifBlank { "Photo #${i + 1}" }} ($pose)"
                        val embeddedB64 = o.optString("imageBase64", "")
                        if (embeddedB64.isBlank()) {
                            unavailablePhotoByIndex[i] = "$label: image payload missing from backup"
                            continue
                        }
                        val decodedBytes = runCatching { Base64.decode(embeddedB64, Base64.DEFAULT) }.getOrNull()
                        if (decodedBytes == null || !isValidImagePayload(decodedBytes)) {
                            unavailablePhotoByIndex[i] = "$label: embedded image data is unreadable or corrupted"
                            continue
                        }
                        if (!stagingDir.exists()) stagingDir.mkdirs()
                        val safeDateKey = rawDateKey.replace(Regex("[^0-9A-Za-z_-]"), "").ifBlank { "photo" }
                        val fileName = "restored_${safeDateKey}_${UUID.randomUUID()}.jpg"
                        val stagedFile = File(stagingDir, fileName)
                        val finalDestFile = File(photosBaseDir, fileName)
                        if (!stagedFile.canonicalPath.startsWith(stagingDir.canonicalPath + File.separator) ||
                            !finalDestFile.canonicalPath.startsWith(photosBaseDir.canonicalPath + File.separator)
                        ) {
                            throw SecurityException("Invalid progress photo path.")
                        }
                        stagedFile.writeBytes(decodedBytes)
                        stagedPhotos[i] = stagedFile to finalDestFile
                    }
                }

                suspend fun writeRows() {
                oldPaths = nutritionDao.getAllProgressPhotosOnce().map { it.filePath }
                // Clear existing data cleanly (cascades handle child tables)
                workoutDao.deleteAllSessions()
                workoutDao.deleteAllRoutines()
                workoutDao.deleteAllCustomExercises()
                workoutDao.deleteAllCardioSessions()

                nutritionDao.deleteAllFoodLogs()
                nutritionDao.deleteAllFavoriteFoods()
                nutritionDao.deleteAllHydration()
                nutritionDao.deleteAllScanHistory()
                nutritionDao.deleteAllRecipes()
                nutritionDao.clearFuelRecords()
                nutritionDao.deleteAllGroceryItems()
                nutritionDao.deleteAllFastings()
                nutritionDao.deleteAllBiometrics()
                nutritionDao.deleteAllProgressPhotos()
                nutritionDao.deleteProfile()

                wellnessDao.deleteAllSteps()
                wellnessDao.deleteAllHabits()
                wellnessDao.deleteAllReadiness()
                wellnessDao.deleteAllInjuries()
                wellnessDao.deleteAllCycleLogs()
                wellnessDao.deleteAllMobilityRomLogs()

                familyDao.deleteAllGroups()

                // Workouts + sets
                root.optJSONArray("workouts")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val session = WorkoutSessionEntity(
                            title = obj.optString("title", "Strength Session"),
                            dateKey = obj.optString("dateKey"),
                            startedAtEpochMs = obj.optLong("startedAtEpochMs", System.currentTimeMillis()),
                            durationMinutes = obj.optInt("durationMinutes", 30),
                            origin = obj.optString("origin").takeIf { it in setOf("LOCAL", "CSV") } ?: "UNKNOWN",
                            durationMethod = obj.optString("durationMethod").takeIf { it in setOf(
                                "RECORDED_DURATION", "ESTIMATED_FROM_SETS", "START_END_TIMESTAMPS", "USER_CORRECTED"
                            ) } ?: "UNKNOWN",
                            notes = obj.optString("notes", ""),
                            totalVolumeKg = obj.optDouble("totalVolumeKg", 0.0),
                            estimatedCaloriesBurned = obj.optInt("estimatedCaloriesBurned", 0),
                            prCount = obj.optInt("prCount", 0)
                        )
                        val setsList = mutableListOf<WorkoutSetEntity>()
                        obj.optJSONArray("sets")?.let { setsArr ->
                            for (j in 0 until setsArr.length()) {
                                val sObj = setsArr.getJSONObject(j)
                                setsList.add(
                                    WorkoutSetEntity(
                                        sessionId = 0L,
                                        exerciseName = sObj.optString("exerciseName"),
                                        muscleGroup = sObj.optString("muscleGroup", "Full Body"),
                                        setOrder = sObj.optInt("setOrder", j + 1),
                                        weightKg = sObj.optDouble("weightKg", 0.0),
                                        reps = sObj.optInt("reps", 0),
                                        completed = sObj.optBoolean("completed", true),
                                        setType = sObj.optString("setType", "NORMAL"),
                                        rpe = if (sObj.has("rpe") && !sObj.isNull("rpe")) sObj.optDouble("rpe") else null,
                                        supersetGroup = sObj.optString("supersetGroup").takeIf { it.isNotBlank() }
                                    )
                                )
                            }
                        }
                        workoutDao.insertWorkoutWithSets(session, setsList)
                        workoutsRestored++
                    }
                }

                // Routines
                root.optJSONArray("routines")?.let { arr ->
                    val routineIds = mutableSetOf<Long>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val routineId = o.optLong("id", 0L)
                        require(routineId == 0L || (routineId in 1 until Long.MAX_VALUE && routineIds.add(routineId))) {
                            "Invalid or repeated routine ID"
                        }
                        workoutDao.upsertRoutine(
                            WorkoutRoutineEntity(
                                id = routineId,
                                name = o.optString("name", "Routine"),
                                splitTag = o.optString("splitTag", "Custom"),
                                exercisesSpec = o.optString("exercisesSpec", ""),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Custom exercises
                root.optJSONArray("customExercises")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        workoutDao.upsertCustomExercise(
                            CustomExerciseEntity(
                                name = o.optString("name"),
                                muscleGroup = o.optString("muscleGroup", "Full Body"),
                                equipment = o.optString("equipment", "Bodyweight"),
                                notes = o.optString("notes", ""),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                        customExercisesRestored++
                    }
                }

                // Cardio
                root.optJSONArray("cardioSessions")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        workoutDao.insertCardioSession(
                            CardioSessionEntity(
                                dateKey = o.optString("dateKey"),
                                activityType = o.optString("activityType", "Running"),
                                durationMinutes = o.optInt("durationMinutes", 20),
                                distanceKm = o.optDouble("distanceKm", 0.0),
                                elapsedSeconds = o.optInt("elapsedSeconds").takeIf { it > 0 },
                                splitTimeline = o.optString("splitTimeline").takeIf { it.isNotBlank() },
                                caloriesBurned = o.optInt("caloriesBurned", 0),
                                avgHeartRateBpm = if (o.has("avgHeartRateBpm") && !o.isNull("avgHeartRateBpm")) o.optInt("avgHeartRateBpm") else null,
                                notes = o.optString("notes", ""),
                                startedAtEpochMs = o.optLong("startedAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Nutrition profile
                root.optJSONObject("nutritionProfile")?.let { p ->
                    nutritionDao.upsertProfile(
                        NutritionProfileEntity(
                            id = 1,
                            heightCm = p.optDouble("heightCm", 175.0),
                            weightKg = p.optDouble("weightKg", 74.0),
                            ageYears = p.optInt("ageYears", 29),
                            sex = p.optString("sex", "MALE"),
                            activityLevel = p.optString("activityLevel", "MODERATE"),
                            goalType = p.optString("goalType", "MAINTAIN"),
                            calorieTarget = p.optInt("calorieTarget", 2400),
                            proteinTargetG = p.optInt("proteinTargetG", 165),
                            carbsTargetG = p.optInt("carbsTargetG", 260),
                            fatTargetG = p.optInt("fatTargetG", 75),
                            waterTargetMl = p.optInt("waterTargetMl", 2800)
                        )
                    )
                }

                // Food logs
                root.optJSONArray("foodLogs")?.let { arr ->
                    val batch = mutableListOf<FoodLogEntity>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val restoredServingType = o.optString("servingType", FoodServingType.MEASURED_GRAMS)
                            .trim()
                            .takeIf { it.isNotEmpty() }
                            ?: FoodServingType.MEASURED_GRAMS
                        val isCalOnly = restoredServingType.equals(FoodServingType.CALORIE_ONLY, ignoreCase = true)
                        batch.add(
                            FoodLogEntity(
                                dateKey = o.optString("dateKey"),
                                mealSlot = o.optString("mealSlot", "SNACKS"),
                                name = o.optString("name"),
                                brand = o.optString("brand", ""),
                                barcode = o.optString("barcode").takeIf { it.isNotBlank() },
                                servingGrams = if (isCalOnly) 0.0 else o.optDouble("servingGrams", 100.0),
                                calories = o.optDouble("calories", 0.0),
                                proteinG = o.optDouble("proteinG", 0.0),
                                carbsG = o.optDouble("carbsG", 0.0),
                                fatG = o.optDouble("fatG", 0.0),
                                fiberG = o.optDouble("fiberG", 0.0),
                                sugarG = o.optDouble("sugarG", 0.0),
                                satFatG = o.optDouble("satFatG", 0.0),
                                sodiumMg = o.optDouble("sodiumMg", 0.0),
                                vitaminAMcg = o.optDouble("vitaminAMcg", 0.0),
                                vitaminCMg = o.optDouble("vitaminCMg", 0.0),
                                vitaminDMcg = o.optDouble("vitaminDMcg", 0.0),
                                vitaminB12Mcg = o.optDouble("vitaminB12Mcg", 0.0),
                                calciumMg = o.optDouble("calciumMg", 0.0),
                                ironMg = o.optDouble("ironMg", 0.0),
                                potassiumMg = o.optDouble("potassiumMg", 0.0),
                                magnesiumMg = o.optDouble("magnesiumMg", 0.0),
                                zincMg = o.optDouble("zincMg", 0.0),
                                healthScore = if (o.has("healthScore") && !o.isNull("healthScore")) o.optInt("healthScore") else null,
                                imageUrl = app.rynpace.github.data.network.IntegrationTransportPolicy.sanitizePublicFoodImageUrl(
                                    o.optString("imageUrl").takeIf { it.isNotBlank() }
                                ),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis()),
                                labelSource = o.optString("labelSource").takeIf(String::isNotBlank),
                                missingFields = if (o.isNull("missingFields")) null else o.optString("missingFields"),
                                servingType = if (isCalOnly) FoodServingType.CALORIE_ONLY else FoodServingType.MEASURED_GRAMS
                            )
                        )
                    }
                    if (batch.isNotEmpty()) {
                        nutritionDao.insertFoodLogs(batch)
                        foodLogsRestored = batch.size
                    }
                }

                // Favorite foods
                root.optJSONArray("favoriteFoods")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        nutritionDao.upsertFavoriteFood(
                            FavoriteFoodEntity(
                                labelSource = o.optString("labelSource").takeIf(String::isNotBlank),
                                missingFields = if (o.isNull("missingFields")) null else o.optString("missingFields"),
                                barcode = o.optString("barcode").takeIf(String::isNotBlank),
                                name = o.optString("name"),
                                brand = o.optString("brand", ""),
                                servingGrams = o.optDouble("servingGrams", 100.0),
                                calories = o.optDouble("calories", 0.0),
                                proteinG = o.optDouble("proteinG", 0.0),
                                carbsG = o.optDouble("carbsG", 0.0),
                                fatG = o.optDouble("fatG", 0.0),
                                fiberG = o.optDouble("fiberG", 0.0),
                                sugarG = o.optDouble("sugarG", 0.0),
                                satFatG = o.optDouble("satFatG", 0.0),
                                sodiumMg = o.optDouble("sodiumMg", 0.0),
                                vitaminAMcg = o.optDouble("vitaminAMcg", 0.0),
                                vitaminCMg = o.optDouble("vitaminCMg", 0.0),
                                vitaminDMcg = o.optDouble("vitaminDMcg", 0.0),
                                vitaminB12Mcg = o.optDouble("vitaminB12Mcg", 0.0),
                                calciumMg = o.optDouble("calciumMg", 0.0),
                                ironMg = o.optDouble("ironMg", 0.0),
                                potassiumMg = o.optDouble("potassiumMg", 0.0),
                                magnesiumMg = o.optDouble("magnesiumMg", 0.0),
                                zincMg = o.optDouble("zincMg", 0.0),
                                healthScore = if (o.has("healthScore") && !o.isNull("healthScore")) o.optInt("healthScore") else null,
                                imageUrl = app.rynpace.github.data.network.IntegrationTransportPolicy.sanitizePublicFoodImageUrl(
                                    o.optString("imageUrl").takeIf { it.isNotBlank() }
                                ),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Hydration
                root.optJSONArray("hydrationLogs")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        nutritionDao.insertHydration(
                            HydrationLogEntity(
                                dateKey = o.optString("dateKey"),
                                amountMl = o.optInt("amountMl", 250),
                                timeLabel = o.optString("timeLabel", "12:00"),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Scan history
                val backupHasNullableScanNutrients = root.optBoolean("scanHistoryNullableNutrients", false)
                root.optJSONArray("scanHistory")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val rating = o.optString("healthRating", "Incomplete Data")
                        val nutriGrade = o.optString("nutriScoreGrade").takeIf { it.isNotBlank() }
                        val rawHealthScore = if (o.has("healthScore") && !o.isNull("healthScore")) o.optInt("healthScore") else null
                        val rawKcal = if (o.has("kcalPer100g") && !o.isNull("kcalPer100g")) o.optDouble("kcalPer100g").takeIf { it.isFinite() } else null
                        val rawProtein = if (o.has("proteinPer100g") && !o.isNull("proteinPer100g")) o.optDouble("proteinPer100g").takeIf { it.isFinite() } else null
                        val rawCarbs = if (o.has("carbsPer100g") && !o.isNull("carbsPer100g")) o.optDouble("carbsPer100g").takeIf { it.isFinite() } else null
                        val rawFat = if (o.has("fatPer100g") && !o.isNull("fatPer100g")) o.optDouble("fatPer100g").takeIf { it.isFinite() } else null
                        val entryHasNullableFlag = backupHasNullableScanNutrients || o.optBoolean("nutrientsNullable", false)
                        // Only treat 0.0 as a legacy placeholder when restoring a pre-nullable backup whose
                        // non-nullable Int healthScore was explicitly serialized as 0 (modern backups omit null healthScore
                        // and preserve genuine measured 0.0 values such as sparkling water / diet soda, #30).
                        val isLegacyAllNonNullIncomplete = !entryHasNullableFlag &&
                            rawHealthScore == 0 &&
                            rawKcal != null && rawProtein != null && rawCarbs != null && rawFat != null && (
                                rating.contains("incomplete", ignoreCase = true) ||
                                    (nutriGrade == null && rawKcal == 0.0 && rawProtein == 0.0 && rawCarbs == 0.0 && rawFat == 0.0)
                                )
                        nutritionDao.upsertScanHistory(
                            ScannedProductHistoryEntity(
                                barcode = o.optString("barcode"),
                                name = o.optString("name"),
                                brand = o.optString("brand", ""),
                                healthScore = if (isLegacyAllNonNullIncomplete) null else rawHealthScore,
                                healthRating = rating,
                                nutriScoreGrade = nutriGrade,
                                novaGroup = if (o.has("novaGroup") && !o.isNull("novaGroup")) o.optInt("novaGroup") else null,
                                additivesCount = o.optInt("additivesCount", 0),
                                kcalPer100g = if (isLegacyAllNonNullIncomplete && rawKcal == 0.0) null else rawKcal,
                                proteinPer100g = if (isLegacyAllNonNullIncomplete && rawProtein == 0.0) null else rawProtein,
                                carbsPer100g = if (isLegacyAllNonNullIncomplete && rawCarbs == 0.0) null else rawCarbs,
                                fatPer100g = if (isLegacyAllNonNullIncomplete && rawFat == 0.0) null else rawFat,
                                imageUrl = app.rynpace.github.data.network.IntegrationTransportPolicy.sanitizePublicFoodImageUrl(
                                    o.optString("imageUrl").takeIf { it.isNotBlank() }
                                ),
                                scannedAtEpochMs = o.optLong("scannedAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Optional plans, package labels and comparison preferences from schema 15.
                root.optJSONArray("fuelRecords")?.let { records ->
                    val keys = mutableSetOf<String>()
                    for (index in 0 until records.length()) {
                        val record = records.getJSONObject(index)
                        val key = record.getString("key")
                        val value = record.getJSONObject("value")
                        require(keys.add(key) && value.getInt("v") == 1)
                        app.rynpace.github.data.FuelStore.validate(key, value)
                        nutritionDao.writeFuelRecord(app.rynpace.github.data.local.FuelRecordEntity(key, value.toString()))
                    }
                }
                root.optJSONArray("savedRecipes")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        nutritionDao.upsertRecipe(
                            SavedRecipeEntity(
                                name = o.optString("name"),
                                ingredientsSummary = o.optString("ingredientsSummary", ""),
                                servings = o.optInt("servings", 1),
                                servingGrams = o.optDouble("servingGrams", 250.0),
                                caloriesPerServing = o.optDouble("caloriesPerServing", 0.0),
                                proteinPerServingG = o.optDouble("proteinPerServingG", 0.0),
                                carbsPerServingG = o.optDouble("carbsPerServingG", 0.0),
                                fatPerServingG = o.optDouble("fatPerServingG", 0.0),
                                fiberPerServingG = o.optDouble("fiberPerServingG", 0.0),
                                sugarPerServingG = o.optDouble("sugarPerServingG", 0.0),
                                sodiumPerServingMg = o.optDouble("sodiumPerServingMg", 0.0),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Groceries
                root.optJSONArray("groceryItems")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        nutritionDao.upsertGroceryItem(
                            GroceryItemEntity(
                                name = o.optString("name"),
                                quantityLabel = o.optString("quantityLabel", ""),
                                aisle = o.optString("aisle", "Other"),
                                checked = o.optBoolean("checked", false),
                                sourceLabel = o.optString("sourceLabel", "Manual"),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Fasting
                root.optJSONArray("fastingSessions")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        nutritionDao.insertFasting(
                            FastingSessionEntity(
                                protocolLabel = o.optString("protocolLabel", "16:8"),
                                targetHours = o.optInt("targetHours", 16),
                                startedAtEpochMs = o.optLong("startedAtEpochMs", System.currentTimeMillis()),
                                endedAtEpochMs = if (o.has("endedAtEpochMs") && !o.isNull("endedAtEpochMs")) o.optLong("endedAtEpochMs") else null
                            )
                        )
                    }
                }

                // Biometrics
                root.optJSONArray("biometrics")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        nutritionDao.insertBiometric(
                            BiometricLogEntity(
                                dateKey = o.optString("dateKey"),
                                weightKg = o.optNullableDouble("weightKg"),
                                bodyFatPct = o.optNullableDouble("bodyFatPct"),
                                waistCm = o.optNullableDouble("waistCm"),
                                chestCm = o.optNullableDouble("chestCm"),
                                armsCm = o.optNullableDouble("armsCm"),
                                thighsCm = o.optNullableDouble("thighsCm"),
                                shouldersCm = o.optNullableDouble("shouldersCm"),
                                restingHrBpm = if (o.has("restingHrBpm") && !o.isNull("restingHrBpm")) o.optInt("restingHrBpm") else null,
                                sleepHours = o.optNullableDouble("sleepHours"),
                                notes = o.optString("notes", ""),
                                recordedAtEpochMs = o.optLong("recordedAtEpochMs", 0L).coerceAtLeast(0L),
                                sourceType = o.optString("sourceType", "UNKNOWN").ifBlank { "UNKNOWN" },
                                externalRecordId = o.optString("externalRecordId", "").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }

                // Progress photos: ONLY link validated app-managed staged copies (#38, #165).
                // Unavailable photos keep metadata with an empty path (never pointing to external paths)
                // and are excluded from progressPhotosRestored.
                root.optJSONArray("progressPhotos")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val dateKey = o.optString("dateKey")
                        val stagedDest = stagedPhotos[i]?.second
                        if (stagedDest != null) {
                            nutritionDao.insertProgressPhoto(
                                ProgressPhotoEntity(
                                    dateKey = dateKey,
                                    filePath = stagedDest.absolutePath,
                                    pose = o.optString("pose", "Front"),
                                    weightKg = o.optNullableDouble("weightKg"),
                                    note = o.optString("note", ""),
                                    createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                                )
                            )
                            progressPhotosRestored++
                        } else {
                            nutritionDao.insertProgressPhoto(
                                ProgressPhotoEntity(
                                    dateKey = dateKey,
                                    filePath = "",
                                    pose = o.optString("pose", "Front"),
                                    weightKg = o.optNullableDouble("weightKg"),
                                    note = o.optString("note", ""),
                                    createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                                )
                            )
                            progressPhotosUnavailable++
                            unavailablePhotoReasons.add(
                                unavailablePhotoByIndex[i] ?: "Photo #${i + 1}: image unavailable"
                            )
                        }
                    }
                }

                // Daily steps
                root.optJSONArray("dailySteps")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        wellnessDao.upsertDailySteps(
                            DailyStepEntity(
                                dateKey = o.optString("dateKey"),
                                steps = o.optInt("steps", 0),
                                goalSteps = o.optInt("goalSteps", 10000),
                                updatedAtEpochMs = o.optLong("updatedAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Habits + completions
                root.optJSONArray("habits")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val newHabitId = wellnessDao.upsertHabit(
                            HabitEntity(
                                name = o.optString("name"),
                                category = o.optString("category", "Recovery"),
                                targetLabel = o.optString("targetLabel", "Daily"),
                                sortOrder = o.optInt("sortOrder", i)
                            )
                        )
                        o.optJSONArray("completions")?.let { comps ->
                            for (j in 0 until comps.length()) {
                                val c = comps.getJSONObject(j)
                                wellnessDao.insertHabitCompletion(
                                    HabitCompletionEntity(
                                        habitId = newHabitId,
                                        dateKey = c.optString("dateKey"),
                                        completedAtEpochMs = c.optLong("completedAtEpochMs", System.currentTimeMillis())
                                    )
                                )
                            }
                        }
                    }
                }

                // Readiness
                root.optJSONArray("readinessLogs")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        wellnessDao.upsertReadiness(
                            ReadinessLogEntity(
                                dateKey = o.optString("dateKey"),
                                sleepQuality = o.optInt("sleepQuality", 3),
                                energyLevel = o.optInt("energyLevel", 3),
                                sorenessLevel = o.optInt("sorenessLevel", 2),
                                stressLevel = o.optInt("stressLevel", 2),
                                readinessScore = o.optInt("readinessScore", 75),
                                notes = o.optString("notes", ""),
                                updatedAtEpochMs = o.optLong("updatedAtEpochMs", System.currentTimeMillis())
                            )
                        )
                    }
                }

                // Injury / Pain logs
                root.optJSONArray("injuryLogs")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        wellnessDao.upsertInjury(
                            InjuryPainLogEntity(
                                dateKey = o.optString("dateKey"),
                                bodyRegion = o.optString("bodyRegion", "Knee"),
                                side = o.optString("side", "Both"),
                                painScale = o.optInt("painScale", 4).coerceIn(1, 10),
                                painType = o.optString("painType", "Dull Ache"),
                                active = o.optBoolean("active", true),
                                notes = o.optString("notes", ""),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                        clinicalLogsRestored++
                    }
                }

                // Cycle logs
                root.optJSONArray("cycleLogs")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        wellnessDao.insertCycleLog(
                            CycleLogEntity(
                                dateKey = o.optString("dateKey"),
                                isPeriodStart = o.optBoolean("isPeriodStart", false),
                                phaseOverride = o.optString("phaseOverride", ""),
                                symptomsCsv = o.optString("symptomsCsv", ""),
                                energyMood = o.optInt("energyMood").takeIf { it in 1..5 } ?: 0,
                                energyMoodRecorded = o.optInt("energyMood").let { value ->
                                    value in 1..5 && o.optBoolean("energyMoodRecorded", value != 3)
                                },
                                notes = o.optString("notes", ""),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                        clinicalLogsRestored++
                    }
                }

                // Mobility ROM logs
                root.optJSONArray("mobilityRomLogs")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        wellnessDao.insertMobilityRomLog(
                            MobilityRomLogEntity(
                                dateKey = o.optString("dateKey"),
                                jointMetric = o.optString("jointMetric", "Ankle Dorsiflexion"),
                                scoreValue = o.optDouble("scoreValue", 0.0),
                                unit = o.optString("unit", "deg"),
                                side = o.optString("side", "Both"),
                                notes = o.optString("notes", ""),
                                createdAtEpochMs = o.optLong("createdAtEpochMs", System.currentTimeMillis())
                            )
                        )
                        clinicalLogsRestored++
                    }
                }

                // Family groups
                root.optJSONArray("familyGroups")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        insertFamilyGroupFromJson(db, arr.getJSONObject(i), replaceIfExists = true)
                        familyGroupsRestored++
                    }
                }

                }

                // Keep the original database until media and preferences both succeed. A JSON
                // reconstruction loses IDs and cannot safely restore the old private file paths.
                try {
                    stagedPhotos.values.forEach { (stagedFile, finalDestFile) ->
                        caller.ensureActive()
                        check(!finalDestFile.exists()) { "Photo destination already exists" }
                        committedPhotoFiles.add(finalDestFile)
                        if (!stagedFile.renameTo(finalDestFile)) {
                            stagedFile.copyTo(finalDestFile, overwrite = false)
                        }
                    }
                    caller.ensureActive()
                    withContext(NonCancellable) {
                        db.withTransaction {
                            caller.ensureActive()
                            writeRows()
                            onAfterTransactionBeforeCommitForTest?.invoke()
                            caller.ensureActive()
                            if (prefsJsonToApply == null) {
                                preferencesStage = PreferenceRestoreStage.ABSENT_IN_BACKUP
                                preferencesRestored = false
                            } else if (preferencesWriter != null || context != null) {
                                failedDuringPreferences = true
                                if (context != null) {
                                    previousPrefsJson = (preferences ?: UserPreferencesRepository(context.applicationContext)).exportBackupJson()
                                }
                                val writer = preferencesWriter ?: { json ->
                                    (preferences ?: UserPreferencesRepository(context!!.applicationContext)).restoreFromBackupJson(json)
                                }
                                writer(prefsJsonToApply)
                                failedDuringPreferences = false
                                preferencesStage = PreferenceRestoreStage.APPLIED
                                preferencesRestored = true
                            } else {
                                preferencesStage = PreferenceRestoreStage.SKIPPED_NO_CONTEXT
                                preferencesRestored = false
                            }
                            onBeforeRestoreCommitForTest?.invoke()
                            caller.ensureActive()
                        }
                    }
                } catch (failure: Throwable) {
                    withContext(NonCancellable) {
                        committedPhotoFiles.forEach { runCatching { it.delete() } }
                        val snapshot = previousPrefsJson
                        if (context != null && snapshot != null) {
                            runCatching {
                                (preferences ?: UserPreferencesRepository(context.applicationContext)).restoreFromBackupJson(snapshot)
                            }.exceptionOrNull()?.let { rollback ->
                                failure.addSuppressed(rollback)
                                throw PreferenceRestoreFailedException(
                                    "Diary restored to its previous state. Review settings before retrying.", failure
                                )
                            }
                        }
                    }
                    if (failure is CancellationException) throw failure
                    if (failedDuringPreferences) {
                        throw PreferenceRestoreFailedException(
                            "Settings restore failed. Previous data and settings were rolled back cleanly.", failure
                        )
                    }
                    throw failure
                }

                // Failure to reclaim space must never undo a successfully committed restore.
                withContext(NonCancellable) {
                    runCatching { retireUnreferencedPhotos(db, context, oldPaths) }
                }

                RestoreSummary(
                    workoutsRestored = workoutsRestored,
                    foodLogsRestored = foodLogsRestored,
                    familyGroupsRestored = familyGroupsRestored,
                    customExercisesRestored = customExercisesRestored,
                    progressPhotosRestored = progressPhotosRestored,
                    progressPhotosUnavailable = progressPhotosUnavailable,
                    unavailablePhotoReasons = unavailablePhotoReasons.toList(),
                    clinicalLogsRestored = clinicalLogsRestored,
                    preferencesRestored = preferencesRestored,
                    preferencesStage = preferencesStage
                )
            } finally {
                if (stagingDir.exists()) {
                    stagingDir.deleteRecursively()
                }
            }
        }

    private fun encodeCompressedPhotoBase64(filePath: String, context: Context?): String? {
        if (filePath.isBlank()) return null
        return runCatching {
            fun open(): java.io.InputStream? {
                if (filePath.startsWith("content://")) {
                    return context?.contentResolver?.openInputStream(filePath.toUri())
                }
                val path = if (filePath.startsWith("file://")) filePath.toUri().path ?: return null else filePath
                return File(path).takeIf { it.isFile }?.inputStream()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val edge = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (edge / sample > 1080) sample *= 2
            val bitmap = open()?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val finalBytes = try {
                ByteArrayOutputStream().use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)) return null
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
            Base64.encodeToString(finalBytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    suspend fun exportFamilyGroupPackJson(db: CoreMetricDatabase, groupId: Long): String =
        withContext(Dispatchers.IO) {
            val group = db.familyDao().getGroupByIdOnce(groupId)
                ?: throw IllegalArgumentException("Family group not found.")
            JSONObject().apply {
                put("app", "CoreMetric")
                put("type", "CoreMetricFamilyPack")
                put("version", BACKUP_FORMAT_VERSION)
                put("exportedAtEpochMs", System.currentTimeMillis())
                put("familyGroup", serializeFamilyGroup(db, group))
            }.toString(2)
        }

    suspend fun importFamilyGroupPackJson(db: CoreMetricDatabase, jsonString: String): String =
        withContext(Dispatchers.IO) {
            val inspection = inspectBackupJson(jsonString)
            if (inspection.kind != BackupFileKind.FAMILY_PACK) {
                throw IllegalArgumentException(
                    inspection.errorMessage ?: "This file is not a valid Rynpace Family Pack."
                )
            }
            val root = JSONObject(jsonString)
            val groupObj = root.getJSONObject("familyGroup")
            var importedName = groupObj.optString("name", "Family Group")
            db.withTransaction {
                importedName = insertFamilyGroupFromJson(db, groupObj, replaceIfExists = true)
            }
            importedName
        }

    private suspend fun serializeFamilyGroup(
        db: CoreMetricDatabase,
        group: FamilyGroupEntity
    ): JSONObject {
        val familyDao = db.familyDao()
        val membersArr = JSONArray()
        familyDao.getMembersForGroupOnce(group.id).forEach { m ->
            membersArr.put(JSONObject().apply {
                put("displayName", m.displayName)
                put("role", m.role)
                put("isActiveProfile", m.isActiveProfile)
            })
        }
        val mealsArr = JSONArray()
        familyDao.getMealPlansForGroupOnce(group.id).forEach { mp ->
            mealsArr.put(JSONObject().apply {
                put("dayOfWeek", mp.dayOfWeek)
                put("mealSlot", mp.mealSlot)
                put("title", mp.title)
                put("description", mp.description)
                put("calories", mp.calories)
                put("proteinG", mp.proteinG)
                put("carbsG", mp.carbsG)
                put("fatG", mp.fatG)
                put("updatedByName", mp.updatedByName)
                put("updatedAtEpochMs", mp.updatedAtEpochMs)
            })
        }
        val goalsArr = JSONArray()
        familyDao.getWorkoutGoalsForGroupOnce(group.id).forEach { g ->
            goalsArr.put(JSONObject().apply {
                put("title", g.title)
                put("category", g.category)
                put("targetValue", g.targetValue)
                put("currentValue", g.currentValue)
                put("unit", g.unit)
                put("assignedToName", g.assignedToName)
                put("completed", g.completed)
                put("updatedByName", g.updatedByName)
                put("updatedAtEpochMs", g.updatedAtEpochMs)
            })
        }
        return JSONObject().apply {
            put("name", group.name)
            put("inviteCode", group.inviteCode)
            put("createdBy", group.createdBy)
            put("createdAtEpochMs", group.createdAtEpochMs)
            put("members", membersArr)
            put("mealPlans", mealsArr)
            put("workoutGoals", goalsArr)
            put("shopping", JSONArray().apply {
                familyDao.shoppingOnce(group.id).forEach { item ->
                    put(JSONObject().put("name", item.name).put("quantity", item.quantityLabel)
                        .put("aisle", item.aisle).put("checked", item.checked))
                }
            })
        }
    }

    private suspend fun insertFamilyGroupFromJson(
        db: CoreMetricDatabase,
        obj: JSONObject,
        replaceIfExists: Boolean
    ): String {
        val familyDao = db.familyDao()
        val inviteCode = obj.optString("inviteCode").ifBlank { "FAM${System.currentTimeMillis() % 10000}" }
        val existing = familyDao.findGroupByInviteCode(inviteCode)
        if (existing != null && replaceIfExists) {
            familyDao.deleteGroup(existing.id)
        }
        val name = obj.optString("name", "Family Group")
        val groupId = familyDao.insertGroup(
            FamilyGroupEntity(
                name = name,
                inviteCode = inviteCode,
                createdBy = obj.optString("createdBy", "Organizer"),
                createdAtEpochMs = obj.optLong("createdAtEpochMs", System.currentTimeMillis())
            )
        )
        obj.optJSONArray("shopping")?.let { rows ->
            familyDao.addShopping(List(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                app.rynpace.github.data.local.FamilyShoppingItem(groupId = groupId,
                    name = row.getString("name").also { require(it.isNotBlank()) },
                    quantityLabel = row.optString("quantity"), aisle = row.optString("aisle", "Other"),
                    checked = row.optBoolean("checked"))
            })
        }
        obj.optJSONArray("members")?.let { arr ->
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                familyDao.insertMember(
                    FamilyMemberEntity(
                        groupId = groupId,
                        displayName = m.optString("displayName", "Member"),
                        role = m.optString("role", "Member"),
                        isActiveProfile = m.optBoolean("isActiveProfile", i == 0)
                    )
                )
            }
        }
        obj.optJSONArray("mealPlans")?.let { arr ->
            for (i in 0 until arr.length()) {
                val mp = arr.getJSONObject(i)
                familyDao.upsertMealPlan(
                    SharedMealPlanEntity(
                        groupId = groupId,
                        dayOfWeek = mp.optString("dayOfWeek", "Mon"),
                        mealSlot = mp.optString("mealSlot", "DINNER"),
                        title = mp.optString("title", "Meal"),
                        description = mp.optString("description", ""),
                        calories = mp.optInt("calories", 0),
                        proteinG = mp.optInt("proteinG", 0),
                        carbsG = mp.optInt("carbsG", 0),
                        fatG = mp.optInt("fatG", 0),
                        updatedByName = mp.optString("updatedByName", "Member"),
                        updatedAtEpochMs = mp.optLong("updatedAtEpochMs", System.currentTimeMillis())
                    )
                )
            }
        }
        obj.optJSONArray("workoutGoals")?.let { arr ->
            for (i in 0 until arr.length()) {
                val g = arr.getJSONObject(i)
                familyDao.upsertWorkoutGoal(
                    SharedWorkoutGoalEntity(
                        groupId = groupId,
                        title = g.optString("title", "Goal"),
                        category = g.optString("category", "STRENGTH"),
                        targetValue = g.optDouble("targetValue", 10.0),
                        currentValue = g.optDouble("currentValue", 0.0),
                        unit = g.optString("unit", "reps"),
                        assignedToName = g.optString("assignedToName", "Everyone"),
                        completed = g.optBoolean("completed", false),
                        updatedByName = g.optString("updatedByName", "Member"),
                        updatedAtEpochMs = g.optLong("updatedAtEpochMs", System.currentTimeMillis())
                    )
                )
            }
        }
        return name
    }

    private fun JSONObject.optNullableDouble(key: String): Double? {
        return if (has(key) && !isNull(key)) optDouble(key) else null
    }
}
