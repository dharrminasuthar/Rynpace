package app.rynpace.github.data.workout

import android.content.Context
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.ExerciseTemplate
import app.talktofit.exerciseplayer.Exercise
import app.talktofit.exerciseplayer.ExerciseLibrary
import app.talktofit.exerciseplayer.ExerciseSex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class RichExerciseEntry(
    val id: String,
    val name: String,
    val muscleGroup: String,
    val primaryMuscle: String,
    val secondaryMuscles: List<String>,
    val equipment: String,
    val difficulty: String,
    val instructions: List<String>,
    val bundledOffline: Boolean,
    val exercise3D: Exercise,
) {
    fun toTemplate(): ExerciseTemplate = ExerciseTemplate(
        name = name,
        muscleGroup = muscleGroup,
    )
}

data class Exercise3DCacheStats(
    val cachedFileCount: Int,
    val cachedBytes: Long,
    val totalCatalogCount: Int,
    val bundledOfflineCount: Int,
)

/**
 * Loads the 682-exercise MIT-licensed TalktoFit 3D catalog enriched with Public Domain
 * free-exercise-db instructions, equipment, and difficulty metadata.
 *
 * Uses a hybrid offline-first asset pipeline:
 * 1. Bundled APK assets (`assets/talktofit/`) — full catalog, male/female rigs & skins, and 49 core staple clips.
 * 2. Persistent app-private disk cache (`filesDir/rynpace_3d_cache/`) — permanently stores any streamed clip/equipment.
 * 3. On-demand HTTPS fetch from pinned TalktoFit commit for the remaining ~633 clips (~150 KB each).
 */
object Exercise3DCatalogStore {

    private const val ASSET_FOLDER = "talktofit"
    private const val CACHE_DIR_NAME = "rynpace_3d_cache"
    private const val PINNED_COMMIT = "61230a8e997d0199d31db7978fc77ba22f13c1dd"
    private const val REMOTE_BASE_URL =
        "https://raw.githubusercontent.com/cihataykas/talktofit-3d-exercises/$PINNED_COMMIT/data"

    private val ALLOWED_PATH_REGEX = Regex("^(catalog\\.json|rigs/[a-z0-9._-]+|skins/[a-z0-9._-]+|clips/[a-z0-9._-]+\\.bin|equipment/[a-z0-9._-]+\\.(bin|json))$")

    private val GYM_ALIASES = mapOf(
        "barbell back squat" to "barbell-squat",
        "back squat" to "barbell-squat",
        "squat" to "barbell-squat",
        "romanian deadlift" to "barbell-romanian-deadlift",
        "rdl" to "barbell-romanian-deadlift",
        "leg press" to "machine-leg-press",
        "incline dumbbell press" to "dumbbell-incline-bench-press",
        "incline db press" to "dumbbell-incline-bench-press",
        "cable chest fly" to "cable-pec-fly",
        "cable fly" to "cable-pec-fly",
        "conventional deadlift" to "barbell-deadlift",
        "deadlift" to "barbell-deadlift",
        "overhead press" to "barbell-overhead-press",
        "ohp" to "barbell-overhead-press",
        "military press" to "barbell-overhead-press",
        "triceps rope pushdown" to "cable-rope-pushdown",
        "tricep rope pushdown" to "cable-rope-pushdown",
        "tricep pushdown" to "cable-bar-pushdown",
        "hip thrust" to "barbell-hip-thrust",
        "pull-up" to "pull-ups",
        "pull up" to "pull-ups",
        "pullup" to "pull-ups",
        "dip" to "parallel-bar-dips",
        "dips" to "parallel-bar-dips",
        "chest dip" to "parallel-bar-dips",
        "goblet squat" to "dumbbell-goblet-squat",
        "calf raise" to "standing-calf-raise-machine",
        "push-up" to "push-up",
        "pushup" to "push-up",
        "skull crusher" to "ez-bar-skullcrusher",
        "skullcrusher" to "ez-bar-skullcrusher",
        "flat bench press" to "barbell-bench-press",
        "bench press" to "barbell-bench-press",
        "bent over row" to "barbell-bent-over-row",
        "barbell row" to "barbell-bent-over-row",
        "lateral raise" to "dumbbell-lateral-raise",
        "bicep curl" to "barbell-curl",
        "barbell bicep curl" to "barbell-curl",
        "hammer curl" to "hammer-curl",
        "overhead barbell press" to "barbell-overhead-press",
        "face pull" to "cable-rope-face-pulls",
        "weighted plank" to "front-plank-on-elbows",
    )

