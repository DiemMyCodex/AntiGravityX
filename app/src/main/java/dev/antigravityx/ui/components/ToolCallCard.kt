package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import dev.antigravityx.model.UnknownEventRecord
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.agxPressScale
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay

private const val MAX_OUTPUT_CHARS = 4_000
private const val MAX_DIFF_LINES = 300
private const val MAX_UNKNOWN_PAYLOAD_CHARS = 800
private const val WINDOWED_TOOL_THRESHOLD = 10
private const val WINDOWED_TOOL_RECENT_COUNT = 6

private enum class ToolKind { READ, EDIT, WRITE, RUN, OTHER }

private enum class GroupStatusVisual { RUNNING, ERROR, WARNING, DONE }

private fun toolKindOf(name: String): ToolKind {
    val n = name.lowercase()
    return when {
        "run" in n || "command" in n || "shell" in n || "bash" in n || "exec" in n -> ToolKind.RUN
        "edit" in n || "replace" in n || "patch" in n -> ToolKind.EDIT
        "write" in n || "create" in n -> ToolKind.WRITE
        "read" in n || "view" in n || "grep" in n || "list" in n || "search" in n || "find" in n -> ToolKind.READ
        else -> ToolKind.OTHER
    }
}

private fun toolIcon(kind: ToolKind): ImageVector = when (kind) {
    ToolKind.READ -> Icons.Rounded.Description
    ToolKind.EDIT -> Icons.Rounded.Edit
    ToolKind.WRITE -> Icons.Rounded.Save
    ToolKind.RUN -> Icons.Rounded.Terminal
    ToolKind.OTHER -> Icons.Rounded.Build
}

private fun statusLabel(item: ToolCallItem): String = when (item.status) {
    ToolCallStatus.RUNNING -> "Running"
    ToolCallStatus.COMPLETED -> if (item.isError) "Failed" else "Done"
    ToolCallStatus.FAILED -> "Failed"
    ToolCallStatus.DENIED -> "Denied"
    ToolCallStatus.PENDING_APPROVAL -> "Awaiting approval"
}

private fun statusColors(item: ToolCallItem, colors: AgxColors): Triple<Color, Color, Color> {
    // Triple(fill, border, text)
    return when {
        item.isError || item.status == ToolCallStatus.FAILED -> Triple(
            colors.errorSurface,
            colors.error.copy(alpha = 0.45f),
            colors.error,
        )
        item.status == ToolCallStatus.DENIED || item.status == ToolCallStatus.PENDING_APPROVAL -> Triple(
            colors.warningSurface,
            colors.warning.copy(alpha = 0.45f),
            colors.warning,
        )
        item.status == ToolCallStatus.RUNNING -> Triple(
            colors.surfaceSubtle,
            colors.accentPrismBlue.copy(alpha = 0.45f),
            if (colors.isDark) colors.accentPrismBlue else colors.textPrimary,
        )
        else -> Triple(
            colors.successSurface,
            colors.success.copy(alpha = 0.45f),
            colors.success,
        )
    }
}

/**
 * Collapses all tool calls of an assistant turn into one compact optical single-row pill/card.
 * Tapping expands smoothly via Onda IntSize spring into a staggered vertical progress timeline.
 */
