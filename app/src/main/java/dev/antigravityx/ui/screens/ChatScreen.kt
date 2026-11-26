package dev.antigravityx.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.TurnState
import dev.antigravityx.ui.components.ComposerBar
import dev.antigravityx.ui.components.DEFAULT_SLASH_COMMANDS
import dev.antigravityx.ui.components.MarkdownText
import dev.antigravityx.ui.components.OndaMessageReveal
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.OndaWaveLoader
import dev.antigravityx.ui.components.OpticalBackdrop
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.components.ToolGroupBar
import dev.antigravityx.ui.components.UnknownEventCard
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList

/**
 * Primary chat workspace hosting the OpticalBackdrop, top app bar (drawer toggle, title/cwd,
 * connection pill), connection/auth action banner, empty-state Greeting + OverviewStatsCard,
 * keyed LazyColumn message stream with isolated streaming-text leaf and collapsible Thinking,
 * and floating ComposerBar anchored with Android 16 edge-to-edge IME insets.
 */
@Composable
fun ChatScreen(
    sessionTitle: String,
    workspaceCwd: String,
    connectionState: ConnectionState,
    turnState: TurnState,
    messages: ImmutableList<ChatMessage>,
    composerText: String,
    onComposerTextChange: (String) -> Unit,
    onSendPrompt: () -> Unit,
    onCancelTurn: () -> Unit,
    contextUsage: ContextUsage,
    selectedModel: ModelInfo?,
    selectedEffort: EffortLevel,
    agentMode: AgentMode,
    overviewStats: OverviewStats,
    selectedStatsRange: StatsRange,
    onSelectStatsRange: (StatsRange) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onCycleAgentMode: () -> Unit,
    onWakeTermux: () -> Unit,
    onSignInWithGoogle: (String) -> Unit,
    onRetryConnection: () -> Unit,
    modifier: Modifier = Modifier,
    availableCommands: ImmutableList<SlashCommand> = DEFAULT_SLASH_COMMANDS,
    isStatsLoading: Boolean = false,
    wallpaperOpacity: Float = 1f,
) {
    OpticalBackdrop(
        modifier = modifier.fillMaxSize(),
        wallpaperOpacity = wallpaperOpacity,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            ChatTopBar(
                title = sessionTitle.ifBlank { "AntiGravityX" },
                workspaceCwd = workspaceCwd,
                connectionState = connectionState,
                turnState = turnState,
                onOpenDrawer = onOpenDrawer,
            )

            if (connectionState !is ConnectionState.Ready) {
                ConnectionBanner(
                    state = connectionState,
                    onWakeTermux = onWakeTermux,
                    onSignInWithGoogle = onSignInWithGoogle,
                    onRetryConnection = onRetryConnection,
                    modifier = Modifier.padding(
                        horizontal = AgxSpacing.md,
                        vertical = AgxSpacing.xs,
                    ),
                )
            }

            if (messages.isEmpty()) {
                EmptyWorkspaceBody(
                    selectedModel = selectedModel,
                    overviewStats = overviewStats,
                    selectedRange = selectedStatsRange,
                    onSelectRange = onSelectStatsRange,
                    isStatsLoading = isStatsLoading,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
                ChatTimeline(
                    messages = messages,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }

            ComposerBar(
                text = composerText,
                onTextChange = onComposerTextChange,
                onSend = onSendPrompt,
                onCancel = onCancelTurn,
                turnState = turnState,
                contextUsage = contextUsage,
                selectedModel = selectedModel,
                selectedEffort = selectedEffort,
                agentMode = agentMode,
                onOpenModelPicker = onOpenModelPicker,
                onCycleAgentMode = onCycleAgentMode,
                availableCommands = availableCommands,
                isSendEnabled = connectionState is ConnectionState.Ready,
            )
        }
    }
}

@Composable
private fun ChatTopBar(
    title: String,
    workspaceCwd: String,
    connectionState: ConnectionState,
    turnState: TurnState,
    onOpenDrawer: () -> Unit,
) {
    val colors = AgxTheme.colors
    val shortCwd = remember(workspaceCwd) { formatShortCwd(workspaceCwd) }
    val (dotColor, statusText) = connectionPillSpec(connectionState, colors)
    val isPulseActive = connectionState is ConnectionState.Connecting ||
        connectionState is ConnectionState.WakingTermux ||
        turnState.isActive

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(AgxSpacing.minTapTarget)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onOpenDrawer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = "Open sessions drawer",
                tint = colors.textPrimary,
                modifier = Modifier.size(24.dp),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = AgxSpacing.xs),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (shortCwd.isNotEmpty()) {
                Text(
                    text = shortCwd,
                    style = AgxTextStyles.codeInline,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        OpticalPill(
            containerColor = colors.surfaceGlass,
            borderColor = colors.borderHairline,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OndaOrbitalPulse(
                    isActive = isPulseActive,
                    color = dotColor,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = statusText,
                    style = AgxTextStyles.badge,
                    color = colors.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(modifier = Modifier.width(AgxSpacing.xs))
    }
}

@Composable
private fun ConnectionBanner(
    state: ConnectionState,
    onWakeTermux: () -> Unit,
    onSignInWithGoogle: (String) -> Unit,
    onRetryConnection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val title: String
    val subtitle: String
    val actionLabel: String?
    val onAction: (() -> Unit)?
    val accent: Color

    when (state) {
        ConnectionState.Disconnected -> {
            title = "Local bridge offline"
            subtitle = "Start agx-bridge in Termux on 127.0.0.1:47291."
            actionLabel = "Wake Termux"
            onAction = onWakeTermux
            accent = colors.warning
        }
        ConnectionState.WakingTermux -> {
            title = "Waking Termux bridge"
            subtitle = "Launching Ubuntu proot bridge on 127.0.0.1..."
            actionLabel = null
            onAction = null
            accent = colors.accentPrismBlue
        }
        ConnectionState.Connecting -> {
            title = "Connecting to bridge"
            subtitle = "Syncing session and live models..."
            actionLabel = null
            onAction = null
            accent = colors.accentPrismBlue
        }
        is ConnectionState.AuthRequired -> {
            title = "Google sign-in required"
            subtitle = "Complete official agy OAuth in Chrome Custom Tabs."
            actionLabel = "Sign in with Google"
            onAction = { onSignInWithGoogle(state.url) }
            accent = colors.accentPrimary
        }
        is ConnectionState.Error -> {
            title = "Bridge error (${state.code.ifBlank { "connection" }})"
            subtitle = state.message.ifBlank { "Unable to reach local bridge." }
            actionLabel = "Retry"
            onAction = onRetryConnection
            accent = colors.error
        }
        ConnectionState.Ready -> return
    }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
        contentPadding = PaddingValues(AgxSpacing.md),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xxs)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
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
            if (actionLabel != null && onAction != null) {
                val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                        .clip(shape)
                        .background(colors.accentPrimary)
                        .clickable(role = Role.Button, onClick = onAction)
                        .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textOnAccent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyWorkspaceBody(
    selectedModel: ModelInfo?,
    overviewStats: OverviewStats,
    selectedRange: StatsRange,
    onSelectRange: (StatsRange) -> Unit,
    isStatsLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.lg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AgxSpacing.sm, start = AgxSpacing.xs, end = AgxSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Text(
                text = "What are we building?",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary,
            )
            val modelLine = selectedModel?.label?.ifBlank { selectedModel.id }
            Text(
                text = if (modelLine != null) {
                    "Local Antigravity session ready with $modelLine."
                } else {
                    "Local Antigravity workspace powered by agy acp."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }

        OverviewStatsCard(
            stats = overviewStats,
            selectedRange = selectedRange,
            onSelectRange = onSelectRange,
            isLoading = isStatsLoading,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ChatTimeline(
    messages: ImmutableList<ChatMessage>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val lastMessage = messages.lastOrNull()

    LaunchedEffect(messages.size, lastMessage?.text?.length, lastMessage?.toolCalls?.size) {
        if (messages.isNotEmpty()) {
            val lastIndex = messages.lastIndex
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: lastIndex
            if (lastIndex - lastVisible <= 2) {
                listState.scrollToItem(lastIndex)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = AgxSpacing.md,
            vertical = AgxSpacing.sm,
        ),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        items(
            items = messages,
            key = { it.id },
        ) { message ->
            OndaMessageReveal(key = message.id) {
                ChatMessageRow(message = message)
            }
        }
    }
}

@Composable
private fun ChatMessageRow(
    message: ChatMessage,
) {
    when (message.role) {
        MessageRole.USER -> UserMessageBubble(text = message.text)
        MessageRole.SYSTEM -> SystemMessageNotice(text = message.text, isError = message.isError)
        MessageRole.ASSISTANT -> AssistantMessageBlock(message = message)
    }
}

@Composable
private fun UserMessageBubble(
    text: String,
) {
    val colors = AgxTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        OpticalSurface(
            modifier = Modifier.widthIn(max = 312.dp),
            cornerRadius = AgxRadius.lg,
            blurRadius = 0.dp,
            elevation = 0.dp,
            containerColor = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f),
            contentPadding = PaddingValues(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary,
            )
        }
    }
}

@Composable
private fun SystemMessageNotice(
    text: String,
    isError: Boolean,
) {
    val colors = AgxTheme.colors
    val shape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isError) colors.errorSurface else colors.surfaceSubtle)
            .border(
                width = 1.dp,
                color = if (isError) colors.error.copy(alpha = 0.45f) else colors.borderSubtle,
                shape = shape,
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) colors.error else colors.textSecondary,
        )
    }
}

@Composable
private fun AssistantMessageBlock(
    message: ChatMessage,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        if (message.thought.isNotBlank()) {
            CollapsibleThoughtBlock(
                messageId = message.id,
                thought = message.thought,
                isComplete = message.isThoughtComplete,
            )
        }

        if (message.toolCalls.isNotEmpty()) {
            ToolGroupBar(tools = message.toolCalls)
        }

        if (message.unknownEvents.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs)) {
                message.unknownEvents.forEach { record ->
                    UnknownEventCard(record = record)
                }
            }
        }

        if (message.text.isNotEmpty() || message.isStreaming) {
            StreamingTextLeaf(
                text = message.text,
                isStreaming = message.isStreaming,
                isError = message.isError,
            )
        }
    }
}

