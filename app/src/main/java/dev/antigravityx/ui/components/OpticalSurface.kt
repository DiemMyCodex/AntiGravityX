package dev.antigravityx.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.LocalAgxColors
import dev.antigravityx.ui.theme.LocalReducedMotion
import dev.antigravityx.ui.theme.LocalThemePreset
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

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
                        val showAmbientOrbs = colors.backdropGlow.alpha > 0f
                        val topOrb = if (showAmbientOrbs) {
                            Brush.radialGradient(
                                colors = listOf(
                                    colors.backdropGlow,
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.22f, size.height * 0.16f),
                                radius = (size.minDimension * 0.65f).coerceAtLeast(1f),
                            )
                        } else {
                            null
                        }
                        val lowerOrb = if (showAmbientOrbs) {
                            Brush.radialGradient(
                                colors = listOf(
                                    colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.14f else 0.12f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.84f, size.height * 0.78f),
                                radius = (size.minDimension * 0.70f).coerceAtLeast(1f),
                            )
                        } else {
                            null
                        }
                        onDrawBehind {
                            drawRect(brush = baseGradient)
                            if (topOrb != null) drawRect(brush = topOrb)
                            if (lowerOrb != null) drawRect(brush = lowerOrb)
                        }
                    },
            )
        }

        content()
    }
}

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
    frostedBackdrop: Boolean = false,
    animateColors: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    shape: Shape? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAgxColors.current
    val reducedMotion = LocalReducedMotion.current
    val isClaudeDark = LocalThemePreset.current == ThemePreset.ClaudeDark
    val backdropState = LocalAgxBackdropState.current
    val safeCornerRadius = cornerRadius.coerceAtLeast(0.dp)
    val safeBlurRadius = blurRadius.coerceAtLeast(0.dp)
    val safeElevation = if (isClaudeDark) 0.dp else elevation.coerceAtLeast(0.dp)
    val safeBorderWidth = borderWidth.coerceAtLeast(0.dp)
    val surfaceShape = shape ?: remember(safeCornerRadius) { RoundedCornerShape(safeCornerRadius) }
    val useSampledFrost = !isClaudeDark && frostedBackdrop && backdropState != null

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
    val targetRimStart = if (isClaudeDark) {
        targetRimMid
    } else if (borderColor != Color.Unspecified) {
        borderColor.copy(alpha = (borderColor.alpha * 1.15f).coerceAtMost(1f))
    } else {
        colors.prismRimStart.copy(alpha = if (colors.isDark) 0.50f else 0.94f)
    }
    val targetRimEnd = if (isClaudeDark) {
        targetRimMid
    } else if (borderColor != Color.Unspecified) {
        borderColor.copy(alpha = (borderColor.alpha * 0.78f).coerceAtLeast(0.15f))
    } else {
        colors.prismRimEnd.copy(alpha = if (colors.isDark) 0.36f else 0.78f)
    }

    val animatedContainerColor: Color
    val animatedRimStart: Color
    val animatedRimMid: Color
    val animatedRimEnd: Color
    if (animateColors && !reducedMotion) {
        val colorSpec = remember { AgxMotion.standardSpec<Color>(reducedMotion = false) }
        animatedContainerColor = animateColorAsState(
            targetValue = targetContainerColor,
            animationSpec = colorSpec,
            label = "optical_container_color",
        ).value
        animatedRimStart = animateColorAsState(
            targetValue = targetRimStart,
            animationSpec = colorSpec,
            label = "optical_rim_start",
        ).value
        animatedRimMid = animateColorAsState(
            targetValue = targetRimMid,
            animationSpec = colorSpec,
            label = "optical_rim_mid",
        ).value
        animatedRimEnd = animateColorAsState(
            targetValue = targetRimEnd,
            animationSpec = colorSpec,
            label = "optical_rim_end",
        ).value
    } else {
        animatedContainerColor = targetContainerColor
        animatedRimStart = targetRimStart
        animatedRimMid = targetRimMid
        animatedRimEnd = targetRimEnd
    }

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
                this.shape = surfaceShape
                clip = true
                shadowElevation = safeElevation.toPx()
                ambientShadowColor = colors.scrim
                spotShadowColor = colors.scrim
            }
            .then(
                if (!useSampledFrost) {
                    Modifier.drawBehind {
                        drawRect(color = animatedContainerColor)
                    }
                } else {
                    Modifier
                },
            )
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
        if (useSampledFrost) {
            AgxSampledGlassBackdrop(
                backdropState = backdropState,
                modifier = Modifier.matchParentSize(),
                blurRadiusPx = (safeBlurRadius.value * 2.1f).coerceIn(28f, 48f),
                tintColor = animatedContainerColor.copy(alpha = 1f),
                tintAlpha = if (colors.isDark) 0.74f else 0.70f,
                fallbackAlpha = if (colors.isDark) 0.94f else 0.92f,
                foundationColor = colors.canvas,
                sheenAlpha = if (colors.isDark) 0.08f else 0.14f,
                blurEnabled = !reducedMotion,
            )
        }
        if (!isClaudeDark) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val sheenBrush = Brush.linearGradient(
                            colors = listOf(
                                colors.prismRimStart.copy(alpha = if (colors.isDark) 0.09f else 0.22f),
                                Color.Transparent,
                                colors.prismRimEnd.copy(alpha = if (colors.isDark) 0.06f else 0.11f),
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        )
                        val specularTopRim = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (colors.isDark) 0.16f else 0.58f),
                                Color.Transparent,
                            ),
                        )
                        val cornerPx = safeCornerRadius.toPx().coerceAtLeast(0f)
                        val insetPx = (safeBorderWidth.toPx() + 0.5f).coerceAtLeast(1f)
                        val customShapeUsed = shape != null
                        onDrawBehind {
                            if (!useSampledFrost) {
                                drawRect(brush = sheenBrush)
                            }
                            if (size.width > insetPx * 4f && size.height > insetPx * 4f) {
                                if (customShapeUsed) {
                                    val topInsetX = cornerPx.coerceAtLeast(insetPx)
                                    if (size.width > topInsetX * 2.4f) {
                                        drawLine(
                                            brush = specularTopRim,
                                            start = Offset(topInsetX, insetPx),
                                            end = Offset(size.width - topInsetX, insetPx),
                                            strokeWidth = 1.dp.toPx(),
                                            cap = StrokeCap.Round,
                                        )
                                    }
                                } else {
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
                        }
                    },
            )
        }

        Box(
            modifier = Modifier.padding(contentPadding),
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}

