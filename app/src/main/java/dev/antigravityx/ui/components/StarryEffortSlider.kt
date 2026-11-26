package dev.antigravityx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

private const val PREVIEW_DURATION_NANOS = 1_100_000_000L

private data class StarSeed(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val phase: Float,
    val speed: Float,
    val minIntensity: Float,
)

private val NebulaStarSeeds: List<StarSeed> = listOf(
    StarSeed(0.05f, 0.30f, 1.1f, 0.2f, 2.3f, 0.0f),
    StarSeed(0.11f, 0.72f, 1.3f, 1.4f, 3.1f, 0.2f),
    StarSeed(0.18f, 0.34f, 1.4f, 2.5f, 2.7f, 0.0f),
    StarSeed(0.25f, 0.66f, 1.0f, 3.6f, 3.4f, 0.35f),
    StarSeed(0.32f, 0.26f, 1.5f, 0.8f, 2.5f, 0.0f),
    StarSeed(0.39f, 0.62f, 1.1f, 4.1f, 3.0f, 0.25f),
    StarSeed(0.46f, 0.34f, 1.6f, 1.9f, 2.6f, 0.0f),
    StarSeed(0.53f, 0.74f, 1.2f, 5.0f, 3.5f, 0.40f),
    StarSeed(0.60f, 0.28f, 1.5f, 2.8f, 2.9f, 0.15f),
    StarSeed(0.67f, 0.65f, 1.3f, 0.5f, 3.7f, 0.50f),
    StarSeed(0.74f, 0.36f, 1.7f, 3.9f, 2.4f, 0.25f),
    StarSeed(0.81f, 0.70f, 1.4f, 1.1f, 3.8f, 0.55f),
    StarSeed(0.88f, 0.30f, 1.8f, 4.5f, 3.2f, 0.65f),
    StarSeed(0.95f, 0.62f, 1.6f, 2.1f, 4.0f, 0.75f),
)

private const val NEBULA_TRACK_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iFill;
uniform float iGlow;
uniform float iIntensity;
uniform float4 iStart;
uniform float4 iMid;
uniform float4 iEnd;
uniform float4 iPlasma;
uniform float4 iStar;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