@Composable
fun ToolGroupBar(
    tools: ImmutableList<ToolCallItem>,
    modifier: Modifier = Modifier,
) {
    if (tools.isEmpty()) return

    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var expanded by remember { mutableStateOf(false) }
    var showAllSteps by remember { mutableStateOf(false) }

    val anyRunning = remember(tools) {
        tools.any { it.status == ToolCallStatus.RUNNING }
    }
    val anyPendingApproval = remember(tools) {
        tools.any { it.status == ToolCallStatus.PENDING_APPROVAL }
    }
    val anyError = remember(tools) {
        tools.any { it.isError || it.status == ToolCallStatus.FAILED }
    }
    val anyDenied = remember(tools) {
        tools.any { it.status == ToolCallStatus.DENIED }
    }
    val summaryText = remember(tools) {
        buildToolGroupSummary(tools)
    }
    val statusVisual = when {
        anyRunning -> GroupStatusVisual.RUNNING
        anyError -> GroupStatusVisual.ERROR
        anyPendingApproval || anyDenied -> GroupStatusVisual.WARNING
        else -> GroupStatusVisual.DONE
    }

    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "tool_group_chevron",
    )

    val (badgeFill, badgeBorder, badgeText) = when {
        anyError -> Triple(colors.errorSurface, colors.error.copy(alpha = 0.45f), colors.error)
        anyPendingApproval || anyDenied -> Triple(
            colors.warningSurface,
            colors.warning.copy(alpha = 0.45f),
            colors.warning,
        )
        anyRunning -> Triple(
            colors.surfaceSubtle,
            colors.accentPrismBlue.copy(alpha = 0.45f),
            if (colors.isDark) colors.accentPrismBlue else colors.accentPrimary,
        )
        else -> Triple(colors.successSurface, colors.success.copy(alpha = 0.45f), colors.success)
    }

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
                Box(
                    modifier = Modifier.size(22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = statusVisual,
                        transitionSpec = {
                            if (reducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                (fadeIn(AgxMotion.snappySpec(false)) + scaleIn(AgxMotion.ondaSpec(false), initialScale = 0.85f)) togetherWith
                                    (fadeOut(AgxMotion.snappySpec(false)) + scaleOut(AgxMotion.snappySpec(false), targetScale = 0.85f))
                            }
                        },
                        label = "tool_group_status_icon",
                    ) { visual ->
                        when (visual) {
                            GroupStatusVisual.RUNNING -> {
                                OndaWaveLoader(
                                    isActive = true,
                                    barCount = 3,
                                    accentColor = colors.accentPrismBlue,
                                    modifier = Modifier.size(width = 18.dp, height = 16.dp),
                                )
                            }
                            GroupStatusVisual.ERROR -> {
                                Icon(
                                    imageVector = Icons.Rounded.Error,
                                    contentDescription = "Tool failed",
                                    tint = colors.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            GroupStatusVisual.WARNING -> {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = "Tool warning",
                                    tint = colors.warning,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            GroupStatusVisual.DONE -> {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Tools completed",
                                    tint = colors.success,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(AgxSpacing.sm))

                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Spacer(modifier = Modifier.width(AgxSpacing.sm))

                OpticalPill(
                    containerColor = badgeFill,
                    borderColor = badgeBorder,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${tools.size}",
                        style = AgxTextStyles.badge,
                        color = badgeText,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                Spacer(modifier = Modifier.width(AgxSpacing.xs))

                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse tools" else "Expand tools",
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = AgxSpacing.md,
                            end = AgxSpacing.md,
                            bottom = AgxSpacing.md,
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderSubtle),
                    )
                    Spacer(modifier = Modifier.height(AgxSpacing.xs))

                    val visibleTools = remember(tools, showAllSteps) {
                        if (showAllSteps || tools.size <= WINDOWED_TOOL_THRESHOLD) {
                            tools
                        } else {
                            val activeOrFailed = tools.filter {
                                it.status == ToolCallStatus.RUNNING ||
                                    it.status == ToolCallStatus.PENDING_APPROVAL ||
                                    it.isError ||
                                    it.status == ToolCallStatus.FAILED
                            }
                            val recent = tools.takeLast(WINDOWED_TOOL_RECENT_COUNT)
                            (activeOrFailed + recent).distinctBy { it.callId.ifBlank { "${it.name}-${it.title}" } }
                        }
                    }
                    val hiddenCount = (tools.size - visibleTools.size).coerceAtLeast(0)

                    if (hiddenCount > 0 || (showAllSteps && tools.size > WINDOWED_TOOL_THRESHOLD)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = AgxSpacing.xs),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            OpticalPill(
                                containerColor = colors.surfaceSubtle,
                                borderColor = colors.borderHairline,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                onClick = { showAllSteps = !showAllSteps },
                            ) {
                                Text(
                                    text = if (showAllSteps) {
                                        "Collapse older steps"
                                    } else {
                                        "Show $hiddenCount earlier steps (${tools.size} total)"
                                    },
                                    style = AgxTextStyles.badge,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    val useStagger = !reducedMotion && visibleTools.size <= 8
                    visibleTools.forEachIndexed { index, item ->
                        if (useStagger) {
                            StaggeredStepReveal(
                                index = index,
                                visible = expanded,
                                reducedMotion = false,
                            ) {
                                ToolTimelineStep(
                                    item = item,
                                    isFirst = index == 0,
                                    isLast = index == visibleTools.lastIndex,
                                )
                            }
                        } else {
                            ToolTimelineStep(
                                item = item,
                                isFirst = index == 0,
                                isLast = index == visibleTools.lastIndex,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StaggeredStepReveal(
    index: Int,
    visible: Boolean,
    reducedMotion: Boolean,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(if (reducedMotion || !visible) 1f else 0f) }

    LaunchedEffect(visible, reducedMotion) {
        if (reducedMotion || !visible) {
            if (progress.value != 1f) {
                progress.snapTo(1f)
            }
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        val delayMs = (index.coerceIn(0, 6) * 28L)
        if (delayMs > 0L) {
            delay(delayMs)
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = AgxMotion.OndaBouncyFloat,
        )
    }

    Box(
        modifier = Modifier.graphicsLayer {
            clip = false
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 6.dp.toPx()
        },
    ) {
        content()
    }
}

@Composable
private fun ToolTimelineStep(
    item: ToolCallItem,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val kind = remember(item.name) { toolKindOf(item.name) }
    val hasBody = item.argumentsSummary.isNotBlank() ||
        !item.diff.isNullOrBlank() ||
        item.output.isNotBlank()
    var stepExpanded by remember(item.callId) {
        mutableStateOf(item.status == ToolCallStatus.PENDING_APPROVAL)
    }

    val (pillFill, pillBorder, pillText) = statusColors(item, colors)
    val targetDotColor = when {
        item.isError || item.status == ToolCallStatus.FAILED -> colors.error
        item.status == ToolCallStatus.DENIED || item.status == ToolCallStatus.PENDING_APPROVAL -> colors.warning
        item.status == ToolCallStatus.RUNNING -> colors.accentPrismBlue
        else -> colors.success
    }
    val dotColor by animateColorAsState(
        targetValue = targetDotColor,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "tool_step_dot_color",
    )
    val railColor = colors.borderHairline

    val stepInteraction = remember { MutableInteractionSource() }
    val stepChevronRotation by animateFloatAsState(
        targetValue = if (stepExpanded) 180f else 0f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "tool_step_chevron",
    )

    val stepEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(animationSpec = AgxMotion.ondaSpec(reducedMotion = false)) +
                expandVertically(animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion = false))
        }
    }
    val stepExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(animationSpec = AgxMotion.snappySpec(reducedMotion = false)) +
                shrinkVertically(animationSpec = AgxMotion.snappyIntSizeSpec(reducedMotion = false))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val railX = 10.dp.toPx()
                val dotCenterY = 22.dp.toPx()
                val dotGap = 7.dp.toPx()
                val stroke = 1.5.dp.toPx()
                if (!isFirst) {
                    drawLine(
                        color = railColor,
                        start = Offset(railX, 0f),
                        end = Offset(railX, (dotCenterY - dotGap).coerceAtLeast(0f)),
                        strokeWidth = stroke,
                    )
                }
                if (!isLast) {
                    drawLine(
                        color = railColor,
                        start = Offset(railX, (dotCenterY + dotGap).coerceAtMost(size.height)),
                        end = Offset(railX, size.height),
                        strokeWidth = stroke,
                    )
                }
            },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .agxPressScale(
                        interactionSource = stepInteraction,
                        pressedScale = 0.985f,
                        enabled = hasBody,
                        reducedMotion = reducedMotion,
                    )
                    .clickable(
                        interactionSource = stepInteraction,
                        indication = null,
                        enabled = hasBody,
                        role = Role.Button,
                    ) {
                        stepExpanded = !stepExpanded
                    }
                    .padding(vertical = AgxSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // Static GPU dot inside timeline to avoid N parallel frame loops across many tools
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(color = dotColor, shape = androidx.compose.foundation.shape.CircleShape),
                    )
                }

                Spacer(modifier = Modifier.width(AgxSpacing.sm))

                Icon(
                    imageVector = toolIcon(kind),
                    contentDescription = null,
                    tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    modifier = Modifier.size(16.dp),
                )

                Spacer(modifier = Modifier.width(AgxSpacing.sm))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title.ifBlank { item.name },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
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

                Spacer(modifier = Modifier.width(AgxSpacing.xs))

                OpticalPill(
                    containerColor = pillFill,
                    borderColor = pillBorder,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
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
                        contentDescription = if (stepExpanded) "Collapse step" else "Expand step",
                        tint = colors.textMuted,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = stepChevronRotation },
                    )
                }
            }

            AnimatedVisibility(
                visible = stepExpanded && hasBody,
                enter = stepEnter,
                exit = stepExit,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 28.dp, bottom = AgxSpacing.sm),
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

private fun buildToolGroupSummary(tools: ImmutableList<ToolCallItem>): String {
    val count = tools.size
    val running = tools.lastOrNull { it.status == ToolCallStatus.RUNNING }
    if (running != null) {
        val label = running.title.ifBlank { running.name }
        return if (count == 1) {
            "Running $label"
        } else {
            "$count tools - Running $label"
        }
    }
    val pending = tools.lastOrNull { it.status == ToolCallStatus.PENDING_APPROVAL }
    if (pending != null) {
        val noun = if (count == 1) "tool" else "tools"
        return "$count $noun - Awaiting approval"
    }
    val failedCount = tools.count { it.isError || it.status == ToolCallStatus.FAILED }
    if (failedCount > 0) {
        val noun = if (count == 1) "step" else "steps"
        return "$count tool $noun - $failedCount failed"
    }
    val anyDenied = tools.any { it.status == ToolCallStatus.DENIED }
    if (anyDenied) {
        val noun = if (count == 1) "step" else "steps"
        return "$count tool $noun - Denied"
    }
    val noun = if (count == 1) "step" else "steps"
    return "$count tool $noun completed"
}

/**
 * Expandable optical glass card for a single tool execution. Handles read/edit/write/run
 * tools with unified-diff coloring and degrades to a generic card for any unknown tool name
 * (forward compatible with newer agy versions). Static content only: 0fps when idle.
 */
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

/**
 * Fallback card for ACP events this client does not recognize yet (agy 1.5.19+).
 */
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

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = AgxTheme.colors.textMuted,
        maxLines = 1,
    )
}

@Composable
internal fun CodeBlock(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .horizontalScroll(rememberScrollState())
            .padding(AgxSpacing.sm),
    ) {
        SelectionContainer {
            Text(
                text = text,
                style = AgxTextStyles.codeBlock,
                color = if (textColor == Color.Unspecified) colors.textPrimary else textColor,
                softWrap = false,
            )
        }
    }
}

