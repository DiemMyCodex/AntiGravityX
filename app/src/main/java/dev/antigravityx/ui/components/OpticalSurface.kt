package dev.antigravityx.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.LocalAgxColors
import dev.antigravityx.ui.theme.LocalReducedMotion

/**
 * Static iridescent pastel/prism backdrop with GPU-only RenderEffect diffusion
 * on Android 12+ (API 31+). Renders at 0fps when idle (zero active animation loops).
 */
@Composable
fun OpticalBackdrop(
    modifier: Modifier = Modifier,
    wallpaperOpacity: Float = 1f,
    blurRadius: Dp = AgxElevation.backdropBlurRadius,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAgxColors.current
    val reducedMotion = LocalReducedMotion.current
    val safeBlurRadius = blurRadius.coerceAtLeast(0.dp)
    val clampedOpacity = wallpaperOpacity.coerceIn(0f, 1f)

    Box(
        modifier = modifier.background(colors.canvas),
    ) {
        if (clampedOpacity > 0.001f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = clampedOpacity
                        val blurPx = safeBlurRadius.toPx()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f && !reducedMotion) {
                            renderEffect = RenderEffect.createBlurEffect(
                                blurPx,
                                blurPx,
                                Shader.TileMode.CLAMP,
                            ).asComposeRenderEffect()
                        }
                    }
                    .drawWithCache {
                        val baseGradient = Brush.linearGradient(
                            colors = listOf(
                                colors.backdropStart,
                                colors.backdropMid,
                                colors.backdropEnd,
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height),
                        )
                        val topOrb = Brush.radialGradient(
                            colors = listOf(
                                colors.backdropGlow,
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.22f, size.height * 0.16f),
                            radius = (size.minDimension * 0.65f).coerceAtLeast(1f),
                        )
                        val lowerOrb = Brush.radialGradient(
                            colors = listOf(
                                colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.14f else 0.12f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.84f, size.height * 0.78f),
                            radius = (size.minDimension * 0.70f).coerceAtLeast(1f),
                        )
                        onDrawBehind {
                            drawRect(brush = baseGradient)
                            drawRect(brush = topOrb)
                            drawRect(brush = lowerOrb)
                        }
                    },
            )
        }

        content()
    }
}

/**
 * GPU-only optical glass container with clamped corner/blur radii, crisp specular prism rim,
 * animated border/glass tints, optional GPU press scale when clickable, and Android 12+
 * RenderEffect sheen diffusion isolated to the background layer so foreground typography stays
 * sharp. Zero layout-bound animations; static 0fps at idle.
 */
