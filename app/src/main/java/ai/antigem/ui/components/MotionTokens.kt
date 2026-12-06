package ai.antigem.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Shared spring & GPU-only motion tokens for Jetpack Compose UI.
 * All animated transforms read inside [graphicsLayer] or draw phases and honor OS Reduce Motion.
 */
object MotionTokens {
    /** Strong ease-out curve for crisp, immediate UI entrances and exits. */
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

    /** Smooth ease-in-out curve for on-screen morphs and transitions. */
    val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

    /** Natural sheet/drawer curve with zero sluggish tail. */
    val EaseDrawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    val SnappySpring = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = 500f
    )

    val CrispSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 540f
    )

    val DetentSpring = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 460f
    )

    val GentleSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 380f
    )

    val ChipSpring = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 480f
    )

    val DpSpring = spring<Dp>(
        dampingRatio = 0.84f,
        stiffness = 440f
    )

    val SheetSpring = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = 420f
    )

    val SizeSpring = spring<IntSize>(
        dampingRatio = 0.86f,
        stiffness = 420f
    )

    val PlacementSpring = spring<IntOffset>(
        dampingRatio = 0.84f,
        stiffness = 460f
    )

    fun areAnimationsEnabled(context: Context): Boolean = runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale > 0f && ValueAnimator.areAnimatorsEnabled()
    }.getOrDefault(true)

    fun <T> finiteSpec(reduceMotion: Boolean, normal: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else normal

    fun <T> spec(reduceMotion: Boolean, normal: AnimationSpec<T>): AnimationSpec<T> =
        if (reduceMotion) snap() else normal

    fun panelEnter(fromBottom: Boolean = true, reduceMotion: Boolean = false): EnterTransition =
        if (reduceMotion) fadeIn(snap())
        else fadeIn(animationSpec = tween(180, easing = EaseOut)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(210, easing = EaseOut)) +
            expandVertically(
                expandFrom = if (fromBottom) Alignment.Bottom else Alignment.Top,
                animationSpec = tween(210, easing = EaseOut)
            )

    fun panelExit(towardsBottom: Boolean = true, reduceMotion: Boolean = false): ExitTransition =
        if (reduceMotion) fadeOut(snap())
        else fadeOut(animationSpec = tween(140, easing = EaseOut)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(150, easing = EaseOut)) +
            shrinkVertically(
                shrinkTowards = if (towardsBottom) Alignment.Bottom else Alignment.Top,
                animationSpec = tween(160, easing = EaseOut)
            )

    fun sheetContentEnter(reduceMotion: Boolean = false): EnterTransition =
        if (reduceMotion) fadeIn(snap())
        else slideInVertically(initialOffsetY = { it / 6 }, animationSpec = SheetSpring) +
            fadeIn(tween(190, easing = EaseOut))

    fun sheetContentExit(reduceMotion: Boolean = false): ExitTransition =
        if (reduceMotion) fadeOut(snap())
        else slideOutVertically(targetOffsetY = { it / 6 }, animationSpec = tween(150, easing = EaseOut)) +
            fadeOut(tween(130, easing = EaseOut))

    fun fabEnter(reduceMotion: Boolean = false): EnterTransition =
        if (reduceMotion) fadeIn(snap())
        else fadeIn(tween(170, easing = EaseOut)) +
            scaleIn(initialScale = 0.86f, animationSpec = CrispSpring) +
            slideInVertically(initialOffsetY = { it / 3 }, animationSpec = tween(200, easing = EaseOut))

    fun fabExit(reduceMotion: Boolean = false): ExitTransition =
        if (reduceMotion) fadeOut(snap())
        else fadeOut(tween(130, easing = EaseOut)) +
            scaleOut(targetScale = 0.86f, animationSpec = tween(130, easing = EaseOut)) +
            slideOutVertically(targetOffsetY = { it / 3 }, animationSpec = tween(140, easing = EaseOut))

    fun badgePopEnter(reduceMotion: Boolean = false): EnterTransition =
        if (reduceMotion) fadeIn(snap())
        else fadeIn(tween(150, easing = EaseOut)) +
            scaleIn(initialScale = 0.88f, animationSpec = CrispSpring)

    fun badgePopExit(reduceMotion: Boolean = false): ExitTransition =
        if (reduceMotion) fadeOut(snap())
        else fadeOut(tween(110, easing = EaseOut)) +
            scaleOut(targetScale = 0.90f, animationSpec = tween(110, easing = EaseOut))

    fun pillSwapTransition(reduceMotion: Boolean = false): ContentTransform =
        if (reduceMotion) {
            fadeIn(snap()) togetherWith fadeOut(snap())
        } else {
            (fadeIn(tween(170, easing = EaseOut)) +
                scaleIn(initialScale = 0.95f, animationSpec = tween(180, easing = EaseOut)))
                .togetherWith(
                    fadeOut(tween(120, easing = EaseOut)) +
                        scaleOut(targetScale = 0.95f, animationSpec = tween(120, easing = EaseOut))
                )
        }
}

@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    var reduceMotion by remember(context) {
        mutableStateOf(!MotionTokens.areAnimationsEnabled(context))
    }
    DisposableEffect(context) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduceMotion = !MotionTokens.areAnimationsEnabled(context)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(uri, false, observer)
        }
        onDispose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }
    return reduceMotion
}

