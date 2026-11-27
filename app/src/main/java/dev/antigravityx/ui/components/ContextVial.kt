package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import java.time.Instant
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.isActive

private const val TWO_PI_F: Float = (PI * 2.0).toFloat()

private enum class QuotaGroupFilter(val label: String) {
    GEMINI("Gemini"),
    CLAUDE_GPT("Claude / GPT"),
    ALL("All"),
}

/**
 * 512K shallow-water liquid context vial for the composer bar.
 *
 * - Supports both the classic mini glass vial silhouette and [compactInline] ring/pill mode.
 * - Animates a dual-sine surface wave and rising micro-bubbles ONLY when [isActive] is true,
 *   [AgxTheme.reducedMotion] is false, and Solid Vial mode is off (strictly 0fps when idle).
 * - Enforces a >=44dp touch target and opens an optical 2-column Context Window + live Quota
 *   popover on tap.
 */
@Composable
fun ContextVial(
    usage: ContextUsage,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onQuickCompact: (() -> Unit)? = null,
    modelLabel: String = "",
    tps: Float? = null,
    ttftSeconds: Float? = null,
    activeSubagents: Int = 0,
    compactInline: Boolean = false,
    quotaBuckets: ImmutableList<QuotaBucket> = persistentListOf(),
    isQuotaLoading: Boolean = false,
    onRefreshQuota: (() -> Unit)? = null,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var showPopover by remember { mutableStateOf(false) }
    var isSolidVial by remember { mutableStateOf(false) }
    val popoverTransitionState = remember { MutableTransitionState(false) }

    LaunchedEffect(showPopover) {
        popoverTransitionState.targetState = showPopover
    }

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

    val shouldAnimateWave = isActive && !reducedMotion && !isSolidVial && targetFill > 0.005f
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

    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    val triggerBgColor by animateColorAsState(
        targetValue = when {
            showPopover -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.22f else 0.12f)
            else -> colors.surfaceSubtle
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_context_trigger_bg",
    )
    val triggerBorderColor by animateColorAsState(
        targetValue = when {
            showPopover -> colors.accentPrimary.copy(alpha = 0.55f)
            targetFill >= 0.90f -> colors.error.copy(alpha = 0.55f)
            else -> colors.borderHairline
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_context_trigger_border",
    )

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = if (compactInline) 40.dp else AgxSpacing.minTapTarget,
                minHeight = if (compactInline) 44.dp else AgxSpacing.minTapTarget,
            )
            .semantics { contentDescription = accessibilityLabel }
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .clip(if (compactInline) pillShape else RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)))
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
        if (compactInline) {
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(pillShape)
                    .background(triggerBgColor)
                    .border(width = 1.dp, color = triggerBorderColor, shape = pillShape)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Canvas(modifier = Modifier.size(13.dp)) {
                    val strokePx = 2.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f)
                    val arcSize = Size(diameter, diameter)

                    drawArc(
                        color = colors.borderHairline,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    val sweep = (animatedFillState.value.coerceIn(0f, 1f) * 360f).coerceAtLeast(
                        if (usage.usedTokens > 0L) 12f else 0f,
                    )
                    if (sweep > 0f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(liquidTopColor, liquidBottomColor, liquidTopColor),
                            ),
                            startAngle = -90f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
                Text(
                    text = "${usage.percent}%",
                    style = AgxTextStyles.badge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (targetFill >= 0.90f) colors.error else colors.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                LiquidGlassVialCanvas(
                    fillFraction = animatedFillState.value,
                    phase = wavePhaseState.floatValue,
                    animateWave = shouldAnimateWave,
                    isSolidVial = isSolidVial,
                    liquidTopColor = liquidTopColor,
                    liquidBottomColor = liquidBottomColor,
                    vialClipPath = vialClipPath,
                    backWavePath = backWavePath,
                    frontWavePath = frontWavePath,
                    modifier = Modifier.size(width = 24.dp, height = 30.dp),
                )

                Spacer(modifier = Modifier.height(1.dp))

                Text(
                    text = "${usage.percent}%",
                    style = AgxTextStyles.badge,
                    color = if (targetFill >= 0.90f) colors.error else colors.textSecondary,
                    maxLines = 1,
                )
            }
        }

        if (popoverTransitionState.currentState || popoverTransitionState.targetState) {
            val yOffsetPx = with(density) { (-52).dp.roundToPx() }
            val enterSpec = remember(reducedMotion) {
                if (reducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = tween(durationMillis = 200)) +
                        scaleIn(
                            animationSpec = AgxMotion.ondaSpring(),
                            initialScale = 0.84f,
                            transformOrigin = TransformOrigin(0.75f, 1f),
                        ) +
                        slideInVertically(
                            animationSpec = AgxMotion.ondaSpring(),
                            initialOffsetY = { it / 3 },
                        )
                }
            }
            val exitSpec = remember(reducedMotion) {
                if (reducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)) +
                        scaleOut(
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                            targetScale = 0.82f,
                            transformOrigin = TransformOrigin(0.75f, 1f),
                        ) +
                        slideOutVertically(
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                            targetOffsetY = { it / 2 },
                        )
                }
            }

            Popup(
                alignment = Alignment.BottomCenter,
                offset = IntOffset(0, yOffsetPx),
                onDismissRequest = { showPopover = false },
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = popoverTransitionState,
                    enter = enterSpec,
                    exit = exitSpec,
                ) {
                    ContextUsagePopoverCard(
                        usage = usage,
                        animatedFill = animatedFillState.value,
                        wavePhase = wavePhaseState.floatValue,
                        animateWave = shouldAnimateWave,
                        isSolidVial = isSolidVial,
                        onToggleSolidVial = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isSolidVial = !isSolidVial
                        },
                        onQuickCompact = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showPopover = false
                            onQuickCompact?.invoke()
                        },
                        liquidTopColor = liquidTopColor,
                        liquidBottomColor = liquidBottomColor,
                        modelLabel = modelLabel,
                        tps = tps,
                        ttftSeconds = ttftSeconds,
                        activeSubagents = activeSubagents,
                        quotaBuckets = quotaBuckets,
                        isQuotaLoading = isQuotaLoading,
                        onRefreshQuota = onRefreshQuota,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassVialCanvas(
    fillFraction: Float,
    phase: Float,
    animateWave: Boolean,
    isSolidVial: Boolean,
    liquidTopColor: Color,
    liquidBottomColor: Color,
    vialClipPath: Path,
    backWavePath: Path,
    frontWavePath: Path,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors

    Canvas(modifier = modifier) {
        val strokeWidth = 1.5.dp.toPx()
        val neckWidth = size.width * 0.48f
        val neckHeight = size.height * 0.12f
        val neckLeft = (size.width - neckWidth) * 0.5f

        val bodyTop = neckHeight + strokeWidth * 0.5f
        val bodyLeft = strokeWidth
        val bodyRight = size.width - strokeWidth
        val bodyBottom = size.height - strokeWidth
        val bodyWidth = (bodyRight - bodyLeft).coerceAtLeast(1f)
        val bodyHeight = (bodyBottom - bodyTop).coerceAtLeast(1f)
        val cornerPx = (bodyWidth * 0.44f).coerceAtLeast(4.dp.toPx())

        val bodyRect = Rect(bodyLeft, bodyTop, bodyRight, bodyBottom)
        vialClipPath.reset()
        vialClipPath.addRoundRect(
            RoundRect(
                rect = bodyRect,
                topLeft = CornerRadius(cornerPx * 0.65f, cornerPx * 0.65f),
                topRight = CornerRadius(cornerPx * 0.65f, cornerPx * 0.65f),
                bottomLeft = CornerRadius(cornerPx, cornerPx),
                bottomRight = CornerRadius(cornerPx, cornerPx),
            ),
        )

        drawPath(
            path = vialClipPath,
            brush = Brush.horizontalGradient(
                colors = listOf(
                    colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.85f else 0.95f),
                    colors.surfaceHover.copy(alpha = if (colors.isDark) 0.55f else 0.72f),
                    colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.82f else 0.90f),
                ),
            ),
        )

        val fill = fillFraction.coerceIn(0f, 1f)
        if (fill > 0.002f) {
            val liquidSurfaceY = bodyBottom - bodyHeight * fill
            val activeAmp = if (animateWave && !isSolidVial) {
                (bodyHeight * 0.035f).coerceIn(1.2f, 3.4f)
            } else {
                0f
            }
            val steps = 16

            clipPath(vialClipPath) {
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

                // 3D depth shading along liquid edges
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.Transparent,
                            Color.Black.copy(alpha = if (colors.isDark) 0.24f else 0.12f),
                        ),
                        startX = bodyLeft,
                        endX = bodyRight,
                    ),
                    topLeft = Offset(bodyLeft, liquidSurfaceY.coerceAtLeast(bodyTop)),
                    size = Size(bodyWidth, (bodyBottom - liquidSurfaceY).coerceAtLeast(0f)),
                )

                // Meniscus highlight rim
                drawLine(
                    color = colors.prismRimStart.copy(alpha = if (colors.isDark) 0.50f else 0.80f),
                    start = Offset(bodyLeft + 1.5f, liquidSurfaceY),
                    end = Offset(bodyRight - 1.5f, liquidSurfaceY),
                    strokeWidth = 1.1.dp.toPx(),
                )

                // Micro-bubbles strictly when streaming/thinking & not Solid Vial
                if (animateWave && !isSolidVial && fill > 0.15f) {
                    val liquidHeight = (bodyBottom - liquidSurfaceY).coerceAtLeast(2f)
                    val b1Progress = (phase / TWO_PI_F) % 1f
                    val b2Progress = ((phase / TWO_PI_F) + 0.37f) % 1f
                    val b3Progress = ((phase / TWO_PI_F) + 0.68f) % 1f
                    drawCircle(
                        color = Color.White.copy(alpha = 0.55f * (1f - b1Progress)),
                        radius = 1.4.dp.toPx(),
                        center = Offset(bodyLeft + bodyWidth * 0.32f, bodyBottom - liquidHeight * (0.12f + 0.78f * b1Progress)),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.42f * (1f - b2Progress)),
                        radius = 1.0.dp.toPx(),
                        center = Offset(bodyLeft + bodyWidth * 0.65f, bodyBottom - liquidHeight * (0.10f + 0.74f * b2Progress)),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.36f * (1f - b3Progress)),
                        radius = 0.85.dp.toPx(),
                        center = Offset(bodyLeft + bodyWidth * 0.48f, bodyBottom - liquidHeight * (0.08f + 0.70f * b3Progress)),
                    )
                }
            }
        }

        // Graduation ticks on right inner wall (25%, 50%, 75%)
        val tickColor = colors.borderHairline.copy(alpha = 0.88f)
        for (level in 1..3) {
            val tickY = bodyBottom - bodyHeight * (level * 0.25f)
            val tickLen = if (level == 2) 4.5.dp.toPx() else 3.dp.toPx()
            drawLine(
                color = tickColor,
                start = Offset(bodyRight - tickLen - 1.dp.toPx(), tickY),
                end = Offset(bodyRight - 1.dp.toPx(), tickY),
                strokeWidth = 0.9.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        // Specular 3D glass highlight on left edge
        drawLine(
            color = colors.prismRimStart.copy(alpha = if (colors.isDark) 0.30f else 0.82f),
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
}

@Composable
fun ContextUsagePopoverCard(
    usage: ContextUsage,
    animatedFill: Float = usage.fillFraction.coerceIn(0f, 1f),
    wavePhase: Float = 0f,
    animateWave: Boolean = false,
    isSolidVial: Boolean = false,
    onToggleSolidVial: () -> Unit = {},
    onQuickCompact: () -> Unit = {},
    liquidTopColor: Color = AgxTheme.colors.accentPrismBlue,
    liquidBottomColor: Color = AgxTheme.colors.accentPrimary,
    modelLabel: String = "",
    tps: Float? = null,
    ttftSeconds: Float? = null,
    activeSubagents: Int = 0,
    quotaBuckets: ImmutableList<QuotaBucket> = persistentListOf(),
    isQuotaLoading: Boolean = false,
    onRefreshQuota: (() -> Unit)? = null,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptics = LocalHapticFeedback.current
    val vialClipPath = remember { Path() }
    val backWavePath = remember { Path() }
    val frontWavePath = remember { Path() }
    var selectedQuotaGroup by remember { mutableStateOf(QuotaGroupFilter.GEMINI) }

    val safeMax = usage.maxTokens.coerceAtLeast(1L)
    val used = usage.usedTokens.coerceAtLeast(0L)
    val remainingPercent = (100 - usage.percent).coerceIn(0, 100)

    val inputFracTarget = (usage.inputTokens.toFloat() / safeMax.toFloat()).coerceIn(0f, 1f)
    val cacheFracTarget = (usage.cacheReadTokens.toFloat() / safeMax.toFloat()).coerceIn(
        0f,
        (1f - inputFracTarget).coerceAtLeast(0f),
    )
    val outputFracTarget = (usage.outputTokens.toFloat() / safeMax.toFloat()).coerceIn(
        0f,
        (1f - inputFracTarget - cacheFracTarget).coerceAtLeast(0f),
    )

    val animInputFrac by animateFloatAsState(
        targetValue = inputFracTarget,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "agx_ctx_input_frac",
    )
    val animCacheFrac by animateFloatAsState(
        targetValue = cacheFracTarget,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "agx_ctx_cache_frac",
    )
    val animOutputFrac by animateFloatAsState(
        targetValue = outputFracTarget,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "agx_ctx_output_frac",
    )

    val tick384 = remember(safeMax) { formatTickLabel((safeMax * 0.75).roundToInt().toLong()) }
    val tick256 = remember(safeMax) { formatTickLabel((safeMax * 0.50).roundToInt().toLong()) }
    val tick128 = remember(safeMax) { formatTickLabel((safeMax * 0.25).roundToInt().toLong()) }

    val cacheDenominator = (usage.inputTokens + usage.cacheReadTokens).coerceAtLeast(0L)
    val cacheHitText = if (cacheDenominator > 0L) {
        val hitPct = ((usage.cacheReadTokens.toFloat() / cacheDenominator.toFloat()) * 100f)
            .coerceIn(0f, 100f)
        "${(hitPct * 10f).roundToInt() / 10f}%"
    } else {
        formatCompactTokens(usage.cacheReadTokens)
    }

    val ttftDisplay = if (ttftSeconds != null && ttftSeconds > 0f) {
        val rounded = (ttftSeconds * 100f).roundToInt() / 100f
        "${rounded}s"
    } else {
        "--"
    }
    val tpsDisplay = if (tps != null && tps > 0f) {
        val rounded = (tps * 10f).roundToInt() / 10f
        "$rounded tok/s"
    } else {
        "-- tok/s"
    }

    OpticalSurface(
        modifier = Modifier
            .padding(horizontal = AgxSpacing.sm)
            .widthIn(min = 296.dp, max = 352.dp),
        cornerRadius = AgxRadius.lg,
        blurRadius = 24.dp,
        elevated = true,
        frostedBackdrop = true,
        contentPadding = PaddingValues(AgxSpacing.md),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            // Left column: 3D liquid glass vial tube with scale ticks, CTX header, tok/s footer
            Column(
                modifier = Modifier
                    .width(92.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)))
                    .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.65f else 0.80f))
                    .border(
                        width = 1.dp,
                        color = colors.borderSubtle,
                        shape = RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)),
                    )
                    .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "CTX",
                        style = AgxTextStyles.badge,
                        color = colors.textMuted,
                    )
                    Text(
                        text = "${usage.percent}%",
                        style = AgxTextStyles.badge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (usage.percent >= 90) colors.error else colors.textPrimary,
                    )
                }

                Spacer(modifier = Modifier.height(AgxSpacing.xs))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LiquidGlassVialCanvas(
                        fillFraction = animatedFill,
                        phase = wavePhase,
                        animateWave = animateWave,
                        isSolidVial = isSolidVial,
                        liquidTopColor = liquidTopColor,
                        liquidBottomColor = liquidBottomColor,
                        vialClipPath = vialClipPath,
                        backWavePath = backWavePath,
                        frontWavePath = frontWavePath,
                        modifier = Modifier.size(width = 36.dp, height = 112.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Column(
                        modifier = Modifier.height(98.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "-$tick384",
                            style = AgxTextStyles.codeInline.copy(fontSize = 9.sp, lineHeight = 11.sp),
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                        Text(
                            text = "-$tick256",
                            style = AgxTextStyles.codeInline.copy(fontSize = 9.sp, lineHeight = 11.sp),
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                        Text(
                            text = "-$tick128",
                            style = AgxTextStyles.codeInline.copy(fontSize = 9.sp, lineHeight = 11.sp),
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(AgxSpacing.xs))

                Text(
                    text = tpsDisplay,
                    style = AgxTextStyles.codeInline.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Right column: Context Window controls, bar, telemetry, model, cache/subagents, live Quota
            Column(
                modifier = Modifier
                    .weight(1f)
                    .animateContentSize(
                        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
                    ),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Text(
                    text = "Context Window",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PopoverActionPill(
                        label = "/compact",
                        isActive = false,
                        accentTint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                        onClick = onQuickCompact,
                    )
                    PopoverActionPill(
                        label = "Solid Vial",
                        isActive = isSolidVial,
                        accentTint = colors.accentPrismBlue,
                        showStatusDot = true,
                        onClick = onToggleSolidVial,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${usage.percent}% used | ${remainingPercent}% left",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = "${formatCompactTokens(used)} / ${formatCompactTokens(safeMax)} tok",
                        style = AgxTextStyles.codeInline.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                }

                // Multi-segment colored usage bar (Input / Cache Read / Output)
                val barRadius = AgxRadius.pill.coerceAtLeast(0.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(barRadius))
                        .background(colors.surfaceSubtle),
                ) {
                    if (animInputFrac > 0.002f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animInputFrac)
                                .fillMaxHeight()
                                .background(colors.accentPrismBlue),
                        )
                    }
                    if (animCacheFrac > 0.002f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(
                                    (animCacheFrac / (1f - animInputFrac).coerceAtLeast(0.01f))
                                        .coerceIn(0f, 1f),
                                )
                                .fillMaxHeight()
                                .background(colors.success),
                        )
                    }
                    if (animOutputFrac > 0.002f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(
                                    (animOutputFrac / (1f - animInputFrac - animCacheFrac).coerceAtLeast(0.01f))
                                        .coerceIn(0f, 1f),
                                )
                                .fillMaxHeight()
                                .background(colors.accentPrimary),
                        )
                    }
                }

                // TTFT + TPS telemetry row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "TTFT $ttftDisplay | TPS ${if (tps != null && tps > 0f) "${(tps * 10f).roundToInt() / 10f}" else "--"}",
                        style = AgxTextStyles.codeInline.copy(fontSize = 10.sp, lineHeight = 13.sp),
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${formatTickLabel(used)} / ${formatTickLabel(safeMax)}",
                        style = AgxTextStyles.codeInline.copy(fontSize = 10.sp, lineHeight = 13.sp),
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }

                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

                // Current model row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Current model",
                        style = AgxTextStyles.badge,
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = modelLabel.ifBlank { "--" },
                        style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Compact Cache / Active Subagents telemetry row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TelemetryMiniBadge(
                        label = "Cache",
                        value = cacheHitText,
                        dotColor = colors.success,
                    )
                    TelemetryMiniBadge(
                        label = "Subagents",
                        value = activeSubagents.coerceAtLeast(0).toString(),
                        dotColor = colors.accentPrimary,
                    )
                }

                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

                // Live Quota Limits section (5h & Weekly windows from agy -p "/usage")
                QuotaSection(
                    quotaBuckets = quotaBuckets,
                    selectedGroup = selectedQuotaGroup,
                    onSelectGroup = { group ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedQuotaGroup = group
                    },
                    isQuotaLoading = isQuotaLoading,
                    onRefreshQuota = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRefreshQuota?.invoke()
                    },
                )
            }
        }
    }
}

