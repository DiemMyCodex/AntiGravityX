package dev.antigravityx.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.HeatmapCell
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

@Immutable
enum class StatsRange(
    val days: Int,
    val label: String,
) {
    ALL(0, "All"),
    DAYS_30(30, "30d"),
    DAYS_7(7, "7d"),
}

@Composable
fun OverviewStatsCard(
    stats: OverviewStats,
    selectedRange: StatsRange,
    onSelectRange: (StatsRange) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    val colors = AgxTheme.colors
    val cachePercentText = remember(stats.cacheHitRate) {
        formatCacheHitRate(stats.cacheHitRate)
    }
    val totalTokensText = remember(stats.totalTokens) {
        formatCompactCount(stats.totalTokens)
    }
    val topModelText = remember(stats.topModel) {
        formatModelDisplay(stats.topModel)
    }
    val bookCaption = remember(stats.bookEquivalent, stats.totalTokens) {
        formatBookEquivalentCaption(stats.bookEquivalent, stats.totalTokens)
    }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.lg,
        elevation = AgxElevation.card,
        contentPadding = PaddingValues(AgxSpacing.lg),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Overview",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isLoading) "Syncing local transcripts..." else "Local session telemetry",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
                RangeFilterRow(
                    selectedRange = selectedRange,
                    onSelectRange = onSelectRange,
                )
            }

            // Mobile-first 2 columns x 3 rows metric grid (zero horizontal overflow at 375dp)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    MetricTile(
                        label = "Conversations",
                        value = formatInteger(stats.conversations),
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Messages",
                        value = formatInteger(stats.messages),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    MetricTile(
                        label = "Total Tokens",
                        value = totalTokensText,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Active Days",
                        value = formatInteger(stats.activeDays),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    MetricTile(
                        label = "Cache Hit %",
                        value = cachePercentText,
                        accentValue = stats.cacheHitRate > 0.0,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Most Used Model",
                        value = topModelText,
                        compactValue = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ActivityHeatmapBlock(
                cells = stats.heatmap,
                caption = bookCaption,
            )
        }
    }
}

@Composable
private fun RangeFilterRow(
    selectedRange: StatsRange,
    onSelectRange: (StatsRange) -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Row(
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatsRange.entries.forEach { range ->
            val isSelected = range == selectedRange
            val interactionSource = remember(range) { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val scale by rememberPressScaleState(
                pressed = pressed,
                reducedMotion = reducedMotion,
                pressedScale = 0.95f,
            )

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = AgxSpacing.minTapTarget, minHeight = AgxSpacing.minTapTarget)
                    .semantics {
                        selected = isSelected
                        contentDescription = "Filter stats range ${range.label}"
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelectRange(range) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            shape = pillShape
                            clip = true
                        }
                        .background(if (isSelected) colors.accentPrimary else colors.surfaceSubtle)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) colors.accentPrimary else colors.borderHairline,
                            shape = pillShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = range.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) colors.textOnAccent else colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accentValue: Boolean = false,
    compactValue: Boolean = false,
) {
    val colors = AgxTheme.colors
    val tileShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Column(
        modifier = modifier
            .graphicsLayer {
                shape = tileShape
                clip = true
            }
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderSubtle, shape = tileShape)
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = if (compactValue) {
                MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            } else {
                AgxTextStyles.metricValue
            },
            color = if (accentValue) colors.accentPrimary else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ActivityHeatmapBlock(
    cells: ImmutableList<HeatmapCell>,
    caption: String,
) {
    val colors = AgxTheme.colors
    val blockShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                shape = blockShape
                clip = true
            }
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderSubtle, shape = blockShape)
            .padding(AgxSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Daily Activity",
                style = MaterialTheme.typography.labelMedium,
                color = colors.textPrimary,
                maxLines = 1,
            )
            HeatmapLegend()
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp),
        ) {
            val rows = 7
            val gapPx = 3.dp.toPx()
            val maxCols = max(7, min(20, floor((size.width + gapPx) / (11.dp.toPx() + gapPx)).toInt()))
            val cellWidth = ((size.width - gapPx * (maxCols - 1)) / maxCols).coerceAtLeast(2f)
            val cellHeight = ((size.height - gapPx * (rows - 1)) / rows).coerceAtLeast(2f)
            val cellSize = min(cellWidth, cellHeight)
            val totalGridWidth = maxCols * cellSize + (maxCols - 1) * gapPx
            val totalGridHeight = rows * cellSize + (rows - 1) * gapPx
            val startX = ((size.width - totalGridWidth) * 0.5f).coerceAtLeast(0f)
            val startY = ((size.height - totalGridHeight) * 0.5f).coerceAtLeast(0f)
            val cornerPx = (cellSize * 0.24f).coerceAtLeast(0f)

            val totalSlots = rows * maxCols
            val visibleCells = if (cells.size > totalSlots) {
                cells.subList(cells.size - totalSlots, cells.size)
            } else {
                cells
            }
            val offsetSlots = (totalSlots - visibleCells.size).coerceAtLeast(0)

            for (slot in 0 until totalSlots) {
                val col = slot / rows
                val row = slot % rows
                val dataIndex = slot - offsetSlots
                val level = if (dataIndex in visibleCells.indices) {
                    visibleCells[dataIndex].level
                } else {
                    0
                }
                val x = startX + col * (cellSize + gapPx)
                val y = startY + row * (cellSize + gapPx)
                drawRoundRect(
                    color = colors.heatmapColor(level),
                    topLeft = Offset(x, y),
                    size = Size(cellSize, cellSize),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
            }
        }

        Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeatmapLegend() {
    val colors = AgxTheme.colors
    val dotShape = remember { RoundedCornerShape(3.dp) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        Text(
            text = "Less",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            maxLines = 1,
        )
        for (level in 0..4) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(color = colors.heatmapColor(level), shape = dotShape),
            )
        }
        Text(
            text = "More",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            maxLines = 1,
        )
    }
}

private fun formatInteger(value: Int): String =
    String.format(Locale.US, "%,d", value.coerceAtLeast(0))

private fun formatCompactCount(value: Long): String {
    val safe = value.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", safe / 1_000_000_000.0)
        safe >= 1_000_000L -> String.format(Locale.US, "%.1fM", safe / 1_000_000.0)
        safe >= 1_000L -> String.format(Locale.US, "%.1fK", safe / 1_000.0)
        else -> safe.toString()
    }
}

private fun formatCacheHitRate(rate: Double): String {
    if (rate.isNaN() || rate.isInfinite() || rate <= 0.0) return "0.0%"
    val percent = if (rate <= 1.0) rate * 100.0 else rate
    return String.format(Locale.US, "%.1f%%", percent.coerceIn(0.0, 100.0))
}

private fun formatModelDisplay(model: String): String {
    val trimmed = model.trim()
    if (trimmed.isEmpty()) return "--"
    return trimmed
}

private fun formatBookEquivalentCaption(bookEquivalent: Double, totalTokens: Long): String {
    if (totalTokens <= 0L || bookEquivalent <= 0.0 || bookEquivalent.isNaN()) {
        return "No transcript volume recorded in this window yet"
    }
    val rounded = if (bookEquivalent >= 10.0) {
        String.format(Locale.US, "%.0f", bookEquivalent)
    } else {
        String.format(Locale.US, "%.1f", bookEquivalent)
    }
    val unit = if (rounded == "1.0" || rounded == "1") "book" else "books"
    return "~$rounded $unit of Animal Farm (~38.9K tokens/book)"
}