@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.965f
): Modifier {
    val reduceMotion = rememberReduceMotion()
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reduceMotion) pressedScale else 1f,
        animationSpec = MotionTokens.spec(
            reduceMotion,
            MotionTokens.CrispSpring
        ),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Staggered GPU-only entrance for list items and cards.
 * Uses EaseOut translation + subtle scale (`0.975f -> 1f`) capped so long lists remain immediate.
 */
@Composable
fun Modifier.staggeredEntrance(
    index: Int,
    maxStagger: Int = 8,
    offsetDp: Dp = 10.dp,
    initialScale: Float = 0.975f,
    stepDelayMs: Long = 24L
): Modifier {
    val reduceMotion = rememberReduceMotion()
    var appeared by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            appeared = true
        } else {
            val delayMs = index.coerceIn(0, maxStagger) * stepDelayMs
            if (delayMs > 0L) delay(delayMs)
            appeared = true
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = MotionTokens.spec(reduceMotion, tween(210, easing = MotionTokens.EaseOut)),
        label = "staggered_entrance"
    )
    val startOffsetPx = with(LocalDensity.current) { offsetDp.toPx() }
    return this.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * startOffsetPx
        val s = initialScale + (1f - initialScale) * progress
        scaleX = s
        scaleY = s
    }
}

/**
 * Subtle GPU breathing indicator for active status dots and live badges.
 */
@Composable
fun Modifier.breathePulse(
    enabled: Boolean = true,
    minAlpha: Float = 0.52f,
    maxAlpha: Float = 1f,
    minScale: Float = 0.94f,
    maxScale: Float = 1.06f,
    durationMs: Int = 1800
): Modifier {
    val reduceMotion = rememberReduceMotion()
    if (!enabled || reduceMotion) return this
    val infinite = rememberInfiniteTransition(label = "breathe_pulse")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = MotionTokens.EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe_phase"
    )
    return this.graphicsLayer {
        alpha = minAlpha + (maxAlpha - minAlpha) * phase
        val s = minScale + (maxScale - minScale) * phase
        scaleX = s
        scaleY = s
    }
}

/**
 * Restrained diagonal specular shimmer sweep drawn on top of clipped glass or progress surfaces.
 * Automatically becomes a no-op when [enabled] is false or OS Reduce Motion is enabled.
 */
@Composable
fun Modifier.shimmerSweep(
    enabled: Boolean = true,
    color: Color = Color.White,
    maxAlpha: Float = 0.14f,
    durationMs: Int = 1350,
    delayBetweenMs: Int = 2600
): Modifier {
    val reduceMotion = rememberReduceMotion()
    if (!enabled || reduceMotion) return this
    val totalMs = durationMs + delayBetweenMs
    val infinite = rememberInfiniteTransition(label = "shimmer_sweep")
    val progress by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                this.durationMillis = totalMs
                -0.35f at 0 using LinearEasing
                1.35f at durationMs using MotionTokens.EaseInOut
                1.35f at totalMs using LinearEasing
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_progress"
    )
    return this.drawWithContent {
        drawContent()
        val p = progress
        if (p in -0.30f..1.30f && size.width > 0f && size.height > 0f) {
            val band = (size.width * 0.42f).coerceAtLeast(size.height)
            val startX = p * size.width - band * 0.5f
            val brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    color.copy(alpha = maxAlpha),
                    Color.Transparent
                ),
                start = Offset(startX, 0f),
                end = Offset(startX + band, size.height)
            )
            drawRect(brush = brush)
        }
    }
}

/**
 * Draws a crisp top-lit specular glass catch inside a card's bounds without RenderNode shadow bleed.
 */
fun Modifier.glassSpecularEdge(
    cornerRadius: Dp,
    accent: Color? = null,
    isActive: Boolean = false,
    isDark: Boolean = true
): Modifier = this.drawWithCache {
    val radiusPx = cornerRadius.toPx().coerceAtLeast(0f)
    val strokePx = (if (isActive) 1.25.dp else 0.75.dp).toPx()
    val topSheenBrush = if (isActive && accent != null) {
        Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = if (isDark) 0.16f else 0.08f),
                Color.Transparent
            ),
            startY = 0f,
            endY = (size.height * 0.48f).coerceAtLeast(1f)
        )
    } else if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.055f),
                Color.Transparent
            ),
            startY = 0f,
            endY = (size.height * 0.35f).coerceAtLeast(1f)
        )
    } else null

    val rimColor = when {
        isActive && accent != null -> accent.copy(alpha = if (isDark) 0.42f else 0.32f)
        isDark -> Color.White.copy(alpha = 0.10f)
        else -> Color.White.copy(alpha = 0.45f)
    }
    val rimBrush = Brush.verticalGradient(
        colors = listOf(rimColor, Color.Transparent),
        startY = 0f,
        endY = (size.height * 0.65f).coerceAtLeast(1f)
    )

    onDrawWithContent {
        drawContent()
        if (topSheenBrush != null) {
            drawRoundRect(
                brush = topSheenBrush,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        }
        drawRoundRect(
            brush = rimBrush,
            cornerRadius = CornerRadius(radiusPx, radiusPx),
            style = Stroke(width = strokePx)
        )
    }
}
