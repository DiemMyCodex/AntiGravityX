package dev.antigravityx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.isActive

internal const val VIAL_TWO_PI_F: Float = (PI * 2.0).toFloat()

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
    isPopoverOpen: Boolean = false,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptics = LocalHapticFeedback.current

    var showFallbackSheet by remember { mutableStateOf(false) }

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

    val shouldAnimateActive = isActive && !reducedMotion && targetFill > 0.005f
    val activePhaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shouldAnimateActive) {
        if (!shouldAnimateActive) {
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSeconds = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    activePhaseState.floatValue = (activePhaseState.floatValue + dtSeconds * 3.2f) % VIAL_TWO_PI_F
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
    val isHighlighted = isPopoverOpen || showFallbackSheet

    val triggerBgColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.14f)
            else -> colors.surfaceSubtle
        },
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 1f, stiffness = 700f),
        label = "agx_context_trigger_bg",
    )
    val triggerBorderColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> colors.accentPrimary.copy(alpha = 0.72f)
            targetFill >= 0.90f -> colors.error.copy(alpha = 0.55f)
            else -> colors.borderHairline
        },
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 1f, stiffness = 700f),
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
                    if (onClick != null) {
                        onClick.invoke()
                    } else {
                        showFallbackSheet = !showFallbackSheet
                    }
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
                Canvas(modifier = Modifier.size(14.dp)) {
                    val strokePx = 2.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f)
                    val arcSize = Size(diameter, diameter)
                    val radius = diameter * 0.5f
                    val centerPt = Offset(size.width * 0.5f, size.height * 0.5f)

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
                        if (usage.usedTokens > 0L) 14f else 0f,
                    )
                    if (sweep > 0f) {
                        if (shouldAnimateActive) {
                            val pulse = 0.20f + 0.14f * sin(activePhaseState.floatValue.toDouble()).toFloat()
                            drawArc(
                                color = liquidTopColor.copy(alpha = pulse),
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx * 2.2f, cap = StrokeCap.Round),
                            )
                        }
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
                        val tipAngleRad = ((-90f + sweep) * PI / 180.0).toFloat()
                        val tipOffset = Offset(
                            x = centerPt.x + cos(tipAngleRad.toDouble()).toFloat() * radius,
                            y = centerPt.y + sin(tipAngleRad.toDouble()).toFloat() * radius,
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = strokePx * 0.45f,
                            center = tipOffset,
                        )
                    }
                    if (shouldAnimateActive) {
                        val sweepStart = (activePhaseState.floatValue * 180f / PI.toFloat()) % 360f
                        drawArc(
                            color = Color.White.copy(alpha = 0.65f),
                            startAngle = sweepStart,
                            sweepAngle = 42f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx * 0.7f, cap = StrokeCap.Round),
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
                    phase = activePhaseState.floatValue,
                    animateWave = shouldAnimateActive,
                    isSolidVial = false,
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
    }

    if (showFallbackSheet && onClick == null) {
        ContextWindowSheet(
            usage = usage,
            isActive = isActive,
            modelLabel = modelLabel,
            tps = tps,
            ttftSeconds = ttftSeconds,
            activeSubagents = activeSubagents,
            quotaBuckets = quotaBuckets,
            isQuotaLoading = isQuotaLoading,
            onRefreshQuota = { onRefreshQuota?.invoke() },
            onQuickCompact = {
                showFallbackSheet = false
                onQuickCompact?.invoke()
            },
            onDismiss = { showFallbackSheet = false },
        )
    }
}