    private val LOWER_BODY_GROUPS = setOf(
        "legs", "glutes", "hamstrings", "quads", "quadriceps", "calves", "hips", "lower body"
    )

    private val UPPER_BODY_GROUPS = setOf(
        "chest", "back", "shoulders", "arms", "biceps", "triceps"
    )

    private val CRITICAL_QUALIFIERS = setOf(
        "single", "unilateral", "glute", "glutes", "hamstring", "hamstrings",
        "bicep", "biceps", "tricep", "triceps", "calf", "calves",
        "cable", "barbell", "dumbbell", "kettlebell", "machine", "smith",
        "slider", "suspension", "band", "incline", "decline"
    )

    private val SEARCH_EXPANSIONS = mapOf(
        "rdl" to "romanian deadlift",
        "ohp" to "overhead press",
        "db" to "dumbbell",
        "bb" to "barbell",
        "bw" to "bodyweight",
        "kb" to "kettlebell",
        "tri" to "tricep",
        "bi" to "bicep",
        "abs" to "core",
    )

    @Volatile
    private var cachedEntries: List<RichExerciseEntry>? = null

    @Volatile
    private var cachedById: Map<String, RichExerciseEntry> = emptyMap()

    @Volatile
    private var cachedByNormName: Map<String, RichExerciseEntry> = emptyMap()

    @Volatile
    private var cachedTokenIndex: List<Pair<Set<String>, RichExerciseEntry>> = emptyList()

    @Volatile
    private var cachedLibrary: ExerciseLibrary? = null

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun getAll(context: Context): List<RichExerciseEntry> {
        cachedEntries?.let { return it }
        synchronized(this) {
            cachedEntries?.let { return it }
            val loaded = loadFromAssets(context.applicationContext)
            cachedEntries = loaded
            cachedById = loaded.associateBy { it.id }
            cachedByNormName = loaded.associateBy { normalizeName(it.name) }
            cachedTokenIndex = loaded.map { normalizeName(it.name).split(' ').filter { t -> t.isNotBlank() }.toSet() to it }
            return loaded
        }
    }

    fun getTemplates(context: Context): List<ExerciseTemplate> {
        val entries = getAll(context)
        return if (entries.isNotEmpty()) entries.map { it.toTemplate() } else CoreMetricDomain.exerciseCatalog
    }

    fun findById(context: Context, id: String): RichExerciseEntry? {
        getAll(context)
        return cachedById[id]
    }

    private fun isMuscleGroupCompatible(entry: RichExerciseEntry, hintNorm: String): Boolean {
        if (hintNorm.isBlank()) return true
        val entryGroup = entry.muscleGroup.lowercase()
        if (hintNorm in LOWER_BODY_GROUPS && entryGroup in UPPER_BODY_GROUPS) return false
        if (hintNorm in UPPER_BODY_GROUPS && entryGroup in LOWER_BODY_GROUPS) return false
        return true
    }

