package dev.antigravityx.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.theme.AgxPalettes
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    currentPreset: ThemePreset,
    onSelectPreset: (ThemePreset) -> Unit,
    reducedMotionOverride: Boolean,
    onToggleReducedMotion: (Boolean) -> Unit,
    connectionState: ConnectionState,
    healthStatus: HealthStatus?,
    onReauthenticateOAuth: () -> Unit,
    onWakeTermuxBridge: () -> Unit,
    onCheckCliUpdate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    wallpaperOpacity: Float = 1f,
    onWallpaperOpacityChange: ((Float) -> Unit)? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val colors = AgxTheme.colors
    val sheetShape = remember {
        RoundedCornerShape(
            topStart = AgxRadius.sheet.coerceAtLeast(0.dp),
            topEnd = AgxRadius.sheet.coerceAtLeast(0.dp),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        shape = sheetShape,
        containerColor = colors.surfaceGlassElevated,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = AgxSpacing.lg)
                .padding(bottom = AgxSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Optical appearance and local bridge",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(
                        minWidth = AgxSpacing.minTapTarget,
                        minHeight = AgxSpacing.minTapTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close settings",
                        tint = colors.textSecondary,
                    )
                }
            }

            // 1. 4-Preset Optical Theme Selector
            SectionLabel(title = "Optical Theme")
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    ThemePresetCard(
                        preset = ThemePreset.CrystalLight,
                        selected = currentPreset == ThemePreset.CrystalLight,
                        onSelect = { onSelectPreset(ThemePreset.CrystalLight) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemePresetCard(
                        preset = ThemePreset.AlbumWarm,
                        selected = currentPreset == ThemePreset.AlbumWarm,
                        onSelect = { onSelectPreset(ThemePreset.AlbumWarm) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    ThemePresetCard(
                        preset = ThemePreset.ObsidianDark,
                        selected = currentPreset == ThemePreset.ObsidianDark,
                        onSelect = { onSelectPreset(ThemePreset.ObsidianDark) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemePresetCard(
                        preset = ThemePreset.CharcoalWarm,
                        selected = currentPreset == ThemePreset.CharcoalWarm,
                        onSelect = { onSelectPreset(ThemePreset.CharcoalWarm) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 2. Motion & Backdrop Preferences
            SectionLabel(title = "Motion & Backdrop")
            SettingsCardContainer {
                if (onWallpaperOpacityChange != null) {
                    val percent = (wallpaperOpacity.coerceIn(0f, 1f) * 100f).roundToInt()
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
                                text = "Backdrop Opacity",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                            )
                        }
                        Slider(
                            value = wallpaperOpacity.coerceIn(0f, 1f),
                            onValueChange = onWallpaperOpacityChange,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accentPrimary,
                                activeTrackColor = colors.accentPrimary,
                                inactiveTrackColor = colors.borderHairline,
                            ),
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = AgxSpacing.minTapTarget)
                        .clickable(
                            role = Role.Switch,
                            onClick = { onToggleReducedMotion(!reducedMotionOverride) },
                        )
                        .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = AgxSpacing.md),
                    ) {
                        Text(
                            text = "Reduced Motion",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Snap transitions and freeze ambient shader effects",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                    Switch(
                        checked = reducedMotionOverride,
                        onCheckedChange = onToggleReducedMotion,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.textOnAccent,
                            checkedTrackColor = colors.accentPrimary,
                            uncheckedThumbColor = colors.textSecondary,
                            uncheckedTrackColor = colors.surfaceHover,
                            uncheckedBorderColor = colors.borderHairline,
                        ),
                    )
                }
            }

            // 3. Bridge Connection & OAuth Status
            SectionLabel(title = "Local Bridge")
            SettingsCardContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AgxSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${BridgeProtocol.LOOPBACK_HOST}:${BridgeProtocol.DEFAULT_PORT}",
                            style = AgxTextStyles.codeInline.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(AgxSpacing.sm))
                        BridgeStatusBadge(connectionState = connectionState)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
                    ) {
                        KeyValueChip(
                            label = "agy",
                            value = healthStatus?.agyVersion?.ifBlank { "--" } ?: "--",
                            modifier = Modifier.weight(1f),
                        )
                        KeyValueChip(
                            label = "ACP",
                            value = healthStatus?.let { "v${it.protocolVersion}" } ?: "--",
                            modifier = Modifier.weight(1f),
                        )
                        KeyValueChip(
                            label = "Auth",
                            value = when {
                                healthStatus == null -> "Unknown"
                                healthStatus.authenticated -> "Active"
                                else -> "Sign in"
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                SettingsActionRow(
                    icon = Icons.Rounded.Lock,
                    title = "Re-authenticate Google OAuth",
                    subtitle = "Launch official agy acp --login in Chrome Custom Tabs",
                    onClick = onReauthenticateOAuth,
                )

                HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                SettingsActionRow(
                    icon = Icons.Rounded.Terminal,
                    title = "Wake Termux Bridge",
                    subtitle = "Dispatch RUN_COMMAND to start loopback bridge in proot",
                    onClick = onWakeTermuxBridge,
                )

                HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                SettingsActionRow(
                    icon = Icons.Rounded.Update,
                    title = "Check CLI Update",
                    subtitle = buildUpdateSubtitle(healthStatus),
                    onClick = onCheckCliUpdate,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = AgxTheme.colors.textSecondary,
    )
}

@Composable
private fun SettingsCardContainer(
    content: @Composable () -> Unit,
) {
    val colors = AgxTheme.colors
    val cardShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                shape = cardShape
                clip = true
            }
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderHairline, shape = cardShape),
    ) {
        content()
    }
}

