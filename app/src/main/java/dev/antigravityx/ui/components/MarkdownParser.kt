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

internal fun parseMarkdownBlocks(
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
                    content = parseInlineMarkdown(headingText, colors, isError),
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
                    content = parseInlineMarkdown(quoteBuilder.toString(), colors, isError),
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
                    content = parseInlineMarkdown(itemText, colors, isError),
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
                    content = parseInlineMarkdown(numberedMatch.groupValues[2], colors, isError),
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
