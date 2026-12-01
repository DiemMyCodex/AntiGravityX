package dev.antigravityx.ui.motion

import androidx.compose.runtime.getValue
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.antigravityx.ui.theme.AgxTheme

/**
 * Centralized damped-spring presets for GPU-only micro-interactions,
 * toggles/pills, and sheets/drawers. Always pair with reduced-motion gates.
 */
object AgxMotion {
    const val StandardStiffness: Float = 480f
    const val StandardDamping: Float = 0.80f

    const val SnappyStiffness: Float = 600f
    const val SnappyDamping: Float = 0.85f

    const val GentleStiffness: Float = 320f
    const val GentleDamping: Float = 0.82f

    const val OndaStiffness: Float = 460f
    const val OndaDamping: Float = 0.72f

    const val ClaudeGlideStiffness: Float = 460f
    const val ClaudeGlideDamping: Float = 0.88f

    const val ClaudeCrispStiffness: Float = 560f
    const val ClaudeCrispDamping: Float = 0.90f

    val StandardFloat: SpringSpec<Float> = spring(
        dampingRatio = StandardDamping,
        stiffness = StandardStiffness,
    )

    val SnappyFloat: SpringSpec<Float> = spring(
        dampingRatio = SnappyDamping,
        stiffness = SnappyStiffness,
    )

    val GentleFloat: SpringSpec<Float> = spring(
        dampingRatio = GentleDamping,
        stiffness = GentleStiffness,
    )

    val OndaBouncyFloat: SpringSpec<Float> = spring(
        dampingRatio = OndaDamping,
        stiffness = OndaStiffness,
    )

    val ClaudeGlideFloat: SpringSpec<Float> = spring(
        dampingRatio = ClaudeGlideDamping,
        stiffness = ClaudeGlideStiffness,
    )

    val ClaudeCrispFloat: SpringSpec<Float> = spring(
        dampingRatio = ClaudeCrispDamping,
        stiffness = ClaudeCrispStiffness,
    )

    val StandardDp: SpringSpec<Dp> = spring(
        dampingRatio = StandardDamping,
        stiffness = StandardStiffness,
    )

    val SnappyDp: SpringSpec<Dp> = spring(
        dampingRatio = SnappyDamping,
        stiffness = SnappyStiffness,
    )

    val GentleDp: SpringSpec<Dp> = spring(
        dampingRatio = GentleDamping,
        stiffness = GentleStiffness,
    )

    val OndaBouncyDp: SpringSpec<Dp> = spring(
        dampingRatio = OndaDamping,
        stiffness = OndaStiffness,
    )

    val StandardIntOffset: SpringSpec<IntOffset> = spring(
        dampingRatio = StandardDamping,
        stiffness = StandardStiffness,
    )

    val GentleIntOffset: SpringSpec<IntOffset> = spring(
        dampingRatio = GentleDamping,
        stiffness = GentleStiffness,
    )

    val OndaBouncyIntOffset: SpringSpec<IntOffset> = spring(
        dampingRatio = OndaDamping,
        stiffness = OndaStiffness,
    )