@Composable
private fun QuotaSection(
    quotaBuckets: ImmutableList<QuotaBucket>,
    selectedGroup: QuotaGroupFilter,
    onSelectGroup: (QuotaGroupFilter) -> Unit,
    isQuotaLoading: Boolean,
    onRefreshQuota: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion

    val filteredBuckets = remember(quotaBuckets, selectedGroup) {
        when (selectedGroup) {
            QuotaGroupFilter.GEMINI -> quotaBuckets.filter {
                it.group.contains("gemini", ignoreCase = true)
            }
            QuotaGroupFilter.CLAUDE_GPT -> quotaBuckets.filter {
                it.group.contains("claude", ignoreCase = true) ||
                    it.group.contains("gpt", ignoreCase = true)
            }
            QuotaGroupFilter.ALL -> quotaBuckets
        }
    }

    val minRemaining = remember(filteredBuckets) {
        filteredBuckets.minOfOrNull { it.remainingPercent }
    }
    val (statusLabel, statusColor, statusBg) = when {
        minRemaining == null -> Triple(
            if (isQuotaLoading) "Syncing" else "Idle",
            colors.textMuted,
            colors.surfaceSubtle,
        )
        minRemaining >= 50 -> Triple(
            "Healthy",
            colors.success,
            colors.successSurface,
        )
        minRemaining >= 15 -> Triple(
            "Low",
            colors.warning,
            colors.warningSurface,
        )
        else -> Triple(
            "Depleted",
            colors.error,
            colors.errorSurface,
        )
    }

    val refreshSpin = if (isQuotaLoading && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "agx_quota_refresh_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "agx_quota_refresh_angle",
        )
        angle
    } else {
        0f
    }

    val refreshInteraction = remember { MutableInteractionSource() }
    val refreshPressed by refreshInteraction.collectIsPressedAsState()
    val refreshScale = rememberPressScaleState(
        pressed = refreshPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.88f,
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = selectedGroup.label,
                    style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)))
                        .background(statusBg)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = AgxTextStyles.badge.copy(fontSize = 9.5.sp),
                        color = statusColor,
                        maxLines = 1,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 28.dp, minHeight = 28.dp)
                    .graphicsLayer {
                        scaleX = refreshScale.value
                        scaleY = refreshScale.value
                    }
                    .clip(CircleShape)
                    .background(colors.surfaceSubtle)
                    .border(width = 1.dp, color = colors.borderSubtle, shape = CircleShape)
                    .clickable(
                        interactionSource = refreshInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onRefreshQuota,
                    )
                    .semantics { contentDescription = "Refresh model quota" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = if (isQuotaLoading) colors.accentPrismBlue else colors.textSecondary,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            rotationZ = refreshSpin
                        },
                )
            }
        }

        // Group switcher pills (Gemini | Claude / GPT | All)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)))
                .background(colors.surfaceSubtle)
                .border(
                    width = 1.dp,
                    color = colors.borderSubtle,
                    shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
                )
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            QuotaGroupFilter.entries.forEach { group ->
                val isSelected = group == selectedGroup
                val chipInteraction = remember { MutableInteractionSource() }
                val chipPressed by chipInteraction.collectIsPressedAsState()
                val chipScale = rememberPressScaleState(
                    pressed = chipPressed,
                    reducedMotion = reducedMotion,
                    pressedScale = 0.94f,
                )
                val chipBg by animateColorAsState(
                    targetValue = if (isSelected) {
                        colors.surfaceGlassElevated
                    } else {
                        Color.Transparent
                    },
                    animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
                    label = "agx_quota_group_bg",
                )
                val chipTextColor by animateColorAsState(
                    targetValue = if (isSelected) colors.textPrimary else colors.textMuted,
                    animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
                    label = "agx_quota_group_text",
                )
                val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            scaleX = chipScale.value
                            scaleY = chipScale.value
                        }
                        .clip(pillShape)
                        .background(chipBg)
                        .clickable(
                            interactionSource = chipInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = { onSelectGroup(group) },
                        )
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = group.label,
                        style = AgxTextStyles.badge.copy(
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = chipTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        AnimatedContent(
            targetState = selectedGroup to filteredBuckets,
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (fadeIn(animationSpec = AgxMotion.snappySpring()) +
                        slideInVertically(
                            animationSpec = AgxMotion.snappySpring(),
                            initialOffsetY = { it / 6 },
                        )) togetherWith (fadeOut(animationSpec = AgxMotion.snappySpring()) +
                        slideOutVertically(
                            animationSpec = AgxMotion.snappySpring(),
                            targetOffsetY = { -it / 6 },
                        ))
                }
            },
            label = "agx_quota_group_content",
        ) { (group, buckets) ->
            if (buckets.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)))
                        .background(colors.surfaceSubtle.copy(alpha = 0.7f))
                        .clickable(
                            role = Role.Button,
                            onClick = onRefreshQuota,
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = if (isQuotaLoading) {
                            "Loading live agy quota..."
                        } else {
                            "Tap refresh to load live agy quota"
                        },
                        style = AgxTextStyles.badge,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    buckets.forEach { bucket ->
                        QuotaBucketRow(
                            bucket = bucket,
                            showGroupPrefix = group == QuotaGroupFilter.ALL,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaBucketRow(
    bucket: QuotaBucket,
    showGroupPrefix: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val clampedPct = bucket.remainingPercent.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedPct / 100f,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "agx_quota_bar_progress",
    )

    val barColor = when {
        clampedPct >= 50 -> colors.accentPrismBlue
        clampedPct >= 15 -> colors.warning
        else -> colors.error
    }
    val baseWindowTitle = when {
        bucket.windowKey.equals("5h", ignoreCase = true) ||
            bucket.windowLabel.contains("five hour", ignoreCase = true) -> "5h window"
        bucket.windowKey.equals("weekly", ignoreCase = true) ||
            bucket.windowLabel.contains("weekly", ignoreCase = true) -> "Weekly"
        else -> bucket.windowLabel
    }
    val title = if (showGroupPrefix) {
        val shortGroup = when {
            bucket.group.contains("gemini", ignoreCase = true) -> "Gemini"
            bucket.group.contains("claude", ignoreCase = true) -> "Claude/GPT"
            else -> bucket.group
        }
        "$shortGroup $baseWindowTitle"
    } else {
        baseWindowTitle
    }
    val countdown = remember(bucket.resetAt, clampedPct) {
        formatResetCountdown(bucket.resetAt, clampedPct)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "$clampedPct% | $countdown",
                style = AgxTextStyles.codeInline.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.textPrimary,
                maxLines = 1,
                softWrap = false,
            )
        }

        val trackRadius = AgxRadius.pill.coerceAtLeast(0.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(trackRadius))
                .background(colors.surfaceSubtle),
        ) {
            if (animatedProgress > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(trackRadius))
                        .background(barColor),
                )
            }
        }
    }
}

