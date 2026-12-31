package app.rynpace.github.ui.family

import app.rynpace.github.ui.confirmRemoval
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.BackupFileKind
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.R
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FamilyGroupEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import androidx.compose.ui.unit.sp
import app.rynpace.github.ui.components.CoreMetricScreenHeader
import app.rynpace.github.ui.components.ObsidianHeroCard
import app.rynpace.github.ui.components.SegmentedSubTabBar
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.data.ExportSafetyPolicy
import app.rynpace.github.ui.theme.OnPlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FamilyScreen(
    viewModel: FamilyViewModel,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    pin: ((Boolean) -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val groceries by viewModel.groceryItems.collectAsStateWithLifecycle()
    val groupKey = state.activeGroup?.id
    var newItem by rememberSaveable(groupKey) { mutableStateOf("") }
    var review by remember { mutableStateOf<PackReview?>(null) }
    var prepared by remember { mutableStateOf<String?>(null) }
    fun previewExport() {
        val group = state.activeGroup ?: return
        scope.launch {
            viewModel.exportActiveGroupPackJson().onSuccess { data ->
                if (viewModel.uiState.value.activeGroup?.id == group.id) {
                    review = withContext(Dispatchers.Default) { inspectPack(data, false) }
                }
            }.onFailure { onShowMessage("Could not prepare a Family Pack.") }
        }
    }

    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember(groupKey) { mutableStateOf(false) }
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Meal Plans, 1 = Goals
    var selectedDayFilter by remember(groupKey) { mutableStateOf("All") }

    var editingMealPlan by remember(groupKey) { mutableStateOf<SharedMealPlanEntity?>(null) }
    var showMealPlanDialog by remember(groupKey) { mutableStateOf(false) }

    var editingGoal by remember(groupKey) { mutableStateOf<SharedWorkoutGoalEntity?>(null) }
    var showGoalDialog by remember(groupKey) { mutableStateOf(false) }
    var showManageGroupDialog by remember(groupKey) { mutableStateOf(false) }

    val exportPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val data = prepared
        prepared = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (data == null) {
            onShowMessage("The preview expired. Review the group again before exporting.")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(data.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot write to selected file")
                }
            }.fold(
                onSuccess = { onShowMessage("Family Pack saved. Share this copy only with intended members.") },
                onFailure = { onShowMessage("Could not write the Family Pack.") }
            )
        }
    }

    val importPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        inspectPack(readPack(it), true)
                    }
                        ?: error("Cannot read selected file")
                }
            }.fold(
                onSuccess = { pack -> review = pack },
                onFailure = { err ->
                    onShowMessage(err.localizedMessage ?: "Could not read selected Family Pack file.")
                }
            )
        }
    }

    LaunchedEffect(statusMsg) {
        statusMsg?.let {
            onShowMessage(it)
            viewModel.consumeStatusMessage()
        }
    }

    review?.let { pack ->
        AlertDialog(
            onDismissRequest = { review = null },
            title = { Text(if (pack.importing) "Import Family Pack?" else "Export Family Pack?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(pack.name, style = MaterialTheme.typography.titleMedium)
                    Text(pack.summary)
                    Text("One unencrypted group copy. Includes names and the local group code. No personal diary, photos or AI keys. Changes do not sync.")
                    if (pack.importing) Text("Import replaces the local group with the same code, including its shopping list.")
                }
            },
            confirmButton = { Button({
                review = null
                if (pack.importing) viewModel.importFamilyPackJson(pack.json)
                else {
                    prepared = pack.json
                    exportPackLauncher.launch(ExportSafetyPolicy.familyPackFilename(pack.name))
                }
            }, Modifier.testTag("family_pack_approve")) { Text(if (pack.importing) "Import copy" else "Choose file") } },
            dismissButton = { TextButton({ review = null }) { Text("Cancel") } }
        )
    }
    val activeGroup = state.activeGroup

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CoreMetricScreenHeader(
            title = "Family",
            subtitle = "Meals & goals",
            onOpenSettings = onOpenSettings,
            modifier = Modifier.widthIn(max = 720.dp)
        )
        app.rynpace.github.ui.components.RecentRemoval(
            viewModel.pendingUndoDeletions.collectAsStateWithLifecycle().value,
            viewModel::undoDeletion, viewModel::dismissUndo
        )

        if (activeGroup != null) {
            SegmentedSubTabBar(
                tabs = listOf("Meal Plans", "Goals", "Shopping"),
                selectedIndex = selectedSubTab,
                onSelect = { selectedSubTab = it },
                modifier = Modifier.widthIn(max = 720.dp)
            )
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Honest local storage indicator (single consolidated header)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.ux_phone_group),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f)
                        )
                        if (pin != null) TextButton({ pin(!pinned) }, Modifier.testTag("family_pin")) {
                            Text(if (pinned) "Unpin" else "Pin tab")
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.local_family_notice),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            if (activeGroup == null) {
                item {
                    FamilyZeroStateCard(
                        onCreateClick = { showCreateGroupDialog = true },
                        onJoinClick = { showJoinGroupDialog = true },
                        onImportPackClick = {
                            importPackLauncher.launch(arrayOf("application/json", "*/*"))
                        }
                    )
                }
            } else {
                // Group Switcher if multiple groups exist
                if (state.groups.size > 1) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.groups, key = { it.id }) { group ->
                                FilterChip(
                                    selected = group.id == activeGroup.id,
                                    onClick = { viewModel.selectGroup(group.id) },
                                    label = { Text(group.name) }
                                )
                            }
                        }
                    }
                }

                // Keep the list in reach on compact phones. Management remains in Meal Plans.
                if (selectedSubTab != 2) item {
                    FamilyGroupHeaderCard(
                        group = activeGroup,
                        members = state.members,
                        onCopyCode = {
                            clipboard.setText(AnnotatedString(activeGroup.inviteCode))
                            onShowMessage("Local code copied.")
                        },
                        onShareCode = {
                            val shareText = "This code only works on the device that created the Rynpace group \"${activeGroup.name}\" with local code ${activeGroup.inviteCode}. For a different phone, ask for an exported Family Pack and import it in Family. Changes do not sync."
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share local group code"))
                        },
                        onExportPackClick = {
                            previewExport()
                        },
                        onImportPackClick = {
                            importPackLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                        onSwitchMember = viewModel::switchActiveMember,
                        onRemove = viewModel::removeMember,
                        onAddMemberClick = { showAddMemberDialog = true },
                        onJoinAnotherClick = { showJoinGroupDialog = true },
                        onCreateAnotherClick = { showCreateGroupDialog = true },
                        onManageGroupClick = { showManageGroupDialog = true }
                    )
                }

                if (selectedSubTab == 0) {
                    // Shared Meal Plans Section
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Shared Meal Plans (${state.mealPlans.size})",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    editingMealPlan = null
                                    showMealPlanDialog = true
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("add_shared_meal_plan_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Plan")
                            }
                        }
                    }

                    // Single-source-of-truth bridge: send family meal ingredients to Fuel → Recipes & Shop
                    if (state.mealPlans.isNotEmpty()) {
                        item {
                            FilledTonalButton(
                                onClick = { viewModel.generateGroceriesFromFamilyPlans(personalCopy = true) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("family_send_to_groceries_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Copy to my personal list")
                            }
                        }
                    }

                    item {
                        val filters = listOf("All") + CoreMetricDomain.daysOfWeek
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(filters) { day ->
                                FilterChip(
                                    selected = selectedDayFilter == day,
                                    onClick = { selectedDayFilter = day },
                                    label = { Text(day) }
                                )
                            }
                        }
                    }

                    val filteredPlans = state.mealPlans.filter {
                        selectedDayFilter == "All" || it.dayOfWeek == selectedDayFilter
                    }
                    if (filteredPlans.isEmpty()) {
                        item {
                            FamilyEmptySectionCard(
                                title = "No shared meal plans yet",
                                subtitle = "Add collaborative meals with calories and macros so every family member can view and update the menu."
                            )
                        }
                    } else {
                        items(filteredPlans, key = { it.id }) { plan ->
                            SharedMealPlanCard(
                                plan = plan,
                                onEdit = {
                                    editingMealPlan = plan
                                    showMealPlanDialog = true
                                },
                                onDelete = confirmRemoval(plan.id, "${plan.title} · ${plan.dayOfWeek}", "Removes this local group plan. Existing grocery items and exported packs will remain.") { viewModel.deleteMealPlan(plan.id) }
                            )
                        }
                    }
                } else if (selectedSubTab == 2) {
                    val rows = groceries.filter { it.groupId == activeGroup.id }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(activeGroup.name + " · " + rows.count { it.checked } + " of " + rows.size + " bought",
                                style = MaterialTheme.typography.titleLarge)
                            Text("Only this group uses this checklist. A Family Pack shares a copy.")
                            TextButton({ selectedSubTab = 0 }) { Text("Members and Family Packs") }
                            Button({ viewModel.generateGroceriesFromFamilyPlans() }, Modifier.fillMaxWidth()
                                .testTag("family_generate"), enabled = state.mealPlans.isNotEmpty()) {
                                Text("Generate from shared meals")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(newItem, { newItem = it.take(120) }, Modifier.weight(1f)
                                    .testTag("family_item"), label = { Text("Shopping item") }, singleLine = true)
                                IconButton({
                                    viewModel.addGroceryItem(newItem, "", null)
                                    newItem = ""
                                }, enabled = newItem.isNotBlank()) { Icon(Icons.Default.Add, "Add shopping item") }
                            }
                        }
                    }
                    items(rows, key = { "shopping_${it.id}" }) { row ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).toggleable(row.checked, role = Role.Checkbox,
                                onValueChange = { viewModel.toggleGroceryItem(row.id, it) }).padding(vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(row.checked, null)
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                                    Text(listOf(row.aisle, row.quantityLabel).filter { it.isNotBlank() }.joinToString(" · "))
                                }
                            }
                            IconButton(confirmRemoval(row.id, row.name, "Remove this item from this group only?") {
                                viewModel.deleteGroceryItem(row.id)
                            }) { Icon(Icons.Default.DeleteOutline, "Remove " + row.name) }
                        }
                    }
                } else {
                    // Shared Workout Goals Section
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Shared Workout Goals (${state.workoutGoals.size})",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    editingGoal = null
                                    showGoalDialog = true
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("add_shared_goal_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Goal")
                            }
                        }
                    }

                    if (state.workoutGoals.isEmpty()) {
                        item {
                            FamilyEmptySectionCard(
                                title = "No shared workout goals yet",
                                subtitle = "Create strength milestones, weekly workout targets, or cardio goals to track progress together."
                            )
                        }
                    } else {
                        items(state.workoutGoals, key = { it.id }) { goal ->
                            SharedWorkoutGoalCard(
                                goal = goal,
                                onIncrement = { step -> viewModel.incrementWorkoutGoal(goal, step) },
                                onToggleComplete = { viewModel.toggleGoalCompleted(goal) },
                                onEdit = {
                                    editingGoal = goal
                                    showGoalDialog = true
                                },
                                onDelete = confirmRemoval(goal.id, "goal ${goal.title}", "This removes the goal and its progress from this group.") { viewModel.deleteWorkoutGoal(goal.id) }
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showCreateGroupDialog) {
        CreateFamilyDialog(
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { groupName, creatorName ->
                viewModel.createGroup(groupName, creatorName)
                showCreateGroupDialog = false
            }
        )
    }

    if (showJoinGroupDialog) {
        JoinFamilyDialog(
            onDismiss = { showJoinGroupDialog = false },
            onJoin = { code, memberName ->
                viewModel.joinGroup(code, memberName)
                showJoinGroupDialog = false
            }
        )
    }

    if (showAddMemberDialog) {
        AddFamilyMemberDialog(
            onDismiss = { showAddMemberDialog = false },
            onAdd = { name ->
                viewModel.addMember(name)
                showAddMemberDialog = false
            }
        )
    }

    if (showMealPlanDialog) {
        EditMealPlanDialog(
            existing = editingMealPlan,
            onDismiss = { showMealPlanDialog = false },
            onSave = { day, slot, title, desc, kcal, p, c, f ->
                viewModel.saveMealPlan(
                    existingId = editingMealPlan?.id ?: 0L,
                    dayOfWeek = day,
                    mealSlot = slot,
                    title = title,
                    description = desc,
                    calories = kcal,
                    proteinG = p,
                    carbsG = c,
                    fatG = f
                )
                showMealPlanDialog = false
            }
        )
    }

    if (showGoalDialog) {
        EditWorkoutGoalDialog(
            existing = editingGoal,
            memberNames = listOf("Everyone") + state.members.map { it.displayName },
            onDismiss = { showGoalDialog = false },
            onSave = { title, cat, target, current, unit, assignee, explicitCompleted ->
                viewModel.saveWorkoutGoal(
                    existingId = editingGoal?.id ?: 0L,
                    title = title,
                    category = cat,
                    targetValue = target,
                    currentValue = current,
                    unit = unit,
                    assignedToName = assignee,
                    completed = explicitCompleted
                )
                showGoalDialog = false
            }
        )
    }

    if (showManageGroupDialog && activeGroup != null) {
        val remainingGroupsCount = (state.groups.size - 1).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { showManageGroupDialog = false },
            modifier = Modifier.testTag("family_manage_group_dialog"),
            title = {
                Text("Manage Local Group")
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = activeGroup.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("family_delete_group_name")
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Records removed if deleted:",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "• ${state.members.size} member profile(s)",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("family_delete_members_count")
                            )
                            Text(
                                text = "• ${state.mealPlans.size} shared meal plan(s)",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("family_delete_plans_count")
                            )
                            Text(
                                text = "• ${state.workoutGoals.size} shared workout goal(s)",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("family_delete_goals_count")
                            )
                        }
                    }
                    Text(
                        text = "Local scope: deleting this group removes only \"${activeGroup.name}\" and its dependent plans, shopping list and goals on this device. Other local groups (${remainingGroupsCount}) and your personal workout or food logs are untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            previewExport()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("family_delete_export_first_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Family Pack Before Deleting")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteActiveGroup()
                        showManageGroupDialog = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("confirm_delete_family_group_button")
                ) {
                    Text("Delete Group")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showManageGroupDialog = false },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cancel_delete_family_group_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
internal fun FamilyZeroStateCard(
    onCreateClick: () -> Unit,
    onJoinClick: () -> Unit,
    onImportPackClick: () -> Unit
) {
    ObsidianHeroCard(glowAccent = PlasmaMagenta, secondaryGlow = PlasmaIce) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(PlasmaMagenta.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Groups,
                    contentDescription = "Family Sharing",
                    tint = PlasmaMagenta,
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = "Family groups",
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.3.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = PlasmaMagenta
            )
            Text(
                text = "Start a Shared Family Space",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = HeroTextPrimary
            )
            Text(
                text = "Create a group or import a Family Pack (.json) from Google Drive, iCloud, or another phone to share meal plans and workout goals privately.",
                style = MaterialTheme.typography.bodySmall,
                color = HeroTextSecondary
            )
            Surface(
                onClick = onCreateClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("create_family_button"),
                shape = RoundedCornerShape(16.dp),
                color = PlasmaMagenta
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.GroupAdd, contentDescription = null, tint = OnPlasmaMagenta, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.create_family),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = OnPlasmaMagenta
                    )
                }
            }
            Surface(
                onClick = onImportPackClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("import_family_pack_zero_button"),
                shape = RoundedCornerShape(16.dp),
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, HeroBorderRim)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, tint = HeroTextPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Import Family Pack (.json)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = HeroTextPrimary
                    )
                }
            }
            OutlinedButton(
                onClick = onJoinClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("join_family_button"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, HeroBorderRim),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(stringResource(R.string.ux_local_code), color = HeroTextPrimary)
            }
        }
    }
}

