package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.components.enableDialogWindowBlur
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Immutable
internal data class WorkspaceSessionGroup(
    val cwdKey: String,
    val label: String,
    val sessions: ImmutableList<SessionSummary>,
)

@Composable
internal fun WorkspaceGroupHeader(
    label: String,
    fullPath: String,
    sessionCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val iconShape = remember { RoundedCornerShape(7.dp) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = AgxSpacing.xs,
                end = AgxSpacing.xs,
                top = AgxSpacing.sm,
                bottom = AgxSpacing.xs,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        if (!isClaudeDark) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(iconShape)
                    .background(colors.surfaceSubtle)
                    .border(1.dp, colors.borderSubtle, iconShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isClaudeDark) FontWeight.Medium else FontWeight.SemiBold,
            ),
            color = if (isClaudeDark) colors.textMuted else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (sessionCount > 0) {
            OpticalPill(
                containerColor = colors.surfaceSubtle.copy(alpha = 0.85f),
                borderColor = colors.borderSubtle,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "$sessionCount",
                    style = AgxTextStyles.badge,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
        if (fullPath.isNotBlank() && fullPath != label) {
            OpticalPill(
                containerColor = colors.surfaceSubtle,
                borderColor = colors.borderSubtle,
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = shortenWorkspacePath(fullPath),
                    style = AgxTextStyles.badge,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SessionHistoryRow(
    session: SessionSummary,
    isActive: Boolean,
    isRunning: Boolean,
    isActionsExpanded: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onResume: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismissActions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = if (isClaudeDark) 0.985f else 0.975f,
    )
    val rowBg by animateColorAsState(
        targetValue = if (isClaudeDark) {
            when {
                isActionsExpanded -> colors.surfaceHover
                isActive -> colors.surfaceSubtle
                pressed -> colors.surfaceGlassElevated
                else -> Color.Transparent
            }
        } else {
            when {
                isActionsExpanded -> colors.surfaceHover
                isActive -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.20f else 0.11f)
                else -> colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.42f else 0.56f)
            }
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "session_row_bg",
    )
    val rowBorder by animateColorAsState(
        targetValue = if (isClaudeDark) {
            when {
                isActionsExpanded -> colors.borderHairline
                else -> Color.Transparent
            }
        } else {
            when {
                isActionsExpanded -> colors.accentPrimary.copy(alpha = 0.65f)
                isActive -> colors.accentPrimary.copy(alpha = 0.48f)
                else -> colors.borderSubtle.copy(alpha = 0.58f)
            }
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "session_row_border",
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (isActive && !isClaudeDark) colors.accentPrimary else Color.Transparent,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "session_indicator_color",
    )
    val indicatorScaleY by animateFloatAsState(
        targetValue = if (isActive && !isClaudeDark) 1f else 0.35f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "session_indicator_scale",
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (isActive && !isClaudeDark) 1f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "session_indicator_alpha",
    )
    val menuEnter = remember(reducedMotion, isClaudeDark) {
        if (reducedMotion) {
            EnterTransition.None
        } else if (isClaudeDark) {
            fadeIn(AgxMotion.claudeGlideSpec(false)) + expandVertically(AgxMotion.claudeGlideIntSizeSpec(false))
        } else {
            fadeIn(AgxMotion.standardSpec(false)) + expandVertically(AgxMotion.standardSpec(false))
        }
    }
    val menuExit = remember(reducedMotion, isClaudeDark) {
        if (reducedMotion) {
            ExitTransition.None
        } else if (isClaudeDark) {
            fadeOut(AgxMotion.claudeCrispSpec(false)) + shrinkVertically(AgxMotion.claudeCrispIntSizeSpec(false))
        } else {
            fadeOut(AgxMotion.snappySpec(false)) + shrinkVertically(AgxMotion.snappySpec(false))
        }
    }

    val rowShape = remember(isClaudeDark) { RoundedCornerShape(if (isClaudeDark) 12.dp else 18.dp) }
    val trayShape = remember { RoundedCornerShape(14.dp) }
    val titleText = session.title.trim().ifEmpty { "Untitled conversation" }
    val updatedLabel = remember(session.updatedAt) { formatUpdatedTimestamp(session.updatedAt) }
    val cwdBadge = remember(session.cwd) { extractFolderName(session.cwd) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = rowShape
                clip = true
            }
            .background(rowBg)
            .then(
                if (isClaudeDark && !isActionsExpanded) {
                    Modifier
                } else {
                    Modifier.border(width = 1.dp, color = rowBorder, shape = rowShape)
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AgxSpacing.minTapTarget)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    },
                )
                .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!isClaudeDark) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(22.dp)
                        .graphicsLayer {
                            scaleY = indicatorScaleY
                            alpha = indicatorAlpha
                        }
                        .background(
                            color = indicatorColor,
                            shape = CircleShape,
                        ),
                )
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    if (cwdBadge.isNotEmpty()) {
                        Text(
                            text = cwdBadge,
                            style = AgxTextStyles.badge,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (updatedLabel.isNotEmpty()) {
                        Text(
                            text = if (cwdBadge.isNotEmpty()) "- $updatedLabel" else updatedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (isRunning) {
                Spacer(modifier = Modifier.width(AgxSpacing.xs))
                OndaOrbitalPulse(
                    isActive = true,
                    color = colors.accentPrismBlue,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = isActionsExpanded,
            enter = menuEnter,
            exit = menuExit,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AgxSpacing.sm, end = AgxSpacing.sm, bottom = AgxSpacing.sm)
                    .clip(trayShape)
                    .background(colors.surfaceGlass.copy(alpha = 0.85f))
                    .border(1.dp, colors.borderSubtle, trayShape)
                    .padding(horizontal = AgxSpacing.xs, vertical = AgxSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SessionActionRow(
                    icon = Icons.Rounded.PlayArrow,
                    label = "Resume session",
                    tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    reducedMotion = reducedMotion,
                    onClick = onResume,
                )
                SessionActionRow(
                    icon = Icons.Rounded.Edit,
                    label = "Rename",
                    tint = colors.textPrimary,
                    reducedMotion = reducedMotion,
                    onClick = onRename,
                )
                SessionActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = colors.error,
                    reducedMotion = reducedMotion,
                    onClick = onDelete,
                )
                SessionActionRow(
                    icon = Icons.Rounded.Close,
                    label = "Close menu",
                    tint = colors.textMuted,
                    reducedMotion = reducedMotion,
                    onClick = onDismissActions,
                )
            }
        }
    }
}

@Composable
internal fun SessionActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.96f,
    )
    val rowShape = remember { RoundedCornerShape(12.dp) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = rowShape
                clip = true
            }
            .background(if (pressed) colors.surfaceHover else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun RenameSessionDialog(
    session: SessionSummary,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val reveal = remember(session.sessionId) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(session.sessionId, reducedMotion) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            reveal.animateTo(1f, AgxMotion.OndaBouncyFloat)
        }
    }
    var draft by remember(session.sessionId) { mutableStateOf(session.title.trim()) }
    val trimmed = draft.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.graphicsLayer {
            val p = reveal.value
            alpha = p.coerceIn(0f, 1f)
            val s = (0.94f + 0.06f * p).coerceIn(0.92f, 1.02f)
            scaleX = s
            scaleY = s
        },
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surfaceGlassElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            val view = LocalView.current
            LaunchedEffect(view) {
                enableDialogWindowBlur((view.parent as? DialogWindowProvider)?.window)
            }
            Text(
                text = "Rename session",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                singleLine = true,
                placeholder = { Text("Session title") },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun DeleteSessionDialog(
    session: SessionSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val reveal = remember(session.sessionId) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(session.sessionId, reducedMotion) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            reveal.animateTo(1f, AgxMotion.OndaBouncyFloat)
        }
    }
    val titleText = session.title.trim().ifEmpty { "Untitled conversation" }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.graphicsLayer {
            val p = reveal.value
            alpha = p.coerceIn(0f, 1f)
            val s = (0.94f + 0.06f * p).coerceIn(0.92f, 1.02f)
            scaleX = s
            scaleY = s
        },
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.surfaceGlassElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            val view = LocalView.current
            LaunchedEffect(view) {
                enableDialogWindowBlur((view.parent as? DialogWindowProvider)?.window)
            }
            Text(
                text = "Delete session?",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = "Remove \"$titleText\" from this device and local bridge history? This cannot be undone.",
                style = MaterialTheme.typography.bodySmall,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "Delete",
                    color = colors.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
internal fun EmptySessionsPlaceholder(
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors

    Column(
        modifier = modifier.padding(AgxSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Forum,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(28.dp),
        )
        Spacer(modifier = Modifier.height(AgxSpacing.sm))
        Text(
            text = "No sessions yet",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(AgxSpacing.xs))
        Text(
            text = "Start a conversation or start the embedded runtime to load history.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun DrawerSettingsEntry(
    connectionState: ConnectionState,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.975f,
    )
    val rowShape = remember { RoundedCornerShape(20.dp) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm)
            .heightIn(min = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = rowShape
                clip = true
            }
            .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.85f))
            .border(width = 1.dp, color = colors.borderHairline, shape = rowShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceGlass)
                    .border(1.dp, colors.borderHairline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = "Theme, motion & bridge",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color = connectionDotColor(connectionState), shape = CircleShape),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun connectionDotColor(state: ConnectionState): Color {
    val colors = AgxTheme.colors
    return when (state) {
        ConnectionState.Ready -> colors.success
        ConnectionState.Connecting, ConnectionState.StartingRuntime -> colors.warning
        ConnectionState.SetupRequired -> colors.accentPrimary
        is ConnectionState.AuthRequired -> colors.accentPrismBlue
        is ConnectionState.Error -> colors.error
        ConnectionState.Disconnected -> colors.textMuted
    }
}

internal fun connectionShortLabel(state: ConnectionState): String = when (state) {
    ConnectionState.Ready -> "Embedded runtime ready"
    ConnectionState.Connecting -> "Connecting loopback..."
    ConnectionState.StartingRuntime -> "Starting PRoot runtime..."
    ConnectionState.SetupRequired -> "Runtime setup required"
    is ConnectionState.AuthRequired -> "Google sign-in required"
    is ConnectionState.Error -> "Bridge error (${state.code})"
    ConnectionState.Disconnected -> "Embedded runtime stopped"
}

internal fun buildWorkspaceGroups(sessions: ImmutableList<SessionSummary>): ImmutableList<WorkspaceSessionGroup> {
    if (sessions.isEmpty()) return emptyList<WorkspaceSessionGroup>().toImmutableList()
    val grouped = LinkedHashMap<String, MutableList<SessionSummary>>()
    for (session in sessions) {
        val key = session.cwd.trim().ifEmpty { "default" }
        grouped.getOrPut(key) { mutableListOf() }.add(session)
    }
    return grouped.entries.map { (cwdKey, list) ->
        WorkspaceSessionGroup(
            cwdKey = cwdKey,
            label = if (cwdKey == "default") "Workspace" else extractFolderName(cwdKey),
            sessions = list.toImmutableList(),
        )
    }.toImmutableList()
}

internal fun extractFolderName(cwd: String): String {
    val cleaned = cwd.trim().trimEnd('/')
    if (cleaned.isEmpty()) return ""
    val idx = cleaned.lastIndexOf('/')
    return if (idx >= 0 && idx < cleaned.lastIndex) cleaned.substring(idx + 1) else cleaned
}

internal fun shortenWorkspacePath(path: String): String {
    val cleaned = path.trim()
    if (cleaned.length <= 24) return cleaned
    return "...${cleaned.takeLast(21)}"
}

internal fun formatUpdatedTimestamp(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val tIndex = trimmed.indexOf('T')
    return if (tIndex > 0 && trimmed.length >= tIndex + 6) {
        val datePart = trimmed.substring(0, tIndex)
        val timePart = trimmed.substring(tIndex + 1, tIndex + 6)
        "$datePart $timePart"
    } else {
        trimmed.take(16)
    }
}
