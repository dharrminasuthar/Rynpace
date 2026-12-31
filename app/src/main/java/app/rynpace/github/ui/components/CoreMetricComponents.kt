package app.rynpace.github.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import app.rynpace.github.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroObsidianEnd
import app.rynpace.github.ui.theme.HeroObsidianMid
import app.rynpace.github.ui.theme.HeroObsidianStart
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.RynpaceTheme
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

@Immutable
data class ThemeToggleController(
    val isDarkTheme: Boolean = false,
    val onToggleDarkMode: () -> Unit = {}
)

val LocalThemeToggleController = compositionLocalOf { ThemeToggleController() }

@Immutable
data class AiHubController(
    val activeModelLabel: String? = null,
    val pendingApprovalCount: Int = 0,
    val isBridgeRunning: Boolean = false,
    val onOpenAiHub: (initialTab: Int) -> Unit = {},
    val onOpenMealLogger: () -> Unit = {},
    val onOpenMealPlanBuilder: () -> Unit = {},
    val onOpenWorkoutLogger: () -> Unit = {},
    val onOpenSplitArchitect: () -> Unit = {}
)

val LocalAiHubController = compositionLocalOf { AiHubController() }

@Composable
fun CoreMetricScreenHeader(
    title: String,
    subtitle: String,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val themeController = LocalThemeToggleController.current
    val aiController = LocalAiHubController.current
    val extendedColors = RynpaceTheme.colors
    val isDark = themeController.isDarkTheme

    val cleanSubtitle = subtitle.trim().takeUnless {
        it.equals("RYNPACE", ignoreCase = true)
    }.orEmpty()

    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RynpaceBrand(Modifier.size(44.dp))
            Column(Modifier.weight(1f)) {
                if (cleanSubtitle.isNotBlank()) {
                    Text(
                        cleanSubtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            trailingContent?.invoke()
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                IconButton(onClick = themeController.onToggleDarkMode,
                    modifier = Modifier.testTag("rynpace_theme_toggle")) {
                    Icon(if (isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                        stringResource(if (isDark) R.string.rynpace_light else R.string.rynpace_dark),
                        modifier = Modifier.size(20.dp))
                }
            }
            run {
                val aiStateDesc = when {
                    aiController.pendingApprovalCount > 0 -> "${aiController.pendingApprovalCount} pending approvals"
                    aiController.isBridgeRunning -> "Bridge active"
                    else -> ""
                }
                Surface(
                    shape = CircleShape,
                    color = if (aiController.pendingApprovalCount > 0) {
                        PlasmaMagenta.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        1.dp,
                        if (aiController.pendingApprovalCount > 0) PlasmaMagenta.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        IconButton(
                            onClick = {
                                aiController.onOpenAiHub(if (aiController.pendingApprovalCount > 0) 2 else 0)
                            },
                            modifier = Modifier
                                .testTag("header_ai_hub_button")
                                .semantics {
                                    if (aiStateDesc.isNotBlank()) stateDescription = aiStateDesc
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = stringResource(R.string.a11y_open_ai_coach),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (aiController.pendingApprovalCount > 0 || aiController.isBridgeRunning) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 8.dp, end = 8.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .clearAndSetSemantics {}
                                    .background(
                                        if (aiController.pendingApprovalCount > 0) PlasmaMagenta else extendedColors.proteinInk
                                    )
                            )
                        }
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = stringResource(R.string.rp_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Pill switcher with matched surface and text roles from the active theme,
 * preserving 48.dp touch targets and all existing testTags.
 */
@Composable
fun SegmentedSubTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = RynpaceTheme.reducedMotion
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val accentInk = RynpaceTheme.colors.accentInk
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val bgColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180),
                    label = "subtab_bg_$index"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(durationMillis = if (reducedMotion) 0 else 180),
                    label = "subtab_text_$index"
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .selectable(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                }
                                onSelect(index)
                            },
                            role = Role.Tab
                        )
                        .testTag("subtab_${label.lowercase().replace(" ", "_")}"),
                    shape = RoundedCornerShape(999.dp),
                    color = bgColor,
                    border = if (selected) BorderStroke(1.dp, accentInk.copy(alpha = 0.30f)) else null,
                    shadowElevation = if (selected) 3.dp else 0.dp
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = textColor,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

/**
 * Signature Dark Obsidian Hero Card with magenta / ice ambient radial glow
 * and hairline luminous rim — caches gradient shaders via drawWithCache (#264).
 */
@Composable
fun ObsidianHeroCard(
    modifier: Modifier = Modifier,
    glowAccent: Color = PlasmaMagenta,
    secondaryGlow: Color = PlasmaIce,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = HeroObsidianStart,
        border = BorderStroke(1.dp, HeroBorderRim),
        shadowElevation = 3.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(HeroObsidianStart, HeroObsidianMid, HeroObsidianEnd)
                    )
                )
                .drawWithCache {
                    val primaryCenter = Offset(size.width * 0.88f, size.height * 0.12f)
                    val primaryRadius = (size.width * 0.65f).coerceAtLeast(1f)
                    val primaryBrush = Brush.radialGradient(
                        colors = listOf(
                            glowAccent.copy(alpha = 0.22f),
                            glowAccent.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = primaryCenter,
                        radius = primaryRadius
                    )
                    val secondaryCenter = Offset(size.width * 0.10f, size.height * 0.92f)
                    val secondaryRadius = (size.width * 0.52f).coerceAtLeast(1f)
                    val secondaryBrush = Brush.radialGradient(
                        colors = listOf(
                            secondaryGlow.copy(alpha = 0.13f),
                            Color.Transparent
                        ),
                        center = secondaryCenter,
                        radius = secondaryRadius
                    )
                    onDrawBehind {
                        drawCircle(brush = primaryBrush, radius = primaryRadius, center = primaryCenter)
                        drawCircle(brush = secondaryBrush, radius = secondaryRadius, center = secondaryCenter)
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
        }
    }
}

/**
 * Spring-animated high-contrast circular activity progress ring with glowing neon halo.
 * Respects [RynpaceTheme.reducedMotion] and caches gradient shaders via drawWithCache (#264).
 */
@Composable
fun AnimatedActivityRing(
    progress: Float,
    ringColor: Color,
    modifier: Modifier = Modifier,
    trackColor: Color = Color.White.copy(alpha = 0.12f),
    size: Dp = 84.dp,
    strokeWidth: Dp = 8.dp,
    showTicks: Boolean = false,
    centerContent: @Composable BoxScope.() -> Unit = {}
) {
    val reducedMotion = RynpaceTheme.reducedMotion
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessLow
            )
        },
        label = "activity_ring_progress"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clearAndSetSemantics {}
                .drawWithCache {
                    val strokePx = strokeWidth.toPx()
                    val inset = strokePx * 0.5f + 3f
                    val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)
                    val centerOffset = Offset(this.size.width / 2f, this.size.height / 2f)
                    val glowStroke = Stroke(width = strokePx * 1.95f, cap = StrokeCap.Round)
                    val mainStroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                    val glowColor = ringColor.copy(alpha = 0.24f)
                    val sweepBrush = Brush.sweepGradient(
                        colors = listOf(
                            ringColor.copy(alpha = 0.78f),
                            ringColor,
                            ringColor
                        )
                    )
                    val tickStarts: Array<Offset>?
                    val tickEnds: Array<Offset>?
                    val tickStrokePx = 0.75.dp.toPx()
                    val tickColor = Color.White.copy(alpha = 0.19f)
                    if (showTicks) {
                        val radius = this.size.minDimension / 2f - strokePx - 5.dp.toPx()
                        val innerRadius = radius - 1.5.dp.toPx()
                        tickStarts = Array(48) { i ->
                            val angle = i * Math.PI / 24.0
                            val dx = kotlin.math.cos(angle).toFloat()
                            val dy = kotlin.math.sin(angle).toFloat()
                            Offset(centerOffset.x + dx * radius, centerOffset.y + dy * radius)
                        }
                        tickEnds = Array(48) { i ->
                            val angle = i * Math.PI / 24.0
                            val dx = kotlin.math.cos(angle).toFloat()
                            val dy = kotlin.math.sin(angle).toFloat()
                            Offset(centerOffset.x + dx * innerRadius, centerOffset.y + dy * innerRadius)
                        }
                    } else {
                        tickStarts = null
                        tickEnds = null
                    }

                    onDrawBehind {
                        if (tickStarts != null && tickEnds != null) {
                            for (i in tickStarts.indices) {
                                drawLine(tickColor, tickStarts[i], tickEnds[i], strokeWidth = tickStrokePx)
                            }
                        }
                        if (animatedProgress > 0.02f) {
                            drawArc(
                                color = glowColor,
                                startAngle = -90f,
                                sweepAngle = 360f * animatedProgress,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = glowStroke
                            )
                        }
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = mainStroke
                        )
                        if (animatedProgress > 0.005f) {
                            drawArc(
                                brush = sweepBrush,
                                startAngle = -90f,
                                sweepAngle = 360f * animatedProgress,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = mainStroke
                            )
                        }
                    }
                }
        )
        centerContent()
    }
}

@Composable
fun FoodProductThumbnail(
    imageUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    cornerRadius: Dp = 16.dp,
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        val safeImageUrl = app.rynpace.github.data.network.IntegrationTransportPolicy.sanitizePublicFoodImageUrl(imageUrl)
        if (!safeImageUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = safeImageUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                loading = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restaurant,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(size * 0.42f)
                        )
                    }
                },
                error = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restaurant,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(size * 0.44f)
                        )
                    }
                }
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Restaurant,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(size * 0.44f)
                )
            }
        }
    }
}
