package dev.antigravityx.ui.screens.swarm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.ui.components.OndaMessageReveal
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.SwarmRatioBar
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

@Composable
internal fun SwarmOverviewTab(
    swarm: SwarmSnapshot,
    summary: SwarmSummary,
    onSelectWorkerFilter: (String) -> Unit,
    onMentionAgent: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
    val cardShape = RoundedCornerShape(AgxRadius.md)
    var goalExpanded by rememberSaveable(swarm.swarmId) { mutableStateOf(false) }
    val expandedThreads = remember { mutableStateMapOf<String, Boolean>() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        if (summary.runningTasks.isNotEmpty()) {
            item(key = "running_card") {
                OndaMessageReveal(key = "swarm_running_${swarm.swarmId}") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.72f else 0.90f))
                            .border(
                                width = 1.dp,
                                color = if (swarm.workingCount > 0) {
                                    colors.accentPrismBlue.copy(alpha = 0.42f)
                                } else {
                                    colors.borderHairline
                                },
                                shape = cardShape,
                            )
                            .padding(vertical = AgxSpacing.sm),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AgxSpacing.md, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                        ) {
                            OndaOrbitalPulse(
                                isActive = swarm.workingCount > 0,
                                color = if (swarm.workingCount > 0) colors.accentPrismBlue else accent,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = if (swarm.workingCount > 0) {
                                    "Running"
                                } else {
                                    "Tasks"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = "${summary.runningTasks.size}",
                                style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textMuted,
                            )
                        }

                        summary.runningTasks.forEachIndexed { idx, task ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = colors.borderSubtle.copy(alpha = 0.65f),
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(horizontal = AgxSpacing.md),
                                )
                            }
                            SwarmOverviewTaskRow(
                                task = task,
                                onClick = { onSelectWorkerFilter(task.member.name) },
                                onPillClick = { onMentionAgent(task.member.name) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "progress_summary") {
            val chevronRot by animateFloatAsState(
                targetValue = if (goalExpanded) 180f else 0f,
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "swarm_goal_chevron",
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(AgxMotion.standardSpec(reducedMotion))
                    .clip(cardShape)
                    .background(colors.surfaceSubtle.copy(alpha = 0.78f))
                    .border(1.dp, colors.borderHairline, cardShape)
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            goalExpanded = !goalExpanded
                        },
                    )
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .border(
                                    width = 1.6.dp,
                                    color = if (summary.doneTaskCount > 0 && summary.doneTaskCount >= summary.totalTaskCount) {
                                        colors.success
                                    } else {
                                        colors.accentPrismBlue
                                    },
                                    shape = CircleShape,
                                ),
                        )
                        Text(
                            text = "${summary.doneTaskCount} of ${summary.totalTaskCount} tasks done",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val rightMeta = buildString {
                            if (summary.inReviewCount > 0) {
                                append("${summary.inReviewCount} in review")
                            }
                            if (summary.openThreadCount > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("${summary.openThreadCount} thread")
                                if (summary.openThreadCount != 1) append("s")
                                append(" open")
                            }
                        }
                        if (rightMeta.isNotEmpty()) {
                            Text(
                                text = rightMeta,
                                style = AgxTextStyles.badge,
                                color = if (summary.inReviewCount > 0) colors.accentPrismBlue else colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (goalExpanded) "Collapse goal" else "Expand goal",
                            tint = colors.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = chevronRot },
                        )
                    }
                }

                SwarmRatioBar(swarm = swarm)

                AnimatedVisibility(visible = goalExpanded && (swarm.goalTitle.isNotBlank() || swarm.goalLine.isNotBlank())) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "GOAL",
                                style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = accent,
                            )
                        }
                        if (swarm.goalTitle.isNotBlank()) {
                            SelectionContainer {
                                Text(
                                    text = swarm.goalTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                        if (swarm.goalLine.isNotBlank()) {
                            SelectionContainer {
                                Text(
                                    text = swarm.goalLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (summary.threads.isNotEmpty()) {
            item(key = "threads_section_header") {
                Text(
                    text = "Threads",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary,
                )
            }

            items(items = summary.threads, key = { it.id }) { thread ->
                val isOpen = expandedThreads[thread.id] ?: true
                val chevronRot by animateFloatAsState(
                    targetValue = if (isOpen) 180f else 0f,
                    animationSpec = AgxMotion.snappySpec(reducedMotion),
                    label = "thread_chevron_${thread.id}",
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(AgxMotion.standardSpec(reducedMotion))
                        .clip(cardShape)
                        .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.68f else 0.88f))
                        .border(1.dp, colors.borderHairline, cardShape),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    expandedThreads[thread.id] = !isOpen
                                },
                            )
                            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (thread.statusLabel.equals("Done", ignoreCase = true)) {
                                            colors.success
                                        } else {
                                            colors.accentPrismBlue
                                        },
                                    ),
                            )
                            Text(
                                text = thread.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = thread.statusLabel,
                                style = AgxTextStyles.badge,
                                color = colors.textMuted,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "${thread.doneCount}/${thread.totalCount}",
                                style = AgxTextStyles.codeInline.copy(fontSize = 11.sp),
                                color = colors.textMuted,
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (isOpen) "Collapse thread" else "Expand thread",
                                tint = colors.textMuted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = chevronRot },
                            )
                        }
                    }

                    AnimatedVisibility(visible = isOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = AgxSpacing.xs),
                        ) {
                            if (thread.goal.isNotBlank()) {
                                Text(
                                    text = thread.goal,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                    modifier = Modifier.padding(
                                        start = AgxSpacing.md,
                                        end = AgxSpacing.md,
                                        bottom = 4.dp,
                                    ),
                                )
                            }
                            thread.tasks.forEachIndexed { idx, task ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        color = colors.borderSubtle.copy(alpha = 0.55f),
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(horizontal = AgxSpacing.md),
                                    )
                                }
                                SwarmOverviewTaskRow(
                                    task = task,
                                    showActivity = false,
                                    onClick = { onSelectWorkerFilter(task.member.name) },
                                    onPillClick = { onMentionAgent(task.member.name) },
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "team_section") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
            ) {
                Text(
                    text = "The team",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary,
                )

                val lead = summary.coordinator
                if (lead != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.70f else 0.90f))
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFFF59E0B).copy(alpha = 0.45f),
                                        colors.borderHairline,
                                    ),
                                ),
                                shape = cardShape,
                            )
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectWorkerFilter(lead.name)
                                },
                            )
                            .padding(AgxSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                    ) {
                        SwarmPixelAvatar(
                            name = lead.name,
                            isCoordinator = true,
                            isWorking = lead.state.equals("working", ignoreCase = true),
                            size = 42.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Coordinator",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = lead.lastPostPreview.ifBlank {
                                    lead.activity.ifBlank { "Coordinating wave progress" }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    item(key = "team_all") {
                        Column(
                            modifier = Modifier
                                .width(64.dp)
                                .clip(RoundedCornerShape(AgxRadius.sm))
                                .clickable(
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectWorkerFilter("ALL")
                                    },
                                )
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceSubtle)
                                    .border(1.dp, colors.borderHairline, RoundedCornerShape(12.dp))
                                    .padding(6.dp),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(14.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(colors.accentPrismBlue),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(14.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color(0xFFEC4899)),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(14.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color(0xFF06B6D4)),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(14.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(colors.accentPrimary),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "All",
                                style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }

                    items(items = summary.workers, key = { "team_tile_${it.name}" }) { worker ->
                        Column(
                            modifier = Modifier
                                .width(66.dp)
                                .clip(RoundedCornerShape(AgxRadius.sm))
                                .clickable(
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectWorkerFilter(worker.name)
                                    },
                                )
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SwarmPixelAvatar(
                                name = worker.name,
                                isCoordinator = false,
                                isWorking = !worker.killed && worker.state.equals("working", ignoreCase = true),
                                size = 44.dp,
                            )
                            Text(
                                text = "@${worker.name}",
                                style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwarmOverviewTaskRow(
    task: SwarmTaskSummary,
    showActivity: Boolean = true,
    onClick: () -> Unit,
    onPillClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .clickable(
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .size(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (task.stage) {
                SwarmTaskStage.DONE -> Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Done",
                    tint = colors.success,
                    modifier = Modifier.size(15.dp),
                )
                SwarmTaskStage.WORKING -> OndaOrbitalPulse(
                    isActive = true,
                    color = colors.accentPrismBlue,
                    modifier = Modifier.size(12.dp),
                )
                else -> Box(
                    modifier = Modifier
                        .size(13.dp)
                        .border(
                            width = 1.5.dp,
                            color = if (task.stage == SwarmTaskStage.IN_REVIEW) {
                                colors.accentPrismBlue
                            } else {
                                colors.textMuted.copy(alpha = 0.7f)
                            },
                            shape = CircleShape,
                        ),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (showActivity && task.activity.isNotBlank()) {
                Text(
                    text = task.activity,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (task.stage == SwarmTaskStage.IN_REVIEW || task.stage == SwarmTaskStage.DONE) {
                SwarmStageBadge(stage = task.stage)
            }
            SwarmWorkerPill(
                name = task.member.name,
                isCoordinator = task.isCoordinator,
                isWorking = task.stage == SwarmTaskStage.WORKING,
                onClick = onPillClick,
            )
        }
    }
}