@Composable
fun OpticalPill(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    onClick: (() -> Unit)? = null,
    pressedScale: Float = 0.96f,
    contentAlignment: Alignment = Alignment.Center,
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
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun AgxFrostedBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissStart: (() -> Unit)? = null,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val colors = LocalAgxColors.current
    val reducedMotion = LocalReducedMotion.current
    val isClaudeDark = LocalThemePreset.current == ThemePreset.ClaudeDark
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val latestOnDismissStart by rememberUpdatedState(onDismissStart)
    val sheetProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val dragOffsetAnim = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var isDraggingSheet by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }

    val minUpOverscrollPx = with(density) { -24.dp.toPx() }
    val fallbackHiddenHeightPx = with(density) { 420.dp.toPx() }
    val dismissMinPx = with(density) { 108.dp.toPx() }
    val dismissMaxPx = with(density) { 196.dp.toPx() }
    val dismissVelocityPxPerSec = with(density) { 820.dp.toPx() }
    val minFlingDragPx = with(density) { 18.dp.toPx() }

    LaunchedEffect(reducedMotion, isClaudeDark) {
        if (reducedMotion) {
            sheetProgress.snapTo(1f)
        } else if (!isDismissing && sheetProgress.value < 1f) {
            sheetProgress.animateTo(
                1f,
                if (isClaudeDark) AgxMotion.ClaudeGlideFloat else AgxMotion.ondaSpring(),
            )
        }
    }

    fun animateDismiss(initialVelocityPxPerSec: Float = 0f) {
        if (isDismissing) return
        isDismissing = true
        isDraggingSheet = false
        latestOnDismissStart?.invoke()
        if (reducedMotion) {
            latestOnDismiss()
            return
        }
        scope.launch {
            val targetOffset = sheetHeightPx.coerceAtLeast(fallbackHiddenHeightPx)
            dragOffsetAnim.animateTo(
                targetValue = targetOffset,
                animationSpec = spring(
                    dampingRatio = 0.96f,
                    stiffness = 620f,
                    visibilityThreshold = 3f,
                ),
                initialVelocity = initialVelocityPxPerSec.coerceAtLeast(0f),
            )
            latestOnDismiss()
        }
    }

    fun applySheetDragDelta(deltaY: Float) {
        if (isDismissing) return
        val current = dragOffsetAnim.value
        val candidate = current + deltaY
        val clamped = if (candidate >= 0f) {
            candidate
        } else {
            val dampened = current + deltaY * 0.22f
            dampened.coerceIn(minUpOverscrollPx, 0f)
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            dragOffsetAnim.snapTo(clamped)
        }
    }

    fun settleDrag(velocityY: Float) {
        if (isDismissing) return
        isDraggingSheet = false
        val current = dragOffsetAnim.value
        val threshold = (sheetHeightPx * 0.26f).coerceIn(dismissMinPx, dismissMaxPx)
        if (current > threshold || (current > minFlingDragPx && velocityY > dismissVelocityPxPerSec)) {
            animateDismiss(velocityY)
        } else {
            scope.launch {
                dragOffsetAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = if (isClaudeDark) AgxMotion.ClaudeGlideFloat else AgxMotion.OndaBouncyFloat,
                    initialVelocity = velocityY.coerceIn(-2400f, 1200f),
                )
            }
        }
    }

    val sheetNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isDismissing || source != NestedScrollSource.UserInput) return Offset.Zero
                val current = dragOffsetAnim.value
                if (current > 0f && available.y < 0f) {
                    val consumedY = maxOf(available.y, -current)
                    val next = (current + consumedY).coerceAtLeast(0f)
                    isDraggingSheet = next > 0.5f
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        dragOffsetAnim.snapTo(next)
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (isDismissing || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y > 0f || (available.y < 0f && dragOffsetAnim.value < 0f)) {
                    isDraggingSheet = true
                    applySheetDragDelta(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isDismissing) return available
                if (dragOffsetAnim.value > 0f) {
                    settleDrag(available.y)
                    return available
                }
                if (dragOffsetAnim.value < 0f) {
                    settleDrag(0f)
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!isDismissing && dragOffsetAnim.value != 0f) {
                    settleDrag(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    BackHandler(onBack = { animateDismiss(0f) })

    val sheetCorner = AgxRadius.sheet.coerceAtLeast(0.dp)
    val sheetShape = remember(sheetCorner) {
        RoundedCornerShape(
            topStart = sheetCorner,
            topEnd = sheetCorner,
            bottomStart = 0.dp,
            bottomEnd = 0.dp,
        )
    }
    val handleScaleX by animateFloatAsState(
        targetValue = if (isDraggingSheet && !reducedMotion) 1.25f else 1f,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "agx_sheet_handle_scale",
    )
    val handleAlpha by animateFloatAsState(
        targetValue = if (isDraggingSheet) 1f else 0.72f,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "agx_sheet_handle_alpha",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val maxH = sheetHeightPx.coerceAtLeast(720f)
                val dragFrac = (dragOffsetAnim.value / maxH).coerceIn(0f, 1f)
                alpha = (sheetProgress.value * (1f - dragFrac)).coerceIn(0f, 1f)
            }
            .background(
                colors.scrim.copy(
                    alpha = when {
                        isClaudeDark -> 0.66f
                        colors.isDark -> 0.56f
                        else -> 0.36f
                    },
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { animateDismiss(0f) },
            ),
    ) {
        Box(
            modifier = modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 36.dp)
                .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                .nestedScroll(sheetNestedScroll)
                .graphicsLayer {
                    val p = sheetProgress.value.coerceIn(0f, 1f)
                    val maxH = sheetHeightPx.coerceAtLeast(720f)
                    val entryOffset = (1f - p) * maxH
                    val dragVal = dragOffsetAnim.value
                    val positiveDrag = dragVal.coerceAtLeast(0f)
                    val negativeDrag = (-dragVal).coerceAtLeast(0f)
                    val dragFrac = (positiveDrag / maxH).coerceIn(0f, 1f)
                    val rubberStretch = (negativeDrag / maxH) * 0.055f

                    transformOrigin = TransformOrigin(0.5f, 1f)
                    translationY = entryOffset + positiveDrag
                    val baseScale = (0.965f + 0.035f * p) * (1f - dragFrac * 0.025f)
                    scaleX = baseScale * (1f - rubberStretch * 0.25f)
                    scaleY = baseScale * (1f + rubberStretch)
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            OpticalSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = sheetCorner,
                blurRadius = 26.dp,
                elevation = AgxElevation.sheet,
                borderWidth = 1.dp,
                elevated = true,
                frostedBackdrop = true,
                shape = sheetShape,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = Color.Transparent,
                            shape = sheetShape,
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(reducedMotion) {
                                    val tracker = VelocityTracker()
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            tracker.resetTracking()
                                            isDraggingSheet = true
                                        },
                                        onDragEnd = {
                                            val velY = tracker.calculateVelocity().y
                                            tracker.resetTracking()
                                            settleDrag(velY)
                                        },
                                        onDragCancel = {
                                            tracker.resetTracking()
                                            settleDrag(0f)
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            tracker.addPosition(change.uptimeMillis, change.position)
                                            applySheetDragDelta(dragAmount)
                                        },
                                    )
                                }
                                .padding(top = 10.dp, bottom = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 40.dp, height = 4.dp)
                                    .graphicsLayer {
                                        scaleX = handleScaleX
                                        alpha = handleAlpha
                                    }
                                    .background(
                                        color = colors.borderHairline,
                                        shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
                                    ),
                            )
                        }
                        content { animateDismiss(0f) }
                    }
                }
            }
        }
    }
}

fun enableDialogWindowBlur(window: Window?, blurRadiusPx: Int = 56) {
    if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    runCatching {
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        val params = window.attributes
        params.blurBehindRadius = blurRadiusPx
        window.attributes = params
        window.setBackgroundBlurRadius(blurRadiusPx)
    }
}
