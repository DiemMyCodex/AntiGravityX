package dev.antigravityx.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.sin

private const val SLEEK_TRACK_AGSL = """
uniform float2 iResolution;
uniform float2 iTrackBounds;
uniform float iFill;
uniform float iSheen;
uniform float iDrag;
uniform float iAlpha;
uniform float4 iStart;
uniform float4 iEnd;
uniform float4 iSheenCol;

half4 main(float2 fragCoord) {
    float width = max(iResolution.x, 1.0);
    float trackH = max(iTrackBounds.y, 1.0);
    float2 uv = float2(
        clamp(fragCoord.x / width, 0.0, 1.0),
        clamp((fragCoord.y - iTrackBounds.x) / trackH, 0.0, 1.0)
    );
    float fillSpan = max(iFill, 0.001);
    float t = clamp(uv.x / fillSpan, 0.0, 1.0);
    float3 baseCol = mix(iStart.rgb, iEnd.rgb, smoothstep(0.0, 1.0, t));

    float verticalPos = (uv.y - 0.5) * 2.0;
    float verticalDepth = 1.0 - 0.12 * (verticalPos * verticalPos);
    baseCol *= verticalDepth;

    float sheenPos = clamp(iSheen, 0.0, 1.0) * fillSpan;
    float sheenEnv = sin(clamp(iSheen, 0.0, 1.0) * 3.14159265);
    float sheenDist = (uv.x - sheenPos) / 0.14;
    float sheenBand = exp(-(sheenDist * sheenDist)) * sheenEnv * 0.24;
    float tipDist = max(fillSpan - uv.x, 0.0) / 0.10;
    float dragTip = exp(-(tipDist * tipDist)) * clamp(iDrag, 0.0, 1.0) * 0.20;
    baseCol = mix(baseCol, iSheenCol.rgb, clamp(sheenBand + dragTip, 0.0, 0.34));

    float activeEdge = 1.0 - smoothstep(max(iFill - 0.008, 0.0), min(iFill + 0.008, 1.0), uv.x);
    float outAlpha = activeEdge * clamp(iAlpha, 0.0, 1.0);
    return half4(half3(baseCol * outAlpha), half(outAlpha));
}
"""

internal interface NebulaTrackRenderer {
    fun DrawScope.drawTrack(
        fillFraction: Float,
        sheenProgress: Float,
        dragProgress: Float,
        alpha: Float,
        trackTop: Float,
        trackHeight: Float,
        startColor: Color,
        endColor: Color,
        sheenColor: Color,
        cornerRadius: CornerRadius,
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun createAgslRendererOrNull(): NebulaTrackRenderer? = runCatching {
    AgslNebulaTrackRenderer(RuntimeShader(SLEEK_TRACK_AGSL))
}.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslNebulaTrackRenderer(
    private val shader: RuntimeShader,
) : NebulaTrackRenderer {
    override fun DrawScope.drawTrack(
        fillFraction: Float,
        sheenProgress: Float,
        dragProgress: Float,
        alpha: Float,
        trackTop: Float,
        trackHeight: Float,
        startColor: Color,
        endColor: Color,
        sheenColor: Color,
        cornerRadius: CornerRadius,
    ) {
        shader.setFloatUniform("iResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("iTrackBounds", trackTop, trackHeight.coerceAtLeast(1f))
        shader.setFloatUniform("iFill", fillFraction.coerceIn(0f, 1f))
        shader.setFloatUniform("iSheen", sheenProgress.coerceIn(0f, 1f))
        shader.setFloatUniform("iDrag", dragProgress.coerceIn(0f, 1f))
        shader.setFloatUniform("iAlpha", alpha.coerceIn(0f, 1f))
        shader.setFloatUniform("iStart", startColor.red, startColor.green, startColor.blue, startColor.alpha)
        shader.setFloatUniform("iEnd", endColor.red, endColor.green, endColor.blue, endColor.alpha)
        shader.setFloatUniform("iSheenCol", sheenColor.red, sheenColor.green, sheenColor.blue, sheenColor.alpha)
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
        fillFraction: Float,
        sheenProgress: Float,
        dragProgress: Float,
        alpha: Float,
        trackTop: Float,
        trackHeight: Float,
        startColor: Color,
        endColor: Color,
        sheenColor: Color,
        cornerRadius: CornerRadius,
    ) {
        val clampedFill = fillFraction.coerceIn(0f, 1f)
        val activeWidth = (size.width * clampedFill).coerceIn(trackHeight.coerceAtMost(size.width), size.width)
        val resolvedAlpha = alpha.coerceIn(0f, 1f)

        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    startColor.copy(alpha = startColor.alpha * resolvedAlpha),
                    endColor.copy(alpha = endColor.alpha * resolvedAlpha),
                ),
                startX = 0f,
                endX = activeWidth.coerceAtLeast(1f),
            ),
            topLeft = Offset(0f, trackTop),
            size = Size(width = activeWidth, height = trackHeight),
            cornerRadius = cornerRadius,
        )

        val sheenEnv = sin(sheenProgress.coerceIn(0f, 1f).toDouble() * PI).toFloat()
        if (sheenEnv > 0.01f && activeWidth > trackHeight) {
            val sheenX = activeWidth * sheenProgress.coerceIn(0f, 1f)
            val sheenW = (activeWidth * 0.28f).coerceAtLeast(trackHeight * 1.5f)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        sheenColor.copy(alpha = 0.22f * sheenEnv * resolvedAlpha),
                        Color.Transparent,
                    ),
                    startX = sheenX - sheenW * 0.5f,
                    endX = sheenX + sheenW * 0.5f,
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(width = activeWidth, height = trackHeight),
                cornerRadius = cornerRadius,
            )
        }

        if (dragProgress > 0.01f && activeWidth > trackHeight) {
            val tipWidth = (size.width * 0.14f).coerceAtLeast(trackHeight * 1.4f)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        sheenColor.copy(alpha = 0.18f * dragProgress.coerceIn(0f, 1f) * resolvedAlpha),
                    ),
                    startX = (activeWidth - tipWidth).coerceAtLeast(0f),
                    endX = activeWidth,
                ),
                topLeft = Offset(0f, trackTop),
                size = Size(width = activeWidth, height = trackHeight),
                cornerRadius = cornerRadius,
            )
        }
    }
}