    fun resolveByName(
        context: Context,
        name: String,
        muscleGroupHint: String = "",
    ): RichExerciseEntry? {
        val entries = getAll(context)
        if (entries.isEmpty()) return null
        val norm = normalizeName(name)
        if (norm.isBlank()) return null
        val hintNorm = muscleGroupHint.trim().lowercase()

        // 1. Exact alias hit
        GYM_ALIASES[norm]?.let { aliasId ->
            cachedById[aliasId]?.takeIf { isMuscleGroupCompatible(it, hintNorm) }?.let { return it }
        }
        // 2. Exact normalized name hit
        cachedByNormName[norm]?.takeIf { isMuscleGroupCompatible(it, hintNorm) }?.let { return it }
        // 3. Direct ID hit
        cachedById[name.trim().lowercase()]?.takeIf { isMuscleGroupCompatible(it, hintNorm) }?.let { return it }

        // 4. High-confidence token-set permutation match with strict qualifier and muscle parity
        val queryTokens = norm.split(' ').filter { it.isNotBlank() }.toSet()
        if (queryTokens.isEmpty()) return null
        var bestScore = 0.0
        var best: RichExerciseEntry? = null
        for ((entryTokens, entry) in cachedTokenIndex) {
            if (!isMuscleGroupCompatible(entry, hintNorm)) continue
            if (CRITICAL_QUALIFIERS.any { q -> (q in queryTokens) != (q in entryTokens) }) continue
            val inter = queryTokens.count { it in entryTokens }
            if (inter == 0) continue
            val union = queryTokens.size + entryTokens.size - inter
            var score = inter.toDouble() / union.toDouble()
            if (hintNorm.isNotBlank() && (
                    entry.muscleGroup.lowercase() == hintNorm ||
                        entry.primaryMuscle.lowercase().contains(hintNorm)
                    )
            ) {
                score += 0.08
            }
            if (score > bestScore) {
                bestScore = score
                best = entry
            }
        }
        return if (bestScore >= 0.80) best else null
    }

    fun search(
        context: Context,
        query: String = "",
        muscleGroup: String = "All",
        equipment: String = "All",
        difficulty: String = "All",
        onlyOfflineReady: Boolean = false,
    ): List<RichExerciseEntry> {
        val all = getAll(context)
        val rawQuery = normalizeName(query)
        val expandedQuery = if (rawQuery.isBlank()) {
            ""
        } else {
            rawQuery.split(' ').joinToString(" ") { SEARCH_EXPANSIONS[it] ?: it }
        }
        val tokens = expandedQuery.split(' ').filter { it.isNotBlank() }

        return all.asSequence()
            .filter { entry ->
                (muscleGroup == "All" || entry.muscleGroup.equals(muscleGroup, ignoreCase = true) ||
                    entry.primaryMuscle.equals(muscleGroup, ignoreCase = true)) &&
                    (equipment == "All" || entry.equipment.equals(equipment, ignoreCase = true)) &&
                    (difficulty == "All" || entry.difficulty.equals(difficulty, ignoreCase = true)) &&
                    (!onlyOfflineReady || entry.bundledOffline || isLocallyAvailable(context, entry.id, ExerciseSex.MALE))
            }
            .mapNotNull { entry ->
                if (tokens.isEmpty()) {
                    0 to entry
                } else {
                    val haystack = "${entry.name} ${entry.primaryMuscle} ${entry.muscleGroup} ${entry.equipment} ${entry.secondaryMuscles.joinToString(" ")}".lowercase()
                    if (!tokens.all { haystack.contains(it) }) {
                        null
                    } else {
                        val nameLower = entry.name.lowercase()
                        val rank = when {
                            nameLower == expandedQuery -> 0
                            nameLower.startsWith(expandedQuery) -> 1
                            nameLower.contains(expandedQuery) -> 2
                            else -> 3
                        }
                        rank to entry
                    }
                }
            }
            .sortedWith(
                compareBy<Pair<Int, RichExerciseEntry>> { it.first }
                    .thenByDescending { it.second.bundledOffline }
                    .thenBy { it.second.name }
            )
            .map { it.second }
            .toList()
    }

