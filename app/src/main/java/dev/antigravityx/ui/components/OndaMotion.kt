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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val TWO_PI: Float = (2.0 * PI).toFloat()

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

    val amplitudeState = remember { mutableFloatStateOf(if (isActive) 1f else 0f) }
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            amplitudeState.floatValue = if (isActive) 1f else 0f
        }
    }

    val needsFrameLoop by remember(isActive, reducedMotion) {
        derivedStateOf {
            !reducedMotion && (isActive || amplitudeState.floatValue > 0.002f)
        }
    }

    LaunchedEffect(needsFrameLoop, isActive) {
        if (!needsFrameLoop) {
            if (reducedMotion) {
                amplitudeState.floatValue = if (isActive) 1f else 0f
            }
            return@LaunchedEffect
        }
        var lastNanos = 0L
        val targetAmp = if (isActive) 1f else 0f
        while (coroutineContext.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phaseState.floatValue = (phaseState.floatValue + dt * (TWO_PI / 1.18f)) % TWO_PI
                    val currentAmp = amplitudeState.floatValue
                    val diff = targetAmp - currentAmp
                    if (abs(diff) > 0.002f) {
                        val step = (dt * 7.5f).coerceIn(0f, 1f)
                        amplitudeState.floatValue = (currentAmp + diff * step).coerceIn(0f, 1f)
                    } else if (currentAmp != targetAmp) {
                        amplitudeState.floatValue = targetAmp
                    }
                }
                lastNanos = frameNanos
            }
            if (!isActive && amplitudeState.floatValue <= 0.002f) {
                amplitudeState.floatValue = 0f
                break
            }
        }
    }

    val startColor = if (accentColor != Color.Unspecified) {
        accentColor.copy(alpha = 0.84f)
    } else {
        colors.nebulaTrackStart
    }
    val midColor = if (accentColor != Color.Unspecified) {
        accentColor
    } else {
        colors.nebulaTrackMid
    }
    val endColor = if (accentColor != Color.Unspecified) {
        accentColor.copy(alpha = 0.92f)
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
        val amp = amplitudeState.floatValue.coerceIn(0f, 1f)
        val restingFraction = 0.26f

        for (i in 0 until count) {
            val t = if (count <= 1) 0.5f else i.toFloat() / (count - 1).toFloat()
            val baseColor = if (t <= 0.5f) {
                lerp(startColor, midColor, t * 2f)
            } else {
                lerp(midColor, endColor, (t - 0.5f) * 2f)
            }

            val centerWeight = 1f - 0.16f * (abs(i - centerIndex) / maxSpan)
            val crestIntensity: Float
            val heightFraction = if (reducedMotion) {
                crestIntensity = 0f
                if (isActive) {
                    (0.32f + 0.16f * centerWeight).coerceIn(0.24f, 0.48f)
                } else {
                    restingFraction
                }
            } else if (amp > 0.002f) {
                val stagger = i * 0.82f
                val primary = sin((phase - stagger).toDouble()).toFloat()
                val harmonic = 0.30f * sin((phase * 2f - stagger * 1.40f).toDouble()).toFloat()
                val shimmer = 0.12f * sin((phase * 3f - stagger * 0.65f).toDouble()).toFloat()
                val normalized = (((primary + harmonic + shimmer) / 1.42f) + 1f) * 0.5f
                crestIntensity = normalized.coerceIn(0f, 1f) * amp
                val waveFraction = (0.24f + normalized * 0.74f * centerWeight).coerceIn(0.20f, 0.98f)
                (restingFraction + (waveFraction - restingFraction) * amp).coerceIn(0.20f, 0.98f)
            } else {
                crestIntensity = 0f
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
            val barColor = if (crestIntensity > 0.05f) {
                lerp(baseColor, Color.White, crestIntensity * 0.24f)
            } else {
                baseColor
            }

            if (crestIntensity > 0.12f) {
                val haloExpand = barWidth * (0.45f + crestIntensity * 0.45f)
                val haloTop = (top - haloExpand * 0.6f).coerceAtLeast(0f)
                val haloHeight = (barHeight + haloExpand * 1.2f).coerceAtMost(size.height - haloTop)
                drawRoundRect(
                    color = baseColor.copy(alpha = 0.24f * crestIntensity),
                    topLeft = Offset(left - haloExpand * 0.5f, haloTop),
                    size = Size(barWidth + haloExpand, haloHeight),
                    cornerRadius = CornerRadius((barWidth + haloExpand) * 0.5f, (barWidth + haloExpand) * 0.5f),
                )
            }

            drawRoundRect(
                color = barColor.copy(alpha = barColor.alpha * alphaFactor),
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = corner,
            )

            if (crestIntensity > 0.28f && barHeight > barWidth * 1.6f) {
                val capHeight = (barWidth * 0.85f).coerceAtMost(barHeight * 0.35f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.42f * crestIntensity),
                    topLeft = Offset(left + barWidth * 0.15f, top + barWidth * 0.12f),
                    size = Size(barWidth * 0.70f, capHeight),
                    cornerRadius = CornerRadius(barWidth * 0.35f, barWidth * 0.35f),
                )
            }
        }
    }
}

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

    val amplitudeState = remember { mutableFloatStateOf(if (isActive) 1f else 0f) }
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            amplitudeState.floatValue = if (isActive) 1f else 0f
        }
    }

    val needsFrameLoop by remember(isActive, reducedMotion) {
        derivedStateOf {
            !reducedMotion && (isActive || amplitudeState.floatValue > 0.002f)
        }
    }

    LaunchedEffect(needsFrameLoop, isActive) {
        if (!needsFrameLoop) {
            if (reducedMotion) {
                amplitudeState.floatValue = if (isActive) 1f else 0f
            }
            return@LaunchedEffect
        }
        var lastNanos = 0L
        val targetAmp = if (isActive) 1f else 0f
        while (coroutineContext.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phaseState.floatValue = (phaseState.floatValue + dt / 1.35f) % 1f
                    val currentAmp = amplitudeState.floatValue
                    val diff = targetAmp - currentAmp
                    if (abs(diff) > 0.002f) {
                        val step = (dt * 7.5f).coerceIn(0f, 1f)
                        amplitudeState.floatValue = (currentAmp + diff * step).coerceIn(0f, 1f)
                    } else if (currentAmp != targetAmp) {
                        amplitudeState.floatValue = targetAmp
                    }
                }
                lastNanos = frameNanos
            }
            if (!isActive && amplitudeState.floatValue <= 0.002f) {
                amplitudeState.floatValue = 0f
                break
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
        val amp = amplitudeState.floatValue.coerceIn(0f, 1f)

        if (!reducedMotion && amp > 0.002f) {
            val p = phaseState.floatValue
            val waveAlpha = sin(p.toDouble() * PI).toFloat().coerceIn(0f, 1f) * amp
            val outerRadius = coreRadius + (maxRingRadius - coreRadius) * p
            val secondaryPhase = (p + 0.5f) % 1f
            val secondaryAlpha = sin(secondaryPhase.toDouble() * PI).toFloat().coerceIn(0f, 1f) * amp
            val secondaryRadius = coreRadius + (maxRingRadius - coreRadius) * secondaryPhase
            val innerBreath = 0.5f + 0.5f * sin(p.toDouble() * TWO_PI).toFloat()
            val innerRadius = coreRadius * (1f + (0.30f + 0.28f * innerBreath) * amp)

            drawCircle(
                color = drawColor.copy(alpha = 0.36f * waveAlpha),
                radius = outerRadius,
                center = center,
            )
            drawCircle(
                color = drawColor.copy(alpha = 0.24f * secondaryAlpha),
                radius = secondaryRadius,
                center = center,
            )
            drawCircle(
                color = drawColor.copy(alpha = 0.24f * amp),
                radius = innerRadius.coerceAtMost(maxRingRadius),
                center = center,
            )
        } else if (isActive && reducedMotion) {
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
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    var hasRevealed by rememberSaveable { mutableStateOf(reducedMotion) }
    val progress = remember {
        Animatable(initialValue = if (reducedMotion || hasRevealed) 1f else 0f)
    }

    LaunchedEffect(key, reducedMotion, isClaudeDark) {
        if (reducedMotion) {
            hasRevealed = true
            if (progress.value != 1f) {
                progress.snapTo(1f)
            }
        } else if (!hasRevealed && progress.value < 1f) {
            hasRevealed = true
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (isClaudeDark) AgxMotion.ClaudeGlideFloat else AgxMotion.OndaBouncyFloat,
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
            translationY = (1f - p) * (if (isClaudeDark) 8.dp else 10.dp).toPx()
            val scale = if (isClaudeDark) {
                (0.992f + 0.008f * p).coerceIn(0.985f, 1f)
            } else {
                (0.982f + 0.018f * p).coerceIn(0.96f, 1.012f)
            }
            scaleX = scale
            scaleY = scale
        },
    ) {
        content()
    }
}

@Composable
fun ClaudeSunburstGlyph(
    modifier: Modifier = Modifier,
    color: Color = AgxTheme.colors.accentSecondary,
    animate: Boolean = false,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val runAnimation = animate && !reducedMotion
    val angleState = remember { mutableFloatStateOf(0f) }
    val pulseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(runAnimation) {
        if (!runAnimation) {
            angleState.floatValue = 0f
            pulseState.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (coroutineContext.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    angleState.floatValue = (angleState.floatValue + dt * 62f) % 360f
                    pulseState.floatValue = (pulseState.floatValue + dt * (TWO_PI / 1.8f)) % TWO_PI
                }
                lastNanos = frameNanos
            }
        }
    }

    Canvas(
        modifier = modifier.graphicsLayer {
            if (runAnimation) {
                rotationZ = angleState.floatValue
                val breath = 0.94f + 0.08f * ((sin(pulseState.floatValue.toDouble()).toFloat() + 1f) * 0.5f)
                scaleX = breath
                scaleY = breath
            }
        },
    ) {
        val minDim = size.minDimension
        if (minDim <= 0f) return@Canvas
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val outerLong = minDim * 0.45f
        val outerShort = minDim * 0.36f
        val inner = minDim * 0.12f
        val strokePx = (minDim * 0.072f).coerceAtLeast(1.6f)
        val rays = 12
        for (i in 0 until rays) {
            val angle = (i * (2.0 * PI / rays) + 0.14).toFloat()
            val outer = if (i % 2 == 0) outerLong else outerShort
            drawLine(
                color = color,
                start = Offset(cx + cos(angle) * inner, cy + sin(angle) * inner),
                end = Offset(cx + cos(angle) * outer, cy + sin(angle) * outer),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            color = color,
            radius = minDim * 0.10f,
            center = Offset(cx, cy),
        )
    }
}
