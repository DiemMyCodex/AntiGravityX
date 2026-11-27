package dev.antigravityx.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.TurnState
import dev.antigravityx.ui.components.AgxProgressiveGlassScrim
import dev.antigravityx.ui.components.AgxSampledGlassBackdrop
import dev.antigravityx.ui.components.ComposerBar
import dev.antigravityx.ui.components.DEFAULT_SLASH_COMMANDS
import dev.antigravityx.ui.components.LocalAgxBackdropState
import dev.antigravityx.ui.components.MarkdownText
import dev.antigravityx.ui.components.OndaMessageReveal
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.OndaWaveLoader
import dev.antigravityx.ui.components.OpticalBackdrop
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.components.ToolGroupBar
import dev.antigravityx.ui.components.UnknownEventCard
import dev.antigravityx.ui.components.agxBlurSource
import dev.antigravityx.ui.components.rememberAgxBackdropState
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
private data class StarterPromptItem(
    val title: String,
    val prompt: String,
    val icon: ImageVector,
)

private val STARTER_PROMPTS: List<StarterPromptItem> = listOf(
    StarterPromptItem(
        title = "Build me a web app",
        prompt = "Build me a modern responsive web app with clean layout and interactive states.",
        icon = Icons.Rounded.Web,
    ),
    StarterPromptItem(
        title = "Audit this workspace",
        prompt = "Inspect the workspace structure, summarize key entry points, and flag any risks.",
        icon = Icons.Rounded.Code,
    ),
    StarterPromptItem(
        title = "Debug & refactor code",
        prompt = "Help me trace a bug, simplify complex logic, and verify with tests.",
        icon = Icons.Rounded.AutoFixHigh,
    ),
)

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
    onStartRuntime: () -> Unit,
    onOpenSetupWizard: () -> Unit,
    onSignInWithGoogle: (String) -> Unit,
    onRetryConnection: () -> Unit,
    modifier: Modifier = Modifier,
    isSubmittingAuthCode: Boolean = false,
    authErrorMessage: String? = null,
    canCancelAuth: Boolean = false,
    onSubmitAuthCode: (String) -> Unit = {},
    onCancelAuth: () -> Unit = {},
    availableCommands: ImmutableList<SlashCommand> = DEFAULT_SLASH_COMMANDS,
    isStatsLoading: Boolean = false,
    wallpaperOpacity: Float = 1f,
    activeSessionId: String? = null,
    pendingAttachments: ImmutableList<ImageAttachment> = persistentListOf(),
    onAttachImages: ((List<Uri>) -> Unit)? = null,
    onPasteImage: (() -> Unit)? = null,
    onRemoveAttachment: ((String) -> Unit)? = null,
    quotaBuckets: ImmutableList<QuotaBucket> = persistentListOf(),
    isQuotaLoading: Boolean = false,
    onRefreshQuota: (() -> Unit)? = null,
    onQuickCompact: (() -> Unit)? = null,
    isModelPickerOpen: Boolean = false,
    isOverlayOpen: Boolean = false,
    swarmSnapshot: SwarmSnapshot? = null,
    isSwarmStripDismissed: Boolean = false,
    onOpenSwarmBoard: () -> Unit = {},
    onDismissSwarmStrip: () -> Unit = {},
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val parentBackdropState = LocalAgxBackdropState.current
    val backdropState = parentBackdropState ?: rememberAgxBackdropState()
    var lastNonReadyState by remember { mutableStateOf<ConnectionState>(ConnectionState.Disconnected) }
    if (connectionState !is ConnectionState.Ready) {
        lastNonReadyState = connectionState
    }

    var topOverlayHeightPx by remember { mutableIntStateOf(0) }
    var composerDockHeightPx by remember { mutableIntStateOf(0) }
    var showScrollToBottom by remember(activeSessionId) { mutableStateOf(false) }
    var scrollToLatestSignal by remember { mutableIntStateOf(0) }

    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val effectiveBottomInsetPx = maxOf(navBottomPx, imeBottomPx)

    val topContentPadding = with(density) {
        if (topOverlayHeightPx > 0) topOverlayHeightPx.toDp() + AgxSpacing.xs else 72.dp
    }
    val bottomContentPadding = with(density) {
        val baseDock = if (composerDockHeightPx > 0) composerDockHeightPx else 120.dp.roundToPx()
        (effectiveBottomInsetPx + baseDock).toDp() + AgxSpacing.sm
    }

    val bannerEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(AgxMotion.standardSpec(false)) +
                slideInVertically(AgxMotion.standardSpec(false)) { -it / 2 } +
                expandVertically(AgxMotion.standardSpec(false))
        }
    }
    val bannerExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(AgxMotion.snappySpec(false)) +
                slideOutVertically(AgxMotion.snappySpec(false)) { -it / 2 } +
                shrinkVertically(AgxMotion.snappySpec(false))
        }
    }
    val pillEnter = remember(reducedMotion) {
        if (reducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(AgxMotion.ondaSpec(false)) +
                slideInVertically(AgxMotion.ondaSpec(false)) { it / 2 } +
                scaleIn(AgxMotion.ondaSpec(false), initialScale = 0.85f)
        }
    }
    val pillExit = remember(reducedMotion) {
        if (reducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(AgxMotion.snappySpec(false)) +
                slideOutVertically(AgxMotion.snappySpec(false)) { it / 2 } +
                scaleOut(AgxMotion.snappySpec(false), targetScale = 0.85f)
        }
    }

    CompositionLocalProvider(LocalAgxBackdropState provides backdropState) {
        Box(modifier = modifier.fillMaxSize()) {
            // LAYER 1: Full-screen scrollable canvas recorded into backdropState for Onda frosted mist sampling.
            OpticalBackdrop(
                modifier = Modifier
                    .fillMaxSize()
                    .agxBlurSource(
                        state = backdropState,
                        isActive = { !isOverlayOpen },
                    ),
                wallpaperOpacity = wallpaperOpacity,
            ) {
                AnimatedContent(
                    targetState = messages.isEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (fadeIn(AgxMotion.standardSpec(false)) +
                                scaleIn(AgxMotion.standardSpec(false), initialScale = 0.985f)) togetherWith
                                (fadeOut(AgxMotion.snappySpec(false)) +
                                    scaleOut(AgxMotion.snappySpec(false), targetScale = 0.985f))
                        }
                    },
                    contentKey = { it },
                    label = "chat_workspace_content_switch",
                ) { isEmpty ->
                    if (isEmpty) {
                        EmptyWorkspaceBody(
                            workspaceCwd = workspaceCwd,
                            connectionState = connectionState,
                            selectedModel = selectedModel,
                            overviewStats = overviewStats,
                            selectedRange = selectedStatsRange,
                            onSelectRange = onSelectStatsRange,
                            onSelectStarterPrompt = onComposerTextChange,
                            isStatsLoading = isStatsLoading,
                            topPadding = topContentPadding,
                            bottomPadding = bottomContentPadding,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        ChatTimeline(
                            messages = messages,
                            activeSessionId = activeSessionId,
                            topPadding = topContentPadding,
                            bottomPadding = bottomContentPadding,
                            imeBottomPx = imeBottomPx,
                            scrollToLatestSignal = scrollToLatestSignal,
                            onCanScrollForwardChange = { showScrollToBottom = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // Soft Onda progressive mist scrims behind top header and bottom floating dock.
            AgxProgressiveGlassScrim(
                topToBottom = true,
                scrimColor = colors.canvas,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topContentPadding + 14.dp),
            )
            AgxProgressiveGlassScrim(
                topToBottom = false,
                scrimColor = colors.canvas,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomContentPadding + 18.dp),
            )

            // LAYER 2: Floating frosted top header + connection banner.
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topOverlayHeightPx = it.height },
            ) {
                ChatTopBar(
                    title = sessionTitle.ifBlank { "AntiGravityX" },
                    workspaceCwd = workspaceCwd,
                    connectionState = connectionState,
                    turnState = turnState,
                    swarmSnapshot = swarmSnapshot,
                    showSwarmReopenPill = swarmSnapshot?.active == true && isSwarmStripDismissed,
                    onOpenSwarmBoard = onOpenSwarmBoard,
                    onOpenDrawer = onOpenDrawer,
                )

                AnimatedVisibility(
                    visible = connectionState !is ConnectionState.Ready,
                    enter = bannerEnter,
                    exit = bannerExit,
                ) {
                    ConnectionBanner(
                        state = lastNonReadyState,
                        onStartRuntime = onStartRuntime,
                        onOpenSetupWizard = onOpenSetupWizard,
                        onSignInWithGoogle = onSignInWithGoogle,
                        onRetryConnection = onRetryConnection,
                        isSubmittingAuthCode = isSubmittingAuthCode,
                        authErrorMessage = authErrorMessage,
                        canCancelAuth = canCancelAuth,
                        onSubmitAuthCode = onSubmitAuthCode,
                        onCancelAuth = onCancelAuth,
                        modifier = Modifier.padding(
                            horizontal = AgxSpacing.md,
                            vertical = AgxSpacing.xs,
                        ),
                    )
                }
            }

            // LAYER 3: Anchored Latest pill + floating Onda frosted ComposerBar.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .graphicsLayer { clip = false },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    visible = showScrollToBottom && messages.isNotEmpty(),
                    enter = pillEnter,
                    exit = pillExit,
                    modifier = Modifier.padding(bottom = AgxSpacing.xs),
                ) {
                    ScrollToBottomPill(
                        reducedMotion = reducedMotion,
                        containerColor = colors.surfaceGlassElevated,
                        contentColor = colors.textPrimary,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scrollToLatestSignal += 1
                        },
                    )
                }

                AnimatedVisibility(
                    visible = swarmSnapshot?.active == true && !isSwarmStripDismissed,
                    enter = pillEnter,
                    exit = pillExit,
                    modifier = Modifier.padding(bottom = AgxSpacing.xs),
                ) {
                    val activeSwarm = swarmSnapshot
                    if (activeSwarm != null) {
                        dev.antigravityx.ui.components.SwarmStatusStrip(
                            swarm = activeSwarm,
                            onOpenBoard = onOpenSwarmBoard,
                            onDismissStrip = onDismissSwarmStrip,
                        )
                    }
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
                    onQuickCompact = onQuickCompact,
                    isModelPickerOpen = isModelPickerOpen,
                    pendingAttachments = pendingAttachments,
                    onAttachImages = onAttachImages,
                    onPasteImage = onPasteImage,
                    onRemoveAttachment = onRemoveAttachment,
                    quotaBuckets = quotaBuckets,
                    isQuotaLoading = isQuotaLoading,
                    onRefreshQuota = onRefreshQuota,
                    onDockHeightChanged = { composerDockHeightPx = it },
                )
            }
        }
    }
}

