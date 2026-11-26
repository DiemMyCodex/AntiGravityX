package dev.antigravityx.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.TurnState
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val SPRITE_COLS = 11
private const val SPRITE_ROWS = 9

// Purple/Indigo Cat (11x9 pixel grid)
private val CAT_IDLE: Array<String> = arrayOf(
    ".1.......1.",
    ".141...141.",
    ".122111221.",
    ".123222321.",
    ".125626521.",
    ".122242221.",
    "..1232321.1",
    "..12222211.",
    "..11...11..",
)

private val CAT_BLINK: Array<String> = arrayOf(
    ".1.......1.",
    ".141...141.",
    ".122111221.",
    ".123222321.",
    ".126626621.",
    ".122242221.",
    "..1232321.1",
    "..12222211.",
    "..11...11..",
)

private val CAT_ACTIVE: Array<String> = arrayOf(
    ".1.......1.",
    ".141...141.",
    ".122111221.",
    ".123222321.",
    ".125626521.",
    ".1222422211",
    "..12323211.",
    "..1222221..",
    "..11...11..",
)

// Orange/Terracotta Robot (11x9 pixel grid)
private val ROBOT_IDLE: Array<String> = arrayOf(
    ".....6.....",
    ".....1.....",
    "..1111111..",
    ".132222221.",
    ".124545421.",
    ".124444421.",
    "..1232321..",
    ".112252211.",
    "...11.11...",
)

private val ROBOT_BLINK: Array<String> = arrayOf(
    ".....6.....",
    ".....1.....",
    "..1111111..",
    ".132222221.",
    ".124444421.",
    ".124444421.",
    "..1232321..",
    ".112252211.",
    "...11.11...",
)

private val ROBOT_ACTIVE: Array<String> = arrayOf(
    ".....6.....",
    ".....1.....",
    "..1111111..",
    ".132222221.",
    ".124454521.",
    ".124444421.",
    ".112323211.",
    "..1225221..",
    "...11.11...",
)

// Mini Crab (11x9 pixel grid)
private val CRAB_IDLE: Array<String> = arrayOf(
    "...........",
    ".11.....11.",
    "1221...1221",
    ".121414121.",
    "..1251521..",
    ".123222321.",
    ".122666221.",
    "..1122211..",
    ".1.1...1.1.",
)

private val CRAB_ACTIVE: Array<String> = arrayOf(
    ".1.......1.",
    "121.....121",
    ".121...121.",
    "..1141411..",
    "..1251521..",
    ".123222321.",
    ".122666221.",
    "..1122211..",
    "1..1...1..1",
)

/**
 * Obsidian-Prism-inspired trio of pixel-art mascots (orange/terracotta robot, purple/indigo cat,
 * mini crab) perched flush along the top edge of the composer bar with floating `+` pixel sparks
 * when active or thinking.
 *
 * Uses continuous GPU transform bob/wander (zero stair-step jitter) and smoothly eases activity
 * energy back to resting 0fps when idle, on error, or under reduced motion.
 */
