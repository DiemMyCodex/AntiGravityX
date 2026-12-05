package ai.antigem.theme

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max

enum class GlassLevel {
    SUBTLE,
    CARD,
    ELEVATED,
    FLOATING
}

@Stable
class LiquidGlassBackdropState(val layer: GraphicsLayer) {
    var rootInWindow by mutableStateOf(Offset.Zero)
    var ready by mutableStateOf(false)
    @Volatile var isRecording: Boolean = false
    @Volatile var hasRecorded: Boolean = false
}

val LocalLiquidGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

fun Modifier.recordLiquidGlassBackdrop(state: LiquidGlassBackdropState): Modifier = this
    .onGloballyPositioned { coords ->
        if (coords.isAttached && coords.size.width > 0 && coords.size.height > 0) {
            state.rootInWindow = coords.positionInWindow()
            state.ready = true
        }
    }
    .drawWithContent {
        if (size.width <= 0f || size.height <= 0f || state.isRecording || state.layer.isReleased) {
            drawContent()
            return@drawWithContent
        }
        state.isRecording = true
        try {
            state.layer.record {
                this@drawWithContent.drawContent()
            }
            state.hasRecorded = true
        } finally {
            state.isRecording = false
        }
        drawLayer(state.layer)
    }

object SoftGlass {
    val supportsLiveBlur: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun containerColor(
        base: Color,
        isDark: Boolean,
        level: GlassLevel = GlassLevel.CARD,
        liveBlur: Boolean = false
    ): Color {
        if (!isDark) {
            val alpha = when {
                liveBlur -> when (level) {
                    GlassLevel.SUBTLE -> 0.56f
                    GlassLevel.CARD -> 0.64f
                    GlassLevel.ELEVATED -> 0.72f
                    GlassLevel.FLOATING -> 0.78f
                }
                else -> when (level) {
                    GlassLevel.SUBTLE -> 0.72f
                    GlassLevel.CARD -> 0.78f
                    GlassLevel.ELEVATED -> 0.86f
                    GlassLevel.FLOATING -> 0.90f
                }
            }
            return base.copy(alpha = alpha)
        }
        // Flat dark glass tint (rgba(18, 22, 30, a)) without milky white mixing
        val darkGlassTint = Color(0xFF12161E)
        val alpha = if (liveBlur) {
            when (level) {
                GlassLevel.SUBTLE -> 0.30f
                GlassLevel.CARD -> 0.32f
                GlassLevel.ELEVATED -> 0.36f
                GlassLevel.FLOATING -> 0.40f
            }
        } else {
            when (level) {
                GlassLevel.SUBTLE -> 0.60f
                GlassLevel.CARD -> 0.68f
                GlassLevel.ELEVATED -> 0.76f
                GlassLevel.FLOATING -> 0.82f
            }
        }
        return darkGlassTint.copy(alpha = alpha)
    }

    fun topBarColor(base: Color, isDark: Boolean, scrolledUnder: Boolean): Color {
        if (!isDark) {
            return base.copy(alpha = if (scrolledUnder) 0.84f else 0.62f)
        }
        return Color(0xFF12161E).copy(alpha = if (scrolledUnder) 0.42f else 0.30f)
    }

    fun sheenBrush(isDark: Boolean, level: GlassLevel = GlassLevel.CARD): Brush =
        SolidColor(Color.Transparent)

    fun borderBrush(isDark: Boolean, accent: Color? = null, level: GlassLevel = GlassLevel.CARD): Brush {
        val edgeColor = when {
            accent != null -> accent.copy(alpha = if (isDark) 0.24f else 0.28f)
            isDark -> when (level) {
                GlassLevel.SUBTLE -> Color.White.copy(alpha = 0.10f)
                GlassLevel.CARD -> Color.White.copy(alpha = 0.11f)
                GlassLevel.ELEVATED -> Color.White.copy(alpha = 0.12f)
                GlassLevel.FLOATING -> Color.White.copy(alpha = 0.14f)
            }
            else -> Color.Black.copy(alpha = 0.08f)
        }
        return SolidColor(edgeColor)
    }
}

