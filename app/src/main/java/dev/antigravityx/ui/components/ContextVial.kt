package dev.antigravityx.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val TWO_PI_F: Float = (PI * 2.0).toFloat()

/**
 * 512K shallow-water liquid context vial for the composer bar.
 *
 * - Draws a glass vial silhouette with smooth fill clamping (0f..1f).
 * - Animates a dual-sine surface wave ONLY when [isActive] is true and
 *   [AgxTheme.reducedMotion] is false. Strictly 0fps when idle (zero choreographer
 *   callbacks or background animation loops while idle).
 * - Enforces a >=48dp touch target and opens a compact optical token-breakdown popover on tap.
 */
@Composable
fun ContextVial(
    usage: ContextUsage,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var showPopover by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = rememberPressScaleState(
        pressed = isPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.94f,
    )

    val targetFill = usage.fillFraction.coerceIn(0f, 1f)
    val animatedFillState = animateFloatAsState(
        targetValue = targetFill,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "agx_context_vial_fill",
    )

    val shouldAnimateWave = isActive && !reducedMotion && targetFill > 0.005f
    val wavePhaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shouldAnimateWave) {
        if (!shouldAnimateWave) {
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSeconds = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    wavePhaseState.floatValue = (wavePhaseState.floatValue + dtSeconds * 3.6f) % TWO_PI_F
                }
                lastNanos = frameNanos
            }
        }
    }

    val (liquidTopColor, liquidBottomColor) = when {
        targetFill >= 0.90f -> colors.warning to colors.error
        targetFill >= 0.70f -> colors.accentSecondary to colors.warning
        else -> colors.accentPrismBlue to colors.accentPrimary
    }

    val vialClipPath = remember { Path() }
    val backWavePath = remember { Path() }
    val frontWavePath = remember { Path() }

    val accessibilityLabel = remember(usage.percent, usage.usedTokens, usage.maxTokens) {
        "Context usage ${usage.percent} percent, ${formatCompactTokens(usage.usedTokens)} of ${formatCompactTokens(usage.maxTokens)} tokens"
    }

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = AgxSpacing.minTapTarget,
                minHeight = AgxSpacing.minTapTarget,
            )
            .semantics { contentDescription = accessibilityLabel }
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showPopover = !showPopover
                    onClick?.invoke()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Canvas(
                modifier = Modifier.size(width = 24.dp, height = 30.dp),
            ) {
                val strokeWidth = 1.5.dp.toPx()
                val neckWidth = size.width * 0.48f
                val neckHeight = size.height * 0.14f
                val neckLeft = (size.width - neckWidth) * 0.5f

                val bodyTop = neckHeight + strokeWidth * 0.5f
                val bodyLeft = strokeWidth
                val bodyRight = size.width - strokeWidth
                val bodyBottom = size.height - strokeWidth
                val bodyWidth = (bodyRight - bodyLeft).coerceAtLeast(1f)
                val bodyHeight = (bodyBottom - bodyTop).coerceAtLeast(1f)
                val cornerPx = 7.dp.coerceAtLeast(0.dp).toPx().coerceAtMost(bodyWidth * 0.5f)

                val bodyRect = Rect(bodyLeft, bodyTop, bodyRight, bodyBottom)
                vialClipPath.reset()
                vialClipPath.addRoundRect(
                    RoundRect(
                        rect = bodyRect,
                        topLeft = CornerRadius(cornerPx * 0.55f, cornerPx * 0.55f),
                        topRight = CornerRadius(cornerPx * 0.55f, cornerPx * 0.55f),
                        bottomLeft = CornerRadius(cornerPx, cornerPx),
                        bottomRight = CornerRadius(cornerPx, cornerPx),
                    ),
                )

                // Subtle glass interior tint
                drawPath(
                    path = vialClipPath,
                    color = colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.85f),
                )

                val fill = animatedFillState.value.coerceIn(0f, 1f)
                val phase = wavePhaseState.floatValue
                if (fill > 0.002f) {
                    val liquidSurfaceY = bodyBottom - bodyHeight * fill
                    val activeAmp = if (shouldAnimateWave) {
                        (bodyHeight * 0.065f).coerceIn(1.2f, 3.2f)
                    } else {
                        0f
                    }
                    val steps = 14

                    clipPath(vialClipPath) {
                        // Back secondary meniscus wave for shallow-water depth
                        if (activeAmp > 0f) {
                            backWavePath.reset()
                            backWavePath.moveTo(bodyLeft, bodyBottom)
                            for (i in 0..steps) {
                                val t = i.toFloat() / steps
                                val x = bodyLeft + t * bodyWidth
                                val waveY = liquidSurfaceY - 1.dp.toPx() +
                                    sin(t * TWO_PI_F * 1.15f + phase * 0.75f + 1.4f) * (activeAmp * 0.75f)
                                backWavePath.lineTo(x, waveY)
                            }
                            backWavePath.lineTo(bodyRight, bodyBottom)
                            backWavePath.close()
                            drawPath(
                                path = backWavePath,
                                color = liquidTopColor.copy(alpha = 0.36f),
                            )
                        }

                        // Primary liquid volume with dual-sine wave surface
                        frontWavePath.reset()
                        frontWavePath.moveTo(bodyLeft, bodyBottom)
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps
                            val x = bodyLeft + t * bodyWidth
                            val dy = if (activeAmp > 0f) {
                                sin(t * TWO_PI_F * 1.35f + phase) * activeAmp +
                                    sin(t * TWO_PI_F * 2.2f - phase * 1.35f) * (activeAmp * 0.35f)
                            } else {
                                0f
                            }
                            frontWavePath.lineTo(x, liquidSurfaceY + dy)
                        }
                        frontWavePath.lineTo(bodyRight, bodyBottom)
                        frontWavePath.close()

                        drawPath(
                            path = frontWavePath,
                            brush = Brush.verticalGradient(
                                colors = listOf(liquidTopColor, liquidBottomColor),
                                startY = liquidSurfaceY.coerceAtLeast(bodyTop),
                                endY = bodyBottom,
                            ),
                        )

                        // Calm meniscus highlight line
                        drawLine(
                            color = colors.prismRimStart.copy(alpha = if (colors.isDark) 0.45f else 0.75f),
                            start = Offset(bodyLeft + 1.5f, liquidSurfaceY),
                            end = Offset(bodyRight - 1.5f, liquidSurfaceY),
                            strokeWidth = 1.dp.toPx(),
                        )

                        // Micro-bubbles visible only during active streaming/thinking
                        if (shouldAnimateWave && fill > 0.18f) {
                            val liquidHeight = (bodyBottom - liquidSurfaceY).coerceAtLeast(2f)
                            val b1Progress = (phase / TWO_PI_F) % 1f
                            val b2Progress = ((phase / TWO_PI_F) + 0.52f) % 1f
                            val b1Y = bodyBottom - liquidHeight * (0.15f + 0.75f * b1Progress)
                            val b2Y = bodyBottom - liquidHeight * (0.12f + 0.72f * b2Progress)
                            drawCircle(
                                color = Color.White.copy(alpha = 0.55f * (1f - b1Progress)),
                                radius = 1.25.dp.toPx(),
                                center = Offset(bodyLeft + bodyWidth * 0.34f, b1Y),
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.45f * (1f - b2Progress)),
                                radius = 0.95.dp.toPx(),
                                center = Offset(bodyLeft + bodyWidth * 0.68f, b2Y),
                            )
                        }
                    }
                }

                // Graduation ticks on right inner wall (25%, 50%, 75%)
                val tickColor = colors.borderHairline.copy(alpha = 0.85f)
                for (level in 1..3) {
                    val tickY = bodyBottom - bodyHeight * (level * 0.25f)
                    val tickLen = if (level == 2) 4.dp.toPx() else 2.5.dp.toPx()
                    drawLine(
                        color = tickColor,
                        start = Offset(bodyRight - tickLen - 1.dp.toPx(), tickY),
                        end = Offset(bodyRight - 1.dp.toPx(), tickY),
                        strokeWidth = 0.9.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }

                // Specular glass highlight on left inner edge
                drawLine(
                    color = colors.prismRimStart.copy(alpha = if (colors.isDark) 0.28f else 0.78f),
                    start = Offset(bodyLeft + 3.dp.toPx(), bodyTop + 3.dp.toPx()),
                    end = Offset(bodyLeft + 3.dp.toPx(), bodyBottom - 5.dp.toPx()),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )

                // Vial neck collar & outer rim
                drawRoundRect(
                    color = colors.borderHairline,
                    topLeft = Offset(neckLeft, strokeWidth * 0.5f),
                    size = Size(neckWidth, neckHeight),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = Stroke(width = strokeWidth),
                )
                drawPath(
                    path = vialClipPath,
                    color = colors.borderHairline,
                    style = Stroke(width = strokeWidth),
                )
            }

            Spacer(modifier = Modifier.height(1.dp))

            Text(
                text = "${usage.percent}%",
                style = AgxTextStyles.badge,
                color = if (targetFill >= 0.90f) colors.error else colors.textSecondary,
                maxLines = 1,
            )
        }

        if (showPopover) {
            val yOffsetPx = with(density) { (-56).dp.roundToPx() }
            Popup(
                alignment = Alignment.BottomCenter,
                offset = IntOffset(0, yOffsetPx),
                onDismissRequest = { showPopover = false },
                properties = PopupProperties(focusable = true),
            ) {
                ContextUsagePopoverCard(
                    usage = usage,
                    fillColor = liquidBottomColor,
                )
            }
        }
    }
}

