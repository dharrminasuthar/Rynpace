package app.rynpace.github.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.BuildConfig
import app.rynpace.github.R
import app.rynpace.github.data.workout.Exercise3DCacheStats
import app.rynpace.github.data.workout.Exercise3DCatalogStore
import app.rynpace.github.ui.components.RynpaceMark
import app.talktofit.exerciseplayer.ExerciseSex
import kotlinx.coroutines.launch

private val POPULAR_EXTRA_PACK_IDS = listOf(
    "cable-seated-row",
    "dumbbell-bulgarian-split-squat",
    "machine-leg-extension",
    "lying-leg-curl",
    "cable-face-pull",
    "barbell-incline-bench-press",
    "dumbbell-arnold-press",
    "cable-triceps-overhead-extension",
    "ez-bar-preacher-curl",
    "seated-calf-raise",
    "hanging-leg-raise",
    "cable-woodchopper",
    "kettlebell-swing",
    "dumbbell-step-up",
    "dumbbell-shrug",
    "reverse-pec-deck-fly",
)

@Composable
internal fun Settings3DStorageSection(
    highlighted: Boolean,
    preferredSex: ExerciseSex,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf(Exercise3DCacheStats(0, 0L, 682, 49)) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadDone by remember { mutableIntStateOf(0) }
    var downloadTotal by remember { mutableIntStateOf(0) }

    fun refreshStats() {
        stats = Exercise3DCatalogStore.cacheStats(context)
    }

    LaunchedEffect(Unit) { refreshStats() }

    val availableExtraIds = remember(stats) {
        val validIds = Exercise3DCatalogStore.getAll(context).map { it.id }.toSet()
        POPULAR_EXTRA_PACK_IDS.filter { it in validIds && !Exercise3DCatalogStore.isLocallyAvailable(context, it, preferredSex) }
    }

    SettingsSectionCard(
        icon = Icons.Default.ViewInAr,
        title = stringResource(R.string.settings_3d_storage_title),
        subtitle = stringResource(R.string.settings_3d_storage_subtitle),
        highlighted = highlighted,
        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.STORAGE_3D}")
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.settings_3d_catalog_summary,
                        stats.totalCatalogCount,
                        stats.bundledOfflineCount
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = if (stats.cachedFileCount > 0) {
                        stringResource(
                            R.string.settings_3d_cache_summary,
                            stats.cachedFileCount,
                            Formatter.formatShortFileSize(context, stats.cachedBytes)
                        )
                    } else {
                        stringResource(R.string.settings_3d_cache_empty)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (isDownloading && downloadTotal > 0) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.settings_3d_downloading_pack, downloadDone, downloadTotal),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LinearProgressIndicator(
                    progress = { downloadDone.toFloat() / downloadTotal.coerceAtLeast(1).toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (availableExtraIds.isNotEmpty()) {
            Button(
                onClick = {
                    if (isDownloading) return@Button
                    scope.launch {
                        isDownloading = true
                        downloadDone = 0
                        downloadTotal = availableExtraIds.size
                        var succeeded = 0
                        for (id in availableExtraIds) {
                            val res = Exercise3DCatalogStore.prefetchExercise(context, id, preferredSex)
                            if (res.isSuccess) succeeded++
                            downloadDone++
                        }
                        isDownloading = false
                        refreshStats()
                        onFeedback(
                            if (succeeded == availableExtraIds.size) {
                                resources.getString(R.string.settings_3d_pack_done, succeeded)
                            } else {
                                resources.getString(R.string.settings_3d_pack_partial, succeeded, availableExtraIds.size)
                            }
                        )
                    }
                },
                enabled = !isDownloading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_3d_download_pack_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_3d_download_pack, availableExtraIds.size))
            }
        }

        OutlinedButton(
            onClick = {
                scope.launch {
                    Exercise3DCatalogStore.clearCache(context)
                    refreshStats()
                    onFeedback(resources.getString(R.string.settings_3d_cache_cleared))
                }
            },
            enabled = stats.cachedFileCount > 0 && !isDownloading,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_3d_clear_cache_btn"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings_3d_clear_cache))
        }

        Text(
            text = stringResource(R.string.settings_3d_clear_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SettingsAboutSection(
    highlighted: Boolean,
) {
    SettingsSectionCard(
        icon = Icons.Default.Info,
        title = stringResource(R.string.settings_about_title),
        subtitle = stringResource(R.string.settings_about_subtitle),
        highlighted = highlighted,
        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.ABOUT_RYNPACE}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RynpaceMark(Modifier.size(44.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = stringResource(
                        R.string.settings_about_version,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.settings_about_privacy_pledge),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Text(
            text = stringResource(R.string.settings_about_licenses_heading),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary
        )

        val credits = listOf(
            "Rynpace App" to "GNU Affero General Public License v3.0 (AGPL-3.0)",
            "TalktoFit 3D Exercises & OpenGL ES 3 Player" to "MIT License (cihataykas/talktofit-3d-exercises)",
            "gym3d Equipment Meshes" to "MIT License",
            "free-exercise-db Coaching Instructions" to "Unlicense / Public Domain (yuhonas/free-exercise-db)",
            "AndroidX Jetpack, Compose, Room, Coil, OkHttp" to "Apache License 2.0",
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            credits.forEach { (name, license) ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                        Text(license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsCategoryGroup(
    category: SettingsCategory,
    links: List<SettingsSearchEntry>,
    onOpenSection: (String) -> Unit,
) {
    app.rynpace.github.ui.components.JourneyGroup(title = stringResource(category.label)) {
        links.forEachIndexed { idx, link ->
            app.rynpace.github.ui.components.JourneyRow(
                icon = Icons.Default.Info,
                title = stringResource(link.title),
                hint = stringResource(link.subtitle),
                tag = "directory_${link.sectionKey}",
                first = idx == 0,
                onClick = { onOpenSection(link.sectionKey) }
            )
        }
    }
}

@Composable
internal fun SettingsFocusModulesSection(
    highlighted: Boolean,
    currentPreset: app.rynpace.github.data.preferences.FocusModePreset,
    quietWorkoutMode: Boolean,
    onSelectPreset: (app.rynpace.github.data.preferences.FocusModePreset) -> Unit,
    onToggleQuietWorkoutMode: (Boolean) -> Unit
) {
    SettingsSectionCard(
        icon = androidx.compose.material.icons.Icons.Default.AutoAwesome,
        title = stringResource(R.string.settings_focus_modules_title),
        subtitle = stringResource(R.string.settings_focus_modules_subtitle),
        highlighted = highlighted,
        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.FOCUS_MODULES}")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            app.rynpace.github.data.preferences.FocusModePreset.entries.forEach { preset ->
                val selected = preset == currentPreset
                Surface(
                    onClick = { onSelectPreset(preset) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    },
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_focus_preset_${preset.key}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = preset.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            SettingsSwitchRow(
                title = stringResource(R.string.settings_quiet_workout_title),
                subtitle = stringResource(R.string.settings_quiet_workout_subtitle),
                checked = quietWorkoutMode,
                testTag = "settings_quiet_workout_switch",
                onCheckedChange = onToggleQuietWorkoutMode
            )
        }
    }
}


