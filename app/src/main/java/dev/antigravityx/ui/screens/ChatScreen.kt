package dev.antigravityx.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.TurnState
import dev.antigravityx.runtime.ProotCommandBuilder
import dev.antigravityx.ui.components.AgxProgressiveGlassScrim
import dev.antigravityx.ui.components.AskQuestionCollapsedPill
import dev.antigravityx.ui.components.AskQuestionDockPanel
import dev.antigravityx.ui.components.ComposerBar
import dev.antigravityx.ui.components.DEFAULT_SLASH_COMMANDS
import dev.antigravityx.ui.components.LocalAgxBackdropState
import dev.antigravityx.ui.components.OpticalBackdrop
import dev.antigravityx.ui.components.agxBlurSource
import dev.antigravityx.ui.components.parseAskQuestionPrompt
import dev.antigravityx.ui.components.rememberAgxBackdropState
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf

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
    isContextSheetOpen: Boolean = false,
    onOpenContextSheet: () -> Unit = {},
    isOverlayOpen: Boolean = false,
    swarmSnapshot: SwarmSnapshot? = null,
    isSwarmStripDismissed: Boolean = false,
    onOpenSwarmBoard: () -> Unit = {},
    onDismissSwarmStrip: () -> Unit = {},
    answeredAskMessageIds: ImmutableSet<String> = persistentSetOf(),
    onAnswerAskQuestion: (String, String) -> Unit = { _, _ -> },
    translateThinkingToVi: Boolean = true,
    activeBridgePort: Int = ProotCommandBuilder.DEFAULT_BRIDGE_PORT,
    isSessionLoading: Boolean = false,
    orchestratorConfig: OrchestratorConfig = OrchestratorConfig(),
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

    val activeAskQuestion = remember(messages, turnState, answeredAskMessageIds) {
        val last = messages.lastOrNull()
        if (
            !turnState.isActive &&
            last != null &&
            last.role == MessageRole.ASSISTANT &&
            !last.isStreaming &&
            last.id !in answeredAskMessageIds
        ) {
            parseAskQuestionPrompt(last)
        } else {
            null
        }
    }
    var isAskQuestionMinimized by remember(activeAskQuestion?.messageId) { mutableStateOf(false) }

    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val effectiveBottomInsetPx = maxOf(navBottomPx, imeBottomPx)

    val topContentPadding = with(density) {
        if (topOverlayHeightPx > 0) topOverlayHeightPx.toDp() + AgxSpacing.xs else 72.dp
    }
    val bottomContentPadding = with(density) {
        val baseDock = if (composerDockHeightPx > 0) composerDockHeightPx else 120.dp.roundToPx()
        (effectiveBottomInsetPx + baseDock).toDp() + AgxSpacing.xxl + 12.dp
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
            OpticalBackdrop(
                modifier = Modifier
                    .fillMaxSize()
                    .agxBlurSource(
                        state = backdropState,
                        isActive = { !isOverlayOpen },
                    ),
                wallpaperOpacity = wallpaperOpacity,
            ) {
                val contentStage = when {
                    messages.isNotEmpty() -> 2
                    isSessionLoading -> 1
                    else -> 0
                }
                AnimatedContent(
                    targetState = contentStage,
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
                ) { stage ->
                    when (stage) {
                        0 -> EmptyWorkspaceBody(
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
                        1 -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = AgxSpacing.lg,
                                    end = AgxSpacing.lg,
                                    top = topContentPadding + AgxSpacing.xl,
                                    bottom = bottomContentPadding,
                                ),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Text(
                                text = "Loading conversation...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                        }
                        else -> ChatTimeline(
                            messages = messages,
                            activeSessionId = activeSessionId,
                            topPadding = topContentPadding,
                            bottomPadding = bottomContentPadding,
                            imeBottomPx = imeBottomPx,
                            isTurnActive = turnState.isActive,
                            translateThinkingToVi = translateThinkingToVi,
                            scrollToLatestSignal = scrollToLatestSignal,
                            onCanScrollForwardChange = { showScrollToBottom = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            val isFlatCanvasTheme = colors.backdropGlow.alpha == 0f
            AgxProgressiveGlassScrim(
                topToBottom = true,
                scrimColor = colors.canvas,
                solidEdge = isFlatCanvasTheme,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topContentPadding + 18.dp),
            )
            AgxProgressiveGlassScrim(
                topToBottom = false,
                scrimColor = colors.canvas,
                solidEdge = isFlatCanvasTheme,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomContentPadding + 18.dp),
            )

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
                        activePort = activeBridgePort,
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
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(end = AgxSpacing.md, bottom = AgxSpacing.xs),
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

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { composerDockHeightPx = it.height },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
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

                    AnimatedVisibility(
                        visible = activeAskQuestion != null,
                        enter = pillEnter,
                        exit = pillExit,
                        modifier = Modifier.padding(bottom = AgxSpacing.xs),
                    ) {
                        val currentPrompt = activeAskQuestion
                        if (currentPrompt != null) {
                            if (isAskQuestionMinimized) {
                                AskQuestionCollapsedPill(
                                    questionCount = currentPrompt.questions.size,
                                    onExpand = { isAskQuestionMinimized = false },
                                )
                            } else {
                                AskQuestionDockPanel(
                                    prompt = currentPrompt,
                                    onSubmit = onAnswerAskQuestion,
                                    onMinimize = { isAskQuestionMinimized = true },
                                )
                            }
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
                        onContextVialClick = onOpenContextSheet,
                        onQuickCompact = onQuickCompact,
                        isModelPickerOpen = isModelPickerOpen,
                        isContextOpen = isContextSheetOpen,
                        pendingAttachments = pendingAttachments,
                        onAttachImages = onAttachImages,
                        onPasteImage = onPasteImage,
                        onRemoveAttachment = onRemoveAttachment,
                        quotaBuckets = quotaBuckets,
                        isQuotaLoading = isQuotaLoading,
                        onRefreshQuota = onRefreshQuota,
                        isSwarmActive = swarmSnapshot?.active == true,
                        orchestratorConfig = orchestratorConfig,
                    )
                }
            }
        }
    }
}
