package dev.antigravityx.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.isActive

@Composable
fun ContextWindowSheet(
    usage: ContextUsage,
    isActive: Boolean,
    modelLabel: String,
    tps: Float?,
    ttftSeconds: Float?,
    activeSubagents: Int,
    quotaBuckets: ImmutableList<QuotaBucket>,
    isQuotaLoading: Boolean,
    onRefreshQuota: () -> Unit,
    onQuickCompact: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptics = LocalHapticFeedback.current
    var isSolidVial by remember { mutableStateOf(false) }

    val targetFill = usage.fillFraction.coerceIn(0f, 1f)
    val animatedFillState = animateFloatAsState(
        targetValue = targetFill,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "agx_context_sheet_fill",
    )

    val shouldAnimateSheetWave = !reducedMotion && !isSolidVial && (isActive || targetFill > 0.005f)
    val wavePhaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shouldAnimateSheetWave) {
        if (!shouldAnimateSheetWave) return@LaunchedEffect
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val speed = if (isActive) 3.8f else 2.2f
                    wavePhaseState.floatValue = (wavePhaseState.floatValue + dt * speed) % VIAL_TWO_PI_F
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

    AgxFrostedBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier.widthIn(max = 520.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.borderHairline),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Context Window",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                    if (modelLabel.isNotBlank()) {
                        Text(
                            text = modelLabel,
                            style = AgxTextStyles.badge,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceSubtle)
                        .border(1.dp, colors.borderHairline, CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismiss()
                            },
                        )
                        .semantics { contentDescription = "Close context sheet" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            ContextUsagePopoverCard(
                usage = usage,
                animatedFill = animatedFillState.value,
                wavePhase = wavePhaseState.floatValue,
                animateWave = shouldAnimateSheetWave,
                isSolidVial = isSolidVial,
                onToggleSolidVial = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isSolidVial = !isSolidVial
                },
                onQuickCompact = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onQuickCompact()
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
                insideSheet = true,
            )

            Spacer(modifier = Modifier.height(AgxSpacing.xs))
        }
    }
}

@Composable
internal fun LiquidGlassVialCanvas(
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
                (bodyHeight * 0.036f).coerceIn(1.2f, 3.6f)
            } else {
                0f
            }
            val steps = 18

            clipPath(vialClipPath) {
                if (activeAmp > 0f) {
                    backWavePath.reset()
                    backWavePath.moveTo(bodyLeft, bodyBottom)
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = bodyLeft + t * bodyWidth
                        val waveY = liquidSurfaceY - 1.dp.toPx() +
                            sin(t * VIAL_TWO_PI_F * 1.15f + phase * 0.75f + 1.4f) * (activeAmp * 0.75f)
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
                        sin(t * VIAL_TWO_PI_F * 1.35f + phase) * activeAmp +
                            sin(t * VIAL_TWO_PI_F * 2.2f - phase * 1.35f) * (activeAmp * 0.35f)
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

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            liquidTopColor.copy(alpha = 0.35f),
                            Color.Transparent,
                        ),
                        center = Offset(bodyLeft + bodyWidth * 0.5f, liquidSurfaceY.coerceAtLeast(bodyTop)),
                        radius = bodyWidth * 0.85f,
                    ),
                    radius = bodyWidth * 0.85f,
                    center = Offset(bodyLeft + bodyWidth * 0.5f, liquidSurfaceY.coerceAtLeast(bodyTop)),
                )

                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color.Transparent,
                            Color.Black.copy(alpha = if (colors.isDark) 0.24f else 0.12f),
                        ),
                        startX = bodyLeft,
                        endX = bodyRight,
                    ),
                    topLeft = Offset(bodyLeft, liquidSurfaceY.coerceAtLeast(bodyTop)),
                    size = Size(bodyWidth, (bodyBottom - liquidSurfaceY).coerceAtLeast(0f)),
                )

                drawLine(
                    color = colors.prismRimStart.copy(alpha = if (colors.isDark) 0.58f else 0.85f),
                    start = Offset(bodyLeft + 1.5f, liquidSurfaceY),
                    end = Offset(bodyRight - 1.5f, liquidSurfaceY),
                    strokeWidth = 1.2.dp.toPx(),
                )

                if (animateWave && !isSolidVial && fill > 0.12f) {
                    val liquidHeight = (bodyBottom - liquidSurfaceY).coerceAtLeast(2f)
                    val bubbleSpecs = listOf(
                        Triple(0.28f, 0.00f, 1.5f),
                        Triple(0.66f, 0.22f, 1.1f),
                        Triple(0.46f, 0.44f, 0.9f),
                        Triple(0.38f, 0.66f, 1.2f),
                        Triple(0.58f, 0.82f, 0.85f),
                    )
                    for ((idx, spec) in bubbleSpecs.withIndex()) {
                        val (xFrac, offsetPhase, rDp) = spec
                        val prog = ((phase / VIAL_TWO_PI_F) + offsetPhase) % 1f
                        val sway = sin((prog * VIAL_TWO_PI_F + idx).toDouble()).toFloat() * 1.6f
                        drawCircle(
                            color = Color.White.copy(alpha = 0.58f * (1f - prog)),
                            radius = rDp.dp.toPx(),
                            center = Offset(
                                x = bodyLeft + bodyWidth * xFrac + sway,
                                y = bodyBottom - liquidHeight * (0.08f + 0.82f * prog),
                            ),
                        )
                    }
                }
            }
        }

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

        drawLine(
            color = colors.prismRimStart.copy(alpha = if (colors.isDark) 0.34f else 0.84f),
            start = Offset(bodyLeft + 3.dp.toPx(), bodyTop + 3.dp.toPx()),
            end = Offset(bodyLeft + 3.dp.toPx(), bodyBottom - 5.dp.toPx()),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round,
        )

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
    insideSheet: Boolean = false,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptics = LocalHapticFeedback.current
    val vialClipPath = remember { Path() }
    val backWavePath = remember { Path() }
    val frontWavePath = remember { Path() }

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

    val cardContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier
                    .width(92.dp)
                    .clip(RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)))
                    .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.65f else 0.82f))
                    .border(
                        width = 1.dp,
                        color = colors.borderSubtle,
                        shape = RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)),
                    )
                    .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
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

                Text(
                    text = tpsDisplay,
                    style = AgxTextStyles.codeInline.copy(fontSize = 10.sp, lineHeight = 12.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TokenLegendDot(label = "In ${formatCompactTokens(usage.inputTokens)}", color = colors.accentPrismBlue)
                    TokenLegendDot(label = "Cache ${formatCompactTokens(usage.cacheReadTokens)}", color = colors.success)
                    TokenLegendDot(label = "Out ${formatCompactTokens(usage.outputTokens)}", color = colors.accentPrimary)
                }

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

                QuotaSection(
                    quotaBuckets = quotaBuckets,
                    isQuotaLoading = isQuotaLoading,
                    onRefreshQuota = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRefreshQuota?.invoke()
                    },
                )
            }
        }
    }

    if (insideSheet) {
        cardContent()
    } else {
        OpticalSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = AgxRadius.lg,
            blurRadius = 24.dp,
            elevated = true,
            frostedBackdrop = true,
            contentPadding = PaddingValues(AgxSpacing.md),
        ) {
            cardContent()
        }
    }
}

@Composable
private fun TokenLegendDot(
    label: String,
    color: Color,
) {
    val colors = AgxTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = AgxTextStyles.codeInline.copy(fontSize = 9.sp, lineHeight = 11.sp),
            color = colors.textMuted,
            maxLines = 1,
        )
    }
}

internal fun formatTickLabel(tokens: Long): String {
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
