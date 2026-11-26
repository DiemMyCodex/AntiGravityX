package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.TurnState
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList

/**
 * Floating optical glass chat composer integrating SlashCommandPopup, PixelMascotBar perched on
 * the top rim, ContextVial beside the prompt input, slash trigger pill, active Model selector
 * chip (ModelFamilyGlyph), AgentMode toggle pill, and >=48dp Send/Stop button with Onda spring
 * press feedback and orbital pulse halo.
 */
@Composable
fun ComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    turnState: TurnState,
    contextUsage: ContextUsage,
    selectedModel: ModelInfo?,
    selectedEffort: EffortLevel,
    agentMode: AgentMode,
    onOpenModelPicker: () -> Unit,
    onCycleAgentMode: () -> Unit,
    modifier: Modifier = Modifier,
    availableCommands: ImmutableList<SlashCommand> = DEFAULT_SLASH_COMMANDS,
    isSendEnabled: Boolean = true,
    onContextVialClick: (() -> Unit)? = null,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var isFocused by remember { mutableStateOf(false) }
    var manualSlashOpen by remember { mutableStateOf(false) }
    var dismissedSlashText by remember { mutableStateOf<String?>(null) }

    val isTyping = isFocused && text.isNotBlank()
    val canSend = isSendEnabled && text.isNotBlank() && !turnState.isActive
    val isTypingSlash = text.startsWith("/") && !text.contains(' ') && !text.contains('\n')
    val slashPopupVisible = availableCommands.isNotEmpty() &&
        (manualSlashOpen || (isTypingSlash && dismissedSlashText != text))
    val slashQuery = if (isTypingSlash) text.removePrefix("/") else ""

    val popupEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
            ) + slideInVertically(
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                initialOffsetY = { it / 4 },
            ) + scaleIn(
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                initialScale = 0.96f,
            )
        }
    }
    val popupExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
            ) + slideOutVertically(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                targetOffsetY = { it / 5 },
            ) + scaleOut(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                targetScale = 0.97f,
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.xs),
    ) {
        AnimatedVisibility(
            visible = slashPopupVisible,
            enter = popupEnter,
            exit = popupExit,
        ) {
            SlashCommandPopup(
                commands = availableCommands,
                query = slashQuery,
                onSelectCommand = { cmd ->
                    manualSlashOpen = false
                    dismissedSlashText = null
                    onTextChange("/${cmd.name} ")
                },
                onDismiss = {
                    manualSlashOpen = false
                    if (isTypingSlash) {
                        dismissedSlashText = text
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = AgxSpacing.xs),
            )
        }

        // Pixel mascots perched flush on the top edge of the floating composer card.
        PixelMascotBar(
            turnState = turnState,
            isTyping = isTyping,
            modifier = Modifier.padding(start = AgxSpacing.lg),
        )

        OpticalSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = AgxRadius.xl,
            elevation = AgxElevation.floating,
            elevated = true,
            contentPadding = PaddingValues(
                start = AgxSpacing.md,
                end = AgxSpacing.sm,
                top = AgxSpacing.sm,
                bottom = AgxSpacing.sm,
            ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Input row with ContextVial on trailing side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                            .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.sm),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (text.isEmpty()) {
                            Text(
                                text = "Ask Antigravity...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { updated ->
                                if (updated != dismissedSlashText) {
                                    dismissedSlashText = null
                                }
                                onTextChange(updated)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { state -> isFocused = state.isFocused },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = colors.textPrimary,
                            ),
                            cursorBrush = SolidColor(colors.accentPrimary),
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send,
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (canSend) {
                                        manualSlashOpen = false
                                        onSend()
                                    }
                                },
                            ),
                        )
                    }

                    ContextVial(
                        usage = contextUsage,
                        isActive = turnState.isActive,
                        onClick = onContextVialClick,
                    )
                }

                Spacer(modifier = Modifier.height(AgxSpacing.xs))

                // Bottom action strip: Slash trigger + Model chip + AgentMode pill + Send/Stop button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    SlashTriggerPill(
                        isOpen = slashPopupVisible,
                        onClick = {
                            if (slashPopupVisible) {
                                manualSlashOpen = false
                                if (isTypingSlash) {
                                    dismissedSlashText = text
                                }
                            } else {
                                dismissedSlashText = null
                                manualSlashOpen = true
                            }
                        },
                    )

                    ModelChip(
                        model = selectedModel,
                        effort = selectedEffort,
                        onClick = onOpenModelPicker,
                        modifier = Modifier.weight(1f),
                    )

                    AgentModePill(
                        mode = agentMode,
                        onClick = onCycleAgentMode,
                    )

                    SendStopButton(
                        isActive = turnState.isActive,
                        canSend = canSend,
                        onSend = {
                            manualSlashOpen = false
                            onSend()
                        },
                        onCancel = onCancel,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlashTriggerPill(
    isOpen: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.92f,
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(shape)
            .background(
                if (isOpen) {
                    colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
                } else {
                    colors.surfaceSubtle
                },
            )
            .border(
                width = 1.dp,
                color = if (isOpen) colors.accentPrimary.copy(alpha = 0.55f) else colors.borderHairline,
                shape = shape,
            )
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
                contentDescription = if (isOpen) "Close slash commands" else "Open slash commands"
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "/",
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            ),
            color = if (isOpen) {
                if (colors.isDark) colors.accentSecondary else colors.accentPrimary
            } else {
                colors.textSecondary
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun ModelChip(
    model: ModelInfo?,
    effort: EffortLevel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(pressed = pressed, reducedMotion = reducedMotion)
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val label = model?.label?.ifBlank { model.id } ?: "Models"

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(shape)
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderHairline, shape = shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelFamilyGlyph(
            family = model?.family.orEmpty(),
            modelId = model?.id.orEmpty(),
            isSelected = true,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(AgxSpacing.xs))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = effort.label,
                style = AgxTextStyles.badge,
                color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "Choose model",
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun AgentModePill(
    mode: AgentMode,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(pressed = pressed, reducedMotion = reducedMotion)
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val shortLabel = when (mode) {
        AgentMode.DEFAULT -> "Default"
        AgentMode.ACCEPT_EDITS -> "Edits"
        AgentMode.AUTO -> "Auto"
        AgentMode.PLAN -> "Plan"
    }
    val highlight = mode != AgentMode.DEFAULT

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = AgxSpacing.minTapTarget, minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(shape)
            .background(
                if (highlight) {
                    colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.12f)
                } else {
                    colors.surfaceSubtle
                },
            )
            .border(
                width = 1.dp,
                color = if (highlight) colors.accentPrimary.copy(alpha = 0.5f) else colors.borderHairline,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics { contentDescription = "Agent mode: ${mode.label}" }
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = shortLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = if (highlight) {
                if (colors.isDark) colors.accentSecondary else colors.accentPrimary
            } else {
                colors.textSecondary
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SendStopButton(
    isActive: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.90f else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.72f, stiffness = 460f)
        },
        label = "agx_send_stop_press_scale",
    )
    val enabled = isActive || canSend
    val containerColor = when {
        isActive -> colors.error
        canSend -> colors.accentPrimary
        else -> colors.surfaceSubtle
    }
    val iconColor = when {
        isActive || canSend -> colors.textOnAccent
        else -> colors.textMuted
    }

    Box(
        modifier = Modifier
            .size(AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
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
        if (isActive) {
            OndaOrbitalPulse(
                isActive = true,
                color = colors.error,
                modifier = Modifier.size(AgxSpacing.minTapTarget),
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isActive,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                        ) + scaleIn(
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                            initialScale = 0.65f,
                        )) togetherWith (fadeOut(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                        ) + scaleOut(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
                            targetScale = 0.65f,
                        ))
                    }
                },
                label = "agx_send_stop_icon_morph",
            ) { active ->
                Icon(
                    imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
