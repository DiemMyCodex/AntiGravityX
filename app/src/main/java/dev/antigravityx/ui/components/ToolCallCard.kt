package dev.antigravityx.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Terminal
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import dev.antigravityx.model.UnknownEventRecord
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

private const val MAX_OUTPUT_CHARS = 4_000
private const val MAX_DIFF_LINES = 300
private const val MAX_UNKNOWN_PAYLOAD_CHARS = 800

private enum class ToolKind { READ, EDIT, WRITE, RUN, OTHER }

private fun toolKindOf(name: String): ToolKind {
    val n = name.lowercase()
    return when {
        "run" in n || "command" in n || "shell" in n || "bash" in n || "exec" in n -> ToolKind.RUN
        "edit" in n || "replace" in n || "patch" in n -> ToolKind.EDIT
        "write" in n || "create" in n -> ToolKind.WRITE
        "read" in n || "view" in n || "grep" in n || "list" in n || "search" in n || "find" in n -> ToolKind.READ
        else -> ToolKind.OTHER
    }
}

private fun toolIcon(kind: ToolKind): ImageVector = when (kind) {
    ToolKind.READ -> Icons.Rounded.Description
    ToolKind.EDIT -> Icons.Rounded.Edit
    ToolKind.WRITE -> Icons.Rounded.Save
    ToolKind.RUN -> Icons.Rounded.Terminal
    ToolKind.OTHER -> Icons.Rounded.Build
}

private fun statusLabel(item: ToolCallItem): String = when (item.status) {
    ToolCallStatus.RUNNING -> "Running"
    ToolCallStatus.COMPLETED -> if (item.isError) "Failed" else "Done"
    ToolCallStatus.FAILED -> "Failed"
    ToolCallStatus.DENIED -> "Denied"
    ToolCallStatus.PENDING_APPROVAL -> "Awaiting approval"
}

private fun statusColors(item: ToolCallItem, colors: AgxColors): Triple<Color, Color, Color> {
    // Triple(fill, border, text)
    return when {
        item.isError || item.status == ToolCallStatus.FAILED -> Triple(
            colors.errorSurface,
            colors.error.copy(alpha = 0.45f),
            colors.error,
        )
        item.status == ToolCallStatus.DENIED || item.status == ToolCallStatus.PENDING_APPROVAL -> Triple(
            colors.warningSurface,
            colors.warning.copy(alpha = 0.45f),
            colors.warning,
        )
        item.status == ToolCallStatus.RUNNING -> Triple(
            colors.surfaceSubtle,
            colors.accentPrismBlue.copy(alpha = 0.45f),
            if (colors.isDark) colors.accentPrismBlue else colors.textPrimary,
        )
        else -> Triple(
            colors.successSurface,
            colors.success.copy(alpha = 0.45f),
            colors.success,
        )
    }
}

/**
 * Expandable optical glass card for a single tool execution. Handles read/edit/write/run
 * tools with unified-diff coloring and degrades to a generic card for any unknown tool name
 * (forward compatible with newer agy versions). Static content only: 0fps when idle.
 */
@Composable
fun ToolCallCard(
    item: ToolCallItem,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
) {
    val colors = AgxTheme.colors
    val kind = remember(item.name) { toolKindOf(item.name) }
    var expanded by remember(item.callId) {
        mutableStateOf(initiallyExpanded || item.status == ToolCallStatus.PENDING_APPROVAL)
    }
    val (pillFill, pillBorder, pillText) = statusColors(item, colors)
    val hasBody = item.argumentsSummary.isNotBlank() ||
        !item.diff.isNullOrBlank() ||
        item.output.isNotBlank()

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .clickable(enabled = hasBody) { expanded = !expanded }
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = toolIcon(kind),
                    contentDescription = null,
                    tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(AgxSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title.ifBlank { item.name },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.argumentsSummary.isNotBlank()) {
                        Text(
                            text = item.argumentsSummary,
                            style = AgxTextStyles.codeInline,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
                OpticalPill(
                    containerColor = pillFill,
                    borderColor = pillBorder,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = statusLabel(item),
                        style = AgxTextStyles.badge,
                        color = pillText,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (hasBody) {
                    Spacer(modifier = Modifier.width(AgxSpacing.xs))
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = colors.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (expanded && hasBody) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = AgxSpacing.md,
                            end = AgxSpacing.md,
                            bottom = AgxSpacing.md,
                        ),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    if (item.argumentsSummary.isNotBlank()) {
                        SectionLabel(if (kind == ToolKind.RUN) "Command" else "Arguments")
                        CodeBlock(
                            text = if (kind == ToolKind.RUN) "$ ${item.argumentsSummary}" else item.argumentsSummary,
                        )
                    }
                    if (!item.diff.isNullOrBlank()) {
                        SectionLabel("Diff")
                        DiffText(diff = item.diff)
                    }
                    if (item.output.isNotBlank()) {
                        SectionLabel("Output")
                        CodeBlock(
                            text = truncate(item.output, MAX_OUTPUT_CHARS),
                            textColor = if (item.isError) colors.error else colors.textPrimary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Fallback card for ACP events this client does not recognize yet (agy 1.5.19+).
 */
@Composable
fun UnknownEventCard(
    record: UnknownEventRecord,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    var expanded by remember(record.rawType, record.payload) { mutableStateOf(false) }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Build,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(AgxSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unrecognized event",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = record.rawType.ifBlank { "unknown" },
                        style = AgxTextStyles.codeInline,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = colors.textMuted,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (expanded) {
                Box(
                    modifier = Modifier.padding(
                        start = AgxSpacing.md,
                        end = AgxSpacing.md,
                        bottom = AgxSpacing.md,
                    ),
                ) {
                    CodeBlock(text = truncate(record.payload, MAX_UNKNOWN_PAYLOAD_CHARS))
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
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
        Text(
            text = text,
            style = AgxTextStyles.codeBlock,
            color = if (textColor == Color.Unspecified) colors.textPrimary else textColor,
            softWrap = false,
        )
    }
}

/**
 * Unified-diff renderer: added lines use diffAdd tokens, removed lines use diffRemove tokens,
 * hunk headers are muted. Shared by ToolCallCard and PermissionDialog.
 */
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
        Text(
            text = annotated,
            style = AgxTextStyles.codeBlock,
            color = colors.textPrimary,
            softWrap = false,
        )
    }
}

private fun buildDiffAnnotated(diff: String, colors: AgxColors): AnnotatedString {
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

private fun truncate(text: String, maxChars: Int): String =
    if (text.length <= maxChars) text else text.take(maxChars) + "\n... truncated"
