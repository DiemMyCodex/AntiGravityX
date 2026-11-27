package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.AgentMode
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
internal fun StaggeredSectionReveal(
    index: Int,
    reducedMotion: Boolean,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            if (progress.value != 1f) progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (progress.value < 1f) {
            val delayMs = (index.coerceIn(0, 6) * 35L)
            if (delayMs > 0L) delay(delayMs)
            progress.animateTo(1f, AgxMotion.ondaSpring())
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 12.dp.toPx()
        },
    ) {
        content()
    }
}

@Composable
internal fun SectionHeader(
    title: String,
    subtitle: String,
) {
    val colors = AgxTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 1,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            maxLines = 1,
        )
    }
}

@Composable
internal fun AgentModeSegmentedCard(
    selectedMode: AgentMode,
    onSelectMode: (AgentMode) -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val modes = AgentMode.entries
    val selectedIdx = modes.indexOf(selectedMode).coerceAtLeast(0)

    SettingsCardContainer {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AgxSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(AgxRadius.sm))
                    .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.65f else 0.75f))
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(AgxRadius.sm))
                    .padding(4.dp),
            ) {
                val segmentWidth = maxWidth / modes.size
                val targetOffset = segmentWidth * selectedIdx
                val animatedOffset by animateDpAsState(
                    targetValue = targetOffset,
                    animationSpec = AgxMotion.ondaSpec(reducedMotion),
                    label = "agent_mode_pill_offset",
                )

                Box(
                    modifier = Modifier
                        .offset(x = animatedOffset)
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(AgxRadius.xs))
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.30f else 0.16f),
                                    colors.accentPrimary.copy(alpha = if (colors.isDark) 0.34f else 0.20f),
                                ),
                            ),
                        )
                        .border(
                            width = 1.dp,
                            color = colors.accentPrimary.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(AgxRadius.xs),
                        ),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    modes.forEach { mode ->
                        val isActive = mode == selectedMode
                        val label = when (mode) {
                            AgentMode.DEFAULT -> "Fast"
                            AgentMode.ACCEPT_EDITS -> "Edits"
                            AgentMode.AUTO -> "Turbo"
                            AgentMode.PLAN -> "Plan"
                        }
                        val icon = when (mode) {
                            AgentMode.DEFAULT -> Icons.Rounded.Speed
                            AgentMode.ACCEPT_EDITS -> Icons.Rounded.EditNote
                            AgentMode.AUTO -> Icons.Rounded.Bolt
                            AgentMode.PLAN -> Icons.Rounded.Map
                        }
                        val textColor by animateColorAsState(
                            targetValue = if (isActive) {
                                if (colors.isDark) colors.textPrimary else colors.accentPrimary
                            } else {
                                colors.textSecondary
                            },
                            animationSpec = AgxMotion.snappySpec(reducedMotion),
                            label = "agent_mode_text_$label",
                        )

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(AgxRadius.xs))
                                .clickable(
                                    role = Role.RadioButton,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectMode(mode)
                                    },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                color = textColor,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = selectedMode,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(AgxMotion.snappySpring()) + slideInVertically(AgxMotion.snappySpring()) { it / 3 }) togetherWith
                            (fadeOut(AgxMotion.snappySpring()) + slideOutVertically(AgxMotion.snappySpring()) { -it / 3 })
                    }
                },
                label = "agent_mode_desc",
            ) { mode ->
                val desc = when (mode) {
                    AgentMode.DEFAULT -> "Fast (Default) — prompts for approval on file edits and shell commands."
                    AgentMode.ACCEPT_EDITS -> "Edits — auto-approves file edits while still asking before commands."
                    AgentMode.AUTO -> "Turbo — autonomous execution with minimal confirmation interruptions."
                    AgentMode.PLAN -> "Plan — prioritizes architecture and planning before modifying files."
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AgxSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun OpticalOpacitySliderRow(
    opacity: Float,
    onOpacityChange: (Float) -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val clamped = opacity.coerceIn(0f, 1f)
    val percent = (clamped * 100f).roundToInt()
    val latestOnChange by rememberUpdatedState(onOpacityChange)
    var trackWidthPx by remember { mutableIntStateOf(0) }
    val thumbSizeDp = 20.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    val badgeShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Backdrop Aura Opacity",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary,
            )
            Box(
                modifier = Modifier
                    .clip(badgeShape)
                    .background(colors.accentPrimary.copy(alpha = if (colors.isDark) 0.22f else 0.12f))
                    .border(1.dp, colors.accentPrimary.copy(alpha = 0.40f), badgeShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$percent%",
                    style = AgxTextStyles.badge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(AgxSpacing.xs))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 40.dp)
                .onSizeChanged { trackWidthPx = it.width }
                .pointerInput(trackWidthPx) {
                    if (trackWidthPx <= 0) return@pointerInput
                    detectTapGestures { offset ->
                        val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                        val next = ((offset.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnChange(next)
                    }
                }
                .pointerInput(trackWidthPx) {
                    if (trackWidthPx <= 0) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                        val next = ((change.position.x - thumbSizePx * 0.5f) / usable).coerceIn(0f, 1f)
                        latestOnChange(next)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = thumbSizeDp * 0.5f)
                    .height(10.dp),
            ) {
                val r = size.height * 0.5f
                val corner = CornerRadius(r, r)
                drawRoundRect(
                    color = colors.surfaceGlass,
                    size = size,
                    cornerRadius = corner,
                )
                val fillW = (size.width * clamped).coerceAtLeast(size.height)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(colors.accentPrismBlue, colors.accentPrimary, colors.accentSecondary),
                    ),
                    size = Size(fillW.coerceAtMost(size.width), size.height),
                    cornerRadius = corner,
                )
            }

            Box(
                modifier = Modifier
                    .offset {
                        val travelPx = (trackWidthPx - thumbSizePx).coerceAtLeast(0f)
                        IntOffset(x = (travelPx * clamped).roundToInt(), y = 0)
                    }
                    .size(thumbSizeDp)
                    .graphicsLayer {
                        shadowElevation = if (reducedMotion) 0f else 6.dp.toPx()
                        shape = CircleShape
                        clip = false
                        ambientShadowColor = colors.accentPrimary
                        spotShadowColor = colors.accentPrimary
                    }
                    .background(colors.nebulaStar, CircleShape)
                    .border(2.dp, colors.accentPrimary, CircleShape),
            )
        }
    }
}

@Composable
internal fun ReducedMotionRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    SettingsToggleRow(
        title = "Reduced Motion",
        subtitle = "Snap transitions and freeze ambient shader effects",
        enabled = enabled,
        onToggle = onToggle,
    )
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.985f,
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (enabled) 20.dp else 2.dp,
        animationSpec = AgxMotion.ondaSpec(reducedMotion),
        label = "settings_toggle_pill_offset",
    )
    val trackColor by animateColorAsState(
        targetValue = if (enabled) colors.accentPrimary else colors.surfaceGlass,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "settings_toggle_track",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle(!enabled)
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = AgxSpacing.md),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }

        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 26.dp)
                .clip(RoundedCornerShape(AgxRadius.pill))
                .background(trackColor)
                .border(
                    width = 1.dp,
                    color = if (enabled) colors.accentPrimary else colors.borderHairline,
                    shape = RoundedCornerShape(AgxRadius.pill),
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(22.dp)
                    .background(
                        color = if (enabled) colors.textOnAccent else colors.textSecondary,
                        shape = CircleShape,
                    ),
            )
        }
    }
}
