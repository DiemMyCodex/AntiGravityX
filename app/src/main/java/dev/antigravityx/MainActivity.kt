package dev.antigravityx

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.antigravityx.data.TermuxLauncher
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.ui.components.LocalAgxBackdropState
import dev.antigravityx.ui.components.ModelPickerSheet
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.components.PermissionDialog
import dev.antigravityx.ui.components.SwarmBoardSheet
import dev.antigravityx.ui.components.enableDialogWindowBlur
import dev.antigravityx.ui.components.rememberAgxBackdropState
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.screens.ChatScreen
import dev.antigravityx.ui.screens.SessionDrawer
import dev.antigravityx.ui.screens.SettingsSheet
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTheme
import dev.antigravityx.viewmodel.AgxViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val sharedViewModel: AgxViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingPairingIntent(intent)
        setContent {
            AntiGravityXApp(viewModel = sharedViewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingPairingIntent(intent)
    }

    private fun handleIncomingPairingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("antigravityx", ignoreCase = true) &&
            data.host.equals("pair", ignoreCase = true)
        ) {
            sharedViewModel.pairFromUri(data)
        }
    }
}

@Composable
private fun AntiGravityXApp(
    viewModel: AgxViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentConnectionState by rememberUpdatedState(state.connectionState)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    var showModelPicker by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showTokenDialog by rememberSaveable { mutableStateOf(false) }
    var showSwarmBoard by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val conn = currentConnectionState
                val shouldRetry = conn is ConnectionState.Disconnected ||
                    (conn is ConnectionState.Error && conn.code != "unauthorized")
                if (shouldRetry) {
                    viewModel.retryConnection()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.openSwarmBoardNonce) {
        if (state.openSwarmBoardNonce > 0) {
            showSwarmBoard = true
        }
    }

    LaunchedEffect(state.statusNotice) {
        val notice = state.statusNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        viewModel.dismissNotice()
    }

    LaunchedEffect(state.connectionState) {
        val err = state.connectionState as? ConnectionState.Error
        if (err != null && err.code == "unauthorized") {
            showTokenDialog = true
        }
    }

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            viewModel.refreshSessions()
        }
    }

    LaunchedEffect(showModelPicker, showSettingsSheet, showSwarmBoard) {
        if (showModelPicker || showSettingsSheet || showSwarmBoard) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    AgxTheme(
        preset = state.themePreset,
        reducedMotionOverride = state.reducedMotionOverride,
    ) {
        val backdropState = rememberAgxBackdropState()
        val isOverlayOpen = showModelPicker ||
            showSettingsSheet ||
            showSwarmBoard ||
            state.pendingPermission != null ||
            drawerState.isOpen ||
            showTokenDialog

        CompositionLocalProvider(LocalAgxBackdropState provides backdropState) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown && keyEvent.isAltPressed) {
                            when (keyEvent.key) {
                                Key.S -> {
                                    showSwarmBoard = !showSwarmBoard
                                    if (showSwarmBoard) {
                                        viewModel.refreshSwarm()
                                    }
                                    true
                                }
                                Key.X -> {
                                    showSwarmBoard = false
                                    viewModel.dismissSwarmStrip()
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    },
            ) {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    scrimColor = AgxTheme.colors.scrim,
                    drawerContent = {
                        SessionDrawer(
                            sessions = state.sessions,
                            activeSessionId = state.activeSessionId,
                            connectionState = state.connectionState,
                            runningSessionIds = state.runningSessionIds,
                            onNewConversation = {
                                viewModel.newConversation()
                                scope.launch { drawerState.close() }
                            },
                            onSelectSession = { session ->
                                viewModel.selectSession(session)
                                scope.launch { drawerState.close() }
                            },
                            onResumeSession = { session ->
                                viewModel.resumeSession(session)
                                scope.launch { drawerState.close() }
                            },
                            onRenameSession = viewModel::renameSession,
                            onDeleteSession = viewModel::deleteSession,
                            onOpenSettings = {
                                scope.launch { drawerState.close() }
                                showSettingsSheet = true
                            },
                            onRefreshSessions = { viewModel.refreshSessions() },
                        )
                    },
                ) {
                    ChatScreen(
                        sessionTitle = state.sessionTitle,
                        workspaceCwd = state.workspaceCwd,
                        connectionState = state.connectionState,
                        turnState = state.turnState,
                        messages = state.messages,
                        composerText = state.composerText,
                        onComposerTextChange = viewModel::updateComposerText,
                        onSendPrompt = viewModel::sendPrompt,
                        onCancelTurn = viewModel::cancelTurn,
                        contextUsage = state.contextUsage,
                        selectedModel = state.selectedModel,
                        selectedEffort = state.selectedEffort,
                        agentMode = state.agentMode,
                        overviewStats = state.overviewStats,
                        selectedStatsRange = state.selectedStatsRange,
                        onSelectStatsRange = viewModel::selectStatsRange,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onOpenModelPicker = { showModelPicker = true },
                        onCycleAgentMode = viewModel::cycleAgentMode,
                        onWakeTermux = { viewModel.autoGenerateTokenAndWakeTermux(context) },
                        onSignInWithGoogle = { url -> viewModel.signInWithGoogle(context, url) },
                        onRetryConnection = {
                            if (!state.hasBridgeToken && state.connectionState is ConnectionState.Error) {
                                showTokenDialog = true
                            } else {
                                viewModel.retryConnection()
                            }
                        },
                        availableCommands = state.availableCommands,
                        isStatsLoading = state.isStatsLoading,
                        wallpaperOpacity = state.wallpaperOpacity,
                        activeSessionId = state.activeSessionId,
                        pendingAttachments = state.pendingAttachments,
                        onAttachImages = { uris -> viewModel.attachImagesFromUris(context, uris) },
                        onPasteImage = { viewModel.attachImageFromClipboard(context) },
                        onRemoveAttachment = viewModel::removePendingAttachment,
                        quotaBuckets = state.quotaBuckets,
                        isQuotaLoading = state.isQuotaLoading,
                        onRefreshQuota = { viewModel.refreshQuota(forceRefresh = true) },
                        onQuickCompact = {
                            viewModel.updateComposerText("/compact")
                            viewModel.sendPrompt()
                        },
                        isModelPickerOpen = showModelPicker,
                        isOverlayOpen = isOverlayOpen,
                        swarmSnapshot = state.swarmSnapshot,
                        isSwarmStripDismissed = state.isSwarmStripDismissed,
                        onOpenSwarmBoard = {
                            viewModel.refreshSwarm()
                            showSwarmBoard = true
                        },
                        onDismissSwarmStrip = viewModel::dismissSwarmStrip,
                    )
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
                ) { data ->
                    OpticalSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = AgxRadius.md,
                        elevation = AgxElevation.floating,
                        elevated = true,
                        frostedBackdrop = true,
                        contentPadding = PaddingValues(
                            horizontal = AgxSpacing.md,
                            vertical = AgxSpacing.sm,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = data.visuals.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = AgxTheme.colors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            val actionLabel = data.visuals.actionLabel
                            if (actionLabel != null) {
                                TextButton(onClick = { data.performAction() }) {
                                    Text(
                                        text = actionLabel,
                                        color = AgxTheme.colors.accentPrimary,
                                    )
                                }
                            }
                        }
                    }
                }

                // In-window frosted sheets share LocalAgxBackdropState for real see-through blur
                if (showModelPicker) {
                    ModelPickerSheet(
                        models = state.models,
                        selectedModelId = state.selectedModel?.id,
                        selectedEffort = state.selectedEffort,
                        orchestratorConfig = state.orchestratorConfig,
                        onSelectModel = viewModel::selectModel,
                        onSelectModelWithEffort = viewModel::selectModelWithEffort,
                        onEffortChange = viewModel::selectEffort,
                        onUpdateOrchestratorConfig = viewModel::updateOrchestratorConfig,
                        onViewUsage = {
                            showModelPicker = false
                            viewModel.newConversation()
                            viewModel.refreshQuota(forceRefresh = true)
                        },
                        onDismissRequest = { showModelPicker = false },
                    )
                }

                if (showSettingsSheet) {
                    SettingsSheet(
                        currentPreset = state.themePreset,
                        onSelectPreset = viewModel::setThemePreset,
                        reducedMotionOverride = state.reducedMotionOverride,
                        onToggleReducedMotion = viewModel::setReducedMotion,
                        connectionState = state.connectionState,
                        healthStatus = state.healthStatus,
                        onReauthenticateOAuth = {
                            showSettingsSheet = false
                            viewModel.signInWithGoogle(context)
                        },
                        onWakeTermuxBridge = {
                            viewModel.wakeTermuxBridge(context)
                        },
                        onCheckCliUpdate = {
                            viewModel.checkCliUpdate()
                        },
                        onDismiss = { showSettingsSheet = false },
                        agentMode = state.agentMode,
                        onSelectAgentMode = viewModel::selectAgentMode,
                        hasBridgeToken = state.hasBridgeToken,
                        onAutoPairAndWake = {
                            viewModel.autoGenerateTokenAndWakeTermux(context)
                        },
                        onCopySetupCommand = {
                            copySetupCommandToClipboard(context)
                        },
                        onOpenTokenPairing = {
                            showSettingsSheet = false
                            showTokenDialog = true
                        },
                        wallpaperOpacity = state.wallpaperOpacity,
                        onWallpaperOpacityChange = viewModel::setWallpaperOpacity,
                    )
                }

                if (showSwarmBoard) {
                    SwarmBoardSheet(
                        swarm = state.swarmSnapshot ?: SwarmSnapshot(
                            active = false,
                            title = "No Active Swarm",
                            goalLine = "Send /swarm <task> in chat to spin up workers and monitor the live board here.",
                        ),
                        isTurnActive = state.turnState.isActive,
                        onRefresh = { viewModel.refreshSwarm() },
                        onDismissStrip = viewModel::dismissSwarmStrip,
                        onSendToSwarm = viewModel::sendSwarmInstruction,
                        onDismissRequest = { showSwarmBoard = false },
                    )
                }

                val pendingRequest = state.pendingPermission
                if (pendingRequest != null) {
                    PermissionDialog(
                        request = pendingRequest,
                        onDecision = viewModel::respondPermission,
                    )
                }
            }

            if (showTokenDialog) {
                BridgeTokenDialog(
                    onAutoPairWake = {
                        showTokenDialog = false
                        viewModel.autoGenerateTokenAndWakeTermux(context)
                    },
                    onCopySetup = {
                        copySetupCommandToClipboard(context)
                        TermuxLauncher.openTermuxApp(context)
                    },
                    onPasteFromClipboard = {
                        if (viewModel.pasteBridgeTokenFromClipboard(context)) {
                            showTokenDialog = false
                        }
                    },
                    onConfirm = { token ->
                        showTokenDialog = false
                        viewModel.setBridgeToken(token)
                    },
                    onDismiss = { showTokenDialog = false },
                )
            }
        }
    }
}

