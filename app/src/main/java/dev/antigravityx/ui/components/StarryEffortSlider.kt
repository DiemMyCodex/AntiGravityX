package dev.antigravityx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
)

private val NebulaStarSeeds: List<StarSeed> = listOf(
    StarSeed(0.06f, 0.30f, 1.3f, 0.2f, 2.3f),
    StarSeed(0.14f, 0.72f, 1.0f, 1.4f, 3.1f),
    StarSeed(0.22f, 0.35f, 1.5f, 2.5f, 2.7f),
    StarSeed(0.31f, 0.68f, 1.1f, 3.6f, 3.4f),
    StarSeed(0.39f, 0.26f, 1.4f, 0.8f, 2.5f),
    StarSeed(0.47f, 0.62f, 1.0f, 4.1f, 3.0f),
    StarSeed(0.56f, 0.34f, 1.6f, 1.9f, 2.6f),
    StarSeed(0.65f, 0.74f, 1.1f, 5.0f, 3.2f),
    StarSeed(0.73f, 0.28f, 1.4f, 2.8f, 2.9f),
    StarSeed(0.82f, 0.64f, 1.2f, 0.5f, 3.5f),
    StarSeed(0.90f, 0.38f, 1.5f, 3.9f, 2.4f),
    StarSeed(0.96f, 0.66f, 1.0f, 1.1f, 3.1f),
)

