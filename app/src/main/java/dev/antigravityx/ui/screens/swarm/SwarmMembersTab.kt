package dev.antigravityx.ui.screens.swarm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.SwarmMember
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.ui.components.OndaMessageReveal
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

@Composable
internal fun SwarmMembersTab(
    swarm: SwarmSnapshot,
    onMentionAgent: (String) -> Unit,
    onViewMemberPosts: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var expandedMemberName by rememberSaveable { mutableStateOf<String?>(null) }

    val filteredMembers = remember(swarm.members, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            swarm.members
        } else {
            swarm.members.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.task.contains(q, ignoreCase = true) ||
                    it.model.contains(q, ignoreCase = true) ||
                    it.activity.contains(q, ignoreCase = true)
            }
        }
    }

    val coordinator = remember(filteredMembers) {
        filteredMembers.firstOrNull(::isCoordinatorMember)
    }
    val nonCoordinator = remember(filteredMembers) {
        filteredMembers.filterNot(::isCoordinatorMember)
    }
    val activeMembers = remember(nonCoordinator) {
        nonCoordinator.filter { !it.killed && it.state.equals("working", ignoreCase = true) }
    }
    val standingByMembers = remember(nonCoordinator) {
        nonCoordinator.filter {
            !it.killed &&
                !it.state.equals("working", ignoreCase = true) &&
                !it.state.equals("stopped", ignoreCase = true)
        }
    }
    val stoppedMembers = remember(nonCoordinator) {
        nonCoordinator.filter { it.killed || it.state.equals("stopped", ignoreCase = true) }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        SwarmSearchBar(
            query = searchQuery,
            placeholder = "Search members...",
            onQueryChange = { searchQuery = it },
        )

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = AgxSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            if (coordinator != null) {
                item(key = "coord_${coordinator.name}") {
                    OndaMessageReveal(key = "swarm_member_coord_${coordinator.name}") {
                        SwarmMemberDetailCard(
                            member = coordinator,
                            stage = resolveMemberStage(coordinator, swarm.messages),
                            isCoordinator = true,
                            isExpanded = expandedMemberName == coordinator.name,
                            onToggleExpand = {
                                expandedMemberName = if (expandedMemberName == coordinator.name) null else coordinator.name
                            },
                            onMention = { onMentionAgent(coordinator.name) },
                            onViewPosts = { onViewMemberPosts(coordinator.name) },
                        )
                    }
                }
            }

            if (activeMembers.isNotEmpty()) {
                item(key = "header_active") {
                    Text(
                        text = "ACTIVE ${activeMembers.size}",
                        style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textMuted,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                }
                items(items = activeMembers, key = { "active_${it.name}" }) { member ->
                    OndaMessageReveal(key = "swarm_member_active_${member.name}") {
                        SwarmMemberDetailCard(
                            member = member,
                            stage = resolveMemberStage(member, swarm.messages),
                            isCoordinator = false,
                            isExpanded = expandedMemberName == member.name,
                            onToggleExpand = {
                                expandedMemberName = if (expandedMemberName == member.name) null else member.name
                            },
                            onMention = { onMentionAgent(member.name) },
                            onViewPosts = { onViewMemberPosts(member.name) },
                        )
                    }
                }
            }

            if (standingByMembers.isNotEmpty()) {
                item(key = "header_standing_by") {
                    Text(
                        text = "STANDING BY ${standingByMembers.size}",
                        style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textMuted,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                }
                items(items = standingByMembers, key = { "stand_${it.name}" }) { member ->
                    OndaMessageReveal(key = "swarm_member_stand_${member.name}") {
                        SwarmMemberDetailCard(
                            member = member,
                            stage = resolveMemberStage(member, swarm.messages),
                            isCoordinator = false,
                            isExpanded = expandedMemberName == member.name,
                            onToggleExpand = {
                                expandedMemberName = if (expandedMemberName == member.name) null else member.name
                            },
                            onMention = { onMentionAgent(member.name) },
                            onViewPosts = { onViewMemberPosts(member.name) },
                        )
                    }
                }
            }

            if (stoppedMembers.isNotEmpty()) {
                item(key = "header_stopped") {
                    Text(
                        text = "STOPPED ${stoppedMembers.size}",
                        style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textMuted,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                }
                items(items = stoppedMembers, key = { "stop_${it.name}" }) { member ->
                    OndaMessageReveal(key = "swarm_member_stop_${member.name}") {
                        SwarmMemberDetailCard(
                            member = member,
                            stage = resolveMemberStage(member, swarm.messages),
                            isCoordinator = false,
                            isExpanded = expandedMemberName == member.name,
                            onToggleExpand = {
                                expandedMemberName = if (expandedMemberName == member.name) null else member.name
                            },
                            onMention = { onMentionAgent(member.name) },
                            onViewPosts = { onViewMemberPosts(member.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwarmMemberDetailCard(
    member: SwarmMember,
    stage: SwarmTaskStage,
    isCoordinator: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onMention: () -> Unit,
    onViewPosts: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(AgxRadius.md)
    val isWorking = stage == SwarmTaskStage.WORKING
    val isKilled = stage == SwarmTaskStage.KILLED
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.985f,
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isExpanded -> accent.copy(alpha = 0.55f)
            isWorking -> colors.accentPrismBlue.copy(alpha = 0.45f)
            else -> colors.borderSubtle
        },
        animationSpec = AgxMotion.standardSpec(reducedMotion),
        label = "member_detail_border",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(AgxMotion.standardSpec(reducedMotion))
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (isKilled) 0.62f else 1f
            }
            .clip(cardShape)
            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.66f else 0.88f))
            .border(1.dp, borderColor, cardShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleExpand()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            SwarmPixelAvatar(
                name = member.name,
                isCoordinator = isCoordinator,
                isWorking = isWorking,
                size = 38.dp,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "@${member.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isCoordinator) {
                            Text(
                                text = "Coordinator",
                                style = AgxTextStyles.badge,
                                color = colors.textMuted,
                            )
                        } else if (stage != SwarmTaskStage.RESTING) {
                            SwarmStageBadge(stage = stage)
                        }
                    }

                    val rightMeta = buildString {
                        if (member.model.isNotBlank()) append(member.model)
                        val seqVal = if (member.lastPostSeq > 0) member.lastPostSeq else member.lastReadSeq
                        if (seqVal > 0) {
                            if (isNotEmpty()) append(" · ")
                            append("#$seqVal")
                        }
                    }
                    if (rightMeta.isNotEmpty()) {
                        Text(
                            text = rightMeta,
                            style = AgxTextStyles.codeInline.copy(fontSize = 10.sp),
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (member.task.isNotBlank()) {
                    Text(
                        text = member.task,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = if (isExpanded) 5 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (member.activity.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = if (isWorking) colors.accentPrismBlue else colors.textMuted,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = member.activity,
                            style = AgxTextStyles.codeInline.copy(fontSize = 11.sp),
                            color = if (isWorking) colors.textPrimary else colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (member.lastPostPreview.isNotBlank()) {
                    Text(
                        text = member.lastPostPreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        maxLines = if (isExpanded) 4 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        AnimatedVisibility(visible = isExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                if (!isKilled) {
                    OpticalPill(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 38.dp),
                        containerColor = accent.copy(alpha = if (colors.isDark) 0.20f else 0.12f),
                        borderColor = accent.copy(alpha = 0.42f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMention()
                        },
                    ) {
                        Text(
                            text = "@mention ${member.name}",
                            style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                OpticalPill(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 38.dp),
                    containerColor = colors.surfaceSubtle,
                    borderColor = colors.borderHairline,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onViewPosts()
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forum,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "View posts",
                            style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
