package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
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
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

private val SWARM_MENTION_REGEX = Regex("@[A-Za-z0-9_#-]+")

/**
 * Compact floating Swarm bar anchored above the composer (mobile equivalent of Termux CLI's
 * `Swarm(...) · alt+s board · alt+x dismiss` strip).
 */
@Composable
fun SwarmStatusStrip(
    swarm: SwarmSnapshot,
    onOpenBoard: () -> Unit,
    onDismissStrip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val hasWorking = swarm.workingCount > 0
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.98f,
    )

    OpticalSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.md)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        cornerRadius = AgxRadius.pill,
        blurRadius = 20.dp,
        elevation = AgxElevation.card,
        elevated = true,
        frostedBackdrop = true,
        borderColor = accent.copy(alpha = if (hasWorking) 0.55f else 0.30f),
        contentPadding = PaddingValues(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenBoard()
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            OndaOrbitalPulse(
                isActive = hasWorking,
                color = if (hasWorking) colors.success else accent,
                modifier = Modifier.size(14.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Swarm: ${swarm.title}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${swarm.workingCount} working · ${swarm.waitingCount} waiting · #${swarm.head} board",
                    style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OpticalPill(
                containerColor = accent.copy(alpha = if (colors.isDark) 0.24f else 0.13f),
                borderColor = accent.copy(alpha = 0.45f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenBoard()
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Board",
                        style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismissStrip()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceSubtle.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss swarm strip (Alt+X)",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Dedicated Obsidian-Prism frosted glass Swarm UI sheet (equivalent to Termux `alt+s` board view
 * and `alt+x` dismiss). Displays live Overview (Goal, Threads, Member Roster) and live `#seq`
 * message board backed directly by `.system_generated/swarm/{members,plan,board}`.
 */
@Composable
fun SwarmBoardSheet(
    swarm: SwarmSnapshot,
    isTurnActive: Boolean = false,
    onRefresh: () -> Unit,
    onDismissStrip: () -> Unit,
    onSendToSwarm: (String) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var draftNote by rememberSaveable { mutableStateOf("") }

    AgxFrostedBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AgxSpacing.lg)
                .padding(bottom = AgxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        colors.accentPrismBlue.copy(alpha = 0.24f),
                                        colors.accentPrimary.copy(alpha = 0.24f),
                                    ),
                                ),
                                shape = RoundedCornerShape(AgxRadius.sm),
                            )
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(AgxRadius.sm)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = swarm.title.ifBlank { "Swarm Board" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${swarm.workingCount} working · ${swarm.waitingCount} waiting · Alt+S / Alt+X",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.8f))
                            .border(1.dp, colors.borderHairline, CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRefresh()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh swarm board",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }

                    OpticalPill(
                        containerColor = colors.surfaceSubtle.copy(alpha = 0.8f),
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismissStrip()
                            dismiss()
                        },
                    ) {
                        Text(
                            text = "Hide",
                            style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.8f))
                            .border(1.dp, colors.borderHairline, CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dismiss()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close swarm board",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            // Segmented Tabs: Overview | Board (#N)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AgxRadius.pill))
                    .background(colors.surfaceSubtle)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(AgxRadius.pill))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val tabs = listOf(
                    0 to "Overview (${swarm.members.size})",
                    1 to "Board (#${swarm.messages.size})",
                )
                tabs.forEach { (idx, label) ->
                    val isSelected = selectedTab == idx
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) colors.surfaceGlassElevated else Color.Transparent,
                        animationSpec = AgxMotion.snappySpec(reducedMotion),
                        label = "swarm_tab_bg",
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) colors.textPrimary else colors.textMuted,
                        animationSpec = AgxMotion.snappySpec(reducedMotion),
                        label = "swarm_tab_text",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(bg)
                            .clickable(
                                role = Role.Tab,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedTab = idx
                                },
                            )
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Tab Body
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(AgxMotion.snappySpring()) togetherWith fadeOut(AgxMotion.snappySpring())
                    }
                },
                label = "swarm_board_tab_content",
            ) { tab ->
                if (tab == 0) {
                    SwarmOverviewTab(
                        swarm = swarm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 400.dp),
                    )
                } else {
                    SwarmMessagesTab(
                        messages = swarm.messages,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 400.dp),
                    )
                }
            }

            HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

            // Quick Coordinator Instruction Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                OutlinedTextField(
                    value = draftNote,
                    onValueChange = { draftNote = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = if (isTurnActive) {
                                "Queue instruction for coordinator..."
                            } else {
                                "Direct swarm or coordinator..."
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall,
                )
                val canSend = draftNote.trim().isNotEmpty()
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) colors.accentPrimary else colors.surfaceSubtle,
                        )
                        .clickable(
                            enabled = canSend,
                            role = Role.Button,
                            onClick = {
                                val text = draftNote.trim()
                                if (text.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    draftNote = ""
                                    dismiss()
                                    onSendToSwarm(text)
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Send,
                        contentDescription = "Send to swarm",
                        tint = if (canSend) colors.textOnAccent else colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwarmOverviewTab(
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
private fun SwarmMessagesTab(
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
