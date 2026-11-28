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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive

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

    val nebulaTimeState = remember { mutableFloatStateOf(0f) }
    val parallaxState = remember { mutableFloatStateOf(0f) }
    val velocitySquishState = remember { mutableFloatStateOf(0f) }
    val velocityWakeState = remember { mutableFloatStateOf(0f) }

    var trackWidthPx by remember { mutableIntStateOf(0) }
    var calloutWidthPx by remember { mutableIntStateOf(0) }

    val dragProgressState = animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "effort_drag_progress",
    )
    val thumbScaleState = animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1.12f else 1f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion),
        label = "effort_thumb_scale",
    )

    fun resolveActiveFraction(): Float = when {
        isDragging -> dragFraction
        snapSequence != lastHandledSnapSeq -> pendingSnapStart
        else -> settleAnim.value
    }.coerceIn(0f, 1f)

    val isAnimatingMotion by remember(reducedMotion) {
        derivedStateOf {
            !reducedMotion && (
                isDragging ||
                    snapSequence != lastHandledSnapSeq ||
                    settleAnim.isRunning ||
                    pulseProgress.isRunning ||
                    sheenProgress.isRunning ||
                    abs(velocitySquishState.floatValue) > 0.002f ||
                    abs(velocityWakeState.floatValue) > 0.002f
                )
        }
    }

    LaunchedEffect(isAnimatingMotion, reducedMotion) {
        if (reducedMotion || !isAnimatingMotion) {
            if (reducedMotion) {
                velocitySquishState.floatValue = 0f
                velocityWakeState.floatValue = 0f
                parallaxState.floatValue = 0f
            }
            return@LaunchedEffect
        }
        var lastNanos = 0L
        var prevFrac = resolveActiveFraction()
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val currentFrac = resolveActiveFraction()
                    val deltaFrac = currentFrac - prevFrac
                    prevFrac = currentFrac

                    val instVel = if (dt > 0.0001f) deltaFrac / dt else 0f
                    val blend = (dt * 15f).coerceIn(0f, 1f)

                    val targetSquish = (instVel * 0.022f).coerceIn(-0.06f, 0.06f)
                    val nextSquish = velocitySquishState.floatValue +
                        (targetSquish - velocitySquishState.floatValue) * blend
                    velocitySquishState.floatValue = if (!isDragging && abs(nextSquish) <= 0.002f) 0f else nextSquish

                    val targetWake = (instVel * 0.35f).coerceIn(-1f, 1f)
                    val nextWake = velocityWakeState.floatValue +
                        (targetWake - velocityWakeState.floatValue) * (dt * 10f).coerceIn(0f, 1f)
                    velocityWakeState.floatValue = if (!isDragging && abs(nextWake) <= 0.002f) 0f else nextWake

                    val nextParallax = (parallaxState.floatValue * (1f - (dt * 4.5f).coerceIn(0f, 1f)) - deltaFrac * 1.65f)
                        .coerceIn(-1.4f, 1.4f)
                    parallaxState.floatValue = if (!isDragging && abs(nextParallax) <= 0.002f) 0f else nextParallax

                    val speedMul = if (isDragging) 1.50f else 0.78f
                    nebulaTimeState.floatValue = (nebulaTimeState.floatValue + dt * speedMul) % 62.83185f
                }
                lastNanos = frameNanos
            }
        }
    }

    val trackRenderer = remember {
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createAgslRendererOrNull()
        } else {
            null
        }
        agsl ?: CanvasNebulaTrackRenderer
    }
    val fillClipPath = remember { Path() }

    LaunchedEffect(animateOnMount, reducedMotion) {
        if (reducedMotion || !animateOnMount || initialFraction <= 0f) {
            if (sheenProgress.value != 1f) sheenProgress.snapTo(1f)
            return@LaunchedEffect
        }
        sheenProgress.snapTo(0f)
        sheenProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
        )
    }

    LaunchedEffect(effort, effectiveEfforts, snapSequence, isDragging, reducedMotion) {
        if (isDragging) return@LaunchedEffect
        val target = effortToFraction(effort, effectiveEfforts)
        if (reducedMotion) {
            if (settleAnim.value != target) settleAnim.snapTo(target)
            lastHandledSnapSeq = snapSequence
            return@LaunchedEffect
        }
        if (snapSequence != lastHandledSnapSeq) {
            settleAnim.snapTo(pendingSnapStart)
            lastHandledSnapSeq = snapSequence
        }
        if (abs(settleAnim.value - target) > 0.0008f) {
            settleAnim.animateTo(
                targetValue = target,
                animationSpec = AgxMotion.ondaSpring(),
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
            animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        )
    }

    val trackHeightDp = if (compact) 30.dp else 34.dp
    val thumbSizeDp = if (compact) 24.dp else 28.dp
    val trackHeightPx = with(density) { trackHeightDp.toPx() }
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val contentAlpha = if (enabled) 1f else 0.45f

    val capsulePalette = remember(colors, isDragging, contentAlpha) {
        if (colors.isDark) {
            CosmicCapsulePalette(
                troughFill = Color(0xFF151926).copy(alpha = 0.88f * contentAlpha),
                troughBorder = Color.White.copy(alpha = 0.12f * contentAlpha),
                startColor = Color(0xFF3D90F2),
                midColor = Color(0xFF6E6DF4),
                endColor = Color(0xFF9472F7),
                mistSky = Color(0xFF7CC3FF),
                mistLavender = Color(0xFFC1A8FF),
                starColor = Color(0xFFFDFDFF),
                thumbFill = Color(0xFFFCFDFE),
                thumbBorder = Color.White.copy(alpha = 0.28f),
                auraColor = Color(0xFF8470F7),
                inactiveTick = Color.White.copy(alpha = 0.24f * contentAlpha),
                approachTick = Color(0xFFA78BFA).copy(alpha = 0.62f * contentAlpha),
            )
        } else {
            CosmicCapsulePalette(
                troughFill = colors.textPrimary.copy(alpha = 0.085f * contentAlpha),
                troughBorder = colors.textPrimary.copy(alpha = 0.12f * contentAlpha),
                startColor = Color(0xFF3387F0),
                midColor = Color(0xFF6664F3),
                endColor = Color(0xFF8C66F5),
                mistSky = Color(0xFF70BAFF),
                mistLavender = Color(0xFFB394FF),
                starColor = Color(0xFFFDFDFF),
                thumbFill = Color(0xFFFCFDFE),
                thumbBorder = colors.textPrimary.copy(alpha = if (isDragging) 0.18f else 0.11f),
                auraColor = Color(0xFF765FF2),
                inactiveTick = colors.textPrimary.copy(alpha = 0.20f * contentAlpha),
                approachTick = colors.accentPrimary.copy(alpha = 0.56f * contentAlpha),
            )
        }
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
            val targetPillFill = when {
                effort.stepIndex >= EffortLevel.XHIGH.stepIndex ->
                    colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.13f)
                effort.stepIndex >= EffortLevel.HIGH.stepIndex ->
                    colors.accentPrimary.copy(alpha = if (colors.isDark) 0.16f else 0.09f)
                else -> colors.surfaceSubtle
            }
            val targetPillBorder = when {
                effort.stepIndex >= EffortLevel.HIGH.stepIndex ->
                    colors.accentPrimary.copy(alpha = if (colors.isDark) 0.36f else 0.26f)
                else -> colors.borderHairline
            }
            val targetPillText = when {
                effort.stepIndex >= EffortLevel.HIGH.stepIndex ->
                    if (colors.isDark) colors.accentSecondary else colors.accentPrimary
                else -> colors.textPrimary
            }
            val pillFill by animateColorAsState(
                targetValue = targetPillFill,
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "effort_pill_fill",
            )
            val pillBorder by animateColorAsState(
                targetValue = targetPillBorder,
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "effort_pill_border",
            )
            val pillText by animateColorAsState(
                targetValue = targetPillText,
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "effort_pill_text",
            )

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
                    borderColor = pillBorder,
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
                            color = pillText,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (compact) 48.dp else 52.dp)
                .onSizeChanged { size -> trackWidthPx = size.width }
                .pointerInput(enabled, trackWidthPx, trackHeightPx, effectiveEfforts) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectTapGestures { offset ->
                        val halfTrackPx = trackHeightPx * 0.5f
                        val usable = (trackWidthPx - trackHeightPx).coerceAtLeast(1f)
                        val fraction = ((offset.x - halfTrackPx) / usable).coerceIn(0f, 1f)
                        val targetEffort = fractionToEffort(fraction, latestEfforts)
                        val snapped = effortToFraction(targetEffort, latestEfforts)
                        selectEffortStep(targetEffort, snapped, triggerHaptic = true)
                        latestOnEffortCommit?.invoke(targetEffort)
                        triggerDetentPulse(snapped)
                    }
                }
                .pointerInput(enabled, trackWidthPx, trackHeightPx, effectiveEfforts) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val halfTrackPx = trackHeightPx * 0.5f
                            val usable = (trackWidthPx - trackHeightPx).coerceAtLeast(1f)
                            val fraction = ((startOffset.x - halfTrackPx) / usable).coerceIn(0f, 1f)
                            dragFraction = fraction
                            isDragging = true
                            latestOnDragStateChange?.invoke(true)
                            val targetEffort = fractionToEffort(fraction, latestEfforts)
                            selectEffortStep(targetEffort, fraction, triggerHaptic = true)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val halfTrackPx = trackHeightPx * 0.5f
                            val usable = (trackWidthPx - trackHeightPx).coerceAtLeast(1f)
                            val fraction = ((change.position.x - halfTrackPx) / usable).coerceIn(0f, 1f)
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
                            if (settledEffort != latestEffort) {
                                latestOnEffortChange(settledEffort)
                            }
                            latestOnEffortCommit?.invoke(settledEffort)
                            isDragging = false
                            latestOnDragStateChange?.invoke(false)
                            triggerDetentPulse(snappedFraction)
                        },
                        onDragCancel = {
                            val releaseFraction = dragFraction
                            val fallbackEffort = fractionToEffort(releaseFraction, latestEfforts)
                            pendingSnapStart = releaseFraction
                            snapSequence++
                            if (fallbackEffort != latestEffort) {
                                latestOnEffortChange(fallbackEffort)
                            }
                            latestOnEffortCommit?.invoke(fallbackEffort)
                            isDragging = false
                            latestOnDragStateChange?.invoke(false)
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeightDp + 14.dp)
                    .graphicsLayer { clip = false },
            ) {
                if (size.width <= 0f || size.height <= 0f) return@Canvas
                val currentFrac = resolveActiveFraction()
                val dragP = if (reducedMotion) 0f else dragProgressState.value.coerceIn(0f, 1f)
                val pulseP = if (reducedMotion) 1f else pulseProgress.value.coerceIn(0f, 1f)
                val pulseEnv = if (reducedMotion) 0f else sin(pulseP.toDouble() * PI).toFloat()
                val trackH = (trackHeightPx + 1.5.dp.toPx() * dragP).coerceAtMost(size.height)
                val trackTop = (size.height - trackH) * 0.5f
                val centerY = size.height * 0.5f
                val radiusPx = (trackH * 0.5f).coerceAtLeast(0f)
                val cornerRadius = CornerRadius(radiusPx, radiusPx)
                val halfTrackH = (trackH * 0.5f).coerceAtMost(size.width * 0.5f)
                val travelPx = (size.width - halfTrackH * 2f).coerceAtLeast(1f)
                val thumbCenterX = halfTrackH + travelPx * currentFrac
                val activeWidth = (thumbCenterX + halfTrackH).coerceIn(trackH.coerceAtMost(size.width), size.width)
                val fillFrac = (activeWidth / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)

                if (dragP > 0.01f) {
                    val auraExpand = 3.5.dp.toPx() * dragP
                    val auraRadius = ((trackH + auraExpand * 2f) * 0.5f).coerceAtLeast(0f)
                    drawRoundRect(
                        color = capsulePalette.auraColor.copy(alpha = 0.16f * dragP * contentAlpha),
                        topLeft = Offset(-auraExpand * 0.5f, trackTop - auraExpand),
                        size = Size(width = activeWidth + auraExpand, height = trackH + auraExpand * 2f),
                        cornerRadius = CornerRadius(auraRadius, auraRadius),
                    )
                }

                if (!reducedMotion && pulseP < 0.999f) {
                    val ringExpand = (1.dp.toPx() + 4.dp.toPx() * pulseP)
                    val ringRadius = ((trackH + ringExpand * 2f) * 0.5f).coerceAtLeast(0f)
                    drawRoundRect(
                        color = capsulePalette.auraColor.copy(alpha = (1f - pulseP) * 0.28f * contentAlpha),
                        topLeft = Offset(-ringExpand * 0.5f, trackTop - ringExpand),
                        size = Size(width = activeWidth + ringExpand, height = trackH + ringExpand * 2f),
                        cornerRadius = CornerRadius(ringRadius, ringRadius),
                        style = Stroke(width = (1.2.dp.toPx() * (1f - 0.35f * pulseP)).coerceAtLeast(0.5f)),
                    )
                }

                drawRoundRect(
                    color = capsulePalette.troughFill,
                    topLeft = Offset(0f, trackTop),
                    size = Size(width = size.width, height = trackH),
                    cornerRadius = cornerRadius,
                )

                drawRoundRect(
                    color = capsulePalette.troughBorder,
                    topLeft = Offset(0f, trackTop),
                    size = Size(width = size.width, height = trackH),
                    cornerRadius = cornerRadius,
                    style = Stroke(width = 0.8.dp.toPx()),
                )

                val stepCount = effectiveEfforts.size
                val maxStopIndex = (stepCount - 1).coerceAtLeast(1)
                val baseDotRadius = 2.dp.toPx()
                for (index in 0 until stepCount) {
                    val stopFrac = if (stepCount <= 1) 1f else index.toFloat() / maxStopIndex.toFloat()
                    val stepX = halfTrackH + travelPx * stopFrac
                    if (stepX > activeWidth - baseDotRadius) {
                        val proximity = if (dragP > 0.01f) {
                            (1f - (abs(stopFrac - currentFrac) / 0.22f).coerceIn(0f, 1f)) * dragP
                        } else {
                            0f
                        }
                        val dotColor = if (proximity > 0.05f) {
                            capsulePalette.approachTick.copy(alpha = (0.28f + 0.50f * proximity) * contentAlpha)
                        } else {
                            capsulePalette.inactiveTick
                        }
                        drawCircle(
                            color = dotColor,
                            radius = baseDotRadius * (1f + 0.35f * proximity),
                            center = Offset(stepX, centerY),
                        )
                    }
                }

                with(trackRenderer) {
                    drawTrack(
                        activeWidth = activeWidth,
                        fillFraction = fillFrac,
                        timeSec = nebulaTimeState.floatValue,
                        sheenProgress = if (reducedMotion) 1f else sheenProgress.value,
                        dragProgress = dragP,
                        pulseProgress = pulseP,
                        pulseAnchorFrac = pulseAnchorFrac,
                        parallaxOffset = parallaxState.floatValue,
                        velocityFactor = velocityWakeState.floatValue,
                        alpha = contentAlpha,
                        trackTop = trackTop,
                        trackHeight = trackH,
                        palette = capsulePalette,
                        cornerRadius = cornerRadius,
                        clipPath = fillClipPath,
                        reducedMotion = reducedMotion,
                    )
                }

                if (dragP > 0.01f || pulseEnv > 0.01f) {
                    val haloPower = (dragP * 0.70f + pulseEnv * 0.35f).coerceIn(0f, 1f)
                    val thumbGlowR = (thumbSizePx * (0.82f + 0.22f * haloPower)).coerceAtLeast(1f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.28f * haloPower * contentAlpha),
                                Color.Transparent,
                            ),
                            center = Offset(thumbCenterX, centerY),
                            radius = thumbGlowR,
                        ),
                        radius = thumbGlowR,
                        center = Offset(thumbCenterX, centerY),
                    )
                }

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (if (colors.isDark) 0.24f else 0.32f) * contentAlpha),
                            Color.White.copy(alpha = 0.04f * contentAlpha),
                        ),
                        startY = trackTop,
                        endY = trackTop + trackH,
                    ),
                    topLeft = Offset(0.5.dp.toPx(), trackTop + 0.5.dp.toPx()),
                    size = Size(
                        width = (activeWidth - 1.dp.toPx()).coerceAtLeast(1f),
                        height = (trackH - 1.dp.toPx()).coerceAtLeast(1f),
                    ),
                    cornerRadius = CornerRadius(
                        (radiusPx - 0.5.dp.toPx()).coerceAtLeast(0f),
                        (radiusPx - 0.5.dp.toPx()).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = 0.75.dp.toPx()),
                )
            }

            Box(
                modifier = Modifier
                    .offset {
                        val currentFrac = resolveActiveFraction()
                        val thumbInsetPx = ((trackHeightPx - thumbSizePx) * 0.5f).coerceAtLeast(0f)
                        val travelPx = (trackWidthPx - trackHeightPx).coerceAtLeast(0f)
                        IntOffset(
                            x = (thumbInsetPx + travelPx * currentFrac).roundToInt(),
                            y = 0,
                        )
                    }
                    .graphicsLayer {
                        val dragP = if (reducedMotion) 0f else dragProgressState.value.coerceIn(0f, 1f)
                        val baseScale = if (reducedMotion) 1f else thumbScaleState.value
                        val squish = if (reducedMotion) 0f else abs(velocitySquishState.floatValue).coerceIn(0f, 0.06f)
                        scaleX = (baseScale + squish).coerceIn(0.95f, 1.18f)
                        scaleY = (baseScale - squish * 0.45f).coerceIn(0.94f, 1.16f)
                        alpha = contentAlpha
                        shadowElevation = (2.5f + 4.5f * dragP).dp.toPx()
                        shape = CircleShape
                        clip = false
                        ambientShadowColor = Color.Black.copy(alpha = 0.30f)
                        spotShadowColor = Color.Black.copy(alpha = 0.30f)
                    }
                    .size(thumbSizeDp)
                    .background(color = capsulePalette.thumbFill, shape = CircleShape)
                    .border(
                        width = 0.9.dp,
                        color = capsulePalette.thumbBorder,
                        shape = CircleShape,
                    ),
            )

            if (!showHeader && !reducedMotion && trackWidthPx > 0) {
                val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .onSizeChanged { calloutWidthPx = it.width }
                        .offset {
                            val currentFrac = resolveActiveFraction()
                            val halfTrackPx = trackHeightPx * 0.5f
                            val travelPx = (trackWidthPx - trackHeightPx).coerceAtLeast(0f)
                            val thumbCenter = halfTrackPx + travelPx * currentFrac
                            val maxX = (trackWidthPx - calloutWidthPx).coerceAtLeast(0)
                            val xPx = (thumbCenter - calloutWidthPx * 0.5f).roundToInt().coerceIn(0, maxX)
                            val baseY = -24.dp.roundToPx()
                            IntOffset(x = xPx, y = baseY)
                        }
                        .graphicsLayer {
                            val p = dragProgressState.value.coerceIn(0f, 1f)
                            alpha = p
                            val s = 0.88f + 0.12f * p
                            scaleX = s
                            scaleY = s
                            translationY = (1f - p) * 6.dp.toPx()
                            shadowElevation = if (p > 0.01f) 4.dp.toPx() else 0f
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
            val edgePadPx = with(density) { (trackHeightDp * 0.5f).toPx() }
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
                                .defaultMinSize(minHeight = 26.dp)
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
                                    fontSize = 11.sp,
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
                val usableWidth = (constraints.maxWidth - edgePadPx * 2f).coerceAtLeast(1f)
                layout(constraints.maxWidth, totalHeight) {
                    placeables.forEachIndexed { idx, placeable ->
                        val stopFrac = if (stepCount <= 1) 1f else idx.toFloat() / maxStopIndex.toFloat()
                        val centerPx = edgePadPx + usableWidth * stopFrac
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
