package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.AskQuestionItem
import dev.antigravityx.model.AskQuestionOption
import dev.antigravityx.model.AskQuestionPrompt
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.agxPressScale
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

@Composable
fun AskQuestionDockPanel(
    prompt: AskQuestionPrompt,
    onSubmit: (messageId: String, reply: String) -> Unit,
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    var activeIndex by remember(prompt.messageId) { mutableIntStateOf(0) }
    var hasSubmitted by remember(prompt.messageId) { mutableStateOf(false) }
    val selections = remember(prompt.messageId) { mutableStateMapOf<Int, Set<Int>>() }
    val customAnswers = remember(prompt.messageId) { mutableStateMapOf<Int, String>() }
    val showCustomInput = remember(prompt.messageId) { mutableStateOf(false) }

    val safeIndex = activeIndex.coerceIn(0, (prompt.questions.size - 1).coerceAtLeast(0))
    val currentQuestion = prompt.questions.getOrNull(safeIndex) ?: return
    val currentSelected = selections[safeIndex].orEmpty()
    val currentCustom = customAnswers[safeIndex].orEmpty()
    val hasCurrentAnswer = currentSelected.isNotEmpty() || currentCustom.trim().isNotEmpty()
    val hasAllAnswers = prompt.questions.indices.all { qIdx ->
        !selections[qIdx].isNullOrEmpty() || !customAnswers[qIdx].isNullOrBlank()
    }
    val isLastQuestion = safeIndex >= prompt.questions.lastIndex
    val canSubmitCurrent = if (isLastQuestion) (hasAllAnswers || hasCurrentAnswer) else hasCurrentAnswer

    val badgeShape = remember { RoundedCornerShape(10.dp) }
    val ctaShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    OpticalSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.sm),
        cornerRadius = 22.dp,
        blurRadius = 22.dp,
        elevation = AgxElevation.floating,
        borderWidth = 1.25.dp,
        borderColor = colors.accentPrimary.copy(alpha = 0.42f),
        elevated = true,
        frostedBackdrop = true,
        contentPadding = PaddingValues(AgxSpacing.md),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 390.dp)
                .animateContentSize(animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion)),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        colors.accentPrismBlue.copy(alpha = 0.24f),
                                        colors.accentPrimary.copy(alpha = 0.24f),
                                    ),
                                ),
                                shape = badgeShape,
                            )
                            .border(1.dp, colors.accentPrimary.copy(alpha = 0.36f), badgeShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Text(
                        text = if (prompt.questions.size > 1) {
                            "Question ${safeIndex + 1} of ${prompt.questions.size}"
                        } else {
                            "Agent Question"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    OpticalPill(
                        containerColor = accent.copy(alpha = if (colors.isDark) 0.20f else 0.11f),
                        borderColor = accent.copy(alpha = 0.35f),
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (currentQuestion.isMultiSelect) "Multi-select" else "Choose one",
                            style = AgxTextStyles.badge,
                            color = accent,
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
                                onMinimize()
                            },
                        )
                        .semantics { contentDescription = "Minimize question panel" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.85f))
                            .border(1.dp, colors.borderHairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                AnimatedContent(
                    targetState = safeIndex,
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(AgxMotion.snappySpec(false)) togetherWith fadeOut(AgxMotion.snappySpec(false))
                        }
                    },
                    label = "ask_question_body",
                ) { qIndex ->
                    val item = prompt.questions[qIndex]
                    val selectedForQ = selections[qIndex].orEmpty()
                    val customForQ = customAnswers[qIndex].orEmpty()

                    Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs)) {
                        Text(
                            text = item.question,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                        )

                        item.options.forEach { option ->
                            val isOptionSelected = option.index in selectedForQ
                            AskQuestionOptionRow(
                                option = option,
                                isSelected = isOptionSelected,
                                isMultiSelect = item.isMultiSelect,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (item.isMultiSelect) {
                                        val updated = if (isOptionSelected) {
                                            selectedForQ - option.index
                                        } else {
                                            selectedForQ + option.index
                                        }
                                        selections[qIndex] = updated
                                    } else {
                                        selections[qIndex] = setOf(option.index)
                                        customAnswers[qIndex] = ""
                                        showCustomInput.value = false
                                    }
                                },
                            )
                        }

                        AskQuestionOtherRow(
                            isExpanded = showCustomInput.value || customForQ.isNotEmpty(),
                            customText = customForQ,
                            onToggle = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val nextOpen = !showCustomInput.value
                                showCustomInput.value = nextOpen
                                if (nextOpen && !item.isMultiSelect) {
                                    selections[qIndex] = emptySet()
                                }
                            },
                            onTextChange = { text ->
                                customAnswers[qIndex] = text
                                if (text.isNotBlank() && !item.isMultiSelect) {
                                    selections[qIndex] = emptySet()
                                }
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (prompt.questions.size > 1 && safeIndex > 0) {
                    OpticalPill(
                        modifier = Modifier.defaultMinSize(minHeight = 46.dp),
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeIndex = (safeIndex - 1).coerceAtLeast(0)
                            showCustomInput.value = !customAnswers[activeIndex].isNullOrBlank()
                        },
                    ) {
                        Text(
                            text = "Back",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }

                val ctaInteraction = remember { MutableInteractionSource() }
                val ctaPressed by ctaInteraction.collectIsPressedAsState()
                val ctaScale by rememberPressScaleState(
                    pressed = ctaPressed && canSubmitCurrent,
                    reducedMotion = reducedMotion,
                    pressedScale = 0.97f,
                )
                val ctaGradient = remember(colors, canSubmitCurrent) {
                    if (canSubmitCurrent) {
                        Brush.horizontalGradient(listOf(colors.accentPrimary, colors.accentSecondary))
                    } else {
                        Brush.horizontalGradient(listOf(colors.surfaceSubtle, colors.surfaceSubtle))
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .graphicsLayer {
                            scaleX = ctaScale
                            scaleY = ctaScale
                            shape = ctaShape
                            clip = true
                        }
                        .background(brush = ctaGradient)
                        .border(
                            width = 1.dp,
                            color = if (canSubmitCurrent) Color.White.copy(alpha = 0.22f) else colors.borderSubtle,
                            shape = ctaShape,
                        )
                        .clickable(
                            enabled = canSubmitCurrent && !hasSubmitted,
                            interactionSource = ctaInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                if (!isLastQuestion) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    activeIndex = (safeIndex + 1).coerceAtMost(prompt.questions.lastIndex)
                                    showCustomInput.value = !customAnswers[activeIndex].isNullOrBlank()
                                } else {
                                    val reply = formatAskQuestionReply(prompt, selections, customAnswers)
                                    if (reply.isNotBlank() && !hasSubmitted) {
                                        hasSubmitted = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSubmit(prompt.messageId, reply)
                                    }
                                }
                            },
                        )
                        .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = when {
                            !isLastQuestion -> "Next Question"
                            prompt.questions.size > 1 -> "Send Answers"
                            else -> "Send Answer"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (canSubmitCurrent) colors.textOnAccent else colors.textMuted,
                        maxLines = 1,
                    )
                    if (isLastQuestion) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = null,
                            tint = if (canSubmitCurrent) colors.textOnAccent else colors.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AskQuestionOptionRow(
    option: AskQuestionOption,
    isSelected: Boolean,
    isMultiSelect: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
    val cardShape = remember { RoundedCornerShape(16.dp) }
    val checkShape = remember(isMultiSelect) {
        if (isMultiSelect) RoundedCornerShape(7.dp) else CircleShape
    }
    val interaction = remember { MutableInteractionSource() }

    val cardBg by animateColorAsState(
        targetValue = if (isSelected) {
            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.13f)
        } else {
            colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.85f)
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "ask_opt_bg_${option.index}",
    )
    val cardBorder by animateColorAsState(
        targetValue = if (isSelected) colors.accentPrimary.copy(alpha = 0.72f) else colors.borderSubtle,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "ask_opt_border_${option.index}",
    )
    val indicatorBg by animateColorAsState(
        targetValue = if (isSelected) colors.accentPrimary else colors.surfaceGlass,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "ask_opt_ind_bg_${option.index}",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .agxPressScale(
                interactionSource = interaction,
                pressedScale = 0.98f,
                reducedMotion = reducedMotion,
            )
            .clip(cardShape)
            .background(cardBg)
            .border(width = if (isSelected) 1.25.dp else 1.dp, color = cardBorder, shape = cardShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = if (isMultiSelect) Role.Checkbox else Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = AgxSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(checkShape)
                .background(indicatorBg)
                .border(
                    width = 1.dp,
                    color = if (isSelected) colors.accentPrimary else colors.borderHairline,
                    shape = checkShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.textOnAccent,
                    modifier = Modifier.size(14.dp),
                )
            } else {
                Text(
                    text = "${option.index}",
                    style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = option.label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = colors.textPrimary,
            )
            if (option.isRecommended) {
                OpticalPill(
                    containerColor = colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.20f else 0.11f),
                    borderColor = colors.accentPrismBlue.copy(alpha = 0.42f),
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Recommended",
                        style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = if (colors.isDark) colors.accentPrismBlue else accent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun AskQuestionOtherRow(
    isExpanded: Boolean,
    customText: String,
    onToggle: () -> Unit,
    onTextChange: (String) -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val cardShape = remember { RoundedCornerShape(16.dp) }
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(
                if (isExpanded) {
                    colors.accentPrimary.copy(alpha = if (colors.isDark) 0.18f else 0.09f)
                } else {
                    colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.56f else 0.68f)
                },
            )
            .border(
                width = 1.dp,
                color = if (isExpanded) colors.accentPrimary.copy(alpha = 0.55f) else colors.borderSubtle,
                shape = cardShape,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp)
                .agxPressScale(
                    interactionSource = interaction,
                    pressedScale = 0.98f,
                    reducedMotion = reducedMotion,
                )
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onToggle,
                )
                .padding(horizontal = AgxSpacing.md, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceGlass)
                    .border(1.dp, colors.borderHairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = "Other · write custom answer",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = if (reducedMotion) EnterTransition.None else fadeIn(AgxMotion.snappySpec(false)) + expandVertically(AgxMotion.standardSpec(false)),
            exit = if (reducedMotion) ExitTransition.None else fadeOut(AgxMotion.snappySpec(false)) + shrinkVertically(AgxMotion.snappySpec(false)),
        ) {
            OutlinedTextField(
                value = customText,
                onValueChange = onTextChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AgxSpacing.md, end = AgxSpacing.md, bottom = AgxSpacing.sm),
                shape = RoundedCornerShape(14.dp),
                maxLines = 3,
                placeholder = {
                    Text(
                        text = "Type your custom reply...",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    focusedBorderColor = colors.accentPrimary,
                    unfocusedBorderColor = colors.borderHairline,
                    cursorColor = colors.accentPrimary,
                ),
            )
        }
    }
}

@Composable
fun AskQuestionCollapsedPill(
    questionCount: Int,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.94f,
    )
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    OpticalSurface(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(pillShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onExpand()
                },
            ),
        cornerRadius = AgxRadius.pill,
        blurRadius = 20.dp,
        elevation = AgxElevation.floating,
        borderColor = accent.copy(alpha = 0.45f),
        elevated = true,
        frostedBackdrop = true,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (questionCount > 1) {
                    "$questionCount questions waiting · Tap to answer"
                } else {
                    "Question waiting · Tap to answer"
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun AskQuestionAnsweredCard(
    prompt: AskQuestionPrompt,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var expanded by remember(prompt.messageId) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion),
        label = "ask_answered_chevron",
    )
    val firstQuestion = prompt.questions.firstOrNull()?.question.orEmpty().ifBlank { "Agent question" }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 18.dp,
        blurRadius = 0.dp,
        elevation = 0.dp,
        containerColor = colors.surfaceSubtle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .agxPressScale(
                        interactionSource = interaction,
                        pressedScale = 0.985f,
                        reducedMotion = reducedMotion,
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                    ) { expanded = !expanded }
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
                Text(
                    text = firstQuestion,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(AgxSpacing.xs))
                OpticalPill(
                    containerColor = colors.successSurface,
                    borderColor = colors.success.copy(alpha = 0.42f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "Answered",
                        style = AgxTextStyles.badge,
                        color = colors.success,
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.width(AgxSpacing.xs))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) EnterTransition.None else fadeIn(AgxMotion.ondaSpec(false)) + expandVertically(AgxMotion.gentleIntSizeSpec(false)),
                exit = if (reducedMotion) ExitTransition.None else fadeOut(AgxMotion.snappySpec(false)) + shrinkVertically(AgxMotion.snappyIntSizeSpec(false)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = AgxSpacing.md, end = AgxSpacing.md, bottom = AgxSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                    prompt.questions.forEach { item: AskQuestionItem ->
                        Text(
                            text = item.question,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                        )
                        item.options.forEach { opt ->
                            Text(
                                text = "[${opt.index}] ${opt.label}${if (opt.isRecommended) " (Recommended)" else ""}",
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