    fun muscleGroupFilters(): List<String> = listOf(
        "All", "Chest", "Back", "Shoulders", "Legs", "Glutes", "Arms", "Core", "Calves"
    )

    fun equipmentFilters(): List<String> = listOf(
        "All", "Barbell", "Dumbbell", "Cable", "Machine", "Bodyweight", "Kettlebell", "Band", "EZ Bar"
    )

    fun difficultyFilters(): List<String> = listOf("All", "Beginner", "Intermediate", "Advanced")

    fun hybridLibrary(context: Context): ExerciseLibrary {
        cachedLibrary?.let { return it }
        synchronized(this) {
            cachedLibrary?.let { return it }
            val appContext = context.applicationContext
            val lib = ExerciseLibrary { rawPath -> readAssetOrCacheOrStream(appContext, rawPath) }
            cachedLibrary = lib
            return lib
        }
    }

    fun isLocallyAvailable(context: Context, exerciseId: String, sex: ExerciseSex): Boolean {
        val sexKey = sex.name.lowercase()
        val relPath = "clips/$exerciseId-$sexKey.bin"
        if (File(cacheRoot(context), relPath).isFile) return true
        return try {
            context.assets.open("$ASSET_FOLDER/$relPath").use { true }
        } catch (_: IOException) {
            false
        }
    }

