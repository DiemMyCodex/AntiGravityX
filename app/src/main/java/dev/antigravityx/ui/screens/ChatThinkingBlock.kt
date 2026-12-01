package dev.antigravityx.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.data.ThoughtTranslator
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.components.AskQuestionAnsweredCard
import dev.antigravityx.ui.components.ClaudeSunburstGlyph
import dev.antigravityx.ui.components.MarkdownText
import dev.antigravityx.ui.components.OndaWaveLoader
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.components.ToolGroupBar
import dev.antigravityx.ui.components.UnknownEventCard
import dev.antigravityx.ui.components.parseAskQuestionPrompt
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun AssistantMessageBlock(
    message: ChatMessage,
    isLatestAssistant: Boolean = false,
    isTurnActive: Boolean = false,
    translateThinkingToVi: Boolean = true,
) {
    val parsedQuestion = remember(message.id, message.text, message.toolCalls, message.isStreaming) {
        if (message.isStreaming) null else parseAskQuestionPrompt(message)
    }
    val displayTools = remember(message.toolCalls, parsedQuestion) {
        if (parsedQuestion == null) {
            message.toolCalls
        } else {
            message.toolCalls.filterNot {
                it.name.contains("ask_question", ignoreCase = true) ||
                    it.title.contains("ask_question", ignoreCase = true)
            }.toImmutableList()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        if (message.thought.isNotBlank()) {
            CollapsibleThoughtBlock(
                messageId = message.id,
                thought = message.thought,
                isComplete = message.isThoughtComplete,
                translateToVi = translateThinkingToVi,
            )
        }

        if (displayTools.isNotEmpty()) {
            ToolGroupBar(tools = displayTools)
        }

        if (message.unknownEvents.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs)) {
                message.unknownEvents.forEach { record ->
                    key(record.rawType, record.payload.hashCode()) {
                        UnknownEventCard(record = record)
                    }
                }
            }
        }

        if (parsedQuestion != null) {
            if (parsedQuestion.cleanMessageText.isNotBlank()) {
                StreamingTextLeaf(
                    text = parsedQuestion.cleanMessageText,
                    isStreaming = false,
                    isError = message.isError,
                )
            }
            if (!isLatestAssistant || isTurnActive) {
                AskQuestionAnsweredCard(prompt = parsedQuestion)
            }
        } else if (
            message.text.isNotEmpty() ||
            (message.isStreaming && message.thought.isBlank() && displayTools.isEmpty())
        ) {
            StreamingTextLeaf(
                text = message.text,
                isStreaming = message.isStreaming,
                isError = message.isError,
            )
        }
    }
}

