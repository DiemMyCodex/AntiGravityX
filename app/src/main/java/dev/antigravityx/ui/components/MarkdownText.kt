package dev.antigravityx.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.ChatFontStyle
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxFonts
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    isStreaming: Boolean = false,
    compact: Boolean = false,
    useProseFont: Boolean = true,
    baseColorOverride: Color = Color.Unspecified,
    highlightSwarmTokens: Boolean = false,
) {
    val colors = AgxTheme.colors
    val preset = AgxTheme.preset
    val isClaudeDark = preset == ThemePreset.ClaudeDark
    val chatFontStyle = AgxTheme.chatFontStyle
    val useClaudeSerif = useProseFont && chatFontStyle == ChatFontStyle.ClaudeSerif
    val proseFamily = if (useClaudeSerif) AgxFonts.claudeSerif else FontFamily.SansSerif
    val boldWeight = if (isClaudeDark) FontWeight.ExtraBold else FontWeight.SemiBold
    val codeSpanStyleOverride = remember(isClaudeDark, colors, isError) {
        if (!isClaudeDark) {
            null
        } else {
            SpanStyle(
                fontFamily = FontFamily.Monospace,
                fontStyle = FontStyle.Normal,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = if (isError) colors.error else colors.textPrimary,
                background = colors.surfaceSubtle,
            )
        }
    }
    val bodyStyle = when {
        compact && isClaudeDark -> MaterialTheme.typography.bodySmall.copy(
            fontFamily = proseFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        compact && useClaudeSerif -> MaterialTheme.typography.bodySmall.copy(
            fontFamily = proseFamily,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        compact -> MaterialTheme.typography.bodySmall.copy(
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        isClaudeDark -> MaterialTheme.typography.bodyLarge.copy(
            fontFamily = proseFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 29.sp,
            letterSpacing = 0.sp,
        )
        useClaudeSerif -> MaterialTheme.typography.bodyLarge.copy(
            fontFamily = proseFamily,
            fontSize = 16.sp,
            lineHeight = 25.sp,
            letterSpacing = 0.sp,
        )
        else -> MaterialTheme.typography.bodyLarge
    }
    val quoteStyle = when {
        compact -> MaterialTheme.typography.bodySmall.copy(
            fontStyle = FontStyle.Italic,
            fontWeight = if (isClaudeDark) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = if (isClaudeDark) 13.5.sp else 12.5.sp,
            lineHeight = if (isClaudeDark) 19.sp else 18.sp,
        )
        isClaudeDark -> MaterialTheme.typography.bodyMedium.copy(
            fontFamily = proseFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 16.5.sp,
            lineHeight = 25.sp,
            fontStyle = FontStyle.Italic,
        )
        useClaudeSerif -> MaterialTheme.typography.bodyMedium.copy(
            fontFamily = proseFamily,
            fontSize = 15.sp,
            lineHeight = 23.sp,
            fontStyle = FontStyle.Italic,
        )
        else -> MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic)
    }
    val blocks = remember(text, colors, isError, highlightSwarmTokens, boldWeight, codeSpanStyleOverride) {
        parseMarkdownBlocks(
            text = text,
            colors = colors,
            isError = isError,
            highlightSwarmTokens = highlightSwarmTokens,
            boldWeight = boldWeight,
            codeSpanStyleOverride = codeSpanStyleOverride,
        )
    }
    val baseColor = when {
        baseColorOverride != Color.Unspecified -> baseColorOverride
        isError -> colors.error
        else -> colors.textPrimary
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) AgxSpacing.xs else AgxSpacing.sm),
    ) {
        blocks.forEachIndexed { index, block ->
            val isLast = index == blocks.lastIndex
            when (block) {
                is MarkdownBlock.Heading -> {
                    val headingStyle: TextStyle = if (compact) {
                        when (block.level) {
                            1 -> MaterialTheme.typography.titleSmall
                            else -> MaterialTheme.typography.labelLarge
                        }
                    } else if (isClaudeDark) {
                        when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp)
                            2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 19.5.sp, lineHeight = 26.sp)
                            else -> MaterialTheme.typography.titleSmall.copy(fontSize = 18.sp, lineHeight = 25.sp)
                        }
                    } else {
                        when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        }
                    }
                    Text(
                        text = block.content,
                        style = headingStyle.copy(
                            fontFamily = proseFamily,
                            fontWeight = boldWeight,
                        ),
                        color = baseColor,
                        modifier = Modifier.padding(top = if (index == 0) 0.dp else AgxSpacing.xs),
                    )
                }

                is MarkdownBlock.CodeFence -> {
                    MarkdownCodeFence(
                        language = block.language,
                        code = block.code,
                    )
                }

                is MarkdownBlock.Table -> {
                    MarkdownTableCard(
                        table = block.data,
                        isError = isError,
                    )
                }

                is MarkdownBlock.ListItem -> {
                    val displayMarker = if (isClaudeDark && block.marker == "-") "\u2022" else block.marker
                    val markerColor = when {
                        isError -> colors.error
                        isClaudeDark -> baseColor
                        else -> colors.accentSecondary
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = displayMarker,
                            style = bodyStyle.copy(fontWeight = boldWeight),
                            color = markerColor,
                            modifier = Modifier.padding(end = AgxSpacing.sm),
                        )
                        Text(
                            text = block.content,
                            style = bodyStyle,
                            color = baseColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MarkdownBlock.BlockQuote -> {
                    val quoteShape = remember { RoundedCornerShape(AgxRadius.xs) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(quoteShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.65f))
                            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(AgxRadius.pill))
                                .background(if (isError) colors.error else colors.accentSecondary),
                        )
                        Spacer(modifier = Modifier.width(AgxSpacing.sm))
                        Text(
                            text = block.content,
                            style = quoteStyle,
                            color = if (isError) colors.error else colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                MarkdownBlock.HorizontalRule -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderHairline),
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = block.content,
                        style = bodyStyle,
                        color = baseColor,
                    )
                }
            }

            if (isLast && isStreaming) {
                StreamingCursorPill(
                    isActive = true,
                    color = if (isError) colors.error else colors.accentPrismBlue,
                )
            }
        }

        if (blocks.isEmpty() && isStreaming) {
            StreamingCursorPill(
                isActive = true,
                color = if (isError) colors.error else colors.accentPrismBlue,
            )
        }
    }
}