@Composable
fun PixelMascotBar(
    turnState: TurnState,
    modifier: Modifier = Modifier,
    isTyping: Boolean = false,
    pixelSize: Dp = 2.dp,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val safePixelSize = pixelSize.coerceAtLeast(1.dp)

    val shouldAnimate = !reducedMotion && (
        turnState is TurnState.Thinking ||
            turnState is TurnState.Streaming ||
            turnState is TurnState.WaitingApproval ||
            isTyping
        )

    val activityEnergy = remember { Animatable(if (shouldAnimate) 1f else 0f) }
    val clockSecondsState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shouldAnimate, reducedMotion) {
        val target = if (shouldAnimate) 1f else 0f
        if (reducedMotion) {
            if (activityEnergy.value != 0f) {
                activityEnergy.snapTo(0f)
            }
        } else if (activityEnergy.value != target) {
            activityEnergy.animateTo(
                targetValue = target,
                animationSpec = AgxMotion.GentleFloat,
            )
        }
    }

    val needsFrameLoop by remember(shouldAnimate, reducedMotion) {
        derivedStateOf {
            !reducedMotion && (shouldAnimate || activityEnergy.value > 0.002f || activityEnergy.isRunning)
        }
    }

    LaunchedEffect(needsFrameLoop) {
        if (!needsFrameLoop) {
            if (!shouldAnimate && activityEnergy.value <= 0.002f) {
                clockSecondsState.floatValue = 0f
            }
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    clockSecondsState.floatValue = (clockSecondsState.floatValue + dt) % 120f
                }
                lastNanos = frameNanos
            }
        }
    }

    val statusDescription = remember(turnState, isTyping) {
        when {
            turnState is TurnState.Thinking -> "Pixel mascots thinking"
            turnState is TurnState.Streaming -> "Pixel mascots streaming response"
            turnState is TurnState.WaitingApproval -> "Pixel mascots waiting for approval"
            turnState is TurnState.Error -> "Pixel mascots error status"
            isTyping -> "Pixel mascots watching input"
            else -> "Pixel mascots idle"
        }
    }

    val catOutline = if (colors.isDark) Color(0xFF1F0A38) else Color(0xFF3B0764)
    val catPalette = remember(catOutline) {
        mapOf(
            '1' to catOutline,
            '2' to Color(0xFF7C3AED),
            '3' to Color(0xFFC4B5FD),
            '4' to Color(0xFFF472B6),
            '5' to Color(0xFFFEF08A),
            '6' to Color(0xFF111827),
        )
    }

    val robotBeaconColor = when (turnState) {
        is TurnState.Error -> colors.error
        is TurnState.WaitingApproval -> colors.warning
        is TurnState.Streaming -> colors.success
        is TurnState.Thinking -> colors.accentSecondary
        is TurnState.Idle -> colors.accentPrismBlue
    }
    val robotOutline = if (colors.isDark) Color(0xFF1E1B18) else Color(0xFF431407)
    val robotPalette = remember(robotOutline, robotBeaconColor) {
        mapOf(
            '1' to robotOutline,
            '2' to Color(0xFFEA580C),
            '3' to Color(0xFFFDBA74),
            '4' to Color(0xFF1C1917),
            '5' to Color(0xFF38BDF8),
            '6' to robotBeaconColor,
        )
    }

    val crabOutline = if (colors.isDark) Color(0xFF450A0A) else Color(0xFF7F1D1D)
    val crabPalette = remember(crabOutline) {
        mapOf(
            '1' to crabOutline,
            '2' to Color(0xFFEF4444),
            '3' to Color(0xFFFCA5A5),
            '4' to Color(0xFFFFFFFF),
            '5' to Color(0xFF111827),
            '6' to Color(0xFFFED7AA),
        )
    }

    val sparkPrimary = Color(0xFFF59E0B)
    val sparkSecondary = colors.accentSecondary
    val shadowColor = colors.scrim.copy(alpha = if (colors.isDark) 0.42f else 0.16f)
    val barHeight = (safePixelSize * (SPRITE_ROWS + 6)).coerceAtLeast(30.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(min = 120.dp)
            .height(barHeight)
            .semantics { contentDescription = statusDescription }
            .graphicsLayer { clip = false },
        contentAlignment = Alignment.BottomStart,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .graphicsLayer { clip = false },
        ) {
            val px = floor(safePixelSize.toPx()).coerceAtLeast(2f)
            val spriteW = SPRITE_COLS * px
            val spriteH = SPRITE_ROWS * px
            val baselineY = floor(size.height - spriteH).coerceAtLeast(0f)
            val gap = floor(px * 5.0f).coerceAtLeast(8f)
            val startX = floor(12.dp.coerceAtLeast(0.dp).toPx())

            val t = clockSecondsState.floatValue
            val energy = if (reducedMotion) 0f else activityEnergy.value.coerceIn(0f, 1f)
            val hasMotion = energy > 0.002f

            val isCatBlinking = hasMotion && ((t % 3.4f) > 3.24f)
            val isRobotBlinking = hasMotion && (((t + 1.4f) % 3.8f) > 3.66f)
            val altFrame = hasMotion && when (turnState) {
                is TurnState.Streaming -> ((t * 5.2f).toInt() % 2 == 1)
                is TurnState.Thinking -> ((t * 2.4f).toInt() % 2 == 1)
                is TurnState.WaitingApproval -> ((t * 1.5f).toInt() % 2 == 1)
                else -> false
            }

            // Smooth continuous GPU-translated hops & wander (zero integer stair-step jitter)
            val (catWanderX, catHopY) = computeMascotMotion(
                energy = energy,
                turnState = turnState,
                isTyping = isTyping,
                clockSeconds = t,
                phaseOffset = 0f,
                pixelStep = px,
                mascotIndex = 0,
            )
            val (robotWanderX, robotHopY) = computeMascotMotion(
                energy = energy,
                turnState = turnState,
                isTyping = isTyping,
                clockSeconds = t,
                phaseOffset = 0.95f,
                pixelStep = px,
                mascotIndex = 1,
            )
            val (crabWanderX, crabHopY) = computeMascotMotion(
                energy = energy,
                turnState = turnState,
                isTyping = isTyping,
                clockSeconds = t,
                phaseOffset = 1.90f,
                pixelStep = px,
                mascotIndex = 2,
            )

            val catSprite = when {
                isCatBlinking -> CAT_BLINK
                altFrame && (turnState is TurnState.Streaming || turnState is TurnState.Thinking) -> CAT_ACTIVE
                else -> CAT_IDLE
            }
            val robotSprite = when {
                isRobotBlinking -> ROBOT_BLINK
                altFrame -> ROBOT_ACTIVE
                else -> ROBOT_IDLE
            }
            val crabSprite = if (altFrame && turnState is TurnState.Streaming) CRAB_ACTIVE else CRAB_IDLE

            val catX = startX
            val robotX = floor(catX + spriteW + gap)
            val crabX = floor(robotX + spriteW + gap)
            val shadowY = floor(size.height - px * 0.5f)

            drawMascotWithShadow(
                grid = catSprite,
                palette = catPalette,
                originX = catX,
                originY = baselineY,
                wanderX = catWanderX,
                hopY = catHopY,
                pixelPx = px,
                shadowY = shadowY,
                shadowColor = shadowColor,
            )
            drawMascotWithShadow(
                grid = robotSprite,
                palette = robotPalette,
                originX = robotX,
                originY = baselineY,
                wanderX = robotWanderX,
                hopY = robotHopY,
                pixelPx = px,
                shadowY = shadowY,
                shadowColor = shadowColor,
            )
            drawMascotWithShadow(
                grid = crabSprite,
                palette = crabPalette,
                originX = crabX,
                originY = baselineY,
                wanderX = crabWanderX,
                hopY = crabHopY,
                pixelPx = px,
                shadowY = shadowY,
                shadowColor = shadowColor,
            )

            // Subtle floating `+` pixel sparks when active/thinking (like reference screenshots)
            if (energy > 0.02f && (turnState.isActive || isTyping)) {
                drawFloatingPlusSpark(
                    centerX = catX + spriteW * 0.5f + catWanderX,
                    baseY = baselineY - catHopY - px * 2.5f,
                    pixelPx = px,
                    clockSeconds = t,
                    phaseOffset = 0.0f,
                    energy = energy,
                    color = sparkPrimary,
                )
                if (turnState is TurnState.Thinking || turnState is TurnState.Streaming) {
                    drawFloatingPlusSpark(
                        centerX = robotX + spriteW * 0.5f + robotWanderX,
                        baseY = baselineY - robotHopY - px * 2.5f,
                        pixelPx = px,
                        clockSeconds = t,
                        phaseOffset = 0.55f,
                        energy = energy,
                        color = sparkPrimary,
                    )
                    drawFloatingPlusSpark(
                        centerX = crabX + spriteW * 0.5f + crabWanderX,
                        baseY = baselineY - crabHopY - px * 2.0f,
                        pixelPx = px,
                        clockSeconds = t,
                        phaseOffset = 1.15f,
                        energy = energy,
                        color = sparkSecondary,
                    )
                }
            }
        }
    }
}

