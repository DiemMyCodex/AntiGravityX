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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private data class StarSeed(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val phase: Float,
    val speed: Float,
    val minIntensity: Float,
    val isFlare: Boolean = false,
)

private val NebulaStarSeeds: List<StarSeed> = listOf(
    StarSeed(0.06f, 0.34f, 1.1f, 0.2f, 2.3f, 0.0f),
    StarSeed(0.13f, 0.70f, 1.3f, 1.4f, 3.1f, 0.15f),
    StarSeed(0.20f, 0.30f, 1.5f, 2.5f, 2.9f, 0.10f),
    StarSeed(0.27f, 0.68f, 1.2f, 3.6f, 3.6f, 0.25f),
    StarSeed(0.35f, 0.26f, 1.6f, 0.8f, 3.0f, 0.20f, isFlare = true),
    StarSeed(0.42f, 0.66f, 1.3f, 4.1f, 3.4f, 0.30f),
    StarSeed(0.49f, 0.32f, 1.8f, 1.9f, 3.8f, 0.35f, isFlare = true),
    StarSeed(0.56f, 0.72f, 1.4f, 5.0f, 4.1f, 0.42f),
    StarSeed(0.63f, 0.28f, 1.8f, 2.8f, 4.4f, 0.48f, isFlare = true),
    StarSeed(0.70f, 0.65f, 1.6f, 0.5f, 4.6f, 0.52f),
    StarSeed(0.77f, 0.34f, 2.0f, 3.9f, 5.0f, 0.58f, isFlare = true),
    StarSeed(0.84f, 0.68f, 1.8f, 1.1f, 5.4f, 0.66f, isFlare = true),
    StarSeed(0.90f, 0.30f, 2.2f, 4.5f, 5.8f, 0.72f, isFlare = true),
    StarSeed(0.96f, 0.58f, 2.3f, 2.1f, 6.2f, 0.80f, isFlare = true),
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
uniform float4 iNova;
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

    // Rich deep cosmic spectrum: cool slate/indigo -> royal violet -> neon magenta -> subtle gold tip
    float3 gradA = mix(iStart.rgb, iMid.rgb, smoothstep(0.0, 0.48, t));
    float3 baseCol = mix(gradA, iEnd.rgb, smoothstep(0.38, 0.86, t));
    float highPower = smoothstep(0.40, 0.85, iIntensity);
    float maxPower = smoothstep(0.78, 1.0, iIntensity);

    baseCol = mix(baseCol, iPlasma.rgb, highPower * smoothstep(0.42, 0.96, t) * 0.72);
    baseCol = mix(baseCol, iNova.rgb, maxPower * smoothstep(0.82, 1.0, t) * 0.42);

    // Subtle dark nebula depth band along edges so stars & aurora ribbons pop without clipping yellow
    float verticalDepth = 1.0 - 0.24 * pow(abs(uv.y - 0.5) * 2.0, 1.8);
    baseCol *= verticalDepth;

    // Continuous counter-flowing aurora ribbons escalating smoothly from Low -> Max
    float waveSpeedA = 1.6 + iIntensity * 3.0;
    float waveSpeedB = 1.2 + iIntensity * 2.4;
    float waveA = 0.5 + 0.5 * sin(uv.x * (8.0 + iIntensity * 7.0) - iTime * waveSpeedA + uv.y * 3.2);
    float waveB = 0.5 + 0.5 * sin(uv.x * (13.0 + iIntensity * 8.0) + iTime * waveSpeedB - uv.y * 2.4);
    float ribbon = smoothstep(0.42, 0.96, waveA * 0.62 + waveB * 0.38);
    float3 ribbonTint = mix(iMid.rgb, mix(iPlasma.rgb, iNova.rgb, maxPower * 0.45), highPower);
    baseCol += ribbonTint * ribbon * (0.08 + 0.22 * highPower + 0.12 * maxPower) * (0.60 + 0.40 * iGlow);

    // Smooth travelling light pulse across the filled bar
    float surgePos = fract(iTime * (0.38 + 0.62 * iIntensity)) * max(iFill, 0.12);
    float surge = exp(-pow((uv.x - surgePos) / max(0.06 + 0.05 * iIntensity, 0.05), 2.0));
    baseCol += mix(iEnd.rgb, iPlasma.rgb, highPower) * surge * (0.10 + 0.28 * highPower) * clamp(iGlow, 0.3, 1.15);

    // Focused luminous hotspot right behind the thumb tip (never over-brightening the whole track)
    float tipDist = max(iFill - uv.x, 0.0);
    float tipGlow = exp(-pow(tipDist / 0.11, 2.0)) * (0.16 + 0.32 * iIntensity);
    baseCol += mix(iPlasma.rgb, iNova.rgb, maxPower * 0.55) * tipGlow;

    // Prevent blown-out white/yellow clipping
    baseCol = clamp(baseCol, float3(0.0), float3(0.92));

    // Crisp 4-point twinkling starfield & cross glints
    float2 grid = float2(14.0 + floor(iIntensity * 12.0), 3.0);
    float2 cell = floor(uv * grid);
    float2 local = fract(uv * grid) - 0.5;
    float rnd = hash21(cell);

    float starMask = 0.0;
    float threshold = mix(0.70, 0.14, iIntensity);
    if (rnd > threshold) {
        float2 jitter = (float2(hash21(cell + 7.1), hash21(cell + 19.3)) - 0.5) * 0.40;
        float2 d = local - jitter;
        float dist = length(d);
        float core = smoothstep(0.22, 0.02, dist);
        float glint = smoothstep(0.11, 0.0, abs(d.x)) * smoothstep(0.42, 0.0, abs(d.y))
                    + smoothstep(0.11, 0.0, abs(d.y)) * smoothstep(0.42, 0.0, abs(d.x));
        float twinkle = 0.38 + 0.62 * sin(iTime * (2.2 + rnd * (2.6 + 3.4 * iIntensity)) + rnd * 6.28318);
        float boost = (0.50 + 0.68 * iIntensity + 0.25 * maxPower) * (0.80 + 0.25 * iGlow);
        starMask = clamp((core + glint * (0.35 + 0.65 * iIntensity)) * twinkle * boost, 0.0, 1.0);
    }

    float activeEdge = 1.0 - smoothstep(max(iFill - 0.014, 0.0), min(iFill + 0.014, 1.0), uv.x);
    float3 finalCol = mix(baseCol, iStar.rgb, starMask * 0.96);
    return half4(half3(finalCol * activeEdge), half(activeEdge));
}
"""

/**
 * Obsidian-Prism nebula reasoning effort slider (Low..Max) with continuously alive cosmic aurora
 * & orbiting thumb sparkles while the picker sheet is open (0fps once unmounted or under reduced
 * motion), clean gradient halo glow (zero flat box), single-spring tap/drag motion (zero stutter),
 * and escalating step-crossing supernova shockwaves + radial sparks.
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
    var dragFraction by remember {
        mutableFloatStateOf(effortToFraction(effort, effectiveEfforts))
    }
    var twinkleTimeSec by remember { mutableFloatStateOf(if (animateOnMount) 0.35f else 0f) }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val thumbFraction = remember { Animatable(effortToFraction(effort, effectiveEfforts)) }
    val commitPulse = remember { Animatable(0f) }
    var lastBurstIntensity by remember { mutableFloatStateOf(0.5f) }

    // Single non-racing visual fraction: direct synchronous tracking while dragging,
    // single smooth ondaSpring animation when idle or tapped.
    val activeFraction = (if (isDragging) dragFraction else thumbFraction.value).coerceIn(0f, 1f)
    val energySquared = activeFraction * activeFraction
    val dragScaleBonus = 1.12f + (0.16f * activeFraction)
    val thumbScale = rememberPressScaleState(
        pressed = isDragging,
        reducedMotion = reducedMotion,
        pressedScale = dragScaleBonus,
    )
    val glowIntensity by animateFloatAsState(
        targetValue = when {
            isDragging -> 0.95f + 0.35f * activeFraction
            else -> 0.45f + 0.45f * energySquared
        },
        animationSpec = AgxMotion.gentleSpec(reducedMotion),
        label = "starry_track_glow",
    )

    val plasmaColor = remember(colors) {
        if (colors.isDark) Color(0xFFEC4899) else Color(0xFFDB2777)
    }
    val novaGoldColor = remember(colors) {
        if (colors.isDark) Color(0xFFF59E0B) else Color(0xFFD97706)
    }

    val trackRenderer = remember {
        val agsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            createAgslRendererOrNull()
        } else {
            null
        }
        agsl ?: CanvasNebulaTrackRenderer
    }

    // Sole owner of Animatable transitions so tap/commit never launches competing springs.
    LaunchedEffect(effort, isDragging, reducedMotion, effectiveEfforts) {
        if (!isDragging) {
            val target = effortToFraction(effort, effectiveEfforts)
            if (reducedMotion) {
                thumbFraction.snapTo(target)
            } else if (abs(thumbFraction.value - target) > 0.001f) {
                thumbFraction.animateTo(
                    targetValue = target,
                    animationSpec = AgxMotion.ondaSpring(),
                )
            }
        }
    }

    // Continuously animate nebula aurora & sparkles while this picker slider is mounted
    // (automatically stops & drops to 0fps when the bottom sheet closes or reducedMotion is on).
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (isActive) {
            val now = withFrameNanos { it }
            if (lastFrameNanos != 0L) {
                val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                twinkleTimeSec += dt
            }
            lastFrameNanos = now
        }
    }

    val thumbSizeDp = if (compact) 21.dp else 25.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val trackHeightDp = if (compact) 12.dp else 14.dp
    val trackCornerRadiusDp = (trackHeightDp * 0.5f).coerceAtLeast(0.dp)

    fun triggerCommitPulse(intensity: Float) {
        if (latestReducedMotion) return
        lastBurstIntensity = intensity.coerceIn(0.15f, 1f)
        scope.launch {
            commitPulse.snapTo(0f)
            commitPulse.animateTo(1f, AgxMotion.gentleSpring())
            commitPulse.snapTo(0f)
        }
    }

    fun selectEffort(newEffort: EffortLevel, triggerHaptic: Boolean) {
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
            if (newEffort.stepIndex > prevEffort.stepIndex && intensity >= 0.45f) {
                triggerCommitPulse(intensity)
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
                    EffortLevel.XHIGH -> plasmaColor
                    EffortLevel.MAX -> if (colors.isDark) Color(0xFFFBBF24) else plasmaColor
                },
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                label = "effort_level_tone",
            )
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
                        selectEffort(targetEffort, triggerHaptic = true)
                        latestOnEffortCommit?.invoke(targetEffort)
                        if (!latestReducedMotion) {
                            triggerCommitPulse(snapped)
                        }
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
                            val targetEffort = fractionToEffort(fraction, latestEfforts)
                            selectEffort(targetEffort, triggerHaptic = true)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val fraction = ((change.position.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                            dragFraction = fraction
                            selectEffort(fractionToEffort(fraction, latestEfforts), triggerHaptic = true)
                        },
                        onDragEnd = {
                            val settledEffort = latestEffort
                            val releaseFraction = dragFraction
                            latestOnEffortCommit?.invoke(settledEffort)
                            triggerCommitPulse(effortToFraction(settledEffort, latestEfforts))
                            scope.launch {
                                thumbFraction.snapTo(releaseFraction)
                                isDragging = false
                            }
                        },
                        onDragCancel = {
                            val releaseFraction = dragFraction
                            scope.launch {
                                thumbFraction.snapTo(releaseFraction)
                                isDragging = false
                            }
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Escalating Starry Nebula + Soft Gradient Halo Track (zero hard flat glow box)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = thumbSizeDp * 0.5f)
                    .height(trackHeightDp + 22.dp),
            ) {
                val trackH = trackHeightDp.toPx()
                val trackTop = (size.height - trackH) * 0.5f
                val centerY = size.height * 0.5f
                val radiusPx = trackCornerRadiusDp.toPx().coerceAtLeast(0f)
                val cornerRadius = CornerRadius(radiusPx, radiusPx)
                val visualFill = activeFraction.coerceAtLeast(0.06f)
                val currentGlow = glowIntensity
                val highEnergy = ((activeFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)
                val maxEnergy = ((activeFraction - 0.72f) / 0.28f).coerceIn(0f, 1f)
                val baseEnergyColor = lerp(colors.accentPrismBlue, plasmaColor, activeFraction)
                val energyColor = lerp(baseEnergyColor, novaGoldColor, maxEnergy * 0.28f)
                val thumbCenterX = size.width * activeFraction

                // Feathered vertical aura beneath active fill (smoothly fades to Transparent at edges)
                if (currentGlow > 0.05f && activeFraction > 0.10f) {
                    val glowWidth = (size.width * visualFill).coerceAtLeast(trackH)
                    val auraPad = (4f + 7f * highEnergy + 3f * maxEnergy).dp.toPx()
                    val auraAlpha = ((0.14f + 0.24f * activeFraction) * currentGlow).coerceIn(0f, 0.36f)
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

                // Soft radial halo around the thumb on High -> Max
                if (highEnergy > 0.02f) {
                    val haloRadius = (thumbSizePx * (0.95f + 0.55f * highEnergy + 0.25f * maxEnergy))
                    val breath = if (reducedMotion) 1f else 0.88f + 0.12f * sin(twinkleTimeSec * 3.4f)
                    val haloColor = lerp(colors.accentPrimary, plasmaColor, highEnergy)
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to haloColor.copy(alpha = (0.34f * highEnergy * breath).coerceIn(0f, 0.42f)),
                            0.55f to haloColor.copy(alpha = (0.14f * highEnergy * breath).coerceIn(0f, 0.20f)),
                            1.0f to Color.Transparent,
                            center = Offset(thumbCenterX, centerY),
                            radius = haloRadius,
                        ),
                        radius = haloRadius,
                        center = Offset(thumbCenterX, centerY),
                    )
                }

                // Inactive optical track base
                drawRoundRect(
                    color = colors.surfaceSubtle,
                    topLeft = Offset(0f, trackTop),
                    size = Size(width = size.width, height = trackH),
                    cornerRadius = cornerRadius,
                )

                // Active nebula/plasma fill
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

                // Subtle specular top rim along filled bar
                if (activeFraction > 0.20f) {
                    val highlightW = (size.width * visualFill - radiusPx).coerceAtLeast(0f)
                    if (highlightW > 4f) {
                        drawLine(
                            color = Color.White.copy(alpha = (0.18f + 0.24f * activeFraction).coerceIn(0f, 0.45f)),
                            start = Offset(radiusPx * 0.6f, trackTop + 1.5.dp.toPx()),
                            end = Offset(highlightW, trackTop + 1.5.dp.toPx()),
                            strokeWidth = (1f + 0.4f * highEnergy).dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Discrete crystal stops
                val stepCount = effectiveEfforts.size
                val maxStopIndex = (stepCount - 1).coerceAtLeast(1)
                for (index in 0 until stepCount) {
                    val stopFrac = if (stepCount <= 1) 1f else index.toFloat() / maxStopIndex.toFloat()
                    val stepX = (size.width * stopFrac)
                        .coerceIn(radiusPx, (size.width - radiusPx).coerceAtLeast(radiusPx))
                    val isFilled = stopFrac <= activeFraction + 0.01f
                    val dotRadius = (1.5f + 0.9f * stopFrac).dp.toPx()
                    drawCircle(
                        color = if (isFilled) {
                            colors.nebulaStar.copy(alpha = 0.65f + 0.35f * stopFrac)
                        } else {
                            colors.borderHairline
                        },
                        radius = dotRadius,
                        center = Offset(stepX, centerY),
                    )
                }

                // Continuous orbiting 4-point sparkles around thumb tip when High / XHigh / Max is active
                if (!reducedMotion && activeFraction >= 0.44f) {
                    val sparkCount = when {
                        activeFraction >= 0.88f -> 8
                        activeFraction >= 0.65f -> 6
                        else -> 3
                    }
                    val orbitBase = (thumbSizePx * 0.58f) + (5.5.dp.toPx() * highEnergy)
                    val dragBoost = if (isDragging) 1.22f else 1f
                    for (idx in 0 until sparkCount) {
                        val angle = twinkleTimeSec * (1.8f + 1.3f * highEnergy) + idx * ((2f * PI.toFloat()) / sparkCount)
                        val wobble = 0.78f + 0.28f * sin(twinkleTimeSec * 3.6f + idx * 1.3f)
                        val twinkle = 0.52f + 0.48f * sin(twinkleTimeSec * 5.0f + idx * 2.1f)
                        val sx = thumbCenterX + cos(angle) * orbitBase * wobble * dragBoost
                        val sy = centerY + sin(angle) * (trackH * 0.78f) * wobble * dragBoost
                        val sparkColor = when {
                            idx % 3 == 0 && maxEnergy > 0.1f -> Color(0xFFFDE68A)
                            idx % 2 == 0 -> plasmaColor
                            else -> if (colors.isDark) Color.White else colors.accentPrimary
                        }
                        val sparkRadius = (1.9f + 2.0f * highEnergy + if (idx % 2 == 0) 0.8f else 0f).dp.toPx() * dragBoost
                        drawFourPointStar(
                            center = Offset(sx, sy),
                            radius = sparkRadius,
                            color = sparkColor.copy(alpha = ((0.45f + 0.48f * highEnergy) * twinkle).coerceIn(0.15f, 0.96f)),
                        )
                    }
                }

                // Escalating dual-ring supernova shockwave + radial sparks on tap/step-up/commit
                val pulse = commitPulse.value
                if (pulse in 0.01f..0.99f) {
                    val intensity = lastBurstIntensity
                    val burstScale = 0.85f + 0.90f * intensity
                    val ringRadius = (thumbSizePx * 0.5f) * (1f + pulse * burstScale)
                    val pulseColor = lerp(colors.accentPrismBlue, plasmaColor, intensity)
                    drawCircle(
                        color = pulseColor.copy(alpha = (1f - pulse) * (0.45f + 0.38f * intensity)),
                        radius = ringRadius,
                        center = Offset(thumbCenterX, centerY),
                        style = Stroke(width = (2.2.dp.toPx() * (1f - pulse * 0.55f)).coerceAtLeast(0.8f)),
                    )
                    if (intensity >= 0.48f) {
                        val rayCount = if (intensity >= 0.80f) 10 else 6
                        val innerRayR = ringRadius * 0.72f
                        val outerRayR = ringRadius * (1.14f + 0.24f * intensity)
                        for (r in 0 until rayCount) {
                            val theta = r * ((2f * PI.toFloat()) / rayCount) + pulse * 0.45f
                            val rayColor = if (r % 2 == 0 && intensity >= 0.78f) Color(0xFFFDE68A) else pulseColor
                            drawLine(
                                color = rayColor.copy(alpha = (1f - pulse) * 0.78f),
                                start = Offset(
                                    x = thumbCenterX + cos(theta) * innerRayR,
                                    y = centerY + sin(theta) * innerRayR,
                                ),
                                end = Offset(
                                    x = thumbCenterX + cos(theta) * outerRayR,
                                    y = centerY + sin(theta) * outerRayR,
                                ),
                                strokeWidth = (1.7.dp.toPx() * (1f - pulse * 0.5f)).coerceAtLeast(0.7f),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }

            // Escalating damped-spring GPU thumb
            val highEnergy = ((activeFraction - 0.35f) / 0.65f).coerceIn(0f, 1f)
            val maxEnergy = ((activeFraction - 0.72f) / 0.28f).coerceIn(0f, 1f)
            val thumbGlowColor = lerp(
                lerp(colors.accentPrismBlue, plasmaColor, activeFraction),
                novaGoldColor,
                maxEnergy * 0.28f,
            )
            val thumbBorderColor = lerp(colors.accentPrimary, plasmaColor, (activeFraction - 0.25f).coerceIn(0f, 1f))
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
                        val scale = thumbScale.value
                        scaleX = scale
                        scaleY = scale
                        shadowElevation = ((if (isDragging) 12f else 5f) + 10f * highEnergy + 4f * maxEnergy).dp.toPx()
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
        }
    }
}

private fun DrawScope.drawFourPointStar(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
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
        novaColor: Color,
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
        novaColor: Color,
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
            "iNova",
            novaColor.red,
            novaColor.green,
            novaColor.blue,
            novaColor.alpha,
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
        novaColor: Color,
        cornerRadius: CornerRadius,
    ) {
        val activeWidth = (size.width * fillFraction.coerceIn(0f, 1f)).coerceAtLeast(trackHeight)
        val maxPower = ((intensity - 0.76f) / 0.24f).coerceIn(0f, 1f)
        val endCol = lerp(
            lerp(colors.nebulaTrackEnd, plasmaColor, (intensity - 0.35f).coerceIn(0f, 1f)),
            novaColor,
            maxPower * 0.30f,
        )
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

        val glowBoost = (0.70f + 0.72f * intensity) * (0.75f + 0.25f * glow.coerceIn(0f, 1.5f))
        NebulaStarSeeds.forEach { seed ->
            if (intensity + 0.14f < seed.minIntensity) return@forEach
            val starX = size.width * seed.xFraction
            if (starX <= activeWidth - 2.dp.toPx()) {
                val twinkle = 0.42f + 0.58f * ((sin(timeSec * seed.speed + seed.phase) + 1f) * 0.5f)
                val starY = trackTop + trackHeight * seed.yFraction
                val radiusPx = seed.radiusDp.dp.toPx() * (0.90f + 0.48f * intensity)
                val tint = if (seed.isFlare && maxPower > 0.25f) {
                    lerp(colors.nebulaStar, novaColor, 0.28f)
                } else {
                    colors.nebulaStar
                }
                if (seed.isFlare && intensity >= 0.48f) {
                    drawFourPointStar(
                        center = Offset(starX, starY),
                        radius = radiusPx * (1.65f + 0.75f * intensity),
                        color = tint.copy(alpha = (twinkle * 0.92f * glowBoost).coerceIn(0.22f, 1f)),
                    )
                } else {
                    drawCircle(
                        color = tint.copy(alpha = (twinkle * 0.90f * glowBoost).coerceIn(0.20f, 1f)),
                        radius = radiusPx,
                        center = Offset(starX, starY),
                    )
                }
                drawCircle(
                    color = tint.copy(alpha = (twinkle * 0.30f * glowBoost).coerceIn(0.08f, 0.55f)),
                    radius = radiusPx * (2.0f + 0.7f * intensity),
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
