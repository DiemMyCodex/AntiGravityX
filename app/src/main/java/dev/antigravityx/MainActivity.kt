package dev.antigravityx

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.runtime.AgxPaths
import dev.antigravityx.runtime.BackgroundProtectionHelper
import dev.antigravityx.runtime.ResponseNotificationHelper
import dev.antigravityx.ui.components.ContextWindowSheet
import dev.antigravityx.ui.components.LocalAgxBackdropState
import dev.antigravityx.ui.components.ModelPickerSheet
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.components.PermissionDialog
import dev.antigravityx.ui.components.SetupWizardSheet
import dev.antigravityx.ui.components.rememberAgxBackdropState
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.screens.ChatScreen
import dev.antigravityx.ui.screens.SessionDrawer
import dev.antigravityx.ui.screens.SettingsSheet
import dev.antigravityx.ui.screens.swarm.SwarmStudioScreen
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
        handleNotificationIntent(intent)
        setContent {
            AntiGravityXApp(viewModel = sharedViewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        sharedViewModel.onTrimMemory(level)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val openSessionId = intent?.getStringExtra(ResponseNotificationHelper.EXTRA_OPEN_SESSION_ID)
        if (!openSessionId.isNullOrBlank()) {
            sharedViewModel.openSessionById(openSessionId)
            intent.removeExtra(ResponseNotificationHelper.EXTRA_OPEN_SESSION_ID)
        }
    }
}