@Composable
private fun CollapsibleThoughtBlock(
    messageId: String,
    thought: String,
    isComplete: Boolean,
    translateToVi: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    var expanded by remember(messageId) { mutableStateOf(!isComplete) }
    var showOriginalEn by rememberSaveable(messageId) { mutableStateOf(false) }
    var translatedByParagraph by remember(messageId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var isTranslating by remember(messageId) { mutableStateOf(false) }
    val needsTranslation = remember(thought, translateToVi) {
        translateToVi && ThoughtTranslator.needsVietnameseTranslation(thought)
    }

    LaunchedEffect(thought, isComplete, translateToVi) {
        if (!translateToVi) {
            isTranslating = false
            return@LaunchedEffect
        }
        val paragraphs = thought.replace("\r\n", "\n").split("\n\n")
        val readyLastIndex = if (isComplete) paragraphs.lastIndex else paragraphs.lastIndex - 1
        var updated = translatedByParagraph
        var changed = false
        for (idx in 0..readyLastIndex) {
            val trimmed = paragraphs[idx].trim()
            if (trimmed.isEmpty() || !ThoughtTranslator.needsVietnameseTranslation(trimmed)) continue
            if (updated.containsKey(trimmed)) continue
            val cached = ThoughtTranslator.cachedOrNull(trimmed)
            if (cached != null) {
                updated = updated + (trimmed to cached)
                changed = true
            } else {
                isTranslating = true
                val translated = ThoughtTranslator.translateParagraphToVietnamese(trimmed)
                updated = updated + (trimmed to translated)
                translatedByParagraph = updated
                changed = false
            }
        }
        if (changed) {
            translatedByParagraph = updated
        }
        if (!isComplete && paragraphs.isNotEmpty()) {
            val tail = paragraphs.last().trim()
            if (tail.isNotEmpty() &&
                ThoughtTranslator.needsVietnameseTranslation(tail) &&
                !updated.containsKey(tail)
            ) {
                delay(650L)
                isTranslating = true
                val translated = ThoughtTranslator.translateParagraphToVietnamese(tail)
                translatedByParagraph = translatedByParagraph + (tail to translated)
            }
        }
        isTranslating = false
    }

    val displayedThought = remember(thought, translateToVi, showOriginalEn, translatedByParagraph) {
        if (!translateToVi || showOriginalEn) {
            thought
        } else {
            thought.replace("\r\n", "\n")
                .split("\n\n")
                .joinToString("\n\n") { rawPara ->
                    val key = rawPara.trim()
                    if (key.isEmpty()) {
                        rawPara
                    } else {
                        translatedByParagraph[key] ?: ThoughtTranslator.cachedOrNull(key) ?: rawPara
                    }
                }
        }
    }
    val headerInteraction = remember(messageId) { MutableInteractionSource() }
    val headerPressed by headerInteraction.collectIsPressedAsState()
    val pressScale by rememberPressScaleState(
        pressed = headerPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.985f,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_thought_chevron_rotation",
    )
    val enterTransition = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
            ) + expandVertically(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
            )
        }
    }
    val exitTransition = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
            ) + shrinkVertically(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
            )
        }
    }

    OpticalSurface(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
        containerColor = colors.surfaceSubtle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = null,
                        role = Role.Button,
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expanded = !expanded
                    }
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
                AnimatedContent(
                    targetState = isComplete,
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (fadeIn(AgxMotion.snappySpec(false)) + scaleIn(AgxMotion.ondaSpec(false), initialScale = 0.85f)) togetherWith
                                (fadeOut(AgxMotion.snappySpec(false)) + scaleOut(AgxMotion.snappySpec(false), targetScale = 0.85f))
                        }
                    },
                    label = "thought_header_status_icon",
                ) { done ->
                    if (!done) {
                        OndaWaveLoader(
                            isActive = true,
                            barCount = 3,
                            accentColor = accent,
                            modifier = Modifier.size(width = 18.dp, height = 16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
                if (isComplete || reducedMotion) {
                    Text(
                        text = if (isComplete) "Quá trình suy nghĩ" else "Đang suy nghĩ...",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    AgxShimmerLabel(
                        label = "Đang suy nghĩ",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (needsTranslation || translatedByParagraph.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showOriginalEn = !showOriginalEn
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        OpticalPill(
                            containerColor = if (showOriginalEn) {
                                colors.surfaceGlassElevated
                            } else {
                                accent.copy(alpha = if (colors.isDark) 0.22f else 0.12f)
                            },
                            borderColor = if (showOriginalEn) {
                                colors.borderHairline
                            } else {
                                accent.copy(alpha = 0.42f)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = when {
                                    showOriginalEn -> "EN"
                                    isTranslating -> "VI…"
                                    else -> "VI"
                                },
                                style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (showOriginalEn) colors.textSecondary else accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Thu gọn suy nghĩ" else "Mở rộng suy nghĩ",
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            rotationZ = chevronRotation
                        },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = enterTransition,
                exit = exitTransition,
            ) {
                SelectionContainer {
                    MarkdownText(
                        text = displayedThought,
                        compact = true,
                        useProseFont = false,
                        baseColorOverride = colors.textSecondary,
                        modifier = Modifier.padding(
                            start = AgxSpacing.md,
                            end = AgxSpacing.md,
                            bottom = AgxSpacing.md,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingTextLeaf(
    text: String,
    isStreaming: Boolean,
    isError: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark

    if (text.isEmpty() && isStreaming) {
        if (isClaudeDark) {
            ClaudeCardlessThinkingRow(
                reducedMotion = reducedMotion,
                colors = colors,
            )
        } else {
            AgxThinkingBanner(
                reducedMotion = reducedMotion,
                colors = colors,
            )
        }
        return
    }

    if (isClaudeDark) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            SelectionContainer {
                MarkdownText(
                    text = text,
                    isError = isError,
                    isStreaming = isStreaming,
                )
            }
            AnimatedVisibility(
                visible = !isStreaming && text.isNotBlank(),
                enter = if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(AgxMotion.claudeGlideSpec(false))
                },
                exit = ExitTransition.None,
            ) {
                ClaudeMessageActionRow(
                    text = text,
                    reducedMotion = reducedMotion,
                )
            }
        }
        return
    }

    OpticalSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.lg,
        blurRadius = 0.dp,
        elevation = 0.dp,
        contentPadding = PaddingValues(horizontal = AgxSpacing.md, vertical = AgxSpacing.md),
    ) {
        SelectionContainer {
            MarkdownText(
                text = text,
                isError = isError,
                isStreaming = isStreaming,
            )
        }
    }
}

@Composable
private fun ClaudeCardlessThinkingRow(
    reducedMotion: Boolean,
    colors: AgxColors,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        ClaudeSunburstGlyph(
            color = colors.accentSecondary,
            animate = !reducedMotion,
            modifier = Modifier.size(20.dp),
        )
        if (reducedMotion) {
            Text(
                text = "Đang suy nghĩ...",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 1,
            )
        } else {
            AgxShimmerLabel(label = "Đang suy nghĩ")
        }
    }
}

@Composable
private fun ClaudeMessageActionRow(
    text: String,
    reducedMotion: Boolean,
) {
    val colors = AgxTheme.colors
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var copied by remember(text) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.90f,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("AntiGravityX", text))
                        copied = true
                    },
                )
                .semantics {
                    contentDescription = if (copied) "Copied response" else "Copy response"
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            AnimatedContent(
                targetState = copied,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(AgxMotion.claudeCrispSpec(false)) +
                            scaleIn(AgxMotion.claudeCrispSpec(false), initialScale = 0.72f)) togetherWith
                            (fadeOut(AgxMotion.claudeCrispSpec(false)) +
                                scaleOut(AgxMotion.claudeCrispSpec(false), targetScale = 0.72f))
                    }
                },
                label = "claude_copy_state",
            ) { isCopied ->
                Icon(
                    imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = if (isCopied) colors.accentSecondary else colors.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun AgxThinkingBanner(
    reducedMotion: Boolean,
    colors: AgxColors,
) {
    val sweepState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            sweepState.floatValue = 0.5f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    sweepState.floatValue = (sweepState.floatValue + dt * 0.52f) % 1f
                }
                lastNanos = frameNanos
            }
        }
    }
    val sweep = sweepState.floatValue

    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    OpticalSurface(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                if (!reducedMotion && size.width > 0f && size.height > 0f) {
                    val bandWidth = size.width * 0.42f
                    val startX = -bandWidth + (size.width + bandWidth * 2f) * sweep
                    val shimmerBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            accent.copy(alpha = if (colors.isDark) 0.10f else 0.08f),
                            Color.Transparent,
                        ),
                        start = Offset(startX, 0f),
                        end = Offset(startX + bandWidth, size.height),
                    )
                    val cornerPx = AgxRadius.lg.toPx()
                    drawRoundRect(
                        brush = shimmerBrush,
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = if (colors.isDark) 0.16f else 0.10f),
                                Color.Transparent,
                            ),
                            center = Offset(28.dp.toPx(), size.height * 0.5f),
                            radius = 34.dp.toPx(),
                        ),
                        radius = 34.dp.toPx(),
                        center = Offset(28.dp.toPx(), size.height * 0.5f),
                    )
                }
            },
        cornerRadius = AgxRadius.lg,
        blurRadius = 0.dp,
        elevation = 0.dp,
        borderColor = colors.borderHairline,
        contentPadding = PaddingValues(horizontal = AgxSpacing.md, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            OndaWaveLoader(
                isActive = true,
                barCount = 5,
                accentColor = accent,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (reducedMotion) {
                    Text(
                        text = "Đang suy nghĩ...",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                } else {
                    AgxShimmerLabel(label = "Đang suy nghĩ")
                }
                Text(
                    text = "Đang phân tích ngữ cảnh dự án",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AgxShimmerLabel(
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val progressState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    progressState.floatValue = (progressState.floatValue + dt / 1.65f) % 1f
                }
                lastNanos = frameNanos
            }
        }
    }
    val progress = progressState.floatValue

    val sheenHighlight = if (colors.isDark) Color.White else colors.accentPrimary
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            colors.textSecondary,
            colors.textPrimary,
            sheenHighlight,
            colors.textPrimary,
            colors.textSecondary,
        ),
        start = Offset(-120f + 420f * progress, 0f),
        end = Offset(60f + 420f * progress, 40f),
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                brush = shimmerBrush,
            ),
            maxLines = 1,
        )
        for (dotIdx in 0 until 3) {
            val phase = (progress * 2f * PI.toFloat()) - dotIdx * 0.85f
            val lift = (sin(phase.toDouble()).toFloat().coerceAtLeast(0f)) * 3.0f
            val dotAlpha = 0.35f + 0.65f * ((sin(phase.toDouble()).toFloat() + 1f) * 0.5f)
            Text(
                text = ".",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary.copy(alpha = dotAlpha),
                modifier = Modifier.graphicsLayer {
                    translationY = -lift
                },
            )
        }
    }
}
