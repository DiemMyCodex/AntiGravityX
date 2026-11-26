package dev.antigravityx.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.TurnState
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val SPRITE_COLS = 11
private const val SPRITE_ROWS = 9

// Purple Cat (11x9 pixel grid)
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

// Orange Robot (11x9 pixel grid)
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
 * Obsidian-Prism-inspired trio of pixel-art mascots (purple cat, orange robot, mini crab)
 * rendered with integer-snapped [DrawScope.drawRect] grids perched flush along the top
 * edge of the composer bar.
 *
 * Strictly freezes at 0fps when [turnState] is [TurnState.Idle] (and [isTyping] is false),
 * when [turnState] is [TurnState.Error], or when [AgxTheme.reducedMotion] is true.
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

    val clockSecondsState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) {
            clockSecondsState.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    clockSecondsState.floatValue = (clockSecondsState.floatValue + dt) % 60f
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
    val robotOutline = if (colors.isDark) Color(0xFF0F172A) else Color(0xFF1E293B)
    val robotPalette = remember(robotOutline, robotBeaconColor) {
        mapOf(
            '1' to robotOutline,
            '2' to Color(0xFFF97316),
            '3' to Color(0xFFFDBA74),
            '4' to Color(0xFF0F172A),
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

    val shadowColor = colors.scrim.copy(alpha = if (colors.isDark) 0.42f else 0.16f)
    val barHeight = (safePixelSize * (SPRITE_ROWS + 4)).coerceAtLeast(26.dp)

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
                .height(barHeight),
        ) {
            val px = floor(safePixelSize.toPx()).coerceAtLeast(2f)
            val spriteW = SPRITE_COLS * px
            val spriteH = SPRITE_ROWS * px
            val baselineY = floor(size.height - spriteH).coerceAtLeast(0f)
            val gap = floor(px * 4.5f).coerceAtLeast(6f)
            val startX = floor(14.dp.coerceAtLeast(0.dp).toPx())

            val t = clockSecondsState.floatValue
            val isBlinking = shouldAnimate && ((t % 3.2f) > 3.04f)
            val altFrame = shouldAnimate && when (turnState) {
                is TurnState.Streaming -> ((t * 6.0f).toInt() % 2 == 1)
                is TurnState.Thinking -> ((t * 2.5f).toInt() % 2 == 1)
                is TurnState.WaitingApproval -> ((t * 1.5f).toInt() % 2 == 1)
                else -> false
            }

            // Compute integer-snapped vertical hop offsets (0px when idle or reducedMotion)
            val catHop = computeMascotHopPx(
                shouldAnimate = shouldAnimate,
                turnState = turnState,
                isTyping = isTyping,
                clockSeconds = t,
                phaseOffset = 0f,
                pixelStep = px,
                mascotIndex = 0,
            )
            val robotHop = computeMascotHopPx(
                shouldAnimate = shouldAnimate,
                turnState = turnState,
                isTyping = isTyping,
                clockSeconds = t,
                phaseOffset = 0.85f,
                pixelStep = px,
                mascotIndex = 1,
            )
            val crabHop = computeMascotHopPx(
                shouldAnimate = shouldAnimate,
                turnState = turnState,
                isTyping = isTyping,
                clockSeconds = t,
                phaseOffset = 1.70f,
                pixelStep = px,
                mascotIndex = 2,
            )

            val catSprite = when {
                isBlinking -> CAT_BLINK
                altFrame && (turnState is TurnState.Streaming || turnState is TurnState.Thinking) -> CAT_ACTIVE
                else -> CAT_IDLE
            }
            val robotSprite = if (altFrame) ROBOT_ACTIVE else ROBOT_IDLE
            val crabSprite = if (altFrame && turnState is TurnState.Streaming) CRAB_ACTIVE else CRAB_IDLE

            val catX = startX
            val robotX = floor(catX + spriteW + gap)
            val crabX = floor(robotX + spriteW + gap)

            drawPixelSprite(
                grid = catSprite,
                palette = catPalette,
                originX = catX,
                originY = floor(baselineY - catHop),
                pixelPx = px,
                shadowY = floor(size.height - px * 0.5f),
                shadowColor = shadowColor,
            )
            drawPixelSprite(
                grid = robotSprite,
                palette = robotPalette,
                originX = robotX,
                originY = floor(baselineY - robotHop),
                pixelPx = px,
                shadowY = floor(size.height - px * 0.5f),
                shadowColor = shadowColor,
            )
            drawPixelSprite(
                grid = crabSprite,
                palette = crabPalette,
                originX = crabX,
                originY = floor(baselineY - crabHop),
                pixelPx = px,
                shadowY = floor(size.height - px * 0.5f),
                shadowColor = shadowColor,
            )
        }
    }
}

private fun computeMascotHopPx(
    shouldAnimate: Boolean,
    turnState: TurnState,
    isTyping: Boolean,
    clockSeconds: Float,
    phaseOffset: Float,
    pixelStep: Float,
    mascotIndex: Int,
): Float {
    if (!shouldAnimate) return 0f
    return when (turnState) {
        is TurnState.Streaming -> {
            val wave = abs(sin((clockSeconds * 5.6f + phaseOffset).toDouble())).toFloat()
            floor(wave * 2.2f) * pixelStep
        }
        is TurnState.Thinking -> {
            val wave = abs(sin((clockSeconds * 3.1f + phaseOffset).toDouble())).toFloat()
            floor(wave * 1.6f) * pixelStep
        }
        is TurnState.WaitingApproval -> {
            if (mascotIndex == 1) {
                val wave = abs(sin((clockSeconds * 2.2f).toDouble())).toFloat()
                floor(wave * 1.4f) * pixelStep
            } else {
                0f
            }
        }
        is TurnState.Idle -> {
            if (isTyping && mascotIndex == 0) {
                val wave = abs(sin((clockSeconds * 4.0f).toDouble())).toFloat()
                floor(wave * 1.2f) * pixelStep
            } else {
                0f
            }
        }
        is TurnState.Error -> 0f
    }
}

private fun DrawScope.drawPixelSprite(
    grid: Array<String>,
    palette: Map<Char, Color>,
    originX: Float,
    originY: Float,
    pixelPx: Float,
    shadowY: Float,
    shadowColor: Color,
) {
    // Ground contact shadow flush with composer rim
    drawRect(
        color = shadowColor,
        topLeft = Offset(floor(originX + pixelPx * 2f), shadowY),
        size = Size(pixelPx * (SPRITE_COLS - 4), (pixelPx * 0.5f).coerceAtLeast(1f)),
    )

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