@Composable
internal fun FamilyGroupHeaderCard(
    group: FamilyGroupEntity,
    members: List<app.rynpace.github.data.local.FamilyMemberEntity>,
    onCopyCode: () -> Unit,
    onShareCode: () -> Unit,
    onExportPackClick: () -> Unit,
    onImportPackClick: () -> Unit,
    onSwitchMember: (Long) -> Unit,
    onRemove: (app.rynpace.github.data.local.FamilyMemberEntity) -> Unit,
    onAddMemberClick: () -> Unit,
    onJoinAnotherClick: () -> Unit,
    onCreateAnotherClick: () -> Unit,
    onManageGroupClick: () -> Unit
) {
    var removing by remember(group.id) { mutableStateOf<Long?>(null) }
    members.firstOrNull { it.id == removing }?.let { member ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${member.displayName} from ${group.name}?") },
            text = {
                Text("This removes the editor from this device’s group. Plans, author names and existing goal assignments stay unchanged. You can edit assignments separately. Another editor takes over if needed.")
            },
            confirmButton = {
                TextButton(enabled = members.size > 1, onClick = {
                    if (removing == member.id) {
                        removing = null
                        onRemove(member)
                    }
                }) { Text("Remove member") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        val stackLargeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.35f
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val codeBadge: @Composable () -> Unit = {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                    ) {
                        Text(
                            text = group.inviteCode,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        IconButton(onClick = onCopyCode) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy local code for this device",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            if (stackLargeText) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${members.size} member(s) • Local to this device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    codeBadge()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = group.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${members.size} member(s) • Local to this device",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    codeBadge()
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Codes work only on this device. For another phone, choose Export Pack, share the JSON privately, then select Import Pack in Family on that phone. This is a snapshot. Changes do not sync.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("family_transfer_help")
                )
                Text(
                    text = "Choose who edits this group. Your personal diary stays the same.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    members.forEach { member ->
                        val active = member.isActiveProfile
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable(role = Role.RadioButton) { onSwitchMember(member.id) }
                                        .padding(start = 14.dp, end = if (members.size > 1) 6.dp else 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = member.displayName,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (members.size > 1) {
                                    IconButton(
                                        onClick = { removing = member.id },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("remove_member_${member.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove ${member.displayName}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onAddMemberClick,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add member")
                    }
                }
            }

            if (stackLargeText) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onExportPackClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("export_family_pack_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Pack")
                    }
                    OutlinedButton(
                        onClick = onImportPackClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("import_family_pack_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import Pack")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onExportPackClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_family_pack_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Pack")
                    }
                    OutlinedButton(
                        onClick = onImportPackClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("import_family_pack_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import Pack")
                    }
                }
            }

            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onShareCode,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share local code")
                }
                OutlinedButton(
                    onClick = onJoinAnotherClick,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Use local code")
                }
                OutlinedButton(
                    onClick = onCreateAnotherClick,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("New")
                }
            }

            OutlinedButton(
                onClick = onManageGroupClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("manage_family_group_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Manage / Delete Local Group",
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
internal fun SharedMealPlanCard(
    plan: SharedMealPlanEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${plan.dayOfWeek} • ${MealSlot.fromKey(plan.mealSlot).label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit meal plan", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete meal plan", modifier = Modifier.size(18.dp))
                }
            }
            Text(
                text = plan.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (plan.description.isNotBlank()) {
                Text(
                    text = plan.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val extendedColors = app.rynpace.github.ui.theme.RynpaceTheme.colors
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("${plan.calories} kcal", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("P ${plan.proteinG}g", style = MaterialTheme.typography.labelMedium, color = extendedColors.proteinInk)
                Text("C ${plan.carbsG}g", style = MaterialTheme.typography.labelMedium, color = extendedColors.carbsInk)
                Text("F ${plan.fatG}g", style = MaterialTheme.typography.labelMedium, color = extendedColors.fatInk)
            }
            Text(
                text = "Last edited by ${plan.updatedByName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SharedWorkoutGoalCard(
    goal: SharedWorkoutGoalEntity,
    onIncrement: (Double) -> Unit,
    onToggleComplete: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val extendedColors = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val progress = (goal.currentValue / goal.targetValue.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
    val step = when {
        goal.unit.equals("kg", ignoreCase = true) -> 2.5
        goal.unit.equals("lb", ignoreCase = true) -> 5.0
        goal.unit.equals("km", ignoreCase = true) -> 1.0
        goal.unit.equals("mi", ignoreCase = true) -> 1.0
        else -> 1.0
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (goal.completed) extendedColors.proteinInk.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleComplete) {
                    Icon(
                        imageVector = if (goal.completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = if (goal.completed) "Mark incomplete" else "Mark complete",
                        tint = if (goal.completed) extendedColors.proteinInk else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = goal.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${goal.category} • For ${goal.assignedToName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit goal", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete goal", modifier = Modifier.size(18.dp))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f / %.1f %s", goal.currentValue, goal.targetValue, goal.unit),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (goal.completed) extendedColors.proteinInk else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (goal.completed) extendedColors.proteinInk else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    drawStopIndicator = {}
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Updated by ${goal.updatedByName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                FilledTonalButton(
                    onClick = { onIncrement(step) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("+${if (step % 1.0 == 0.0) step.toInt() else step} ${goal.unit}")
                }
            }
        }
    }
}

@Composable
private fun FamilyEmptySectionCard(title: String, subtitle: String) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CreateFamilyDialog(
    onDismiss: () -> Unit,
    onCreate: (groupName: String, creatorName: String) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    var creatorName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Family Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name (e.g. Patel Family)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = creatorName,
                    onValueChange = { creatorName = it },
                    label = { Text("Your Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(groupName, creatorName) },
                enabled = groupName.isNotBlank() && creatorName.isNotBlank()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun JoinFamilyDialog(
    onDismiss: () -> Unit,
    onJoin: (inviteCode: String, memberName: String) -> Unit
) {
    var code by remember { mutableStateOf("") }
    var memberName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join a group on this device") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("A local code only finds groups already on this phone. On a different phone, ask the owner to export a Family Pack, then use Import Family Pack. Each phone keeps its own copy.")
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase().take(8) },
                    label = { Text("6-character local code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = memberName,
                    onValueChange = { memberName = it },
                    label = { Text("Your Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onJoin(code, memberName) },
                enabled = code.trim().length >= 4 && memberName.isNotBlank()
            ) {
                Text("Join Group")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddFamilyMemberDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Family Member") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Member Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onAdd(name) }, enabled = name.isNotBlank()) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditMealPlanDialog(
    existing: SharedMealPlanEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int, Int, Int, Int) -> Unit
) {
    var day by remember { mutableStateOf(existing?.dayOfWeek ?: "Mon") }
    var slot by remember { mutableStateOf(existing?.mealSlot ?: MealSlot.DINNER.key) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var desc by remember { mutableStateOf(existing?.description ?: "") }
    var kcal by remember { mutableStateOf(existing?.calories?.takeIf { it > 0 }?.toString() ?: "") }
    var protein by remember { mutableStateOf(existing?.proteinG?.takeIf { it > 0 }?.toString() ?: "") }
    var carbs by remember { mutableStateOf(existing?.carbsG?.takeIf { it > 0 }?.toString() ?: "") }
    var fat by remember { mutableStateOf(existing?.fatG?.takeIf { it > 0 }?.toString() ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Shared Meal Plan" else "Edit Shared Meal Plan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CoreMetricDomain.daysOfWeek) { d ->
                        FilterChip(selected = day == d, onClick = { day = d }, label = { Text(d) })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MealSlot.entries) { s ->
                        FilterChip(selected = slot == s.key, onClick = { slot = s.key }, label = { Text(s.label) })
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Meal Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Ingredients / Prep Notes (g)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = kcal,
                        onValueChange = { kcal = it.filter { ch -> ch.isDigit() } },
                        label = { Text("kcal") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = protein,
                        onValueChange = { protein = it.filter { ch -> ch.isDigit() } },
                        label = { Text("P (g)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = carbs,
                        onValueChange = { carbs = it.filter { ch -> ch.isDigit() } },
                        label = { Text("C (g)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fat,
                        onValueChange = { fat = it.filter { ch -> ch.isDigit() } },
                        label = { Text("F (g)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = protein.toIntOrNull() ?: 0
                    val c = carbs.toIntOrNull() ?: 0
                    val f = fat.toIntOrNull() ?: 0
                    val k = kcal.toIntOrNull() ?: (p * 4 + c * 4 + f * 9)
                    onSave(day, slot, title, desc, k, p, c, f)
                },
                enabled = title.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditWorkoutGoalDialog(
    existing: SharedWorkoutGoalEntity?,
    memberNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (String, String, Double, Double, String, String, Boolean?) -> Unit
) {
    var title by remember(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var category by remember(existing?.id) { mutableStateOf(existing?.category ?: "STRENGTH") }
    var target by remember(existing?.id) { mutableStateOf(existing?.targetValue?.toString() ?: "100") }
    var current by remember(existing?.id) { mutableStateOf(existing?.currentValue?.toString() ?: "0") }
    var unit by remember(existing?.id) { mutableStateOf(existing?.unit ?: "kg") }
    var assignee by remember(existing?.id) { mutableStateOf(existing?.assignedToName ?: "Everyone") }
    var completed by remember(existing?.id) { mutableStateOf(existing?.completed ?: false) }
    var completedExplicitlyChanged by remember(existing?.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Shared Workout Goal" else "Edit Workout Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Goal (e.g. Squat 100 kg or 4 Workouts/wk)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_goal_title_input")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CoreMetricDomain.goalCategories) { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it },
                        label = { Text("Current") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_goal_current_input")
                    )
                    OutlinedTextField(
                        value = target,
                        onValueChange = { target = it },
                        label = { Text("Target") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("edit_goal_target_input")
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f)
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(memberNames.distinct()) { member ->
                        FilterChip(selected = assignee == member, onClick = { assignee = member }, label = { Text(member) })
                    }
                }
                if (existing != null) {
                    FilterChip(
                        selected = completed,
                        onClick = {
                            completed = !completed
                            completedExplicitlyChanged = true
                        },
                        label = { Text(if (completed) "Status: Completed (tap to reopen)" else "Status: In Progress (tap to complete)") },
                        modifier = Modifier.testTag("edit_goal_completed_toggle")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        title,
                        category,
                        target.replace(",", ".").toDoubleOrNull() ?: 1.0,
                        current.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        unit,
                        assignee,
                        if (completedExplicitlyChanged) completed else null
                    )
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_workout_goal_button")
            ) {
                Text("Save Goal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

internal data class PackReview(val name: String, val summary: String, val json: String, val importing: Boolean)

internal fun readPack(reader: java.io.Reader): String {
    val result = StringBuilder()
    val buffer = CharArray(8192)
    while (true) {
        val n = reader.read(buffer)
        if (n == -1) return result.toString()
        require(result.length + n <= 8 * 1024 * 1024) { "Family Pack exceeds the 8 million character limit." }
        result.append(buffer, 0, n)
    }
}

internal fun inspectPack(json: String, importing: Boolean): PackReview {
    require(BackupRestoreManager.inspectBackupJson(json).kind == BackupFileKind.FAMILY_PACK) {
        "Choose a valid Family Pack. For personal backups use Profile."
    }
    val group = org.json.JSONObject(json).getJSONObject("familyGroup")
    fun count(key: String) = group.optJSONArray(key)?.length() ?: 0
    return PackReview(group.getString("name"),
        "${count("members")} members · ${count("mealPlans")} meals · ${count("workoutGoals")} goals · ${count("shopping")} shopping items",
        json, importing)
}
