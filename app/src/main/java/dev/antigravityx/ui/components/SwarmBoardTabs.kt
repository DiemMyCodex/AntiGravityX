package dev.antigravityx.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

internal val SWARM_MENTION_REGEX = Regex("@[A-Za-z0-9_#-]+")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SwarmOverviewTab(
    swarm: SwarmSnapshot,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val cardShape = RoundedCornerShape(AgxRadius.md)

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        if (swarm.goalTitle.isNotBlank() || swarm.goalLine.isNotBlank()) {
            item(key = "goal") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(colors.surfaceSubtle.copy(alpha = 0.72f))
                        .border(1.dp, colors.borderHairline, cardShape)
                        .padding(AgxSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "GOAL",
                        style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    )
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

        item(key = "roster_header") {
            Text(
                text = "ROSTER",
                style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = colors.textMuted,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        items(items = swarm.members, key = { it.name }) { member ->
            SwarmMemberCard(member = member)
        }

        if (swarm.threads.isNotEmpty()) {
            item(key = "threads_header") {
                Text(
                    text = "WORK THREADS",
                    style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(items = swarm.threads, key = { it.id.ifBlank { it.title } }) { thread ->
                SwarmThreadCard(thread = thread)
            }
        }
    }
}

@Composable
private fun SwarmMemberCard(member: SwarmMember) {
    val colors = AgxTheme.colors
    val cardShape = RoundedCornerShape(AgxRadius.md)
    val isWorking = !member.killed && member.state.equals("working", ignoreCase = true)
    val (stateLabel, stateColor, stateBg) = when {
        member.killed || member.state.equals("killed", ignoreCase = true) ->
            Triple("Killed", colors.error, colors.errorSurface)
        isWorking ->
            Triple("Working", colors.success, colors.successSurface)
        member.state.equals("stopped", ignoreCase = true) ->
            Triple("Stopped", colors.warning, colors.warningSurface)
        else ->
            Triple("Waiting", colors.textSecondary, colors.surfaceSubtle)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.55f else 0.78f))
            .border(1.dp, colors.borderSubtle, cardShape)
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        OndaOrbitalPulse(
            isActive = isWorking,
            color = stateColor,
            modifier = Modifier.size(14.dp),
        )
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
private fun SwarmThreadCard(thread: SwarmThread) {
    val colors = AgxTheme.colors
    val cardShape = RoundedCornerShape(AgxRadius.md)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surfaceSubtle.copy(alpha = 0.65f))
            .border(1.dp, colors.borderSubtle, cardShape)
            .padding(AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(colors.surfaceGlassElevated)
                            .border(1.dp, colors.borderHairline, RoundedCornerShape(AgxRadius.pill))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "@$workerName",
                            style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                            color = colors.textSecondary,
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
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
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

    val cardShape = RoundedCornerShape(AgxRadius.md)
    val mentionColor = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        items(items = messages.reversed(), key = { "${it.seq}_${it.agent}" }) { msg ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.55f else 0.78f))
                    .border(1.dp, colors.borderSubtle, cardShape)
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
                    ) {
                        Text(
                            text = "#${msg.seq}",
                            style = AgxTextStyles.codeInline.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = colors.accentPrismBlue,
                        )
                        Text(
                            text = "@${msg.agent.ifBlank { "system" }}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                        if (msg.kind.isNotBlank()) {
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

                val styled = remember(msg.text, mentionColor) {
                    buildAnnotatedString {
                        var cursor = 0
                        for (match in SWARM_MENTION_REGEX.findAll(msg.text)) {
                            if (match.range.first > cursor) {
                                append(msg.text.substring(cursor, match.range.first))
                            }
                            withStyle(SpanStyle(color = mentionColor, fontWeight = FontWeight.SemiBold)) {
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
