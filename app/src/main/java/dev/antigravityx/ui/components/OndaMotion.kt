package dev.antigravityx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val TWO_PI: Float = (2.0 * PI).toFloat()

/**
 * Onda-inspired harmonic prism bar loader drawn on Canvas.
 * Smoothly animates wave amplitude to 0 on stop with continuous phase and settles
 * strictly to 0fps when idle or under reduced motion.
 */
@Composable
fun OndaWaveLoader(
    isActive: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 5,
    accentColor: Color = Color.Unspecified,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val count = barCount.coerceIn(1, 9)

    val amplitude = remember { Animatable(if (isActive) 1f else 0f) }
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isActive, reducedMotion) {
        val target = if (isActive) 1f else 0f
        if (reducedMotion) {
            if (amplitude.value != target) {
                amplitude.snapTo(target)
            }
        } else if (amplitude.value != target) {
            amplitude.animateTo(
                targetValue = target,
                animationSpec = AgxMotion.GentleFloat,
            )
        }
    }

    val needsFrameLoop by remember(isActive, reducedMotion) {
        derivedStateOf {
            !reducedMotion && (isActive || amplitude.value > 0.002f || amplitude.isRunning)
        }
    }

    LaunchedEffect(needsFrameLoop) {
        if (!needsFrameLoop) return@LaunchedEffect
        var lastNanos = 0L
        while (coroutineContext.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phaseState.floatValue = (phaseState.floatValue + dt * (TWO_PI / 1.28f)) % TWO_PI
                }
                lastNanos = frameNanos
            }
        }
    }

    val startColor = if (accentColor != Color.Unspecified) {
        accentColor.copy(alpha = 0.82f)
    } else {
        colors.nebulaTrackStart
    }
    val midColor = if (accentColor != Color.Unspecified) {
        accentColor
    } else {
        colors.nebulaTrackMid
    }
    val endColor = if (accentColor != Color.Unspecified) {
        accentColor.copy(alpha = 0.90f)
    } else {
        colors.nebulaTrackEnd
    }

    val defaultWidth = (count * 3 + (count - 1) * 3).dp

    Canvas(
        modifier = modifier.size(
            width = defaultWidth,
            height = 18.dp,
        ),
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas

        val totalSlots = count * 2 - 1
        val unitWidth = size.width / totalSlots.toFloat()
        val barWidth = unitWidth.coerceAtLeast(1.5f)
        val gap = unitWidth
        val corner = CornerRadius(barWidth * 0.5f, barWidth * 0.5f)
        val centerIndex = (count - 1) * 0.5f
        val maxSpan = centerIndex.coerceAtLeast(1f)
        val phase = phaseState.floatValue
        val amp = amplitude.value.coerceIn(0f, 1f)
        val restingFraction = 0.26f

        for (i in 0 until count) {
            val t = if (count <= 1) 0.5f else i.toFloat() / (count - 1).toFloat()
            val barColor = if (t <= 0.5f) {
                lerp(startColor, midColor, t * 2f)
            } else {
                lerp(midColor, endColor, (t - 0.5f) * 2f)
            }

            val centerWeight = 1f - 0.18f * (abs(i - centerIndex) / maxSpan)
            val heightFraction = if (reducedMotion) {
                if (isActive) {
                    (0.30f + 0.16f * centerWeight).coerceIn(0.24f, 0.48f)
                } else {
                    restingFraction
                }
            } else if (amp > 0.002f) {
                val stagger = i * 0.85f
                val primary = sin((phase - stagger).toDouble()).toFloat()
                val harmonic = 0.25f * sin((phase * 2f - stagger * 1.35f).toDouble()).toFloat()
                val normalized = (((primary + harmonic) / 1.25f) + 1f) * 0.5f
                val waveFraction = (0.24f + normalized * 0.72f * centerWeight).coerceIn(0.20f, 0.96f)
                (restingFraction + (waveFraction - restingFraction) * amp).coerceIn(0.20f, 0.96f)
            } else {
                restingFraction
            }

            val barHeight = (size.height * heightFraction).coerceAtLeast(barWidth)
            val left = i * (barWidth + gap)
            val top = (size.height - barHeight) * 0.5f
            val alphaFactor = if (reducedMotion) {
                if (isActive) 1f else 0.55f
            } else {
                0.55f + 0.45f * amp
            }

            drawRoundRect(
                color = barColor.copy(alpha = barColor.alpha * alphaFactor),
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = corner,
            )
        }
    }
}

