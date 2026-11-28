package dev.antigravityx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

internal data class CapsuleStarSeed(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val parallaxDepth: Float,
    val phase: Float,
    val isPinpointGlint: Boolean = false,
)

internal val CapsuleStarSeeds: List<CapsuleStarSeed> = listOf(
    CapsuleStarSeed(0.06f, 0.34f, 0.70f, 0.28f, 0.35f, 0.4f),
    CapsuleStarSeed(0.11f, 0.68f, 0.85f, 0.36f, 0.65f, 1.3f),
    CapsuleStarSeed(0.17f, 0.28f, 0.65f, 0.24f, 0.40f, 2.2f),
    CapsuleStarSeed(0.22f, 0.56f, 0.95f, 0.44f, 0.85f, 3.1f),
    CapsuleStarSeed(0.28f, 0.76f, 0.72f, 0.30f, 0.45f, 0.9f),
    CapsuleStarSeed(0.34f, 0.32f, 1.05f, 0.54f, 0.90f, 4.0f, isPinpointGlint = true),
    CapsuleStarSeed(0.39f, 0.66f, 0.75f, 0.34f, 0.50f, 1.8f),
    CapsuleStarSeed(0.45f, 0.26f, 0.90f, 0.46f, 0.75f, 2.9f),
    CapsuleStarSeed(0.50f, 0.72f, 0.80f, 0.38f, 0.55f, 5.1f),
    CapsuleStarSeed(0.56f, 0.40f, 1.15f, 0.66f, 1.00f, 0.6f, isPinpointGlint = true),
    CapsuleStarSeed(0.61f, 0.74f, 0.78f, 0.42f, 0.60f, 3.6f),
    CapsuleStarSeed(0.66f, 0.28f, 0.92f, 0.52f, 0.80f, 2.1f),
    CapsuleStarSeed(0.71f, 0.58f, 0.72f, 0.38f, 0.45f, 4.7f),
    CapsuleStarSeed(0.76f, 0.34f, 1.10f, 0.68f, 0.95f, 1.5f),
    CapsuleStarSeed(0.80f, 0.72f, 0.85f, 0.48f, 0.65f, 5.6f),
    CapsuleStarSeed(0.84f, 0.26f, 0.76f, 0.44f, 0.55f, 2.7f),
    CapsuleStarSeed(0.88f, 0.56f, 1.20f, 0.76f, 1.00f, 0.9f, isPinpointGlint = true),
    CapsuleStarSeed(0.92f, 0.34f, 0.82f, 0.54f, 0.70f, 4.2f),
    CapsuleStarSeed(0.95f, 0.70f, 0.95f, 0.60f, 0.85f, 3.3f),
)

internal data class CosmicCapsulePalette(
    val troughFill: Color,
    val troughBorder: Color,
    val startColor: Color,
    val midColor: Color,
    val endColor: Color,
    val mistSky: Color,
    val mistLavender: Color,
    val starColor: Color,
    val thumbFill: Color,
    val thumbBorder: Color,
    val auraColor: Color,
    val inactiveTick: Color,
)

