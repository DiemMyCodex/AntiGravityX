package dev.antigravityx.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import dev.antigravityx.ui.theme.AgxColors

@Immutable
internal enum class TableAlign {
    START,
    CENTER,
    END,
}

@Immutable
internal data class TableData(
    val headers: List<AnnotatedString>,
    val alignments: List<TableAlign>,
    val rows: List<List<AnnotatedString>>,
    val rawMarkdown: String,
)

@Immutable
internal sealed interface MarkdownBlock {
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

private val NUMBERED_LIST_REGEX = Regex("^(\\d+\\.)\\s+(.*)$")
private val HORIZONTAL_RULE_REGEX = Regex("^([-*_])\\1{2,}\\s*$")
private val SWARM_HIGHLIGHT_MENTION_REGEX = Regex("@[A-Za-z0-9_#-]+")
private val SWARM_HIGHLIGHT_SEQ_REGEX = Regex("#\\d+")

internal fun applySwarmHighlights(
    annotated: AnnotatedString,
    colors: AgxColors,
): AnnotatedString {
    val text = annotated.text
    if (text.isEmpty() || ('@' !in text && '#' !in text)) return annotated
    val mentionColor = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
    val builder = AnnotatedString.Builder(annotated)
    for (match in SWARM_HIGHLIGHT_MENTION_REGEX.findAll(text)) {
        builder.addStyle(
            style = SpanStyle(color = mentionColor, fontWeight = FontWeight.SemiBold),
            start = match.range.first,
            end = match.range.last + 1,
        )
    }
    for (match in SWARM_HIGHLIGHT_SEQ_REGEX.findAll(text)) {
        builder.addStyle(
            style = SpanStyle(color = colors.accentPrismBlue, fontWeight = FontWeight.SemiBold),
            start = match.range.first,
            end = match.range.last + 1,
        )
    }
    return builder.toAnnotatedString()
}

internal fun parseMarkdownBlocks(
    text: String,
    colors: AgxColors,
    isError: Boolean,
    highlightSwarmTokens: Boolean = false,
    boldWeight: FontWeight = FontWeight.SemiBold,
    codeSpanStyleOverride: SpanStyle? = null,
): List<MarkdownBlock> {
    val rawBlocks = parseMarkdownBlocksCore(
        text = text,
        colors = colors,
        isError = isError,
        boldWeight = boldWeight,
        codeSpanStyleOverride = codeSpanStyleOverride,
    )
    if (!highlightSwarmTokens) return rawBlocks
    return rawBlocks.map { block ->
        when (block) {
            is MarkdownBlock.Heading -> block.copy(content = applySwarmHighlights(block.content, colors))
            is MarkdownBlock.ListItem -> block.copy(content = applySwarmHighlights(block.content, colors))
            is MarkdownBlock.BlockQuote -> block.copy(content = applySwarmHighlights(block.content, colors))
            is MarkdownBlock.Paragraph -> block.copy(content = applySwarmHighlights(block.content, colors))
            is MarkdownBlock.CodeFence, is MarkdownBlock.Table, MarkdownBlock.HorizontalRule -> block
        }
    }
}

private fun parseMarkdownBlocksCore(
    text: String,
    colors: AgxColors,
    isError: Boolean,
    boldWeight: FontWeight = FontWeight.SemiBold,
    codeSpanStyleOverride: SpanStyle? = null,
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
                boldWeight = boldWeight,
                codeSpanStyleOverride = codeSpanStyleOverride,
            )
            blocks.add(MarkdownBlock.Paragraph(content))
            paragraphBuffer.setLength(0)
        }
    }

    var index = 0
    while (index < lines.size) {
        val rawLine = lines[index]
        val trimmed = rawLine.trim()

        if (trimmed.isEmpty()) {
            flushParagraph()
            index++
            continue
        }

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
                        parseInlineMarkdown(cell, colors, isError, boldWeight, codeSpanStyleOverride)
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
                            parseInlineMarkdown(rawCell, colors, isError, boldWeight, codeSpanStyleOverride)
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

        if (HORIZONTAL_RULE_REGEX.matches(trimmed)) {
            flushParagraph()
            blocks.add(MarkdownBlock.HorizontalRule)
            index++
            continue
        }

        val headingLevel = countHeadingPrefix(trimmed)
        if (headingLevel > 0) {
            flushParagraph()
            val headingText = trimmed.substring(headingLevel).trimStart()
            blocks.add(
                MarkdownBlock.Heading(
                    level = headingLevel.coerceIn(1, 3),
                    content = parseInlineMarkdown(headingText, colors, isError, boldWeight, codeSpanStyleOverride),
                ),
            )
            index++
            continue
        }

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
                    content = parseInlineMarkdown(quoteBuilder.toString(), colors, isError, boldWeight, codeSpanStyleOverride),
                ),
            )
            continue
        }

        if ((trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) &&
            trimmed.length > 2
        ) {
            flushParagraph()
            val itemText = trimmed.substring(2).trimStart()
            blocks.add(
                MarkdownBlock.ListItem(
                    marker = "-",
                    content = parseInlineMarkdown(itemText, colors, isError, boldWeight, codeSpanStyleOverride),
                ),
            )
            index++
            continue
        }

        val numberedMatch = NUMBERED_LIST_REGEX.matchEntire(trimmed)
        if (numberedMatch != null) {
            flushParagraph()
            blocks.add(
                MarkdownBlock.ListItem(
                    marker = numberedMatch.groupValues[1],
                    content = parseInlineMarkdown(numberedMatch.groupValues[2], colors, isError, boldWeight, codeSpanStyleOverride),
                ),
            )
            index++
            continue
        }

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

