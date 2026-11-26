package dev.antigravityx.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.HeatmapCell
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    val reducedMotion = AgxTheme.reducedMotion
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

    val stage0 = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val stage1 = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val stage2 = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val stage3 = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            stage0.snapTo(1f)
            stage1.snapTo(1f)
            stage2.snapTo(1f)
            stage3.snapTo(1f)
        } else {
            val stages = listOf(stage0, stage1, stage2, stage3)
            stages.forEachIndexed { index, anim ->
                launch {
                    if (index > 0) delay(index * 45L)
                    if (anim.value < 1f) {
                        anim.animateTo(1f, AgxMotion.OndaBouncyFloat)
                    }
                }
            }
        }
    }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.lg,
        elevation = AgxElevation.card,
        frostedBackdrop = true,
        contentPadding = PaddingValues(AgxSpacing.md),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = stage0.value
                        alpha = p.coerceIn(0f, 1f)
                        translationY = (1f - p) * 10.dp.toPx()
                    },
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

            // Crisp 3 columns x 2 rows metric grid inspired by desktop overview card (zero overflow at 375dp)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val p = stage1.value
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 12.dp.toPx()
                        },
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    MetricTile(
                        label = "Conversations",
                        value = formatInteger(stats.conversations),
                        reducedMotion = reducedMotion,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Messages",
                        value = formatInteger(stats.messages),
                        reducedMotion = reducedMotion,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Total Tokens",
                        value = totalTokensText,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val p = stage2.value
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 12.dp.toPx()
                        },
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    MetricTile(
                        label = "Active Days",
                        value = formatInteger(stats.activeDays),
                        reducedMotion = reducedMotion,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Cache Hit",
                        value = cachePercentText,
                        accentValue = stats.cacheHitRate > 0.0,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        label = "Top Model",
                        value = topModelText,
                        compactValue = true,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            ActivityHeatmapBlock(
                cells = stats.heatmap,
                caption = bookCaption,
                revealProgress = stage3.value,
                modifier = Modifier.graphicsLayer {
                    val p = stage3.value
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 14.dp.toPx()
                },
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
    val haptic = LocalHapticFeedback.current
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
                pressedScale = 0.94f,
            )
            val pillBg by animateColorAsState(
                targetValue = if (isSelected) colors.accentPrimary else colors.surfaceSubtle,
                animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
                label = "range_pill_bg",
            )
            val pillBorder by animateColorAsState(
                targetValue = if (isSelected) colors.accentPrimary else colors.borderHairline,
                animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
                label = "range_pill_border",
            )
            val pillText by animateColorAsState(
                targetValue = if (isSelected) colors.textOnAccent else colors.textSecondary,
                animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
                label = "range_pill_text",
            )

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .semantics {
                        selected = isSelected
                        contentDescription = "Filter stats range ${range.label}"
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectRange(range)
                        },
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
                        .background(pillBg)
                        .border(
                            width = 1.dp,
                            color = pillBorder,
                            shape = pillShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = range.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = pillText,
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
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    accentValue: Boolean = false,
    compactValue: Boolean = false,
) {
    val colors = AgxTheme.colors
    val tileShape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }

    Column(
        modifier = modifier
            .graphicsLayer {
                shape = tileShape
                clip = true
            }
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderSubtle, shape = tileShape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.xxs),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (fadeIn(AgxMotion.snappySpec(false)) + slideInVertically(AgxMotion.snappySpec(false)) { it / 3 }) togetherWith
                        (fadeOut(AgxMotion.snappySpec(false)) + slideOutVertically(AgxMotion.snappySpec(false)) { -it / 3 })
                }
            },
            label = "metric_value_transition",
        ) { animatedValue ->
            Text(
                text = animatedValue,
                style = if (compactValue) {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    AgxTextStyles.metricValue.copy(fontSize = 18.sp, lineHeight = 24.sp)
                },
                color = if (accentValue) colors.success else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ActivityHeatmapBlock(
    cells: ImmutableList<HeatmapCell>,
    caption: String,
    revealProgress: Float,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val blockShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    val tooltipShape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var selectedCellSlot by remember(cells) { mutableStateOf<Int?>(null) }
    var lastSelectedCell by remember(cells) { mutableStateOf<HeatmapCell?>(null) }

    val gapPx = remember(density) { with(density) { 3.dp.toPx() } }
    val minCellStepPx = remember(density) { with(density) { 14.dp.toPx() } }
    val rows = 7
    val maxCols = remember(canvasSize.width, gapPx, minCellStepPx) {
        if (canvasSize.width <= 0) {
            16
        } else {
            max(7, min(20, floor((canvasSize.width + gapPx) / minCellStepPx).toInt()))
        }
    }
    val totalSlots = rows * maxCols
    val visibleCells = remember(cells, totalSlots) {
        if (cells.size > totalSlots) {
            cells.subList(cells.size - totalSlots, cells.size)
        } else {
            cells
        }
    }
    val offsetSlots = (totalSlots - visibleCells.size).coerceAtLeast(0)
    val activeCell = remember(selectedCellSlot, visibleCells, offsetSlots) {
        val slot = selectedCellSlot ?: return@remember null
        val dataIndex = slot - offsetSlots
        if (dataIndex in visibleCells.indices) visibleCells[dataIndex] else null
    }
    if (activeCell != null) {
        lastSelectedCell = activeCell
    }

    val tooltipEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(AgxMotion.standardSpec(false)) + expandVertically(AgxMotion.standardSpec(false))
        }
    }
    val tooltipExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(AgxMotion.snappySpec(false)) + shrinkVertically(AgxMotion.snappySpec(false))
        }
    }

    Column(
        modifier = modifier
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
            HeatmapLegend(isDark = colors.isDark)
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .onSizeChanged { canvasSize = it }
                .pointerInput(visibleCells, maxCols, offsetSlots, gapPx) {
                    detectTapGestures { tapOffset ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        if (w <= 0f || h <= 0f) return@detectTapGestures
                        val cellWidth = ((w - gapPx * (maxCols - 1)) / maxCols).coerceAtLeast(2f)
                        val cellHeight = ((h - gapPx * (rows - 1)) / rows).coerceAtLeast(2f)
                        val cellSize = min(cellWidth, cellHeight)
                        val totalGridWidth = maxCols * cellSize + (maxCols - 1) * gapPx
                        val totalGridHeight = rows * cellSize + (rows - 1) * gapPx
                        val startX = ((w - totalGridWidth) * 0.5f).coerceAtLeast(0f)
                        val startY = ((h - totalGridHeight) * 0.5f).coerceAtLeast(0f)
                        val step = cellSize + gapPx
                        val col = floor((tapOffset.x - startX) / step).toInt()
                        val row = floor((tapOffset.y - startY) / step).toInt()
                        if (col in 0 until maxCols && row in 0 until rows) {
                            val slot = col * rows + row
                            val dataIndex = slot - offsetSlots
                            if (dataIndex in visibleCells.indices) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedCellSlot = if (selectedCellSlot == slot) null else slot
                            } else {
                                selectedCellSlot = null
                            }
                        } else {
                            selectedCellSlot = null
                        }
                    }
                },
        ) {
            val cellWidth = ((size.width - gapPx * (maxCols - 1)) / maxCols).coerceAtLeast(2f)
            val cellHeight = ((size.height - gapPx * (rows - 1)) / rows).coerceAtLeast(2f)
            val cellSize = min(cellWidth, cellHeight)
            val totalGridWidth = maxCols * cellSize + (maxCols - 1) * gapPx
            val totalGridHeight = rows * cellSize + (rows - 1) * gapPx
            val startX = ((size.width - totalGridWidth) * 0.5f).coerceAtLeast(0f)
            val startY = ((size.height - totalGridHeight) * 0.5f).coerceAtLeast(0f)
            val cornerPx = (cellSize * 0.24f).coerceAtLeast(0f)
            val revealScale = revealProgress.coerceIn(0.6f, 1f)

            for (slot in 0 until totalSlots) {
                val col = slot / rows
                val row = slot % rows
                val dataIndex = slot - offsetSlots
                val level = if (dataIndex in visibleCells.indices) {
                    visibleCells[dataIndex].clampedLevel
                } else {
                    0
                }
                val isSelected = selectedCellSlot == slot && dataIndex in visibleCells.indices
                val drawSize = if (isSelected) cellSize * 1.06f else cellSize * revealScale
                val inset = (cellSize - drawSize) * 0.5f
                val x = startX + col * (cellSize + gapPx) + inset
                val y = startY + row * (cellSize + gapPx) + inset
                drawRoundRect(
                    color = heatmapGreenColor(level = level, isDark = colors.isDark),
                    topLeft = Offset(x, y),
                    size = Size(drawSize, drawSize),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                if (isSelected) {
                    drawRoundRect(
                        color = colors.textPrimary,
                        topLeft = Offset(x - 1.dp.toPx(), y - 1.dp.toPx()),
                        size = Size(drawSize + 2.dp.toPx(), drawSize + 2.dp.toPx()),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = activeCell != null,
            enter = tooltipEnter,
            exit = tooltipExit,
        ) {
            val shown = activeCell ?: lastSelectedCell
            if (shown != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(tooltipShape)
                        .background(colors.surfaceGlassElevated)
                        .border(width = 1.dp, color = colors.borderHairline, shape = tooltipShape)
                        .clickable(role = Role.Button) { selectedCellSlot = null }
                        .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(heatmapGreenColor(level = shown.clampedLevel, isDark = colors.isDark)),
                    )
                    Text(
                        text = buildHeatmapTooltipText(shown),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss cell details",
                        tint = colors.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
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
private fun HeatmapLegend(
    isDark: Boolean,
) {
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
                    .background(color = heatmapGreenColor(level = level, isDark = isDark), shape = dotShape),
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

private fun heatmapGreenColor(level: Int, isDark: Boolean): Color {
    val clamped = level.coerceIn(0, 4)
    return if (isDark) {
        when (clamped) {
            0 -> Color(0xFF1C2333)
            1 -> Color(0xFF0E4429)
            2 -> Color(0xFF006D32)
            3 -> Color(0xFF26A641)
            else -> Color(0xFF39D353)
        }
    } else {
        when (clamped) {
            0 -> Color(0xFFEBEDF0)
            1 -> Color(0xFF9BE9A8)
            2 -> Color(0xFF40C463)
            3 -> Color(0xFF30A14E)
            else -> Color(0xFF216E39)
        }
    }
}

private fun buildHeatmapTooltipText(cell: HeatmapCell): String {
    val dateLabel = cell.date.trim().ifEmpty { "Selected day" }
    val tokenLabel = formatCompactCount(cell.tokens)
    return "$dateLabel - $tokenLabel tokens (lvl ${cell.clampedLevel}/4)"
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
