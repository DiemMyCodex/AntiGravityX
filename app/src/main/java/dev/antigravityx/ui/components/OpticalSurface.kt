package dev.antigravityx.ui.components

import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerCompositing
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.LocalAgxColors
import dev.antigravityx.ui.theme.LocalReducedMotion
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Quantized RenderEffect blur cache matching Onda Music's frosted dock blur pipeline.
 */
object AgxBlurEffectCache {
    private val composeCache = ConcurrentHashMap<Int, androidx.compose.ui.graphics.RenderEffect>()

    fun effectiveRadius(radius: Float): Float = if (Build.VERSION.SDK_INT <= 34) {
        radius.coerceAtMost(54f)
    } else {
        radius
    }

    fun get(
        radius: Float,
        tileMode: Shader.TileMode = Shader.TileMode.CLAMP,
    ): androidx.compose.ui.graphics.RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radius <= 0.5f) return null
        val effective = effectiveRadius(radius)
        val quant = when {
            effective <= 16f -> 0.5f
            effective <= 32f -> 1.0f
            effective <= 64f -> 2.0f
            else -> 4.0f
        }
        val step = (effective / quant).roundToInt().coerceAtLeast(1)
        val key = (step * 100) + (quant * 10).toInt() + tileMode.ordinal
        return composeCache.getOrPut(key) {
            val r = step * quant
            RenderEffect
                .createBlurEffect(r, r, tileMode)
                .asComposeRenderEffect()
        }
    }
}

@Stable
class AgxBackdropState {
    internal var renderNode by mutableStateOf<Any?>(null)
    internal var rootPosition: Offset = Offset.Zero
    internal var isRecording: Boolean = false
}

@Composable
fun rememberAgxBackdropState(): AgxBackdropState = remember { AgxBackdropState() }

val LocalAgxBackdropState = staticCompositionLocalOf<AgxBackdropState?> { null }

@RequiresApi(Build.VERSION_CODES.Q)
private fun backdropNodeFor(existing: Any?, width: Int, height: Int): Any =
    (existing as? RenderNode ?: RenderNode("AgxBackdrop")).apply {
        setPosition(0, 0, width, height)
    }

@RequiresApi(Build.VERSION_CODES.Q)
private fun backdropHasDisplayList(node: Any): Boolean = (node as RenderNode).hasDisplayList()

@RequiresApi(Build.VERSION_CODES.Q)
private fun backdropBegin(node: Any): android.graphics.Canvas = (node as RenderNode).beginRecording()