@Composable
private fun ChatTopBar(
    title: String,
    workspaceCwd: String,
    connectionState: ConnectionState,
    turnState: TurnState,
    swarmSnapshot: SwarmSnapshot?,
    showSwarmReopenPill: Boolean,
    onOpenSwarmBoard: () -> Unit,
    onOpenDrawer: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val shortCwd = remember(workspaceCwd) { formatShortCwd(workspaceCwd) }
    val (dotColor, statusText) = connectionPillSpec(connectionState, colors)
    val isPulseActive = connectionState is ConnectionState.Connecting ||
        connectionState is ConnectionState.StartingRuntime ||
        turnState.isActive
    val menuInteraction = remember { MutableInteractionSource() }
    val menuPressed by menuInteraction.collectIsPressedAsState()
    val menuScale by rememberPressScaleState(
        pressed = menuPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.92f,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(AgxSpacing.minTapTarget)
                .graphicsLayer {
                    scaleX = menuScale
                    scaleY = menuScale
                }
                .clip(CircleShape)
                .clickable(
                    interactionSource = menuInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenDrawer()
                    },
                ),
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

        if (showSwarmReopenPill && swarmSnapshot != null) {
            val swarmAccent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
            OpticalPill(
                containerColor = swarmAccent.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
                borderColor = swarmAccent.copy(alpha = 0.45f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenSwarmBoard()
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = "Open Swarm Board (Alt+S)",
                        tint = swarmAccent,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "${swarmSnapshot.members.size}",
                        style = AgxTextStyles.badge,
                        color = colors.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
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
    onStartRuntime: () -> Unit,
    onOpenSetupWizard: () -> Unit,
    onSignInWithGoogle: (String) -> Unit,
    onRetryConnection: () -> Unit,
    isSubmittingAuthCode: Boolean = false,
    authErrorMessage: String? = null,
    canCancelAuth: Boolean = false,
    onSubmitAuthCode: (String) -> Unit = {},
    onCancelAuth: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val title: String
    val subtitle: String
    val actionLabel: String?
    val onAction: (() -> Unit)?
    val accent: Color

    when (state) {
        ConnectionState.Disconnected -> {
            title = "Embedded runtime stopped"
            subtitle = "Start the Ubuntu PRoot bridge on 127.0.0.1:47291."
            actionLabel = "Start Runtime"
            onAction = onStartRuntime
            accent = colors.warning
        }
        ConnectionState.SetupRequired -> {
            title = "Runtime setup required"
            subtitle = "Grant Documents storage access and import or install the Ubuntu rootfs."
            actionLabel = "Setup Runtime"
            onAction = onOpenSetupWizard
            accent = colors.accentPrimary
        }
        ConnectionState.StartingRuntime -> {
            title = "Starting Ubuntu PRoot runtime..."
            subtitle = "Launching embedded bridge on 127.0.0.1:47291..."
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
            subtitle = "1. Open Google login & copy the code. 2. Paste it below."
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
        blurRadius = 20.dp,
        elevation = AgxElevation.card,
        frostedBackdrop = true,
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
                val actionInteraction = remember { MutableInteractionSource() }
                val pressed by actionInteraction.collectIsPressedAsState()
                val pressScale by rememberPressScaleState(
                    pressed = pressed,
                    reducedMotion = reducedMotion,
                    pressedScale = 0.96f,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                        .graphicsLayer {
                            scaleX = pressScale
                            scaleY = pressScale
                        }
                        .clip(shape)
                        .background(colors.accentPrimary)
                        .clickable(
                            interactionSource = actionInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAction()
                            },
                        )
                        .padding(horizontal = AgxSpacing.lg, vertical = AgxSpacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textOnAccent,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (state is ConnectionState.AuthRequired) {
                var draftAuthCode by rememberSaveable(state.url) { mutableStateOf("") }
                val canSubmit = draftAuthCode.trim().isNotEmpty() && !isSubmittingAuthCode

                OutlinedTextField(
                    value = draftAuthCode,
                    onValueChange = { draftAuthCode = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmittingAuthCode,
                    singleLine = true,
                    shape = RoundedCornerShape(AgxRadius.sm),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accentPrimary,
                        unfocusedBorderColor = colors.borderHairline,
                        cursorColor = colors.accentPrimary,
                    ),
                    placeholder = {
                        Text(
                            text = "Paste Google code (4/0A... or URL)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (canSubmit) onSubmitAuthCode(draftAuthCode)
                        },
                    ),
                )

                if (!authErrorMessage.isNullOrBlank()) {
                    SelectionContainer {
                        Text(
                            text = authErrorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    if (canCancelAuth) {
                        OpticalPill(
                            modifier = Modifier.defaultMinSize(minHeight = AgxSpacing.minTapTarget),
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.borderHairline,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = {
                                if (!isSubmittingAuthCode) onCancelAuth()
                            },
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    OpticalPill(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = AgxSpacing.minTapTarget),
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        onClick = {
                            if (!isSubmittingAuthCode) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clipText = clipboard?.primaryClip?.getItemAt(0)
                                    ?.coerceToText(context)?.toString()?.trim().orEmpty()
                                if (clipText.isNotEmpty()) {
                                    draftAuthCode = clipText
                                }
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Paste Code",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }

                    val submitShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }
                    Box(
                        modifier = Modifier
                            .weight(1.3f)
                            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                            .clip(submitShape)
                            .background(if (canSubmit) colors.accentPrimary else colors.surfaceSubtle)
                            .clickable(
                                enabled = canSubmit,
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSubmitAuthCode(draftAuthCode)
                                },
                            )
                            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (isSubmittingAuthCode) "Verifying..." else "Verify Code",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (canSubmit) colors.textOnAccent else colors.textMuted,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyWorkspaceBody(
    workspaceCwd: String,
    connectionState: ConnectionState,
    selectedModel: ModelInfo?,
    overviewStats: OverviewStats,
    selectedRange: StatsRange,
    onSelectRange: (StatsRange) -> Unit,
    onSelectStarterPrompt: (String) -> Unit,
    isStatsLoading: Boolean,
    topPadding: androidx.compose.ui.unit.Dp = AgxSpacing.sm,
    bottomPadding: androidx.compose.ui.unit.Dp = AgxSpacing.sm,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val shortCwd = remember(workspaceCwd) { formatShortCwd(workspaceCwd).ifEmpty { "workspace" } }

    Box(modifier = modifier) {
        EmptyStateOpticalAura(
            reducedMotion = reducedMotion,
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = AgxSpacing.md,
                    end = AgxSpacing.md,
                    top = topPadding,
                    bottom = bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AgxSpacing.xs, start = AgxSpacing.xs, end = AgxSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Text(
                    text = "What are we building?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                )
                val modelLine = remember(selectedModel?.label, selectedModel?.id) {
                    selectedModel?.label?.ifBlank { selectedModel.id }?.let { raw ->
                        GREETING_EFFORT_PAREN_REGEX.replace(raw, "").trim().ifBlank { raw }
                    }
                }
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

            // Starter prompt chips with staggered entrance & tactile press-bounce
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                STARTER_PROMPTS.forEachIndexed { index, item ->
                    StarterPromptChip(
                        item = item,
                        staggerIndex = index,
                        reducedMotion = reducedMotion,
                        onClick = { onSelectStarterPrompt(item.prompt) },
                    )
                }
            }

            // Compact workspace context pill: Local | <short cwd> | Live
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                WorkspaceContextPill(
                    shortCwd = shortCwd,
                    connectionState = connectionState,
                )
            }
        }
    }
}

/**
 * Subtle GPU atmospheric optical aura behind EmptyWorkspaceBody.
 * Only mounted while EmptyWorkspaceBody is active; freezes to 0fps under reducedMotion.
 */
@Composable
private fun EmptyStateOpticalAura(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val drift: Float = if (!reducedMotion) {
        val transition = rememberInfiniteTransition(label = "empty_aura_transition")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "empty_aura_drift",
        )
        animated
    } else {
        0.5f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val minDim = size.minDimension.coerceAtLeast(1f)
        val primaryAuraAlpha = if (colors.isDark) 0.16f else 0.24f
        val prismAuraAlpha = if (colors.isDark) 0.14f else 0.20f

        val orb1Center = Offset(
            x = w * (0.20f + 0.12f * drift),
            y = h * (0.76f - 0.08f * drift),
        )
        val orb2Center = Offset(
            x = w * (0.82f - 0.10f * drift),
            y = h * (0.84f - 0.06f * (1f - drift)),
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.accentSecondary.copy(alpha = primaryAuraAlpha),
                    Color.Transparent,
                ),
                center = orb1Center,
                radius = minDim * 0.72f,
            ),
            radius = minDim * 0.72f,
            center = orb1Center,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.accentPrismBlue.copy(alpha = prismAuraAlpha),
                    Color.Transparent,
                ),
                center = orb2Center,
                radius = minDim * 0.64f,
            ),
            radius = minDim * 0.64f,
            center = orb2Center,
        )
    }
}

@Composable
private fun WorkspaceContextPill(
    shortCwd: String,
    connectionState: ConnectionState,
) {
    val colors = AgxTheme.colors
    val (dotColor, statusText) = when (connectionState) {
        ConnectionState.Ready -> colors.success to "Live"
        ConnectionState.Connecting, ConnectionState.StartingRuntime -> colors.accentPrismBlue to "Starting"
        ConnectionState.SetupRequired -> colors.warning to "Setup"
        is ConnectionState.AuthRequired -> colors.warning to "Sign in"
        ConnectionState.Disconnected -> colors.textMuted to "Stopped"
        is ConnectionState.Error -> colors.error to "Error"
    }

    OpticalPill(
        containerColor = colors.surfaceGlass,
        borderColor = colors.borderHairline,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Text(
                text = "Local",
                style = AgxTextStyles.badge,
                color = colors.textSecondary,
                maxLines = 1,
            )
            Text(
                text = "|",
                style = AgxTextStyles.badge,
                color = colors.textMuted,
                maxLines = 1,
            )
            Text(
                text = shortCwd,
                style = AgxTextStyles.codeInline,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "|",
                style = AgxTextStyles.badge,
                color = colors.textMuted,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(color = dotColor, shape = CircleShape),
            )
            Text(
                text = statusText,
                style = AgxTextStyles.badge,
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StarterPromptChip(
    item: StarterPromptItem,
    staggerIndex: Int,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    val reveal = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            if (staggerIndex > 0) delay(staggerIndex * 55L)
            reveal.animateTo(1f, AgxMotion.OndaBouncyFloat)
        }
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.97f,
    )
    val chipShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                val p = reveal.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * 14.dp.toPx()
                scaleX = pressScale
                scaleY = pressScale
                shape = chipShape
                clip = true
            }
            .background(colors.surfaceGlass)
            .border(width = 1.dp, color = colors.borderHairline, shape = chipShape)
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
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = if (colors.isDark) colors.accentPrismBlue else colors.accentPrimary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ChatTimeline(
    messages: ImmutableList<ChatMessage>,
    activeSessionId: String?,
    topPadding: androidx.compose.ui.unit.Dp = AgxSpacing.xs,
    bottomPadding: androidx.compose.ui.unit.Dp = AgxSpacing.lg,
    imeBottomPx: Int = 0,
    scrollToLatestSignal: Int = 0,
    onCanScrollForwardChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val reducedMotion = AgxTheme.reducedMotion
    val listState = rememberLazyListState()
    val lastMessage = messages.lastOrNull()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()

    // Sticky auto-scroll: use a single stable MutableState so NestedScrollConnection never
    // captures a stale delegate when switching Chat A -> Chat B or assigning a new sessionId.
    val userPinnedToBottomState = remember { mutableStateOf(true) }
    var userPinnedToBottom by userPinnedToBottomState
    var pendingSessionScroll by remember { mutableStateOf(true) }
    var lastObservedSessionId by remember { mutableStateOf(activeSessionId) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var lastViewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeSessionId) {
        if (lastObservedSessionId != activeSessionId) {
            val switchingExistingSessions = lastObservedSessionId != null && activeSessionId != null
            lastObservedSessionId = activeSessionId
            if (switchingExistingSessions || userPinnedToBottom) {
                pendingSessionScroll = true
                userPinnedToBottom = true
            }
        }
    }

    val showScrollToBottom by remember(listState) {
        derivedStateOf { listState.canScrollForward }
    }

    val smartScrollNestedConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && listState.canScrollBackward) {
                    // Finger swiped down -> scrolling UP toward history -> unpin before scroll settles
                    userPinnedToBottom = false
                    pendingSessionScroll = false
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (consumed.y > 0f && listState.canScrollForward) {
                        userPinnedToBottom = false
                        pendingSessionScroll = false
                    } else if (!isProgrammaticScroll && consumed.y < 0f && !listState.canScrollForward) {
                        userPinnedToBottom = true
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y > 0f && (listState.canScrollBackward || listState.canScrollForward)) {
                    // Upward history fling -> guarantee unpinned even on fast flicks
                    userPinnedToBottom = false
                    pendingSessionScroll = false
                }
                return Velocity.Zero
            }
        }
    }

    LaunchedEffect(showScrollToBottom, activeSessionId) {
        onCanScrollForwardChange(showScrollToBottom)
    }

    LaunchedEffect(scrollToLatestSignal) {
        if (scrollToLatestSignal > 0 && messages.isNotEmpty()) {
            userPinnedToBottom = true
            isProgrammaticScroll = true
            try {
                if (reducedMotion) {
                    listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
                } else {
                    listState.animateScrollToItem(messages.lastIndex, Int.MAX_VALUE)
                }
            } finally {
                isProgrammaticScroll = false
                userPinnedToBottom = true
            }
        }
    }

    // Re-pin cleanly when a fling or scroll lands back at the absolute bottom.
    LaunchedEffect(listState, activeSessionId) {
        snapshotFlow { Triple(listState.isScrollInProgress, listState.canScrollForward, isUserDragging) }
            .collect { (scrolling, canScrollForward, dragging) ->
                if (!scrolling && !dragging && !isProgrammaticScroll && !canScrollForward) {
                    userPinnedToBottom = true
                }
            }
    }

    // Auto-scroll to bottom when switching/loading another chat.
    LaunchedEffect(activeSessionId, messages.isNotEmpty(), pendingSessionScroll) {
        if (messages.isNotEmpty() && pendingSessionScroll && userPinnedToBottom && !isUserDragging) {
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
            } finally {
                isProgrammaticScroll = false
                pendingSessionScroll = false
            }
        }
    }

    // Re-pin whenever the user sends a new prompt (do not fight an active user drag/fling).
    LaunchedEffect(lastMessage?.id, lastMessage?.role) {
        if (lastMessage?.role == MessageRole.USER && !isUserDragging && !listState.isScrollInProgress) {
            userPinnedToBottom = true
            if (messages.isNotEmpty()) {
                isProgrammaticScroll = true
                try {
                    listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    // Auto-scroll when soft keyboard opens / viewport shrinks while pinned to bottom.
    LaunchedEffect(imeBottomPx, viewportHeightPx, messages.size) {
        if (messages.isNotEmpty() && viewportHeightPx > 0) {
            val shrunk = lastViewportHeightPx > 0 && viewportHeightPx < lastViewportHeightPx
            lastViewportHeightPx = viewportHeightPx
            if (userPinnedToBottom && !isUserDragging && !listState.isScrollInProgress && (shrunk || imeBottomPx > 0)) {
                isProgrammaticScroll = true
                try {
                    listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    // Sticky auto-scroll during streaming deltas, new tool calls, tool status/output updates,
    // and layout height growth (only while pinned and user isn't dragging or flinging).
    val lastTool = lastMessage?.toolCalls?.lastOrNull()
    LaunchedEffect(
        userPinnedToBottom,
        messages.size,
        lastMessage?.id,
        lastMessage?.text?.length,
        lastMessage?.thought?.length,
        lastMessage?.toolCalls?.size,
        lastTool?.status,
        lastTool?.output?.length,
        lastMessage?.unknownEvents?.size,
    ) {
        if (messages.isNotEmpty() && userPinnedToBottom && !isUserDragging && !listState.isScrollInProgress) {
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    // Also follow item height expansions after measure (e.g. tool card / markdown table growth)
    LaunchedEffect(listState, activeSessionId) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            Pair(
                Triple(
                    info.totalItemsCount,
                    lastVisible?.let { it.index to (it.offset + it.size) },
                    info.viewportEndOffset,
                ),
                listState.isScrollInProgress,
            )
        }.collect { (layoutSnapshot, scrolling) ->
            val totalCount = layoutSnapshot.first
            if (
                totalCount > 0 &&
                userPinnedToBottom &&
                !isUserDragging &&
                !scrolling &&
                listState.canScrollForward
            ) {
                isProgrammaticScroll = true
                try {
                    listState.scrollToItem(totalCount - 1, Int.MAX_VALUE)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(smartScrollNestedConnection)
            .onSizeChanged { viewportHeightPx = it.height },
        contentPadding = PaddingValues(
            start = AgxSpacing.md,
            end = AgxSpacing.md,
            top = topPadding,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        items(
            items = messages,
            key = { it.id },
            contentType = { it.role },
        ) { message ->
            Box(
                modifier = Modifier.animateItem(
                    fadeInSpec = null,
                    placementSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
                    fadeOutSpec = null,
                ),
            ) {
                OndaMessageReveal(key = message.id) {
                    ChatMessageRow(message = message)
                }
            }
        }
    }
}

@Composable
private fun ScrollToBottomPill(
    reducedMotion: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.92f,
    )
    val shape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    OpticalSurface(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        cornerRadius = AgxRadius.pill,
        blurRadius = 20.dp,
        elevation = AgxElevation.floating,
        elevated = true,
        frostedBackdrop = true,
        containerColor = containerColor,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Scroll to latest message",
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Latest",
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ChatMessageRow(
    message: ChatMessage,
) {
    when (message.role) {
        MessageRole.USER -> UserMessageBubble(
            text = message.text,
            attachments = message.attachments,
        )
        MessageRole.SYSTEM -> SystemMessageNotice(text = message.text, isError = message.isError)
        MessageRole.ASSISTANT -> AssistantMessageBlock(message = message)
    }
}

@Composable
private fun UserMessageBubble(
    text: String,
    attachments: ImmutableList<ImageAttachment> = persistentListOf(),
) {
    val colors = AgxTheme.colors
    var previewAttachment by remember { mutableStateOf<ImageAttachment?>(null) }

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
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                if (attachments.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                    ) {
                        items(
                            items = attachments,
                            key = { it.id },
                        ) { attachment ->
                            UserAttachmentThumbnail(
                                attachment = attachment,
                                onClick = { previewAttachment = attachment },
                            )
                        }
                    }
                }
                if (text.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
    }

    val activePreview = previewAttachment
    if (activePreview != null) {
        AttachmentLightboxDialog(
            attachment = activePreview,
            onDismiss = { previewAttachment = null },
        )
    }
}

@Composable
private fun UserAttachmentThumbnail(
    attachment: ImageAttachment,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = AttachmentBitmapCache.get("${attachment.id}:256"),
        key1 = attachment.id,
        key2 = attachment.base64Data,
    ) {
        if (value == null && attachment.base64Data.isNotBlank()) {
            value = withContext(Dispatchers.Default) {
                decodeAttachmentBitmapCached(attachment.id, attachment.base64Data, maxDimPx = 256)
            }
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.94f,
    )
    val thumbShape = remember { RoundedCornerShape(AgxRadius.sm.coerceAtLeast(0.dp)) }

    Box(
        modifier = Modifier
            .size(72.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                shape = thumbShape
                clip = true
            }
            .background(colors.surfaceSubtle)
            .border(width = 1.dp, color = colors.borderHairline, shape = thumbShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Image,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val thumbBitmap = bitmap
        if (thumbBitmap != null) {
            Image(
                bitmap = thumbBitmap,
                contentDescription = attachment.displayName.ifBlank { "Attached image" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = "IMG",
                style = AgxTextStyles.badge,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun AttachmentLightboxDialog(
    attachment: ImageAttachment,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = AttachmentBitmapCache.get("${attachment.id}:1280"),
        key1 = attachment.id,
        key2 = attachment.base64Data,
    ) {
        if (value == null && attachment.base64Data.isNotBlank()) {
            value = withContext(Dispatchers.Default) {
                decodeAttachmentBitmapCached(attachment.id, attachment.base64Data, maxDimPx = 1280)
            }
        }
    }
    val reveal = remember(attachment.id) { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(attachment.id, reducedMotion) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            reveal.animateTo(1f, AgxMotion.OndaBouncyFloat)
        }
    }

    val closeInteraction = remember { MutableInteractionSource() }
    val closePressed by closeInteraction.collectIsPressedAsState()
    val closeScale by rememberPressScaleState(
        pressed = closePressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.90f,
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.scrim.copy(alpha = 0.88f * reveal.value.coerceIn(0f, 1f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(AgxSpacing.lg),
        ) {
            OpticalSurface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = reveal.value
                        alpha = p.coerceIn(0f, 1f)
                        val s = (0.92f + 0.08f * p).coerceIn(0.90f, 1.02f)
                        scaleX = s
                        scaleY = s
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                cornerRadius = AgxRadius.lg,
                elevation = AgxElevation.sheet,
                elevated = true,
                contentPadding = PaddingValues(AgxSpacing.md),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = attachment.displayName.ifBlank { "Attached image" },
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildString {
                                if (attachment.widthPx > 0 && attachment.heightPx > 0) {
                                    append("${attachment.widthPx}x${attachment.heightPx}")
                                }
                                if (attachment.sizeBytes > 0) {
                                    if (isNotEmpty()) append(" - ")
                                    append("${(attachment.sizeBytes / 1024).coerceAtLeast(1)} KB")
                                }
                            }
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = AgxTextStyles.badge,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(AgxSpacing.minTapTarget)
                                .graphicsLayer {
                                    scaleX = closeScale
                                    scaleY = closeScale
                                }
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle)
                                .clickable(
                                    interactionSource = closeInteraction,
                                    indication = null,
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onDismiss()
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close preview",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    val previewBitmap = bitmap
                    if (previewBitmap != null) {
                        val imgShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = attachment.displayName.ifBlank { "Preview image" },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .clip(imgShape)
                                .background(colors.surfaceSubtle),
                        )
                    }
                }
            }
        }
    }
}

private val GREETING_EFFORT_PAREN_REGEX = Regex(
    "\\s*\\((low|medium|high|xhigh|ultra|max)\\)\\s*",
    RegexOption.IGNORE_CASE,
)

private val AttachmentBitmapCache = LruCache<String, ImageBitmap>(32)

internal fun clearAttachmentBitmapCache() {
    AttachmentBitmapCache.evictAll()
}

private fun decodeAttachmentBitmapCached(
    attachmentId: String,
    base64Data: String,
    maxDimPx: Int,
): ImageBitmap? {
    if (base64Data.isBlank()) return null
    val cacheKey = "$attachmentId:$maxDimPx"
    AttachmentBitmapCache.get(cacheKey)?.let { return it }
    return runCatching {
        val bytes = Base64.decode(base64Data, Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim / (sampleSize * 2) >= maxDimPx) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.asImageBitmap()?.also {
            AttachmentBitmapCache.put(cacheKey, it)
        }
    }.getOrNull()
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
        SelectionContainer {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) colors.error else colors.textSecondary,
            )
        }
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
                    key(record.rawType, record.payload.hashCode()) {
                        UnknownEventCard(record = record)
                    }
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
    val haptic = LocalHapticFeedback.current
    var expanded by remember(messageId) { mutableStateOf(!isComplete) }
    val headerInteraction = remember(messageId) { MutableInteractionSource() }
    val headerPressed by headerInteraction.collectIsPressedAsState()
    val pressScale by rememberPressScaleState(
        pressed = headerPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.985f,
    )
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
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        cornerRadius = AgxRadius.md,
        blurRadius = 0.dp,
        elevation = 0.dp,
        containerColor = colors.surfaceSubtle,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
                    .clickable(
                        interactionSource = headerInteraction,
                        indication = null,
                        role = Role.Button,
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expanded = !expanded
                    }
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
                if (isComplete || reducedMotion) {
                    Text(
                        text = if (isComplete) "Thought process" else "Thinking...",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    AgxShimmerLabel(
                        label = "Thinking",
                        modifier = Modifier.weight(1f),
                    )
                }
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
                SelectionContainer {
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
    val reducedMotion = AgxTheme.reducedMotion

    if (text.isEmpty() && isStreaming) {
        AgxThinkingBanner(
            reducedMotion = reducedMotion,
            colors = colors,
        )
        return
    }

    OpticalSurface(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.lg,
        blurRadius = 0.dp,
        elevation = 0.dp,
        contentPadding = PaddingValues(horizontal = AgxSpacing.md, vertical = AgxSpacing.md),
    ) {
        SelectionContainer {
            MarkdownText(
                text = text,
                isError = isError,
                isStreaming = isStreaming,
            )
        }
    }
}

@Composable
private fun AgxThinkingBanner(
    reducedMotion: Boolean,
    colors: AgxColors,
) {
    val sweep = if (reducedMotion) {
        0.5f
    } else {
        val infinite = rememberInfiniteTransition(label = "agx_thinking_sweep")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "agx_thinking_sheen",
        ).value
    }

    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    OpticalSurface(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                if (!reducedMotion && size.width > 0f && size.height > 0f) {
                    val bandWidth = size.width * 0.42f
                    val startX = -bandWidth + (size.width + bandWidth * 2f) * sweep
                    val shimmerBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            accent.copy(alpha = if (colors.isDark) 0.10f else 0.08f),
                            Color.Transparent,
                        ),
                        start = Offset(startX, 0f),
                        end = Offset(startX + bandWidth, size.height),
                    )
                    val cornerPx = AgxRadius.lg.toPx()
                    drawRoundRect(
                        brush = shimmerBrush,
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                    )
                }
            },
        cornerRadius = AgxRadius.lg,
        blurRadius = 0.dp,
        elevation = 0.dp,
        borderColor = colors.borderHairline,
        contentPadding = PaddingValues(horizontal = AgxSpacing.md, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            OndaWaveLoader(
                isActive = true,
                barCount = 5,
                accentColor = accent,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (reducedMotion) {
                    Text(
                        text = "Thinking...",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                        maxLines = 1,
                    )
                } else {
                    AgxShimmerLabel(label = "Thinking")
                }
                Text(
                    text = "Reasoning through workspace context",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AgxShimmerLabel(
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val infinite = rememberInfiniteTransition(label = "agx_label_shimmer")
    val progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "agx_shimmer_phase",
    )

    val sheenHighlight = if (colors.isDark) Color.White else colors.accentPrimary
    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            colors.textSecondary,
            colors.textPrimary,
            sheenHighlight,
            colors.textPrimary,
            colors.textSecondary,
        ),
        start = Offset(-120f + 420f * progress, 0f),
        end = Offset(60f + 420f * progress, 40f),
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                brush = shimmerBrush,
            ),
            maxLines = 1,
        )
        for (dotIdx in 0 until 3) {
            val phase = (progress * 2f * PI.toFloat()) - dotIdx * 0.85f
            val lift = (sin(phase.toDouble()).toFloat().coerceAtLeast(0f)) * 3.0f
            val dotAlpha = 0.35f + 0.65f * ((sin(phase.toDouble()).toFloat() + 1f) * 0.5f)
            Text(
                text = ".",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary.copy(alpha = dotAlpha),
                modifier = Modifier.graphicsLayer {
                    translationY = -lift
                },
            )
        }
    }
}

private fun connectionPillSpec(state: ConnectionState, colors: AgxColors): Pair<Color, String> = when (state) {
    ConnectionState.Ready -> colors.success to "Ready"
    ConnectionState.Connecting -> colors.accentPrismBlue to "Connecting"
    ConnectionState.StartingRuntime -> colors.accentPrismBlue to "Starting"
    ConnectionState.SetupRequired -> colors.warning to "Setup"
    is ConnectionState.AuthRequired -> colors.warning to "Sign in"
    ConnectionState.Disconnected -> colors.textMuted to "Stopped"
    is ConnectionState.Error -> colors.error to "Error"
}

private fun formatShortCwd(cwd: String): String {
    val trimmed = cwd.trim().trimEnd('/')
    if (trimmed.isEmpty()) return ""
    val idx = trimmed.lastIndexOf('/')
    return if (idx >= 0 && idx < trimmed.lastIndex) trimmed.substring(idx + 1) else trimmed
}
