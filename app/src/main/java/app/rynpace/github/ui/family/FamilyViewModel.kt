package app.rynpace.github.ui.family

import app.rynpace.github.ui.components.BoundedUndoQueue
import app.rynpace.github.ui.components.PendingUndoEntry
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.local.FamilyGroupEntity
import app.rynpace.github.data.local.FamilyMemberEntity
import app.rynpace.github.data.local.FamilyShoppingItem
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FamilyUiState(
    val groups: List<FamilyGroupEntity> = emptyList(),
    val activeGroup: FamilyGroupEntity? = null,
    val members: List<FamilyMemberEntity> = emptyList(),
    val mealPlans: List<SharedMealPlanEntity> = emptyList(),
    val workoutGoals: List<SharedWorkoutGoalEntity> = emptyList()
) {
    val activeMemberName: String
        get() = members.firstOrNull { it.isActiveProfile }?.displayName
            ?: members.firstOrNull()?.displayName
            ?: activeGroup?.createdBy
            ?: "Member"
}

sealed interface RemovedPlan {
    data class Meal(val entry: SharedMealPlanEntity) : RemovedPlan
    data class Goal(val entry: SharedWorkoutGoalEntity) : RemovedPlan
}

@OptIn(ExperimentalCoroutinesApi::class)
class FamilyViewModel(
    private val repository: CoreMetricRepository,
    private val savedState: SavedStateHandle? = null,
    deleteUndoWindowMs: Long = BoundedUndoQueue.DEFAULT_UNDO_WINDOW_MS,
    wallClockNowMs: () -> Long = System::currentTimeMillis,
    monotonicNowMs: () -> Long = android.os.SystemClock::elapsedRealtime
) : ViewModel() {
    private val undoQueue = BoundedUndoQueue<RemovedPlan>(
        scope = viewModelScope, windowMs = deleteUndoWindowMs,
        wallClockNowMs = wallClockNowMs, monotonicNowMs = monotonicNowMs
    )
    val pendingUndoDeletions = undoQueue.entries

    fun undoDeletion(token: Long) { viewModelScope.launch { undoDeletionSuspend(token) } }
    fun dismissUndo(token: Long) { viewModelScope.launch { undoQueue.dismiss(token) } }

    suspend fun undoDeletionSuspend(token: Long): Boolean {
        val result = undoQueue.undo(token) { deleted ->
            when (deleted) {
                is RemovedPlan.Meal -> repository.restoreSharedMealPlan(deleted.entry)
                is RemovedPlan.Goal -> repository.restoreSharedWorkoutGoal(deleted.entry)
            }
        }
        if (result.isFailure) _statusMessage.value = "Could not restore this group item."
        return result.getOrNull() != null
    }


    private val localSelection = MutableStateFlow<Long?>(null)
    private val _selectedGroupId = savedState?.getStateFlow<Long?>(KEY_SELECTED_GROUP_ID, null) ?: localSelection
    private fun setGroupId(id: Long?) {
        if (savedState == null) localSelection.value = id else savedState[KEY_SELECTED_GROUP_ID] = id
    }
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val groupsFlow = repository.observeFamilyGroups()

    private val activeGroupFlow = combine(groupsFlow, _selectedGroupId) { groups, chosenId ->
        val selected = groups.firstOrNull { it.id == chosenId }
        if (chosenId != null && selected == null && _selectedGroupId.value == chosenId) {
            setGroupId(null)
        }
        selected ?: groups.firstOrNull()
    }

    private val familyDao = repository.database.familyDao()

    val groceryItems = activeGroupFlow.flatMapLatest { group ->
        if (group == null) flowOf(emptyList()) else familyDao.shopping(group.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val membersFlow = activeGroupFlow.flatMapLatest { group ->
        if (group == null) flowOf(emptyList()) else repository.observeFamilyMembers(group.id)
    }

    private val mealPlansFlow = activeGroupFlow.flatMapLatest { group ->
        if (group == null) flowOf(emptyList()) else repository.observeSharedMealPlans(group.id)
    }

    private val workoutGoalsFlow = activeGroupFlow.flatMapLatest { group ->
        if (group == null) flowOf(emptyList()) else repository.observeSharedWorkoutGoals(group.id)
    }

    val uiState: StateFlow<FamilyUiState> = combine(
        groupsFlow,
        activeGroupFlow,
        membersFlow,
        mealPlansFlow,
        workoutGoalsFlow
    ) { groups, activeGroup, members, mealPlans, workoutGoals ->
        FamilyUiState(
            groups = groups,
            activeGroup = activeGroup,
            members = members.filter { it.groupId == activeGroup?.id },
            mealPlans = mealPlans.filter { it.groupId == activeGroup?.id },
            workoutGoals = workoutGoals.filter { it.groupId == activeGroup?.id }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = FamilyUiState()
    )

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    fun selectGroup(groupId: Long) {
        setGroupId(groupId)
    }

    fun createGroup(groupName: String, creatorName: String) {
        viewModelScope.launch {
            val result = repository.createFamilyGroup(groupName, creatorName)
            result.fold(
                onSuccess = { group ->
                    setGroupId(group.id)
                    _statusMessage.value = "Created \"${group.name}\" (Code: ${group.inviteCode})."
                },
                onFailure = { err ->
                    _statusMessage.value = err.localizedMessage ?: "Could not create family group."
                }
            )
        }
    }

    fun joinGroup(inviteCode: String, memberName: String) {
        viewModelScope.launch {
            val result = repository.joinFamilyByInviteCode(inviteCode, memberName)
            result.fold(
                onSuccess = { group ->
                    setGroupId(group.id)
                    _statusMessage.value = "Joined \"${group.name}\" as $memberName."
                },
                onFailure = { err ->
                    _statusMessage.value = err.localizedMessage ?: "Could not join with invite code."
                }
            )
        }
    }

    fun addMember(displayName: String) {
        val group = uiState.value.activeGroup ?: return
        viewModelScope.launch {
            val result = repository.addFamilyMember(group.id, displayName)
            result.fold(
                onSuccess = { _statusMessage.value = "Added $displayName to ${group.name}." },
                onFailure = { err -> _statusMessage.value = err.localizedMessage ?: "Failed to add member." }
            )
        }
    }

    fun removeMember(member: FamilyMemberEntity) {
        if (uiState.value.activeGroup?.id != member.groupId) return
        viewModelScope.launch {
            val removed = try {
                repository.removeFamilyMember(member.groupId, member.id)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                false
            }
            _statusMessage.value = if (removed) "Removed ${member.displayName}. Plans and goals kept."
                else "Unable to remove this member. Keep one editor and retry."
        }
    }

    fun switchActiveMember(memberId: Long) {
        val group = uiState.value.activeGroup ?: return
        viewModelScope.launch {
            repository.switchActiveFamilyMember(group.id, memberId)
        }
    }

    fun deleteActiveGroup() {
        val group = uiState.value.activeGroup ?: return
        viewModelScope.launch {
            repository.deleteFamilyGroup(group.id)
            setGroupId(null)
            _statusMessage.value = "Removed family group \"${group.name}\"."
        }
    }

    fun saveMealPlan(
        existingId: Long = 0L,
        dayOfWeek: String,
        mealSlot: String,
        title: String,
        description: String,
        calories: Int,
        proteinG: Int,
        carbsG: Int,
        fatG: Int
    ) {
        val group = uiState.value.activeGroup ?: return
        if (existingId > 0 && uiState.value.mealPlans.none { it.id == existingId && it.groupId == group.id }) return
        val editor = uiState.value.activeMemberName
        if (title.isBlank()) {
            _statusMessage.value = "Enter a meal plan title."
            return
        }
        viewModelScope.launch {
            repository.saveSharedMealPlan(
                SharedMealPlanEntity(
                    id = existingId,
                    groupId = group.id,
                    dayOfWeek = dayOfWeek,
                    mealSlot = mealSlot,
                    title = title.trim(),
                    description = description.trim(),
                    calories = calories.coerceAtLeast(0),
                    proteinG = proteinG.coerceAtLeast(0),
                    carbsG = carbsG.coerceAtLeast(0),
                    fatG = fatG.coerceAtLeast(0),
                    updatedByName = editor
                )
            )
            _statusMessage.value = if (existingId == 0L) "Added shared meal plan." else "Updated shared meal plan."
        }
    }

    fun deleteMealPlan(planId: Long) {
        if (uiState.value.mealPlans.none { it.id == planId }) return
        viewModelScope.launch { deleteMealPlanSuspend(planId) }
    }

    suspend fun deleteMealPlanSuspend(planId: Long): PendingUndoEntry<RemovedPlan>? {
        val item = repository.takeAndDeleteSharedMealPlan(planId) ?: return null
        return undoQueue.enqueue(label = item.title, payload = RemovedPlan.Meal(item))
    }

    fun saveWorkoutGoal(
        existingId: Long = 0L,
        title: String,
        category: String,
        targetValue: Double,
        currentValue: Double,
        unit: String,
        assignedToName: String,
        completed: Boolean? = null
    ) {
        viewModelScope.launch {
            saveWorkoutGoalSuspend(
                existingId = existingId,
                title = title,
                category = category,
                targetValue = targetValue,
                currentValue = currentValue,
                unit = unit,
                assignedToName = assignedToName,
                completed = completed
            )
        }
    }

    suspend fun saveWorkoutGoalSuspend(
        existingId: Long = 0L,
        title: String,
        category: String,
        targetValue: Double,
        currentValue: Double,
        unit: String,
        assignedToName: String,
        completed: Boolean? = null,
        groupIdOverride: Long? = null,
        editorNameOverride: String? = null
    ): Boolean {
        val existing = if (existingId > 0L) repository.getSharedWorkoutGoalByIdOnce(existingId) else null
        val targetGroupId = existing?.groupId ?: groupIdOverride ?: uiState.value.activeGroup?.id ?: return false
        if (existingId > 0 && existing == null) return false
        if (groupIdOverride != null && targetGroupId != groupIdOverride) return false
        if (uiState.value.activeGroup?.id?.let { it != targetGroupId } == true) return false
        val editor = editorNameOverride ?: uiState.value.activeMemberName
        if (title.isBlank() || targetValue <= 0.0) {
            _statusMessage.value = "Enter a goal title and target value."
            return false
        }
        val safeCurrent = currentValue.coerceAtLeast(0.0)
        val isDone = resolveWorkoutGoalCompletion(
            existing = existing,
            newTargetValue = targetValue,
            newCurrentValue = safeCurrent,
            explicitCompleted = completed
        )
        repository.saveSharedWorkoutGoal(
            SharedWorkoutGoalEntity(
                id = existingId,
                groupId = targetGroupId,
                title = title.trim(),
                category = category,
                targetValue = targetValue,
                currentValue = safeCurrent,
                unit = unit.trim().ifBlank { "kg" },
                assignedToName = assignedToName.trim().ifBlank { "Everyone" },
                completed = isDone,
                updatedByName = editor
            )
        )
        _statusMessage.value = if (existingId == 0L) "Added shared workout goal." else "Updated shared workout goal."
        return true
    }

    fun incrementWorkoutGoal(goal: SharedWorkoutGoalEntity, delta: Double) {
        val nextValue = (goal.currentValue + delta).coerceAtLeast(0.0)
        saveWorkoutGoal(
            existingId = goal.id,
            title = goal.title,
            category = goal.category,
            targetValue = goal.targetValue,
            currentValue = nextValue,
            unit = goal.unit,
            assignedToName = goal.assignedToName,
            completed = goal.completed || nextValue >= goal.targetValue
        )
    }

    fun toggleGoalCompleted(goal: SharedWorkoutGoalEntity) {
        if (goal.groupId != uiState.value.activeGroup?.id) return
        val nextDone = !goal.completed
        val editor = uiState.value.activeMemberName
        viewModelScope.launch {
            repository.saveSharedWorkoutGoal(
                goal.copy(
                    currentValue = if (nextDone && goal.currentValue < goal.targetValue) {
                        goal.targetValue
                    } else {
                        goal.currentValue
                    },
                    completed = nextDone,
                    updatedByName = editor
                )
            )
            _statusMessage.value = if (nextDone) "Marked goal complete." else "Reopened shared goal."
        }
    }

    fun deleteWorkoutGoal(goalId: Long) {
        if (uiState.value.workoutGoals.none { it.id == goalId }) return
        viewModelScope.launch { deleteWorkoutGoalSuspend(goalId) }
    }

    suspend fun deleteWorkoutGoalSuspend(goalId: Long): PendingUndoEntry<RemovedPlan>? {
        val item = repository.takeAndDeleteSharedWorkoutGoal(goalId) ?: return null
        return undoQueue.enqueue(label = item.title, payload = RemovedPlan.Goal(item))
    }

    fun addGroceryItem(name: String, quantity: String, aisle: String?) {
        val id = uiState.value.activeGroup?.id ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            if (familyDao.getGroupByIdOnce(id) != null) {
                familyDao.addShopping(listOf(FamilyShoppingItem(groupId = id, name = name.trim(),
                    quantityLabel = quantity.trim(), aisle = aisle ?: app.rynpace.github.data.CoreMetricDomain.classifyGroceryAisle(name))))
            }
        }
    }

    fun toggleGroceryItem(id: Long, checked: Boolean) {
        val group = uiState.value.activeGroup?.id ?: return
        viewModelScope.launch { familyDao.checkShopping(group, id, checked) }
    }

    fun deleteGroceryItem(id: Long) {
        val group = uiState.value.activeGroup?.id ?: return
        viewModelScope.launch { familyDao.deleteShopping(group, id) }
    }

    fun clearCheckedGroceries() {
        val group = uiState.value.activeGroup?.id ?: return
        viewModelScope.launch { familyDao.clearShopping(group) }
    }

    fun generateGroceriesFromFamilyPlans(personalCopy: Boolean = false) {
        val current = uiState.value
        val group = current.activeGroup ?: return
        val plans = current.mealPlans.filter { it.groupId == group.id }
        viewModelScope.launch {
            val count = repository.generateGroceriesFromMealPlansAndRecipes(
                specificMealPlans = plans, familyTarget = if (personalCopy) null else group.id
            )
            val destination = if (personalCopy) "your personal list" else group.name
            _statusMessage.value = when {
                count > 0 -> "Added $count item(s) to $destination."
                plans.isNotEmpty() -> "All the ingredients are already on this list."
                else -> "Add a shared meal plan first."
            }
        }
    }

    suspend fun exportActiveGroupPackJson(): Result<String> {
        val group = uiState.value.activeGroup
            ?: return Result.failure(IllegalStateException("Select or create a family group first."))
        return runCatching {
            app.rynpace.github.data.platform.BackupRestoreManager.exportFamilyGroupPackJson(
                repository.database,
                group.id
            )
        }
    }

    fun importFamilyPackJson(jsonString: String) {
        viewModelScope.launch {
            val result = runCatching {
                app.rynpace.github.data.platform.BackupRestoreManager.importFamilyGroupPackJson(
                    repository.database,
                    jsonString
                )
            }
            result.fold(
                onSuccess = { groupName ->
                    _statusMessage.value = "Imported Family Pack \"$groupName\"!"
                },
                onFailure = { err ->
                    _statusMessage.value = err.localizedMessage ?: "Could not import Family Pack JSON."
                }
            )
        }
    }

    companion object {
        internal const val KEY_SELECTED_GROUP_ID = "selected_family_group"
        /**
         * Determines completion state when creating or editing a shared family workout goal (#126):
         * - Explicit completion choice always wins (e.g. manual toggle or reopen).
         * - Metadata-only edits on an existing goal ALWAYS preserve [SharedWorkoutGoalEntity.completed].
         * - A previously completed goal is never accidentally reopened by edits unless explicitly reopened.
         * - Progress/target edits on an unfinished goal auto-complete when [newCurrentValue] >= [newTargetValue].
         */
        fun resolveWorkoutGoalCompletion(
            existing: SharedWorkoutGoalEntity?,
            newTargetValue: Double,
            newCurrentValue: Double,
            explicitCompleted: Boolean?
        ): Boolean {
            if (explicitCompleted != null) return explicitCompleted
            if (existing == null) return newCurrentValue >= newTargetValue
            if (existing.completed) return true
            val progressOrTargetChanged =
                newCurrentValue != existing.currentValue || newTargetValue != existing.targetValue
            return progressOrTargetChanged && newCurrentValue >= newTargetValue
        }

        fun factory(repository: CoreMetricRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                    FamilyViewModel(repository, extras.createSavedStateHandle()) as T

                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return FamilyViewModel(repository) as T
                }
            }
    }
}
