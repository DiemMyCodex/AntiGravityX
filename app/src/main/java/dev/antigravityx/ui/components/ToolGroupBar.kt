package dev.antigravityx.ui.components

import androidx.compose.runtime.setValue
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.agxPressScale
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import androidx.compose.runtime.remember
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal const val MAX_OUTPUT_CHARS = 4_000
private const val WINDOWED_TOOL_THRESHOLD = 10
private const val WINDOWED_TOOL_RECENT_COUNT = 6

internal enum class ToolKind { READ, EDIT, WRITE, RUN, OTHER }

private enum class GroupStatusVisual { RUNNING, ERROR, WARNING, DONE }

internal fun toolKindOf(name: String): ToolKind {
    val n = name.lowercase()
    return when {
        "run" in n || "command" in n || "shell" in n || "bash" in n || "exec" in n -> ToolKind.RUN
        "edit" in n || "replace" in n || "patch" in n -> ToolKind.EDIT
        "write" in n || "create" in n -> ToolKind.WRITE
        "read" in n || "view" in n || "grep" in n || "list" in n || "search" in n || "find" in n -> ToolKind.READ
        else -> ToolKind.OTHER
    }
}

internal fun toolIcon(kind: ToolKind): ImageVector = when (kind) {
    ToolKind.READ -> Icons.Rounded.Description
    ToolKind.EDIT -> Icons.Rounded.Edit
    ToolKind.WRITE -> Icons.Rounded.Save
    ToolKind.RUN -> Icons.Rounded.Terminal
    ToolKind.OTHER -> Icons.Rounded.Build
}

internal fun statusLabel(item: ToolCallItem): String = when (item.status) {
    ToolCallStatus.RUNNING -> "Running"
    ToolCallStatus.COMPLETED -> if (item.isError) "Failed" else "Done"
    ToolCallStatus.FAILED -> "Failed"
    ToolCallStatus.DENIED -> "Denied"
    ToolCallStatus.PENDING_APPROVAL -> "Awaiting approval"
}

internal fun statusColors(item: ToolCallItem, colors: AgxColors): Triple<Color, Color, Color> {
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

    val sheenProgress = remember { mutableFloatStateOf(0f) }
    val animateRunningSheen = anyRunning && !reducedMotion
    LaunchedEffect(animateRunningSheen) {
        if (!animateRunningSheen) {
            sheenProgress.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    sheenProgress.floatValue = (sheenProgress.floatValue + dt * 0.58f) % 1f
                }
                lastNanos = frameNanos
            }
        }
    }

    OpticalSurface(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                if (animateRunningSheen && size.width > 0f) {
                    val prog = sheenProgress.floatValue
                    val bandW = size.width * 0.36f
                    val startX = -bandW + (size.width + bandW * 2f) * prog
                    val radiusPx = AgxRadius.md.toPx()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.12f else 0.09f),
                                Color.Transparent,
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(startX + bandW, size.height),
                        ),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                    )
                }
            },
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
internal fun StaggeredStepReveal(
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

private val TOOL_WHITESPACE_REGEX = Regex("\\s+")

private fun isGenericToolDisplay(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.isEmpty() ||
        trimmed.equals("tool", ignoreCase = true) ||
        trimmed.equals("tool call", ignoreCase = true) ||
        trimmed.equals("other", ignoreCase = true)
}

@Composable
internal fun ToolTimelineStep(
    item: ToolCallItem,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val kind = remember(item.name, item.title, item.argumentsSummary) {
        val base = toolKindOf(item.name)
        if (base != ToolKind.OTHER) base else toolKindOf(item.title)
    }
    val cleanRawTitle = item.title.trim()
    val cleanRawName = item.name.trim()
    val cleanArgs = item.argumentsSummary.trim()
    val normalizedTitle = cleanRawTitle.replace(TOOL_WHITESPACE_REGEX, " ")
    val normalizedArgs = cleanArgs.replace(TOOL_WHITESPACE_REGEX, " ")
    val isTitleDuplicatingArgs = cleanArgs.isNotEmpty() && (
        normalizedTitle.equals(normalizedArgs, ignoreCase = true) ||
            (normalizedArgs.length >= 12 && normalizedTitle.contains(normalizedArgs, ignoreCase = true))
        )
    val displayTitle = when {
        kind == ToolKind.RUN && isTitleDuplicatingArgs -> "Run command"
        !isGenericToolDisplay(cleanRawTitle) -> cleanRawTitle
        !isGenericToolDisplay(cleanRawName) -> cleanRawName
        cleanArgs.isNotEmpty() -> if (kind == ToolKind.RUN) {
            "Run command"
        } else {
            cleanArgs.lineSequence().firstOrNull()?.take(64)?.trim().orEmpty().ifBlank { "Tool step" }
        }
        else -> "Tool step"
    }
    val displaySubtitle = when {
        cleanArgs.isEmpty() -> ""
        displayTitle.replace(TOOL_WHITESPACE_REGEX, " ").equals(normalizedArgs, ignoreCase = true) -> ""
        displayTitle != "Run command" && isTitleDuplicatingArgs -> ""
        else -> cleanArgs
    }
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
                        text = displayTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (displaySubtitle.isNotEmpty()) {
                        Text(
                            text = displaySubtitle,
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

internal fun buildToolGroupSummary(tools: ImmutableList<ToolCallItem>): String {
    val count = tools.size
    val running = tools.lastOrNull { it.status == ToolCallStatus.RUNNING }
    if (running != null) {
        val label = running.title.takeIf { !isGenericToolDisplay(it) }
            ?: running.name.takeIf { !isGenericToolDisplay(it) }
            ?: "step"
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

