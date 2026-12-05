package ai.antigem.ui.components

import android.animation.ValueAnimator
import android.content.Context
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset

/**
 * Shared 120fps spring & GPU-only motion tokens for Jetpack Compose UI.
 * All animated transforms read inside [graphicsLayer] to avoid recomposition.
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

    val PlacementSpring = spring<IntOffset>(
        dampingRatio = 0.84f,
        stiffness = 460f
    )

    fun areAnimationsEnabled(context: Context): Boolean = runCatching {
        ValueAnimator.areAnimatorsEnabled()
    }.getOrDefault(true)

    fun panelEnter(fromBottom: Boolean = true): EnterTransition =
        fadeIn(animationSpec = tween(190)) +
            scaleIn(initialScale = 0.95f, animationSpec = tween(220)) +
            expandVertically(
                expandFrom = if (fromBottom) Alignment.Bottom else Alignment.Top,
                animationSpec = tween(220)
            )

    fun panelExit(towardsBottom: Boolean = true): ExitTransition =
        fadeOut(animationSpec = tween(150)) +
            scaleOut(targetScale = 0.96f, animationSpec = tween(160)) +
            shrinkVertically(
                shrinkTowards = if (towardsBottom) Alignment.Bottom else Alignment.Top,
                animationSpec = tween(170)
            )
}

@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.97f
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
