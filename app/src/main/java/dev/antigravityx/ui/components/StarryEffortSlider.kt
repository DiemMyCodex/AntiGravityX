package dev.antigravityx.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val BURST_DURATION_SEC: Float = 0.56f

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
    val visualFractionState = remember { mutableFloatStateOf(initialFraction) }
    val targetFractionState = remember { mutableFloatStateOf(initialFraction) }
    val trailFractionState = remember { mutableFloatStateOf(initialFraction) }
    val glowState = remember { mutableFloatStateOf(0.55f + 0.35f * initialFraction) }
    val dragScaleState = remember { mutableFloatStateOf(1f) }
    val dragExpandState = remember { mutableFloatStateOf(0f) }
    val dragVelocityState = remember { mutableFloatStateOf(0f) }
    val calloutLiftState = remember { mutableFloatStateOf(0f) }

    var twinkleTimeSec by remember { mutableFloatStateOf(if (animateOnMount) 0.35f else 0f) }
    var burstStartTimeSec by remember { mutableFloatStateOf(-10f) }
    var burstIntensity by remember { mutableFloatStateOf(0.5f) }
    var burstAnchorFrac by remember { mutableFloatStateOf(initialFraction) }
    var trackWidthPx by remember { mutableIntStateOf(0) }
    var calloutWidthPx by remember { mutableIntStateOf(0) }

    val activeFraction = (if (isDragging) dragFraction else visualFractionState.floatValue).coerceIn(0f, 1f)
    val energySquared = activeFraction * activeFraction
    val glowTarget = when {
        isDragging -> 1.08f + 0.36f * activeFraction
        else -> 0.50f + 0.45f * energySquared
    }

    val plasmaColor = remember(colors) {
        if (colors.isDark) Color(0xFFEC4899) else Color(0xFFDB2777)
    }
    val novaGoldColor = remember(colors) {
        if (colors.isDark) Color(0xFFF59E0B) else Color(0xFFD97706)
    }

    val levelToneColor by animateColorAsState(
        targetValue = when (effort) {
            EffortLevel.LOW -> colors.textSecondary
            EffortLevel.MEDIUM -> colors.accentPrismBlue
            EffortLevel.HIGH -> if (colors.isDark) colors.accentSecondary else colors.accentPrimary
            EffortLevel.XHIGH -> plasmaColor
            EffortLevel.MAX -> if (colors.isDark) Color(0xFFFBBF24) else plasmaColor
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "effort_level_tone",
    )

    val trackRenderer = remember {
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createAgslRendererOrNull()
        } else {
            null
        }
        agsl ?: CanvasNebulaTrackRenderer
    }

    LaunchedEffect(effort, isDragging, reducedMotion, effectiveEfforts) {
        val target = effortToFraction(effort, effectiveEfforts)
        targetFractionState.floatValue = target
        if (reducedMotion) {
            visualFractionState.floatValue = target
            trailFractionState.floatValue = target
            glowState.floatValue = glowTarget
            dragScaleState.floatValue = 1f
            dragExpandState.floatValue = 0f
            dragVelocityState.floatValue = 0f
            calloutLiftState.floatValue = 0f
        }
    }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (isActive) {
            val now = withFrameNanos { it }
            if (lastFrameNanos != 0L) {
                val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                twinkleTimeSec += dt
                val currentActive = if (isDragging) {
                    visualFractionState.floatValue = dragFraction
                    dragFraction
                } else {
                    val target = targetFractionState.floatValue
                    val curr = visualFractionState.floatValue
                    val next = if (abs(target - curr) > 0.0008f) {
                        curr + (target - curr) * (1f - exp(-dt * 20f))
                    } else {
                        target
                    }
                    visualFractionState.floatValue = next
                    next
                }
                val currTrail = trailFractionState.floatValue
                trailFractionState.floatValue = if (abs(currentActive - currTrail) > 0.0008f) {
                    currTrail + (currentActive - currTrail) * (1f - exp(-dt * 11f))
                } else {
                    currentActive
                }
                val gTarget = if (isDragging) {
                    1.08f + 0.36f * currentActive
                } else {
                    0.50f + 0.45f * (currentActive * currentActive)
                }
                glowState.floatValue += (gTarget - glowState.floatValue) * (1f - exp(-dt * 12f))
                val sTarget = if (isDragging) 1.16f + 0.18f * currentActive else 1f
                dragScaleState.floatValue += (sTarget - dragScaleState.floatValue) * (1f - exp(-dt * 18f))

                val expandTarget = if (isDragging) 1f else 0f
                dragExpandState.floatValue += (expandTarget - dragExpandState.floatValue) * (1f - exp(-dt * 16f))
                val calloutTarget = if (isDragging) 1f else 0f
                calloutLiftState.floatValue += (calloutTarget - calloutLiftState.floatValue) * (1f - exp(-dt * 20f))
                val velDecay = if (isDragging) exp(-dt * 8f) else exp(-dt * 14f)
                dragVelocityState.floatValue *= velDecay
                if (abs(dragVelocityState.floatValue) < 0.002f) {
                    dragVelocityState.floatValue = 0f
                }
            }
            lastFrameNanos = now
        }
    }

    val thumbSizeDp = if (compact) 21.dp else 25.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val trackHeightDp = if (compact) 11.dp else 13.dp

    fun triggerShockwave(intensity: Float, anchorFrac: Float) {
        if (latestReducedMotion) return
        burstIntensity = intensity.coerceIn(0.22f, 1f)
        burstAnchorFrac = anchorFrac.coerceIn(0f, 1f)
        burstStartTimeSec = twinkleTimeSec
    }

    fun selectEffortStep(newEffort: EffortLevel, anchorFrac: Float, triggerHaptic: Boolean) {
        val prevEffort = latestEffort
        if (newEffort != prevEffort) {
            val intensity = effortToFraction(newEffort, latestEfforts)
            if (triggerHaptic) {
                val hapticType = if (newEffort.stepIndex >= EffortLevel.XHIGH.stepIndex) {
                    HapticFeedbackType.LongPress
                } else {
                    HapticFeedbackType.TextHandleMove
                }
                haptic.performHapticFeedback(hapticType)
            }
            if (newEffort.stepIndex > prevEffort.stepIndex || intensity >= 0.45f) {
                triggerShockwave(intensity.coerceAtLeast(0.36f), anchorFrac)
            } else {
                triggerShockwave(0.28f, anchorFrac)
            }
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
            val badgeBg by animateColorAsState(
                targetValue = when (effort) {
                    EffortLevel.LOW -> colors.surfaceSubtle
                    EffortLevel.MEDIUM -> colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.22f else 0.13f)
                    EffortLevel.HIGH -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.30f else 0.16f)
                    EffortLevel.XHIGH -> plasmaColor.copy(alpha = if (colors.isDark) 0.30f else 0.16f)
                    EffortLevel.MAX -> lerp(plasmaColor, novaGoldColor, 0.35f).copy(
                        alpha = if (colors.isDark) 0.36f else 0.20f,
                    )
                },
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "effort_level_badge_bg",
            )
            val badgePopScale by animateFloatAsState(
                targetValue = when {
                    reducedMotion -> 1f
                    effort == EffortLevel.MAX -> 1.09f
                    effort == EffortLevel.XHIGH -> 1.05f
                    effort == EffortLevel.HIGH -> 1.02f
                    else -> 1f
                },
                animationSpec = AgxMotion.ondaSpring(),
                label = "effort_badge_pop_scale",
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
                    modifier = Modifier.graphicsLayer {
                        scaleX = badgePopScale
                        scaleY = badgePopScale
                    },
                    containerColor = badgeBg,
                    borderColor = levelToneColor.copy(
                        alpha = if (effort.stepIndex >= EffortLevel.XHIGH.stepIndex) 0.72f else 0.45f,
                    ),
                ) {
                    AnimatedContent(
                        targetState = effort,
                        transitionSpec = {
                            if (reducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                (fadeIn(AgxMotion.snappySpring()) +
                                    slideInVertically(AgxMotion.snappySpring()) { it / 2 } +
                                    scaleIn(AgxMotion.ondaSpring(), initialScale = 0.84f)) togetherWith
                                    (fadeOut(AgxMotion.snappySpring()) +
                                        slideOutVertically(AgxMotion.snappySpring()) { -it / 2 } +
                                        scaleOut(AgxMotion.snappySpring(), targetScale = 0.84f))
                            }
                        },
                        label = "effort_dynamic_word",
                    ) { current ->
                        Text(
                            text = current.label,
                            style = AgxTextStyles.badge,
                            fontWeight = if (current.stepIndex >= EffortLevel.HIGH.stepIndex) {
                                FontWeight.Bold
                            } else {
                                FontWeight.SemiBold
                            },
                            color = levelToneColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(AgxSpacing.xxs))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                .onSizeChanged { size -> trackWidthPx = size.width }
                .pointerInput(enabled, trackWidthPx, effectiveEfforts) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectTapGestures { offset ->
                        val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                        val fraction = ((offset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                        val targetEffort = fractionToEffort(fraction, latestEfforts)
                        val snapped = effortToFraction(targetEffort, latestEfforts)
                        targetFractionState.floatValue = snapped
                        selectEffortStep(targetEffort, snapped, triggerHaptic = true)
                        latestOnEffortCommit?.invoke(targetEffort)
                        triggerShockwave(snapped.coerceAtLeast(0.32f), snapped)
                    }
                }
                .pointerInput(enabled, trackWidthPx, effectiveEfforts) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((startOffset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            dragFraction = fraction
                            visualFractionState.floatValue = fraction
                            targetFractionState.floatValue = fraction
                            dragVelocityState.floatValue = 0f
                            isDragging = true
                            latestOnDragStateChange?.invoke(true)
                            val targetEffort = fractionToEffort(fraction, latestEfforts)
                            selectEffortStep(targetEffort, fraction, triggerHaptic = true)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((change.position.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            val velSample = ((dragAmount / usable) * 26f).coerceIn(-3.5f, 3.5f)
                            dragVelocityState.floatValue = dragVelocityState.floatValue * 0.55f + velSample * 0.45f
                            dragFraction = fraction
                            visualFractionState.floatValue = fraction
                            targetFractionState.floatValue = fraction
                            val nextEffort = fractionToEffort(fraction, latestEfforts)
                            selectEffortStep(nextEffort, fraction, triggerHaptic = true)
                        },
                        onDragEnd = {
                            val releaseFraction = dragFraction
                            val settledEffort = fractionToEffort(releaseFraction, latestEfforts)
                            val snappedFraction = effortToFraction(settledEffort, latestEfforts)
                            visualFractionState.floatValue = releaseFraction
                            targetFractionState.floatValue = snappedFraction
                            isDragging = false
                            latestOnDragStateChange?.invoke(false)
                            if (settledEffort != latestEffort) {
                                latestOnEffortChange(settledEffort)
                            }
                            latestOnEffortCommit?.invoke(settledEffort)
                            triggerShockwave(snappedFraction.coerceAtLeast(0.35f), snappedFraction)
                        },
                        onDragCancel = {
                            val releaseFraction = dragFraction
                            val fallbackEffort = fractionToEffort(releaseFraction, latestEfforts)
                            val snappedFraction = effortToFraction(fallbackEffort, latestEfforts)
                            visualFractionState.floatValue = releaseFraction
                            targetFractionState.floatValue = snappedFraction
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
                    .height(trackHeightDp + 24.dp)
                    .graphicsLayer { clip = false },
            ) {
                val trackExpand = if (reducedMotion) 0f else dragExpandState.floatValue.coerceIn(0f, 1f)
                val trackH = trackHeightDp.toPx() + (3.2.dp.toPx() * trackExpand)
                val trackTop = (size.height - trackH) * 0.5f
                val centerY = size.height * 0.5f
                val radiusPx = (trackH * 0.5f).coerceAtLeast(0f)
                val cornerRadius = CornerRadius(radiusPx, radiusPx)
                val halfThumbPx = (thumbSizePx * 0.5f).coerceAtMost(size.width * 0.45f)
                val travelPx = (size.width - halfThumbPx * 2f).coerceAtLeast(1f)
                val thumbCenterX = halfThumbPx + travelPx * activeFraction
                val fillEndX = (thumbCenterX + halfThumbPx * activeFraction).coerceIn(trackH, size.width)
                val visualFill = (fillEndX / size.width.coerceAtLeast(1f)).coerceIn(0.06f, 1f)
                val currentGlow = if (reducedMotion) glowTarget else glowState.floatValue
                val highEnergy = ((activeFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)
                val maxEnergy = ((activeFraction - 0.72f) / 0.28f).coerceIn(0f, 1f)
                val baseEnergyColor = lerp(colors.accentPrismBlue, plasmaColor, activeFraction)
                val energyColor = lerp(baseEnergyColor, novaGoldColor, maxEnergy * 0.28f)

                if (currentGlow > 0.05f && activeFraction > 0.08f) {
                    val glowWidth = fillEndX.coerceAtLeast(trackH)
                    val auraPad = (2.2f + 2.4f * highEnergy + 1.2f * maxEnergy + 1.4f * trackExpand).dp.toPx()
                    val auraAlpha = ((0.10f + 0.16f * activeFraction) * currentGlow).coerceIn(0f, 0.28f)
                    val auraBrush = Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.32f to energyColor.copy(alpha = auraAlpha * 0.55f),
                        0.50f to energyColor.copy(alpha = auraAlpha),
                        0.68f to energyColor.copy(alpha = auraAlpha * 0.55f),
                        1.00f to Color.Transparent,
                        startY = trackTop - auraPad,
                        endY = trackTop + trackH + auraPad,
                    )
                    drawRoundRect(
                        brush = auraBrush,
                        topLeft = Offset(0f, trackTop - auraPad),
                        size = Size(width = glowWidth, height = trackH + auraPad * 2f),
                        cornerRadius = CornerRadius(radiusPx + auraPad, radiusPx + auraPad),
                    )
                }

                if (highEnergy > 0.02f || isDragging) {
                    val haloEnergy = maxOf(highEnergy, if (isDragging) 0.52f else 0f)
                    val haloRadius = thumbSizePx * (0.68f + 0.26f * haloEnergy + 0.10f * maxEnergy)
                    val breath = if (reducedMotion) 1f else 0.88f + 0.12f * sin(twinkleTimeSec * 3.6f)
                    val haloColor = lerp(colors.accentPrimary, plasmaColor, haloEnergy)
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to haloColor.copy(alpha = (0.28f * haloEnergy * breath).coerceIn(0f, 0.34f)),
                            0.55f to haloColor.copy(alpha = (0.12f * haloEnergy * breath).coerceIn(0f, 0.16f)),
                            1.0f to Color.Transparent,
                            center = Offset(thumbCenterX, centerY),
                            radius = haloRadius,
                        ),
                        radius = haloRadius,
                        center = Offset(thumbCenterX, centerY),
                    )
                }

                drawRoundRect(
                    color = colors.surfaceSubtle,
                    topLeft = Offset(0f, trackTop),
                    size = Size(width = size.width, height = trackH),
                    cornerRadius = cornerRadius,
                )

                with(trackRenderer) {
                    drawTrack(
                        timeSec = twinkleTimeSec,
                        fillFraction = visualFill,
                        glow = currentGlow,
                        intensity = activeFraction,
                        trackTop = trackTop,
                        trackHeight = trackH,
                        colors = colors,
                        plasmaColor = plasmaColor,
                        novaColor = novaGoldColor,
                        cornerRadius = cornerRadius,
                    )
                }

                if (!reducedMotion) {
                    val trailX = halfThumbPx + travelPx * trailFractionState.floatValue.coerceIn(0f, 1f)
                    val speedBoost = abs(dragVelocityState.floatValue).coerceIn(0f, 3f)
                    val dirSign = when {
                        abs(dragVelocityState.floatValue) > 0.08f -> if (dragVelocityState.floatValue > 0f) 1f else -1f
                        thumbCenterX >= trailX -> 1f
                        else -> -1f
                    }
                    val velTailX = (thumbCenterX - dirSign * (speedBoost * 12.dp.toPx())).coerceIn(halfThumbPx, size.width - halfThumbPx)
                    val wakeEndX = if (dirSign >= 0f) minOf(trailX, velTailX) else maxOf(trailX, velTailX)
                    val wakeSpan = abs(thumbCenterX - wakeEndX)
                    if (wakeSpan > 2.dp.toPx()) {
                        val leftX = minOf(wakeEndX, thumbCenterX)
                        val rightX = maxOf(wakeEndX, thumbCenterX)
                        drawLine(
                            brush = Brush.horizontalGradient(
                                colors = if (thumbCenterX >= wakeEndX) {
                                    listOf(Color.Transparent, plasmaColor.copy(alpha = 0.78f), Color.White.copy(alpha = 0.94f))
                                } else {
                                    listOf(Color.White.copy(alpha = 0.94f), plasmaColor.copy(alpha = 0.78f), Color.Transparent)
                                },
                                startX = leftX,
                                endX = rightX,
                            ),
                            start = Offset(leftX, centerY),
                            end = Offset(rightX, centerY),
                            strokeWidth = (trackH * 0.44f).coerceAtLeast(3.dp.toPx()),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                if (activeFraction > 0.16f) {
                    val highlightW = (fillEndX - radiusPx).coerceAtLeast(0f)
                    if (highlightW > 4f) {
                        drawLine(
                            color = Color.White.copy(alpha = (0.18f + 0.26f * activeFraction).coerceIn(0f, 0.48f)),
                            start = Offset(radiusPx * 0.6f, trackTop + 1.5.dp.toPx()),
                            end = Offset(highlightW, trackTop + 1.5.dp.toPx()),
                            strokeWidth = (1f + 0.4f * highEnergy).dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                val stepCount = effectiveEfforts.size
                val maxStopIndex = (stepCount - 1).coerceAtLeast(1)
                for (index in 0 until stepCount) {
                    val stopFrac = if (stepCount <= 1) 1f else index.toFloat() / maxStopIndex.toFloat()
                    val stepX = halfThumbPx + travelPx * stopFrac
                    val isFilled = stopFrac <= activeFraction + 0.01f
                    val dotRadius = (1.6f + 0.9f * stopFrac + 0.3f * trackExpand).dp.toPx()
                    drawCircle(
                        color = if (isFilled) {
                            colors.nebulaStar.copy(alpha = 0.72f + 0.28f * stopFrac)
                        } else {
                            colors.borderHairline
                        },
                        radius = dotRadius,
                        center = Offset(stepX, centerY),
                    )
                }

                if (!reducedMotion && (activeFraction >= 0.24f || isDragging)) {
                    val sparkCount = when {
                        activeFraction >= 0.86f -> 8
                        activeFraction >= 0.62f -> 6
                        activeFraction >= 0.40f -> 4
                        else -> 2
                    }
                    val orbitBase = (thumbSizePx * 0.54f) + (4.5.dp.toPx() * highEnergy)
                    val dragBoost = 1f + 0.22f * trackExpand
                    for (idx in 0 until sparkCount) {
                        val angle = twinkleTimeSec * (2.0f + 1.4f * highEnergy) + idx * ((2f * PI.toFloat()) / sparkCount)
                        val wobble = 0.78f + 0.26f * sin(twinkleTimeSec * 3.8f + idx * 1.3f)
                        val twinkle = 0.54f + 0.46f * sin(twinkleTimeSec * 5.2f + idx * 2.1f)
                        val sx = (thumbCenterX + cos(angle) * orbitBase * wobble * dragBoost)
                            .coerceIn(3.dp.toPx(), size.width - 3.dp.toPx())
                        val sy = centerY + sin(angle) * (trackH * 0.82f) * wobble * dragBoost
                        val sparkColor = when {
                            idx % 3 == 0 && maxEnergy > 0.1f -> Color(0xFFFDE68A)
                            idx % 2 == 0 -> plasmaColor
                            else -> if (colors.isDark) Color.White else colors.accentPrimary
                        }
                        val sparkRadius = (1.8f + 1.9f * highEnergy + if (idx % 2 == 0) 0.7f else 0f).dp.toPx() * dragBoost
                        drawFourPointStar(
                            center = Offset(sx, sy),
                            radius = sparkRadius,
                            color = sparkColor.copy(alpha = ((0.48f + 0.48f * highEnergy) * twinkle).coerceIn(0.18f, 0.96f)),
                            rotationRad = twinkleTimeSec * 1.4f + idx,
                        )
                    }
                }

                val elapsedBurst = twinkleTimeSec - burstStartTimeSec
                if (!reducedMotion && elapsedBurst in 0f..BURST_DURATION_SEC) {
                    val rawP = (elapsedBurst / BURST_DURATION_SEC).coerceIn(0f, 1f)
                    val pulse = 1f - (1f - rawP) * (1f - rawP)
                    val anchorX = halfThumbPx + travelPx * burstAnchorFrac
                    val intensity = burstIntensity
                    val burstScale = 0.88f + 0.96f * intensity
                    val ringRadius = (thumbSizePx * 0.5f) * (1f + pulse * burstScale)
                    val innerRingRadius = (thumbSizePx * 0.42f) * (1f + pulse * burstScale * 0.62f)
                    val pulseColor = lerp(colors.accentPrismBlue, plasmaColor, intensity)
                    drawCircle(
                        color = pulseColor.copy(alpha = (1f - pulse) * (0.50f + 0.40f * intensity)),
                        radius = ringRadius,
                        center = Offset(anchorX, centerY),
                        style = Stroke(width = (2.4.dp.toPx() * (1f - pulse * 0.55f)).coerceAtLeast(0.8f)),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = (1f - pulse) * 0.52f * intensity),
                        radius = innerRingRadius,
                        center = Offset(anchorX, centerY),
                        style = Stroke(width = (1.4.dp.toPx() * (1f - pulse * 0.5f)).coerceAtLeast(0.6f)),
                    )
                    val rayCount = when {
                        intensity >= 0.80f -> 10
                        intensity >= 0.45f -> 6
                        else -> 4
                    }
                    val innerRayR = ringRadius * 0.68f
                    val outerRayR = ringRadius * (1.16f + 0.28f * intensity)
                    for (r in 0 until rayCount) {
                        val theta = r * ((2f * PI.toFloat()) / rayCount) + pulse * 0.48f
                        val rayColor = if (r % 2 == 0 && intensity >= 0.72f) Color(0xFFFDE68A) else pulseColor
                        drawLine(
                            color = rayColor.copy(alpha = (1f - pulse) * 0.82f),
                            start = Offset(
                                x = anchorX + cos(theta) * innerRayR,
                                y = centerY + sin(theta) * innerRayR,
                            ),
                            end = Offset(
                                x = anchorX + cos(theta) * outerRayR,
                                y = centerY + sin(theta) * outerRayR,
                            ),
                            strokeWidth = (1.8.dp.toPx() * (1f - pulse * 0.5f)).coerceAtLeast(0.7f),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }

            val highEnergy = ((activeFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)
            val maxEnergy = ((activeFraction - 0.72f) / 0.28f).coerceIn(0f, 1f)
            val thumbGlowColor = lerp(
                lerp(colors.accentPrismBlue, plasmaColor, activeFraction),
                novaGoldColor,
                maxEnergy * 0.28f,
            )
            val thumbBorderColor = lerp(colors.accentPrimary, plasmaColor, (activeFraction - 0.25f).coerceIn(0f, 1f))
            val currentThumbScale = if (reducedMotion) 1f else dragScaleState.floatValue
            val velStretch = if (reducedMotion) 0f else (abs(dragVelocityState.floatValue) * 0.042f).coerceIn(0f, 0.14f)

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
                        scaleX = currentThumbScale * (1f + velStretch)
                        scaleY = currentThumbScale * (1f - velStretch * 0.42f)
                        shadowElevation = ((if (isDragging) 14f else 5f) + 10f * highEnergy + 4f * maxEnergy).dp.toPx()
                        shape = CircleShape
                        clip = false
                        ambientShadowColor = thumbGlowColor
                        spotShadowColor = thumbGlowColor
                    }
                    .size(thumbSizeDp)
                    .background(color = colors.nebulaStar, shape = CircleShape)
                    .border(
                        width = (if (compact) 2.2f else 2.6f + 0.5f * highEnergy).dp,
                        color = thumbBorderColor,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(((if (compact) 6.5f else 8f) + 3.5f * activeFraction).dp)
                        .background(color = thumbGlowColor, shape = CircleShape),
                )
            }

            val calloutLift = calloutLiftState.floatValue
            if (!reducedMotion && calloutLift > 0.01f && trackWidthPx > 0) {
                val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .onSizeChanged { calloutWidthPx = it.width }
                        .offset {
                            val travelPx = (trackWidthPx - thumbSizePx).coerceAtLeast(0f)
                            val thumbCenter = thumbSizePx * 0.5f + travelPx * activeFraction
                            val maxX = (trackWidthPx - calloutWidthPx).coerceAtLeast(0)
                            val xPx = (thumbCenter - calloutWidthPx * 0.5f).roundToInt().coerceIn(0, maxX)
                            val baseY = -26.dp.roundToPx()
                            IntOffset(x = xPx, y = baseY)
                        }
                        .graphicsLayer {
                            val p = calloutLift.coerceIn(0f, 1f)
                            alpha = p
                            val s = 0.84f + 0.16f * p
                            scaleX = s
                            scaleY = s
                            translationY = (1f - p) * 10.dp.toPx()
                            shadowElevation = 8.dp.toPx()
                            ambientShadowColor = thumbGlowColor.copy(alpha = 0.5f)
                            spotShadowColor = thumbGlowColor.copy(alpha = 0.5f)
                            shape = pillShape
                            clip = true
                        }
                        .background(colors.surfaceGlassElevated)
                        .border(
                            width = 1.dp,
                            color = levelToneColor.copy(alpha = 0.55f),
                            shape = pillShape,
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(levelToneColor),
                    )
                    Text(
                        text = effort.label,
                        style = AgxTextStyles.badge.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = levelToneColor,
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 1.dp),
                content = {
                    effectiveEfforts.forEach { stepEffort ->
                        val isStepActive = stepEffort == effort
                        val stepTextColor by animateColorAsState(
                            targetValue = if (isStepActive) levelToneColor else colors.textMuted,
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
                                .defaultMinSize(minHeight = 28.dp)
                                .clip(RoundedCornerShape(AgxRadius.xs))
                                .clickable(
                                    enabled = enabled,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.RadioButton,
                                ) {
                                    val snapped = effortToFraction(stepEffort, latestEfforts)
                                    targetFractionState.floatValue = snapped
                                    selectEffortStep(stepEffort, snapped, triggerHaptic = true)
                                    latestOnEffortCommit?.invoke(stepEffort)
                                    triggerShockwave(snapped.coerceAtLeast(0.32f), snapped)
                                }
                                .padding(horizontal = 1.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = labelText,
                                style = AgxTextStyles.badge.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (isStepActive) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = stepTextColor,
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