fun Modifier.softGlass(
    shape: Shape,
    baseColor: Color,
    isDark: Boolean,
    level: GlassLevel = GlassLevel.CARD,
    accent: Color? = null,
    borderWidth: Dp = 1.dp,
    liveBlur: Boolean = false
): Modifier {
    val bg = SoftGlass.containerColor(baseColor, isDark, level, liveBlur)
    val rimColor = when {
        accent != null -> accent.copy(alpha = if (isDark) 0.26f else 0.30f)
        isDark -> when (level) {
            GlassLevel.SUBTLE -> Color.White.copy(alpha = 0.10f)
            GlassLevel.CARD -> Color.White.copy(alpha = 0.11f)
            GlassLevel.ELEVATED -> Color.White.copy(alpha = 0.12f)
            GlassLevel.FLOATING -> Color.White.copy(alpha = 0.14f)
        }
        else -> Color.Black.copy(alpha = 0.08f)
    }
    val topInsetHighlight = if (isDark) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.45f)
    return this
        .clip(shape)
        .background(bg, shape)
        .drawWithCache {
            val strokePx = borderWidth.toPx()
            val topHighlightPx = 1.dp.toPx()
            val outline = shape.createOutline(size, layoutDirection, this)
            onDrawWithContent {
                drawContent()
                if (strokePx > 0f) {
                    drawOutline(outline = outline, color = rimColor, style = Stroke(width = strokePx))
                    drawLine(
                        color = topInsetHighlight,
                        start = Offset(0f, strokePx + topHighlightPx * 0.5f),
                        end = Offset(size.width, strokePx + topHighlightPx * 0.5f),
                        strokeWidth = topHighlightPx
                    )
                }
            }
        }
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
        borderWidth = borderWidth,
        liveBlur = false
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
    blurRadius: Dp = 32.dp,
    useLiveBackdrop: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = isAppInDarkTheme()
    val backdrop = if (useLiveBackdrop && SoftGlass.supportsLiveBlur) LocalLiquidGlassBackdrop.current else null
    val hasLiveBlur = backdrop != null && backdrop.ready && !backdrop.isRecording && !backdrop.layer.isReleased
    var myPosInWindow by remember { mutableStateOf(Offset.Zero) }
    val resolvedContentColor = contentColorFor(MaterialTheme.colorScheme.surface)
    val contentColor = if (resolvedContentColor != Color.Unspecified) resolvedContentColor else MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() }
    val backdropRenderEffect = remember(blurPx, isDark) {
        if (blurPx > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurEffect = AndroidRenderEffect.createBlurEffect(
                blurPx,
                blurPx,
                Shader.TileMode.CLAMP
            )
            val satMatrix = ColorMatrix().apply {
                setSaturation(if (isDark) 1.65f else 1.25f)
            }
            val satEffect = AndroidRenderEffect.createColorFilterEffect(
                ColorMatrixColorFilter(satMatrix)
            )
            AndroidRenderEffect.createChainEffect(satEffect, blurEffect).asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .then(
                if (shadowElevation > 0.dp) {
                    Modifier.shadow(
                        elevation = shadowElevation,
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.25f),
                        spotColor = Color.Black.copy(alpha = 0.25f)
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (hasLiveBlur) {
                    Modifier.onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            myPosInWindow = coords.positionInWindow()
                        }
                    }
                } else {
                    Modifier
                }
            )
            .clip(shape)
    ) {
        if (hasLiveBlur && backdrop != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clipToBounds()
                    .then(
                        if (backdropRenderEffect != null) {
                            Modifier.graphicsLayer {
                                renderEffect = backdropRenderEffect
                            }
                        } else if (blurRadius > 0.dp) {
                            Modifier.blur(blurRadius, BlurredEdgeTreatment.Rectangle)
                        } else {
                            Modifier
                        }
                    )
                    .drawBehind {
                        if (
                            size.width <= 0f || size.height <= 0f ||
                            !backdrop.hasRecorded || backdrop.isRecording || backdrop.layer.isReleased
                        ) return@drawBehind
                        val dx = backdrop.rootInWindow.x - myPosInWindow.x
                        val dy = backdrop.rootInWindow.y - myPosInWindow.y
                        translate(left = dx, top = dy) {
                            drawLayer(backdrop.layer)
                        }
                    }
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .softGlass(
                    shape = shape,
                    baseColor = baseColor,
                    isDark = isDark,
                    level = level,
                    accent = accent,
                    borderWidth = borderWidth,
                    liveBlur = hasLiveBlur
                )
        )
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

@Composable
fun Modifier.softGlassBackdrop(
    base: Color = MaterialTheme.colorScheme.background,
    accent: Color = AppColors.primary,
    secondaryAccent: Color = AppColors.info,
    tertiaryAccent: Color = AppColors.accentAlt
): Modifier {
    val isDark = isAppInDarkTheme()
    return this.then(
        remember(isDark, base, accent, secondaryAccent, tertiaryAccent) {
            Modifier.drawWithCache {
                val layer = obtainGraphicsLayer()
                layer.compositingStrategy = CompositingStrategy.Offscreen
                val w = size.width.toInt().coerceAtLeast(1)
                val h = size.height.toInt().coerceAtLeast(1)
                layer.record(size = IntSize(w, h)) {
                    drawRect(base)
                    val span = max(size.width, size.height).coerceAtLeast(1f)
                    val a1 = if (isDark) 0.24f else 0.14f
                    val a2 = if (isDark) 0.20f else 0.12f
                    val a3 = if (isDark) 0.15f else 0.10f
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = a1), Color.Transparent),
                            center = Offset(size.width * 0.86f, size.height * 0.12f),
                            radius = span * 0.68f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(secondaryAccent.copy(alpha = a2), Color.Transparent),
                            center = Offset(size.width * 0.15f, size.height * 0.58f),
                            radius = span * 0.65f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(tertiaryAccent.copy(alpha = a3), Color.Transparent),
                            center = Offset(size.width * 0.78f, size.height * 0.88f),
                            radius = span * 0.60f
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
