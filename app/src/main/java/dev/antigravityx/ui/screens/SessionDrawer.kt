package dev.antigravityx.ui.screens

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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Immutable
private data class WorkspaceSessionGroup(
    val cwdKey: String,
    val label: String,
    val sessions: ImmutableList<SessionSummary>,
)

@Composable
fun SessionDrawer(
    sessions: ImmutableList<SessionSummary>,
    activeSessionId: String?,
    onNewConversation: () -> Unit,
    onSelectSession: (SessionSummary) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    connectionState: ConnectionState = ConnectionState.Disconnected,
    onRefreshSessions: (() -> Unit)? = null,
    onResumeSession: (SessionSummary) -> Unit = onSelectSession,
    onRenameSession: (SessionSummary, String) -> Unit = { _, _ -> },
    onDeleteSession: (SessionSummary) -> Unit = {},
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var actionTargetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var renameTargetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var deleteTargetSession by remember { mutableStateOf<SessionSummary?>(null) }

    val groupedSessions = remember(sessions) {
        buildWorkspaceGroups(sessions)
    }

    ModalDrawerSheet(
        modifier = modifier
            .widthIn(min = 280.dp, max = 316.dp)
            .fillMaxHeight(),
        drawerContainerColor = colors.surfaceGlassElevated,
        drawerContentColor = colors.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            DrawerHeader(
                connectionState = connectionState,
                onRefreshSessions = onRefreshSessions,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                NewConversationButton(
                    reducedMotion = reducedMotion,
                    onClick = onNewConversation,
                )
                Text(
                    text = "Hold any session to resume, rename or delete",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = AgxSpacing.xs),
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = AgxSpacing.xs),
                thickness = 1.dp,
                color = colors.borderSubtle,
            )

            if (sessions.isEmpty()) {
                EmptySessionsPlaceholder(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        horizontal = AgxSpacing.md,
                        vertical = AgxSpacing.md,
                    ),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    groupedSessions.forEach { group ->
                        item(key = "workspace_${group.cwdKey}") {
                            WorkspaceGroupHeader(
                                label = group.label,
                                fullPath = group.cwdKey,
                            )
                        }
                        items(
                            items = group.sessions,
                            key = { it.sessionId },
                        ) { session ->
                            SessionHistoryRow(
                                session = session,
                                isActive = session.sessionId == activeSessionId,
                                reducedMotion = reducedMotion,
                                onClick = { onSelectSession(session) },
                                onLongClick = { actionTargetSession = session },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = colors.borderSubtle,
            )

            DrawerSettingsEntry(
                connectionState = connectionState,
                onClick = onOpenSettings,
            )
        }
    }

    val pendingActionSession = actionTargetSession
    if (pendingActionSession != null) {
        SessionActionDialog(
            session = pendingActionSession,
            reducedMotion = reducedMotion,
            onResume = {
                actionTargetSession = null
                onResumeSession(pendingActionSession)
            },
            onRename = {
                actionTargetSession = null
                renameTargetSession = pendingActionSession
            },
            onDelete = {
                actionTargetSession = null
                deleteTargetSession = pendingActionSession
            },
            onDismiss = { actionTargetSession = null },
        )
    }

    val pendingRenameSession = renameTargetSession
    if (pendingRenameSession != null) {
        RenameSessionDialog(
            session = pendingRenameSession,
            onConfirm = { newTitle ->
                renameTargetSession = null
                onRenameSession(pendingRenameSession, newTitle)
            },
            onDismiss = { renameTargetSession = null },
        )
    }

    val pendingDeleteSession = deleteTargetSession
    if (pendingDeleteSession != null) {
        DeleteSessionDialog(
            session = pendingDeleteSession,
            onConfirm = {
                deleteTargetSession = null
                onDeleteSession(pendingDeleteSession)
            },
            onDismiss = { deleteTargetSession = null },
        )
    }
}

@Composable
private fun DrawerHeader(
    connectionState: ConnectionState,
    onRefreshSessions: (() -> Unit)?,
) {
    val colors = AgxTheme.colors
    val statusDotColor = connectionDotColor(connectionState)
    val statusLabel = connectionShortLabel(connectionState)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AgxSpacing.lg, end = AgxSpacing.sm, top = AgxSpacing.md, bottom = AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "AntiGravityX",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(color = statusDotColor, shape = CircleShape),
                )
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (onRefreshSessions != null) {
            IconButton(
                onClick = onRefreshSessions,
                modifier = Modifier.defaultMinSize(
                    minWidth = AgxSpacing.minTapTarget,
                    minHeight = AgxSpacing.minTapTarget,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh sessions",
                    tint = colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun NewConversationButton(
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.97f,
    )
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = pillShape
                clip = true
            }
            .background(colors.accentPrimary)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = colors.textOnAccent,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(AgxSpacing.sm))
        Text(
            text = "New Conversation",
            style = MaterialTheme.typography.labelLarge,
            color = colors.textOnAccent,
            maxLines = 1,
        )
    }
}

