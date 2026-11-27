package dev.antigravityx.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

internal const val MAX_DIFF_LINES = 300

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = AgxTheme.colors.textMuted,
        maxLines = 1,
    )
}

@Composable
internal fun CodeBlock(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .horizontalScroll(rememberScrollState())
            .padding(AgxSpacing.sm),
    ) {
        SelectionContainer {
            Text(
                text = text,
                style = AgxTextStyles.codeBlock,
                color = if (textColor == Color.Unspecified) colors.textPrimary else textColor,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun DiffText(
    diff: String,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
    val annotated = remember(diff, colors) { buildDiffAnnotated(diff, colors) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .horizontalScroll(rememberScrollState())
            .padding(AgxSpacing.sm),
    ) {
        SelectionContainer {
            Text(
                text = annotated,
                style = AgxTextStyles.codeBlock,
                color = colors.textPrimary,
                softWrap = false,
            )
        }
    }
}

internal fun buildDiffAnnotated(diff: String, colors: AgxColors): AnnotatedString {
    val lines = diff.lines()
    val shown = if (lines.size > MAX_DIFF_LINES) lines.take(MAX_DIFF_LINES) else lines
    return buildAnnotatedString {
        shown.forEachIndexed { index, line ->
            val style = when {
                line.startsWith("+++") || line.startsWith("---") || line.startsWith("@@") ->
                    SpanStyle(color = colors.textMuted)
                line.startsWith("+") ->
                    SpanStyle(color = colors.diffAddText, background = colors.diffAddBg)
                line.startsWith("-") ->
                    SpanStyle(color = colors.diffRemoveText, background = colors.diffRemoveBg)
                else -> SpanStyle(color = colors.textPrimary)
            }
            withStyle(style) { append(line) }
            if (index != shown.lastIndex) append("\n")
        }
        if (lines.size > shown.size) {
            append("\n")
            withStyle(SpanStyle(color = colors.textMuted)) {
                append("... ${lines.size - shown.size} more lines")
            }
        }
    }
}

internal fun truncate(text: String, maxChars: Int): String =
    if (text.length <= maxChars) text else text.take(maxChars) + "\n... truncated"
