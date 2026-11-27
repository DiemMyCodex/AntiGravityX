package dev.antigravityx.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import dev.antigravityx.model.UnknownEventRecord
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.agxPressScale
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

private const val MAX_UNKNOWN_PAYLOAD_CHARS = 800

@Composable
fun ToolCallCard(
    item: ToolCallItem,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val kind = remember(item.name) { toolKindOf(item.name) }
    var expanded by remember(item.callId) {
        mutableStateOf(initiallyExpanded || item.status == ToolCallStatus.PENDING_APPROVAL)
    }
    val (pillFill, pillBorder, pillText) = statusColors(item, colors)
    val hasBody = item.argumentsSummary.isNotBlank() ||
        !item.diff.isNullOrBlank() ||
        item.output.isNotBlank()

    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "tool_card_chevron",
    )
    val enterTransition = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(animationSpec = AgxMotion.ondaSpec(reducedMotion = false)) +
                expandVertically(animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion = false))
        }
    }
    val exitTransition = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(animationSpec = AgxMotion.snappySpec(reducedMotion = false)) +
                shrinkVertically(animationSpec = AgxMotion.snappyIntSizeSpec(reducedMotion = false))
        }
    }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion = reducedMotion),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .agxPressScale(
                        interactionSource = interactionSource,
                        pressedScale = 0.985f,
                        enabled = hasBody,
                        reducedMotion = reducedMotion,
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = hasBody,
                        role = Role.Button,
                    ) { expanded = !expanded }
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.status == ToolCallStatus.RUNNING) {
                        OndaOrbitalPulse(
                            isActive = true,
                            color = colors.accentPrismBlue,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = toolIcon(kind),
                            contentDescription = null,
                            tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(AgxSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title.ifBlank { item.name },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.argumentsSummary.isNotBlank()) {
                        Text(
                            text = item.argumentsSummary,
                            style = AgxTextStyles.codeInline,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
                OpticalPill(
                    containerColor = pillFill,
                    borderColor = pillBorder,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = statusLabel(item),
                        style = AgxTextStyles.badge,
                        color = pillText,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (hasBody) {
                    Spacer(modifier = Modifier.width(AgxSpacing.xs))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = colors.textMuted,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded && hasBody,
                enter = enterTransition,
                exit = exitTransition,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = AgxSpacing.md,
                            end = AgxSpacing.md,
                            bottom = AgxSpacing.md,
                        ),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    if (item.argumentsSummary.isNotBlank()) {
                        SectionLabel(if (kind == ToolKind.RUN) "Command" else "Arguments")
                        CodeBlock(
                            text = if (kind == ToolKind.RUN) "$ ${item.argumentsSummary}" else item.argumentsSummary,
                        )
                    }
                    if (!item.diff.isNullOrBlank()) {
                        SectionLabel("Diff")
                        DiffText(diff = item.diff)
                    }
                    if (item.output.isNotBlank()) {
                        SectionLabel("Output")
                        CodeBlock(
                            text = truncate(item.output, MAX_OUTPUT_CHARS),
                            textColor = if (item.isError) colors.error else colors.textPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UnknownEventCard(
    record: UnknownEventRecord,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var expanded by remember(record.rawType, record.payload) { mutableStateOf(false) }

    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "unknown_event_chevron",
    )
    val enterTransition = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(animationSpec = AgxMotion.ondaSpec(reducedMotion = false)) +
                expandVertically(animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion = false))
        }
    }
    val exitTransition = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(animationSpec = AgxMotion.snappySpec(reducedMotion = false)) +
                shrinkVertically(animationSpec = AgxMotion.snappyIntSizeSpec(reducedMotion = false))
        }
    }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion = reducedMotion),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .agxPressScale(
                        interactionSource = interactionSource,
                        pressedScale = 0.985f,
                        reducedMotion = reducedMotion,
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                    ) { expanded = !expanded }
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Build,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(AgxSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unrecognized event",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = record.rawType.ifBlank { "unknown" },
                        style = AgxTextStyles.codeInline,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = enterTransition,
                exit = exitTransition,
            ) {
                Box(
                    modifier = Modifier.padding(
                        start = AgxSpacing.md,
                        end = AgxSpacing.md,
                        bottom = AgxSpacing.md,
                    ),
                ) {
                    CodeBlock(text = truncate(record.payload, MAX_UNKNOWN_PAYLOAD_CHARS))
                }
            }
        }
    }
}

