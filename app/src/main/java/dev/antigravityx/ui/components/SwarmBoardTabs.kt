package dev.antigravityx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.SwarmBoardMessage
import dev.antigravityx.model.SwarmMember
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.SwarmThread
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

internal val SWARM_MENTION_REGEX = Regex("@[A-Za-z0-9_#-]+")
internal val SWARM_SEQ_REGEX = Regex("#\\d+")

private fun memberAccentColor(name: String, colors: AgxColors): Color {
    val palette = listOf(
        colors.accentPrismBlue,
        colors.accentPrimary,
        colors.accentSecondary,
        colors.success,
        colors.warning,
    )
    val index = (name.lowercase().hashCode() and 0x7fffffff) % palette.size
    return palette[index]
}

private fun memberInitials(name: String): String {
    val cleaned = name.trim().removePrefix("@")
    if (cleaned.isEmpty()) return "?"
    val parts = cleaned.split('-', '_').filter { it.isNotEmpty() }
    return if (parts.size >= 2) {
        "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
    } else {
        cleaned.take(2).uppercase()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SwarmOverviewTab(
    swarm: SwarmSnapshot,
    onSelectMember: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val cardShape = RoundedCornerShape(AgxRadius.md)
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        if (swarm.goalTitle.isNotBlank() || swarm.goalLine.isNotBlank()) {
            item(key = "goal") {
                OndaMessageReveal(key = "swarm_goal_${swarm.swarmId}") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.78f))
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        accent.copy(alpha = 0.55f),
                                        colors.accentPrismBlue.copy(alpha = 0.35f),
                                        colors.borderHairline,
                                    ),
                                ),
                                shape = cardShape,
                            )
                            .padding(AgxSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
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
                                    style = AgxTextStyles.badge.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accent,
                                )
                            }
                            if (swarm.workingCount > 0) {
                                OndaWaveLoader(
                                    isActive = true,
                                    barCount = 4,
                                    accentColor = colors.success,
                                )
                            }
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

        item(key = "roster_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ROSTER (${swarm.members.size})",
                    style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textMuted,
                )
                Text(
                    text = "Tap agent to @mention",
                    style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                    color = colors.textMuted,
                )
            }
        }

        items(items = swarm.members, key = { it.name }) { member ->
            OndaMessageReveal(key = "swarm_member_${member.name}") {
                SwarmMemberCard(
                    member = member,
                    onClick = { onSelectMember(member.name) },
                )
            }
        }

        if (swarm.threads.isNotEmpty()) {
            item(key = "threads_header") {
                Text(
                    text = "WORK THREADS (${swarm.threads.size})",
                    style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(items = swarm.threads, key = { it.id.ifBlank { it.title } }) { thread ->
                OndaMessageReveal(key = "swarm_thread_${thread.id.ifBlank { thread.title }}") {
                    SwarmThreadCard(
                        thread = thread,
                        onSelectWorker = onSelectMember,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwarmMemberCard(
    member: SwarmMember,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(AgxRadius.md)
    val isWorking = !member.killed && member.state.equals("working", ignoreCase = true)
    val isKilled = member.killed || member.state.equals("killed", ignoreCase = true)
    val (stateLabel, stateColor, stateBg) = when {
        isKilled -> Triple("Killed", colors.error, colors.errorSurface)
        isWorking -> Triple("Working", colors.success, colors.successSurface)
        member.state.equals("stopped", ignoreCase = true) ->
            Triple("Stopped", colors.warning, colors.warningSurface)
        else -> Triple("Waiting", colors.textSecondary, colors.surfaceSubtle)
    }

    val avatarColor = memberAccentColor(member.name, colors)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.985f,
    )
    val borderColor by animateColorAsState(
        targetValue = if (isWorking) {
            colors.success.copy(alpha = 0.45f)
        } else {
            colors.borderSubtle
        },
        animationSpec = AgxMotion.standardSpec(reducedMotion),
        label = "swarm_member_border",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (isKilled) 0.62f else 1f
            }
            .clip(cardShape)
            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.58f else 0.84f))
            .border(1.dp, borderColor, cardShape)
            .clickable(
                enabled = !isKilled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Box(
            modifier = Modifier.size(34.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(avatarColor.copy(alpha = if (colors.isDark) 0.22f else 0.14f))
                    .border(1.dp, avatarColor.copy(alpha = 0.42f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = memberInitials(member.name),
                    style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = avatarColor,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                OndaOrbitalPulse(
                    isActive = isWorking,
                    color = stateColor,
                    modifier = Modifier.size(12.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "@${member.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (member.role.equals("coordinator", ignoreCase = true)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(colors.accentPrimary.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Lead",
                            style = AgxTextStyles.badge.copy(fontSize = 9.5.sp),
                            color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                        )
                    }
                }
            }
            if (member.task.isNotBlank()) {
                Text(
                    text = member.task,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (member.model.isNotBlank()) {
                Text(
                    text = member.model,
                    style = AgxTextStyles.codeInline.copy(fontSize = 10.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(AgxRadius.pill))
                .background(stateBg)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stateLabel,
                style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = stateColor,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwarmThreadCard(
    thread: SwarmThread,
    onSelectWorker: (String) -> Unit,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(AgxRadius.md)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surfaceSubtle.copy(alpha = 0.68f))
            .border(1.dp, colors.borderSubtle, cardShape)
            .padding(AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = thread.title.ifBlank { thread.id },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (thread.goal.isNotBlank()) {
            Text(
                text = thread.goal,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (thread.tasks.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                thread.tasks.forEach { workerName ->
                    val pillColor = memberAccentColor(workerName, colors)
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 32.dp)
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(colors.surfaceGlassElevated)
                            .border(1.dp, pillColor.copy(alpha = 0.35f), RoundedCornerShape(AgxRadius.pill))
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectWorker(workerName)
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "@$workerName",
                            style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SwarmMessagesTab(
    messages: List<SwarmBoardMessage>,
    onSelectAgent: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    var selectedFilter by rememberSaveable { mutableStateOf("ALL") }

    if (messages.isEmpty()) {
        Box(
            modifier = modifier
                .defaultMinSize(minHeight = 140.dp)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Forum,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = "No board messages yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            }
        }
        return
    }

    val distinctAgents = remember(messages) {
        messages.mapNotNull { it.agent.trim().takeIf { a -> a.isNotEmpty() } }.distinct().take(6)
    }

    val filteredMessages = remember(messages, selectedFilter) {
        val reversed = messages.reversed()
        when (selectedFilter) {
            "ALL" -> reversed
            "DONE" -> reversed.filter {
                it.text.contains("[done]", ignoreCase = true) ||
                    it.kind.equals("done", ignoreCase = true)
            }
            "ALERTS" -> reversed.filter {
                it.text.contains("[stall]", ignoreCase = true) ||
                    it.text.contains("[quota]", ignoreCase = true) ||
                    it.kind.contains("error", ignoreCase = true) ||
                    it.kind.contains("warn", ignoreCase = true)
            }
            else -> reversed.filter { it.agent.equals(selectedFilter, ignoreCase = true) }
        }
    }

    val cardShape = RoundedCornerShape(AgxRadius.md)
    val mentionColor = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            val baseFilters = listOf(
                "ALL" to "All (${messages.size})",
                "DONE" to "Done",
                "ALERTS" to "Alerts",
            ) + distinctAgents.map { it to "@$it" }

            items(items = baseFilters, key = { it.first }) { (key, label) ->
                val isSelected = selectedFilter == key
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) accent.copy(alpha = 0.22f) else colors.surfaceSubtle,
                    animationSpec = AgxMotion.snappySpec(reducedMotion),
                    label = "board_filter_bg",
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(AgxRadius.pill))
                        .background(bgColor)
                        .border(
                            1.dp,
                            if (isSelected) accent.copy(alpha = 0.55f) else colors.borderSubtle,
                            RoundedCornerShape(AgxRadius.pill),
                        )
                        .clickable(
                            role = Role.Tab,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedFilter = key
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = AgxTextStyles.badge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) colors.textPrimary else colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            items(items = filteredMessages, key = { "${it.seq}_${it.agent}" }) { msg ->
                OndaMessageReveal(key = "board_msg_${msg.seq}_${msg.agent}") {
                    val agentName = msg.agent.ifBlank { "system" }
                    val avatarColor = memberAccentColor(agentName, colors)
                    val isDonePost = msg.text.contains("[done]", ignoreCase = true)
                    val isAlertPost = msg.text.contains("[stall]", ignoreCase = true) ||
                        msg.text.contains("[quota]", ignoreCase = true)
                    val msgBorder = when {
                        isAlertPost -> colors.warning.copy(alpha = 0.45f)
                        isDonePost -> colors.success.copy(alpha = 0.45f)
                        else -> colors.borderSubtle
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.58f else 0.84f))
                            .border(1.dp, msgBorder, cardShape)
                            .padding(AgxSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(avatarColor.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = memberInitials(agentName),
                                        style = AgxTextStyles.badge.copy(
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = avatarColor,
                                    )
                                }
                                Text(
                                    text = "#${msg.seq}",
                                    style = AgxTextStyles.codeInline.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = colors.accentPrismBlue,
                                )
                                Text(
                                    text = "@$agentName",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable(
                                        role = Role.Button,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectAgent(agentName)
                                        },
                                    ),
                                )
                                if (isDonePost) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(AgxRadius.pill))
                                            .background(colors.successSurface)
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = "DONE",
                                            style = AgxTextStyles.badge.copy(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = colors.success,
                                        )
                                    }
                                } else if (isAlertPost) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(AgxRadius.pill))
                                            .background(colors.warningSurface)
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = "ALERT",
                                            style = AgxTextStyles.badge.copy(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = colors.warning,
                                        )
                                    }
                                } else if (msg.kind.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(AgxRadius.pill))
                                            .background(colors.surfaceSubtle)
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = msg.kind,
                                            style = AgxTextStyles.badge.copy(fontSize = 9.5.sp),
                                            color = colors.textMuted,
                                        )
                                    }
                                }
                            }
                            if (msg.time.isNotBlank()) {
                                Text(
                                    text = msg.time.takeLast(8),
                                    style = AgxTextStyles.codeInline.copy(fontSize = 10.sp),
                                    color = colors.textMuted,
                                )
                            }
                        }

                        val styled = remember(msg.text, mentionColor, colors.accentPrismBlue) {
                            buildAnnotatedString {
                                val tokens = (SWARM_MENTION_REGEX.findAll(msg.text).map { it to true } +
                                    SWARM_SEQ_REGEX.findAll(msg.text).map { it to false })
                                    .sortedBy { it.first.range.first }
                                var cursor = 0
                                for ((match, isMention) in tokens) {
                                    if (match.range.first < cursor) continue
                                    if (match.range.first > cursor) {
                                        append(msg.text.substring(cursor, match.range.first))
                                    }
                                    withStyle(
                                        SpanStyle(
                                            color = if (isMention) mentionColor else colors.accentPrismBlue,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                    ) {
                                        append(match.value)
                                    }
                                    cursor = match.range.last + 1
                                }
                                if (cursor < msg.text.length) {
                                    append(msg.text.substring(cursor))
                                }
                            }
                        }

                        SelectionContainer {
                            Text(
                                text = styled,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}
