package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.coroutines.delay

@Immutable
private enum class TableAlign {
    START,
    CENTER,
    END,
}

@Immutable
private data class TableData(
    val headers: List<AnnotatedString>,
    val alignments: List<TableAlign>,
    val rows: List<List<AnnotatedString>>,
    val rawMarkdown: String,
)

@Immutable
private sealed interface MarkdownBlock {
    @Immutable
    data class Heading(val level: Int, val content: AnnotatedString) : MarkdownBlock

    @Immutable
    data class CodeFence(val language: String, val code: String) : MarkdownBlock

    @Immutable
    data class Table(val data: TableData) : MarkdownBlock

    @Immutable
    data class ListItem(val marker: String, val content: AnnotatedString) : MarkdownBlock

    @Immutable
    data class BlockQuote(val content: AnnotatedString) : MarkdownBlock

    @Immutable
    data object HorizontalRule : MarkdownBlock

    @Immutable
    data class Paragraph(val content: AnnotatedString) : MarkdownBlock
}

/**
 * Zero-dependency Markdown renderer for chat messages.
 * Caches block + inline parsing via remember(text, colors, isError).
 * Renders a subtle pulsing pill cursor ONLY while isStreaming is true (0fps when idle).
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    isStreaming: Boolean = false,
) {
    val colors = AgxTheme.colors
    val blocks = remember(text, colors, isError) {
        parseMarkdownBlocks(text = text, colors = colors, isError = isError)
    }
    val baseColor = if (isError) colors.error else colors.textPrimary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        blocks.forEachIndexed { index, block ->
            val isLast = index == blocks.lastIndex
            when (block) {
                is MarkdownBlock.Heading -> {
                    val headingStyle: TextStyle = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    Text(
                        text = block.content,
                        style = headingStyle.copy(fontWeight = FontWeight.SemiBold),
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isError) colors.error else colors.accentSecondary,
                            modifier = Modifier.padding(end = AgxSpacing.sm),
                        )
                        Text(
                            text = block.content,
                            style = MaterialTheme.typography.bodyLarge,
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
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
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
                        style = MaterialTheme.typography.bodyLarge,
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
            // Header row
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

            // Body rows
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

    val pulseAlpha: Float = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "md_streaming_cursor")
        val alpha by transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 680, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "md_cursor_alpha",
        )
        alpha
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

private val NUMBERED_LIST_REGEX = Regex("^(\\d+\\.)\\s+(.*)$")
private val HORIZONTAL_RULE_REGEX = Regex("^([-*_])\\1{2,}\\s*$")

private fun parseMarkdownBlocks(
    text: String,
    colors: AgxColors,
    isError: Boolean,
): List<MarkdownBlock> {
    if (text.isEmpty()) return emptyList()

    val lines = text.replace("\r\n", "\n").split('\n')
    val blocks = ArrayList<MarkdownBlock>()
    val paragraphBuffer = StringBuilder()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            val content = parseInlineMarkdown(
                raw = paragraphBuffer.toString(),
                colors = colors,
                isError = isError,
            )
            blocks.add(MarkdownBlock.Paragraph(content))
            paragraphBuffer.setLength(0)
        }
    }

    var index = 0
    while (index < lines.size) {
        val rawLine = lines[index]
        val trimmed = rawLine.trim()

        // Blank line terminates current paragraph.
        if (trimmed.isEmpty()) {
            flushParagraph()
            index++
            continue
        }

        // Fenced code block (```lang ... ```). Handles unclosed fence gracefully during streaming.
        if (trimmed.startsWith("```")) {
            flushParagraph()
            val language = trimmed.removePrefix("```").trim()
            val codeBuilder = StringBuilder()
            index++
            while (index < lines.size) {
                val codeLine = lines[index]
                if (codeLine.trim().startsWith("```")) {
                    index++
                    break
                }
                if (codeBuilder.isNotEmpty()) codeBuilder.append('\n')
                codeBuilder.append(codeLine)
                index++
            }
            blocks.add(
                MarkdownBlock.CodeFence(
                    language = language,
                    code = codeBuilder.toString(),
                ),
            )
            continue
        }

        // GFM Pipe Table (header row followed by |---|---| alignment row)
        if ('|' in trimmed && index + 1 < lines.size) {
            val nextTrimmed = lines[index + 1].trim()
            val alignments = parseTableAlignments(nextTrimmed)
            if (alignments != null) {
                val rawHeaderCells = splitTableRow(trimmed)
                if (rawHeaderCells.isNotEmpty() &&
                    (rawHeaderCells.size == alignments.size ||
                        (rawHeaderCells.size >= 2 && alignments.size >= 2))
                ) {
                    flushParagraph()
                    val colCount = rawHeaderCells.size
                    val normalizedAlignments = List(colCount) { col ->
                        alignments.getOrElse(col) { TableAlign.START }
                    }
                    val headerAnnotated = rawHeaderCells.map { cell ->
                        parseInlineMarkdown(cell, colors, isError)
                    }
                    val rawLines = ArrayList<String>()
                    rawLines.add(rawLine)
                    rawLines.add(lines[index + 1])
                    index += 2

                    val parsedRows = ArrayList<List<AnnotatedString>>()
                    while (index < lines.size) {
                        val rowRaw = lines[index]
                        val rowTrimmed = rowRaw.trim()
                        if (rowTrimmed.isEmpty() || rowTrimmed.startsWith("```") || '|' !in rowTrimmed) {
                            break
                        }
                        if (parseTableAlignments(rowTrimmed) != null) {
                            index++
                            continue
                        }
                        rawLines.add(rowRaw)
                        val rawCells = splitTableRow(rowTrimmed)
                        val normalizedCells = List(colCount) { col ->
                            val rawCell = rawCells.getOrNull(col).orEmpty()
                            parseInlineMarkdown(rawCell, colors, isError)
                        }
                        parsedRows.add(normalizedCells)
                        index++
                    }

                    blocks.add(
                        MarkdownBlock.Table(
                            TableData(
                                headers = headerAnnotated,
                                alignments = normalizedAlignments,
                                rows = parsedRows,
                                rawMarkdown = rawLines.joinToString("\n"),
                            ),
                        ),
                    )
                    continue
                }
            }
        }

        // Horizontal rule (---, ***, ___).
        if (HORIZONTAL_RULE_REGEX.matches(trimmed)) {
            flushParagraph()
            blocks.add(MarkdownBlock.HorizontalRule)
            index++
            continue
        }

        // Headings (#, ##, ###).
        val headingLevel = countHeadingPrefix(trimmed)
        if (headingLevel > 0) {
            flushParagraph()
            val headingText = trimmed.substring(headingLevel).trimStart()
            blocks.add(
                MarkdownBlock.Heading(
                    level = headingLevel.coerceIn(1, 3),
                    content = parseInlineMarkdown(headingText, colors, isError),
                ),
            )
            index++
            continue
        }

        // Blockquote (> ...). Merges consecutive > lines.
        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteBuilder = StringBuilder()
            while (index < lines.size) {
                val qTrim = lines[index].trim()
                if (!qTrim.startsWith(">")) break
                val stripped = qTrim.removePrefix(">").trimStart()
                if (quoteBuilder.isNotEmpty()) quoteBuilder.append('\n')
                quoteBuilder.append(stripped)
                index++
            }
            blocks.add(
                MarkdownBlock.BlockQuote(
                    content = parseInlineMarkdown(quoteBuilder.toString(), colors, isError),
                ),
            )
            continue
        }

        // Unordered bullet list (- , * , + ).
        if ((trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) &&
            trimmed.length > 2
        ) {
            flushParagraph()
            val itemText = trimmed.substring(2).trimStart()
            blocks.add(
                MarkdownBlock.ListItem(
                    marker = "-",
                    content = parseInlineMarkdown(itemText, colors, isError),
                ),
            )
            index++
            continue
        }

        // Numbered list (1. , 2. , ...).
        val numberedMatch = NUMBERED_LIST_REGEX.matchEntire(trimmed)
        if (numberedMatch != null) {
            flushParagraph()
            blocks.add(
                MarkdownBlock.ListItem(
                    marker = numberedMatch.groupValues[1],
                    content = parseInlineMarkdown(numberedMatch.groupValues[2], colors, isError),
                ),
            )
            index++
            continue
        }

        // Plain paragraph line.
        if (paragraphBuffer.isNotEmpty()) {
            paragraphBuffer.append('\n')
        }
        paragraphBuffer.append(rawLine)
        index++
    }

    flushParagraph()
    return blocks
}

private val TABLE_ALIGN_CELL_REGEX = Regex("^:?-{1,}:?$")

private fun parseTableAlignments(trimmedLine: String): List<TableAlign>? {
    if ('|' !in trimmedLine) return null
    val cells = splitTableRow(trimmedLine)
    if (cells.isEmpty()) return null
    val alignments = ArrayList<TableAlign>(cells.size)
    for (cell in cells) {
        if (!TABLE_ALIGN_CELL_REGEX.matches(cell)) return null
        val startsColon = cell.startsWith(':')
        val endsColon = cell.endsWith(':')
        alignments.add(
            when {
                startsColon && endsColon -> TableAlign.CENTER
                endsColon -> TableAlign.END
                else -> TableAlign.START
            },
        )
    }
    return alignments
}

private fun splitTableRow(trimmedLine: String): List<String> {
    val cells = ArrayList<String>()
    val current = StringBuilder()
    var i = 0
    val n = trimmedLine.length
    var hasLeadingPipe = false
    var endsWithUnescapedPipe = false

    while (i < n) {
        val ch = trimmedLine[i]
        if (ch == '\\' && i + 1 < n && trimmedLine[i + 1] == '|') {
            current.append('|')
            i += 2
            continue
        }
        if (ch == '|') {
            if (i == 0) {
                hasLeadingPipe = true
            } else {
                cells.add(current.toString().trim())
                current.setLength(0)
            }
            if (i == n - 1) {
                endsWithUnescapedPipe = true
            }
            i++
            continue
        }
        current.append(ch)
        i++
    }

    val trailing = current.toString().trim()
    if (!endsWithUnescapedPipe || trailing.isNotEmpty() || !hasLeadingPipe) {
        if (trailing.isNotEmpty() || !endsWithUnescapedPipe) {
            cells.add(trailing)
        }
    }
    return cells
}

private fun countHeadingPrefix(trimmedLine: String): Int {
    var hashes = 0
    while (hashes < trimmedLine.length && hashes < 6 && trimmedLine[hashes] == '#') {
        hashes++
    }
    return if (hashes > 0 && hashes < trimmedLine.length && trimmedLine[hashes] == ' ') {
        hashes
    } else {
        0
    }
}

private fun parseInlineMarkdown(
    raw: String,
    colors: AgxColors,
    isError: Boolean,
): AnnotatedString {
    val codeSpanStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        color = if (isError) colors.error else colors.textPrimary,
        background = colors.surfaceHover.copy(alpha = if (colors.isDark) 0.85f else 0.90f),
    )
    val boldStyle = SpanStyle(fontWeight = FontWeight.SemiBold)
    val italicStyle = SpanStyle(fontStyle = FontStyle.Italic)
    val linkColor = when {
        isError -> colors.error
        colors.isDark -> colors.accentPrismBlue
        else -> colors.accentPrimary
    }
    val linkStyle = SpanStyle(
        color = linkColor,
        fontWeight = FontWeight.Medium,
        textDecoration = TextDecoration.Underline,
    )

    return buildAnnotatedString {
        var i = 0
        val n = raw.length
        while (i < n) {
            val ch = raw[i]

            // Inline code: `code`
            if (ch == '`') {
                val close = raw.indexOf('`', startIndex = i + 1)
                if (close > i + 1) {
                    withStyle(codeSpanStyle) {
                        append(' ')
                        append(raw.substring(i + 1, close))
                        append(' ')
                    }
                    i = close + 1
                    continue
                }
            }

            // Markdown link: [label](url) -> render clean styled label, stripping raw URL clutter.
            if (ch == '[') {
                val closeBracket = raw.indexOf(']', startIndex = i + 1)
                if (closeBracket > i && closeBracket + 1 < n && raw[closeBracket + 1] == '(') {
                    val closeParen = raw.indexOf(')', startIndex = closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = raw.substring(i + 1, closeBracket)
                        val url = raw.substring(closeBracket + 2, closeParen)
                        val display = label.ifBlank { cleanLinkFallback(url) }
                        val safeUrl = url.trim()
                        if (safeUrl.startsWith("https://", ignoreCase = true) ||
                            safeUrl.startsWith("http://", ignoreCase = true)
                        ) {
                            withLink(
                                LinkAnnotation.Url(
                                    url = safeUrl,
                                    styles = TextLinkStyles(style = linkStyle),
                                ),
                            ) {
                                append(display)
                            }
                        } else {
                            withStyle(linkStyle) {
                                append(display)
                            }
                        }
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Bold + italic: ***text***
            if (ch == '*' && i + 2 < n && raw[i + 1] == '*' && raw[i + 2] == '*') {
                val close = raw.indexOf("***", startIndex = i + 3)
                if (close > i + 3) {
                    withStyle(boldStyle.merge(italicStyle)) {
                        append(raw.substring(i + 3, close))
                    }
                    i = close + 3
                    continue
                }
            }

            // Bold: **text**
            if (ch == '*' && i + 1 < n && raw[i + 1] == '*') {
                val close = raw.indexOf("**", startIndex = i + 2)
                if (close > i + 2) {
                    withStyle(boldStyle) {
                        append(parseInlineMarkdown(raw.substring(i + 2, close), colors, isError))
                    }
                    i = close + 2
                    continue
                }
            }

            // Italic: *text* (only when not followed by space so math/bullets stay intact)
            if (ch == '*' && i + 1 < n && raw[i + 1] != ' ' && raw[i + 1] != '*') {
                val close = raw.indexOf('*', startIndex = i + 1)
                if (close > i + 1 && raw[close - 1] != ' ') {
                    withStyle(italicStyle) {
                        append(raw.substring(i + 1, close))
                    }
                    i = close + 1
                    continue
                }
            }

            append(ch)
            i++
        }
    }
}

private fun cleanLinkFallback(url: String): String {
    val trimmed = url.trim()
    val withoutFilePrefix = if (trimmed.startsWith("file://")) {
        trimmed.removePrefix("file://").substringBefore('#')
    } else {
        trimmed
    }
    val tail = withoutFilePrefix.substringAfterLast('/')
    return tail.ifBlank { withoutFilePrefix }
}