@Composable
fun OpticalSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = AgxRadius.lg,
    blurRadius: Dp = AgxElevation.glassBlurRadius,
    elevation: Dp = AgxElevation.card,
    borderWidth: Dp = 1.dp,
    elevated: Boolean = false,
    containerColor: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    borderColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    pressedScale: Float = 0.985f,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAgxColors.current
    val reducedMotion = LocalReducedMotion.current
    val safeCornerRadius = cornerRadius.coerceAtLeast(0.dp)
    val safeBlurRadius = blurRadius.coerceAtLeast(0.dp)
    val safeElevation = elevation.coerceAtLeast(0.dp)
    val safeBorderWidth = borderWidth.coerceAtLeast(0.dp)
    val surfaceShape = remember(safeCornerRadius) { RoundedCornerShape(safeCornerRadius) }

    val targetContainerColor = if (containerColor != Color.Unspecified) {
        containerColor
    } else if (elevated) {
        colors.surfaceGlassElevated
    } else {
        colors.surfaceGlass
    }
    val targetRimMid = if (borderColor != Color.Unspecified) {
        borderColor
    } else {
        colors.borderHairline
    }
    val targetRimStart = if (borderColor != Color.Unspecified) {
        borderColor.copy(alpha = (borderColor.alpha * 1.15f).coerceAtMost(1f))
    } else {
        colors.prismRimStart.copy(alpha = if (colors.isDark) 0.50f else 0.94f)
    }
    val targetRimEnd = if (borderColor != Color.Unspecified) {
        borderColor.copy(alpha = (borderColor.alpha * 0.78f).coerceAtLeast(0.15f))
    } else {
        colors.prismRimEnd.copy(alpha = if (colors.isDark) 0.36f else 0.78f)
    }

    val colorSpec = remember(reducedMotion) {
        AgxMotion.standardSpec<Color>(reducedMotion = reducedMotion)
    }
    val animatedContainerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = colorSpec,
        label = "optical_container_color",
    )
    val animatedRimStart by animateColorAsState(
        targetValue = targetRimStart,
        animationSpec = colorSpec,
        label = "optical_rim_start",
    )
    val animatedRimMid by animateColorAsState(
        targetValue = targetRimMid,
        animationSpec = colorSpec,
        label = "optical_rim_mid",
    )
    val animatedRimEnd by animateColorAsState(
        targetValue = targetRimEnd,
        animationSpec = colorSpec,
        label = "optical_rim_end",
    )

    val interactionSource = if (onClick != null) {
        remember { MutableInteractionSource() }
    } else {
        null
    }
    val pressed = if (interactionSource != null) {
        interactionSource.collectIsPressedAsState().value
    } else {
        false
    }
    val pressScale = if (onClick != null) {
        rememberPressScaleState(
            pressed = pressed,
            reducedMotion = reducedMotion,
            pressedScale = pressedScale,
        ).value
    } else {
        1f
    }

    val rimBrush = remember(animatedRimStart, animatedRimMid, animatedRimEnd) {
        Brush.verticalGradient(
            colors = listOf(
                animatedRimStart,
                animatedRimMid,
                animatedRimEnd,
            ),
        )
    }

    val clickableModifier = if (onClick != null && interactionSource != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                shape = surfaceShape
                clip = true
                shadowElevation = safeElevation.toPx()
                ambientShadowColor = colors.scrim
                spotShadowColor = colors.scrim
            }
            .drawBehind {
                drawRect(color = animatedContainerColor)
            }
            .then(clickableModifier)
            .then(
                if (safeBorderWidth > 0.dp) {
                    Modifier.border(
                        width = safeBorderWidth,
                        brush = rimBrush,
                        shape = surfaceShape,
                    )
                } else {
                    Modifier
                },
            ),
        propagateMinConstraints = true,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val blurPx = safeBlurRadius.toPx()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f && !reducedMotion) {
                        renderEffect = RenderEffect.createBlurEffect(
                            blurPx,
                            blurPx,
                            Shader.TileMode.CLAMP,
                        ).asComposeRenderEffect()
                    }
                }
                .drawWithCache {
                    val sheenBrush = Brush.linearGradient(
                        colors = listOf(
                            colors.prismRimStart.copy(alpha = if (colors.isDark) 0.12f else 0.28f),
                            Color.Transparent,
                            colors.prismRimEnd.copy(alpha = if (colors.isDark) 0.08f else 0.14f),
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    val specularTopRim = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (colors.isDark) 0.18f else 0.65f),
                            Color.Transparent,
                        ),
                    )
                    val cornerPx = safeCornerRadius.toPx().coerceAtLeast(0f)
                    val insetPx = (safeBorderWidth.toPx() + 0.5f).coerceAtLeast(1f)
                    onDrawBehind {
                        drawRect(brush = sheenBrush)
                        if (size.width > insetPx * 4f && size.height > insetPx * 4f) {
                            drawRoundRect(
                                brush = specularTopRim,
                                topLeft = Offset(insetPx, insetPx),
                                size = Size(
                                    width = (size.width - insetPx * 2f).coerceAtLeast(0f),
                                    height = (size.height - insetPx * 2f).coerceAtLeast(0f),
                                ),
                                cornerRadius = CornerRadius(
                                    (cornerPx - insetPx).coerceAtLeast(0f),
                                    (cornerPx - insetPx).coerceAtLeast(0f),
                                ),
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        }
                    }
                },
        )

        Box(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Compact optical pill container for chips, status badges, and effort selectors.
 * Smoothly animates fill/border color changes and supports optional GPU press scale.
 */
@Composable
fun OpticalPill(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    onClick: (() -> Unit)? = null,
    pressedScale: Float = 0.96f,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAgxColors.current
    val reducedMotion = LocalReducedMotion.current
    val resolvedFill = if (containerColor != Color.Unspecified) containerColor else colors.surfaceSubtle
    val resolvedBorder = if (borderColor != Color.Unspecified) borderColor else colors.borderHairline
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    val colorSpec = remember(reducedMotion) {
        AgxMotion.standardSpec<Color>(reducedMotion = reducedMotion)
    }
    val animatedFill by animateColorAsState(
        targetValue = resolvedFill,
        animationSpec = colorSpec,
        label = "optical_pill_fill",
    )
    val animatedBorder by animateColorAsState(
        targetValue = resolvedBorder,
        animationSpec = colorSpec,
        label = "optical_pill_border",
    )

    val interactionSource = if (onClick != null) {
        remember { MutableInteractionSource() }
    } else {
        null
    }
    val pressed = if (interactionSource != null) {
        interactionSource.collectIsPressedAsState().value
    } else {
        false
    }
    val pressScale = if (onClick != null) {
        rememberPressScaleState(
            pressed = pressed,
            reducedMotion = reducedMotion,
            pressedScale = pressedScale,
        ).value
    } else {
        1f
    }

    val clickableModifier = if (onClick != null && interactionSource != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                shape = pillShape
                clip = true
            }
            .drawBehind {
                drawRect(color = animatedFill)
            }
            .then(clickableModifier)
            .border(width = 1.dp, color = animatedBorder, shape = pillShape)
            .padding(contentPadding),
        content = content,
    )
}