    fun cacheStats(context: Context): Exercise3DCacheStats {
        val entries = getAll(context)
        val root = cacheRoot(context)
        var count = 0
        var bytes = 0L
        if (root.exists()) {
            root.walkTopDown().forEach { f ->
                if (f.isFile) {
                    count++
                    bytes += f.length()
                }
            }
        }
        return Exercise3DCacheStats(
            cachedFileCount = count,
            cachedBytes = bytes,
            totalCatalogCount = entries.size,
            bundledOfflineCount = entries.count { it.bundledOffline },
        )
    }

    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        val root = cacheRoot(context)
        if (root.exists()) {
            root.deleteRecursively()
        }
    }

    suspend fun prefetchExercise(
        context: Context,
        exerciseId: String,
        sex: ExerciseSex,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val lib = hybridLibrary(context)
            // Triggers clip + rig + equipment resolution into local disk cache.
            val sexKey = sex.name.lowercase()
            val clipBytes = readAssetOrCacheOrStream(context.applicationContext, "clips/$exerciseId-$sexKey.bin")
            val equipNames = extractEquipmentNamesFromClip(clipBytes)
            equipNames.forEach { eq ->
                readAssetOrCacheOrStream(context.applicationContext, "equipment/$eq.json")
                readAssetOrCacheOrStream(context.applicationContext, "equipment/$eq.bin")
            }
            check(lib.exercises().isNotEmpty()) { "3D catalog unavailable" }
            Unit
        }
    }

    internal fun isAllowedAssetPath(rawPath: String): Boolean =
        ALLOWED_PATH_REGEX.matches(rawPath.trimStart('/'))

    private fun readAssetOrCacheOrStream(appContext: Context, rawPath: String): ByteArray {
        val cleanPath = rawPath.trimStart('/')
        if (!isAllowedAssetPath(cleanPath)) {
            throw IOException("Blocked unexpected 3D asset path: $cleanPath")
        }

        // 1. Bundled offline APK asset
        try {
            return appContext.assets.open("$ASSET_FOLDER/$cleanPath").use { it.readBytes() }
        } catch (_: IOException) {
            // Not bundled; try disk cache next.
        }

        // 2. Persistent local disk cache
        val cachedFile = File(cacheRoot(appContext), cleanPath)
        if (cachedFile.isFile && cachedFile.length() > 0L) {
            return cachedFile.readBytes()
        }

        // 3. Stream once over HTTPS from pinned TalktoFit commit and cache atomically
        val url = "$REMOTE_BASE_URL/$cleanPath"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Rynpace/1.0.0 (Android; https://rynpace.pages.dev)")
            .build()
        val bytes = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Could not download exercise asset ($cleanPath): HTTP ${response.code}")
            }
            response.body.bytes()
        }

        validatePayload(cleanPath, bytes)
        cachedFile.parentFile?.mkdirs()
        val tmpFile = File(cachedFile.parentFile, "${cachedFile.name}.tmp")
        tmpFile.writeBytes(bytes)
        if (!tmpFile.renameTo(cachedFile)) {
            cachedFile.writeBytes(bytes)
            tmpFile.delete()
        }
        return bytes
    }

    private fun validatePayload(path: String, bytes: ByteArray) {
        if (bytes.isEmpty()) throw IOException("Empty 3D asset payload: $path")
        if (path.startsWith("clips/") && path.endsWith(".bin")) {
            if (bytes.size < 16 || String(bytes, 0, 4, Charsets.ISO_8859_1) != "TTF1") {
                throw IOException("Invalid TTF1 3D clip payload: $path")
            }
        } else if (path.endsWith(".json")) {
            val text = bytes.decodeToString().trim()
            if (!text.startsWith("{") && !text.startsWith("[")) {
                throw IOException("Invalid JSON 3D metadata payload: $path")
            }
        }
    }

    private fun extractEquipmentNamesFromClip(bytes: ByteArray): List<String> {
        if (bytes.size < 16 || String(bytes, 0, 4, Charsets.ISO_8859_1) != "TTF1") return emptyList()
        val start = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(4)
        if (start < 16 || start >= bytes.size) return emptyList()
        val hdr = JSONObject(String(bytes, 8, start - 8, Charsets.UTF_8))
        val names = linkedSetOf<String>()
        hdr.optString("stationary").takeIf { it.isNotBlank() }?.let(names::add)
        hdr.optString("prop").takeIf { it.isNotBlank() }?.let(names::add)
        hdr.optJSONArray("pieces")?.let { pieces ->
            for (i in 0 until pieces.length()) {
                pieces.optJSONArray(i)?.optString(0)?.takeIf { it.isNotBlank() }?.let(names::add)
            }
        }
        hdr.optJSONArray("rigid")?.let { rigid ->
            for (i in 0 until rigid.length()) {
                rigid.optString(i).takeIf { it.isNotBlank() }?.let(names::add)
            }
        }
        return names.toList()
    }

    private fun loadFromAssets(appContext: Context): List<RichExerciseEntry> {
        return runCatching {
            val rawEnriched = appContext.assets.open("$ASSET_FOLDER/enriched_catalog.json").use { it.readBytes().decodeToString() }
            val exerciseById = ExerciseLibrary(appContext.assets, ASSET_FOLDER).exercises().associateBy { it.id }
            val arr = JSONArray(rawEnriched)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    val ex3d = exerciseById[id] ?: continue
                    val secondary = mutableListOf<String>()
                    obj.optJSONArray("secondaryMuscles")?.let { sm ->
                        for (j in 0 until sm.length()) secondary += sm.getString(j)
                    }
                    val instructions = mutableListOf<String>()
                    obj.optJSONArray("instructions")?.let { ins ->
                        for (j in 0 until ins.length()) instructions += ins.getString(j)
                    }
                    add(
                        RichExerciseEntry(
                            id = id,
                            name = obj.getString("name"),
                            muscleGroup = obj.getString("muscleGroup"),
                            primaryMuscle = obj.getString("primaryMuscle"),
                            secondaryMuscles = secondary,
                            equipment = obj.getString("equipment"),
                            difficulty = obj.getString("difficulty"),
                            instructions = instructions,
                            bundledOffline = obj.optBoolean("bundledOffline", false),
                            exercise3D = ex3d,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun cacheRoot(context: Context): File = File(context.applicationContext.filesDir, CACHE_DIR_NAME)

    private fun normalizeName(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
}