/**
 * Unified-diff renderer: added lines use diffAdd tokens, removed lines use diffRemove tokens,
 * hunk headers are muted. Shared by ToolCallCard and PermissionDialog.
 */
@Composable
internal fun DiffText(
    diff: String,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
    val annotated = remember(diff, colors) { buildDiffAnnotated(diff, colors) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .horizontalScroll(rememberScrollState())
            .padding(AgxSpacing.sm),
    ) {
        SelectionContainer {
            Text(
                text = annotated,
                style = AgxTextStyles.codeBlock,
                color = colors.textPrimary,
                softWrap = false,
            )
        }
    }
}

private fun buildDiffAnnotated(diff: String, colors: AgxColors): AnnotatedString {
    val lines = diff.lines()
    val shown = if (lines.size > MAX_DIFF_LINES) lines.take(MAX_DIFF_LINES) else lines
    return buildAnnotatedString {
        shown.forEachIndexed { index, line ->
            val style = when {
                line.startsWith("+++") || line.startsWith("---") || line.startsWith("@@") ->
                    SpanStyle(color = colors.textMuted)
                line.startsWith("+") ->
                    SpanStyle(color = colors.diffAddText, background = colors.diffAddBg)
                line.startsWith("-") ->
                    SpanStyle(color = colors.diffRemoveText, background = colors.diffRemoveBg)
                else -> SpanStyle(color = colors.textPrimary)
            }
            withStyle(style) { append(line) }
            if (index != shown.lastIndex) append("\n")
        }
        if (lines.size > shown.size) {
            append("\n")
            withStyle(SpanStyle(color = colors.textMuted)) {
                append("... ${lines.size - shown.size} more lines")
            }
        }
    }
}

private fun truncate(text: String, maxChars: Int): String =
    if (text.length <= maxChars) text else text.take(maxChars) + "\n... truncated"
