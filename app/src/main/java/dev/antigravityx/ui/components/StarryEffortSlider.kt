package dev.antigravityx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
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
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

private const val MAX_EFFORT_STEP = 4
private const val PREVIEW_DURATION_NANOS = 1_200_000_000L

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
    baseCol += float3(0.05, 0.03, 0.09) * wave;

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
        starMask = clamp((core + glint * 0.35) * twinkle, 0.0, 1.0);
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
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val latestEffort by rememberUpdatedState(effort)
    val latestOnEffortChange by rememberUpdatedState(onEffortChange)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)

    var isDragging by remember { mutableStateOf(false) }
    var isPreviewActive by remember(animateOnMount) { mutableStateOf(animateOnMount) }
    var twinkleTimeSec by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val thumbFraction = remember { Animatable(effortToFraction(effort)) }
    val thumbScale = rememberPressScaleState(
        pressed = isDragging,
        reducedMotion = reducedMotion,
        pressedScale = 1.12f,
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
    LaunchedEffect(effort, isDragging, reducedMotion) {
        if (!isDragging) {
            val target = effortToFraction(effort)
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

    // Strict 0fps idle freeze: frame loop runs ONLY while dragging or during a brief mount preview.
    LaunchedEffect(isDragging, isPreviewActive, reducedMotion) {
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
                twinkleTimeSec = (twinkleTimeSec + dt) % (PI.toFloat() * 20f)
                if (!isDragging && isPreviewActive && (now - firstFrameNanos) >= PREVIEW_DURATION_NANOS) {
                    isPreviewActive = false
                }
            }
        }
    }

    val thumbSizeDp = 24.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val trackHeightDp = 12.dp
    val trackCornerRadiusDp = 6.dp.coerceAtLeast(0.dp)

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
            OpticalPill(
                containerColor = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.12f),
                borderColor = colors.accentPrimary.copy(alpha = 0.45f),
            ) {
                Text(
                    text = effort.label,
                    style = AgxTextStyles.badge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(AgxSpacing.xs))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                .onSizeChanged { size -> trackWidthPx = size.width }
                .pointerInput(enabled, trackWidthPx) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectTapGestures { offset ->
                        val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                        val fraction = ((offset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                        val targetEffort = fractionToEffort(fraction)
                        selectEffort(targetEffort, triggerHaptic = true)
                        scope.launch {
                            val snapped = effortToFraction(targetEffort)
                            if (latestReducedMotion) {
                                thumbFraction.snapTo(snapped)
                            } else {
                                thumbFraction.animateTo(snapped, AgxMotion.snappySpring())
                            }
                        }
                    }
                }
                .pointerInput(enabled, trackWidthPx) {
                    if (!enabled || trackWidthPx <= 0) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((startOffset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            scope.launch { thumbFraction.snapTo(fraction) }
                            selectEffort(fractionToEffort(fraction), triggerHaptic = true)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((change.position.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            scope.launch { thumbFraction.snapTo(fraction) }
                            selectEffort(fractionToEffort(fraction), triggerHaptic = true)
                        },
                        onDragEnd = {
                            isDragging = false
                            val settled = effortToFraction(latestEffort)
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
                            val settled = effortToFraction(latestEffort)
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
                        colors = colors,
                        cornerRadius = cornerRadius,
                    )
                }

                // Subtle discrete notch markers along the 5 effort steps
                val stepCount = EffortLevel.entries.size
                for (index in 0 until stepCount) {
                    val stepX = (size.width * (index.toFloat() / MAX_EFFORT_STEP.toFloat()))
                        .coerceIn(radiusPx, (size.width - radiusPx).coerceAtLeast(radiusPx))
                    val isFilled = index.toFloat() / MAX_EFFORT_STEP.toFloat() <= activeFill + 0.01f
                    drawCircle(
                        color = if (isFilled) {
                            colors.nebulaStar.copy(alpha = 0.72f)
                        } else {
                            colors.borderHairline
                        },
                        radius = 2.dp.toPx(),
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
                        shadowElevation = 6.dp.toPx()
                        shape = CircleShape
                        clip = false
                        ambientShadowColor = colors.accentPrimary
                        spotShadowColor = colors.accentPrimary
                    }
                    .size(thumbSizeDp)
                    .background(color = colors.nebulaStar, shape = CircleShape)
                    .border(
                        width = 2.5.dp,
                        color = colors.accentPrimary,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(color = colors.accentSecondary, shape = CircleShape),
                )
            }
        }

        // Tappable discrete stop labels (compact, zero overflow at 375dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EffortLevel.entries.forEach { level ->
                val selected = level == effort
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = AgxSpacing.minTapTarget,
                            minHeight = AgxSpacing.minTapTarget,
                        )
                        .clickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null,
                        ) {
                            selectEffort(level, triggerHaptic = true)
                        }
                        .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.xs),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = level.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) {
                            if (colors.isDark) colors.accentSecondary else colors.accentPrimary
                        } else {
                            colors.textMuted
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private interface NebulaTrackRenderer {
    fun DrawScope.drawTrack(
        timeSec: Float,
        fillFraction: Float,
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
        colors: AgxColors,
        cornerRadius: CornerRadius,
    ) {
        shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("iTime", timeSec)
        shader.setFloatUniform("iFill", fillFraction.coerceIn(0f, 1f))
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

        NebulaStarSeeds.forEach { seed ->
            val starX = size.width * seed.xFraction
            if (starX <= activeWidth - 2.dp.toPx()) {
                val twinkle = 0.45f + 0.55f * ((sin(timeSec * seed.speed + seed.phase) + 1f) * 0.5f)
                val starY = size.height * seed.yFraction
                val radiusPx = seed.radiusDp.dp.toPx()
                drawCircle(
                    color = colors.nebulaStar.copy(alpha = (twinkle * 0.92f).coerceIn(0.15f, 1f)),
                    radius = radiusPx,
                    center = Offset(starX, starY),
                )
                drawCircle(
                    color = colors.nebulaStar.copy(alpha = (twinkle * 0.28f).coerceIn(0.05f, 0.4f)),
                    radius = radiusPx * 2.1f,
                    center = Offset(starX, starY),
                )
            }
        }
    }
}

private fun effortToFraction(effort: EffortLevel): Float =
    (effort.stepIndex.toFloat() / MAX_EFFORT_STEP.toFloat()).coerceIn(0f, 1f)

private fun fractionToEffort(fraction: Float): EffortLevel {
    val step = (fraction.coerceIn(0f, 1f) * MAX_EFFORT_STEP).roundToInt()
    return EffortLevel.fromStepIndex(step)
}
