package dev.antigravityx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.ui.components.ModelPickerSheet
import dev.antigravityx.ui.components.OpticalSurface
import dev.antigravityx.ui.components.PermissionDialog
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AntiGravityXApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AntiGravityXApp(
    viewModel: AgxViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    var showModelPicker by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showTokenDialog by rememberSaveable { mutableStateOf(false) }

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

    AgxTheme(
        preset = state.themePreset,
        reducedMotionOverride = state.reducedMotionOverride,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = AgxTheme.colors.scrim,
                drawerContent = {
                    SessionDrawer(
                        sessions = state.sessions,
                        activeSessionId = state.activeSessionId,
                        connectionState = state.connectionState,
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
                    onWakeTermux = { viewModel.wakeTermuxBridge(context) },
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
        }

        if (showModelPicker) {
            ModelPickerSheet(
                models = state.models,
                selectedModelId = state.selectedModel?.id,
                selectedEffort = state.selectedEffort,
                onSelectModel = { model ->
                    viewModel.selectModel(model)
                    showModelPicker = false
                },
                onEffortChange = viewModel::selectEffort,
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
                    showSettingsSheet = false
                    viewModel.wakeTermuxBridge(context)
                },
                onCheckCliUpdate = {
                    viewModel.checkCliUpdate()
                },
                onDismiss = { showSettingsSheet = false },
                wallpaperOpacity = state.wallpaperOpacity,
                onWallpaperOpacityChange = viewModel::setWallpaperOpacity,
            )
        }

        val pendingRequest = state.pendingPermission
        if (pendingRequest != null) {
            PermissionDialog(
                request = pendingRequest,
                onDecision = viewModel::respondPermission,
            )
        }

        if (showTokenDialog) {
            BridgeTokenDialog(
                onConfirm = { token ->
                    showTokenDialog = false
                    viewModel.setBridgeToken(token)
                },
                onDismiss = { showTokenDialog = false },
            )
        }
    }
}

@Composable
private fun BridgeTokenDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftToken by rememberSaveable { mutableStateOf("") }
    val reducedMotion = AgxTheme.reducedMotion
    val reveal = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            reveal.animateTo(1f, AgxMotion.OndaBouncyFloat)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.graphicsLayer {
            val p = reveal.value
            alpha = p.coerceIn(0f, 1f)
            val s = (0.94f + 0.06f * p).coerceIn(0.92f, 1.02f)
            scaleX = s
            scaleY = s
        },
        containerColor = AgxTheme.colors.surfaceGlassElevated,
        titleContentColor = AgxTheme.colors.textPrimary,
        textContentColor = AgxTheme.colors.textSecondary,
        title = {
            Text(
                text = "Local Bridge Token",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm)) {
                Text(
                    text = "Paste the 64-char hex token from ~/.gemini/antigravityx/bridge.token inside Termux Ubuntu proot.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = draftToken,
                    onValueChange = { draftToken = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Paste hex token") },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(draftToken) },
                enabled = draftToken.trim().isNotEmpty(),
            ) {
                Text("Save & Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
