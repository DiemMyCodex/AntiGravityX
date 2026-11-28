package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.ui.components.AgxSampledGlassBackdrop
import dev.antigravityx.ui.components.LocalAgxBackdropState
import dev.antigravityx.ui.components.ModelFamilyGlyph
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch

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

    val drawerSheetShape = remember { RoundedCornerShape(topEnd = 32.dp, bottomEnd = 32.dp) }
    val drawerCardShape = remember { RoundedCornerShape(28.dp) }
    val cardRimBrush = remember(colors) {
        Brush.verticalGradient(
            colors = listOf(
                colors.prismRimStart.copy(alpha = if (colors.isDark) 0.45f else 0.92f),
                colors.borderHairline,
                colors.prismRimEnd.copy(alpha = if (colors.isDark) 0.30f else 0.72f),
            ),
        )
    }

    ModalDrawerSheet(
        modifier = modifier
            .widthIn(min = 286.dp, max = 324.dp)
            .fillMaxHeight(),
        drawerShape = drawerSheetShape,
        drawerContainerColor = Color.Transparent,
        drawerContentColor = colors.textPrimary,
        drawerTonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        val backdropState = LocalAgxBackdropState.current
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                .graphicsLayer {
                    shape = drawerCardShape
                    clip = true
                    shadowElevation = 18.dp.toPx()
                    ambientShadowColor = colors.scrim
                    spotShadowColor = colors.scrim
                }
                .border(width = 1.dp, brush = cardRimBrush, shape = drawerCardShape),
        ) {
            AgxSampledGlassBackdrop(
                backdropState = backdropState,
                modifier = Modifier.matchParentSize(),
                blurRadiusPx = 48f,
                tintColor = colors.surfaceGlassElevated.copy(alpha = 1f),
                tintAlpha = if (colors.isDark) 0.82f else 0.84f,
                fallbackAlpha = 0.96f,
                foundationColor = colors.canvas,
                sheenAlpha = if (colors.isDark) 0.10f else 0.16f,
                blurEnabled = !reducedMotion,
            )
            Column(
                modifier = Modifier.fillMaxHeight(),
            ) {
                DrawerHeader(
                    connectionState = connectionState,
                    reducedMotion = reducedMotion,
                    onRefreshSessions = onRefreshSessions,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.xs),
                ) {
                    NewConversationButton(
                        reducedMotion = reducedMotion,
                        onClick = {
                            expandedActionSessionId = null
                            onNewConversation()
                        },
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.xs),
                    thickness = 1.dp,
                    color = colors.borderSubtle.copy(alpha = 0.65f),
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
                            vertical = AgxSpacing.xs,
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
                                    sessionCount = group.sessions.size,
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
                    modifier = Modifier.padding(horizontal = AgxSpacing.lg),
                    thickness = 1.dp,
                    color = colors.borderSubtle.copy(alpha = 0.65f),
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
    val isPulsing = connectionState is ConnectionState.Connecting ||
        connectionState is ConnectionState.StartingRuntime
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val refreshRotation = remember { Animatable(0f) }
    val badgeShape = remember { RoundedCornerShape(11.dp) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AgxSpacing.lg, end = AgxSpacing.sm, top = AgxSpacing.md, bottom = AgxSpacing.xs),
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
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                colors.accentPrismBlue.copy(alpha = 0.22f),
                                colors.accentPrimary.copy(alpha = 0.22f),
                            ),
                        ),
                        shape = badgeShape,
                    )
                    .border(
                        width = 1.dp,
                        color = colors.accentPrimary.copy(alpha = 0.36f),
                        shape = badgeShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                ModelFamilyGlyph(
                    family = "gemini",
                    modelId = "gemini",
                    isSelected = true,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AntiGravityX",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    OndaOrbitalPulse(
                        isActive = isPulsing,
                        color = statusDotColor,
                        modifier = Modifier.size(11.dp),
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
        }

        if (onRefreshSessions != null) {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by rememberPressScaleState(
                pressed = pressed,
                reducedMotion = reducedMotion,
                pressedScale = 0.90f,
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = 44.dp,
                        minHeight = 44.dp,
                    )
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (!reducedMotion) {
                                scope.launch {
                                    refreshRotation.snapTo(0f)
                                    refreshRotation.animateTo(360f, AgxMotion.StandardFloat)
                                }
                            }
                            onRefreshSessions()
                        },
                    )
                    .semantics { contentDescription = "Refresh sessions" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceSubtle.copy(alpha = 0.85f))
                        .border(width = 1.dp, color = colors.borderHairline, shape = CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier
                            .size(17.dp)
                            .graphicsLayer {
                                rotationZ = refreshRotation.value
                            },
                    )
                }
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
        pressedScale = 0.965f,
    )
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
    val gradient = remember(colors) {
        Brush.horizontalGradient(
            colors = listOf(
                colors.accentPrimary,
                colors.accentSecondary,
            ),
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = pillShape
                clip = true
                shadowElevation = 6.dp.toPx()
                ambientShadowColor = colors.accentPrimary.copy(alpha = 0.45f)
                spotShadowColor = colors.accentPrimary.copy(alpha = 0.45f)
            }
            .background(brush = gradient)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.24f),
                shape = pillShape,
            )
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
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textOnAccent,
            maxLines = 1,
        )
    }
}
