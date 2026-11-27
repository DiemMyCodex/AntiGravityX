package dev.antigravityx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.antigravityx.ui.theme.AgxColors
import kotlin.math.cos
import kotlin.math.sin

internal data class StarSeed(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val phase: Float,
    val speed: Float,
    val minIntensity: Float,
    val isFlare: Boolean = false,
)

internal val NebulaStarSeeds: List<StarSeed> = listOf(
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
uniform float2 iTrackBounds;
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

float starLayer(float2 uv, float2 grid, float timeSec, float intensity, float glow, float maxPower, float threshold) {
    float2 cell = floor(uv * grid);
    float2 local = fract(uv * grid) - 0.5;
    float rnd = hash21(cell);
    float reveal = smoothstep(threshold, min(threshold + 0.22, 0.99), rnd);
    if (reveal <= 0.001) return 0.0;
    float2 jitter = (float2(hash21(cell + 7.1), hash21(cell + 19.3)) - 0.5) * 0.38;
    float2 d = local - jitter;
    float dist = length(d);
    float core = smoothstep(0.24, 0.02, dist);
    float glint = smoothstep(0.11, 0.0, abs(d.x)) * smoothstep(0.44, 0.0, abs(d.y))
                + smoothstep(0.11, 0.0, abs(d.y)) * smoothstep(0.44, 0.0, abs(d.x));
    float twinkle = 0.40 + 0.60 * sin(timeSec * (2.4 + rnd * (2.8 + 3.6 * intensity)) + rnd * 6.28318);
    float boost = (0.55 + 0.72 * intensity + 0.28 * maxPower) * (0.82 + 0.24 * glow);
    return clamp((core + glint * (0.40 + 0.65 * intensity)) * twinkle * boost * reveal, 0.0, 1.0);
}

half4 main(float2 fragCoord) {
    float width = max(iResolution.x, 1.0);
    float trackH = max(iTrackBounds.y, 1.0);
    float2 uv = float2(
        clamp(fragCoord.x / width, 0.0, 1.0),
        clamp((fragCoord.y - iTrackBounds.x) / trackH, 0.0, 1.0)
    );
    float t = uv.x;

    float3 gradA = mix(iStart.rgb, iMid.rgb, smoothstep(0.0, 0.48, t));
    float3 baseCol = mix(gradA, iEnd.rgb, smoothstep(0.38, 0.86, t));
    float highPower = smoothstep(0.38, 0.85, iIntensity);
    float maxPower = smoothstep(0.76, 1.0, iIntensity);

    baseCol = mix(baseCol, iPlasma.rgb, highPower * smoothstep(0.40, 0.96, t) * 0.74);
    baseCol = mix(baseCol, iNova.rgb, maxPower * smoothstep(0.80, 1.0, t) * 0.45);

    float verticalDepth = 1.0 - 0.26 * pow(abs(uv.y - 0.5) * 2.0, 1.8);
    baseCol *= verticalDepth;

    float waveSpeedA = 1.8 + iIntensity * 3.2;
    float waveSpeedB = 1.4 + iIntensity * 2.5;
    float waveA = 0.5 + 0.5 * sin(uv.x * (9.0 + iIntensity * 7.0) - iTime * waveSpeedA + uv.y * 3.4);
    float waveB = 0.5 + 0.5 * sin(uv.x * (14.0 + iIntensity * 8.0) + iTime * waveSpeedB - uv.y * 2.6);
    float ribbon = smoothstep(0.40, 0.96, waveA * 0.62 + waveB * 0.38);
    float3 ribbonTint = mix(iMid.rgb, mix(iPlasma.rgb, iNova.rgb, maxPower * 0.48), highPower);
    baseCol += ribbonTint * ribbon * (0.10 + 0.24 * highPower + 0.14 * maxPower) * (0.62 + 0.38 * iGlow);

    float surgePos = fract(iTime * (0.42 + 0.65 * iIntensity)) * max(iFill, 0.14);
    float surge = exp(-pow((uv.x - surgePos) / max(0.06 + 0.05 * iIntensity, 0.05), 2.0));
    baseCol += mix(iEnd.rgb, iPlasma.rgb, highPower) * surge * (0.12 + 0.30 * highPower) * clamp(iGlow, 0.35, 1.25);

    float tipDist = max(iFill - uv.x, 0.0);
    float tipGlow = exp(-pow(tipDist / 0.12, 2.0)) * (0.18 + 0.36 * iIntensity);
    baseCol += mix(iPlasma.rgb, iNova.rgb, maxPower * 0.55) * tipGlow;

    baseCol = clamp(baseCol, float3(0.0), float3(0.94));

    float starA = starLayer(uv, float2(20.0, 2.0), iTime, iIntensity, iGlow, maxPower, mix(0.68, 0.16, iIntensity));
    float starB = starLayer(uv + float2(0.037, 0.19), float2(34.0, 3.0), iTime * 1.18, iIntensity, iGlow, maxPower, mix(0.84, 0.32, iIntensity)) * 0.72;
    float starMask = clamp(max(starA, starB), 0.0, 1.0);

    float activeEdge = 1.0 - smoothstep(max(iFill - 0.014, 0.0), min(iFill + 0.014, 1.0), uv.x);
    float3 finalCol = mix(baseCol, iStar.rgb, starMask * 0.96);
    return half4(half3(finalCol * activeEdge), half(activeEdge));
}
"""

internal interface NebulaTrackRenderer {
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
internal fun createAgslRendererOrNull(): NebulaTrackRenderer? = runCatching {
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
        shader.setFloatUniform("iTrackBounds", trackTop, trackHeight.coerceAtLeast(1f))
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

internal object CanvasNebulaTrackRenderer : NebulaTrackRenderer {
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

        val surgeFrac = ((timeSec * (0.45f + 0.55f * intensity)) % 1f) * fillFraction.coerceAtLeast(0.14f)
        val surgeCenterX = (size.width * surgeFrac).coerceAtMost(activeWidth)
        val surgeWidth = (size.width * 0.22f).coerceAtLeast(trackHeight * 1.5f)
        if (glow > 0.1f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        plasmaColor.copy(alpha = (0.35f * glow).coerceIn(0f, 0.55f)),
                        Color.Transparent,
                    ),
                    startX = surgeCenterX - surgeWidth * 0.5f,
                    endX = surgeCenterX + surgeWidth * 0.5f,
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(width = activeWidth.coerceAtMost(size.width), height = trackHeight),
                cornerRadius = cornerRadius,
            )
        }

        val glowBoost = (0.72f + 0.72f * intensity) * (0.75f + 0.25f * glow.coerceIn(0f, 1.5f))
        NebulaStarSeeds.forEach { seed ->
            if (intensity + 0.16f < seed.minIntensity) return@forEach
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
                if (seed.isFlare && intensity >= 0.45f) {
                    drawFourPointStar(
                        center = Offset(starX, starY),
                        radius = radiusPx * (1.70f + 0.75f * intensity),
                        color = tint.copy(alpha = (twinkle * 0.92f * glowBoost).coerceIn(0.22f, 1f)),
                        rotationRad = timeSec * 0.8f + seed.phase,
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

internal fun DrawScope.drawFourPointStar(
    center: Offset,
    radius: Float,
    color: Color,
    rotationRad: Float = 0f,
) {
    val inner = radius * 0.28f
    val cosR = cos(rotationRad.toDouble()).toFloat()
    val sinR = sin(rotationRad.toDouble()).toFloat()
    fun pt(dx: Float, dy: Float): Offset = if (rotationRad == 0f) {
        Offset(center.x + dx, center.y + dy)
    } else {
        Offset(center.x + dx * cosR - dy * sinR, center.y + dx * sinR + dy * cosR)
    }
    val p0 = pt(0f, -radius)
    val p1 = pt(inner, -inner)
    val p2 = pt(radius, 0f)
    val p3 = pt(inner, inner)
    val p4 = pt(0f, radius)
    val p5 = pt(-inner, inner)
    val p6 = pt(-radius, 0f)
    val p7 = pt(-inner, -inner)
    val path = Path().apply {
        moveTo(p0.x, p0.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        lineTo(p3.x, p3.y)
        lineTo(p4.x, p4.y)
        lineTo(p5.x, p5.y)
        lineTo(p6.x, p6.y)
        lineTo(p7.x, p7.y)
        close()
    }
    drawPath(path = path, color = color)
}
