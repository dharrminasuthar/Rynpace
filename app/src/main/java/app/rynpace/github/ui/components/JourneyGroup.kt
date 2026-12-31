package app.rynpace.github.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A short, labelled group of sibling destinations. Each row has one touch target. */
@Composable
internal fun JourneyGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    dark: Boolean = false,
    links: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
            color = if (dark) Color(0xFF18191F) else colors.surface,
            contentColor = if (dark) Color.White else colors.onSurface,
            border = BorderStroke(1.dp, if (dark) Color(0xFF353640) else colors.outlineVariant)
        ) {
            Column(content = links)
        }
    }
}

@Composable
internal fun JourneyRow(
    icon: ImageVector,
    title: String,
    hint: String,
    tag: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    first: Boolean = false,
    onClick: () -> Unit
) {
    val ink = LocalContentColor.current
    val colors = MaterialTheme.colorScheme
    if (!first) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = ink.copy(alpha = .12f))
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(colors.surfaceContainerHigh, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = tint)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = .74f))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = ink.copy(alpha = .60f))
    }
}

/** An explicit overflow control also works without a horizontal swipe. */
@Composable
internal fun JourneyTabs(
    labels: List<String>,
    selected: Int,
    tag: String,
    ids: List<Int> = labels.indices.toList(),
    overflowLabels: Pair<Int, Int>? = null,
    onSelect: (Int) -> Unit
) {
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val index = ids.indexOf(selected)
    // Reading layoutInfo in composition can invalidate the row on every measure.
    // Reposition the selected item only on a real resize or selection change.
    LaunchedEffect(index, labels, scroll) {
        snapshotFlow { scroll.layoutInfo.viewportSize.width }.collect { width ->
            val layout = scroll.layoutInfo
            if (width > 0 && index >= 0 && layout.visibleItemsInfo.none {
                    it.index == index && it.offset >= 0 && it.offset + it.size <= layout.viewportEndOffset
                }) {
                scroll.scrollToItem(index)
            }
        }
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val reducedMotion = app.rynpace.github.ui.theme.RynpaceTheme.reducedMotion
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            Modifier.weight(1f).selectableGroup().testTag(tag),
            state = scroll,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(labels) { i, name ->
                val active = selected == ids[i]
                val chipBg by androidx.compose.animation.animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    animationSpec = androidx.compose.animation.core.tween(if (reducedMotion) 0 else 160),
                    label = "journey_tab_bg_$i"
                )
                val chipInk by androidx.compose.animation.animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = androidx.compose.animation.core.tween(if (reducedMotion) 0 else 160),
                    label = "journey_tab_ink_$i"
                )
                Surface(
                    modifier = Modifier
                        .testTag("${tag}_${ids[i]}")
                        .selectable(active, role = Role.Tab) {
                            if (!active) {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            }
                            onSelect(ids[i])
                        }
                        .heightIn(min = 48.dp)
                        .wrapContentHeight(),
                    shape = RoundedCornerShape(22.dp),
                    color = chipBg,
                    contentColor = chipInk,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Text(
                        name,
                        Modifier.padding(horizontal = if (labels.size >= 5) 10.dp else 12.dp, vertical = 10.dp),
                        style = if (labels.size >= 5) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
        if (scroll.canScrollForward || scroll.canScrollBackward) {
            val forward = scroll.canScrollForward
            IconButton({
                val next = if (forward) (scroll.firstVisibleItemIndex + 2).coerceAtMost(labels.lastIndex) else 0
                scope.launch { scroll.scrollToItem(next) }
            }, Modifier.testTag("${tag}_overflow")) {
                Icon(if (forward) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    androidx.compose.ui.res.stringResource(
                    if (forward) overflowLabels?.first ?: app.rynpace.github.R.string.ux_more_tabs
                    else overflowLabels?.second ?: app.rynpace.github.R.string.ux_first_tabs
                ))
            }
        }
    }
}