@Composable
private fun PopoverActionPill(
    label: String,
    isActive: Boolean,
    accentTint: Color,
    onClick: () -> Unit,
    showStatusDot: Boolean = false,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.93f,
    )
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    val bgColor by animateColorAsState(
        targetValue = if (isActive) {
            accentTint.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
        } else {
            colors.surfaceSubtle
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_popover_pill_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) accentTint.copy(alpha = 0.55f) else colors.borderHairline,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_popover_pill_border",
    )

    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 28.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clip(pillShape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = pillShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showStatusDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isActive) accentTint else colors.textMuted),
            )
        }
        Text(
            text = label,
            style = AgxTextStyles.badge.copy(
                fontFamily = if (label.startsWith("/")) FontFamily.Monospace else FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
            ),
            color = if (isActive || label.startsWith("/")) accentTint else colors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TelemetryMiniBadge(
    label: String,
    value: String,
    dotColor: Color,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .clip(shape)
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderSubtle, shape = shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = "$label $value",
            style = AgxTextStyles.badge.copy(fontSize = 10.sp),
            color = colors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun formatResetCountdown(
    resetAt: String,
    remainingPercent: Int,
): String {
    if (remainingPercent >= 100 || resetAt.isBlank() || resetAt.startsWith("1970-01-01")) {
        return "Full"
    }
    val targetMillis = runCatching { Instant.parse(resetAt).toEpochMilli() }.getOrNull()
        ?: return "--"
    val diffMillis = targetMillis - System.currentTimeMillis()
    if (diffMillis <= 0L) return "Ready"
    val totalMinutes = (diffMillis / 60_000L).coerceAtLeast(1L)
    val days = totalMinutes / (24L * 60L)
    val hours = (totalMinutes % (24L * 60L)) / 60L
    val mins = totalMinutes % 60L
    return when {
        days > 0L -> "${days}d ${hours}h"
        hours > 0L -> "${hours}h ${mins}m"
        else -> "${mins}m"
    }
}

private fun formatTickLabel(tokens: Long): String {
    val safe = tokens.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000L -> {
            val scaled = (safe / 100_000.0).roundToInt() / 10.0
            if (scaled % 1.0 == 0.0) "${scaled.toInt()}m" else "${scaled}m"
        }
        safe >= 10_000L -> "${(safe / 1_000.0).roundToInt()}k"
        safe >= 1_000L -> {
            val scaled = (safe / 100.0).roundToInt() / 10.0
            if (scaled % 1.0 == 0.0) "${scaled.toInt()}k" else "${scaled}k"
        }
        else -> safe.toString()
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
