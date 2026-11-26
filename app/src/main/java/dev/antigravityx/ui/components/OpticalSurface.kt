package dev.antigravityx.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
 * GPU-only optical glass container with clamped corner/blur radii, luminous prism rim,
 * and Android 12+ RenderEffect sheen diffusion isolated to the background layer so
 * foreground typography stays crisp. Zero layout-bound animations; static 0fps at idle.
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
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAgxColors.current
    val safeCornerRadius = cornerRadius.coerceAtLeast(0.dp)
    val safeBlurRadius = blurRadius.coerceAtLeast(0.dp)
    val safeElevation = elevation.coerceAtLeast(0.dp)
    val safeBorderWidth = borderWidth.coerceAtLeast(0.dp)
    val surfaceShape = remember(safeCornerRadius) { RoundedCornerShape(safeCornerRadius) }
    val resolvedContainerColor = if (containerColor != Color.Unspecified) {
        containerColor
    } else if (elevated) {
        colors.surfaceGlassElevated
    } else {
        colors.surfaceGlass
    }

    val rimBrush = remember(
        colors.isDark,
        colors.prismRimStart,
        colors.borderHairline,
        colors.prismRimEnd,
    ) {
        Brush.linearGradient(
            colors = listOf(
                colors.prismRimStart.copy(alpha = if (colors.isDark) 0.42f else 0.90f),
                colors.borderHairline,
                colors.prismRimEnd.copy(alpha = if (colors.isDark) 0.36f else 0.75f),
            ),
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                shape = surfaceShape
                clip = true
                shadowElevation = safeElevation.toPx()
                ambientShadowColor = colors.scrim
                spotShadowColor = colors.scrim
            }
            .background(resolvedContainerColor)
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
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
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
                            colors.prismRimStart.copy(alpha = if (colors.isDark) 0.10f else 0.24f),
                            Color.Transparent,
                            colors.prismRimEnd.copy(alpha = if (colors.isDark) 0.08f else 0.14f),
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                    onDrawBehind {
                        drawRect(brush = sheenBrush)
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
 */
@Composable
fun OpticalPill(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAgxColors.current
    val resolvedFill = if (containerColor != Color.Unspecified) containerColor else colors.surfaceSubtle
    val resolvedBorder = if (borderColor != Color.Unspecified) borderColor else colors.borderHairline
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Box(
        modifier = modifier
            .graphicsLayer {
                shape = pillShape
                clip = true
            }
            .background(resolvedFill)
            .border(width = 1.dp, color = resolvedBorder, shape = pillShape)
            .padding(contentPadding),
        content = content,
    )
}