@RequiresApi(Build.VERSION_CODES.Q)
private fun backdropEnd(node: Any) {
    (node as RenderNode).endRecording()
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun android.graphics.Canvas.drawBackdrop(node: Any) {
    drawRenderNode(node as RenderNode)
}

/**
 * Records the underlying scrollable workspace into [state]'s hardware RenderNode so floating
 * frosted surfaces can sample and blur real underlying pixels cleanly without feedback loops.
 */
fun Modifier.agxBlurSource(
    state: AgxBackdropState,
    isActive: () -> Boolean = { true },
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return this
    return this
        .onGloballyPositioned { state.rootPosition = it.positionInWindow() }
        .drawWithCache {
            val w = size.width.toInt()
            val h = size.height.toInt()
            val node = if (w > 0 && h > 0) backdropNodeFor(state.renderNode, w, h) else null
            if (state.renderNode !== node) {
                state.renderNode = node
            }
            onDrawWithContent {
                val target = drawContext.canvas
                if (node == null || !isActive() || !target.nativeCanvas.isHardwareAccelerated) {
                    drawContent()
                    return@onDrawWithContent
                }
                drawContext.canvas = Canvas(backdropBegin(node))
                state.isRecording = true
                try {
                    drawContent()
                } finally {
                    state.isRecording = false
                    drawContext.canvas = target
                    backdropEnd(node)
                }
                target.nativeCanvas.drawBackdrop(node)
            }
        }
}

/**
 * Onda-style creamy frosted glass backdrop sampling [backdropState] behind the overlay,
 * applying quantized GPU RenderEffect blur + soft mist tint + subtle specular sheen.
 */
@Composable
fun AgxSampledGlassBackdrop(
    backdropState: AgxBackdropState?,
    modifier: Modifier = Modifier,
    blurRadiusPx: Float = 44f,
    tintColor: Color,
    tintAlpha: Float = 0.72f,
    fallbackAlpha: Float = 0.92f,
    foundationColor: Color,
    sheenAlpha: Float = 0.12f,
    blurEnabled: Boolean = true,
) {
    var surfacePos by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val pos = coords.positionInWindow()
                val dx = pos.x - surfacePos.x
                val dy = pos.y - surfacePos.y
                if (dx * dx + dy * dy > 0.25f) {
                    surfacePos = pos
                }
            }
            .clipToBounds()
            .graphicsLayer(),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null && blurEnabled) {
            val sheenBrush = remember(sheenAlpha) {
                if (sheenAlpha > 0f) {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = sheenAlpha),
                        0.42f to Color.Transparent,
                    )
                } else {
                    null
                }
            }
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = AgxBlurEffectCache.get(blurRadiusPx)
                        clip = true
                    }
                    .drawBehind {
                        drawRect(color = foundationColor)
                        val node = backdropState.renderNode
                        if (!backdropState.isRecording && node != null && backdropHasDisplayList(node)) {
                            val relX = surfacePos.x - backdropState.rootPosition.x
                            val relY = surfacePos.y - backdropState.rootPosition.y
                            translate(left = -relX, top = -relY) {
                                drawIntoCanvas { it.nativeCanvas.drawBackdrop(node) }
                            }
                        }
                    },
            )
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(color = tintColor.copy(alpha = tintAlpha))
                        if (sheenBrush != null) {
                            drawRect(brush = sheenBrush)
                        }
                    },
            )
        } else {
            val sheenBrush = remember(sheenAlpha) {
                if (sheenAlpha > 0f) {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = sheenAlpha * 0.75f),
                        0.38f to Color.Transparent,
                    )
                } else {
                    null
                }
            }
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(color = tintColor.copy(alpha = fallbackAlpha))
                        if (sheenBrush != null) {
                            drawRect(brush = sheenBrush)
                        }
                    },
            )
        }
    }
}

/**
 * Soft progressive frosted mist scrim & lens blur beneath floating top/bottom chrome, ported from
 * Onda Music's ProgressiveBlurBackground so scrolled cards dissolve smoothly without square cuts.
 */
enum class AgxBlurDirection {
    TOP_TO_BOTTOM,
    BOTTOM_TO_TOP,
}

private const val AGX_VARIABLE_BLUR_AGSL = """
uniform shader content;
uniform float2 dir;
uniform float2 size;
uniform float2 origin;
uniform float2 full;
uniform float maxRadius;
uniform float growDown;
uniform float ramp;
uniform float preSigma;

half4 main(float2 p) {
    float2 g = (p + origin) / full;
    float along = clamp(g.y, 0.0, 1.0);
    if (growDown < 0.5) { along = 1.0 - along; }
    float t = clamp(along / ramp, 0.0, 1.0);
    float r = maxRadius * t * t;
    float sigma = 0.57735 * r + 0.5;
    float rest = sigma * sigma - preSigma * preSigma;
    if (r < 0.5 || rest < 0.25) { return content.eval(p); }
    float stepPx = sqrt(rest) * 0.25;
    float4 sum = float4(0.0);
    float total = 0.0;
    for (int i = -10; i <= 10; i++) {
        float2 q = p + dir * (float(i) * stepPx);
        float inside = step(0.0, q.x) * step(q.x, size.x) * step(0.0, q.y) * step(q.y, size.y);
        float w = exp(-0.045 * float(i * i)) * inside;
        sum += float4(content.eval(q)) * w;
        total += w;
    }
    return half4(sum / max(total, 0.0001));
}
"""