@Composable
private fun ThemePresetCard(
    preset: ThemePreset,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColors = AgxTheme.colors
    val preview = remember(preset) { AgxPalettes.forPreset(preset) }
    val cardShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    val swatchShape = remember { RoundedCornerShape(AgxRadius.xs.coerceAtLeast(0.dp)) }
    val swatchBrush = remember(preview) {
        Brush.linearGradient(
            colors = listOf(preview.backdropStart, preview.backdropMid, preview.backdropEnd),
        )
    }

    Column(
        modifier = modifier
            .heightIn(min = AgxSpacing.minTapTarget)
            .semantics { this.selected = selected }
            .graphicsLayer {
                shape = cardShape
                clip = true
            }
            .background(if (selected) activeColors.surfaceHover else activeColors.surfaceSubtle)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) activeColors.accentPrimary else activeColors.borderHairline,
                shape = cardShape,
            )
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(AgxSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(brush = swatchBrush, shape = swatchShape)
                .border(width = 1.dp, color = preview.borderHairline, shape = swatchShape)
                .padding(horizontal = AgxSpacing.sm),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(color = preview.canvas, shape = CircleShape)
                        .border(1.dp, preview.borderHairline, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(color = preview.accentPrimary, shape = CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(color = preview.accentPrismBlue, shape = CircleShape),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = preset.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = activeColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = activeColors.accentPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun BridgeStatusBadge(connectionState: ConnectionState) {
    val colors = AgxTheme.colors
    val (label, bg, fg) = when (connectionState) {
        ConnectionState.Ready -> Triple("Connected", colors.successSurface, colors.success)
        ConnectionState.Connecting -> Triple("Connecting", colors.warningSurface, colors.warning)
        ConnectionState.WakingTermux -> Triple("Waking", colors.warningSurface, colors.warning)
        is ConnectionState.AuthRequired -> Triple("Auth Needed", colors.warningSurface, colors.warning)
        is ConnectionState.Error -> Triple("Error", colors.errorSurface, colors.error)
        ConnectionState.Disconnected -> Triple("Offline", colors.surfaceHover, colors.textSecondary)
    }

    OpticalPill(
        containerColor = bg,
        borderColor = fg.copy(alpha = 0.35f),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = AgxTextStyles.badge,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun KeyValueChip(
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
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AgxSpacing.minTapTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    color = colors.surfaceHover,
                    shape = RoundedCornerShape(AgxRadius.xs.coerceAtLeast(0.dp)),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accentPrimary,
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
    }
}

private fun buildUpdateSubtitle(healthStatus: HealthStatus?): String {
    val version = healthStatus?.agyVersion?.takeIf { it.isNotBlank() }
    return if (version != null) {
        "Current agy $version - run agy update in Termux proot"
    } else {
        "Verify installed agy version and check for newer CLI releases"
    }
}
