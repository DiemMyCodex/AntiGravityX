package ai.antigem.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.math.max

enum class GlassLevel {
    SUBTLE,
    CARD,
    ELEVATED,
    FLOATING
}

object SoftGlass {
    fun containerColor(base: Color, isDark: Boolean, level: GlassLevel = GlassLevel.CARD): Color {
        val (lift, alpha) = if (isDark) {
            when (level) {
                GlassLevel.SUBTLE -> 0.045f to 0.56f
                GlassLevel.CARD -> 0.06f to 0.72f
                GlassLevel.ELEVATED -> 0.075f to 0.80f
                GlassLevel.FLOATING -> 0.09f to 0.86f
            }
        } else {
            when (level) {
                GlassLevel.SUBTLE -> 0.50f to 0.64f
                GlassLevel.CARD -> 0.62f to 0.76f
                GlassLevel.ELEVATED -> 0.70f to 0.84f
                GlassLevel.FLOATING -> 0.78f to 0.89f
            }
        }
        return lerp(base.copy(alpha = 1f), Color.White, lift).copy(alpha = alpha)
    }

    fun topBarColor(base: Color, isDark: Boolean, scrolledUnder: Boolean): Color {
        val alpha = when {
            isDark && scrolledUnder -> 0.82f
            isDark -> 0.58f
            scrolledUnder -> 0.86f
            else -> 0.64f
        }
        val lift = if (isDark) 0.05f else 0.65f
        return lerp(base.copy(alpha = 1f), Color.White, lift).copy(alpha = alpha)
    }

    fun sheenBrush(isDark: Boolean, level: GlassLevel = GlassLevel.CARD): Brush {
        val topAlpha = if (isDark) {
            when (level) {
                GlassLevel.SUBTLE -> 0.05f
                GlassLevel.CARD -> 0.07f
                GlassLevel.ELEVATED -> 0.09f
                GlassLevel.FLOATING -> 0.11f
            }
        } else {
            when (level) {
                GlassLevel.SUBTLE -> 0.28f
                GlassLevel.CARD -> 0.38f
                GlassLevel.ELEVATED -> 0.48f
                GlassLevel.FLOATING -> 0.55f
            }
        }
        val bottomTint = if (isDark) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.06f)
        return Brush.verticalGradient(
            0f to Color.White.copy(alpha = topAlpha),
            0.48f to Color.Transparent,
            1f to bottomTint
        )
    }

    fun borderBrush(isDark: Boolean, accent: Color? = null, level: GlassLevel = GlassLevel.CARD): Brush {
        val topHighlight = when {
            accent != null -> accent.copy(alpha = if (isDark) 0.52f else 0.45f)
            isDark -> when (level) {
                GlassLevel.SUBTLE -> Color.White.copy(alpha = 0.13f)
                GlassLevel.CARD -> Color.White.copy(alpha = 0.16f)
                GlassLevel.ELEVATED -> Color.White.copy(alpha = 0.20f)
                GlassLevel.FLOATING -> Color.White.copy(alpha = 0.24f)
            }
            else -> Color.White.copy(alpha = 0.75f)
        }
        val midRim = when {
            accent != null -> accent.copy(alpha = if (isDark) 0.24f else 0.22f)
            isDark -> Color.White.copy(alpha = 0.06f)
            else -> Color.Black.copy(alpha = 0.07f)
        }
        val bottomRim = when {
            accent != null -> accent.copy(alpha = if (isDark) 0.18f else 0.16f)
            isDark -> Color.White.copy(alpha = 0.03f)
            else -> Color.Black.copy(alpha = 0.10f)
        }
        return Brush.verticalGradient(
            0f to topHighlight,
            0.45f to midRim,
            1f to bottomRim
        )
    }
}

fun Modifier.softGlass(
    shape: Shape,
    baseColor: Color,
    isDark: Boolean,
    level: GlassLevel = GlassLevel.CARD,
    accent: Color? = null,
    borderWidth: Dp = 1.dp
): Modifier {
    val bg = SoftGlass.containerColor(baseColor, isDark, level)
    val sheen = SoftGlass.sheenBrush(isDark, level)
    val stroke = SoftGlass.borderBrush(isDark, accent, level)
    return this
        .clip(shape)
        .background(bg, shape)
        .drawWithCache {
            onDrawBehind {
                drawRect(sheen)
            }
        }
        .border(BorderStroke(borderWidth, stroke), shape)
}

@Composable
fun Modifier.softGlassSurface(
    shape: Shape = RoundedCornerShape(16.dp),
    baseColor: Color = AppColors.card,
    level: GlassLevel = GlassLevel.CARD,
    accent: Color? = null,
    borderWidth: Dp = 1.dp
): Modifier {
    val isDark = isAppInDarkTheme()
    return softGlass(
        shape = shape,
        baseColor = baseColor,
        isDark = isDark,
        level = level,
        accent = accent,
        borderWidth = borderWidth
    )
}

@Composable
fun SoftGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    baseColor: Color = AppColors.card,
    level: GlassLevel = GlassLevel.CARD,
    accent: Color? = null,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit
) {
    val isDark = isAppInDarkTheme()
    Surface(
        modifier = modifier.softGlass(
            shape = shape,
            baseColor = baseColor,
            isDark = isDark,
            level = level,
            accent = accent,
            borderWidth = borderWidth
        ),
        shape = shape,
        color = Color.Transparent,
        shadowElevation = shadowElevation,
        content = content
    )
}

@Composable
fun Modifier.softGlassBackdrop(
    base: Color = MaterialTheme.colorScheme.background,
    accent: Color = AppColors.primary,
    secondaryAccent: Color = AppColors.info
): Modifier {
    val isDark = isAppInDarkTheme()
    return this.then(
        remember(isDark, base, accent, secondaryAccent) {
            Modifier.drawWithCache {
                val layer = obtainGraphicsLayer()
                layer.compositingStrategy = CompositingStrategy.Offscreen
                val w = size.width.toInt().coerceAtLeast(1)
                val h = size.height.toInt().coerceAtLeast(1)
                layer.record(size = IntSize(w, h)) {
                    drawRect(base)
                    val span = max(size.width, size.height).coerceAtLeast(1f)
                    val primaryAlpha = if (isDark) 0.085f else 0.07f
                    val secondaryAlpha = if (isDark) 0.065f else 0.055f
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = primaryAlpha), Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.10f),
                            radius = span * 0.72f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(secondaryAccent.copy(alpha = secondaryAlpha), Color.Transparent),
                            center = Offset(size.width * 0.14f, size.height * 0.86f),
                            radius = span * 0.68f
                        )
                    )
                }
                onDrawBehind {
                    drawLayer(layer)
                }
            }
        }
    )
}
