package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.runtime.BackgroundProtectionHelper
import dev.antigravityx.runtime.DaemonState
import dev.antigravityx.runtime.ProotCommandBuilder
import dev.antigravityx.ui.components.AgxFrostedBottomSheet
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsSheet(
    currentPreset: ThemePreset,
    onSelectPreset: (ThemePreset) -> Unit,
    reducedMotionOverride: Boolean,
    onToggleReducedMotion: (Boolean) -> Unit,
    connectionState: ConnectionState,
    healthStatus: HealthStatus?,
    onReauthenticateOAuth: () -> Unit,
    onStartRuntime: () -> Unit,
    onRestartRuntime: () -> Unit,
    onStopRuntime: () -> Unit,
    onSyncAccountAndQuota: () -> Unit,
    onOpenSetupWizard: () -> Unit,
    onShareOrCopyBridgeLogPath: () -> Unit,
    onCheckCliUpdate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    daemonState: DaemonState = DaemonState.Stopped,
    activeBridgePort: Int = ProotCommandBuilder.DEFAULT_BRIDGE_PORT,
    onReadRuntimeLog: (() -> String)? = null,
    workspacePath: String = "Documents/AntigravityX/workspaces",
    bridgeLogPath: String = "files/logs/bridge.log",
    agentMode: AgentMode = AgentMode.DEFAULT,
    onSelectAgentMode: (AgentMode) -> Unit = {},
    hasBridgeToken: Boolean = false,
    isIgnoringBatteryOptimizations: Boolean = false,
    holdWakeLock: Boolean = false,
    onToggleWakeLock: (Boolean) -> Unit = {},
    onRequestBatteryUnrestricted: () -> Unit = {},
    onOpenAutostartSettings: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {},
    onOpenTokenPairing: (() -> Unit)? = null,
    wallpaperOpacity: Float = 1f,
    onWallpaperOpacityChange: ((Float) -> Unit)? = null,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current

    AgxFrostedBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AgxSpacing.lg)
                .padding(bottom = AgxSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        colors.accentPrismBlue.copy(alpha = 0.24f),
                                        colors.accentPrimary.copy(alpha = 0.24f),
                                    ),
                                ),
                                shape = RoundedCornerShape(AgxRadius.sm),
                            )
                            .border(
                                width = 1.dp,
                                color = colors.accentPrimary.copy(alpha = 0.42f),
                                shape = RoundedCornerShape(AgxRadius.sm),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Control Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = "Agent behavior, optical glass & bridge",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    BridgeStatusBadge(connectionState = connectionState)
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.80f))
                            .border(1.dp, colors.borderHairline, CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dismiss()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close settings",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            StaggeredSectionReveal(index = 0, reducedMotion = reducedMotion) {
                Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                    SectionHeader(
                        title = "Agent Mode",
                        subtitle = "Execution policy",
                    )
                    AgentModeSegmentedCard(
                        selectedMode = agentMode,
                        onSelectMode = onSelectAgentMode,
                    )
                }
            }

            StaggeredSectionReveal(index = 1, reducedMotion = reducedMotion) {
                Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                    SectionHeader(
                        title = "Optical Theme",
                        subtitle = currentPreset.displayName,
                    )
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
                }
            }

            StaggeredSectionReveal(index = 2, reducedMotion = reducedMotion) {
                Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                    SectionHeader(
                        title = "Atmosphere & Motion",
                        subtitle = if (reducedMotionOverride) "Reduced" else "120fps GPU",
                    )
                    SettingsCardContainer {
                        if (onWallpaperOpacityChange != null) {
                            OpticalOpacitySliderRow(
                                opacity = wallpaperOpacity,
                                onOpacityChange = onWallpaperOpacityChange,
                            )
                            HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
                        }

                        ReducedMotionRow(
                            enabled = reducedMotionOverride,
                            onToggle = onToggleReducedMotion,
                        )
                    }
                }
            }

            StaggeredSectionReveal(index = 3, reducedMotion = reducedMotion) {
                val isDaemonRunningOrStarting = daemonState is DaemonState.Running || daemonState is DaemonState.Starting
                val daemonLabel = when (daemonState) {
                    is DaemonState.Running -> daemonState.pid?.let { "Running (PID $it)" } ?: "Running"
                    DaemonState.Starting -> "Starting"
                    DaemonState.Stopped -> "Stopped"
                    is DaemonState.Error -> "Error"
                }
                val daemonPillColor = when (daemonState) {
                    is DaemonState.Running -> colors.success
                    DaemonState.Starting -> colors.accentPrismBlue
                    DaemonState.Stopped -> colors.textSecondary
                    is DaemonState.Error -> colors.error
                }
                val daemonPillBg = when (daemonState) {
                    is DaemonState.Running -> colors.successSurface
                    DaemonState.Starting -> colors.warningSurface
                    DaemonState.Stopped -> colors.surfaceGlass
                    is DaemonState.Error -> colors.errorSurface
                }

                Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                    SectionHeader(
                        title = "Standalone Runtime Studio",
                        subtitle = daemonLabel,
                    )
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    OndaOrbitalPulse(
                                        isActive = connectionState is ConnectionState.Connecting ||
                                            connectionState is ConnectionState.StartingRuntime ||
                                            daemonState is DaemonState.Starting,
                                        color = when (connectionState) {
                                            ConnectionState.Ready -> colors.success
                                            is ConnectionState.Error -> colors.error
                                            is ConnectionState.AuthRequired, ConnectionState.SetupRequired -> colors.warning
                                            else -> colors.accentPrismBlue
                                        },
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "${BridgeProtocol.LOOPBACK_HOST}:$activeBridgePort",
                                        style = AgxTextStyles.codeInline.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                                ) {
                                    OpticalPill(
                                        containerColor = daemonPillBg,
                                        borderColor = daemonPillColor.copy(alpha = 0.40f),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = when (daemonState) {
                                                is DaemonState.Running -> "Running"
                                                DaemonState.Starting -> "Starting"
                                                DaemonState.Stopped -> "Stopped"
                                                is DaemonState.Error -> "Error"
                                            },
                                            style = AgxTextStyles.badge,
                                            color = daemonPillColor,
                                            maxLines = 1,
                                        )
                                    }
                                    OpticalPill(
                                        containerColor = colors.surfaceGlass,
                                        borderColor = colors.borderHairline,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = if (hasBridgeToken) "0600 Token" else "No Token",
                                            style = AgxTextStyles.badge,
                                            color = if (hasBridgeToken) colors.success else colors.warning,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }

                            if (daemonState is DaemonState.Error) {
                                Text(
                                    text = daemonState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            KeyValueChip(
                                label = "Workspaces",
                                value = workspacePath,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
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
                                    label = "OAuth",
                                    value = when {
                                        healthStatus == null -> "Unknown"
                                        healthStatus.authenticated -> "Active"
                                        else -> "Sign in"
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                            ) {
                                OpticalPill(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = AgxSpacing.minTapTarget),
                                    containerColor = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f),
                                    borderColor = colors.accentPrimary.copy(alpha = 0.50f),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (isDaemonRunningOrStarting) {
                                            onRestartRuntime()
                                        } else {
                                            onStartRuntime()
                                        }
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (isDaemonRunningOrStarting) {
                                                Icons.Rounded.Refresh
                                            } else {
                                                Icons.Rounded.PlayArrow
                                            },
                                            contentDescription = null,
                                            tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isDaemonRunningOrStarting) "Restart Runtime" else "Start Runtime",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                if (isDaemonRunningOrStarting) {
                                    OpticalPill(
                                        modifier = Modifier.defaultMinSize(
                                            minWidth = AgxSpacing.minTapTarget,
                                            minHeight = AgxSpacing.minTapTarget,
                                        ),
                                        containerColor = colors.surfaceGlass,
                                        borderColor = colors.borderHairline,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onStopRuntime()
                                        },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Stop,
                                                contentDescription = "Stop runtime",
                                                tint = colors.error,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Stop",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }

                            OpticalPill(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget),
                                containerColor = colors.surfaceGlass,
                                borderColor = colors.borderHairline,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSyncAccountAndQuota()
                                },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = null,
                                        tint = colors.accentPrismBlue,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Sync Account & Quota",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            if (onReadRuntimeLog != null) {
                                val logScope = rememberCoroutineScope()
                                var isLogExpanded by remember { mutableStateOf(false) }
                                var runtimeLogText by remember { mutableStateOf("") }
                                var isLoadingLog by remember { mutableStateOf(false) }
                                val logScrollState = rememberScrollState()

                                fun reloadRuntimeLog() {
                                    logScope.launch {
                                        isLoadingLog = true
                                        val tail = withContext(Dispatchers.IO) {
                                            runCatching { onReadRuntimeLog() }
                                                .getOrElse { err -> "Failed to read runtime log: ${err.message.orEmpty()}" }
                                        }
                                        runtimeLogText = tail
                                        isLoadingLog = false
                                    }
                                }

                                LaunchedEffect(isLogExpanded, daemonState) {
                                    if (isLogExpanded) {
                                        reloadRuntimeLog()
                                    }
                                }

                                LaunchedEffect(runtimeLogText, isLogExpanded) {
                                    if (isLogExpanded && runtimeLogText.isNotEmpty()) {
                                        logScrollState.scrollTo(logScrollState.maxValue)
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OpticalPill(
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = AgxSpacing.minTapTarget),
                                        containerColor = if (isLogExpanded) {
                                            colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.22f else 0.12f)
                                        } else {
                                            colors.surfaceGlass
                                        },
                                        borderColor = if (isLogExpanded) {
                                            colors.accentPrismBlue.copy(alpha = 0.45f)
                                        } else {
                                            colors.borderHairline
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            isLogExpanded = !isLogExpanded
                                        },
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Description,
                                                contentDescription = null,
                                                tint = colors.accentPrismBlue,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isLogExpanded) "Hide Runtime Log" else "View Runtime Log",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    if (isLogExpanded) {
                                        OpticalPill(
                                            modifier = Modifier.defaultMinSize(
                                                minWidth = AgxSpacing.minTapTarget,
                                                minHeight = AgxSpacing.minTapTarget,
                                            ),
                                            containerColor = colors.surfaceGlass,
                                            borderColor = colors.borderHairline,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                reloadRuntimeLog()
                                            },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = "Refresh runtime log",
                                                tint = colors.accentPrismBlue,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = isLogExpanded) {
                                    val logShape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 72.dp, max = 200.dp)
                                            .clip(logShape)
                                            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.85f else 0.92f))
                                            .border(1.dp, colors.borderHairline, logShape)
                                            .verticalScroll(logScrollState)
                                            .padding(AgxSpacing.sm),
                                    ) {
                                        SelectionContainer {
                                            Text(
                                                text = when {
                                                    isLoadingLog && runtimeLogText.isEmpty() -> "Loading runtime log..."
                                                    runtimeLogText.isBlank() -> "No runtime output logged yet."
                                                    else -> runtimeLogText
                                                },
                                                style = AgxTextStyles.codeInline,
                                                color = if (runtimeLogText.isBlank()) colors.textMuted else colors.textSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                        SettingsToggleRow(
                            title = "Hold Wake Lock (Termux Mode)",
                            subtitle = if (holdWakeLock) {
                                "Holding CPU + Wi-Fi lock continuously like Termux"
                            } else {
                                "Smart mode: holds lock only during active turns (zero game/TikTok lag)"
                            },
                            enabled = holdWakeLock,
                            onToggle = onToggleWakeLock,
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                        SettingsActionRow(
                            icon = Icons.Rounded.Bolt,
                            iconTint = if (isIgnoringBatteryOptimizations) colors.success else colors.warning,
                            title = "Battery Optimization",
                            subtitle = if (isIgnoringBatteryOptimizations) {
                                "Unrestricted - background service protected"
                            } else {
                                "Restricted - tap to allow Unrestricted background runtime"
                            },
                            onClick = onRequestBatteryUnrestricted,
                        )

                        if (BackgroundProtectionHelper.isXiaomiOrPocoDevice()) {
                            HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
                            SettingsActionRow(
                                icon = Icons.Rounded.Security,
                                iconTint = colors.accentPrismBlue,
                                title = "Poco / HyperOS Autostart & Lock",
                                subtitle = "Enable Autostart, set Battery to No restrictions, and lock in Recents",
                                onClick = onOpenAutostartSettings,
                            )
                            HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
                            SettingsActionRow(
                                icon = Icons.Rounded.Tune,
                                iconTint = colors.accentSecondary,
                                title = "HyperOS App Battery Saver",
                                subtitle = "Set AntiGravityX to No restrictions in MIUI/HyperOS PowerKeeper",
                                onClick = onOpenBatterySettings,
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                        SettingsActionRow(
                            icon = Icons.Rounded.Archive,
                            iconTint = colors.accentPrimary,
                            title = "Setup / Re-import Rootfs",
                            subtitle = "Grant Documents storage, import bundle, or download clean Ubuntu",
                            onClick = onOpenSetupWizard,
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                        SettingsActionRow(
                            icon = Icons.Rounded.Description,
                            iconTint = colors.accentPrismBlue,
                            title = "Share / Copy Bridge Log Path",
                            subtitle = bridgeLogPath,
                            onClick = onShareOrCopyBridgeLogPath,
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                        SettingsActionRow(
                            icon = Icons.Rounded.Lock,
                            iconTint = colors.accentSecondary,
                            title = "Re-authenticate Google OAuth",
                            subtitle = "Launch official agy acp --login in external browser",
                            onClick = onReauthenticateOAuth,
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)

                        SettingsActionRow(
                            icon = Icons.Rounded.Update,
                            iconTint = colors.warning,
                            title = "Check CLI Status",
                            subtitle = buildUpdateSubtitle(healthStatus),
                            onClick = onCheckCliUpdate,
                        )

                        if (onOpenTokenPairing != null) {
                            HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
                            SettingsActionRow(
                                icon = Icons.Rounded.Key,
                                iconTint = colors.textSecondary,
                                title = "External Bridge Token Pairing",
                                subtitle = "Optional manual token override for external bridge mode",
                                onClick = onOpenTokenPairing,
                            )
                        }
                    }
                }
            }
        }
    }
}