private const val COSMIC_CAPSULE_AGSL = """
uniform float2 iResolution;
uniform float2 iTrackBounds;
uniform float iFill;
uniform float iTime;
uniform float iSheen;
uniform float iDrag;
uniform float iPulse;
uniform float iPulseAnchor;
uniform float iAlpha;
uniform float4 iStart;
uniform float4 iMid;
uniform float4 iEnd;
uniform float4 iMistA;
uniform float4 iMistB;

half4 main(float2 fragCoord) {
    float width = max(iResolution.x, 1.0);
    float trackH = max(iTrackBounds.y, 1.0);
    float2 uv = float2(
        clamp(fragCoord.x / width, 0.0, 1.0),
        clamp((fragCoord.y - iTrackBounds.x) / trackH, 0.0, 1.0)
    );
    float fillSpan = max(iFill, 0.001);
    float localT = clamp(uv.x / fillSpan, 0.0, 1.0);
    float gradT = mix(uv.x, localT, 0.28);

    float3 col = mix(iStart.rgb, iMid.rgb, smoothstep(0.0, 0.52, gradT));
    col = mix(col, iEnd.rgb, smoothstep(0.42, 1.0, gradT));

    float drift = iTime * 0.65;
    float cloudA = 0.5 + 0.5 * sin(uv.x * 5.2 - drift + uv.y * 2.1);
    float cloudB = 0.5 + 0.5 * cos(uv.x * 8.4 + drift * 0.7 - uv.y * 2.8 + 1.3);
    float maskA = smoothstep(0.32, 0.96, cloudA) * (1.0 - smoothstep(0.05, 0.78, uv.x));
    float maskB = smoothstep(0.30, 0.96, cloudB) * smoothstep(0.20, 0.92, uv.x);
    col = mix(col, iMistA.rgb, maskA * (0.20 + 0.08 * iDrag));
    col = mix(col, iMistB.rgb, maskB * (0.24 + 0.10 * iDrag));

    float rimT = uv.y / 0.22;
    float topRim = exp(-(rimT * rimT)) * 0.13;
    float vPos = (uv.y - 0.5) * 2.0;
    float verticalDepth = 1.0 - 0.10 * (vPos * vPos);
    col = col * verticalDepth + float3(topRim);

    float sheenPos = clamp(iSheen, 0.0, 1.0) * fillSpan;
    float sheenEnv = sin(clamp(iSheen, 0.0, 1.0) * 3.14159265);
    float sheenD = (uv.x - sheenPos) / 0.13;
    float sheenBand = exp(-(sheenD * sheenD)) * sheenEnv * 0.22;

    float pulseEnv = sin(clamp(iPulse, 0.0, 1.0) * 3.14159265);
    float pulseDist = abs(uv.x - iPulseAnchor) - clamp(iPulse, 0.0, 1.0) * 0.28;
    float pulseT = pulseDist / 0.075;
    float pulseBand = exp(-(pulseT * pulseT)) * pulseEnv * 0.20;

    float tipD = max(fillSpan - uv.x, 0.0) / 0.11;
    float dragTip = exp(-(tipD * tipD)) * clamp(iDrag, 0.0, 1.0) * 0.13;

    col += float3(1.0) * clamp(sheenBand + pulseBand + dragTip, 0.0, 0.26);

    float outAlpha = clamp(iAlpha, 0.0, 1.0);
    return half4(half3(col * outAlpha), half(outAlpha));
}
"""

internal interface NebulaTrackRenderer {
    fun DrawScope.drawTrack(
        activeWidth: Float,
        fillFraction: Float,
        timeSec: Float,
        sheenProgress: Float,
        dragProgress: Float,
        pulseProgress: Float,
        pulseAnchorFrac: Float,
        parallaxOffset: Float,
        alpha: Float,
        trackTop: Float,
        trackHeight: Float,
        palette: CosmicCapsulePalette,
        cornerRadius: CornerRadius,
        clipPath: Path,
        reducedMotion: Boolean,
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun createAgslRendererOrNull(): NebulaTrackRenderer? = runCatching {
    AgslNebulaTrackRenderer(RuntimeShader(COSMIC_CAPSULE_AGSL))
}.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslNebulaTrackRenderer(
    private val shader: RuntimeShader,
) : NebulaTrackRenderer {
    override fun DrawScope.drawTrack(
        activeWidth: Float,
        fillFraction: Float,
        timeSec: Float,
        sheenProgress: Float,
        dragProgress: Float,
        pulseProgress: Float,
        pulseAnchorFrac: Float,
        parallaxOffset: Float,
        alpha: Float,
        trackTop: Float,
        trackHeight: Float,
        palette: CosmicCapsulePalette,
        cornerRadius: CornerRadius,
        clipPath: Path,
        reducedMotion: Boolean,
    ) {
        val clampedWidth = activeWidth.coerceIn(trackHeight.coerceAtMost(size.width), size.width)
        val resolvedAlpha = alpha.coerceIn(0f, 1f)

        shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("iTrackBounds", trackTop, trackHeight.coerceAtLeast(1f))
        shader.setFloatUniform("iFill", fillFraction.coerceIn(0f, 1f))
        shader.setFloatUniform("iTime", if (reducedMotion) 0f else timeSec)
        shader.setFloatUniform("iSheen", if (reducedMotion) 1f else sheenProgress.coerceIn(0f, 1f))
        shader.setFloatUniform("iDrag", if (reducedMotion) 0f else dragProgress.coerceIn(0f, 1f))
        shader.setFloatUniform("iPulse", if (reducedMotion) 1f else pulseProgress.coerceIn(0f, 1f))
        shader.setFloatUniform("iPulseAnchor", pulseAnchorFrac.coerceIn(0f, 1f))
        shader.setFloatUniform("iAlpha", resolvedAlpha)
        shader.setFloatUniform("iStart", palette.startColor.red, palette.startColor.green, palette.startColor.blue, palette.startColor.alpha)
        shader.setFloatUniform("iMid", palette.midColor.red, palette.midColor.green, palette.midColor.blue, palette.midColor.alpha)
        shader.setFloatUniform("iEnd", palette.endColor.red, palette.endColor.green, palette.endColor.blue, palette.endColor.alpha)
        shader.setFloatUniform("iMistA", palette.mistSky.red, palette.mistSky.green, palette.mistSky.blue, palette.mistSky.alpha)
        shader.setFloatUniform("iMistB", palette.mistLavender.red, palette.mistLavender.green, palette.mistLavender.blue, palette.mistLavender.alpha)

        drawRoundRect(
            brush = ShaderBrush(shader),
            topLeft = Offset(0f, trackTop),
            size = Size(width = clampedWidth, height = trackHeight),
            cornerRadius = cornerRadius,
        )

        drawCapsuleStardust(
            activeWidth = clampedWidth,
            fillFraction = fillFraction,
            timeSec = timeSec,
            sheenProgress = sheenProgress,
            dragProgress = dragProgress,
            pulseProgress = pulseProgress,
            pulseAnchorFrac = pulseAnchorFrac,
            parallaxOffset = parallaxOffset,
            alpha = resolvedAlpha,
            trackTop = trackTop,
            trackHeight = trackHeight,
            starColor = palette.starColor,
            cornerRadius = cornerRadius,
            clipPath = clipPath,
            reducedMotion = reducedMotion,
        )
    }
}

internal object CanvasNebulaTrackRenderer : NebulaTrackRenderer {
    override fun DrawScope.drawTrack(
        activeWidth: Float,
        fillFraction: Float,
        timeSec: Float,
        sheenProgress: Float,
        dragProgress: Float,
        pulseProgress: Float,
        pulseAnchorFrac: Float,
        parallaxOffset: Float,
        alpha: Float,
        trackTop: Float,
        trackHeight: Float,
        palette: CosmicCapsulePalette,
        cornerRadius: CornerRadius,
        clipPath: Path,
        reducedMotion: Boolean,
    ) {
        val clampedWidth = activeWidth.coerceIn(trackHeight.coerceAtMost(size.width), size.width)
        val resolvedAlpha = alpha.coerceIn(0f, 1f)
        val effectiveEnd = lerp(palette.midColor, palette.endColor, fillFraction.coerceIn(0.25f, 1f))

        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    palette.startColor.copy(alpha = palette.startColor.alpha * resolvedAlpha),
                    palette.midColor.copy(alpha = palette.midColor.alpha * resolvedAlpha),
                    effectiveEnd.copy(alpha = effectiveEnd.alpha * resolvedAlpha),
                ),
                startX = 0f,
                endX = clampedWidth.coerceAtLeast(1f),
            ),
            topLeft = Offset(0f, trackTop),
            size = Size(width = clampedWidth, height = trackHeight),
            cornerRadius = cornerRadius,
        )

