package dev.antigravityx.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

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
