package app.rynpace.github.ui.progress

import app.rynpace.github.ui.confirmRemoval
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.util.Base64
import coil.compose.AsyncImage
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.ai.MealPhotoPreparer
import app.rynpace.github.data.local.ProgressPhotoEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.theme.ProteinEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

internal fun isProgressPhotoViewable(context: Context, photo: ProgressPhotoEntity): Boolean {
    if (photo.filePath.isBlank()) return false
    if (!BackupRestoreManager.isManagedProgressPhotoPath(context, photo.filePath)) return false
    val file = File(photo.filePath)
    return file.isFile && file.length() > 0L
}

@Composable
fun ProgressPhotosCard(
    photos: List<ProgressPhotoEntity>,
    latestWeightKg: Double?,
    weightUnit: WeightUnit,
    onPhotoAdded: (filePath: String, pose: String, weightKg: Double?, note: String) -> Unit,
    onDeletePhoto: (ProgressPhotoEntity) -> Unit,
    onShowMessage: (String) -> Unit,
    onReplacePhoto: (ProgressPhotoEntity, String) -> Unit = { _, _ -> },
    locked: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var replacingPhotoTarget by rememberSaveable { mutableStateOf<Long?>(null) }
    var showCompareDialog by rememberSaveable(locked) { mutableStateOf(false) }
    var selectedPhotoId by rememberSaveable(locked) { mutableStateOf<Long?>(null) }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    copyPhotoToPrivateStorage(context, uri)
                }
                if (savedPath != null) {
                    pendingPhotoPath = savedPath
                } else {
                    onShowMessage("Could not save selected photo.")
                }
            }
        }
    }

    val replacePhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val target = photos.firstOrNull { it.id == replacingPhotoTarget }
        replacingPhotoTarget = null
        if (uri != null && target != null) {
            scope.launch {
                val savedPath = withContext(Dispatchers.IO) {
                    copyPhotoToPrivateStorage(context, uri)
                }
                if (savedPath != null) {
                    onReplacePhoto(target, savedPath)
                } else {
                    onShowMessage("Could not save replacement photo.")
                }
            }
        }
    }

    // The system picker may stop the activity. Keep its result handlers registered
    // while requiring a fresh vault unlock before displaying any image or metadata.
    if (locked) return

    val viewablePhotos = remember(photos) {
        photos.filter { isProgressPhotoViewable(context, it) }
    }
    val unavailableCount = photos.size - viewablePhotos.size
    val inspectedPhoto = remember(photos, selectedPhotoId) {
        selectedPhotoId?.let { id -> photos.firstOrNull { it.id == id } }
    }

    LaunchedEffect(viewablePhotos.size) {
        if (showCompareDialog && viewablePhotos.size < 2) {
            showCompareDialog = false
        }
    }
    LaunchedEffect(photos, selectedPhotoId) {
        if (selectedPhotoId != null && photos.none { it.id == selectedPhotoId }) {
            selectedPhotoId = null
        }
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Progress Photos",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Private on-device journal & Before/After compare",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Button(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_progress_photo_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }

            if (photos.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "Add private progress photos using Android's zero-permission Photo Picker to track visual transformation alongside your body measurements.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                if (unavailableCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "$unavailableCount photo ${if (unavailableCount == 1) "entry is" else "entries are"} missing image data from backup. Tap Replace to re-attach or delete.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("unavailable_photos_notice")
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(photos, key = { it.id }) { photo ->
                        val isViewable = isProgressPhotoViewable(context, photo)
                        val dateLabel = CoreMetricDomain.shortDateLabel(photo.dateKey)
                        Card(
                            modifier = Modifier
                                .width(140.dp)
                                .testTag("progress_photo_card_${photo.id}"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.85f)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = "Inspect ${photo.pose} photo from $dateLabel"
                                        ) { selectedPhotoId = photo.id }
                                        .testTag("progress_photo_open_${photo.id}")
                                ) {
                                    if (isViewable) {
                                        AsyncImage(
                                            model = File(photo.filePath),
                                            contentDescription = "Progress photo ${photo.pose} $dateLabel",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(8.dp)
                                                .testTag("unavailable_photo_placeholder_${photo.id}"),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.BrokenImage,
                                                contentDescription = progressPhotoDescription("Progress", photo, available = false),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(28.dp)
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "Photo unavailable",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            OutlinedButton(
                                                onClick = {
                                                    replacingPhotoTarget = photo.id
                                                    replacePhotoPickerLauncher.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                    )
                                                },
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("replace_photo_btn_${photo.id}"),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                            ) {
                                                Text("Replace", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color.Black.copy(alpha = 0.58f),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp)
                                    ) {
                                        Text(
                                            text = photo.pose,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = confirmRemoval(photo.id, "${photo.pose} photo · ${photo.dateKey}",
                                            "The entry, its note and any unshared app-owned photo file will be removed. External originals stay unchanged.") {
                                            if (selectedPhotoId == photo.id) selectedPhotoId = null
                                            onDeletePhoto(photo)
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .testTag("delete_progress_photo_${photo.id}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Delete ${photo.pose} photo from $dateLabel",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = "View details for ${photo.pose} photo from $dateLabel"
                                        ) { selectedPhotoId = photo.id }
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = dateLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    photo.weightKg?.let { kg ->
                                        Text(
                                            text = UnitFormatters.formatWeight(kg, weightUnit),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (photo.note.isNotBlank()) {
                                        Text(
                                            text = photo.note,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (viewablePhotos.size >= 2) {
                    FilledTonalButton(
                        onClick = { showCompareDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("compare_progress_photos_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Compare, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Side-by-Side Before & After Compare")
                    }
                }
            }
        }
    }

    pendingPhotoPath?.let { path ->
        TagProgressPhotoDialog(
            filePath = path,
            defaultWeightKg = latestWeightKg,
            weightUnit = weightUnit,
            onDismiss = {
                if (BackupRestoreManager.isManagedProgressPhotoPath(context, path)) {
                    runCatching { File(path).delete() }
                }
                pendingPhotoPath = null
            },
            onSave = { pose, weightKg, note ->
                onPhotoAdded(path, pose, weightKg, note)
                pendingPhotoPath = null
            }
        )
    }

    inspectedPhoto?.let { photo ->
        ProgressPhotoDetailDialog(
            photo = photo,
            isViewable = isProgressPhotoViewable(context, photo),
            weightUnit = weightUnit,
            onReplace = {
                replacingPhotoTarget = photo.id
                replacePhotoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDelete = {
                selectedPhotoId = null
                onDeletePhoto(photo)
            },
            onDismiss = { selectedPhotoId = null }
        )
    }

    if (showCompareDialog && viewablePhotos.size >= 2) {
        CompareProgressPhotosDialog(
            photos = viewablePhotos,
            weightUnit = weightUnit,
            onDismiss = { showCompareDialog = false }
        )
    }
}

@Composable
private fun ProgressPhotoDetailDialog(
    photo: ProgressPhotoEntity,
    isViewable: Boolean,
    weightUnit: WeightUnit,
    onReplace: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val dateLabel = CoreMetricDomain.shortDateLabel(photo.dateKey)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("progress_photo_detail_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${photo.pose} Pose • $dateLabel")
                photo.weightKg?.let { kg ->
                    Text(
                        text = UnitFormatters.formatWeight(kg, weightUnit),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isViewable) {
                    AsyncImage(
                        model = File(photo.filePath),
                        contentDescription = "Enlarged ${photo.pose} progress photo from $dateLabel",
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.82f)
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("photo_detail_image"),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.BrokenImage,
                                contentDescription = progressPhotoDescription("Progress", photo, available = false),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Image file is unavailable on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onReplace,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Replace Photo")
                            }
                        }
                    }
                }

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
                            text = "Saved Note",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = photo.note.ifBlank { "No note saved for this photo." },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (photo.note.isNotBlank()) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("photo_detail_note_text")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("photo_detail_close_button")
            ) {
                Text("Close")
            }
        },
        dismissButton = {
            TextButton(
                onClick = confirmRemoval(photo.id, "${photo.pose} photo · ${photo.dateKey}",
                    "The entry, its note and any unshared app-owned photo file will be removed. External originals stay unchanged.", onDelete),
                modifier = Modifier.testTag("photo_detail_delete_button")
            ) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    )
}

@Composable
private fun TagProgressPhotoDialog(
    filePath: String,
    defaultWeightKg: Double?,
    weightUnit: WeightUnit,
    onDismiss: () -> Unit,
    onSave: (pose: String, weightKg: Double?, note: String) -> Unit
) {
    var pose by remember { mutableStateOf("Front") }
    var weight by remember {
        mutableStateOf(
            defaultWeightKg?.let {
                String.format(Locale.US, "%.1f", UnitFormatters.kgToDisplay(it, weightUnit))
            } ?: ""
        )
    }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Progress Photo") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AsyncImage(
                    model = File(filePath),
                    contentDescription = "Selected progress photo preview",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Front", "Side", "Back").forEach { option ->
                        FilterChip(selected = pose == option, onClick = { pose = option }, label = { Text(option) })
                    }
                }
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it },
                    label = { Text("Current Weight (${weightUnit.label}, optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val weightKg = weight.replace(",", ".").toDoubleOrNull()
                        ?.let { UnitFormatters.displayToKg(it, weightUnit) }
                    onSave(pose, weightKg, note)
                }
            ) {
                Text("Save Photo")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

internal fun progressPhotoDescription(side: String, photo: ProgressPhotoEntity, available: Boolean = true): String {
    val pose = photo.pose.trim().ifBlank { "pose unknown" }
    val date = runCatching { java.time.LocalDate.parse(photo.dateKey).toString() }.getOrDefault("date unknown")
    val status = if (available) "" else ", image unavailable"
    return "$side photo, $pose, $date$status"
}

@Composable
private fun CompareProgressPhotosDialog(
    photos: List<ProgressPhotoEntity>,
    weightUnit: WeightUnit,
    onDismiss: () -> Unit
) {
    var poseFilter by remember { mutableStateOf("All") }
    var useWipeSlider by remember { mutableStateOf(false) }
    var wipeFraction by remember { mutableFloatStateOf(0.5f) }

    // Exact pose filtering: never silently substitute photos from other poses
    val filteredChronological = remember(photos, poseFilter) {
        val base = if (poseFilter == "All") {
            photos
        } else {
            photos.filter { it.pose.equals(poseFilter, ignoreCase = true) }
        }
        base.sortedBy { it.createdAtEpochMs }
    }

    var selection by remember(poseFilter) { mutableStateOf<Pair<Long, Long>?>(null) }
    // Resolve both sides together. Keep the surviving photo when Room removes its partner.
    val savedBefore = filteredChronological.find { it.id == selection?.first }
    val savedAfter = filteredChronological.find { it.id == selection?.second }
    val before = savedBefore ?: filteredChronological.firstOrNull { it.id != savedAfter?.id }
    val after = savedAfter ?: filteredChronological.lastOrNull { it.id != before?.id }
    LaunchedEffect(before?.id, after?.id) {
        selection = if (before != null && after != null) before.id to after.id else null
    }

    fun cycle(changeBefore: Boolean) {
        if (before == null || after == null) return
        val current = if (changeBefore) before else after
        val other = if (changeBefore) after else before
        val start = filteredChronological.indexOf(current)
        val count = filteredChronological.size
        // With just two photos, swap sides instead of comparing a photo to itself.
        val next = (1 until count).firstOrNull { filteredChronological[(start + it) % count].id != other.id }
        selection = if (next == null) {
            after.id to before.id
        } else {
            val id = filteredChronological[(start + next) % count].id
            if (changeBefore) id to after.id else before.id to id
        }
    }

    val weightDeltaDisplay = if (before?.weightKg != null && after?.weightKg != null) {
        UnitFormatters.kgToDisplay(after.weightKg - before.weightKg, weightUnit)
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("compare_progress_photos_dialog"),
        title = { Text("Before & After Comparison") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Compare mode toggle
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useWipeSlider,
                        onClick = { useWipeSlider = false },
                        label = { Text("Side-by-Side") }
                    )
                    FilterChip(
                        selected = useWipeSlider,
                        onClick = { useWipeSlider = true },
                        label = { Text("Drag Slider") }
                    )
                }

                // Pose filter chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("All", "Front", "Side", "Back")) { pose ->
                        FilterChip(
                            selected = poseFilter == pose,
                            onClick = { poseFilter = pose },
                            label = { Text(pose) },
                            modifier = Modifier.testTag("photo_compare_pose_${pose.lowercase()}")
                        )
                    }
                }

                if (before == null || after == null) {
                    val needed = (2 - filteredChronological.size).coerceAtLeast(1)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_compare_shortfall_notice")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (poseFilter == "All") {
                                    "Add $needed more viewable ${if (needed == 1) "photo" else "photos"} to compare."
                                } else {
                                    "Need $needed more $poseFilter ${if (needed == 1) "photo" else "photos"} to compare $poseFilter pose (${filteredChronological.size} logged)."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (poseFilter != "All" && photos.size >= 2) {
                                OutlinedButton(
                                    onClick = { poseFilter = "All" },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("photo_compare_switch_all_poses_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Switch to All Poses (${photos.size})")
                                }
                            }
                        }
                    }
                } else if (!useWipeSlider) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CompareColumn(
                            badge = "BEFORE",
                            photo = before,
                            weightUnit = weightUnit,
                            onCycle = {
                                cycle(changeBefore = true)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("photo_compare_before_col")
                        )
                        CompareColumn(
                            badge = "AFTER",
                            photo = after,
                            weightUnit = weightUnit,
                            onCycle = {
                                cycle(changeBefore = false)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("photo_compare_after_col")
                        )
                    }
                } else {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.85f)
                            .clip(RoundedCornerShape(16.dp))
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    if (size.width > 0) {
                                        wipeFraction = (change.position.x / size.width.toFloat()).coerceIn(0.05f, 0.95f)
                                    }
                                }
                            }
                    ) {
                        val widthDp = maxWidth
                        // Bottom layer: AFTER
                        AsyncImage(
                            model = File(after.filePath),
                            contentDescription = progressPhotoDescription("After", after),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        // Top layer: BEFORE clipped horizontally by wipeFraction
                        AsyncImage(
                            model = File(before.filePath),
                            contentDescription = progressPhotoDescription("Before", before),
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    clipRect(right = size.width * wipeFraction) {
                                        this@drawWithContent.drawContent()
                                    }
                                },
                            contentScale = ContentScale.Crop
                        )
                        // Crisp vertical divider line
                        Box(
                            modifier = Modifier
                                .offset { androidx.compose.ui.unit.IntOffset((widthDp * wipeFraction - 1.5.dp).roundToPx(), 0) }
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(Color.White)
                        )
                        // Drag handle circle
                        Surface(
                            shape = CircleShape,
                            color = Color.White,
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .offset { androidx.compose.ui.unit.IntOffset((widthDp * wipeFraction - 16.dp).roundToPx(), 0) }
                                .size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Compare,
                                    contentDescription = "Drag to compare",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.6f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "BEFORE • ${CoreMetricDomain.shortDateLabel(before.dateKey)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.6f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "AFTER • ${CoreMetricDomain.shortDateLabel(after.dateKey)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Slider(
                        value = wipeFraction,
                        onValueChange = { wipeFraction = it },
                        valueRange = 0.05f..0.95f,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = {
                            cycle(changeBefore = true)
                        }) {
                            Text("Switch Before")
                        }
                        TextButton(onClick = {
                            cycle(changeBefore = false)
                        }) {
                            Text("Switch After")
                        }
                    }
                }

                weightDeltaDisplay?.let { delta ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ProteinEmerald.copy(alpha = 0.12f)
                    ) {
                        val sign = if (delta > 0) "+" else ""
                        Text(
                            text = String.format(Locale.US, "Weight change: %s%.1f %s", sign, delta, weightUnit.label),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = ProteinEmerald,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun CompareColumn(
    badge: String,
    photo: ProgressPhotoEntity,
    weightUnit: WeightUnit,
    onCycle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(badge, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        AsyncImage(
            model = File(photo.filePath),
            contentDescription = progressPhotoDescription(badge.lowercase().replaceFirstChar { it.uppercase() }, photo),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
        Text(
            text = CoreMetricDomain.shortDateLabel(photo.dateKey),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
        )
        Text(
            text = photo.weightKg?.let { "${UnitFormatters.formatWeight(it, weightUnit)} • ${photo.pose}" } ?: photo.pose,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (photo.note.isNotBlank()) {
            Text(
                text = photo.note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onCycle, contentPadding = PaddingValues(0.dp)) {
            Text("Switch photo", style = MaterialTheme.typography.labelSmall)
        }
    }
}

private suspend fun copyPhotoToPrivateStorage(context: Context, uri: Uri): String? {
    val prepared = MealPhotoPreparer.prepareFromUri(
        context = context,
        imageUri = uri,
        maxDimensionPx = 2048
    ).getOrNull() ?: return null
    return runCatching {
        val dir = BackupRestoreManager.managedProgressPhotosDir(context)
        val target = File(dir, "cm_photo_${UUID.randomUUID()}.jpg")
        val jpegBytes = Base64.decode(prepared.base64Jpeg, Base64.NO_WRAP)
        target.writeBytes(jpegBytes)
        target.absolutePath
    }.getOrNull()
}
