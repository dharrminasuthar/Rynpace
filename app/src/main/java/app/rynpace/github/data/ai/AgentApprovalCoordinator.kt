package app.rynpace.github.data.ai

import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.workout.WeeklySplitScheduleCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates human-in-the-loop approval for all AI, grocery, and external MCP/REST agent actions.
 * Reads execute immediately; local mutations and external MCP tool calls wait in the Approval Inbox
 * until explicitly approved by the user (#170).
 */
class AgentApprovalCoordinator(
    private val repository: CoreMetricRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val onDataMutated: () -> Unit = {},
    private val externalMcpClient: ExternalMcpClient? = null,
    private val externalServersProvider: (suspend () -> List<ExternalMcpServerConfig>)? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val approvalTtlMs: Long = PendingAgentWrite.DEFAULT_APPROVAL_TTL_MS
) {
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writesById = ConcurrentHashMap<String, PendingAgentWrite>()
    private val executionMutex = Mutex()
    private val persistenceMutex = Mutex()

    private val _pendingWrites = MutableStateFlow<List<PendingAgentWrite>>(emptyList())
    val pendingWrites: StateFlow<List<PendingAgentWrite>> = _pendingWrites.asStateFlow()

    private val _auditLog = MutableStateFlow<List<AgentAuditEntry>>(emptyList())
    val auditLog: StateFlow<List<AgentAuditEntry>> = _auditLog.asStateFlow()

    init {
        persistenceScope.launch {
            hydratePersistedWrites()
        }
    }

    /**
     * Loads any pending AI write approvals saved in DataStore from a prior app session,
     * automatically expiring any proposals past their TTL.
     */
    suspend fun hydratePersistedWrites() {
        val raw = try {
            prefsRepo.preferencesFlow.first().pendingAgentWritesJson
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            ""
        }
        if (raw.isBlank()) return
        val now = clockMs()
        val restored = decodePendingWrites(raw)
        restored.forEach { item ->
            val hydrated = if (item.status == ApprovalStatus.PENDING && now > item.expiresAtEpochMs) {
                item.copy(status = ApprovalStatus.EXPIRED)
            } else {
                item
            }
            writesById.putIfAbsent(hydrated.id, hydrated)
        }
        syncPendingList(persistAsync = false)
    }

    fun shutdown() {
        persistenceScope.cancel()
    }

    /**
     * Flushes the current pending queue synchronously to DataStore.
     */
    suspend fun flushPendingWritesToStorage() = persistenceMutex.withLock {
        val now = clockMs()
        val pending = writesById.values
            .filter { it.status == ApprovalStatus.PENDING && now <= it.expiresAtEpochMs }
            .sortedByDescending { it.createdAtEpochMs }
        prefsRepo.setPendingAgentWritesJson(encodePendingWrites(pending))
    }

    fun enqueueWrite(
        source: String,
        actionType: PendingWriteActionType,
        title: String,
        summary: String,
        payloadJson: String,
        destination: String = defaultDestinationFor(actionType),
        scope: String = defaultScopeFor(actionType),
        ttlMs: Long = approvalTtlMs
    ): PendingAgentWrite {
        val now = clockMs()
        expireStaleWritesInternal(now)

        val cleanDestination = destination.trim().ifBlank { defaultDestinationFor(actionType) }
        val cleanScope = scope.trim().ifBlank { defaultScopeFor(actionType) }
        val hash = computeApprovalHash(actionType, cleanDestination, payloadJson)

        // Deduplicate identical still-pending proposals (prevents duplicate cards on chat retries)
        val existingPending = writesById.values.firstOrNull {
            it.status == ApprovalStatus.PENDING &&
                it.approvalHash == hash &&
                now <= it.expiresAtEpochMs
        }
        if (existingPending != null) {
            return existingPending
        }

        val effectiveTtl = ttlMs.coerceAtLeast(1_000L)
        val item = PendingAgentWrite(
            id = UUID.randomUUID().toString().take(12),
            source = source,
            actionType = actionType,
            title = title.trim().ifBlank { actionType.label },
            summary = summary.trim(),
            payloadJson = payloadJson,
            createdAtEpochMs = now,
            status = ApprovalStatus.PENDING,
            destination = cleanDestination,
            scope = cleanScope,
            expiresAtEpochMs = now + effectiveTtl,
            approvalHash = hash
        )
        writesById[item.id] = item
        syncPendingList()
        recordAudit(
            protocol = source,
            action = "${actionType.label}: ${item.title}",
            outcome = "Queued for user approval (${item.id}) -> $cleanDestination",
            isWrite = true
        )
        return item
    }

    /**
     * Editing a pending proposal invalidates the previous proposal ID so stale approvals can never
     * execute, and creates a fresh proposal with a new ID, hash, and TTL (#170).
     */
    fun editPendingWrite(
        id: String,
        newTitle: String? = null,
        newSummary: String? = null,
        newPayloadJson: String,
        newDestination: String? = null,
        newScope: String? = null
    ): PendingAgentWrite? {
        val existing = writesById[id] ?: return null
        if (existing.status != ApprovalStatus.PENDING) return null
        writesById[id] = existing.copy(status = ApprovalStatus.INVALIDATED)
        recordAudit(
            protocol = existing.source,
            action = "${existing.actionType.label}: ${existing.title}",
            outcome = "Invalidated due to edit (re-approval required)",
            isWrite = true
        )
        return enqueueWrite(
            source = existing.source,
            actionType = existing.actionType,
            title = newTitle ?: existing.title,
            summary = newSummary ?: existing.summary,
            payloadJson = newPayloadJson,
            destination = newDestination ?: existing.destination,
            scope = newScope ?: existing.scope
        )
    }

    fun invalidateWrite(id: String, reason: String = "Proposal invalidated") {
        val item = writesById[id] ?: return
        if (item.status != ApprovalStatus.PENDING) return
        writesById[id] = item.copy(status = ApprovalStatus.INVALIDATED)
        syncPendingList()
        recordAudit(
            protocol = item.source,
            action = "${item.actionType.label}: ${item.title}",
            outcome = reason,
            isWrite = true
        )
    }

    fun expireStaleWrites() {
        if (expireStaleWritesInternal(clockMs())) {
            syncPendingList()
        }
    }

    fun getWriteStatus(id: String): PendingAgentWrite? {
        val item = writesById[id] ?: return null
        if (item.status == ApprovalStatus.PENDING && clockMs() > item.expiresAtEpochMs) {
            val expired = item.copy(status = ApprovalStatus.EXPIRED)
            writesById[id] = expired
            syncPendingList()
            return expired
        }
        return item
    }

    /**
     * Executes a single pending approval under a mutual-exclusion lock so concurrent approve calls
     * execute at most once and expired, invalidated, or already-decided proposals cannot run (#170).
     */
    suspend fun approveWrite(id: String): Result<String> = executionMutex.withLock {
        val item = writesById[id] ?: return@withLock Result.failure(NoSuchElementException("Approval request not found."))
        val now = clockMs()

        if (item.status != ApprovalStatus.PENDING) {
            return@withLock Result.failure(
                IllegalStateException("Action cannot execute because it is already ${item.status.label.lowercase()}.")
            )
        }

        if (now > item.expiresAtEpochMs) {
            writesById[id] = item.copy(status = ApprovalStatus.EXPIRED)
            syncPendingList(persistAsync = false)
            flushPendingWritesToStorage()
            recordAudit(
                protocol = item.source,
                action = "${item.actionType.label}: ${item.title}",
                outcome = "Expired before approval",
                isWrite = true
            )
            return@withLock Result.failure(
                IllegalStateException("Approval request expired. Ask the AI to propose the action again.")
            )
        }

        val expectedHash = computeApprovalHash(item.actionType, item.destination, item.payloadJson)
        if (item.approvalHash.isNotBlank() && item.approvalHash != expectedHash) {
            writesById[id] = item.copy(status = ApprovalStatus.INVALIDATED)
            syncPendingList(persistAsync = false)
            flushPendingWritesToStorage()
            recordAudit(
                protocol = item.source,
                action = "${item.actionType.label}: ${item.title}",
                outcome = "Invalidated: payload changed after proposal",
                isWrite = true
            )
            return@withLock Result.failure(
                IllegalStateException("Approval request changed and was invalidated. Re-approve the updated request.")
            )
        }

        return@withLock try {
            val resultMsg = executePayload(item.actionType, item.payloadJson)
            writesById[id] = item.copy(
                status = ApprovalStatus.APPROVED,
                executionResult = resultMsg
            )
            syncPendingList(persistAsync = false)
            flushPendingWritesToStorage()
            recordAudit(
                protocol = item.source,
                action = "${item.actionType.label}: ${item.title}",
                outcome = "Approved — $resultMsg",
                isWrite = true
            )
            onDataMutated()
            Result.success(resultMsg)
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            recordAudit(
                protocol = item.source,
                action = "${item.actionType.label}: ${item.title}",
                outcome = "Execution error: ${err.localizedMessage ?: "unknown"}",
                isWrite = true
            )
            Result.failure(err)
        }
    }

    fun rejectWrite(id: String) {
        val item = writesById[id] ?: return
        if (item.status != ApprovalStatus.PENDING) return
        writesById[id] = item.copy(status = ApprovalStatus.REJECTED)
        syncPendingList()
        recordAudit(
            protocol = item.source,
            action = "${item.actionType.label}: ${item.title}",
            outcome = "Rejected by user",
            isWrite = true
        )
    }

    fun recordAudit(protocol: String, action: String, outcome: String, isWrite: Boolean = false) {
        val entry = AgentAuditEntry(
            id = UUID.randomUUID().toString().take(8),
            timestampMs = clockMs(),
            protocol = protocol,
            action = action,
            outcome = outcome,
            isWrite = isWrite
        )
        _auditLog.update { current -> (listOf(entry) + current).take(60) }
    }

    private fun expireStaleWritesInternal(now: Long): Boolean {
        var changed = false
        writesById.entries.forEach { (id, item) ->
            if (item.status == ApprovalStatus.PENDING && now > item.expiresAtEpochMs) {
                writesById[id] = item.copy(status = ApprovalStatus.EXPIRED)
                changed = true
            }
        }
        return changed
    }

    private fun syncPendingList(persistAsync: Boolean = true) {
        val now = clockMs()
        expireStaleWritesInternal(now)
        val allPending = writesById.values
            .filter { it.status == ApprovalStatus.PENDING }
            .sortedByDescending { it.createdAtEpochMs }
        if (allPending.size > MAX_PENDING_WRITES) {
            allPending.drop(MAX_PENDING_WRITES).forEach { overflow ->
                writesById[overflow.id] = overflow.copy(status = ApprovalStatus.EXPIRED)
            }
        }
        val pending = allPending.take(MAX_PENDING_WRITES)
        // Bound non-pending history in memory so repeated agent calls cannot cause unbounded growth (#258)
        val nonPending = writesById.values
            .filter { it.status != ApprovalStatus.PENDING }
            .sortedByDescending { it.createdAtEpochMs }
        if (nonPending.size > MAX_RETAINED_DECIDED_WRITES) {
            nonPending.drop(MAX_RETAINED_DECIDED_WRITES).forEach { old ->
                writesById.remove(old.id)
            }
        }
        _pendingWrites.value = pending
        if (persistAsync) {
            persistenceScope.launch {
                runCatching { flushPendingWritesToStorage() }
            }
        }
    }

    private fun encodePendingWrites(items: List<PendingAgentWrite>): String {
        if (items.isEmpty()) return ""
        val arr = JSONArray()
        items.take(30).forEach { w ->
            arr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("source", w.source)
                    .put("actionType", w.actionType.name)
                    .put("title", w.title)
                    .put("summary", w.summary)
                    .put("payloadJson", w.payloadJson)
                    .put("createdAtEpochMs", w.createdAtEpochMs)
                    .put("destination", w.destination)
                    .put("scope", w.scope)
                    .put("expiresAtEpochMs", w.expiresAtEpochMs)
                    .put("approvalHash", w.approvalHash)
            )
        }
        return arr.toString()
    }

    private fun decodePendingWrites(raw: String): List<PendingAgentWrite> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val action = runCatching {
                        PendingWriteActionType.valueOf(o.optString("actionType"))
                    }.getOrNull() ?: continue
                    if (id.isBlank()) continue
                    val created = o.optLong("createdAtEpochMs", clockMs())
                    val payload = o.optString("payloadJson", "{}")
                    val destination = o.optString("destination", defaultDestinationFor(action))
                        .ifBlank { defaultDestinationFor(action) }
                    val scope = o.optString("scope", defaultScopeFor(action))
                        .ifBlank { defaultScopeFor(action) }
                    val expiresAt = o.optLong("expiresAtEpochMs", created + approvalTtlMs)
                    val hash = o.optString("approvalHash").trim()
                    val expectedHash = computeApprovalHash(action, destination, payload)
                    // Reject hydrated entries missing or failing approvalHash integrity (#258)
                    if (hash.isBlank() || hash != expectedHash) continue
                    add(
                        PendingAgentWrite(
                            id = id,
                            source = o.optString("source", "AI"),
                            actionType = action,
                            title = o.optString("title", action.label),
                            summary = o.optString("summary", ""),
                            payloadJson = payload,
                            createdAtEpochMs = created,
                            status = ApprovalStatus.PENDING,
                            destination = destination,
                            scope = scope,
                            expiresAtEpochMs = expiresAt,
                            approvalHash = hash
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun executePayload(type: PendingWriteActionType, payloadJson: String): String {
        val json = JSONObject(payloadJson)
        return when (type) {
            PendingWriteActionType.LOG_FOOD -> {
                // Strictly logs food entries only — grocery changes require an explicit ADD_GROCERY_ITEMS approval (#170).
                val itemsArray = json.optJSONArray("items")
                val dateKey = json.optString("dateKey").ifBlank { CoreMetricDomain.todayDateKey() }
                if (itemsArray != null && itemsArray.length() > 0) {
                    var count = 0
                    for (i in 0 until itemsArray.length()) {
                        val obj = itemsArray.getJSONObject(i)
                        insertSingleFood(obj, dateKey)
                        count++
                    }
                    "Logged $count food item(s) to Fuel (${CoreMetricDomain.formatDisplayDate(dateKey)})."
                } else {
                    val name = insertSingleFood(json, dateKey)
                    "Logged $name to Fuel."
                }
            }

            PendingWriteActionType.ADD_GROCERY_ITEMS -> {
                val rawItems = json.optJSONArray("items") ?: json.optJSONArray("groceries")
                    ?: throw IllegalArgumentException("No grocery items provided.")
                val defaultQuantity = json.optString("quantityLabel", "AI Meal Plan").ifBlank { "AI Meal Plan" }
                val sourceLabel = json.optString("sourceLabel", "AI Meal Plan").ifBlank { "AI Meal Plan" }
                var addedCount = 0
                for (i in 0 until rawItems.length()) {
                    val entry = rawItems.opt(i)
                    when (entry) {
                        is JSONObject -> {
                            val name = entry.optString("name").trim()
                            if (name.length >= 2) {
                                repository.addGroceryItem(
                                    name = name,
                                    quantityLabel = entry.optString("quantityLabel", defaultQuantity).ifBlank { defaultQuantity },
                                    aisle = entry.optString("aisle").takeIf { it.isNotBlank() },
                                    sourceLabel = sourceLabel
                                )
                                addedCount++
                            }
                        }
                        is String -> {
                            val name = entry.trim()
                            if (name.length >= 2) {
                                repository.addGroceryItem(
                                    name = name,
                                    quantityLabel = defaultQuantity,
                                    aisle = null,
                                    sourceLabel = sourceLabel
                                )
                                addedCount++
                            }
                        }
                    }
                }
                if (addedCount == 0) {
                    throw IllegalArgumentException("No valid grocery items to add.")
                }
                "Added $addedCount item(s) to Grocery List."
            }

            PendingWriteActionType.EXTERNAL_MCP_TOOL -> {
                val client = externalMcpClient
                    ?: throw IllegalStateException("External MCP client is not configured.")
                val provider = externalServersProvider
                    ?: throw IllegalStateException("External MCP server registry is not configured.")
                val serverId = json.optString("serverId").trim()
                val serverName = json.optString("serverName").trim()
                val expectedEndpointUrl = json.optString("endpointUrl").trim().trimEnd('/')
                val toolName = json.optString("toolName").trim()
                if (toolName.isBlank()) {
                    throw IllegalArgumentException("External MCP tool name is required.")
                }
                val arguments = json.optJSONObject("arguments") ?: JSONObject()
                val servers = provider().filter { it.enabled }
                val server = servers.firstOrNull { serverId.isNotBlank() && it.id == serverId }
                    ?: servers.firstOrNull { serverName.isNotBlank() && it.name.equals(serverName, ignoreCase = true) }
                    ?: throw IllegalStateException("External MCP server '${serverName.ifBlank { serverId }}' is disabled or unavailable.")
                if (expectedEndpointUrl.isNotBlank() &&
                    !server.endpointUrl.trim().trimEnd('/').equals(expectedEndpointUrl, ignoreCase = true)
                ) {
                    throw IllegalStateException(
                        "External MCP server '${server.name}' endpoint changed since approval was requested. Re-request approval to run."
                    )
                }

                val toolOutput = client.callTool(server, toolName, arguments).getOrThrow()
                val preview = toolOutput.trim().replace(Regex("\\s+"), " ").take(240)
                if (preview.isBlank()) {
                    "Ran ${server.name} • $toolName (completed)."
                } else {
                    "Ran ${server.name} • $toolName: $preview"
                }
            }

            PendingWriteActionType.LOG_WATER -> {
                val amountMl = json.optInt("amountMl", 250).coerceIn(50, 5000)
                val dateKey = json.optString("dateKey").ifBlank { CoreMetricDomain.todayDateKey() }
                repository.addHydration(dateKey, amountMl)
                "Added $amountMl mL water."
            }

            PendingWriteActionType.LOG_WORKOUT -> {
                val title = json.optString("title").ifBlank { "AI Logged Workout" }
                val dateKey = json.optString("dateKey").ifBlank { CoreMetricDomain.todayDateKey() }
                val durationMin = json.optInt("durationMinutes", 45).coerceIn(5, 360)
                val notes = json.optString("notes", "")
                val setsArr = json.optJSONArray("sets") ?: JSONArray()
                val sets = buildList {
                    for (i in 0 until setsArr.length()) {
                        val s = setsArr.getJSONObject(i)
                        val exName = s.optString("exerciseName").trim()
                        if (exName.isNotBlank()) {
                            val rpeVal = s.optDouble("rpe", Double.NaN).takeIf { it.isFinite() && it in 1.0..10.0 }
                            add(
                                WorkoutSetEntity(
                                    sessionId = 0L,
                                    exerciseName = exName,
                                    muscleGroup = s.optString("muscleGroup", "Full Body").ifBlank { "Full Body" },
                                    setOrder = i + 1,
                                    weightKg = s.optDouble("weightKg", 0.0).coerceFiniteIn(0.0, 1000.0, 0.0),
                                    reps = s.optInt("reps", 10).coerceIn(1, 500),
                                    rpe = rpeVal,
                                    completed = true,
                                    setType = s.optString("setType", "NORMAL").uppercase()
                                )
                            )
                        }
                    }
                }
                val result = repository.saveWorkout(title, dateKey, durationMin, notes, sets)
                val prNote = if (result.newPrExercises.isNotEmpty()) " (${result.newPrExercises.size} new PR!)" else ""
                "Saved \"$title\" (${sets.size} sets)$prNote."
            }

            PendingWriteActionType.LOG_WEIGHT -> {
                val dateKey = json.optString("dateKey").ifBlank { CoreMetricDomain.todayDateKey() }
                val weightKg = json.optDouble("weightKg", Double.NaN).takeIf { it.isFinite() && it in 20.0..400.0 }
                val bodyFatPct = json.optDouble("bodyFatPct", Double.NaN).takeIf { it.isFinite() && it in 3.0..70.0 }
                val notes = json.optString("notes", "")
                if (weightKg == null && bodyFatPct == null) {
                    throw IllegalArgumentException("Provide a valid weightKg or bodyFatPct.")
                }
                repository.addBiometricLog(
                    BiometricLogEntity(
                        dateKey = dateKey,
                        weightKg = weightKg,
                        bodyFatPct = bodyFatPct,
                        sourceType = "AI_APPROVED",
                        notes = notes
                    )
                )
                "Logged biometric check-in."
            }

            PendingWriteActionType.SAVE_ROUTINE -> {
                val name = json.optString("name").ifBlank { "AI Routine" }
                val splitTag = json.optString("splitTag", "AI Built").ifBlank { "AI Built" }
                val exArr = json.optJSONArray("exercises") ?: JSONArray()
                val specs = buildList {
                    for (i in 0 until exArr.length()) {
                        val e = exArr.getJSONObject(i)
                        val exName = e.optString("name").trim()
                        if (exName.isNotBlank()) {
                            add(
                                RoutineExerciseSpec(
                                    name = exName,
                                    muscleGroup = e.optString("muscleGroup", "Full Body").ifBlank { "Full Body" },
                                    targetSets = e.optInt("targetSets", 3).coerceIn(1, 12)
                                )
                            )
                        }
                    }
                }
                repository.saveRoutine(name, splitTag, specs)
                "Saved routine \"$name\" (${specs.size} exercises)."
            }

            PendingWriteActionType.APPLY_WEEKLY_SPLIT -> {
                val daysArr = json.optJSONArray("days") ?: JSONArray()
                val scheduleMap = mutableMapOf<String, String>()
                val savedRoutineKeys = mutableSetOf<String>()
                var routinesSaved = 0
                for (i in 0 until daysArr.length()) {
                    val d = daysArr.getJSONObject(i)
                    val dayOfWeek = AiActionProposalParser.normalizeDayOfWeekKey(d.optString("dayOfWeek")) ?: continue
                    val isRest = d.optBoolean("isRestDay", false)
                    val routineName = d.optString("routineName").trim()
                    if (isRest || routineName.isBlank() || routineName.equals("Rest", ignoreCase = true)) {
                        scheduleMap[dayOfWeek] = "Rest"
                    } else {
                        scheduleMap[dayOfWeek] = routineName
                        val exArr = d.optJSONArray("exercises") ?: JSONArray()
                        val specs = buildList {
                            for (j in 0 until exArr.length()) {
                                val e = exArr.getJSONObject(j)
                                val exName = e.optString("name").trim()
                                if (exName.isNotBlank()) {
                                    add(
                                        RoutineExerciseSpec(
                                            name = exName,
                                            muscleGroup = e.optString("muscleGroup", "Full Body"),
                                            targetSets = e.optInt("targetSets", 3).coerceIn(1, 10)
                                        )
                                    )
                                }
                            }
                        }
                        val dedupKey = routineName.lowercase()
                        if (specs.isNotEmpty() && savedRoutineKeys.add(dedupKey)) {
                            repository.saveRoutine(
                                name = routineName,
                                splitTag = d.optString("splitTag", "AI Split"),
                                exercises = specs
                            )
                            routinesSaved++
                        }
                    }
                }
                if (scheduleMap.isNotEmpty()) {
                    prefsRepo.setWeeklySplitScheduleJson(WeeklySplitScheduleCodec.encode(scheduleMap))
                }
                "Applied weekly split & saved $routinesSaved routine(s)."
            }
        }
    }

    private suspend fun insertSingleFood(obj: JSONObject, dateKey: String): String {
        val name = obj.optString("name").trim().ifBlank { "AI Logged Food" }
        val slot = MealSlot.fromKey(obj.optString("mealSlot", "LUNCH")).key
        repository.addFoodLog(
            FoodLogEntity(
                dateKey = dateKey,
                mealSlot = slot,
                name = name,
                brand = obj.optString("brand", "AI Estimate"),
                servingGrams = obj.optDouble("servingGrams", 150.0).coerceFiniteIn(1.0, 5000.0, 150.0),
                calories = obj.optDouble("calories", 0.0).coerceFiniteIn(0.0, 6000.0, 0.0),
                proteinG = obj.optDouble("proteinG", 0.0).coerceFiniteIn(0.0, 500.0, 0.0),
                carbsG = obj.optDouble("carbsG", 0.0).coerceFiniteIn(0.0, 800.0, 0.0),
                fatG = obj.optDouble("fatG", 0.0).coerceFiniteIn(0.0, 400.0, 0.0),
                fiberG = obj.optDouble("fiberG", 0.0).coerceFiniteIn(0.0, 200.0, 0.0),
                sugarG = obj.optDouble("sugarG", 0.0).coerceFiniteIn(0.0, 400.0, 0.0),
                sodiumMg = obj.optDouble("sodiumMg", 0.0).coerceFiniteIn(0.0, 15000.0, 0.0)
            )
        )
        return name
    }

    private fun Double.coerceFiniteIn(minVal: Double, maxVal: Double, fallback: Double): Double {
        return if (this.isFinite()) this.coerceIn(minVal, maxVal) else fallback
    }

    companion object {
        const val MAX_PENDING_WRITES = 25
        const val MAX_RETAINED_DECIDED_WRITES = 100

        fun computeApprovalHash(
            actionType: PendingWriteActionType,
            destination: String,
            payloadJson: String
        ): String {
            val input = "${actionType.name}|${destination.trim()}|$payloadJson"
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun defaultDestinationFor(actionType: PendingWriteActionType): String = when (actionType) {
            PendingWriteActionType.EXTERNAL_MCP_TOOL -> "External MCP Server"
            PendingWriteActionType.ADD_GROCERY_ITEMS -> "Rynpace Grocery List (On-Device)"
            else -> PendingAgentWrite.DEFAULT_LOCAL_DESTINATION
        }

        fun defaultScopeFor(actionType: PendingWriteActionType): String = when (actionType) {
            PendingWriteActionType.LOG_FOOD -> "Add meal log entry to Fuel"
            PendingWriteActionType.ADD_GROCERY_ITEMS -> "Add items to Grocery List"
            PendingWriteActionType.EXTERNAL_MCP_TOOL -> "Execute external MCP tool"
            PendingWriteActionType.LOG_WATER -> "Add hydration entry"
            PendingWriteActionType.LOG_WORKOUT -> "Save strength workout session"
            PendingWriteActionType.LOG_WEIGHT -> "Log body metric check-in"
            PendingWriteActionType.SAVE_ROUTINE -> "Save reusable workout routine"
            PendingWriteActionType.APPLY_WEEKLY_SPLIT -> "Update weekly split & routines"
        }
    }
}