half4 main(float2 fragCoord) {
    float2 res = max(iResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / res;
    float t = clamp(uv.x, 0.0, 1.0);

    float3 gradA = mix(iStart.rgb, iMid.rgb, smoothstep(0.0, 0.50, t));
    float3 baseCol = mix(gradA, iEnd.rgb, smoothstep(0.42, 0.90, t));
    float highPower = smoothstep(0.48, 1.0, iIntensity);
    baseCol = mix(baseCol, iPlasma.rgb, highPower * smoothstep(0.55, 1.0, t) * 0.85);

    float waveSpeed = 2.0 + iIntensity * 2.8;
    float wave = 0.5 + 0.5 * sin(uv.x * (9.0 + iIntensity * 6.0) - iTime * waveSpeed + uv.y * 3.0);
    baseCol += float3(0.06, 0.04, 0.12) * wave * (0.55 + 0.85 * iGlow) * (0.5 + 0.8 * iIntensity);

    float edgeGlow = smoothstep(max(iFill - 0.18, 0.0), max(iFill, 0.001), uv.x) * (0.20 + 0.45 * iIntensity) * (0.5 + iGlow);
    baseCol += mix(iEnd.rgb, iPlasma.rgb, highPower) * edgeGlow;

    float2 grid = float2(12.0 + floor(iIntensity * 8.0), 3.0);
    float2 cell = floor(uv * grid);
    float2 local = fract(uv * grid) - 0.5;
    float rnd = hash21(cell);

    float starMask = 0.0;
    float threshold = mix(0.56, 0.16, iIntensity);
    if (rnd > threshold) {
        float2 jitter = (float2(hash21(cell + 7.1), hash21(cell + 19.3)) - 0.5) * 0.45;
        float2 d = local - jitter;
        float dist = length(d);
        float core = smoothstep(0.22, 0.02, dist);
        float glint = smoothstep(0.16, 0.0, abs(d.x)) * smoothstep(0.34, 0.0, abs(d.y))
                    + smoothstep(0.16, 0.0, abs(d.y)) * smoothstep(0.34, 0.0, abs(d.x));
        float twinkle = 0.52 + 0.48 * sin(iTime * (2.2 + rnd * (2.4 + 2.5 * iIntensity)) + rnd * 6.28318);
        float boost = (0.62 + 0.58 * iIntensity) * (0.78 + 0.35 * iGlow);
        starMask = clamp((core + glint * (0.28 + 0.42 * iIntensity)) * twinkle * boost, 0.0, 1.0);
    }

    float activeEdge = 1.0 - smoothstep(max(iFill - 0.015, 0.0), min(iFill + 0.015, 1.0), uv.x);
    float3 finalCol = mix(baseCol, iStar.rgb, starMask * 0.94);
    return half4(half3(finalCol * activeEdge), half(activeEdge));
}
"""

/**
 * Obsidian-Prism nebula reasoning effort slider (Low..Max) with escalating ChatGPT-inspired
 * visual energy as effort increases, 1 dynamic level word above the track (no clickable Low..Max
 * pills), AGSL RuntimeShader on API 33+ with Canvas fallback on API 31-32, shockwave commit pulse,
 * and strict 0fps freeze when idle or under reduced motion.
 */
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
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val effectiveEfforts = remember(supportedEfforts) {
        val cleaned = supportedEfforts.distinct().sortedBy { it.stepIndex }
        cleaned.ifEmpty { EffortLevel.entries }
    }

    val latestEffort by rememberUpdatedState(effort)
    val latestEfforts by rememberUpdatedState(effectiveEfforts)
    val latestOnEffortChange by rememberUpdatedState(onEffortChange)
    val latestOnEffortCommit by rememberUpdatedState(onEffortCommit)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)

    var isDragging by remember { mutableStateOf(false) }
    var shimmerPulseCount by remember(animateOnMount) {
        mutableIntStateOf(if (animateOnMount) 1 else 0)
    }
    var isPreviewActive by remember(animateOnMount) { mutableStateOf(animateOnMount) }
    var twinkleTimeSec by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val thumbFraction = remember { Animatable(effortToFraction(effort, effectiveEfforts)) }
    val commitPulse = remember { Animatable(0f) }

    val activeFraction = thumbFraction.value.coerceIn(0f, 1f)
    val dragScaleBonus = 1.12f + (0.14f * activeFraction)
    val thumbScale = rememberPressScaleState(
        pressed = isDragging,
        reducedMotion = reducedMotion,
        pressedScale = dragScaleBonus,
    )
    val glowIntensity by animateFloatAsState(
        targetValue = when {
            isDragging -> 0.85f + 0.35f * activeFraction
            isPreviewActive -> 0.65f + 0.25f * activeFraction
            else -> 0.22f + 0.32f * activeFraction
        },
        animationSpec = AgxMotion.gentleSpec(reducedMotion),
        label = "starry_track_glow",
    )

    val plasmaColor = remember(colors) {
        if (colors.isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
    }

    val trackRenderer = remember {
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createAgslRendererOrNull()
        } else {
            null
        }
        agsl ?: CanvasNebulaTrackRenderer
    }

    LaunchedEffect(effort, isDragging, reducedMotion, effectiveEfforts) {
        if (!isDragging) {
            val target = effortToFraction(effort, effectiveEfforts)
            if (reducedMotion) {
                thumbFraction.snapTo(target)
            } else {
                thumbFraction.animateTo(
                    targetValue = target,
                    animationSpec = AgxMotion.standardSpring(),
                )
            }
        }
    }

    LaunchedEffect(shimmerPulseCount, reducedMotion) {
        if (reducedMotion || shimmerPulseCount <= 0) {
            isPreviewActive = false
        } else {
            isPreviewActive = true
        }
    }

    // Strict 0fps idle freeze: frame loop runs ONLY while dragging or brief preview pulse.
    LaunchedEffect(isDragging, isPreviewActive, shimmerPulseCount, reducedMotion) {
        if (reducedMotion) {
            isPreviewActive = false
            return@LaunchedEffect
        }
        if (!isDragging && !isPreviewActive) {
            return@LaunchedEffect
        }
        var firstFrameNanos = 0L
        var lastFrameNanos = 0L
        while (isDragging || isPreviewActive) {
            val now = withFrameNanos { it }
            if (firstFrameNanos == 0L) {
                firstFrameNanos = now
                lastFrameNanos = now
            } else {
                val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastFrameNanos = now
                twinkleTimeSec += dt
                if (!isDragging && isPreviewActive && (now - firstFrameNanos) >= PREVIEW_DURATION_NANOS) {
                    isPreviewActive = false
                }
            }
        }
    }

    val thumbSizeDp = if (compact) 20.dp else 24.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val trackHeightDp = if (compact) 11.dp else 13.dp
    val trackCornerRadiusDp = (trackHeightDp * 0.5f).coerceAtLeast(0.dp)

    fun triggerCommitPulse() {
        if (latestReducedMotion) return
        scope.launch {
            commitPulse.snapTo(0f)
            commitPulse.animateTo(1f, AgxMotion.gentleSpring())
            commitPulse.snapTo(0f)
        }
    }

    fun selectEffort(newEffort: EffortLevel, triggerHaptic: Boolean) {
        if (newEffort != latestEffort) {
            if (triggerHaptic) {
                val hapticType = if (newEffort.stepIndex >= EffortLevel.XHIGH.stepIndex) {
                    HapticFeedbackType.LongPress
                } else {
                    HapticFeedbackType.TextHandleMove
                }
                haptic.performHapticFeedback(hapticType)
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
            val levelToneColor by animateColorAsState(
                targetValue = when (effort) {
                    EffortLevel.LOW -> colors.textSecondary
                    EffortLevel.MEDIUM -> colors.accentPrismBlue
                    EffortLevel.HIGH -> if (colors.isDark) colors.accentSecondary else colors.accentPrimary
                    EffortLevel.XHIGH, EffortLevel.MAX -> plasmaColor
                },
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "effort_level_tone",
            )
            val badgeBg by animateColorAsState(
                targetValue = when (effort) {
                    EffortLevel.LOW -> colors.surfaceSubtle
                    EffortLevel.MEDIUM -> colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.20f else 0.12f)
                    EffortLevel.HIGH -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.26f else 0.14f)
                    EffortLevel.XHIGH, EffortLevel.MAX -> plasmaColor.copy(alpha = if (colors.isDark) 0.28f else 0.15f)
                },
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "effort_level_badge_bg",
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
                    containerColor = badgeBg,
                    borderColor = levelToneColor.copy(alpha = 0.45f),
                    animateColors = false,
                ) {
                    AnimatedContent(
                        targetState = effort,
                        transitionSpec = {
                            if (reducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                (fadeIn(AgxMotion.snappySpring()) +
                                    slideInVertically(AgxMotion.snappySpring()) { it / 2 } +
                                    scaleIn(AgxMotion.ondaSpring(), initialScale = 0.88f)) togetherWith
                                    (fadeOut(AgxMotion.snappySpring()) +
                                        slideOutVertically(AgxMotion.snappySpring()) { -it / 2 } +
                                        scaleOut(AgxMotion.snappySpring(), targetScale = 0.88f))
                            }
                        },
                        label = "effort_dynamic_word",
                    ) { current ->
                        Text(
                            text = current.label,
                            style = AgxTextStyles.badge,
                            fontWeight = FontWeight.SemiBold,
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
                        selectEffort(targetEffort, triggerHaptic = true)
                        latestOnEffortCommit?.invoke(targetEffort)
                        if (!latestReducedMotion) {
                            shimmerPulseCount += 1
                            triggerCommitPulse()
                        }
                        scope.launch {
                            val snapped = effortToFraction(targetEffort, latestEfforts)
                            if (latestReducedMotion) {
                                thumbFraction.snapTo(snapped)
                            } else {
                                thumbFraction.animateTo(snapped, AgxMotion.ondaSpring())
                            }
                        }
                    }
                }
                .pointerInput(enabled, trackWidthPx, effectiveEfforts) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((startOffset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            val targetEffort = fractionToEffort(fraction, latestEfforts)
                            scope.launch {
                                if (!latestReducedMotion && abs(fraction - thumbFraction.value) > 0.08f) {
                                    thumbFraction.animateTo(fraction, AgxMotion.snappySpring())
                                } else {
                                    thumbFraction.snapTo(fraction)
                                }
                            }
                            selectEffort(targetEffort, triggerHaptic = true)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((change.position.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            scope.launch { thumbFraction.snapTo(fraction) }
                            selectEffort(fractionToEffort(fraction, latestEfforts), triggerHaptic = true)
                        },
                        onDragEnd = {
                            isDragging = false
                            val settledEffort = latestEffort
                            val settled = effortToFraction(settledEffort, latestEfforts)
                            latestOnEffortCommit?.invoke(settledEffort)
                            shimmerPulseCount += 1
                            triggerCommitPulse()
                            scope.launch {
                                if (latestReducedMotion) {
                                    thumbFraction.snapTo(settled)
                                } else {
                                    thumbFraction.animateTo(settled, AgxMotion.ondaSpring())
                                }
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            val settled = effortToFraction(latestEffort, latestEfforts)
                            scope.launch {
                                if (latestReducedMotion) {
                                    thumbFraction.snapTo(settled)
                                } else {
                                    thumbFraction.animateTo(settled, AgxMotion.standardSpring())
                                }
                            }
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Escalating Starry Nebula track
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = thumbSizeDp * 0.5f)
                    .height(trackHeightDp + 10.dp),
            ) {
                val trackH = trackHeightDp.toPx()
                val trackTop = (size.height - trackH) * 0.5f
                val radiusPx = trackCornerRadiusDp.toPx().coerceAtLeast(0f)
                val cornerRadius = CornerRadius(radiusPx, radiusPx)
                val visualFill = activeFraction.coerceAtLeast(0.06f)
                val currentGlow = glowIntensity
                val energyColor = lerp(colors.accentPrismBlue, plasmaColor, activeFraction)

                // Escalating outer track aura (Low subtle -> XHigh/Max radiant plasma)
                if (currentGlow > 0.05f) {
                    val glowWidth = (size.width * visualFill).coerceAtLeast(trackH)
                    val glowPad = (1.5f + 4.5f * activeFraction).dp.toPx()
                    drawRoundRect(
                        color = energyColor.copy(
                            alpha = ((0.10f + 0.18f * activeFraction) * currentGlow).coerceIn(0f, 0.34f),
                        ),
                        topLeft = Offset(0f, trackTop - glowPad),
                        size = Size(width = glowWidth, height = trackH + glowPad * 2f),
                        cornerRadius = CornerRadius(radiusPx + glowPad, radiusPx + glowPad),
                    )
                }

                // Inactive optical track base
                drawRoundRect(
                    color = colors.surfaceSubtle,
                    topLeft = Offset(0f, trackTop),
                    size = Size(width = size.width, height = trackH),
                    cornerRadius = cornerRadius,
                )

                // Active nebula fill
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
                        cornerRadius = cornerRadius,
                    )
                }

                // Subtle discrete notch crystals along supported effort stops
                val stepCount = effectiveEfforts.size
                val maxStopIndex = (stepCount - 1).coerceAtLeast(1)
                for (index in 0 until stepCount) {
                    val stopFrac = if (stepCount <= 1) 1f else index.toFloat() / maxStopIndex.toFloat()
                    val stepX = (size.width * stopFrac)
                        .coerceIn(radiusPx, (size.width - radiusPx).coerceAtLeast(radiusPx))
                    val isFilled = stopFrac <= activeFraction + 0.01f
                    drawCircle(
                        color = if (isFilled) {
                            colors.nebulaStar.copy(alpha = 0.55f + 0.40f * stopFrac)
                        } else {
                            colors.borderHairline
                        },
                        radius = (1.5f + 0.8f * stopFrac).dp.toPx(),
                        center = Offset(stepX, size.height * 0.5f),
                    )
                }

                // Brief shockwave halo ring on tap/release commit
                val pulse = commitPulse.value
                if (pulse in 0.01f..0.99f) {
                    val thumbCenterX = size.width * activeFraction
                    val ringRadius = (thumbSizePx * 0.5f) * (1f + pulse * (0.9f + 0.6f * activeFraction))
                    drawCircle(
                        color = energyColor.copy(alpha = (1f - pulse) * (0.38f + 0.32f * activeFraction)),
                        radius = ringRadius,
                        center = Offset(thumbCenterX, size.height * 0.5f),
                        style = Stroke(width = (2.dp.toPx() * (1f - pulse * 0.5f)).coerceAtLeast(0.8f)),
                    )
                }
            }

            // Escalating damped-spring GPU thumb
            val thumbGlowColor = lerp(colors.accentPrismBlue, plasmaColor, activeFraction)
            val thumbBorderColor = lerp(colors.accentPrimary, plasmaColor, (activeFraction - 0.35f).coerceIn(0f, 1f))
            Box(
                modifier = Modifier
                    .offset {
                        val travelPx = (trackWidthPx - thumbSizePx).coerceAtLeast(0f)
                        IntOffset(
                            x = (travelPx * thumbFraction.value.coerceIn(0f, 1f)).roundToInt(),
                            y = 0,
                        )
                    }
                    .graphicsLayer {
                        val scale = thumbScale.value
                        scaleX = scale
                        scaleY = scale
                        shadowElevation = ((if (isDragging) 10f else 5f) + 8f * activeFraction).dp.toPx()
                        shape = CircleShape
                        clip = false
                        ambientShadowColor = thumbGlowColor
                        spotShadowColor = thumbGlowColor
                    }
                    .size(thumbSizeDp)
                    .background(color = colors.nebulaStar, shape = CircleShape)
                    .border(
                        width = (if (compact) 2f else 2.4f).dp,
                        color = thumbBorderColor,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(((if (compact) 6f else 7.5f) + 3f * activeFraction).dp)
                        .background(color = thumbGlowColor, shape = CircleShape),
                )
            }
        }
    }
}

private interface NebulaTrackRenderer {
    fun DrawScope.drawTrack(
        timeSec: Float,
        fillFraction: Float,
        glow: Float,
        intensity: Float,
        trackTop: Float,
        trackHeight: Float,
        colors: AgxColors,
        plasmaColor: Color,
        cornerRadius: CornerRadius,
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createAgslRendererOrNull(): NebulaTrackRenderer? = runCatching {
    AgslNebulaTrackRenderer(RuntimeShader(NEBULA_TRACK_AGSL))
}.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslNebulaTrackRenderer(
    private val shader: RuntimeShader,
) : NebulaTrackRenderer {
    override fun DrawScope.drawTrack(
        timeSec: Float,
        fillFraction: Float,
        glow: Float,
        intensity: Float,
        trackTop: Float,
        trackHeight: Float,
        colors: AgxColors,
        plasmaColor: Color,
        cornerRadius: CornerRadius,
    ) {
        shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("iTime", timeSec)
        shader.setFloatUniform("iFill", fillFraction.coerceIn(0f, 1f))
        shader.setFloatUniform("iGlow", glow.coerceIn(0f, 1.5f))
        shader.setFloatUniform("iIntensity", intensity.coerceIn(0f, 1f))
        shader.setFloatUniform(
            "iStart",
            colors.nebulaTrackStart.red,
            colors.nebulaTrackStart.green,
            colors.nebulaTrackStart.blue,
            colors.nebulaTrackStart.alpha,
        )
        shader.setFloatUniform(
            "iMid",
            colors.nebulaTrackMid.red,
            colors.nebulaTrackMid.green,
            colors.nebulaTrackMid.blue,
            colors.nebulaTrackMid.alpha,
        )
        shader.setFloatUniform(
            "iEnd",
            colors.nebulaTrackEnd.red,
            colors.nebulaTrackEnd.green,
            colors.nebulaTrackEnd.blue,
            colors.nebulaTrackEnd.alpha,
        )
        shader.setFloatUniform(
            "iPlasma",
            plasmaColor.red,
            plasmaColor.green,
            plasmaColor.blue,
            plasmaColor.alpha,
        )
        shader.setFloatUniform(
            "iStar",
            colors.nebulaStar.red,
            colors.nebulaStar.green,
            colors.nebulaStar.blue,
            colors.nebulaStar.alpha,
        )
        drawRoundRect(
            brush = ShaderBrush(shader),
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackHeight),
            cornerRadius = cornerRadius,
        )
    }
}

private object CanvasNebulaTrackRenderer : NebulaTrackRenderer {
    override fun DrawScope.drawTrack(
        timeSec: Float,
        fillFraction: Float,
        glow: Float,
        intensity: Float,
        trackTop: Float,
        trackHeight: Float,
        colors: AgxColors,
        plasmaColor: Color,
        cornerRadius: CornerRadius,
    ) {
        val activeWidth = (size.width * fillFraction.coerceIn(0f, 1f)).coerceAtLeast(trackHeight)
        val endCol = lerp(colors.nebulaTrackEnd, plasmaColor, (intensity - 0.45f).coerceIn(0f, 1f))
        val gradient = Brush.horizontalGradient(
            colors = listOf(
                colors.nebulaTrackStart,
                colors.nebulaTrackMid,
                endCol,
            ),
            startX = 0f,
            endX = size.width.coerceAtLeast(1f),
        )

        drawRoundRect(
            brush = gradient,
            topLeft = Offset(0f, trackTop),
            size = Size(width = activeWidth.coerceAtMost(size.width), height = trackHeight),
            cornerRadius = cornerRadius,
        )

        val glowBoost = (0.65f + 0.60f * intensity) * (0.75f + 0.25f * glow.coerceIn(0f, 1.5f))
        NebulaStarSeeds.forEach { seed ->
            if (intensity + 0.12f < seed.minIntensity) return@forEach
            val starX = size.width * seed.xFraction
            if (starX <= activeWidth - 2.dp.toPx()) {
                val twinkle = 0.45f + 0.55f * ((sin(timeSec * seed.speed + seed.phase) + 1f) * 0.5f)
                val starY = trackTop + trackHeight * seed.yFraction
                val radiusPx = seed.radiusDp.dp.toPx() * (0.85f + 0.35f * intensity)
                drawCircle(
                    color = colors.nebulaStar.copy(alpha = (twinkle * 0.90f * glowBoost).coerceIn(0.18f, 1f)),
                    radius = radiusPx,
                    center = Offset(starX, starY),
                )
                drawCircle(
                    color = colors.nebulaStar.copy(alpha = (twinkle * 0.28f * glowBoost).coerceIn(0.06f, 0.55f)),
                    radius = radiusPx * (1.9f + 0.7f * intensity),
                    center = Offset(starX, starY),
                )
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