        val mistDrift = if (reducedMotion) 0f else sin(timeSec * 0.7f) * (size.width * 0.04f)
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.mistSky.copy(alpha = (0.20f + 0.08f * dragProgress) * resolvedAlpha),
                    Color.Transparent,
                ),
                center = Offset((clampedWidth * 0.28f + mistDrift).coerceIn(0f, clampedWidth), trackTop + trackHeight * 0.38f),
                radius = (clampedWidth * 0.45f).coerceAtLeast(trackHeight),
            ),
            topLeft = Offset(0f, trackTop),
            size = Size(width = clampedWidth, height = trackHeight),
            cornerRadius = cornerRadius,
        )

        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.mistLavender.copy(alpha = (0.22f + 0.10f * dragProgress) * resolvedAlpha),
                    Color.Transparent,
                ),
                center = Offset((clampedWidth * 0.72f - mistDrift).coerceIn(0f, clampedWidth), trackTop + trackHeight * 0.62f),
                radius = (clampedWidth * 0.48f).coerceAtLeast(trackHeight),
            ),
            topLeft = Offset(0f, trackTop),
            size = Size(width = clampedWidth, height = trackHeight),
            cornerRadius = cornerRadius,
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.14f * resolvedAlpha),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.08f * resolvedAlpha),
                ),
                startY = trackTop,
                endY = trackTop + trackHeight,
            ),
            topLeft = Offset(0f, trackTop),
            size = Size(width = clampedWidth, height = trackHeight),
            cornerRadius = cornerRadius,
        )

        val sheenEnv = if (reducedMotion) 0f else sin(sheenProgress.coerceIn(0f, 1f).toDouble() * PI).toFloat()
        if (sheenEnv > 0.01f && clampedWidth > trackHeight) {
            val sheenX = clampedWidth * sheenProgress.coerceIn(0f, 1f)
            val sheenW = (clampedWidth * 0.28f).coerceAtLeast(trackHeight * 1.4f)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.20f * sheenEnv * resolvedAlpha),
                        Color.Transparent,
                    ),
                    startX = sheenX - sheenW * 0.5f,
                    endX = sheenX + sheenW * 0.5f,
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(width = clampedWidth, height = trackHeight),
                cornerRadius = cornerRadius,
            )
        }

        val pulseEnv = if (reducedMotion) 0f else sin(pulseProgress.coerceIn(0f, 1f).toDouble() * PI).toFloat()
        if (pulseEnv > 0.01f && clampedWidth > trackHeight) {
            val anchorX = size.width * pulseAnchorFrac.coerceIn(0f, 1f)
            val pulseW = (size.width * 0.24f).coerceAtLeast(trackHeight * 1.6f)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.18f * pulseEnv * resolvedAlpha),
                        Color.Transparent,
                    ),
                    startX = anchorX - pulseW * 0.5f,
                    endX = anchorX + pulseW * 0.5f,
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(width = clampedWidth, height = trackHeight),
                cornerRadius = cornerRadius,
            )
        }

        drawCapsuleStardust(
            activeWidth = clampedWidth,
            fillFraction = fillFraction,
            timeSec = timeSec,
            sheenProgress = sheenProgress,
            dragProgress = dragProgress,
            pulseProgress = pulseProgress,
            pulseAnchorFrac = pulseAnchorFrac,
            parallaxOffset = parallaxOffset,
            alpha = resolvedAlpha,
            trackTop = trackTop,
            trackHeight = trackHeight,
            starColor = palette.starColor,
            cornerRadius = cornerRadius,
            clipPath = clipPath,
            reducedMotion = reducedMotion,
        )
    }
}

