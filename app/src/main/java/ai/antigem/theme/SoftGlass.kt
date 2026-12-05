package ai.antigem.theme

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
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
        if (liveBlur) {
            val (lift, alpha) = if (isDark) {
                when (level) {
                    GlassLevel.SUBTLE -> 0.10f to 0.22f
                    GlassLevel.CARD -> 0.11f to 0.28f
                    GlassLevel.ELEVATED -> 0.12f to 0.34f
                    GlassLevel.FLOATING -> 0.13f to 0.38f
                }
            } else {
                when (level) {
                    GlassLevel.SUBTLE -> 0.72f to 0.34f
                    GlassLevel.CARD -> 0.76f to 0.42f
                    GlassLevel.ELEVATED -> 0.80f to 0.48f
                    GlassLevel.FLOATING -> 0.84f to 0.54f
                }
            }
            return lerp(base.copy(alpha = 1f), Color.White, lift).copy(alpha = alpha)
        }
        val (lift, alpha) = if (isDark) {
            when (level) {
                GlassLevel.SUBTLE -> 0.09f to 0.34f
                GlassLevel.CARD -> 0.10f to 0.40f
                GlassLevel.ELEVATED -> 0.11f to 0.62f
                GlassLevel.FLOATING -> 0.12f to 0.70f
            }
        } else {
            when (level) {
                GlassLevel.SUBTLE -> 0.68f to 0.52f
                GlassLevel.CARD -> 0.74f to 0.60f
                GlassLevel.ELEVATED -> 0.80f to 0.76f
                GlassLevel.FLOATING -> 0.84f to 0.82f
            }
        }
        return lerp(base.copy(alpha = 1f), Color.White, lift).copy(alpha = alpha)
    }

    fun topBarColor(base: Color, isDark: Boolean, scrolledUnder: Boolean): Color {
        val alpha = when {
            isDark && scrolledUnder -> 0.48f
            isDark -> 0.26f
            scrolledUnder -> 0.68f
            else -> 0.42f
        }
        val lift = if (isDark) 0.10f else 0.75f
        return lerp(base.copy(alpha = 1f), Color.White, lift).copy(alpha = alpha)
    }

    fun sheenBrush(isDark: Boolean, level: GlassLevel = GlassLevel.CARD): Brush {
        val topAlpha = if (isDark) {
            when (level) {
                GlassLevel.SUBTLE -> 0.10f
                GlassLevel.CARD -> 0.13f
                GlassLevel.ELEVATED -> 0.16f
                GlassLevel.FLOATING -> 0.18f
            }
        } else {
            when (level) {
                GlassLevel.SUBTLE -> 0.36f
                GlassLevel.CARD -> 0.44f
                GlassLevel.ELEVATED -> 0.52f
                GlassLevel.FLOATING -> 0.58f
            }
        }
        val bottomCatch = if (isDark) 0.05f else 0.18f
        return Brush.verticalGradient(
            0f to Color.White.copy(alpha = topAlpha),
            0.38f to Color.Transparent,
            0.84f to Color.Transparent,
            1f to Color.White.copy(alpha = bottomCatch)
        )
    }

    fun borderBrush(isDark: Boolean, accent: Color? = null, level: GlassLevel = GlassLevel.CARD): Brush {
        val topHighlight = when {
            accent != null -> accent.copy(alpha = if (isDark) 0.62f else 0.55f)
            isDark -> when (level) {
                GlassLevel.SUBTLE -> Color.White.copy(alpha = 0.28f)
                GlassLevel.CARD -> Color.White.copy(alpha = 0.34f)
                GlassLevel.ELEVATED -> Color.White.copy(alpha = 0.42f)
                GlassLevel.FLOATING -> Color.White.copy(alpha = 0.48f)
            }
            else -> Color.White.copy(alpha = 0.88f)
        }
        val midRim = when {
            accent != null -> accent.copy(alpha = if (isDark) 0.24f else 0.22f)
            isDark -> Color.White.copy(alpha = 0.10f)
            else -> Color.Black.copy(alpha = 0.08f)
        }
        val bottomRim = when {
            accent != null -> accent.copy(alpha = if (isDark) 0.34f else 0.28f)
            isDark -> Color.White.copy(alpha = 0.22f)
            else -> Color.White.copy(alpha = 0.55f)
        }
        return Brush.verticalGradient(
            0f to topHighlight,
            0.48f to midRim,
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
    borderWidth: Dp = 1.dp,
    liveBlur: Boolean = false
): Modifier {
    val bg = SoftGlass.containerColor(baseColor, isDark, level, liveBlur)
    val sheen = SoftGlass.sheenBrush(isDark, level)
    return this
        .clip(shape)
        .background(bg, shape)
        .drawWithCache {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            val strokePx = borderWidth.toPx()
            val topLeft = when {
                accent != null -> accent.copy(alpha = if (isDark) 0.65f else 0.58f)
                isDark -> when (level) {
                    GlassLevel.SUBTLE -> Color.White.copy(alpha = 0.32f)
                    GlassLevel.CARD -> Color.White.copy(alpha = 0.38f)
                    GlassLevel.ELEVATED -> Color.White.copy(alpha = 0.48f)
                    GlassLevel.FLOATING -> Color.White.copy(alpha = 0.56f)
                }
                else -> Color.White.copy(alpha = 0.90f)
            }
            val mid = when {
                accent != null -> accent.copy(alpha = if (isDark) 0.22f else 0.20f)
                isDark -> Color.White.copy(alpha = 0.09f)
                else -> Color.Black.copy(alpha = 0.08f)
            }
            val bottomRight = when {
                accent != null -> accent.copy(alpha = if (isDark) 0.38f else 0.32f)
                isDark -> Color.White.copy(alpha = 0.26f)
                else -> Color.White.copy(alpha = 0.62f)
            }
            val rimBrush = Brush.linearGradient(
                0f to topLeft,
                0.48f to mid,
                1f to bottomRight,
                start = Offset.Zero,
                end = Offset(w, h)
            )
            val outline = shape.createOutline(size, layoutDirection, this)
            onDrawWithContent {
                drawRect(sheen)
                drawContent()
                if (strokePx > 0f) {
                    drawOutline(outline = outline, brush = rimBrush, style = Stroke(width = strokePx))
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
    blurRadius: Dp = 24.dp,
    useLiveBackdrop: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = isAppInDarkTheme()
    val backdrop = if (useLiveBackdrop && SoftGlass.supportsLiveBlur) LocalLiquidGlassBackdrop.current else null
    val hasLiveBlur = backdrop != null && backdrop.ready && !backdrop.isRecording && !backdrop.layer.isReleased
    var myPosInWindow by remember { mutableStateOf(Offset.Zero) }
    val resolvedContentColor = contentColorFor(MaterialTheme.colorScheme.surface)
    val contentColor = if (resolvedContentColor != Color.Unspecified) resolvedContentColor else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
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
                        if (blurRadius > 0.dp) Modifier.blur(blurRadius, BlurredEdgeTreatment.Rectangle)
                        else Modifier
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
                    val a1 = if (isDark) 0.18f else 0.14f
                    val a2 = if (isDark) 0.16f else 0.12f
                    val a3 = if (isDark) 0.12f else 0.10f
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