private fun copySetupCommandToClipboard(context: Context) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(
        ClipData.newPlainText("AntiGravityX Setup", TermuxLauncher.DEFAULT_SETUP_COMMAND),
    )
}

@Composable
private fun BridgeTokenDialog(
    onAutoPairWake: () -> Unit,
    onCopySetup: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AgxTheme.colors
    var draftToken by rememberSaveable { mutableStateOf("") }
    val reducedMotion = AgxTheme.reducedMotion
    val scope = rememberCoroutineScope()
    val reveal = remember { Animatable(if (reducedMotion) 1f else 0f) }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (!isClosing && reveal.value < 1f) {
            reveal.animateTo(1f, AgxMotion.OndaBouncyFloat)
        }
    }

    fun dismissWithMotion(action: () -> Unit) {
        if (isClosing) return
        isClosing = true
        if (reducedMotion) {
            action()
            return
        }
        scope.launch {
            reveal.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            )
            action()
        }
    }

    AlertDialog(
        onDismissRequest = { dismissWithMotion(onDismiss) },
        modifier = Modifier.graphicsLayer {
            val p = reveal.value.coerceIn(0f, 1f)
            alpha = p
            val s = (0.90f + 0.10f * p).coerceIn(0.88f, 1.02f)
            scaleX = s
            scaleY = s
            translationY = (1f - p) * 24f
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
                text = "Pair Local Bridge",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                Text(
                    text = "Connect without typing manual tokens: tap Auto-Pair & Wake, or copy the 1-line setup into Termux once (token persists across restarts).",
                    style = MaterialTheme.typography.bodySmall,
                )

                OpticalPill(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f),
                    borderColor = colors.accentPrimary.copy(alpha = 0.50f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    onClick = { dismissWithMotion(onAutoPairWake) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RocketLaunch,
                            contentDescription = null,
                            tint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "1-Tap Auto-Pair & Wake Termux",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    OpticalPill(
                        modifier = Modifier.weight(1f),
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        onClick = onCopySetup,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Setup & Termux",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }

                    OpticalPill(
                        modifier = Modifier.weight(1f),
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        onClick = { dismissWithMotion(onPasteFromClipboard) },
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
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Smart Paste",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = draftToken,
                    onValueChange = { draftToken = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Or paste hex token / antigravityx://pair") },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { dismissWithMotion { onConfirm(draftToken) } },
                enabled = draftToken.trim().isNotEmpty(),
            ) {
                Text("Save & Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = { dismissWithMotion(onDismiss) }) {
                Text("Cancel")
            }
        },
    )
}