private object AgxVariableBlurShaderHolder {
    var shader: Any? = null
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun getOrCreateVariableBlurShader(): RuntimeShader {
    val existing = AgxVariableBlurShaderHolder.shader as? RuntimeShader
    if (existing != null) return existing
    return RuntimeShader(AGX_VARIABLE_BLUR_AGSL).also { AgxVariableBlurShaderHolder.shader = it }
}

private const val AGX_BAND_GRID_PX = 4f
private const val AGX_MAX_PROGRESSIVE_BANDS = 3
private val AGX_STEP_RADIUS_THRESHOLDS = floatArrayOf(8f, 16f, 32f)

private class AgxProgressiveBand {
    var downscale = 1
    var start = 0f
    var end = 0f
    var captureStart = 0f
    var captureEnd = 0f
    var preSigma = 0f
}

private class AgxProgressiveBandPlan {
    val bands = Array(AGX_MAX_PROGRESSIVE_BANDS) { AgxProgressiveBand() }
    var count = 0
    private var cachedLength = -1f
    private var cachedRadius = -1f
    private var cachedRamp = -1f

    fun update(length: Float, radius: Float, ramp: Float) {
        if (length == cachedLength && radius == cachedRadius && ramp == cachedRamp) return
        cachedLength = length
        cachedRadius = radius
        cachedRamp = ramp

        val rampLength = max(ramp * length, 1f)
        fun radiusAt(pos: Float): Float {
            val t = (pos / rampLength).coerceIn(0f, 1f)
            return radius * t * t
        }
        fun downscaleFor(r: Float): Int = when {
            r <= 8f -> 1
            r <= 24f -> 2
            else -> 4
        }
        fun reachPx(r: Float, k: Int, preSigma: Float): Float {
            val sigma = 0.57735f * r / k + 0.5f
            return (3f * sigma + 3f * preSigma + 1f) * k
        }

        val starts = FloatArray(AGX_MAX_PROGRESSIVE_BANDS)
        val scales = IntArray(AGX_MAX_PROGRESSIVE_BANDS)
        count = 1
        starts[0] = 0f
        scales[0] = downscaleFor(0f)

        for (step in AGX_STEP_RADIUS_THRESHOLDS) {
            if (count == AGX_MAX_PROGRESSIVE_BANDS || step >= radius || radius <= 0.1f) break
            val k = downscaleFor(step)
            if (k == scales[count - 1]) continue
            val at = (rampLength * sqrt(step / radius) / AGX_BAND_GRID_PX).roundToInt() * AGX_BAND_GRID_PX
            if (at <= starts[count - 1] || at >= length) continue
            starts[count] = at
            scales[count] = k
            count += 1
        }

        for (i in 0 until count) {
            val band = bands[i]
            band.downscale = scales[i]
            band.start = starts[i]
            band.end = if (i + 1 < count) starts[i + 1] else length
            val strongest = 0.57735f * radiusAt(band.end) / band.downscale + 0.5f
            band.preSigma = (strongest * 0.15f).takeIf { it >= 0.6f } ?: 0f
            var before = 0f
            var after = 0f
            for (j in 0..12) {
                val a = band.start + (band.end - band.start) * j / 12f
                val r = reachPx(radiusAt(a), band.downscale, band.preSigma)
                before = max(before, r - (a - band.start))
                after = max(after, a + r - band.end)
            }
            band.captureStart = (floor((band.start - before) / AGX_BAND_GRID_PX) * AGX_BAND_GRID_PX).coerceAtLeast(0f)
            band.captureEnd = (ceil((band.end + after) / AGX_BAND_GRID_PX) * AGX_BAND_GRID_PX).coerceAtMost(length)
        }
    }
}

private class AgxCachedBandEffect {
    var downscale = 0
    var preSigma = 0f
    var maxRadius = 0f
    var full = Size.Zero
    var layerSize = IntSize.Zero
    var origin = Offset.Zero
    var growDown = false
    var ramp = 0f
    var mask: Brush? = null
    var effect: androidx.compose.ui.graphics.RenderEffect? = null
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun AgxCachedBandEffect.effectFor(
    band: AgxProgressiveBand,
    maxRadius: Float,
    full: Size,
    layerSize: IntSize,
    origin: Offset,
    growDown: Boolean,
    ramp: Float,
    mask: Brush?,
): androidx.compose.ui.graphics.RenderEffect {
    val current = effect
    if (current != null &&
        downscale == band.downscale &&
        preSigma == band.preSigma &&
        this.maxRadius == maxRadius &&
        this.full == full &&
        this.layerSize == layerSize &&
        this.origin == origin &&
        this.growDown == growDown &&
        this.ramp == ramp &&
        this.mask == mask
    ) {
        return current
    }
    downscale = band.downscale
    preSigma = band.preSigma
    this.maxRadius = maxRadius
    this.full = full
    this.layerSize = layerSize
    this.origin = origin
    this.growDown = growDown
    this.ramp = ramp
    this.mask = mask
    return buildAgxVariableBlurEffect(band, maxRadius, full, layerSize, origin, growDown, ramp, mask)
        .also { effect = it }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildAgxVariableBlurEffect(
    band: AgxProgressiveBand,
    maxRadius: Float,
    full: Size,
    layerSize: IntSize,
    origin: Offset,
    growDown: Boolean,
    ramp: Float,
    mask: Brush?,
): androidx.compose.ui.graphics.RenderEffect {
    val k = band.downscale.toFloat()
    val shader = getOrCreateVariableBlurShader()
    shader.setFloatUniform("size", layerSize.width.toFloat(), layerSize.height.toFloat())
    shader.setFloatUniform("origin", origin.x, origin.y)
    shader.setFloatUniform("full", full.width / k, full.height / k)
    shader.setFloatUniform("maxRadius", maxRadius / k)
    shader.setFloatUniform("growDown", if (growDown) 1f else 0f)
    shader.setFloatUniform("ramp", ramp.coerceIn(0.01f, 1f))
    shader.setFloatUniform("preSigma", band.preSigma)

    shader.setFloatUniform("dir", 1f, 0f)
    val horizontal = RenderEffect.createRuntimeShaderEffect(shader, "content")
    shader.setFloatUniform("dir", 0f, 1f)
    val vertical = RenderEffect.createRuntimeShaderEffect(shader, "content")

    val firstPass = if (band.preSigma > 0f) {
        val preRadius = ((band.preSigma - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
        val pre = RenderEffect.createBlurEffect(preRadius, preRadius, Shader.TileMode.CLAMP)
        RenderEffect.createChainEffect(horizontal, pre)
    } else {
        horizontal
    }
    val blurred = RenderEffect.createChainEffect(vertical, firstPass)
    val maskShader = (mask as? ShaderBrush)?.createShader(Size(full.width / k, full.height / k))
    val resolved = if (maskShader != null) {
        maskShader.setLocalMatrix(Matrix().apply { setTranslate(-origin.x, -origin.y) })
        RenderEffect.createBlendModeEffect(
            blurred,
            RenderEffect.createShaderEffect(maskShader),
            android.graphics.BlendMode.DST_IN,
        )
    } else {
        blurred
    }
    return resolved.asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgxProgressiveBlurBandsLayer(
    radius: () -> Float,
    mask: Brush?,
    growDown: Boolean,
    ramp: Float,
    modifier: Modifier = Modifier,
    drawContentBlock: DrawScope.(fullSize: Size) -> Unit,
) {
    val currentRadius by rememberUpdatedState(radius)
    val currentDraw by rememberUpdatedState(drawContentBlock)
    val l0 = rememberGraphicsLayer()
    val l1 = rememberGraphicsLayer()
    val l2 = rememberGraphicsLayer()
    val f0 = rememberGraphicsLayer()
    val f1 = rememberGraphicsLayer()
    val f2 = rememberGraphicsLayer()
    val layers = remember(l0, l1, l2) { arrayOf(l0, l1, l2) }
    val frames = remember(f0, f1, f2) { arrayOf(f0, f1, f2) }
    val plan = remember { AgxProgressiveBandPlan() }
    val effects = remember { Array(AGX_MAX_PROGRESSIVE_BANDS) { AgxCachedBandEffect() } }

    Box(modifier = modifier.clipToBounds()) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val full = size
                    val length = full.height
                    if (length <= 0f || full.minDimension <= 0f) return@drawBehind
                    val r = currentRadius()
                    if (r <= 0.5f) {
                        currentDraw(full)
                        return@drawBehind
                    }
                    val coarsest = if (r <= 8f) 1 else if (r <= 24f) 2 else 4
                    val maxRadius = (if (r / coarsest <= 16f) 0.5f else 1f).let { q ->
                        ((r / coarsest) / q).roundToInt().coerceAtLeast(1) * q * coarsest
                    }
                    plan.update(length, maxRadius, ramp)

                    for (i in 0 until plan.count) {
                        val band = plan.bands[i]
                        val k = band.downscale.toFloat()
                        val from = (if (growDown) band.captureStart else length - band.captureEnd)
                            .roundToInt().toFloat()
                        val to = if (growDown) band.captureEnd else length - band.captureStart
                        val shownFrom = if (growDown) band.start else length - band.end
                        val shownTo = if (growDown) band.end else length - band.start
                        val height = (to - from).coerceAtLeast(1f)
                        val layerSize = IntSize(
                            width = ceil(full.width / k).toInt().coerceAtLeast(1),
                            height = ceil(height / k).toInt().coerceAtLeast(1),
                        )

                        val layer = layers[i]
                        layer.record(layerSize) {
                            scale(1f / k, 1f / k, pivot = Offset.Zero) {
                                translate(left = 0f, top = -from) {
                                    currentDraw(full)
                                }
                            }
                        }
                        layer.renderEffect = effects[i].effectFor(
                            band = band,
                            maxRadius = maxRadius,
                            full = full,
                            layerSize = layerSize,
                            origin = Offset(0f, from / k),
                            growDown = growDown,
                            ramp = ramp,
                            mask = mask,
                        )
                        layer.clip = true
                        layer.compositingStrategy = LayerCompositing.Auto

                        val frame = frames[i]
                        frame.record(layerSize) { drawLayer(layer) }
                        frame.compositingStrategy = LayerCompositing.Offscreen
                        frame.pivotOffset = Offset.Zero
                        frame.scaleX = k
                        frame.scaleY = k
                        frame.topLeft = IntOffset(0, from.roundToInt())
                        frame.clip = true

                        clipRect(left = 0f, top = shownFrom, right = full.width, bottom = shownTo) {
                            drawLayer(frame)
                        }
                    }
                },
        )
    }
}

@Composable
fun AgxProgressiveBlurBackground(
    modifier: Modifier = Modifier,
    backdropState: AgxBackdropState? = null,
    direction: AgxBlurDirection = AgxBlurDirection.BOTTOM_TO_TOP,
    maxBlurRadius: Float = 28f,
    foundationColor: Color,
    tintColor: Color = foundationColor,
    blurEnabled: Boolean = true,
) {
    // Note: in screen coordinates top bar is blurred strongest at y=0 (bottom of band grows crisp)
    // and bottom dock is blurred strongest at y=height (top of band grows crisp).
    val isTopChrome = direction == AgxBlurDirection.TOP_TO_BOTTOM
    val growDown = !isTopChrome
    var headerPos by remember { mutableStateOf(Offset.Zero) }
    val safeSteps = 3
    val fade = 1f / safeSteps

    val mask = remember(isTopChrome, fade) {
        if (isTopChrome) {
            Brush.verticalGradient(0f to Color.Black, (1f - fade) to Color.Black, 1f to Color.Transparent)
        } else {
            Brush.verticalGradient(0f to Color.Transparent, fade to Color.Black, 1f to Color.Black)
        }
    }

    val scrimBrush = remember(isTopChrome, tintColor) {
        if (isTopChrome) {
            Brush.verticalGradient(
                0.00f to tintColor.copy(alpha = 0.96f),
                0.54f to tintColor.copy(alpha = 0.84f),
                0.82f to tintColor.copy(alpha = 0.44f),
                1.00f to Color.Transparent,
            )
        } else {
            Brush.verticalGradient(
                0.00f to Color.Transparent,
                0.24f to tintColor.copy(alpha = 0.20f),
                0.58f to tintColor.copy(alpha = 0.54f),
                1.00f to tintColor.copy(alpha = 0.88f),
            )
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val pos = coords.positionInWindow()
                val dx = pos.x - headerPos.x
                val dy = pos.y - headerPos.y
                if (dx * dx + dy * dy > 0.25f) {
                    headerPos = pos
                }
            }
            .clipToBounds(),
    ) {
        if (backdropState != null && blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AgxProgressiveBlurBandsLayer(
                radius = { maxBlurRadius },
                mask = mask,
                growDown = growDown,
                ramp = 0.88f,
                modifier = Modifier.fillMaxSize(),
            ) { fullSize ->
                drawRect(color = foundationColor, size = fullSize)
                val node = backdropState.renderNode
                if (!backdropState.isRecording && node != null && backdropHasDisplayList(node)) {
                    val relX = headerPos.x - backdropState.rootPosition.x
                    val relY = headerPos.y - backdropState.rootPosition.y
                    translate(left = -relX, top = -relY) {
                        drawIntoCanvas { it.nativeCanvas.drawBackdrop(node) }
                    }
                }
            }
        } else if (backdropState != null && blurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (i in 1..safeSteps) {
                val fraction = i.toFloat() / safeSteps
                val fadeStart = (i - 1).toFloat() / safeSteps
                val heightFraction = 1f - fadeStart
                if (heightFraction > 0f) {
                    val internalFade = (1f / safeSteps) / heightFraction
                    val stepMask = remember(isTopChrome, internalFade) {
                        if (isTopChrome) {
                            Brush.verticalGradient(
                                0f to Color.Black,
                                (1f - internalFade) to Color.Black,
                                1f to Color.Transparent,
                            )
                        } else {
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                internalFade to Color.Black,
                                1f to Color.Black,
                            )
                        }
                    }
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(heightFraction)
                            .align(if (isTopChrome) Alignment.TopCenter else Alignment.BottomCenter)
                            .graphicsLayer {
                                val r = maxBlurRadius * fraction * fraction
                                renderEffect = AgxBlurEffectCache.get(r)
                                compositingStrategy = CompositingStrategy.Offscreen
                                clip = true
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(brush = stepMask, blendMode = BlendMode.DstIn)
                            }
                            .drawBehind {
                                drawRect(color = foundationColor)
                                val node = backdropState.renderNode
                                if (!backdropState.isRecording && node != null && backdropHasDisplayList(node)) {
                                    val relX = headerPos.x - backdropState.rootPosition.x
                                    val relY = headerPos.y - backdropState.rootPosition.y
                                    translate(left = -relX, top = -relY) {
                                        drawIntoCanvas { it.nativeCanvas.drawBackdrop(node) }
                                    }
                                }
                            },
                    )
                }
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(brush = scrimBrush)
                },
        )
    }
}

@Composable
fun AgxProgressiveGlassScrim(
    modifier: Modifier = Modifier,
    topToBottom: Boolean = true,
    scrimColor: Color,
) {
    AgxProgressiveBlurBackground(
        modifier = modifier,
        backdropState = LocalAgxBackdropState.current,
        direction = if (topToBottom) AgxBlurDirection.TOP_TO_BOTTOM else AgxBlurDirection.BOTTOM_TO_TOP,
        maxBlurRadius = if (topToBottom) 36f else 28f,
        foundationColor = scrimColor,
        tintColor = scrimColor,
        blurEnabled = !LocalReducedMotion.current,
    )
}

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
    frostedBackdrop: Boolean = false,
    animateColors: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAgxColors.current
    val reducedMotion = LocalReducedMotion.current
    val backdropState = LocalAgxBackdropState.current
    val safeCornerRadius = cornerRadius.coerceAtLeast(0.dp)
    val safeBlurRadius = blurRadius.coerceAtLeast(0.dp)
    val safeElevation = elevation.coerceAtLeast(0.dp)
    val safeBorderWidth = borderWidth.coerceAtLeast(0.dp)
    val surfaceShape = remember(safeCornerRadius) { RoundedCornerShape(safeCornerRadius) }
    val useSampledFrost = frostedBackdrop && backdropState != null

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
                shape = surfaceShape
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
                    onDrawBehind {
                        if (!useSampledFrost) {
                            drawRect(brush = sheenBrush)
                        }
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
            contentAlignment = contentAlignment,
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

/**
 * In-window Onda frosted glass modal bottom sheet sampling [LocalAgxBackdropState] so every
 * sheet shares ComposerBar's creamy see-through backdrop blur, swipe-down spring dismiss,
 * smooth glide-down exit animation on button/scrim/back close, and system back support.
 */
@Composable
fun AgxFrostedBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val colors = LocalAgxColors.current
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val sheetProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            sheetProgress.snapTo(1f)
        } else if (!isDismissing && sheetProgress.value < 1f) {
            sheetProgress.animateTo(1f, AgxMotion.ondaSpring())
        }
    }

    fun animateDismiss() {
        if (isDismissing) return
        isDismissing = true
        if (reducedMotion) {
            latestOnDismiss()
            return
        }
        scope.launch {
            sheetProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
            latestOnDismiss()
        }
    }

    BackHandler(onBack = ::animateDismiss)

    val sheetCorner = AgxRadius.sheet.coerceAtLeast(0.dp)
    val sheetShape = remember(sheetCorner) {
        RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = sheetProgress.value.coerceIn(0f, 1f)
            }
            .background(colors.scrim.copy(alpha = if (colors.isDark) 0.56f else 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::animateDismiss,
            ),
    ) {
        Box(
            modifier = modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 36.dp)
                .graphicsLayer {
                    val p = sheetProgress.value.coerceIn(0f, 1f)
                    val hiddenOffset = size.height.coerceAtLeast(720f)
                    val entryOffset = (1f - p) * hiddenOffset
                    translationY = (entryOffset + dragOffsetPx).coerceAtLeast(0f)
                    val scale = 0.965f + 0.035f * p
                    scaleX = scale
                    scaleY = scale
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
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(reducedMotion) {
                                    detectVerticalDragGestures(
                                        onDragEnd = {
                                            if (dragOffsetPx > 120f) {
                                                animateDismiss()
                                            } else {
                                                dragOffsetPx = 0f
                                            }
                                        },
                                        onDragCancel = { dragOffsetPx = 0f },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                                        },
                                    )
                                }
                                .padding(top = 10.dp, bottom = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 40.dp, height = 4.dp)
                                    .background(
                                        color = colors.borderHairline.copy(alpha = 0.9f),
                                        shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
                                    ),
                            )
                        }
                        content(::animateDismiss)
                    }
                }
            }
        }
    }
}

/**
 * Enables native Android 12+ window blur behind Dialogs/Popups safely without crashing on older OEMs.
 */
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
