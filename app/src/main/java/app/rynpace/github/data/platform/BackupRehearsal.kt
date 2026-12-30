package app.rynpace.github.data.platform

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.preferences.UserPreferencesRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal data class VerificationReport(val rows: Int, val photos: Int, val unavailable: Int, val settings: Boolean)
internal class RehearsalSpaceError : IOException()

/** Accepts only the document from the existing password/format review. No live DAO is accepted. */
internal object BackupRehearsal {
    private val lock = Mutex()

    suspend fun clean(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock { File(context.cacheDir, "restore-check").deleteRecursively() }
    }

    suspend fun verify(
        context: Context,
        json: String,
        // A rehearsal may only use currently available space. Never evict other cached data.
        freeBytes: (File) -> Long = { android.os.StatFs(it.absolutePath).availableBytes }
    ): VerificationReport = withContext(Dispatchers.IO) {
        lock.withLock {
            val manager = BackupRestoreManager
            val expected = manager.inspectBackupJson(json)
            require(expected.kind == BackupFileKind.FULL_BACKUP)
            val dir = File(context.cacheDir, "restore-check")
            check(dir.deleteRecursively() && dir.mkdirs())
            val writer = SupervisorJob()
            var scratch: CoreMetricDatabase? = null
            try {
                if (freeBytes(dir) < json.length * 2L + 1_048_576L) throw RehearsalSpaceError()
                ensureActive()
                val sandbox = object : ContextWrapper(context.applicationContext) {
                    override fun getFilesDir(): File = dir
                }
                val prefs = UserPreferencesRepository(sandbox, PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(Dispatchers.IO + writer),
                    produceFile = { dir.resolve("test.preferences_pb") }
                ))
                val db = Room.inMemoryDatabaseBuilder(context.applicationContext, CoreMetricDatabase::class.java).build()
                scratch = db
                val result = manager.restoreFullBackupJson(db, json, sandbox, allowEmptyBackup = true, preferences = prefs)
                ensureActive()
                check(manager.inspectLocalDataSnapshot(db).sectionCounts == expected.sectionCounts)
                check(result.preferencesRestored == expected.hasPreferencesSection)
                // Check optional tables and nested workout / family rows independently of the preview totals.
                val source = JSONObject(json)
                val rebuilt = JSONObject(manager.exportFullBackupJson(db, sandbox, embedPhotos = false, preferences = prefs))
                for (key in source.keys()) {
                    val entries = source.optJSONArray(key) ?: continue
                    val restored = rebuilt.optJSONArray(key) ?: continue
                    check(entries.length() == restored.length())
                    for (nested in when (key) {
                        "workouts" -> listOf("sets")
                        "familyGroups" -> listOf("members", "mealPlans", "workoutGoals", "shopping")
                        else -> emptyList()
                    }) {
                        fun counts(array: org.json.JSONArray) = (0 until array.length()).map {
                            array.getJSONObject(it).optJSONArray(nested)?.length() ?: 0
                        }.sorted()
                        check(counts(entries) == counts(restored))
                    }
                }
                val media = db.nutritionDao().getAllProgressPhotosOnce().filter { it.filePath.isNotBlank() }
                check(media.size == result.progressPhotosRestored)
                check(media.size + result.progressPhotosUnavailable == expected.progressPhotosCount)
                for (entry in media) {
                    ensureActive()
                    val file = File(entry.filePath)
                    check(file.canonicalFile.parentFile == manager.managedProgressPhotosDir(sandbox).canonicalFile)
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                    check(bounds.outWidth > 0 && bounds.outHeight > 0)
                }
                VerificationReport(expected.totalRecords, media.size, result.progressPhotosUnavailable, result.preferencesRestored)
            } finally {
                withContext(NonCancellable) {
                    try {
                        writer.cancelAndJoin()
                        scratch?.close()
                    } finally {
                        check(dir.deleteRecursively())
                    }
                }
            }
        }
    }
}
