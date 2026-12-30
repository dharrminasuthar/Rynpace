package app.rynpace.github.ui.wellness

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Stable identifiers and persistence codec for customizable Today Overview cards (Audit 24).
 *
 * Hiding a card only removes it from the Today Overview layout; underlying logs, goals, and
 * Settings access are never deleted or hidden.
 */
enum class TodayCardId(
    val stableKey: String,
    val title: String,
    val subtitle: String
) {
    ESSENTIALS(
        stableKey = "today_essentials",
        title = "Today Essentials",
        subtitle = "Daily calories, hydration, workouts & quick actions"
    ),
    STEPS(
        stableKey = "today_steps",
        title = "Daily Steps",
        subtitle = "Step counter progress, sensor status & quick logging"
    ),
    HABITS(
        stableKey = "today_habits",
        title = "Daily Habits",
        subtitle = "Daily lifestyle habit check-offs"
    ),
    READINESS(
        stableKey = "today_readiness",
        title = "Readiness & Recovery",
        subtitle = "Sleep, soreness, energy check-in & verdict"
    ),
    INSIGHTS(
        stableKey = "today_insights",
        title = "Coaching & Weekly Insights",
        subtitle = "Calendar strip, AI Coach nudge, workload & weekly review"
    );

    companion object {
        val DEFAULT_ORDER: List<TodayCardId> = listOf(
            ESSENTIALS,
            STEPS,
            HABITS,
            READINESS,
            INSIGHTS
        )

        fun fromKey(key: String): TodayCardId? = entries.firstOrNull {
            it.stableKey.equals(key.trim(), ignoreCase = true) ||
                it.name.equals(key.trim(), ignoreCase = true)
        }
    }
}

data class TodayCardLayout(
    val orderedIds: List<TodayCardId> = TodayCardId.DEFAULT_ORDER,
    val hiddenIds: Set<TodayCardId> = emptySet()
) {
    val visibleOrderedIds: List<TodayCardId>
        get() = orderedIds.filterNot { it in hiddenIds }

    val isDefault: Boolean
        get() = orderedIds == TodayCardId.DEFAULT_ORDER && hiddenIds.isEmpty()
}

object TodayCardLayoutCodec {

    fun decode(
        orderCsv: String,
        hiddenCsv: String,
        availableCards: List<TodayCardId> = TodayCardId.DEFAULT_ORDER
    ): TodayCardLayout {
        val availableSet = availableCards.toSet()
        val parsedOrder = orderCsv
            .split(",")
            .mapNotNull { TodayCardId.fromKey(it) }
            .filter { it in availableSet }
            .distinct()
            .toMutableList()

        val mergedOrder = if (parsedOrder.isEmpty()) {
            availableCards.toList()
        } else {
            // Predictable placement for newly introduced cards: insert right after the nearest
            // preceding default neighbor that is already present, or at the top if none precede it.
            availableCards.forEachIndexed { defaultIndex, card ->
                if (card !in parsedOrder) {
                    val precedingAnchor = availableCards
                        .subList(0, defaultIndex)
                        .lastOrNull { it in parsedOrder }
                    val insertAt = if (precedingAnchor != null) {
                        parsedOrder.indexOf(precedingAnchor) + 1
                    } else {
                        0
                    }
                    parsedOrder.add(insertAt.coerceIn(0, parsedOrder.size), card)
                }
            }
            parsedOrder.toList()
        }

        val parsedHidden = hiddenCsv
            .split(",")
            .mapNotNull { TodayCardId.fromKey(it) }
            .filter { it in availableSet }
            .toSet()

        return TodayCardLayout(
            orderedIds = mergedOrder,
            hiddenIds = parsedHidden
        )
    }

    fun encodeOrder(orderedIds: List<TodayCardId>): String =
        orderedIds.distinct().joinToString(",") { it.stableKey }

    fun encodeHidden(hiddenIds: Set<TodayCardId>): String =
        TodayCardId.DEFAULT_ORDER.filter { it in hiddenIds }.joinToString(",") { it.stableKey }

    fun moveUp(layout: TodayCardLayout, cardId: TodayCardId): TodayCardLayout {
        val idx = layout.orderedIds.indexOf(cardId)
        if (idx <= 0) return layout
        val mutable = layout.orderedIds.toMutableList()
        mutable[idx] = mutable[idx - 1].also { mutable[idx - 1] = mutable[idx] }
        return layout.copy(orderedIds = mutable)
    }

    fun moveDown(layout: TodayCardLayout, cardId: TodayCardId): TodayCardLayout {
        val idx = layout.orderedIds.indexOf(cardId)
        if (idx < 0 || idx >= layout.orderedIds.lastIndex) return layout
        val mutable = layout.orderedIds.toMutableList()
        mutable[idx] = mutable[idx + 1].also { mutable[idx + 1] = mutable[idx] }
        return layout.copy(orderedIds = mutable)
    }

    fun setCardVisible(layout: TodayCardLayout, cardId: TodayCardId, visible: Boolean): TodayCardLayout {
        val nextHidden = if (visible) {
            layout.hiddenIds - cardId
        } else {
            layout.hiddenIds + cardId
        }
        return layout.copy(hiddenIds = nextHidden)
    }

    fun showAll(layout: TodayCardLayout): TodayCardLayout =
        layout.copy(hiddenIds = emptySet())

    fun resetDefault(): TodayCardLayout =
        TodayCardLayout(
            orderedIds = TodayCardId.DEFAULT_ORDER,
            hiddenIds = emptySet()
        )
}

@Composable
fun TodayCustomizeLayoutDialog(
    layout: TodayCardLayout,
    onMoveUp: (TodayCardId) -> Unit,
    onMoveDown: (TodayCardId) -> Unit,
    onSetVisible: (TodayCardId, Boolean) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("today_customize_dialog"),
        title = {
            Text(
                text = "Customize Today",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Reorder or hide cards on Today. Hiding a card never deletes logged data or hides Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                layout.orderedIds.forEachIndexed { index, cardId ->
                    val isVisible = cardId !in layout.hiddenIds
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(
                            alpha = if (isVisible) 0.55f else 0.25f
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("today_customize_row_${cardId.stableKey}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cardId.title,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isVisible) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Text(
                                    text = if (isVisible) "Position ${index + 1}" else "Hidden",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onMoveUp(cardId) },
                                enabled = index > 0,
                                modifier = Modifier.testTag("today_card_move_up_${cardId.stableKey}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = "Move ${cardId.title} up"
                                )
                            }
                            IconButton(
                                onClick = { onMoveDown(cardId) },
                                enabled = index < layout.orderedIds.lastIndex,
                                modifier = Modifier.testTag("today_card_move_down_${cardId.stableKey}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowDownward,
                                    contentDescription = "Move ${cardId.title} down"
                                )
                            }
                            Switch(
                                checked = isVisible,
                                onCheckedChange = { checked -> onSetVisible(cardId, checked) },
                                modifier = Modifier
                                    .testTag("today_card_toggle_${cardId.stableKey}")
                                    .semantics {
                                        contentDescription = if (isVisible) {
                                            "Hide ${cardId.title} card"
                                        } else {
                                            "Show ${cardId.title} card"
                                        }
                                    }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("today_customize_done_button")
            ) {
                Text("Done")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onResetDefault,
                enabled = !layout.isDefault,
                modifier = Modifier.testTag("today_customize_reset_button")
            ) {
                Text("Reset Default")
            }
        }
    )
}