@Composable
private fun CollapsibleThoughtBlock(
    messageId: String,
    thought: String,
    isComplete: Boolean,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    var expanded by remember(messageId) { mutableStateOf(!isComplete) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_thought_chevron_rotation",
    )
    val enterTransition = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
            ) + expandVertically(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
            )
        }
    }
    val exitTransition = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
            ) + shrinkVertically(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
            )
        }
    }

    OpticalSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
        containerColor = colors.surfaceSubtle,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
                Text(
                    text = if (isComplete) "Thought process" else "Thinking...",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse thoughts" else "Expand thoughts",
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            rotationZ = chevronRotation
                        },
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = enterTransition,
                exit = exitTransition,
            ) {
                Text(
                    text = thought,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(
                        start = AgxSpacing.md,
                        end = AgxSpacing.md,
                        bottom = AgxSpacing.md,
                    ),
                )
            }
        }
    }
}

/**
 * Isolated leaf composable for streaming assistant output so delta updates do not
 * force recomposition of sibling tool groups or collapsible thought blocks.
 */
@Composable
private fun StreamingTextLeaf(
    text: String,
    isStreaming: Boolean,
    isError: Boolean,
) {
    val colors = AgxTheme.colors

    OpticalSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.lg,
        blurRadius = 0.dp,
        elevation = 0.dp,
        contentPadding = PaddingValues(horizontal = AgxSpacing.md, vertical = AgxSpacing.md),
    ) {
        if (text.isEmpty() && isStreaming) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
            ) {
                OndaWaveLoader(isActive = true)
                Text(
                    text = "Thinking...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        } else {
            MarkdownText(
                text = text,
                isError = isError,
                isStreaming = isStreaming,
            )
        }
    }
}

private fun connectionPillSpec(state: ConnectionState, colors: AgxColors): Pair<Color, String> = when (state) {
    ConnectionState.Ready -> colors.success to "Ready"
    ConnectionState.Connecting -> colors.accentPrismBlue to "Connecting"
    ConnectionState.WakingTermux -> colors.accentPrismBlue to "Waking"
    is ConnectionState.AuthRequired -> colors.warning to "Sign in"
    ConnectionState.Disconnected -> colors.textMuted to "Offline"
    is ConnectionState.Error -> colors.error to "Error"
}

private fun formatShortCwd(cwd: String): String {
    val trimmed = cwd.trim().trimEnd('/')
    if (trimmed.isEmpty()) return ""
    val idx = trimmed.lastIndexOf('/')
    return if (idx >= 0 && idx < trimmed.lastIndex) trimmed.substring(idx + 1) else trimmed
}
