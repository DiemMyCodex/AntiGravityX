package dev.antigravityx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal val ID_EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
internal val LABEL_EFFORT_PAREN_REGEX = Regex("\\s*[\\[(]\\s*(low|medium|high|xhigh|ultra|max)\\s*[\\])]\\s*", RegexOption.IGNORE_CASE)
internal val LABEL_EFFORT_DASH_REGEX = Regex("\\s*-\\s*(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
internal val ORCHESTRATOR_VARIANT_PAREN_REGEX = Regex("\\s*\\(([^)]+)\\)\\s*$")
internal val MULTI_SPACE_REGEX = Regex("\\s{2,}")
internal const val ORCHESTRATOR_GROUP_KEY = "__orchestrator__"

@Immutable
internal data class GroupedModel(
    val key: String,
    val baseId: String,
    val title: String,
    val glyphFamily: String,
    val badge: String?,
    val models: List<ModelInfo>,
    val variantByEffort: Map<EffortLevel, ModelInfo>,
    val availableEfforts: List<EffortLevel>,
    val defaultModel: ModelInfo,
    val isOrchestrator: Boolean = false,
)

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
            key.contains("orchestrator") -> {
                drawOrchestratorOrbitalGlyph(
                    ringColor = prism,
                    nodeColor = secondary,
                )
            }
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

private fun DrawScope.drawOrchestratorOrbitalGlyph(
    ringColor: Color,
    nodeColor: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.36f
    val strokePx = (size.minDimension * 0.085f).coerceAtLeast(1.4f)
    drawCircle(
        color = ringColor,
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = strokePx),
    )
    drawCircle(
        color = nodeColor,
        radius = size.minDimension * 0.13f,
        center = Offset(cx, cy - r),
    )
    drawCircle(
        color = ringColor,
        radius = size.minDimension * 0.13f,
        center = Offset(cx, cy + r),
    )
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
