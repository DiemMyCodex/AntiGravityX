package dev.antigravityx.ui.screens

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
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import dev.antigravityx.ui.components.AgxSampledGlassBackdrop
import dev.antigravityx.ui.components.LocalAgxBackdropState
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
import kotlinx.collections.immutable.persistentListOf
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
    runningSessionIds: ImmutableList<String> = persistentListOf(),
    onResumeSession: (SessionSummary) -> Unit = onSelectSession,
    onRenameSession: (SessionSummary, String) -> Unit = { _, _ -> },
    onDeleteSession: (SessionSummary) -> Unit = {},
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var expandedActionSessionId by remember { mutableStateOf<String?>(null) }
    var renameTargetSession by remember { mutableStateOf<SessionSummary?>(null) }
    var deleteTargetSession by remember { mutableStateOf<SessionSummary?>(null) }

    val groupedSessions = remember(sessions) {
        buildWorkspaceGroups(sessions)
    }

    ModalDrawerSheet(
        modifier = modifier
            .widthIn(min = 280.dp, max = 316.dp)
            .fillMaxHeight(),
        drawerContainerColor = Color.Transparent,
        drawerContentColor = colors.textPrimary,
    ) {
        val backdropState = LocalAgxBackdropState.current
        Box(modifier = Modifier.fillMaxHeight()) {
            AgxSampledGlassBackdrop(
                backdropState = backdropState,
                modifier = Modifier.matchParentSize(),
                blurRadiusPx = 46f,
                tintColor = colors.surfaceGlassElevated.copy(alpha = 1f),
                tintAlpha = if (colors.isDark) 0.78f else 0.76f,
                fallbackAlpha = 0.94f,
                foundationColor = colors.canvas,
                sheenAlpha = if (colors.isDark) 0.10f else 0.16f,
                blurEnabled = !reducedMotion,
            )
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
            DrawerHeader(
                connectionState = connectionState,
                reducedMotion = reducedMotion,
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
                    onClick = {
                        expandedActionSessionId = null
                        onNewConversation()
                    },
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
                        item(
                            key = "workspace_${group.cwdKey}",
                            contentType = "workspace_header",
                        ) {
                            WorkspaceGroupHeader(
                                label = group.label,
                                fullPath = group.cwdKey,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (reducedMotion) null else AgxMotion.standardSpec(false),
                                    placementSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
                                    fadeOutSpec = if (reducedMotion) null else AgxMotion.snappySpec(false),
                                ),
                            )
                        }
                        items(
                            items = group.sessions,
                            key = { it.sessionId },
                            contentType = { "session_row" },
                        ) { session ->
                            SessionHistoryRow(
                                session = session,
                                isActive = session.sessionId == activeSessionId,
                                isRunning = session.sessionId in runningSessionIds,
                                isActionsExpanded = expandedActionSessionId == session.sessionId,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    expandedActionSessionId = null
                                    onSelectSession(session)
                                },
                                onLongClick = {
                                    expandedActionSessionId = if (expandedActionSessionId == session.sessionId) {
                                        null
                                    } else {
                                        session.sessionId
                                    }
                                },
                                onResume = {
                                    expandedActionSessionId = null
                                    onResumeSession(session)
                                },
                                onRename = {
                                    expandedActionSessionId = null
                                    renameTargetSession = session
                                },
                                onDelete = {
                                    expandedActionSessionId = null
                                    deleteTargetSession = session
                                },
                                onDismissActions = {
                                    expandedActionSessionId = null
                                },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (reducedMotion) null else AgxMotion.standardSpec(false),
                                    placementSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
                                    fadeOutSpec = if (reducedMotion) null else AgxMotion.snappySpec(false),
                                ),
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
                reducedMotion = reducedMotion,
                onClick = {
                    expandedActionSessionId = null
                    onOpenSettings()
                },
            )
        }
        }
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
    reducedMotion: Boolean,
    onRefreshSessions: (() -> Unit)?,
) {
    val colors = AgxTheme.colors
    val statusDotColor = connectionDotColor(connectionState)
    val statusLabel = connectionShortLabel(connectionState)
    val haptic = LocalHapticFeedback.current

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
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by rememberPressScaleState(
                pressed = pressed,
                reducedMotion = reducedMotion,
                pressedScale = 0.90f,
            )
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRefreshSessions()
                },
                interactionSource = interaction,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = AgxSpacing.minTapTarget,
                        minHeight = AgxSpacing.minTapTarget,
                    )
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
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
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.96f,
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
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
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
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors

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
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.975f,
    )
    val rowBg by animateColorAsState(
        targetValue = when {
            isActionsExpanded -> colors.surfaceHover
            isActive -> colors.surfaceHover
            else -> Color.Transparent
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "session_row_bg",
    )
    val rowBorder by animateColorAsState(
        targetValue = when {
            isActionsExpanded -> colors.accentPrimary.copy(alpha = 0.65f)
            isActive -> colors.accentPrimary.copy(alpha = 0.50f)
            else -> Color.Transparent
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "session_row_border",
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (isActive) colors.accentPrimary else Color.Transparent,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "session_indicator_color",
    )
    val indicatorScaleY by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.35f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "session_indicator_scale",
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "session_indicator_alpha",
    )
    val menuEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(AgxMotion.standardSpec(false)) + expandVertically(AgxMotion.standardSpec(false))
        }
    }
    val menuExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(AgxMotion.snappySpec(false)) + shrinkVertically(AgxMotion.snappySpec(false))
        }
    }

    val rowShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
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
            .border(width = 1.dp, color = rowBorder, shape = rowShape),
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
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(24.dp)
                    .graphicsLayer {
                        scaleY = indicatorScaleY
                        alpha = indicatorAlpha
                    }
                    .background(
                        color = indicatorColor,
                        shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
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
                    .background(colors.surfaceSubtle.copy(alpha = 0.72f))
                    .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
            ) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = colors.borderSubtle,
                    modifier = Modifier.padding(bottom = AgxSpacing.xs),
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
private fun SessionActionRow(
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
    val rowShape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }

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
private fun RenameSessionDialog(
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
private fun DrawerSettingsEntry(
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
    val rowShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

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
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderSubtle, shape = rowShape)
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
        ConnectionState.Connecting, ConnectionState.StartingRuntime -> colors.warning
        ConnectionState.SetupRequired -> colors.accentPrimary
        is ConnectionState.AuthRequired -> colors.accentPrismBlue
        is ConnectionState.Error -> colors.error
        ConnectionState.Disconnected -> colors.textMuted
    }
}

private fun connectionShortLabel(state: ConnectionState): String = when (state) {
    ConnectionState.Ready -> "Embedded runtime ready"
    ConnectionState.Connecting -> "Connecting loopback..."
    ConnectionState.StartingRuntime -> "Starting PRoot runtime..."
    ConnectionState.SetupRequired -> "Runtime setup required"
    is ConnectionState.AuthRequired -> "Google sign-in required"
    is ConnectionState.Error -> "Bridge error (${state.code})"
    ConnectionState.Disconnected -> "Embedded runtime stopped"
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
