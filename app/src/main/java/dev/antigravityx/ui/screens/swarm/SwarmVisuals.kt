package dev.antigravityx.ui.screens.swarm

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

private val BOT_LEAD: Array<String> = arrayOf(
    "...66666...",
    "..6444446..",
    "..1111111..",
    ".132222231.",
    ".125626521.",
    ".122222221.",
    "..1232321..",
    "..1122211..",
    "...11.11...",
)

private val BOT_VISOR: Array<String> = arrayOf(
    ".....6.....",
    ".....1.....",
    "..1111111..",
    ".132222231.",
    ".125565521.",
    ".122222221.",
    "..1244421..",
    ".112222211.",
    "...11.11...",
)

private val BOT_HORN: Array<String> = arrayOf(
    ".1.......1.",
    ".141...141.",
    "..1111111..",
    ".132222231.",
    ".125626521.",
    ".122242221.",
    "..1232321..",
    "..1222221..",
    "..11...11..",
)

private val BOT_SPROUT: Array<String> = arrayOf(
    "....66.....",
    ".....6.....",
    "..1111111..",
    ".132222231.",
    ".125222521.",
    ".124222421.",
    ".122222221.",
    "..1111111..",
    "...1...1...",
)

private val WORKER_SPRITES = listOf(BOT_VISOR, BOT_HORN, BOT_SPROUT)

internal fun swarmMemberPaletteColor(
    name: String,
    isCoordinator: Boolean,
    colors: AgxColors,
): Color {
    if (isCoordinator) {
        return Color(0xFFF59E0B)
    }
    val palette = listOf(
        colors.accentPrismBlue,
        colors.accentPrimary,
        Color(0xFF06B6D4),
        Color(0xFFEC4899),
        colors.accentSecondary,
        colors.success,
    )
    val idx = (name.trim().lowercase().hashCode() and 0x7fffffff) % palette.size
    return palette[idx]
}

@Composable
internal fun SwarmPixelAvatar(
    name: String,
    isCoordinator: Boolean = false,
    isWorking: Boolean = false,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val tint = swarmMemberPaletteColor(name, isCoordinator, colors)
    val sprite = if (isCoordinator) {
        BOT_LEAD
    } else {
        val idx = (name.trim().lowercase().hashCode() and 0x7fffffff) % WORKER_SPRITES.size
        WORKER_SPRITES[idx]
    }
    val cornerRadius = (size * 0.28f).coerceAtLeast(4.dp)
    val outlineColor = if (colors.isDark) Color(0xFF0D111C) else Color(0xFF1F2433)
    val highlightColor = Color.White.copy(alpha = 0.85f)
    val eyeColor = Color(0xFFFFFFFF)
    val cheekColor = tint.copy(alpha = 0.55f)
    val crownColor = if (isCoordinator) Color(0xFFFBBF24) else tint.copy(alpha = 0.92f)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(tint.copy(alpha = if (colors.isDark) 0.24f else 0.16f))
                .border(1.dp, tint.copy(alpha = 0.52f), RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier.size((size * 0.72f).coerceAtLeast(10.dp)),
            ) {
                val cols = 11f
                val rows = 9f
                val cell = minOf(this.size.width / cols, this.size.height / rows)
                val xOff = (this.size.width - cell * cols) * 0.5f
                val yOff = (this.size.height - cell * rows) * 0.5f
                sprite.forEachIndexed { r, row ->
                    row.forEachIndexed { c, ch ->
                        if (ch != '.') {
                            val pixelColor = when (ch) {
                                '1' -> outlineColor
                                '2' -> tint
                                '3' -> highlightColor
                                '4' -> cheekColor
                                '5' -> eyeColor
                                '6' -> crownColor
                                else -> tint
                            }
                            drawRect(
                                color = pixelColor,
                                topLeft = Offset(xOff + c * cell, yOff + r * cell),
                                size = Size(cell * 1.04f, cell * 1.04f),
                            )
                        }
                    }
                }
            }
        }
        if (isWorking) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size * 0.34f).coerceIn(8.dp, 13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                OndaOrbitalPulse(
                    isActive = true,
                    color = colors.success,
                    modifier = Modifier.size((size * 0.34f).coerceIn(8.dp, 13.dp)),
                )
            }
        }
    }
}

@Composable
internal fun SwarmWorkerPill(
    name: String,
    isCoordinator: Boolean = false,
    isWorking: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val tint = swarmMemberPaletteColor(name, isCoordinator, colors)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.95f,
    )
    val shape = RoundedCornerShape(AgxRadius.pill)

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 30.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(tint.copy(alpha = if (colors.isDark) 0.18f else 0.11f))
            .border(1.dp, tint.copy(alpha = 0.42f), shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(start = 4.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        SwarmPixelAvatar(
            name = name,
            isCoordinator = isCoordinator,
            isWorking = isWorking,
            size = 18.dp,
        )
        Text(
            text = name.removePrefix("@"),
            style = AgxTextStyles.badge.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SwarmStageBadge(
    stage: SwarmTaskStage,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val (label, textColor, bgColor) = when (stage) {
        SwarmTaskStage.WORKING -> Triple("Working", colors.success, colors.successSurface)
        SwarmTaskStage.IN_REVIEW -> Triple(
            "In review",
            if (colors.isDark) colors.accentPrismBlue else colors.accentPrimary,
            colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
        )
        SwarmTaskStage.DONE -> Triple("Done", colors.success, colors.successSurface)
        SwarmTaskStage.STOPPED -> Triple("Stopped", colors.warning, colors.warningSurface)
        SwarmTaskStage.KILLED -> Triple("Killed", colors.error, colors.errorSurface)
        SwarmTaskStage.RESTING -> Triple("Standing by", colors.textMuted, colors.surfaceSubtle)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(AgxRadius.pill))
            .background(bgColor)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = AgxTextStyles.badge.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun SwarmSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(AgxRadius.md)
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) colors.accentPrismBlue.copy(alpha = 0.56f) else colors.borderHairline,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "swarm_search_border",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(shape)
            .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.88f))
            .border(1.dp, borderColor, shape)
            .padding(horizontal = AgxSpacing.md, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp),
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accentPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClick = { onQueryChange("") },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}
