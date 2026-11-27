package dev.antigravityx.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxPalettes
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Obsidian-Prism frosted glass Control Studio for Agent Mode, Optical Theme gallery
 * with live mini-UI previews, custom Backdrop Opacity slider, Motion toggle, and
 * Standalone Runtime Studio controls.
 */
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
            // Studio Header with glowing icon, live connection badge, and circular close pill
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

            // 1. Agent Mode (moved cleanly out of ComposerBar)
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

            // 2. Optical Theme Studio Gallery with mini UI preview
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

            // 3. Atmosphere & Motion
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

            // 4. Standalone Runtime Studio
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

                            // Primary runtime control row (>= 44.dp touch target)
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

@Composable
private fun StaggeredSectionReveal(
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
private fun SectionHeader(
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
private fun AgentModeSegmentedCard(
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

                // Sliding glowing optical indicator pill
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
private fun OpticalOpacitySliderRow(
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
private fun ReducedMotionRow(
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
private fun SettingsToggleRow(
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

        // Custom Optical Pill Toggle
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

@Composable
private fun SettingsCardContainer(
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
private fun ThemePresetCard(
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
        // Mini Live Glass UI Mockup inside each Theme Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(swatchShape)
                .background(brush = swatchBrush)
                .border(width = 1.dp, color = preview.borderHairline, shape = swatchShape)
                .padding(7.dp),
        ) {
            // Simulated ambient glow orb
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
                // Mini assistant glass bubble
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(preview.surfaceGlassElevated)
                        .border(0.75.dp, preview.prismRimStart.copy(alpha = 0.55f), RoundedCornerShape(5.dp)),
                )
                // Mini user accent pill + composer bar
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
private fun BridgeStatusBadge(connectionState: ConnectionState) {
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
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsActionRow(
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

private fun buildUpdateSubtitle(healthStatus: HealthStatus?): String {
    val version = healthStatus?.agyVersion?.takeIf { it.isNotBlank() }
    return if (version != null) {
        "Current agy $version - embedded PRoot bridge"
    } else {
        "Verify installed agy version in embedded PRoot runtime"
    }
}
