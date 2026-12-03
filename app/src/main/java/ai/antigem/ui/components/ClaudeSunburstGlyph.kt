package ai.antigem.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import ai.antigem.theme.AppColors
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val SUNBURST_TWO_PI: Float = (2.0 * PI).toFloat()

@Composable
fun ClaudeSunburstGlyph(
    modifier: Modifier = Modifier,
    color: Color = AppColors.secondary,
    animate: Boolean = false,
) {
    val angleState = remember { mutableFloatStateOf(0f) }
    val pulseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animate) {
        if (!animate) {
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
                    pulseState.floatValue = (pulseState.floatValue + dt * (SUNBURST_TWO_PI / 1.8f)) % SUNBURST_TWO_PI
                }
                lastNanos = frameNanos
            }
        }
    }

    Canvas(
        modifier = modifier.graphicsLayer {
            if (animate) {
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