internal fun parseInlineMarkdown(
    raw: String,
    colors: AgxColors,
    isError: Boolean,
    boldWeight: FontWeight = FontWeight.SemiBold,
    codeSpanStyleOverride: SpanStyle? = null,
): AnnotatedString {
    val codeSpanStyle = codeSpanStyleOverride ?: SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontStyle = FontStyle.Normal,
        fontSize = 13.sp,
        color = if (isError) colors.error else colors.textPrimary,
        background = colors.surfaceHover.copy(alpha = if (colors.isDark) 0.85f else 0.90f),
    )
    val boldStyle = SpanStyle(fontWeight = boldWeight)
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

            if (ch == '*') {
                val emphasis = matchEmphasis(raw, i, boldStyle, italicStyle)
                if (emphasis != null) {
                    val (markerLen, close, style) = emphasis
                    withStyle(style) {
                        append(
                            parseInlineMarkdown(
                                raw = raw.substring(i + markerLen, close),
                                colors = colors,
                                isError = isError,
                                boldWeight = boldWeight,
                                codeSpanStyleOverride = codeSpanStyleOverride,
                            ),
                        )
                    }
                    i = close + markerLen
                    continue
                }
            }

            append(ch)
            i++
        }
    }
}

private fun matchEmphasis(
    raw: String,
    start: Int,
    boldStyle: SpanStyle,
    italicStyle: SpanStyle,
): Triple<Int, Int, SpanStyle>? {
    val n = raw.length
    if (start + 2 < n && raw[start + 1] == '*' && raw[start + 2] == '*') {
        val close = findClosingEmphasis(raw, start + 3, 3)
        if (close > start + 3) {
            return Triple(3, close, boldStyle.merge(italicStyle))
        }
    }
    if (start + 1 < n && raw[start + 1] == '*') {
        val close = findClosingEmphasis(raw, start + 2, 2)
        if (close > start + 2) {
            return Triple(2, close, boldStyle)
        }
    }
    if (start + 1 < n && raw[start + 1] != ' ' && raw[start + 1] != '*') {
        val close = findClosingEmphasis(raw, start + 1, 1)
        if (close > start + 1) {
            return Triple(1, close, italicStyle)
        }
    }
    return null
}

private fun findClosingEmphasis(raw: String, openEnd: Int, markerLen: Int): Int {
    val n = raw.length
    var j = openEnd
    while (j < n) {
        if (raw[j] == '`') {
            val codeClose = raw.indexOf('`', startIndex = j + 1)
            if (codeClose > j + 1) {
                j = codeClose + 1
                continue
            }
        }
        if (raw[j] == '[') {
            val closeBracket = raw.indexOf(']', startIndex = j + 1)
            if (closeBracket > j && closeBracket + 1 < n && raw[closeBracket + 1] == '(') {
                val closeParen = raw.indexOf(')', startIndex = closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    j = closeParen + 1
                    continue
                }
            }
        }
        if (raw[j] == '*') {
            var starRun = 0
            while (j + starRun < n && raw[j + starRun] == '*') {
                starRun++
            }
            when (markerLen) {
                3 -> if (starRun >= 3) return j
                2 -> if (starRun >= 2) return j + starRun - 2
                1 -> {
                    val prevNonSpace = j > openEnd && raw[j - 1] != ' '
                    if (prevNonSpace && (starRun == 1 || starRun >= 3)) {
                        return j + starRun - 1
                    }
                }
            }
            j += starRun
            continue
        }
        j++
    }
    return -1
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