private fun computeMascotMotion(
    energy: Float,
    turnState: TurnState,
    isTyping: Boolean,
    clockSeconds: Float,
    phaseOffset: Float,
    pixelStep: Float,
    mascotIndex: Int,
): Pair<Float, Float> {
    if (energy <= 0.002f) return 0f to 0f
    return when (turnState) {
        is TurnState.Streaming -> {
            val arc = abs(sin((clockSeconds * 4.4f + phaseOffset).toDouble())).toFloat().pow(0.78f)
            val hop = arc * pixelStep * 2.8f * energy
            val wander = sin((clockSeconds * 1.4f + phaseOffset).toDouble()).toFloat() * pixelStep * 1.6f * energy
            wander to hop
        }
        is TurnState.Thinking -> {
            val arc = abs(sin((clockSeconds * 2.6f + phaseOffset).toDouble())).toFloat().pow(0.85f)
            val hop = arc * pixelStep * 1.9f * energy
            val wander = sin((clockSeconds * 0.9f + phaseOffset).toDouble()).toFloat() * pixelStep * 1.8f * energy
            wander to hop
        }
        is TurnState.WaitingApproval -> {
            if (mascotIndex == 1) {
                val arc = abs(sin((clockSeconds * 2.2f).toDouble())).toFloat()
                val hop = arc * pixelStep * 1.6f * energy
                0f to hop
            } else {
                val bob = (0.5f + 0.5f * cos((clockSeconds * 1.6f + phaseOffset).toDouble())).toFloat()
                0f to (bob * pixelStep * 0.45f * energy)
            }
        }
        is TurnState.Idle -> {
            if (isTyping && mascotIndex == 0) {
                val arc = abs(sin((clockSeconds * 3.4f).toDouble())).toFloat()
                val hop = arc * pixelStep * 1.3f * energy
                val wander = sin((clockSeconds * 1.2f).toDouble()).toFloat() * pixelStep * 0.9f * energy
                wander to hop
            } else {
                0f to 0f
            }
        }
        is TurnState.Error -> 0f to 0f
    }
}

