package ai.antigem.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Shared spring & GPU-only motion tokens for Jetpack Compose UI.
 * All animated transforms read inside [graphicsLayer] and honor OS Reduce Motion.
 */
object MotionTokens {
    val SnappySpring = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = 500f
    )

    val GentleSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 380f
    )

    val ChipSpring = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 480f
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
        else fadeIn(animationSpec = tween(190)) +
            scaleIn(initialScale = 0.95f, animationSpec = tween(220)) +
            expandVertically(
                expandFrom = if (fromBottom) Alignment.Bottom else Alignment.Top,
                animationSpec = tween(220)
            )

    fun panelExit(towardsBottom: Boolean = true, reduceMotion: Boolean = false): ExitTransition =
        if (reduceMotion) fadeOut(snap())
        else fadeOut(animationSpec = tween(150)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(160)) +
            shrinkVertically(
                shrinkTowards = if (towardsBottom) Alignment.Bottom else Alignment.Top,
                animationSpec = tween(170)
            )

    fun sheetContentEnter(reduceMotion: Boolean = false): EnterTransition =
        if (reduceMotion) fadeIn(snap())
        else slideInVertically(initialOffsetY = { it / 6 }, animationSpec = SheetSpring) +
            fadeIn(tween(200))

    fun sheetContentExit(reduceMotion: Boolean = false): ExitTransition =
        if (reduceMotion) fadeOut(snap())
        else slideOutVertically(targetOffsetY = { it / 6 }, animationSpec = tween(160)) +
            fadeOut(tween(140))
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
            spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
        ),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
