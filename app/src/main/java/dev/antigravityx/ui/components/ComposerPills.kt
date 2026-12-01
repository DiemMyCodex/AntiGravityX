package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxTheme

private val EFFORT_SUFFIX_REGEX = Regex(
    "\\s*\\((low|medium|high|xhigh|ultra|max)\\)\\s*$",
    RegexOption.IGNORE_CASE,
)

@Composable
internal fun ModelChip(
    model: ModelInfo?,
    baseName: String,
    isPickerOpen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.96f,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isPickerOpen) 180f else 0f,
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "agx_model_chevron_rotation",
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics {
                contentDescription = "Model $baseName"
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(shape)
                .background(colors.surfaceSubtle)
                .border(width = 1.dp, color = colors.borderHairline, shape = shape)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModelFamilyGlyph(
                family = model?.family.orEmpty(),
                modelId = model?.id.orEmpty(),
                isSelected = true,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            AnimatedContent(
                targetState = baseName,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(AgxMotion.snappySpring()) + slideInVertically(AgxMotion.snappySpring()) { it / 3 }) togetherWith
                            (fadeOut(AgxMotion.snappySpring()) + slideOutVertically(AgxMotion.snappySpring()) { -it / 3 })
                    }
                },
                modifier = Modifier.weight(1f),
                label = "agx_model_chip_name",
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Choose model",
                tint = colors.textMuted,
                modifier = Modifier
                    .size(15.dp)
                    .graphicsLayer {
                        rotationZ = chevronRotation
                    },
            )
        }
    }
}

@Composable
internal fun QueueSendButton(
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.88f,
    )

    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 44.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics {
                contentDescription = "Queue next message"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (isClaudeDark) Color.White else colors.accentPrimary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = null,
                tint = if (isClaudeDark) Color(0xFF0D0D0D) else colors.textOnAccent,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
internal fun SendStopButton(
    isActive: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.88f,
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (isActive || canSend) 1f else 0.94f,
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.ondaSpec(reducedMotion),
        label = "agx_send_stop_ready_scale",
    )
    val iconRotation by animateFloatAsState(
        targetValue = if (isActive && !isClaudeDark) 90f else 0f,
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.ondaSpec(reducedMotion),
        label = "agx_send_stop_icon_rotation",
    )
    val containerColor by animateColorAsState(
        targetValue = if (isClaudeDark) {
            when {
                isActive -> colors.surfaceSubtle
                canSend -> Color.White
                else -> colors.surfaceSubtle
            }
        } else {
            when {
                isActive -> colors.error
                canSend -> colors.accentPrimary
                else -> colors.surfaceSubtle
            }
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "agx_send_stop_container_color",
    )
    val iconColor by animateColorAsState(
        targetValue = if (isClaudeDark) {
            when {
                isActive -> Color.White
                canSend -> Color(0xFF0D0D0D)
                else -> colors.textMuted
            }
        } else {
            when {
                isActive || canSend -> colors.textOnAccent
                else -> colors.textMuted
            }
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "agx_send_stop_icon_color",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isClaudeDark && isActive -> colors.borderHairline
            isClaudeDark && !canSend -> colors.borderHairline
            else -> Color.Transparent
        },
        animationSpec = AgxMotion.claudeCrispSpec(reducedMotion),
        label = "agx_send_stop_border_color",
    )
    val enabled = isActive || canSend

    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 44.dp)
            .graphicsLayer {
                val combined = scale.value * buttonScale
                scaleX = combined
                scaleY = combined
            }
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isActive) onCancel() else onSend()
                },
            )
            .semantics {
                contentDescription = if (isActive) "Stop response" else "Send message"
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isActive && !isClaudeDark) {
            OndaOrbitalPulse(
                isActive = true,
                color = colors.error,
                modifier = Modifier.size(38.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(containerColor)
                .then(
                    if (isClaudeDark && (isActive || !canSend)) {
                        Modifier.border(
                            width = 1.dp,
                            color = borderColor,
                            shape = CircleShape,
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isActive,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else if (isClaudeDark) {
                        (fadeIn(AgxMotion.claudeCrispSpring()) +
                            scaleIn(AgxMotion.claudeCrispSpring(), initialScale = 0.72f)) togetherWith
                            (fadeOut(AgxMotion.claudeCrispSpring()) +
                                scaleOut(AgxMotion.claudeCrispSpring(), targetScale = 0.72f))
                    } else {
                        (fadeIn(
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                        ) + scaleIn(
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                            initialScale = 0.62f,
                        )) togetherWith (fadeOut(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                        ) + scaleOut(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                            targetScale = 0.62f,
                        ))
                    }
                },
                label = "agx_send_stop_icon_morph",
            ) { active ->
                Icon(
                    imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier
                        .size(if (active && isClaudeDark) 16.dp else 19.dp)
                        .graphicsLayer {
                            rotationZ = iconRotation
                        },
                )
            }
        }
    }
}

internal fun stripEffortSuffix(rawLabel: String): String {
    val trimmed = rawLabel.trim()
    if (trimmed.isEmpty()) return "Models"
    val cleaned = EFFORT_SUFFIX_REGEX.replace(trimmed, "").trim()
    return cleaned.ifEmpty { trimmed }
}
