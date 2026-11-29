package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxFonts
import dev.antigravityx.ui.theme.AgxPalettes
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

@Composable
internal fun SettingsCardContainer(
    content: @Composable () -> Unit,
) {
    val colors = AgxTheme.colors
    val cardShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.62f else 0.72f))
            .border(width = 1.dp, color = colors.borderHairline, shape = cardShape),
    ) {
        content()
    }
}

@Composable
internal fun ThemePresetCard(
    preset: ThemePreset,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val preview = remember(preset) { AgxPalettes.forPreset(preset) }
    val cardShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    val swatchShape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
    val swatchBrush = remember(preview) {
        Brush.linearGradient(
            colors = listOf(preview.backdropStart, preview.backdropMid, preview.backdropEnd),
        )
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.96f,
    )
    val selectScale by animateFloatAsState(
        targetValue = if (selected) 1.0f else 0.985f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "theme_preset_select_scale",
    )
    val cardBackground by animateColorAsState(
        targetValue = if (selected) {
            activeColors.surfaceHover.copy(alpha = if (activeColors.isDark) 0.85f else 0.92f)
        } else {
            activeColors.surfaceSubtle.copy(alpha = if (activeColors.isDark) 0.56f else 0.68f)
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "theme_preset_bg",
    )
    val borderBrush = remember(selected, activeColors) {
        if (selected) {
            Brush.linearGradient(listOf(activeColors.accentPrismBlue, activeColors.accentPrimary))
        } else {
            Brush.linearGradient(listOf(activeColors.borderHairline, activeColors.borderHairline))
        }
    }
    val checkEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(AgxMotion.ondaSpec(false)) + scaleIn(AgxMotion.ondaSpec(false), initialScale = 0.55f)
        }
    }
    val checkExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(AgxMotion.snappySpec(false)) + scaleOut(AgxMotion.snappySpec(false), targetScale = 0.55f)
        }
    }

    Column(
        modifier = modifier
            .heightIn(min = AgxSpacing.minTapTarget)
            .semantics { this.selected = selected }
            .graphicsLayer {
                val combined = pressScale * selectScale
                scaleX = combined
                scaleY = combined
                shape = cardShape
                clip = true
            }
            .background(cardBackground)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                brush = borderBrush,
                shape = cardShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect()
                },
            )
            .padding(AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(swatchShape)
                .background(brush = swatchBrush)
                .border(width = 1.dp, color = preview.borderHairline, shape = swatchShape)
                .padding(7.dp),
        ) {
            if (preset == ThemePreset.ClaudeDark) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Aa",
                        fontFamily = AgxFonts.claudeSerif,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        lineHeight = 24.sp,
                        color = preview.textPrimary,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(AgxRadius.pill))
                                .background(preview.textPrimary),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.54f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(AgxRadius.pill))
                                .background(preview.textSecondary.copy(alpha = 0.85f)),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(preview.surfaceGlassElevated)
                            .border(0.75.dp, preview.borderHairline, RoundedCornerShape(AgxRadius.pill)),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(end = 2.dp)
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(preview.textPrimary),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(22.dp)
                        .background(
                            brush = Brush.radialGradient(
                                listOf(preview.accentPrimary.copy(alpha = 0.45f), Color.Transparent),
                            ),
                            shape = CircleShape,
                        ),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(preview.surfaceGlassElevated)
                            .border(0.75.dp, preview.prismRimStart.copy(alpha = 0.55f), RoundedCornerShape(5.dp)),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .height(9.dp)
                                .clip(RoundedCornerShape(AgxRadius.pill))
                                .background(preview.accentPrismBlue.copy(alpha = 0.75f)),
                        )
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(12.dp)
                                .clip(RoundedCornerShape(AgxRadius.pill))
                                .background(preview.accentPrimary.copy(alpha = 0.85f)),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = activeColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            AnimatedVisibility(
                visible = selected,
                enter = checkEnter,
                exit = checkExit,
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(
                            color = activeColors.accentPrimary.copy(alpha = 0.18f),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = if (activeColors.isDark) activeColors.accentSecondary else activeColors.accentPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun BridgeStatusBadge(connectionState: ConnectionState) {
    val colors = AgxTheme.colors
    val (label, bg, fg) = when (connectionState) {
        ConnectionState.Ready -> Triple("Connected", colors.successSurface, colors.success)
        ConnectionState.Connecting -> Triple("Connecting", colors.warningSurface, colors.warning)
        ConnectionState.StartingRuntime -> Triple("Starting", colors.warningSurface, colors.warning)
        ConnectionState.SetupRequired -> Triple("Setup", colors.warningSurface, colors.warning)
        is ConnectionState.AuthRequired -> Triple("Auth", colors.warningSurface, colors.warning)
        is ConnectionState.Error -> Triple("Error", colors.errorSurface, colors.error)
        ConnectionState.Disconnected -> Triple("Stopped", colors.surfaceHover, colors.textSecondary)
    }

    OpticalPill(
        containerColor = bg,
        borderColor = fg.copy(alpha = 0.35f),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = AgxTextStyles.badge,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
internal fun KeyValueChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val chipShape = remember { RoundedCornerShape(AgxRadius.xs.coerceAtLeast(0.dp)) }

    Column(
        modifier = modifier
            .background(color = colors.surfaceGlass, shape = chipShape)
            .border(width = 1.dp, color = colors.borderSubtle, shape = chipShape)
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SettingsActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.98f,
    )
    val rowBg by animateColorAsState(
        targetValue = if (pressed) colors.surfaceHover else Color.Transparent,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "settings_action_row_bg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(rowBg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    color = iconTint.copy(alpha = if (colors.isDark) 0.18f else 0.12f),
                    shape = RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)),
                )
                .border(
                    width = 1.dp,
                    color = iconTint.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}
