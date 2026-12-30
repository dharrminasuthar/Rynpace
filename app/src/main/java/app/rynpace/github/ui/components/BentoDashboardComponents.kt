package app.rynpace.github.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.platform.LocalDensity
import app.rynpace.github.ui.theme.RynpaceTheme
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroObsidianStart
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ObsidianDockBg
import app.rynpace.github.ui.theme.ObsidianPillSurface
import app.rynpace.github.ui.theme.OnPlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaMagentaFill
import app.rynpace.github.ui.theme.SleepViolet
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

data class WeekStripDay(
    val dateKey: String,
    val dayShort: String,
    val dayNumber: String,
    val isToday: Boolean,
    val isSelected: Boolean,
    val hasActivity: Boolean = false
)

/**
 * Interactive 7-day horizontal calendar strip.
 * Uses an evenly distributed 7-column Row on standard viewports (no clipping on 360dp phones)
 * and falls back to horizontal scrolling at high font scale or ultra-narrow widths (#265).
 */
@Composable
fun WeeklyCalendarStrip(
    selectedDateKey: String,
    modifier: Modifier = Modifier,
    onSelectDateKey: ((String) -> Unit)? = null,
    activeDateKeys: Set<String> = emptySet(),
    activityLabel: String = "food logged"
) {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val fontScale = LocalDensity.current.fontScale
    val reducedMotion = RynpaceTheme.reducedMotion
    val extendedColors = RynpaceTheme.colors
    val locale = configuration.locales[0] ?: Locale.ROOT
    val days = remember(selectedDateKey, activeDateKeys, locale) {
        val todayKey = app.rynpace.github.data.CoreMetricDomain.todayDateKey()

        val anchorCal = Calendar.getInstance().apply {
            timeInMillis = app.rynpace.github.data.CoreMetricDomain.dateKeyToMiddayEpochMs(selectedDateKey)
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        (0..6).map { offset ->
            val cal = (anchorCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val key = app.rynpace.github.data.CoreMetricDomain.formatDateKey(cal.time)
            WeekStripDay(
                dateKey = key,
                dayShort = java.text.SimpleDateFormat("EEE", locale).format(cal.time),
                dayNumber = java.text.SimpleDateFormat("d", locale).format(cal.time),
                isToday = key == todayKey,
                isSelected = key == selectedDateKey,
                hasActivity = key in activeDateKeys
            )
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val expandForHugeFont = fontScale >= 1.75f || maxWidth < 310.dp
            val dayWidth = if (expandForHugeFont) {
                (34.dp * fontScale.coerceAtLeast(1f)).coerceAtLeast(56.dp)
            } else {
                ((maxWidth - 20.dp) / 7).coerceAtLeast(44.dp)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                days.forEach { day ->
                    val targetBg = when {
                        day.isSelected -> MaterialTheme.colorScheme.primary
                        day.isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else -> Color.Transparent
                    }
                    val targetNum = when {
                        day.isSelected -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val bgColor by animateColorAsState(
                        targetValue = targetBg,
                        animationSpec = tween(if (reducedMotion) 0 else 180),
                        label = "week_day_bg_${day.dateKey}"
                    )
                    val numColor by animateColorAsState(
                        targetValue = targetNum,
                        animationSpec = tween(if (reducedMotion) 0 else 180),
                        label = "week_day_num_${day.dateKey}"
                    )
                    val labelColor = if (day.isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    val dayDescription = buildString {
                        append("${day.dayShort} ${day.dayNumber}")
                        if (day.isToday) append(", today")
                        if (day.hasActivity && activityLabel.isNotBlank()) append(", $activityLabel")
                    }

                    Surface(
                        modifier = Modifier
                            .width(dayWidth)
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .then(
                                if (onSelectDateKey != null) {
                                    Modifier.clickable(role = Role.Tab) { onSelectDateKey(day.dateKey) }
                                } else {
                                    Modifier
                                }
                            )
                            .semantics(mergeDescendants = true) {
                                selected = day.isSelected
                                contentDescription = dayDescription
                            }
                            .testTag("week_strip_${day.dateKey}"),
                        shape = RoundedCornerShape(16.dp),
                        color = bgColor,
                        border = if (day.isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = day.dayShort,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                            Text(
                                text = day.dayNumber,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = numColor,
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .clearAndSetSemantics {}
                                    .background(
                                        when {
                                            day.hasActivity && day.isSelected -> MaterialTheme.colorScheme.onPrimary
                                            day.hasActivity -> extendedColors.hydrationInk
                                            else -> Color.Transparent
                                        }
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Water Intake Bento Card with 16-dot matrix gauge
 * and 1-tap quick-add button with 48.dp touch target.
 */
@Composable
fun WaterDotGridBentoCard(
    waterConsumedLabel: String,
    waterGoalLabel: String,
    progress: Float,
    onQuickAddWater: () -> Unit,
    modifier: Modifier = Modifier,
    addButtonTag: String = "bento_quick_add_water_btn"
) {
    val clamped = progress.coerceIn(0f, 1f)
    val reducedMotion = RynpaceTheme.reducedMotion
    val hydrationColor = RynpaceTheme.colors.hydrationInk
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (reducedMotion) tween(0) else spring(stiffness = Spring.StiffnessLow),
        label = "water_dot_grid_progress"
    )
    val filledDots = (animatedProgress * 16f).roundToInt().coerceIn(0, 16)
    val emptyDotColor = MaterialTheme.colorScheme.outlineVariant

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(hydrationColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.WaterDrop,
                            contentDescription = null,
                            tint = hydrationColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "Water",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = ObsidianDockBg,
                    border = BorderStroke(1.dp, HydrationSky.copy(alpha = 0.4f))
                ) {
                    IconButton(
                        onClick = onQuickAddWater,
                        modifier = Modifier.testTag(addButtonTag)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Quick add water",
                            tint = HydrationSky,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            val pct = (clamped * 100).roundToInt()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
                        contentDescription = "Water intake: $waterConsumedLabel of $waterGoalLabel, $pct percent"
                        stateDescription = "$pct percent of daily hydration target"
                    }
                    .testTag("water_dot_grid_gauge_summary"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 2x8 Dot-Grid Gauge (decorative Canvas backed by merged progress semantics above)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clearAndSetSemantics {}
                ) {
                    val cols = 8
                    val rows = 2
                    val spacingX = size.width / cols
                    val spacingY = size.height / rows
                    val dotRadius = minOf(spacingX, spacingY) * 0.28f

                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            val idx = r * cols + c
                            val isFilled = idx < filledDots
                            val cx = spacingX * (c + 0.5f)
                            val cy = spacingY * (r + 0.5f)
                            if (isFilled) {
                                drawCircle(
                                    color = hydrationColor.copy(alpha = 0.22f),
                                    radius = dotRadius * 1.5f,
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = hydrationColor,
                                    radius = dotRadius,
                                    center = Offset(cx, cy)
                                )
                            } else {
                                drawCircle(
                                    color = emptyDotColor.copy(alpha = 0.7f),
                                    radius = dotRadius * 0.85f,
                                    center = Offset(cx, cy)
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = waterConsumedLabel,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = TelemetryMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "of $waterGoalLabel • $pct%",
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

/**
 * Sleep Quality Bento Card with custom multi-bar waveform visualizer.
 */
@Composable
fun SleepWaveformBentoCard(
    sleepHours: Float?,
    moodLabel: String,
    onCheckInClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = RynpaceTheme.colors
    val sleepColor = extendedColors.sleepInk
    val hydrationColor = extendedColors.hydrationInk
    val hoursDisplay = if (sleepHours != null && sleepHours > 0f) {
        val h = sleepHours.toInt()
        val m = ((sleepHours - h) * 60f).roundToInt()
        "${h}h ${m}m"
    } else {
        "Log Sleep"
    }
    val qualityStatus = when {
        sleepHours == null || sleepHours <= 0f -> "Tap to check in"
        sleepHours >= 7.5f -> "Optimal • $moodLabel"
        sleepHours >= 6.5f -> "Solid • $moodLabel"
        else -> "Low recovery"
    }
    val sleepRatio = ((sleepHours ?: 6.5f) / 9f).coerceIn(0.25f, 1f)
    val bars = remember(sleepRatio) {
        listOf(0.35f, 0.62f, 0.88f, 0.54f, 0.95f, 0.78f, 0.42f, 0.84f, 0.68f, 0.48f)
            .map { (it * sleepRatio).coerceIn(0.18f, 1f) }
    }

    val sleepDescription = if (sleepHours != null && sleepHours > 0f) {
        "Sleep: $hoursDisplay, $qualityStatus. Open sleep check-in."
    } else {
        "Sleep: not logged yet. Tap to check in."
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button) { onCheckInClick() }
            .semantics(mergeDescendants = true) {
                contentDescription = sleepDescription
            },
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(sleepColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = null,
                            tint = sleepColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "Sleep",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                Text(
                    text = if (sleepHours != null && sleepHours >= 7f) "DEEP" else "SYNC",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    ),
                    color = sleepColor
                )
            }

            // Sleep Waveform Canvas (decorative visual; metrics exposed on card semantics)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clearAndSetSemantics {}
            ) {
                val gap = 4.dp.toPx()
                val barW = ((size.width - gap * (bars.size - 1)) / bars.size).coerceAtLeast(3f)
                bars.forEachIndexed { i, fraction ->
                    val h = size.height * fraction
                    val x = i * (barW + gap)
                    val y = size.height - h
                    val color = when {
                        fraction > 0.72f -> sleepColor
                        fraction > 0.5f -> hydrationColor
                        else -> sleepColor.copy(alpha = 0.45f)
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, y),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = hoursDisplay,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = TelemetryMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = qualityStatus,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Contextual AI Coach Nudge Pill.
 */
@Composable
fun AiCoachNudgePill(
    badgeText: String,
    message: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button) { onClick() }
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.35f)),
        shadowElevation = 3.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = badgeText.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontSize = 11.sp
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    softWrap = true
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Compact colored macro pill chip (P / C / F) used on visual meal cards.
 */
@Composable
fun MacroPillTag(
    prefix: String,
    grams: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val ink = RynpaceTheme.colors.accessibleInkFor(accent)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = ink.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, ink.copy(alpha = 0.30f))
    ) {
        Text(
            text = "$prefix ${grams}g",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = TelemetryMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            ),
            color = ink,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Editorial Dark-Mode Photography Hero Card
 * with moody horizontal scrim, accent category pill, and flexible min-height for 200% font scale (#265).
 */
@Composable
fun EditorialImageHeroCard(
    @DrawableRes imageRes: Int,
    badge: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accentColor: Color = PlasmaMagenta,
    height: Dp = 156.dp,
    onClick: () -> Unit,
    actionLabel: String? = null
) {
    Surface(
        modifier = modifier
            .heightIn(min = height)
            .clip(RoundedCornerShape(26.dp))
            .clickable(role = Role.Button) { onClick() }
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(26.dp),
        color = HeroObsidianStart,
        border = BorderStroke(1.dp, HeroBorderRim),
        shadowElevation = 6.dp
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            BoundedDrawableImage(
                resId = imageRes,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            // Deep obsidian left-to-right gradient scrim for ultra-crisp text legibility
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xEE08090C),
                                Color(0xC4111318),
                                Color(0x4008090C)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = height)
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accentColor.copy(alpha = 0.20f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = badge.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp,
                            fontSize = 11.sp
                        ),
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = HeroTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = HeroTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    val actionBg = if (accentColor == PlasmaMagenta) PlasmaMagentaFill else accentColor
                    val actionFg = if (actionBg.luminance() > 0.42f) HeroObsidianStart else OnPlasmaMagenta
                    if (actionLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = actionBg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = actionFg
                                )
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = actionFg,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(actionBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = actionFg,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