@Composable
private fun MarkdownCodeFence(
    language: String,
    code: String,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
    val headerLabel = language.ifBlank { "code" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderSubtle, shape = shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceHover.copy(alpha = 0.55f))
                .padding(start = AgxSpacing.md, end = AgxSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = headerLabel,
                style = AgxTextStyles.codeInline.copy(fontWeight = FontWeight.Medium),
                color = colors.textMuted,
                maxLines = 1,
            )

            DisableSelection {
                CopyFeedbackChip(
                    textToCopy = code,
                    contentDescriptionCopy = "Copy code",
                    contentDescriptionCopied = "Copied code",
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(AgxSpacing.md),
        ) {
            Text(
                text = code,
                style = AgxTextStyles.codeBlock,
                color = colors.textPrimary,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun MarkdownTableCard(
    table: TableData,
    isError: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val cardShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    val colWidths = remember(table) { computeTableColumnWidths(table) }
    val baseTextColor = if (isError) colors.error else colors.textPrimary
    val colCount = table.headers.size
    val rowCount = table.rows.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surfaceGlass)
            .border(width = 1.dp, color = colors.borderHairline, shape = cardShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceHover.copy(alpha = 0.50f))
                .padding(start = AgxSpacing.md, end = AgxSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Text(
                    text = "Table",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
                Text(
                    text = "$colCount cols x $rowCount rows",
                    style = AgxTextStyles.badge,
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }

            DisableSelection {
                CopyFeedbackChip(
                    textToCopy = table.rawMarkdown,
                    contentDescriptionCopy = "Copy table",
                    contentDescriptionCopied = "Copied table",
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.borderHairline),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier
                    .height(IntrinsicSize.Min)
                    .background(colors.surfaceSubtle.copy(alpha = 0.85f)),
            ) {
                table.headers.forEachIndexed { colIndex, headerText ->
                    val align = table.alignments.getOrElse(colIndex) { TableAlign.START }
                    val textAlign = align.toTextAlign()
                    Box(
                        modifier = Modifier
                            .width(colWidths.getOrElse(colIndex) { 120.dp })
                            .fillMaxHeight()
                            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.sm),
                        contentAlignment = align.toBoxAlignment(),
                    ) {
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                textAlign = textAlign,
                            ),
                            color = baseTextColor,
                        )
                    }
                    if (colIndex != table.headers.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(colors.borderSubtle),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.borderHairline),
            )

            table.rows.forEachIndexed { rowIndex, row ->
                val zebraBg = if (rowIndex % 2 == 1) {
                    colors.surfaceSubtle.copy(alpha = 0.36f)
                } else {
                    Color.Transparent
                }
                Row(
                    modifier = Modifier
                        .height(IntrinsicSize.Min)
                        .background(zebraBg),
                ) {
                    for (colIndex in 0 until colCount) {
                        val align = table.alignments.getOrElse(colIndex) { TableAlign.START }
                        val textAlign = align.toTextAlign()
                        val useTabularNums = align == TableAlign.END || align == TableAlign.CENTER
                        val cellContent = row.getOrElse(colIndex) { AnnotatedString("") }
                        Box(
                            modifier = Modifier
                                .width(colWidths.getOrElse(colIndex) { 120.dp })
                                .fillMaxHeight()
                                .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.sm),
                            contentAlignment = align.toBoxAlignment(),
                        ) {
                            Text(
                                text = cellContent,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textAlign = textAlign,
                                    fontFeatureSettings = if (useTabularNums) "tnum" else null,
                                ),
                                color = baseTextColor,
                            )
                        }
                        if (colIndex != colCount - 1) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(colors.borderSubtle),
                            )
                        }
                    }
                }
                if (rowIndex != table.rows.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.borderSubtle),
                    )
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun CopyFeedbackChip(
    textToCopy: String,
    contentDescriptionCopy: String,
    contentDescriptionCopied: String,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var copied by remember(textToCopy) { mutableStateOf(false) }
    val copyInteraction = remember { MutableInteractionSource() }
    val copyPressed by copyInteraction.collectIsPressedAsState()
    val pressScale by rememberPressScaleState(
        pressed = copyPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.93f,
    )
    val confirmBounce = remember { Animatable(1f) }

    LaunchedEffect(copied, reducedMotion) {
        if (copied) {
            if (!reducedMotion) {
                confirmBounce.snapTo(0.86f)
                confirmBounce.animateTo(1f, AgxMotion.OndaBouncyFloat)
            } else if (confirmBounce.value != 1f) {
                confirmBounce.snapTo(1f)
            }
            delay(1600L)
            copied = false
        }
    }

    val copyTint by animateColorAsState(
        targetValue = if (copied) colors.success else colors.textSecondary,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "md_copy_tint",
    )
    val copyBg by animateColorAsState(
        targetValue = if (copied) colors.successSurface else Color.Transparent,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "md_copy_bg",
    )
    val copyShape = remember { RoundedCornerShape(AgxRadius.xs.coerceAtLeast(0.dp)) }

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                val combined = pressScale * confirmBounce.value
                scaleX = combined
                scaleY = combined
            }
            .clip(copyShape)
            .background(copyBg)
            .clickable(
                interactionSource = copyInteraction,
                indication = null,
                role = Role.Button,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                clipboardManager.setText(AnnotatedString(textToCopy))
                copied = true
            }
            .padding(horizontal = AgxSpacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = copied,
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (fadeIn(
                        animationSpec = AgxMotion.ondaSpec(false),
                    ) + scaleIn(
                        animationSpec = AgxMotion.ondaSpec(false),
                        initialScale = 0.82f,
                    )) togetherWith (fadeOut(
                        animationSpec = AgxMotion.snappySpec(false),
                    ) + scaleOut(
                        animationSpec = AgxMotion.snappySpec(false),
                        targetScale = 0.82f,
                    ))
                }
            },
            label = "md_copy_feedback",
        ) { isCopied ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Icon(
                    imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = if (isCopied) contentDescriptionCopied else contentDescriptionCopy,
                    tint = copyTint,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (isCopied) "Copied" else "Copy",
                    style = MaterialTheme.typography.labelSmall,
                    color = copyTint,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun TableAlign.toTextAlign(): TextAlign = when (this) {
    TableAlign.START -> TextAlign.Start
    TableAlign.CENTER -> TextAlign.Center
    TableAlign.END -> TextAlign.End
}

private fun TableAlign.toBoxAlignment(): Alignment = when (this) {
    TableAlign.START -> Alignment.CenterStart
    TableAlign.CENTER -> Alignment.Center
    TableAlign.END -> Alignment.CenterEnd
}

private fun computeTableColumnWidths(table: TableData): List<Dp> {
    val colCount = table.headers.size
    return List(colCount) { col ->
        var maxChars = table.headers[col].text.length
        for (row in table.rows) {
            val len = row.getOrNull(col)?.text?.length ?: 0
            if (len > maxChars) maxChars = len
        }
        val estimatedDp = (maxChars * 7.4f + 22f).dp
        val minCol = if (maxChars <= 3) 44.dp else 64.dp
        estimatedDp.coerceIn(minCol, 240.dp)
    }
}

@Composable
private fun StreamingCursorPill(
    isActive: Boolean,
    color: Color,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val shouldAnimate = isActive && !reducedMotion

    val phaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) {
            phaseState.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phaseState.floatValue = (phaseState.floatValue + dt * 4.6f) % (2f * PI.toFloat())
                }
                lastNanos = frameNanos
            }
        }
    }
    val pulseAlpha: Float = if (shouldAnimate) {
        0.25f + 0.70f * ((sin(phaseState.floatValue.toDouble()).toFloat() + 1f) * 0.5f)
    } else {
        0.75f
    }

    Box(
        modifier = Modifier
            .width(10.dp)
            .height(4.dp)
            .graphicsLayer { alpha = pulseAlpha }
            .clip(RoundedCornerShape(AgxRadius.pill))
            .background(color),
    )
}