@Composable
private fun ContextUsagePopoverCard(
    usage: ContextUsage,
    fillColor: Color,
) {
    val colors = AgxTheme.colors
    val progressRadius = AgxRadius.pill.coerceAtLeast(0.dp)

    OpticalSurface(
        modifier = Modifier
            .padding(horizontal = AgxSpacing.sm)
            .widthIn(min = 212.dp, max = 264.dp),
        cornerRadius = AgxRadius.md,
        elevated = true,
        contentPadding = PaddingValues(AgxSpacing.md),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Context Window",
                    style = AgxTextStyles.badge,
                    color = colors.textSecondary,
                )
                Text(
                    text = "${usage.percent}%",
                    style = AgxTextStyles.badge,
                    color = colors.textPrimary,
                )
            }

            // Fill bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(progressRadius))
                    .background(colors.surfaceSubtle),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = usage.fillFraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(progressRadius))
                        .background(fillColor),
                )
            }

            Text(
                text = "${formatCompactTokens(usage.usedTokens)} / ${formatCompactTokens(usage.maxTokens)} tokens",
                style = AgxTextStyles.codeInline,
                color = colors.textMuted,
            )

            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs)) {
                TokenBreakdownRow(
                    label = "Input",
                    value = formatCompactTokens(usage.inputTokens),
                    dotColor = colors.accentPrismBlue,
                )
                TokenBreakdownRow(
                    label = "Cache Read",
                    value = formatCompactTokens(usage.cacheReadTokens),
                    dotColor = colors.success,
                )
                TokenBreakdownRow(
                    label = "Output",
                    value = formatCompactTokens(usage.outputTokens),
                    dotColor = colors.accentPrimary,
                )
            }
        }
    }
}

@Composable
private fun TokenBreakdownRow(
    label: String,
    value: String,
    dotColor: Color,
) {
    val colors = AgxTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = AgxTextStyles.badge,
                color = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.width(AgxSpacing.sm))
        Text(
            text = value,
            style = AgxTextStyles.codeInline,
            color = colors.textPrimary,
        )
    }
}

/**
 * Formats raw token counts into compact human-readable strings (e.g., 512K, 1.4M).
 */
fun formatCompactTokens(tokens: Long): String {
    val safe = tokens.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000L -> {
            val scaled = (safe / 100_000.0).roundToInt() / 10.0
            if (scaled % 1.0 == 0.0) "${scaled.toInt()}M" else "${scaled}M"
        }
        safe >= 10_000L -> "${(safe / 1_000.0).roundToInt()}K"
        safe >= 1_000L -> {
            val scaled = (safe / 100.0).roundToInt() / 10.0
            if (scaled % 1.0 == 0.0) "${scaled.toInt()}K" else "${scaled}K"
        }
        else -> safe.toString()
    }
}
