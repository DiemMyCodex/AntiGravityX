package dev.antigravityx.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private const val TWO_PI: Float = (2.0 * PI).toFloat()

/**
 * Onda-inspired harmonic prism bar loader drawn on Canvas.
 * Mounts rememberInfiniteTransition ONLY while isActive && !reducedMotion;
 * renders static low resting bars at 0fps when idle or under reduced motion.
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
    val shouldAnimate = isActive && !reducedMotion

    val phase: Float = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "onda_wave_loader")
        val animatedPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = TWO_PI,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1280, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "onda_wave_phase",
        )
        animatedPhase
    } else {
        0f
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
        modifier = modifier.defaultMinSize(
            minWidth = defaultWidth,
            minHeight = 18.dp,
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

        for (i in 0 until count) {
            val t = if (count <= 1) 0.5f else i.toFloat() / (count - 1).toFloat()
            val barColor = if (t <= 0.5f) {
                lerp(startColor, midColor, t * 2f)
            } else {
                lerp(midColor, endColor, (t - 0.5f) * 2f)
            }

            val centerWeight = 1f - 0.18f * (abs(i - centerIndex) / maxSpan)
            val heightFraction = if (shouldAnimate) {
                val stagger = i * 0.85f
                val primary = sin((phase - stagger).toDouble()).toFloat()
                val harmonic = 0.25f * sin((phase * 2f - stagger * 1.35f).toDouble()).toFloat()
                val normalized = (((primary + harmonic) / 1.25f) + 1f) * 0.5f
                (0.24f + normalized * 0.72f * centerWeight).coerceIn(0.20f, 0.96f)
            } else if (isActive) {
                // Static active state under reduced motion: calm arch at 0fps.
                (0.30f + 0.16f * centerWeight).coerceIn(0.24f, 0.48f)
            } else {
                // Static idle state: low resting bars at 0fps.
                0.26f
            }

            val barHeight = (size.height * heightFraction).coerceAtLeast(barWidth)
            val left = i * (barWidth + gap)
            val top = (size.height - barHeight) * 0.5f

            drawRoundRect(
                color = if (isActive) barColor else barColor.copy(alpha = 0.55f),
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = corner,
            )
        }
    }
}

/**
 * Soft concentric breathing glow ring around a crisp center dot.
 * Renders as a static 0fps dot when !isActive || reducedMotion.
 */
@Composable
fun OndaOrbitalPulse(
    isActive: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val shouldAnimate = isActive && !reducedMotion

    val progress: Float = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "onda_orbital_pulse")
        val animatedProgress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "onda_orbital_progress",
        )
        animatedProgress
    } else {
        0f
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

        if (shouldAnimate) {
            val waveAlpha = sin(progress.toDouble() * PI).toFloat().coerceIn(0f, 1f)
            val outerRadius = coreRadius + (maxRingRadius - coreRadius) * progress
            val innerBreath = 0.5f + 0.5f * sin(progress.toDouble() * TWO_PI).toFloat()
            val innerRadius = coreRadius * (1.28f + 0.26f * innerBreath)

            drawCircle(
                color = color.copy(alpha = 0.34f * waveAlpha),
                radius = outerRadius,
                center = center,
            )
            drawCircle(
                color = color.copy(alpha = 0.22f),
                radius = innerRadius.coerceAtMost(maxRingRadius),
                center = center,
            )
        } else if (isActive) {
            // Reduced motion active cue: static subtle halo at 0fps.
            drawCircle(
                color = color.copy(alpha = 0.22f),
                radius = (coreRadius * 1.45f).coerceAtMost(maxRingRadius),
                center = center,
            )
        }

        drawCircle(
            color = color,
            radius = coreRadius,
            center = center,
        )
    }
}

/**
 * One-shot fluid spring entrance (alpha + translationY + subtle scale via graphicsLayer).
 * Snaps immediately to resting state when AgxTheme.reducedMotion is enabled.
 */
@Composable
fun OndaMessageReveal(
    key: Any,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val progress = remember(key) {
        Animatable(initialValue = if (reducedMotion) 1f else 0f)
    }

    LaunchedEffect(key, reducedMotion) {
        if (reducedMotion) {
            if (progress.value != 1f) {
                progress.snapTo(1f)
            }
        } else if (progress.value < 1f) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = AgxMotion.OndaBouncyFloat,
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 14.dp.toPx()
            val scale = (0.975f + 0.025f * p).coerceIn(0.95f, 1.015f)
            scaleX = scale
            scaleY = scale
        },
    ) {
        content()
    }
}
