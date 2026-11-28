package dev.antigravityx.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun StarryEffortSlider(
    effort: EffortLevel,
    onEffortChange: (EffortLevel) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    animateOnMount: Boolean = false,
    supportedEfforts: List<EffortLevel> = EffortLevel.entries,
    compact: Boolean = false,
    headerTitle: String? = "Reasoning",
    showHeader: Boolean = true,
    onEffortCommit: ((EffortLevel) -> Unit)? = null,
    onDragStateChange: ((Boolean) -> Unit)? = null,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val effectiveEfforts = remember(supportedEfforts) {
        val cleaned = supportedEfforts.distinct().sortedBy { it.stepIndex }
        cleaned.ifEmpty { EffortLevel.entries }
    }

    val latestEffort by rememberUpdatedState(effort)
    val latestEfforts by rememberUpdatedState(effectiveEfforts)
    val latestOnEffortChange by rememberUpdatedState(onEffortChange)
    val latestOnEffortCommit by rememberUpdatedState(onEffortCommit)
    val latestOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)

    val initialFraction = remember { effortToFraction(effort, effectiveEfforts) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(initialFraction) }
    val settleAnim = remember { Animatable(initialFraction) }
    var snapSequence by remember { mutableIntStateOf(0) }
    var lastHandledSnapSeq by remember { mutableIntStateOf(0) }
    var pendingSnapStart by remember { mutableFloatStateOf(initialFraction) }
    var pulseSequence by remember { mutableIntStateOf(0) }
    var pulseAnchorFrac by remember { mutableFloatStateOf(initialFraction) }
    val pulseProgress = remember { Animatable(1f) }
    val sheenProgress = remember {
        Animatable(if (animateOnMount && !reducedMotion && initialFraction > 0f) 0f else 1f)
    }

    var trackWidthPx by remember { mutableIntStateOf(0) }
    var calloutWidthPx by remember { mutableIntStateOf(0) }

    val dragProgress by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "effort_drag_progress",
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1.12f else 1f,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "effort_thumb_scale",
    )

    val activeFraction = (if (isDragging) dragFraction else settleAnim.value).coerceIn(0f, 1f)

    val trackRenderer = remember {
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createAgslRendererOrNull()
        } else {
            null
        }
        agsl ?: CanvasNebulaTrackRenderer
    }

    LaunchedEffect(animateOnMount, reducedMotion) {
        if (reducedMotion || !animateOnMount || initialFraction <= 0f) {
            if (sheenProgress.value != 1f) sheenProgress.snapTo(1f)
            return@LaunchedEffect
        }
        sheenProgress.snapTo(0f)
        sheenProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        )
    }

    LaunchedEffect(effort, effectiveEfforts, snapSequence, isDragging, reducedMotion) {
        if (isDragging) return@LaunchedEffect
        val target = effortToFraction(effort, effectiveEfforts)
        if (reducedMotion) {
            lastHandledSnapSeq = snapSequence
            if (settleAnim.value != target) settleAnim.snapTo(target)
            return@LaunchedEffect
        }
        if (snapSequence != lastHandledSnapSeq) {
            lastHandledSnapSeq = snapSequence
            settleAnim.snapTo(pendingSnapStart)
        }
        if (abs(settleAnim.value - target) > 0.0008f) {
            settleAnim.animateTo(
                targetValue = target,
                animationSpec = AgxMotion.snappySpring(),
            )
        } else if (settleAnim.value != target) {
            settleAnim.snapTo(target)
        }
    }

    LaunchedEffect(pulseSequence, reducedMotion) {
        if (reducedMotion || pulseSequence == 0) {
            if (pulseProgress.value != 1f) pulseProgress.snapTo(1f)
            return@LaunchedEffect
        }
        pulseProgress.snapTo(0f)
        pulseProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        )
    }

    val thumbSizeDp = if (compact) 16.dp else 18.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val trackHeightDp = if (compact) 4.dp else 5.dp
    val contentAlpha = if (enabled) 1f else 0.45f

    val inactiveTrackColor = if (colors.isDark) {
        Color.White.copy(alpha = 0.14f * contentAlpha)
    } else {
        colors.textPrimary.copy(alpha = 0.12f * contentAlpha)
    }
    val fillStartColor = if (colors.isDark) {
        colors.textPrimary.copy(alpha = 0.78f)
    } else {
        colors.textPrimary.copy(alpha = 0.76f)
    }
    val fillEndColor = if (colors.isDark) {
        colors.textPrimary.copy(alpha = 0.96f)
    } else {
        colors.textPrimary.copy(alpha = 0.94f)
    }
    val sheenColor = if (colors.isDark) Color.White else colors.surfaceGlassElevated
    val thumbFillColor = if (colors.isDark) Color(0xFFF8FAFC) else Color.White
    val thumbBorderColor = if (colors.isDark) {
        Color.Black.copy(alpha = 0.24f)
    } else {
        colors.textPrimary.copy(alpha = if (isDragging) 0.30f else 0.20f)
    }

    fun triggerDetentPulse(anchorFrac: Float) {
        if (latestReducedMotion) return
        pulseAnchorFrac = anchorFrac.coerceIn(0f, 1f)
        pulseSequence++
    }

    fun selectEffortStep(newEffort: EffortLevel, anchorFrac: Float, triggerHaptic: Boolean) {
        val prevEffort = latestEffort
        if (newEffort != prevEffort) {
            if (triggerHaptic) {
                val hapticType = if (newEffort.stepIndex >= EffortLevel.XHIGH.stepIndex) {
                    HapticFeedbackType.LongPress
                } else {
                    HapticFeedbackType.TextHandleMove
                }
                haptic.performHapticFeedback(hapticType)
            }
            triggerDetentPulse(anchorFrac)
            latestOnEffortChange(newEffort)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Reasoning effort: ${effort.label}"
                stateDescription = effort.label
            },
    ) {
        if (showHeader) {
            val pillFill = if (effort.stepIndex >= EffortLevel.HIGH.stepIndex) {
                colors.surfaceHover
            } else {
                colors.surfaceSubtle
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!headerTitle.isNullOrBlank()) {
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(modifier = Modifier.size(1.dp))
                }

                OpticalPill(
                    containerColor = pillFill,
                    borderColor = colors.borderHairline,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    AnimatedContent(
                        targetState = effort,
                        transitionSpec = {
                            if (reducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                (fadeIn(AgxMotion.snappySpring()) +
                                    slideInVertically(AgxMotion.snappySpring()) { it / 2 }) togetherWith
                                    (fadeOut(AgxMotion.snappySpring()) +
                                        slideOutVertically(AgxMotion.snappySpring()) { -it / 2 })
                            }
                        },
                        label = "effort_dynamic_word",
                    ) { current ->
                        Text(
                            text = current.label,
                            style = AgxTextStyles.badge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (compact) 44.dp else AgxSpacing.minTapTarget)
                .onSizeChanged { size -> trackWidthPx = size.width }
                .pointerInput(enabled, trackWidthPx, effectiveEfforts) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectTapGestures { offset ->
                        val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                        val fraction = ((offset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                        val targetEffort = fractionToEffort(fraction, latestEfforts)
                        val snapped = effortToFraction(targetEffort, latestEfforts)
                        selectEffortStep(targetEffort, snapped, triggerHaptic = true)
                        latestOnEffortCommit?.invoke(targetEffort)
                        triggerDetentPulse(snapped)
                    }
                }
                .pointerInput(enabled, trackWidthPx, effectiveEfforts) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((startOffset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            dragFraction = fraction
                            isDragging = true
                            latestOnDragStateChange?.invoke(true)
                            val targetEffort = fractionToEffort(fraction, latestEfforts)
                            selectEffortStep(targetEffort, fraction, triggerHaptic = true)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((change.position.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            dragFraction = fraction
                            val nextEffort = fractionToEffort(fraction, latestEfforts)
                            selectEffortStep(nextEffort, fraction, triggerHaptic = true)
                        },
                        onDragEnd = {
                            val releaseFraction = dragFraction
                            val settledEffort = fractionToEffort(releaseFraction, latestEfforts)
                            val snappedFraction = effortToFraction(settledEffort, latestEfforts)
                            pendingSnapStart = releaseFraction
                            snapSequence++
                            isDragging = false
                            latestOnDragStateChange?.invoke(false)
                            if (settledEffort != latestEffort) {
                                latestOnEffortChange(settledEffort)
                            }
                            latestOnEffortCommit?.invoke(settledEffort)
                            triggerDetentPulse(snappedFraction)
                        },
                        onDragCancel = {
                            val releaseFraction = dragFraction
                            val fallbackEffort = fractionToEffort(releaseFraction, latestEfforts)
                            pendingSnapStart = releaseFraction
                            snapSequence++
                            isDragging = false
                            latestOnDragStateChange?.invoke(false)
                            if (fallbackEffort != latestEffort) {
                                latestOnEffortChange(fallbackEffort)
                            }
                            latestOnEffortCommit?.invoke(fallbackEffort)
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeightDp + 18.dp)
                    .graphicsLayer { clip = false },
            ) {
                val dragP = if (reducedMotion) 0f else dragProgress.coerceIn(0f, 1f)
                val trackH = trackHeightDp.toPx() + (1.dp.toPx() * dragP)
                val trackTop = (size.height - trackH) * 0.5f
                val centerY = size.height * 0.5f
                val radiusPx = (trackH * 0.5f).coerceAtLeast(0f)
                val cornerRadius = CornerRadius(radiusPx, radiusPx)
                val halfThumbPx = (thumbSizePx * 0.5f).coerceAtMost(size.width * 0.45f)
                val travelPx = (size.width - halfThumbPx * 2f).coerceAtLeast(1f)
                val thumbCenterX = halfThumbPx + travelPx * activeFraction
                val fillEndX = (thumbCenterX + halfThumbPx * activeFraction)
                    .coerceIn(trackH.coerceAtMost(size.width), size.width)
                val visualFill = (fillEndX / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)

                if (dragP > 0.01f) {
                    val haloRadius = thumbSizePx * (0.52f + 0.38f * dragP)
                    drawCircle(
                        color = colors.textPrimary.copy(alpha = 0.11f * dragP * contentAlpha),
                        radius = haloRadius,
                        center = Offset(thumbCenterX, centerY),
                    )
                }

                drawRoundRect(
                    color = inactiveTrackColor,
                    topLeft = Offset(0f, trackTop),
                    size = Size(width = size.width, height = trackH),
                    cornerRadius = cornerRadius,
                )

                with(trackRenderer) {
                    drawTrack(
                        fillFraction = visualFill,
                        sheenProgress = if (reducedMotion) 1f else sheenProgress.value,
                        dragProgress = dragP,
                        alpha = contentAlpha,
                        trackTop = trackTop,
                        trackHeight = trackH,
                        startColor = fillStartColor,
                        endColor = fillEndColor,
                        sheenColor = sheenColor,
                        cornerRadius = cornerRadius,
                    )
                }

                val stepCount = effectiveEfforts.size
                val maxStopIndex = (stepCount - 1).coerceAtLeast(1)
                val dotRadius = (1.5f + 0.25f * dragP).dp.toPx()
                for (index in 0 until stepCount) {
                    val stopFrac = if (stepCount <= 1) 1f else index.toFloat() / maxStopIndex.toFloat()
                    val stepX = halfThumbPx + travelPx * stopFrac
                    val isFilled = stopFrac <= activeFraction + 0.01f
                    val tickColor = if (isFilled) {
                        (if (colors.isDark) colors.canvas else Color.White).copy(alpha = 0.72f * contentAlpha)
                    } else {
                        (if (colors.isDark) Color.White else colors.textPrimary).copy(alpha = 0.26f * contentAlpha)
                    }
                    drawCircle(
                        color = tickColor,
                        radius = dotRadius,
                        center = Offset(stepX, centerY),
                    )
                }

                val pulseP = pulseProgress.value
                if (!reducedMotion && pulseP < 0.999f) {
                    val clampedP = pulseP.coerceIn(0f, 1f)
                    val anchorX = halfThumbPx + travelPx * pulseAnchorFrac
                    val ringRadius = (thumbSizePx * 0.5f) + (thumbSizePx * 0.42f * clampedP)
                    drawCircle(
                        color = colors.textPrimary.copy(alpha = (1f - clampedP) * 0.22f * contentAlpha),
                        radius = ringRadius,
                        center = Offset(anchorX, centerY),
                        style = Stroke(width = (1.25.dp.toPx() * (1f - 0.4f * clampedP)).coerceAtLeast(0.6f)),
                    )
                }
            }

            val currentThumbScale = if (reducedMotion) 1f else thumbScale

            Box(
                modifier = Modifier
                    .offset {
                        val travelPx = (trackWidthPx - thumbSizePx).coerceAtLeast(0f)
                        IntOffset(
                            x = (travelPx * activeFraction).roundToInt(),
                            y = 0,
                        )
                    }
                    .graphicsLayer {
                        scaleX = currentThumbScale
                        scaleY = currentThumbScale
                        alpha = contentAlpha
                        shadowElevation = (2f + 4f * dragProgress).dp.toPx()
                        shape = CircleShape
                        clip = false
                        ambientShadowColor = Color.Black.copy(alpha = 0.28f)
                        spotShadowColor = Color.Black.copy(alpha = 0.28f)
                    }
                    .size(thumbSizeDp)
                    .background(color = thumbFillColor, shape = CircleShape)
                    .border(
                        width = if (colors.isDark) 1.dp else 1.25.dp,
                        color = thumbBorderColor,
                        shape = CircleShape,
                    ),
            )

            if (!showHeader && !reducedMotion && dragProgress > 0.01f && trackWidthPx > 0) {
                val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .onSizeChanged { calloutWidthPx = it.width }
                        .offset {
                            val travelPx = (trackWidthPx - thumbSizePx).coerceAtLeast(0f)
                            val thumbCenter = thumbSizePx * 0.5f + travelPx * activeFraction
                            val maxX = (trackWidthPx - calloutWidthPx).coerceAtLeast(0)
                            val xPx = (thumbCenter - calloutWidthPx * 0.5f).roundToInt().coerceIn(0, maxX)
                            val baseY = -24.dp.roundToPx()
                            IntOffset(x = xPx, y = baseY)
                        }
                        .graphicsLayer {
                            val p = dragProgress.coerceIn(0f, 1f)
                            alpha = p
                            val s = 0.88f + 0.12f * p
                            scaleX = s
                            scaleY = s
                            translationY = (1f - p) * 6.dp.toPx()
                            shadowElevation = 4.dp.toPx()
                            shape = pillShape
                            clip = true
                        }
                        .background(colors.surfaceGlassElevated)
                        .border(
                            width = 1.dp,
                            color = colors.borderHairline,
                            shape = pillShape,
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = effort.label,
                        style = AgxTextStyles.badge.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        if (effectiveEfforts.size > 1) {
            val halfThumbPx = with(density) { (thumbSizeDp * 0.5f).toPx() }
            val stepCount = effectiveEfforts.size
            val maxStopIndex = (stepCount - 1).coerceAtLeast(1)

            Layout(
                modifier = Modifier.fillMaxWidth(),
                content = {
                    effectiveEfforts.forEach { stepEffort ->
                        val isStepActive = stepEffort == effort
                        val stepTextColor by animateColorAsState(
                            targetValue = if (isStepActive) colors.textPrimary else colors.textMuted,
                            animationSpec = AgxMotion.snappySpec(reducedMotion),
                            label = "effort_step_label_${stepEffort.wireValue}",
                        )
                        val labelText = if (stepEffort == EffortLevel.MEDIUM && effectiveEfforts.size >= 4) {
                            "Med"
                        } else {
                            stepEffort.label
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 24.dp)
                                .clip(RoundedCornerShape(AgxRadius.xs))
                                .clickable(
                                    enabled = enabled,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.RadioButton,
                                ) {
                                    val snapped = effortToFraction(stepEffort, latestEfforts)
                                    selectEffortStep(stepEffort, snapped, triggerHaptic = true)
                                    latestOnEffortCommit?.invoke(stepEffort)
                                    triggerDetentPulse(snapped)
                                }
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = labelText,
                                style = AgxTextStyles.badge.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = if (isStepActive) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = stepTextColor.copy(alpha = stepTextColor.alpha * contentAlpha),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                },
            ) { measurables, constraints ->
                val childConstraints = constraints.copy(minWidth = 0)
                val placeables = measurables.map { it.measure(childConstraints) }
                val totalHeight = placeables.maxOfOrNull { it.height } ?: 0
                val usableWidth = (constraints.maxWidth - halfThumbPx * 2f).coerceAtLeast(1f)
                layout(constraints.maxWidth, totalHeight) {
                    placeables.forEachIndexed { idx, placeable ->
                        val stopFrac = if (stepCount <= 1) 1f else idx.toFloat() / maxStopIndex.toFloat()
                        val centerPx = halfThumbPx + usableWidth * stopFrac
                        val x = (centerPx - placeable.width * 0.5f)
                            .roundToInt()
                            .coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                        val y = (totalHeight - placeable.height) / 2
                        placeable.placeRelative(x = x, y = y)
                    }
                }
            }
        }
    }
}

private fun effortToFraction(effort: EffortLevel, efforts: List<EffortLevel>): Float {
    if (efforts.size <= 1) return 1f
    val exactIdx = efforts.indexOf(effort)
    val resolvedIdx = if (exactIdx >= 0) {
        exactIdx
    } else {
        efforts.indices.minByOrNull { idx -> abs(efforts[idx].stepIndex - effort.stepIndex) } ?: 0
    }
    val maxIdx = (efforts.size - 1).coerceAtLeast(1)
    return (resolvedIdx.toFloat() / maxIdx.toFloat()).coerceIn(0f, 1f)
}

private fun fractionToEffort(fraction: Float, efforts: List<EffortLevel>): EffortLevel {
    if (efforts.isEmpty()) return EffortLevel.MEDIUM
    if (efforts.size == 1) return efforts.first()
    val maxIdx = efforts.size - 1
    val step = (fraction.coerceIn(0f, 1f) * maxIdx).roundToInt().coerceIn(0, maxIdx)
    return efforts[step]
}