@Composable
private fun AntiGravityXApp(
    viewModel: AgxViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    var showModelPicker by rememberSaveable { mutableStateOf(false) }
    var isModelPickerDismissing by remember { mutableStateOf(false) }
    var showContextSheet by rememberSaveable { mutableStateOf(false) }
    var isContextSheetDismissing by remember { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showSwarmBoard by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {}

    LaunchedEffect(Unit) {
        viewModel.bootstrapRuntime(context)
        val prefs = context.getSharedPreferences("agx_prefs", Context.MODE_PRIVATE)
        val needNotifPrompt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val alreadyPrompted = prefs.getBoolean("asked_post_notifications", false)
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!alreadyPrompted && !granted) {
                prefs.edit().putBoolean("asked_post_notifications", true).apply()
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                true
            } else {
                false
            }
        } else {
            false
        }
        if (!needNotifPrompt &&
            !BackgroundProtectionHelper.isIgnoringBatteryOptimizations(context) &&
            !prefs.getBoolean("asked_ignore_battery_opt", false)
        ) {
            prefs.edit().putBoolean("asked_ignore_battery_opt", true).apply()
            BackgroundProtectionHelper.requestIgnoreBatteryOptimizations(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onAppForegrounded(context)
                Lifecycle.Event.ON_RESUME -> viewModel.onResumeCheck(context)
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                else -> Unit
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

    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            viewModel.refreshSessions()
        }
    }

    LaunchedEffect(showModelPicker, showContextSheet, showSettingsSheet, showSwarmBoard, state.showSetupWizard) {
        if (showModelPicker || showContextSheet || showSettingsSheet || showSwarmBoard || state.showSetupWizard) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(state.themePreset.isDark) {
        val window = (context as? ComponentActivity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !state.themePreset.isDark
        controller.isAppearanceLightNavigationBars = !state.themePreset.isDark
    }

    AgxTheme(
        preset = state.themePreset,
        chatFontStyle = state.chatFontStyle,
        reducedMotionOverride = state.reducedMotionOverride,
    ) {
        val backdropState = rememberAgxBackdropState()
        val isOverlayOpen = showModelPicker ||
            showContextSheet ||
            showSettingsSheet ||
            showSwarmBoard ||
            state.showSetupWizard ||
            state.pendingPermission != null ||
            drawerState.isOpen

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
                    scrimColor = AgxTheme.colors.scrim.copy(
                        alpha = when {
                            AgxTheme.preset == ThemePreset.ClaudeDark -> 0.64f
                            AgxTheme.colors.isDark -> 0.50f
                            else -> 0.28f
                        },
                    ),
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
                        activeBridgePort = state.activeBridgePort,
                        isSessionLoading = state.isSessionLoading,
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
                        onOpenModelPicker = {
                            isModelPickerDismissing = false
                            showModelPicker = true
                        },
                        onCycleAgentMode = viewModel::cycleAgentMode,
                        onStartRuntime = { viewModel.startEmbeddedRuntime(context) },
                        onOpenSetupWizard = { viewModel.openSetupWizard() },
                        onSignInWithGoogle = { url -> viewModel.signInWithGoogle(context, url) },
                        isSubmittingAuthCode = state.isSubmittingAuthCode,
                        authErrorMessage = state.authErrorMessage,
                        canCancelAuth = state.canCancelAuth,
                        onSubmitAuthCode = viewModel::submitOAuthCode,
                        onCancelAuth = viewModel::cancelManualOAuth,
                        onRetryConnection = {
                            viewModel.startEmbeddedRuntime(context)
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
                        isModelPickerOpen = showModelPicker && !isModelPickerDismissing,
                        isContextSheetOpen = showContextSheet && !isContextSheetDismissing,
                        onOpenContextSheet = {
                            isContextSheetDismissing = false
                            showContextSheet = true
                            if (state.quotaBuckets.isEmpty() && !state.isQuotaLoading) {
                                viewModel.refreshQuota()
                            }
                        },
                        isOverlayOpen = isOverlayOpen,
                        swarmSnapshot = state.swarmSnapshot,
                        isSwarmStripDismissed = state.isSwarmStripDismissed,
                        onOpenSwarmBoard = {
                            viewModel.refreshSwarm()
                            showSwarmBoard = true
                        },
                        onDismissSwarmStrip = viewModel::dismissSwarmStrip,
                        answeredAskMessageIds = state.answeredAskMessageIds,
                        onAnswerAskQuestion = viewModel::submitAskQuestionAnswer,
                        translateThinkingToVi = state.translateThinkingToVi,
                        orchestratorConfig = state.orchestratorConfig,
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

                if (showModelPicker) {
                    ModelPickerSheet(
                        models = state.models,
                        selectedModelId = state.selectedModel?.id,
                        selectedEffort = state.selectedEffort,
                        orchestratorConfig = state.orchestratorConfig,
                        onSelectModel = viewModel::selectModel,
                        onSelectModelWithEffort = viewModel::selectModelWithEffort,
                        onEffortChange = viewModel::selectEffort,
                        onUpdateOrchestratorConfig = { planner, executor ->
                            viewModel.updateOrchestratorConfig(planner, executor)
                        },
                        onSelectOrchestratorPreset = viewModel::selectOrchestratorPreset,
                        onUpdateOrchestratorConfigWithModel = { planner, executor, targetModelId ->
                            viewModel.updateOrchestratorConfig(planner, executor, targetModelId)
                        },
                        onViewUsage = {
                            isModelPickerDismissing = true
                            showModelPicker = false
                            isContextSheetDismissing = false
                            showContextSheet = true
                            viewModel.refreshQuota(forceRefresh = true)
                        },
                        onDismissStart = { isModelPickerDismissing = true },
                        onDismissRequest = {
                            isModelPickerDismissing = false
                            showModelPicker = false
                        },
                    )
                }

                if (showContextSheet) {
                    val activeCleanModel = state.selectedModel?.let { model ->
                        model.label.ifBlank { model.id }
                    } ?: ""
                    ContextWindowSheet(
                        usage = state.contextUsage,
                        isActive = state.turnState.isActive,
                        modelLabel = activeCleanModel,
                        tps = null,
                        ttftSeconds = null,
                        activeSubagents = state.swarmSnapshot?.members?.count {
                            it.state.equals("working", ignoreCase = true)
                        } ?: 0,
                        quotaBuckets = state.quotaBuckets,
                        isQuotaLoading = state.isQuotaLoading,
                        onRefreshQuota = { viewModel.refreshQuota(forceRefresh = true) },
                        onQuickCompact = {
                            isContextSheetDismissing = true
                            showContextSheet = false
                            viewModel.updateComposerText("/compact")
                            viewModel.sendPrompt()
                        },
                        onDismissStart = { isContextSheetDismissing = true },
                        onDismiss = {
                            isContextSheetDismissing = false
                            showContextSheet = false
                        },
                    )
                }

                if (showSettingsSheet) {
                    SettingsSheet(
                        currentPreset = state.themePreset,
                        onSelectPreset = viewModel::setThemePreset,
                        chatFontStyle = state.chatFontStyle,
                        onSelectChatFontStyle = viewModel::setChatFontStyle,
                        translateThinkingToVi = state.translateThinkingToVi,
                        onToggleTranslateThinkingToVi = viewModel::setTranslateThinkingToVi,
                        reducedMotionOverride = state.reducedMotionOverride,
                        onToggleReducedMotion = viewModel::setReducedMotion,
                        connectionState = state.connectionState,
                        healthStatus = state.healthStatus,
                        daemonState = state.daemonState,
                        activeBridgePort = state.activeBridgePort,
                        onReadRuntimeLog = { viewModel.readRuntimeLogTail(context) },
                        workspacePath = AgxPaths.workspacesDir().absolutePath,
                        onReauthenticateOAuth = {
                            showSettingsSheet = false
                            viewModel.signInWithGoogle(context)
                        },
                        onStartRuntime = {
                            viewModel.startEmbeddedRuntime(context)
                        },
                        onRestartRuntime = {
                            viewModel.restartEmbeddedRuntime(context)
                        },
                        onStopRuntime = {
                            viewModel.stopEmbeddedRuntime(context)
                        },
                        onSyncAccountAndQuota = {
                            viewModel.syncAccountAndQuota()
                        },
                        onOpenSetupWizard = {
                            showSettingsSheet = false
                            viewModel.openSetupWizard()
                        },
                        onDismiss = { showSettingsSheet = false },
                        agentMode = state.agentMode,
                        onSelectAgentMode = viewModel::selectAgentMode,
                        hasBridgeToken = state.hasBridgeToken,
                        isIgnoringBatteryOptimizations = state.isIgnoringBatteryOptimizations,
                        holdWakeLock = state.holdWakeLock,
                        onToggleWakeLock = { enabled -> viewModel.setHoldWakeLock(context, enabled) },
                        onRequestBatteryUnrestricted = { viewModel.requestBatteryUnrestricted(context) },
                        onOpenAutostartSettings = { viewModel.openAutostartSettings(context) },
                        onOpenBatterySettings = { viewModel.openBatteryProtectionSettings(context) },
                        wallpaperOpacity = state.wallpaperOpacity,
                        onWallpaperOpacityChange = viewModel::setWallpaperOpacity,
                    )
                }

                if (state.showSetupWizard) {
                    SetupWizardSheet(
                        installState = state.runtimeInstallState,
                        hasStoragePermission = state.hasStoragePermission,
                        hasLocalImportBundle = state.hasLocalImportBundle,
                        onImportLocalBundle = { viewModel.installFromLocalBundle(context) },
                        onImportUri = { uri -> viewModel.installFromUri(context, uri) },
                        onDownloadCleanRootfs = { viewModel.downloadCleanRootfs(context) },
                        onRetryCheck = { viewModel.bootstrapRuntime(context) },
                        onStartRuntime = { viewModel.startEmbeddedRuntime(context) },
                        onDismissRequest = { viewModel.dismissSetupWizard() },
                    )
                }

                val reduceSwarmTransition = AgxTheme.reducedMotion
                AnimatedVisibility(
                    visible = showSwarmBoard,
                    enter = if (reduceSwarmTransition) {
                        EnterTransition.None
                    } else {
                        slideInHorizontally(AgxMotion.standardSpec(false)) { it / 3 } +
                            fadeIn(AgxMotion.standardSpec(false))
                    },
                    exit = if (reduceSwarmTransition) {
                        ExitTransition.None
                    } else {
                        slideOutHorizontally(AgxMotion.snappySpec(false)) { it / 3 } +
                            fadeOut(AgxMotion.snappySpec(false))
                    },
                ) {
                    SwarmStudioScreen(
                        swarm = state.swarmSnapshot ?: SwarmSnapshot(
                            active = false,
                            title = "Swarm Studio",
                            goalLine = "Send /swarm <task> in chat or pick a preset below to spin up workers.",
                        ),
                        isTurnActive = state.turnState.isActive,
                        wallpaperOpacity = state.wallpaperOpacity,
                        onRefresh = { viewModel.refreshSwarm() },
                        onDismissStrip = viewModel::dismissSwarmStrip,
                        onSendToSwarm = { instruction ->
                            viewModel.sendSwarmInstruction(instruction)
                            viewModel.refreshSwarm()
                        },
                        onClose = { showSwarmBoard = false },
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
        }
    }
}
