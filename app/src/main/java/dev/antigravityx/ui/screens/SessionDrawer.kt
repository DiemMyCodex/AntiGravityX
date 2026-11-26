package dev.antigravityx.ui.screens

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
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.motion.rememberPressScaleState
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
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion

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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.sm),
            ) {
                NewConversationButton(
                    reducedMotion = reducedMotion,
                    onClick = onNewConversation,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = AgxSpacing.sm),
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
                                onClick = { onSelectSession(session) },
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

@Composable
private fun SessionHistoryRow(
    session: SessionSummary,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val rowShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    val titleText = session.title.trim().ifEmpty { "Untitled conversation" }
    val updatedLabel = remember(session.updatedAt) { formatUpdatedTimestamp(session.updatedAt) }
    val cwdBadge = remember(session.cwd) { extractFolderName(session.cwd) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AgxSpacing.minTapTarget)
            .graphicsLayer {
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
            .clickable(role = Role.Button, onClick = onClick)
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
