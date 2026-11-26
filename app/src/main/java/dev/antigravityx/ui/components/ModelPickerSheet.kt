package dev.antigravityx.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.collections.immutable.ImmutableList

/**
 * Obsidian-Prism-inspired live model picker bottom sheet.
 * Renders dynamic models fetched from `agy models`, custom geometric family glyphs
 * (0 emoji), semantic status pills, active checkmark, StarryEffortSlider, and View Usage row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    models: ImmutableList<ModelInfo>,
    selectedModelId: String?,
    selectedEffort: EffortLevel,
    onSelectModel: (ModelInfo) -> Unit,
    onEffortChange: (EffortLevel) -> Unit,
    onViewUsage: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val colors = AgxTheme.colors
    val sheetCorner = AgxRadius.sheet.coerceAtLeast(0.dp)
    val sheetShape = remember(sheetCorner) {
        RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = sheetShape,
        containerColor = colors.surfaceGlassElevated,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = AgxSpacing.md, bottom = AgxSpacing.sm)
                    .size(width = 36.dp, height = 4.dp)
                    .background(
                        color = colors.borderHairline,
                        shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
                    ),
            )
        },
    ) {
        ModelPickerSheetContent(
            models = models,
            selectedModelId = selectedModelId,
            selectedEffort = selectedEffort,
            onSelectModel = onSelectModel,
            onEffortChange = onEffortChange,
            onViewUsage = onViewUsage,
            animateSliderOnMount = true,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

@Composable
fun ModelPickerSheetContent(
    models: ImmutableList<ModelInfo>,
    selectedModelId: String?,
    selectedEffort: EffortLevel,
    onSelectModel: (ModelInfo) -> Unit,
    onEffortChange: (EffortLevel) -> Unit,
    onViewUsage: () -> Unit,
    modifier: Modifier = Modifier,
    animateSliderOnMount: Boolean = true,
) {
    val colors = AgxTheme.colors

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.lg)
            .padding(bottom = AgxSpacing.lg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = AgxSpacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Models",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (models.isNotEmpty()) {
                Text(
                    text = "${models.size} live",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }
        }

        if (models.isEmpty()) {
            OpticalSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = AgxSpacing.sm),
                cornerRadius = AgxRadius.md,
                contentPadding = PaddingValues(AgxSpacing.lg),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs)) {
                    Text(
                        text = "No live models loaded",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Connect the local bridge to fetch available models from agy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                items(
                    items = models,
                    key = { it.id },
                ) { model ->
                    val isSelected = model.id == selectedModelId
                    ModelRow(
                        model = model,
                        isSelected = isSelected,
                        onClick = { onSelectModel(model) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(AgxSpacing.md))
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        Spacer(modifier = Modifier.height(AgxSpacing.md))

        StarryEffortSlider(
            effort = selectedEffort,
            onEffortChange = onEffortChange,
            animateOnMount = animateSliderOnMount,
        )

        Spacer(modifier = Modifier.height(AgxSpacing.md))
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        Spacer(modifier = Modifier.height(AgxSpacing.xs))

        ViewUsageRow(onClick = onViewUsage)
    }
}

@Composable
private fun ModelRow(
    model: ModelInfo,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val rowCorner = AgxRadius.md.coerceAtLeast(0.dp)
    val rowShape = remember(rowCorner) { RoundedCornerShape(rowCorner) }
    val backgroundColor = if (isSelected) colors.surfaceHover else Color.Transparent
    val borderColor = if (isSelected) {
        colors.accentPrimary.copy(alpha = if (colors.isDark) 0.55f else 0.35f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                shape = rowShape
                clip = true
            }
            .background(backgroundColor)
            .border(width = 1.dp, color = borderColor, shape = rowShape)
            .clickable(onClick = onClick)
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelFamilyGlyph(
            family = model.family,
            modelId = model.id,
            isSelected = isSelected,
            modifier = Modifier.size(24.dp),
        )

        Spacer(modifier = Modifier.width(AgxSpacing.md))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = model.label.ifBlank { model.id },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (model.family.isNotBlank()) {
                Text(
                    text = model.family,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val badgeText = model.badge?.trim().orEmpty()
        if (badgeText.isNotEmpty()) {
            Spacer(modifier = Modifier.width(AgxSpacing.sm))
            ModelBadgePill(badge = badgeText, colors = colors)
        }

        if (isSelected) {
            Spacer(modifier = Modifier.width(AgxSpacing.sm))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ModelBadgePill(
    badge: String,
    colors: AgxColors,
) {
    val normalized = badge.lowercase()
    val (fill, border, textColor) = when {
        normalized.contains("new") -> Triple(
            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.26f else 0.12f),
            colors.accentPrimary.copy(alpha = 0.45f),
            if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
        )
        normalized.contains("leaving") || normalized.contains("deprecat") -> Triple(
            colors.warningSurface,
            colors.warning.copy(alpha = 0.45f),
            colors.warning,
        )
        normalized.contains("notice") || normalized.contains("preview") || normalized.contains("beta") -> Triple(
            colors.surfaceSubtle,
            colors.accentPrismBlue.copy(alpha = 0.45f),
            if (colors.isDark) colors.accentPrismBlue else colors.textPrimary,
        )
        else -> Triple(
            colors.surfaceSubtle,
            colors.borderHairline,
            colors.textSecondary,
        )
    }

    OpticalPill(
        containerColor = fill,
        borderColor = border,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = badge,
            style = AgxTextStyles.badge,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ViewUsageRow(
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val rowCorner = AgxRadius.md.coerceAtLeast(0.dp)
    val rowShape = remember(rowCorner) { RoundedCornerShape(rowCorner) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                shape = rowShape
                clip = true
            }
            .clickable(onClick = onClick)
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.BarChart,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(AgxSpacing.md))
        Text(
            text = "View Usage",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Pure vector/Canvas geometric model family glyph (zero emoji).
 * Reusable by both ModelPickerSheet and ComposerBar model chips.
 */
