package app.rynpace.github.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.rynpace.github.ui.theme.RynpaceTheme

/**
 * Shared Rynpace card primitive: 20dp corner radius, 1dp outlineVariant border,
 * optional reduced-motion-aware spring content-size animation.
 */
@Composable
fun RynpaceStandardCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    animateSize: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val reducedMotion = RynpaceTheme.reducedMotion
    val cardModifier = if (animateSize && !reducedMotion) {
        modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
    } else {
        modifier.fillMaxWidth()
    }
    Card(
        modifier = cardModifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}

/**
 * Shared Rynpace hero surface primitive: 24dp corner radius.
 */
@Composable
fun RynpaceHeroSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * Standardized 6dp pill progress bar with spring fill animation that snaps when reduced motion is enabled.
 */
@Composable
fun RynpaceAnimatedBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    height: Dp = 6.dp
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (RynpaceTheme.reducedMotion) {
            tween(durationMillis = 0)
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        },
        label = "rynpace_bar_progress"
    )
    LinearProgressIndicator(
        progress = { animatedProgress },
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape),
        color = color,
        trackColor = trackColor
    )
}

/**
 * Reduced-motion-aware tab transition for internal sub-tabs and story slides.
 */
@Composable
fun <S> RynpaceTabAnimatedContent(
    targetState: S,
    modifier: Modifier = Modifier,
    label: String = "rynpace_tab_content",
    content: @Composable (S) -> Unit
) {
    val reducedMotion = RynpaceTheme.reducedMotion
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            if (reducedMotion) {
                ContentTransform(
                    targetContentEnter = fadeIn(tween(0)),
                    initialContentExit = fadeOut(tween(0))
                )
            } else {
                (fadeIn(tween(170)) + slideInHorizontally(tween(170)) { it / 16 })
                    .togetherWith(fadeOut(tween(130)) + slideOutHorizontally(tween(130)) { -it / 16 })
            }
        },
        label = label
    ) { state ->
        content(state)
    }
}

/**
 * Compact 1-line summary with expandable disclosure details so screens avoid permanent text walls.
 */
@Composable
fun ExpandableDetailsDisclosure(
    summary: String,
    details: String,
    modifier: Modifier = Modifier,
    summaryColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    detailsColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    expandLabel: String = "Details",
    collapseLabel: String = "Hide"
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val reducedMotion = RynpaceTheme.reducedMotion
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (reducedMotion) Modifier
                else Modifier.animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = summaryColor,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) collapseLabel else expandLabel)
            }
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                text = details,
                style = MaterialTheme.typography.bodySmall,
                color = detailsColor,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
    }
}