/**
 * Soft concentric breathing glow ring around a crisp center dot.
 * Smoothly animates pulse amplitude to 0 on stop with continuous phase and
 * renders as a static 0fps dot when !isActive || reducedMotion.
 */
@Composable
fun OndaOrbitalPulse(
    isActive: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
        label = "onda_orbital_color",
    )

    val amplitude = remember { Animatable(if (isActive) 1f else 0f) }
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isActive, reducedMotion) {
        val target = if (isActive) 1f else 0f
        if (reducedMotion) {
            if (amplitude.value != target) {
                amplitude.snapTo(target)
            }
        } else if (amplitude.value != target) {
            amplitude.animateTo(
                targetValue = target,
                animationSpec = AgxMotion.GentleFloat,
            )
        }
    }

    val needsFrameLoop by remember(isActive, reducedMotion) {
        derivedStateOf {
            !reducedMotion && (isActive || amplitude.value > 0.002f || amplitude.isRunning)
        }
    }

    LaunchedEffect(needsFrameLoop) {
        if (!needsFrameLoop) return@LaunchedEffect
        var lastNanos = 0L
        while (coroutineContext.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phaseState.floatValue = (phaseState.floatValue + dt / 1.5f) % 1f
                }
                lastNanos = frameNanos
            }
        }
    }

    Canvas(
        modifier = modifier.defaultMinSize(
            minWidth = 14.dp,
            minHeight = 14.dp,
        ),
    ) {
        val minDim = size.minDimension
        if (minDim <= 0f) return@Canvas

        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val coreRadius = (minDim * 0.25f).coerceAtLeast(2.dp.toPx())
        val maxRingRadius = (minDim * 0.48f).coerceAtLeast(coreRadius + 1f)
        val drawColor = animatedColor
        val amp = amplitude.value.coerceIn(0f, 1f)

        if (!reducedMotion && amp > 0.002f) {
            val p = phaseState.floatValue
            val waveAlpha = sin(p.toDouble() * PI).toFloat().coerceIn(0f, 1f) * amp
            val outerRadius = coreRadius + (maxRingRadius - coreRadius) * p
            val innerBreath = 0.5f + 0.5f * sin(p.toDouble() * TWO_PI).toFloat()
            val innerRadius = coreRadius * (1f + (0.28f + 0.26f * innerBreath) * amp)

            drawCircle(
                color = drawColor.copy(alpha = 0.34f * waveAlpha),
                radius = outerRadius,
                center = center,
            )
            drawCircle(
                color = drawColor.copy(alpha = 0.22f * amp),
                radius = innerRadius.coerceAtMost(maxRingRadius),
                center = center,
            )
        } else if (isActive && reducedMotion) {
            // Reduced motion active cue: static subtle halo at 0fps.
            drawCircle(
                color = drawColor.copy(alpha = 0.22f),
                radius = (coreRadius * 1.45f).coerceAtMost(maxRingRadius),
                center = center,
            )
        }

        drawCircle(
            color = drawColor,
            radius = coreRadius,
            center = center,
        )
    }
}

/**
 * One-shot fluid spring entrance (alpha + translationY + subtle scale via graphicsLayer).
 * Remembers revealed state across LazyColumn scroll recycling and preserves progress across
 * live->settled key transitions so items never snap back to alpha=0 or replay fades.
 * Snaps immediately to resting state when AgxTheme.reducedMotion is enabled.
 */
@Composable
fun OndaMessageReveal(
    key: Any,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = AgxTheme.reducedMotion
    var hasRevealed by rememberSaveable { mutableStateOf(reducedMotion) }
    val progress = remember {
        Animatable(initialValue = if (reducedMotion || hasRevealed) 1f else 0f)
    }

    LaunchedEffect(key, reducedMotion) {
        if (reducedMotion) {
            hasRevealed = true
            if (progress.value != 1f) {
                progress.snapTo(1f)
            }
        } else if (!hasRevealed && progress.value < 1f) {
            hasRevealed = true
            progress.animateTo(
                targetValue = 1f,
                animationSpec = AgxMotion.OndaBouncyFloat,
            )
        } else if (hasRevealed && !progress.isRunning && progress.value != 1f) {
            progress.snapTo(1f)
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            clip = false
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 10.dp.toPx()
            val scale = (0.982f + 0.018f * p).coerceIn(0.96f, 1.012f)
            scaleX = scale
            scaleY = scale
        },
    ) {
        content()
    }
}