private const val NEBULA_TRACK_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iFill;
uniform float iGlow;
uniform float4 iStart;
uniform float4 iMid;
uniform float4 iEnd;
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

    float3 gradA = mix(iStart.rgb, iMid.rgb, smoothstep(0.0, 0.55, t));
    float3 baseCol = mix(gradA, iEnd.rgb, smoothstep(0.45, 1.0, t));

    float wave = 0.5 + 0.5 * sin(uv.x * 10.0 - iTime * 2.2 + uv.y * 3.0);
    baseCol += float3(0.05, 0.03, 0.09) * wave * (0.75 + 0.5 * iGlow);

    float edgeGlow = smoothstep(max(iFill - 0.16, 0.0), max(iFill, 0.001), uv.x) * iGlow * 0.22;
    baseCol += iEnd.rgb * edgeGlow;

    float2 grid = float2(14.0, 3.0);
    float2 cell = floor(uv * grid);
    float2 local = fract(uv * grid) - 0.5;
    float rnd = hash21(cell);

    float starMask = 0.0;
    if (rnd > 0.32) {
        float2 jitter = (float2(hash21(cell + 7.1), hash21(cell + 19.3)) - 0.5) * 0.45;
        float2 d = local - jitter;
        float dist = length(d);
        float core = smoothstep(0.20, 0.02, dist);
        float glint = smoothstep(0.16, 0.0, abs(d.x)) * smoothstep(0.32, 0.0, abs(d.y))
                    + smoothstep(0.16, 0.0, abs(d.y)) * smoothstep(0.32, 0.0, abs(d.x));
        float twinkle = 0.52 + 0.48 * sin(iTime * (2.4 + rnd * 2.6) + rnd * 6.28318);
        float boost = 0.78 + 0.32 * iGlow;
        starMask = clamp((core + glint * 0.35) * twinkle * boost, 0.0, 1.0);
    }

    float activeEdge = 1.0 - smoothstep(max(iFill - 0.015, 0.0), min(iFill + 0.015, 1.0), uv.x);
    float3 finalCol = mix(baseCol, iStar.rgb, starMask * 0.90);
    return half4(half3(finalCol * activeEdge), half(activeEdge));
}
"""

/**
 * Obsidian-Prism-inspired purple nebula reasoning effort slider (Low..Max).
 * Uses AGSL RuntimeShader on Android 13+ (API 33+) with Compose Canvas fallback
 * on API 31-32, damped-spring thumb motion via graphicsLayer/offset, haptic ticks
 * per stop, >=48dp touch targets, and strict 0fps freeze when idle or reduced-motion.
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
    val thumbScale = rememberPressScaleState(
        pressed = isDragging,
        reducedMotion = reducedMotion,
        pressedScale = 1.14f,
    )
    val glowIntensity by animateFloatAsState(
        targetValue = when {
            isDragging -> 1f
            isPreviewActive -> 0.72f
            else -> 0.28f
        },
        animationSpec = AgxMotion.gentleSpec(reducedMotion),
        label = "starry_track_glow",
    )

    val trackRenderer = remember {
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createAgslRendererOrNull()
        } else {
            null
        }
        agsl ?: CanvasNebulaTrackRenderer
    }

    // Sync thumb to external effort changes with damped spring when not dragging.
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

    // Trigger brief nebula shimmer on mount or tap, settling back to strict 0fps idle.
    LaunchedEffect(shimmerPulseCount, reducedMotion) {
        if (reducedMotion || shimmerPulseCount <= 0) {
            isPreviewActive = false
        } else {
            isPreviewActive = true
        }
    }

    // Strict 0fps idle freeze: frame loop runs ONLY while dragging or during brief preview pulse.
    // Phase accumulates monotonically without modulo wraps so stars never jump mid-twinkle.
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
    val trackHeightDp = if (compact) 10.dp else 12.dp
    val trackCornerRadiusDp = (trackHeightDp * 0.5f).coerceAtLeast(0.dp)

    fun selectEffort(newEffort: EffortLevel, triggerHaptic: Boolean) {
        if (newEffort != latestEffort) {
            if (triggerHaptic) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
        if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Reasoning Effort",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val badgeFill by animateColorAsState(
                    targetValue = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.12f),
                    animationSpec = AgxMotion.snappySpec(reducedMotion),
                    label = "effort_badge_fill",
                )
                val badgeText by animateColorAsState(
                    targetValue = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    animationSpec = AgxMotion.snappySpec(reducedMotion),
                    label = "effort_badge_text",
                )
                OpticalPill(
                    containerColor = badgeFill,
                    borderColor = colors.accentPrimary.copy(alpha = 0.45f),
                ) {
                    Text(
                        text = effort.label,
                        style = AgxTextStyles.badge,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeText,
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.height(AgxSpacing.xs))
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
                        }
                        scope.launch {
                            val snapped = effortToFraction(targetEffort, latestEfforts)
                            if (latestReducedMotion) {
                                thumbFraction.snapTo(snapped)
                            } else {
                                thumbFraction.animateTo(snapped, AgxMotion.snappySpring())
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
                            scope.launch {
                                if (latestReducedMotion) {
                                    thumbFraction.snapTo(settled)
                                } else {
                                    thumbFraction.animateTo(settled, AgxMotion.standardSpring())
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
            // Starry nebula track
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = thumbSizeDp * 0.5f)
                    .height(trackHeightDp),
            ) {
                val radiusPx = trackCornerRadiusDp.toPx().coerceAtLeast(0f)
                val cornerRadius = CornerRadius(radiusPx, radiusPx)
                val activeFill = thumbFraction.value.coerceIn(0f, 1f)
                val visualFill = activeFill.coerceAtLeast(0.06f)
                val currentGlow = glowIntensity

                // Soft track aura behind active fill
                if (currentGlow > 0.05f) {
                    val glowWidth = (size.width * visualFill).coerceAtLeast(size.height)
                    val glowPad = 2.dp.toPx()
                    drawRoundRect(
                        color = colors.accentPrimary.copy(alpha = (0.14f * currentGlow).coerceIn(0f, 0.22f)),
                        topLeft = Offset(0f, -glowPad),
                        size = Size(width = glowWidth, height = size.height + glowPad * 2f),
                        cornerRadius = CornerRadius(radiusPx + glowPad, radiusPx + glowPad),
                    )
                }

                // Inactive optical track base
                drawRoundRect(
                    color = colors.surfaceSubtle,
                    size = size,
                    cornerRadius = cornerRadius,
                )

                // Active nebula fill (AGSL on API 33+, Canvas gradient + drawCircle stars on API 31-32)
                with(trackRenderer) {
                    drawTrack(
                        timeSec = twinkleTimeSec,
                        fillFraction = visualFill,
                        glow = currentGlow,
                        colors = colors,
                        cornerRadius = cornerRadius,
                    )
                }

                // Subtle discrete notch markers along the supported effort stops
                val stepCount = effectiveEfforts.size
                val maxStopIndex = (stepCount - 1).coerceAtLeast(1)
                for (index in 0 until stepCount) {
                    val stopFrac = if (stepCount <= 1) 1f else index.toFloat() / maxStopIndex.toFloat()
                    val stepX = (size.width * stopFrac)
                        .coerceIn(radiusPx, (size.width - radiusPx).coerceAtLeast(radiusPx))
                    val isFilled = stopFrac <= activeFill + 0.01f
                    drawCircle(
                        color = if (isFilled) {
                            colors.nebulaStar.copy(alpha = 0.72f)
                        } else {
                            colors.borderHairline
                        },
                        radius = if (compact) 1.75.dp.toPx() else 2.dp.toPx(),
                        center = Offset(stepX, size.height * 0.5f),
                    )
                }
            }

            // Damped-spring GPU-only thumb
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
                        shadowElevation = (if (isDragging) 10.dp else 6.dp).toPx()
                        shape = CircleShape
                        clip = false
                        ambientShadowColor = colors.accentPrimary
                        spotShadowColor = colors.accentPrimary
                    }
                    .size(thumbSizeDp)
                    .background(color = colors.nebulaStar, shape = CircleShape)
                    .border(
                        width = if (compact) 2.dp else 2.5.dp,
                        color = colors.accentPrimary,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (compact) 6.dp else 8.dp)
                        .background(color = colors.accentSecondary, shape = CircleShape),
                )
            }
        }

        // Tappable discrete stop labels (compact, zero overflow at 375dp)
        if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                effectiveEfforts.forEach { level ->
                    val selected = level == effort
                    val interactionSource = remember { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val labelScale = rememberPressScaleState(
                        pressed = pressed,
                        reducedMotion = reducedMotion,
                        pressedScale = 0.93f,
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (selected) {
                            if (colors.isDark) colors.accentSecondary else colors.accentPrimary
                        } else {
                            colors.textMuted
                        },
                        animationSpec = AgxMotion.snappySpec(reducedMotion),
                        label = "effort_stop_label_color",
                    )

                    Box(
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = AgxSpacing.minTapTarget,
                                minHeight = AgxSpacing.minTapTarget,
                            )
                            .graphicsLayer {
                                scaleX = labelScale.value
                                scaleY = labelScale.value
                            }
                            .clickable(
                                enabled = enabled,
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.RadioButton,
                            ) {
                                selectEffort(level, triggerHaptic = true)
                                latestOnEffortCommit?.invoke(level)
                                if (!latestReducedMotion) {
                                    shimmerPulseCount += 1
                                }
                            }
                            .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.xs),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = level.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = labelColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private interface NebulaTrackRenderer {
    fun DrawScope.drawTrack(
        timeSec: Float,
        fillFraction: Float,
        glow: Float,
        colors: AgxColors,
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
        colors: AgxColors,
        cornerRadius: CornerRadius,
    ) {
        shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("iTime", timeSec)
        shader.setFloatUniform("iFill", fillFraction.coerceIn(0f, 1f))
        shader.setFloatUniform("iGlow", glow.coerceIn(0f, 1f))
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
            "iStar",
            colors.nebulaStar.red,
            colors.nebulaStar.green,
            colors.nebulaStar.blue,
            colors.nebulaStar.alpha,
        )
        drawRoundRect(
            brush = ShaderBrush(shader),
            size = size,
            cornerRadius = cornerRadius,
        )
    }
}

private object CanvasNebulaTrackRenderer : NebulaTrackRenderer {
    override fun DrawScope.drawTrack(
        timeSec: Float,
        fillFraction: Float,
        glow: Float,
        colors: AgxColors,
        cornerRadius: CornerRadius,
    ) {
        val activeWidth = (size.width * fillFraction.coerceIn(0f, 1f)).coerceAtLeast(size.height)
        val gradient = Brush.horizontalGradient(
            colors = listOf(
                colors.nebulaTrackStart,
                colors.nebulaTrackMid,
                colors.nebulaTrackEnd,
            ),
            startX = 0f,
            endX = size.width.coerceAtLeast(1f),
        )

        drawRoundRect(
            brush = gradient,
            size = Size(width = activeWidth.coerceAtMost(size.width), height = size.height),
            cornerRadius = cornerRadius,
        )

        val glowBoost = 0.80f + 0.25f * glow.coerceIn(0f, 1f)
        NebulaStarSeeds.forEach { seed ->
            val starX = size.width * seed.xFraction
            if (starX <= activeWidth - 2.dp.toPx()) {
                val twinkle = 0.45f + 0.55f * ((sin(timeSec * seed.speed + seed.phase) + 1f) * 0.5f)
                val starY = size.height * seed.yFraction
                val radiusPx = seed.radiusDp.dp.toPx()
                drawCircle(
                    color = colors.nebulaStar.copy(alpha = (twinkle * 0.90f * glowBoost).coerceIn(0.15f, 1f)),
                    radius = radiusPx,
                    center = Offset(starX, starY),
                )
                drawCircle(
                    color = colors.nebulaStar.copy(alpha = (twinkle * 0.28f * glowBoost).coerceIn(0.05f, 0.45f)),
                    radius = radiusPx * 2.1f,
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