private fun DrawScope.drawMascotWithShadow(
    grid: Array<String>,
    palette: Map<Char, Color>,
    originX: Float,
    originY: Float,
    wanderX: Float,
    hopY: Float,
    pixelPx: Float,
    shadowY: Float,
    shadowColor: Color,
) {
    // Contact shadow tracks horizontal wander and subtly shrinks as mascot hops higher
    val hopScale = (1f - (hopY / (pixelPx * 6f)).coerceIn(0f, 0.35f))
    val shadowW = pixelPx * (SPRITE_COLS - 4) * hopScale
    val shadowCenterX = originX + wanderX + (SPRITE_COLS * pixelPx) * 0.5f
    drawRect(
        color = shadowColor.copy(alpha = shadowColor.alpha * hopScale),
        topLeft = Offset(shadowCenterX - shadowW * 0.5f, shadowY),
        size = Size(shadowW, (pixelPx * 0.5f).coerceAtLeast(1f)),
    )

    withTransform({
        translate(left = wanderX, top = -hopY)
    }) {
        drawPixelSprite(
            grid = grid,
            palette = palette,
            originX = originX,
            originY = originY,
            pixelPx = pixelPx,
        )
    }
}

private fun DrawScope.drawFloatingPlusSpark(
    centerX: Float,
    baseY: Float,
    pixelPx: Float,
    clockSeconds: Float,
    phaseOffset: Float,
    energy: Float,
    color: Color,
) {
    val cycle = ((clockSeconds * 0.75f + phaseOffset) % 1f + 1f) % 1f
    val alpha = (sin(cycle * PI).toFloat().coerceIn(0f, 1f) * 0.92f * energy).coerceIn(0f, 1f)
    if (alpha <= 0.02f) return

    val floatY = baseY - cycle * pixelPx * 5.2f
    val swayX = centerX + sin((clockSeconds * 2.2f + phaseOffset * 3f).toDouble()).toFloat() * pixelPx * 0.8f
    val sparkColor = color.copy(alpha = alpha)
    val arm = pixelPx

    withTransform({
        translate(left = swayX - arm * 0.5f, top = floatY - arm * 0.5f)
    }) {
        drawRect(color = sparkColor, topLeft = Offset(0f, -arm), size = Size(arm, arm * 3f))
        drawRect(color = sparkColor, topLeft = Offset(-arm, 0f), size = Size(arm * 3f, arm))
    }
}

private fun DrawScope.drawPixelSprite(
    grid: Array<String>,
    palette: Map<Char, Color>,
    originX: Float,
    originY: Float,
    pixelPx: Float,
) {
    val pixelSize = Size(pixelPx, pixelPx)
    for (row in grid.indices) {
        val line = grid[row]
        val y = floor(originY + row * pixelPx)
        for (col in line.indices) {
            val ch = line[col]
            if (ch == '.') continue
            val color = palette[ch] ?: continue
            drawRect(
                color = color,
                topLeft = Offset(floor(originX + col * pixelPx), y),
                size = pixelSize,
            )
        }
    }
}