    val StandardIntSize: SpringSpec<IntSize> = spring(
        dampingRatio = StandardDamping,
        stiffness = StandardStiffness,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    val SnappyIntSize: SpringSpec<IntSize> = spring(
        dampingRatio = SnappyDamping,
        stiffness = SnappyStiffness,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    val GentleIntSize: SpringSpec<IntSize> = spring(
        dampingRatio = GentleDamping,
        stiffness = GentleStiffness,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    val OndaBouncyIntSize: SpringSpec<IntSize> = spring(
        dampingRatio = OndaDamping,
        stiffness = OndaStiffness,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    val ClaudeGlideIntSize: SpringSpec<IntSize> = spring(
        dampingRatio = ClaudeGlideDamping,
        stiffness = ClaudeGlideStiffness,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    val ClaudeCrispIntSize: SpringSpec<IntSize> = spring(
        dampingRatio = ClaudeCrispDamping,
        stiffness = ClaudeCrispStiffness,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )

    fun <T> standardSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = StandardDamping,
        stiffness = StandardStiffness,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> snappySpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = SnappyDamping,
        stiffness = SnappyStiffness,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> gentleSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = GentleDamping,
        stiffness = GentleStiffness,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> ondaSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = OndaDamping,
        stiffness = OndaStiffness,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> claudeGlideSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = ClaudeGlideDamping,
        stiffness = ClaudeGlideStiffness,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> claudeCrispSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = ClaudeCrispDamping,
        stiffness = ClaudeCrispStiffness,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> standardSpec(
        reducedMotion: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else standardSpring(visibilityThreshold)

    fun <T> snappySpec(
        reducedMotion: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else snappySpring(visibilityThreshold)

    fun <T> gentleSpec(
        reducedMotion: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else gentleSpring(visibilityThreshold)

    fun <T> ondaSpec(
        reducedMotion: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else ondaSpring(visibilityThreshold)

    fun <T> claudeGlideSpec(
        reducedMotion: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else claudeGlideSpring(visibilityThreshold)

    fun <T> claudeCrispSpec(
        reducedMotion: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (reducedMotion) snap() else claudeCrispSpring(visibilityThreshold)

    fun snappyIntSizeSpec(reducedMotion: Boolean): FiniteAnimationSpec<IntSize> =
        if (reducedMotion) snap() else SnappyIntSize

    fun gentleIntSizeSpec(reducedMotion: Boolean): FiniteAnimationSpec<IntSize> =
        if (reducedMotion) snap() else GentleIntSize

    fun standardIntSizeSpec(reducedMotion: Boolean): FiniteAnimationSpec<IntSize> =
        if (reducedMotion) snap() else StandardIntSize

    fun claudeGlideIntSizeSpec(reducedMotion: Boolean): FiniteAnimationSpec<IntSize> =
        if (reducedMotion) snap() else ClaudeGlideIntSize

    fun claudeCrispIntSizeSpec(reducedMotion: Boolean): FiniteAnimationSpec<IntSize> =
        if (reducedMotion) snap() else ClaudeCrispIntSize
}

/**
 * Top-level convenience aliases for Onda fluid spring presets.
 */
val OndaBouncyFloat: SpringSpec<Float>
    get() = AgxMotion.OndaBouncyFloat

fun <T> ondaSpec(
    reducedMotion: Boolean,
    visibilityThreshold: T? = null,
): FiniteAnimationSpec<T> = AgxMotion.ondaSpec(
    reducedMotion = reducedMotion,
    visibilityThreshold = visibilityThreshold,
)

@Composable
fun rememberIsReducedMotion(override: Boolean = false): Boolean = override

/**
 * Returns a GPU-friendly scale State to be read inside Modifier.graphicsLayer { }.
 */
@Composable
fun rememberPressScaleState(
    pressed: Boolean,
    reducedMotion: Boolean,
    pressedScale: Float = 0.97f,
): State<Float> = animateFloatAsState(
    targetValue = if (pressed && !reducedMotion) pressedScale else 1f,
    animationSpec = when {
        reducedMotion -> snap()
        pressed -> AgxMotion.SnappyFloat
        else -> spring(
            dampingRatio = AgxMotion.OndaDamping,
            stiffness = 540f,
        )
    },
    label = "agx_press_scale",
)

/**
 * Reusable GPU-only tactile press scale modifier that defers reads to graphicsLayer
 * without triggering layout passes and respects AgxTheme.reducedMotion.
 */
@Composable
fun Modifier.agxPressScale(
    pressed: Boolean,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    reducedMotion: Boolean = AgxTheme.reducedMotion,
): Modifier {
    val scaleState = rememberPressScaleState(
        pressed = enabled && pressed,
        reducedMotion = reducedMotion,
        pressedScale = pressedScale,
    )
    return this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
        clip = false
    }
}

/**
 * Reusable GPU-only tactile press scale modifier driven by an InteractionSource
 * without triggering layout passes and respecting AgxTheme.reducedMotion.
 */
@Composable
fun Modifier.agxPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    reducedMotion: Boolean = AgxTheme.reducedMotion,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    return agxPressScale(
        pressed = pressed,
        pressedScale = pressedScale,
        enabled = enabled,
        reducedMotion = reducedMotion,
    )
}