private fun DrawScope.drawCapsuleStardust(
    activeWidth: Float,
    fillFraction: Float,
    timeSec: Float,
    sheenProgress: Float,
    dragProgress: Float,
    pulseProgress: Float,
    pulseAnchorFrac: Float,
    parallaxOffset: Float,
    alpha: Float,
    trackTop: Float,
    trackHeight: Float,
    starColor: Color,
    cornerRadius: CornerRadius,
    clipPath: Path,
    reducedMotion: Boolean,
) {
    if (activeWidth <= 1f || trackHeight <= 1f) return
    val revealFactor = if (reducedMotion) 1f else (0.35f + 0.65f * sheenProgress.coerceIn(0f, 1f))
    val pulseEnv = if (reducedMotion) 0f else sin(pulseProgress.coerceIn(0f, 1f).toDouble() * PI).toFloat()
    val dragLift = if (reducedMotion) 0f else dragProgress.coerceIn(0f, 1f)

    clipPath.reset()
    clipPath.addRoundRect(
        RoundRect(
            left = 0f,
            top = trackTop,
            right = activeWidth,
            bottom = trackTop + trackHeight,
            cornerRadius = cornerRadius,
        ),
    )

    clipPath(clipPath) {
        for (i in CapsuleStarSeeds.indices) {
            val seed = CapsuleStarSeeds[i]
            val shiftPx = if (reducedMotion) 0f else parallaxOffset * seed.parallaxDepth * 14.dp.toPx()
            val starX = size.width * seed.xFraction + shiftPx
            if (starX < 3.dp.toPx() || starX > activeWidth - 3.dp.toPx()) continue

            val starY = trackTop + trackHeight * seed.yFraction
            val twinkle = if (reducedMotion) {
                1f
            } else {
                0.76f + 0.24f * sin(timeSec * (1.8f + seed.parallaxDepth * 1.4f) + seed.phase)
            }
            val proximityBoost = if (pulseEnv > 0.01f) {
                val dist = kotlin.math.abs(seed.xFraction - pulseAnchorFrac)
                (1f - (dist / 0.22f).coerceIn(0f, 1f)) * pulseEnv * 0.35f
            } else {
                0f
            }
            val intensityFade = (0.72f + 0.28f * fillFraction.coerceIn(0f, 1f))
            val starAlpha = (seed.baseAlpha * twinkle * revealFactor * intensityFade + dragLift * 0.14f + proximityBoost)
                .coerceIn(0f, 0.92f) * alpha
            if (starAlpha <= 0.02f) continue

            val r = seed.radiusDp.dp.toPx() * (1f + 0.08f * dragLift)
            drawCircle(
                color = starColor.copy(alpha = starAlpha * 0.20f),
                radius = r * 2.3f,
                center = Offset(starX, starY),
            )
            drawCircle(
                color = starColor.copy(alpha = starAlpha),
                radius = r,
                center = Offset(starX, starY),
            )
            if (seed.isPinpointGlint && starAlpha > 0.36f) {
                val arm = r * 2.15f
                val glintAlpha = (starAlpha * 0.42f).coerceIn(0f, 0.45f)
                val strokeW = 0.65.dp.toPx()
                drawLine(
                    color = starColor.copy(alpha = glintAlpha),
                    start = Offset(starX - arm, starY),
                    end = Offset(starX + arm, starY),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = starColor.copy(alpha = glintAlpha),
                    start = Offset(starX, starY - arm),
                    end = Offset(starX, starY + arm),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
