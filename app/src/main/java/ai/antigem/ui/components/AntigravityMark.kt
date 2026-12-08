package ai.antigem.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AntigravityMark(
    size: Dp = 64.dp,
    animate: Boolean = true,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberReduceMotion()
    val pulsePhase = if (animate && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "antigravity_mark_aura")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "antigravity_aura_phase"
        ).value
    } else 0.35f

    val markPath = remember { Path() }
    val floatOffsetPx = if (animate && !reduceMotion) sin(pulsePhase * 2f * PI.toFloat()) * 4.5f else 0f

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                translationY = floatOffsetPx
            }
    ) {
        val w = this.size.width
        val h = this.size.height
        val s = minOf(w, h) / 100f

        val breath = 0.84f + 0.16f * sin(pulsePhase * 2f * PI.toFloat())
        val glowCenter = Offset(w * 0.5f, h * 0.54f)
        val wideRadius = minOf(w, h) * 1.15f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF6D5AE6).copy(alpha = 0.24f * breath),
                    Color(0xFF4F46E5).copy(alpha = 0.12f * breath),
                    Color.Transparent
                ),
                center = glowCenter,
                radius = wideRadius
            ),
            radius = wideRadius,
            center = glowCenter
        )
        val tightRadius = minOf(w, h) * 0.72f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFA78BFA).copy(alpha = 0.26f * breath),
                    Color(0xFF60A5FA).copy(alpha = 0.10f * breath),
                    Color.Transparent
                ),
                center = glowCenter,
                radius = tightRadius
            ),
            radius = tightRadius,
            center = glowCenter
        )

        markPath.reset()
        markPath.moveTo(85.7f, 89.7f)
        markPath.cubicTo(90.4f, 93.2f, 97.4f, 90.9f, 90.9f, 84.4f)
        markPath.cubicTo(71.7f, 65.8f, 75.8f, 14.4f, 51.9f, 14.4f)
        markPath.cubicTo(28.0f, 14.4f, 32.0f, 65.8f, 12.8f, 84.4f)
        markPath.cubicTo(5.8f, 91.4f, 13.4f, 93.2f, 18.0f, 89.7f)
        markPath.cubicTo(36.1f, 77.4f, 34.9f, 55.9f, 51.9f, 55.9f)
        markPath.cubicTo(68.8f, 55.9f, 67.6f, 77.4f, 85.7f, 89.7f)
        markPath.close()

        withTransform({
            translate((w - 100f * s) / 2f, (h - 100f * s) / 2f)
            scale(s, s, Offset.Zero)
        }) {
            drawPath(
                path = markPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF93C5FD),
                        Color(0xFF818CF8),
                        Color(0xFF6D5AE6),
                        Color(0xFF4F46E5)
                    ),
                    start = Offset(22f, 14f),
                    end = Offset(86f, 92f)
                )
            )
            drawPath(
                path = markPath,
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFE0E7FF).copy(alpha = 0.56f),
                        Color(0xFF60A5FA).copy(alpha = 0.24f),
                        Color.Transparent
                    ),
                    center = Offset(48f, 28f),
                    radius = 52f
                )
            )
            drawPath(
                path = markPath,
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFC084FC).copy(alpha = 0.40f),
                        Color.Transparent
                    ),
                    center = Offset(78f, 76f),
                    radius = 44f
                )
            )
            if (animate && !reduceMotion) {
                val sweepPos = -30f + pulsePhase * 160f
                clipPath(markPath) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.28f),
                                Color.Transparent
                            ),
                            start = Offset(sweepPos - 26f, 0f),
                            end = Offset(sweepPos + 26f, 100f)
                        )
                    )
                }
            }
            drawPath(
                path = markPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.50f),
                        Color(0xFFA78BFA).copy(alpha = 0.18f)
                    ),
                    start = Offset(20f, 14f),
                    end = Offset(86f, 90f)
                ),
                style = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