@Composable
fun ModelFamilyGlyph(
    family: String,
    modelId: String,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
) {
    val colors = AgxTheme.colors
    val key = remember(family, modelId) {
        "${family.lowercase()} ${modelId.lowercase()}"
    }

    Canvas(modifier = modifier.size(24.dp)) {
        val primary = if (isSelected) colors.accentPrimary else colors.textSecondary
        val prism = colors.accentPrismBlue
        val secondary = colors.accentSecondary

        when {
            key.contains("gemini") || key.contains("google") -> {
                drawPrismStarGlyph(
                    startColor = prism,
                    endColor = secondary,
                )
            }
            key.contains("claude") || key.contains("anthropic") -> {
                drawSunburstGlyph(
                    color = if (isSelected) colors.warning else colors.accentSecondary,
                )
            }
            key.contains("gpt") || key.contains("openai") || key.contains("o1") || key.contains("o3") || key.contains("o4") -> {
                drawHexPrismGlyph(
                    strokeColor = if (isSelected) colors.success else primary,
                    coreColor = prism,
                )
            }
            else -> {
                drawCrystalNodeGlyph(
                    strokeColor = primary,
                    accentColor = secondary,
                )
            }
        }
    }
}

private fun DrawScope.drawPrismStarGlyph(
    startColor: Color,
    endColor: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.44f
    val inner = r * 0.28f

    val path = Path().apply {
        moveTo(cx, cy - r)
        quadraticTo(cx + inner, cy - inner, cx + r, cy)
        quadraticTo(cx + inner, cy + inner, cx, cy + r)
        quadraticTo(cx - inner, cy + inner, cx - r, cy)
        quadraticTo(cx - inner, cy - inner, cx, cy - r)
        close()
    }

    drawPath(
        path = path,
        brush = Brush.linearGradient(
            colors = listOf(startColor, endColor),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
        ),
    )
}

private fun DrawScope.drawSunburstGlyph(color: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val outer = size.minDimension * 0.42f
    val inner = size.minDimension * 0.14f
    val strokePx = (size.minDimension * 0.09f).coerceAtLeast(1.5f)
    val rays = 8

    for (i in 0 until rays) {
        val angle = (i * (2.0 * PI / rays)).toFloat()
        val start = Offset(cx + cos(angle) * inner, cy + sin(angle) * inner)
        val end = Offset(cx + cos(angle) * outer, cy + sin(angle) * outer)
        drawLine(
            color = color,
            start = start,
            end = end,
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
    drawCircle(
        color = color,
        radius = size.minDimension * 0.12f,
        center = Offset(cx, cy),
    )
}

private fun DrawScope.drawHexPrismGlyph(
    strokeColor: Color,
    coreColor: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.40f
    val strokePx = (size.minDimension * 0.085f).coerceAtLeast(1.5f)

    val hex = Path().apply {
        for (i in 0 until 6) {
            val angle = ((i * 60.0 - 30.0) * PI / 180.0).toFloat()
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    drawPath(
        path = hex,
        color = strokeColor,
        style = Stroke(width = strokePx),
    )
    drawCircle(
        color = coreColor,
        radius = size.minDimension * 0.13f,
        center = Offset(cx, cy),
    )
}

private fun DrawScope.drawCrystalNodeGlyph(
    strokeColor: Color,
    accentColor: Color,
) {
    val pad = size.minDimension * 0.16f
    val boxSize = (size.minDimension - pad * 2f).coerceAtLeast(1f)
    val strokePx = (size.minDimension * 0.085f).coerceAtLeast(1.5f)
    val corner = (boxSize * 0.28f).coerceAtLeast(0f)

    drawRoundRect(
        color = strokeColor,
        topLeft = Offset(pad, pad),
        size = Size(boxSize, boxSize),
        cornerRadius = CornerRadius(corner, corner),
        style = Stroke(width = strokePx),
    )
    drawCircle(
        color = accentColor,
        radius = size.minDimension * 0.14f,
        center = Offset(size.width * 0.5f, size.height * 0.5f),
    )
}
