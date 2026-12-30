package app.rynpace.github.ui.wellness

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.ui.components.PermissionPromptHelper
import app.rynpace.github.ui.settings.isPermissionGranted
import app.rynpace.github.ui.settings.requiredRuntimePermissions
import app.rynpace.github.ui.theme.RynpaceTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceAccessSetupBanner(
    hasSeenPrompt: Boolean,
    healthConnectGranted: Boolean,
    onConnectHealth: () -> Unit,
    onMarkSeen: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (hasSeenPrompt) return

    val context = LocalContext.current
    val permissionsList = remember { requiredRuntimePermissions() }
    var refreshTick by remember { mutableIntStateOf(0) }
    val missingRuntimePerms = remember(permissionsList, refreshTick) {
        permissionsList.filter { !isPermissionGranted(context, it) }
    }

    if (missingRuntimePerms.isEmpty() && healthConnectGranted) {
        return
    }

    val multiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        results.forEach { (perm, granted) ->
            PermissionPromptHelper.recordPromptResult(context, perm, granted)
        }
        refreshTick++
        onMarkSeen()
    }

    val colors = MaterialTheme.colorScheme
    val inks = RynpaceTheme.colors

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_device_access_banner"),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sensors,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Finish device setup",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                        Text(
                            text = "Enable barcode camera, live steps, timer alerts, and Health Connect sync.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onMarkSeen,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("today_device_access_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss device setup",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (missingRuntimePerms.isNotEmpty()) {
                    Surface(
                        onClick = {
                            runCatching {
                                multiLauncher.launch(missingRuntimePerms.toTypedArray())
                            }.onFailure {
                                onMarkSeen()
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = colors.primary,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("today_device_access_allow_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Allow sensors & alerts",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = colors.onPrimary
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = inks.proteinInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Sensors enabled",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = inks.proteinInk
                        )
                    }
                }

                if (!healthConnectGranted) {
                    Surface(
                        onClick = onConnectHealth,
                        shape = RoundedCornerShape(999.dp),
                        color = colors.secondaryContainer,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("today_device_access_health_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Connect Health",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}
