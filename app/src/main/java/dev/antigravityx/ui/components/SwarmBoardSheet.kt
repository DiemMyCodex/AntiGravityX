package dev.antigravityx.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

@Composable
internal fun SwarmRatioBar(
    swarm: SwarmSnapshot,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val total = swarm.members.size.coerceAtLeast(1)
    val workingTarget = swarm.workingCount.toFloat() / total.toFloat()
    val waitingTarget = swarm.waitingCount.toFloat() / total.toFloat()

    val workingFrac by animateFloatAsState(
        targetValue = workingTarget.coerceIn(0f, 1f),
        animationSpec = AgxMotion.standardSpec(reducedMotion),
        label = "swarm_working_frac",
    )
    val waitingFrac by animateFloatAsState(
        targetValue = (workingTarget + waitingTarget).coerceIn(0f, 1f),
        animationSpec = AgxMotion.standardSpec(reducedMotion),
        label = "swarm_waiting_frac",
    )
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(AgxRadius.pill))
            .background(colors.surfaceSubtle),
    ) {
        if (waitingFrac > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(waitingFrac)
                    .fillMaxHeight()
                    .background(accent.copy(alpha = 0.55f)),
            )
        }
        if (workingFrac > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(workingFrac)
                    .fillMaxHeight()
                    .background(colors.success),
            )
        }
    }
}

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
        cornerRadius = AgxRadius.lg,
        blurRadius = 20.dp,
        elevation = AgxElevation.card,
        elevated = true,
        frostedBackdrop = true,
        animateColors = true,
        borderColor = if (hasWorking) colors.success.copy(alpha = 0.55f) else accent.copy(alpha = 0.34f),
        contentPadding = PaddingValues(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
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
                        text = "Swarm: ${swarm.title.ifBlank { "Active" }}",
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
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenBoard()
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (hasWorking) {
                            OndaWaveLoader(
                                isActive = true,
                                barCount = 3,
                                accentColor = colors.success,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = "Open",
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

            SwarmRatioBar(swarm = swarm)
        }
    }
}