@Composable
private fun WorkspaceGroupHeader(
    label: String,
    fullPath: String,
) {
    val colors = AgxTheme.colors

    Row(
        modifier = Modifier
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
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (fullPath.isNotBlank() && fullPath != label) {
            OpticalPill(
                containerColor = colors.surfaceSubtle,
                borderColor = colors.borderSubtle,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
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
private fun SessionHistoryRow(
    session: SessionSummary,
    isActive: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.98f,
    )
    val rowShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    val titleText = session.title.trim().ifEmpty { "Untitled conversation" }
    val updatedLabel = remember(session.updatedAt) { formatUpdatedTimestamp(session.updatedAt) }
    val cwdBadge = remember(session.cwd) { extractFolderName(session.cwd) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = rowShape
                clip = true
            }
            .background(if (isActive) colors.surfaceHover else Color.Transparent)
            .then(
                if (isActive) {
                    Modifier.border(width = 1.dp, color = colors.accentPrimary.copy(alpha = 0.55f), shape = rowShape)
                } else {
                    Modifier
                },
            )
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
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(24.dp)
                .background(
                    color = if (isActive) colors.accentPrimary else Color.Transparent,
                    shape = RoundedCornerShape(AgxRadius.pill),
                ),
        )
        Spacer(modifier = Modifier.width(AgxSpacing.sm))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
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
    }
}

@Composable
private fun SessionActionDialog(
    session: SessionSummary,
    reducedMotion: Boolean,
    onResume: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    val titleText = session.title.trim().ifEmpty { "Untitled conversation" }
    val cwdBadge = remember(session.cwd) { extractFolderName(session.cwd) }
    val updatedLabel = remember(session.updatedAt) { formatUpdatedTimestamp(session.updatedAt) }
    val subtitle = remember(cwdBadge, updatedLabel) {
        listOf(cwdBadge, updatedLabel).filter { it.isNotEmpty() }.joinToString(" - ")
    }

    Dialog(onDismissRequest = onDismiss) {
        OpticalSurface(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = AgxRadius.xl,
            elevation = AgxElevation.sheet,
            elevated = true,
            contentPadding = PaddingValues(AgxSpacing.lg),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = AgxSpacing.sm),
                    thickness = 1.dp,
                    color = colors.borderSubtle,
                )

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
            }
        }
    }
}

@Composable
private fun SessionActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.97f,
    )
    val rowShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AgxSpacing.minTapTarget)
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
                onClick = onClick,
            )
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RenameSessionDialog(
    session: SessionSummary,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    var draft by remember(session.sessionId) { mutableStateOf(session.title.trim()) }
    val trimmed = draft.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceGlassElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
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
private fun DeleteSessionDialog(
    session: SessionSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    val titleText = session.title.trim().ifEmpty { "Untitled conversation" }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceGlassElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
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
private fun EmptySessionsPlaceholder(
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
        )
        Spacer(modifier = Modifier.height(AgxSpacing.xs))
        Text(
            text = "Start a conversation or wake the local Termux bridge to load history.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun DrawerSettingsEntry(
    connectionState: ConnectionState,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val rowShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm)
            .heightIn(min = AgxSpacing.minTapTarget)
            .graphicsLayer {
                shape = rowShape
                clip = true
            }
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderSubtle, shape = rowShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(20.dp),
            )
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.labelLarge,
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
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color = connectionDotColor(connectionState), shape = CircleShape),
        )
    }
}

@Composable
private fun connectionDotColor(state: ConnectionState): Color {
    val colors = AgxTheme.colors
    return when (state) {
        ConnectionState.Ready -> colors.success
        ConnectionState.Connecting, ConnectionState.WakingTermux -> colors.warning
        is ConnectionState.AuthRequired -> colors.accentPrismBlue
        is ConnectionState.Error -> colors.error
        ConnectionState.Disconnected -> colors.textMuted
    }
}

private fun connectionShortLabel(state: ConnectionState): String = when (state) {
    ConnectionState.Ready -> "Local bridge ready"
    ConnectionState.Connecting -> "Connecting loopback..."
    ConnectionState.WakingTermux -> "Waking Termux..."
    is ConnectionState.AuthRequired -> "Google sign-in required"
    is ConnectionState.Error -> "Bridge error (${state.code})"
    ConnectionState.Disconnected -> "Bridge offline"
}

private fun buildWorkspaceGroups(sessions: ImmutableList<SessionSummary>): ImmutableList<WorkspaceSessionGroup> {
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

private fun extractFolderName(cwd: String): String {
    val cleaned = cwd.trim().trimEnd('/')
    if (cleaned.isEmpty()) return ""
    val idx = cleaned.lastIndexOf('/')
    return if (idx >= 0 && idx < cleaned.lastIndex) cleaned.substring(idx + 1) else cleaned
}

private fun shortenWorkspacePath(path: String): String {
    val cleaned = path.trim()
    if (cleaned.length <= 24) return cleaned
    return "...${cleaned.takeLast(21)}"
}

private fun formatUpdatedTimestamp(raw: String): String {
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
