package dev.antigravityx.viewmodel

import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.antigravityx.data.BridgeClient
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.data.OAuthTabHelper
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.PermissionDecision
import dev.antigravityx.model.PermissionRequest
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.TurnState
import dev.antigravityx.model.UnknownEventRecord
import dev.antigravityx.runtime.AgxPaths
import dev.antigravityx.runtime.AgxRuntimeService
import dev.antigravityx.runtime.BackgroundProtectionHelper
import dev.antigravityx.runtime.DaemonState
import dev.antigravityx.runtime.ProotCommandBuilder
import dev.antigravityx.runtime.ResponseNotificationHelper
import dev.antigravityx.runtime.RootfsInstaller
import dev.antigravityx.runtime.RuntimeInstallState
import dev.antigravityx.ui.components.DEFAULT_SLASH_COMMANDS
import dev.antigravityx.ui.screens.StatsRange
import dev.antigravityx.ui.screens.clearAttachmentBitmapCache
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
data class AgxUiState(
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val turnState: TurnState = TurnState.Idle,
    val healthStatus: HealthStatus? = null,
    val runtimeInstallState: RuntimeInstallState = RuntimeInstallState.Checking,
    val daemonState: DaemonState = DaemonState.Stopped,
    val activeBridgePort: Int = ProotCommandBuilder.DEFAULT_BRIDGE_PORT,
    val hasStoragePermission: Boolean = false,
    val hasLocalImportBundle: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val holdWakeLock: Boolean = AgxRuntimeService.wakeLockHeld.value,
    val showSetupWizard: Boolean = false,
    val models: ImmutableList<ModelInfo> = persistentListOf(),
    val selectedModelId: String = "",
    val selectedEffort: EffortLevel = EffortLevel.MEDIUM,
    val agentMode: AgentMode = AgentMode.DEFAULT,
    val orchestratorConfig: OrchestratorConfig = OrchestratorConfig(),
    val sessions: ImmutableList<SessionSummary> = persistentListOf(),
    val activeSessionId: String? = null,
    val sessionTitle: String = "AntiGravityX",
    val workspaceCwd: String = "",
    val messages: ImmutableList<ChatMessage> = persistentListOf(),
    val availableCommands: ImmutableList<SlashCommand> = DEFAULT_SLASH_COMMANDS,
    val composerText: String = "",
    val contextUsage: ContextUsage = ContextUsage(),
    val overviewStats: OverviewStats = OverviewStats(),
    val selectedStatsRange: StatsRange = StatsRange.DAYS_30,
    val isStatsLoading: Boolean = false,
    val pendingPermission: PermissionRequest? = null,
    val themePreset: ThemePreset = ThemePreset.CrystalLight,
    val reducedMotionOverride: Boolean = false,
    val wallpaperOpacity: Float = 1f,
    val hasBridgeToken: Boolean = false,
    val statusNotice: String? = null,
    val isSubmittingAuthCode: Boolean = false,
    val authErrorMessage: String? = null,
    val canCancelAuth: Boolean = false,
    val pendingAttachments: ImmutableList<ImageAttachment> = persistentListOf(),
    val quotaBuckets: ImmutableList<QuotaBucket> = persistentListOf(),
    val isQuotaLoading: Boolean = false,
    val quotaError: String? = null,
    val runningSessionIds: ImmutableList<String> = persistentListOf(),
    val swarmSnapshot: SwarmSnapshot? = null,
    val isSwarmStripDismissed: Boolean = false,
    val openSwarmBoardNonce: Int = 0,
) {
    val selectedModel: ModelInfo?
        get() {
            if (selectedModelId.isBlank()) return models.firstOrNull()
            models.firstOrNull { it.id.equals(selectedModelId, ignoreCase = true) }?.let { return it }
            val base = EFFORT_SUFFIX_REGEX.replace(selectedModelId.trim(), "")
            if (base.isNotEmpty()) {
                models.firstOrNull { it.id.startsWith("$base-", ignoreCase = true) }?.let { return it }
            }
            return models.firstOrNull()
        }

    private companion object {
        private val EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|max)$", RegexOption.IGNORE_CASE)
    }
}

class AgxViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val initialToken = prefs.getString(KEY_BRIDGE_TOKEN, "").orEmpty().trim()
    private val initialPreset = runCatching {
        ThemePreset.valueOf(prefs.getString(KEY_THEME_PRESET, ThemePreset.CrystalLight.name).orEmpty())
    }.getOrDefault(ThemePreset.CrystalLight)
    private val initialReducedMotion = prefs.getBoolean(KEY_REDUCED_MOTION, false)
    private val initialWallpaperOpacity = prefs.getFloat(KEY_WALLPAPER_OPACITY, 1f).coerceIn(0f, 1f)
    private val initialSelectedModelId = prefs.getString(KEY_SELECTED_MODEL_ID, "").orEmpty().trim()
    private val initialSelectedEffort = EffortLevel.fromWireValue(prefs.getString(KEY_SELECTED_EFFORT, null))
    private val initialActiveSessionId = prefs.getString(KEY_ACTIVE_SESSION_ID, "").orEmpty().trim()

    private val bridgeClient = BridgeClient(
        token = initialToken,
        port = AgxRuntimeService.activePort.value,
    )

    private val _uiState = MutableStateFlow(
        AgxUiState(
            activeBridgePort = AgxRuntimeService.activePort.value,
            selectedModelId = initialSelectedModelId,
            selectedEffort = initialSelectedEffort,
            themePreset = initialPreset,
            reducedMotionOverride = initialReducedMotion,
            wallpaperOpacity = initialWallpaperOpacity,
            hasBridgeToken = initialToken.isNotEmpty(),
        ),
    )
    val uiState: StateFlow<AgxUiState> = _uiState.asStateFlow()

    @Volatile
    private var userLockedModel: Boolean = initialSelectedModelId.isNotBlank()

    @Volatile
    private var isRefreshingModels: Boolean = false

    @Volatile
    private var isManualOAuthPending: Boolean = false

    private var wasAuthenticatedBeforeOAuth: Boolean = false

    @Volatile
    private var hasBootstrapped: Boolean = false

    @Volatile
    private var pendingRestoreSessionId: String? = initialActiveSessionId.ifBlank { null }

    private fun persistSelectedModel(modelId: String, effort: EffortLevel) {
        prefs.edit()
            .putString(KEY_SELECTED_MODEL_ID, modelId.trim())
            .putString(KEY_SELECTED_EFFORT, effort.wireValue)
            .apply()
    }

    private fun persistActiveSessionId(sessionId: String?) {
        val cleaned = sessionId?.trim().orEmpty()
        prefs.edit().apply {
            if (cleaned.isEmpty()) remove(KEY_ACTIVE_SESSION_ID) else putString(KEY_ACTIVE_SESSION_ID, cleaned)
        }.apply()
    }

    private data class SessionSnapshot(
        val messages: ImmutableList<ChatMessage> = persistentListOf(),
        val turnState: TurnState = TurnState.Idle,
        val contextUsage: ContextUsage = ContextUsage(),
        val pendingPermission: PermissionRequest? = null,
        val sessionTitle: String = "AntiGravityX",
        val completedInBackground: Boolean = false,
    )

    private data class PendingQueuedPrompt(
        val sessionId: String?,
        val prompt: String,
        val attachments: ImmutableList<ImageAttachment> = persistentListOf(),
    )

    private val sessionSnapshots = mutableMapOf<String, SessionSnapshot>()
    private val pendingThoughtBuffer = StringBuilder()
    private val pendingTextBuffer = StringBuilder()
    private var pendingDeltaSessionId: String = ""
    private var pendingDeltaMessageId: String = ""
    private var deltaFlushJob: Job? = null
    private val pendingQueuedPrompts = ArrayDeque<PendingQueuedPrompt>()
    private var runtimeBootstrapJob: Job? = null
    private var externalBridgeOverride: Boolean = false

    private fun saveActiveSessionSnapshot(state: AgxUiState = _uiState.value) {
        val sid = state.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        sessionSnapshots[sid] = SessionSnapshot(
            messages = state.messages,
            turnState = state.turnState,
            contextUsage = state.contextUsage,
            pendingPermission = state.pendingPermission,
            sessionTitle = state.sessionTitle,
            completedInBackground = false,
        )
    }

    private fun computeRunningSessionIds(state: AgxUiState): ImmutableList<String> {
        val ids = LinkedHashSet<String>()
        state.activeSessionId?.takeIf { it.isNotBlank() && state.turnState.isActive }?.let { ids.add(it) }
        for ((sid, snap) in sessionSnapshots) {
            if (sid != state.activeSessionId && snap.turnState.isActive) {
                ids.add(sid)
            }
        }
        return ids.toImmutableList()
    }

    private fun updateBackgroundSession(
        sessionId: String,
        transform: (SessionSnapshot) -> SessionSnapshot,
    ) {
        val prev = sessionSnapshots[sessionId] ?: SessionSnapshot(
            sessionTitle = _uiState.value.sessions.firstOrNull { it.sessionId == sessionId }?.title
                ?.ifBlank { "Session" } ?: "Session",
        )
        val next = transform(prev)
        sessionSnapshots[sessionId] = next
        _uiState.update { state ->
            state.copy(runningSessionIds = computeRunningSessionIds(state))
        }
    }

    @Volatile
    private var isAppInBackground: Boolean = false

    init {
        observeRuntimeState()
        observeBridgeConnection()
        observeBridgeEvents()
        observeTurnPowerHint()
    }

    private fun observeRuntimeState() {
        viewModelScope.launch {
            RootfsInstaller.installState.collect { install ->
                val localBundle = withContext(Dispatchers.IO) { RootfsInstaller.hasLocalImportBundle() }
                _uiState.update { state ->
                    state.copy(
                        runtimeInstallState = install,
                        hasLocalImportBundle = localBundle,
                    )
                }
            }
        }
        viewModelScope.launch {
            AgxRuntimeService.wakeLockHeld.collect { held ->
                _uiState.update { it.copy(holdWakeLock = held) }
            }
        }
        viewModelScope.launch {
            AgxRuntimeService.daemonState.collect { daemon ->
                var shouldDisconnect = false
                var shouldReconnectWs = false
                _uiState.update { state ->
                    val canSurfaceRuntimeError =
                        state.connectionState is ConnectionState.StartingRuntime ||
                            state.connectionState is ConnectionState.Connecting ||
                            (state.connectionState is ConnectionState.Error && state.connectionState.code == "ws_failure")
                    val nextConnection = when {
                        daemon is DaemonState.Error && canSurfaceRuntimeError -> {
                            shouldDisconnect = true
                            ConnectionState.Error(code = "runtime_error", message = daemon.message)
                        }
                        daemon is DaemonState.Stopped && state.connectionState is ConnectionState.StartingRuntime ->
                            ConnectionState.Disconnected
                        else -> state.connectionState
                    }
                    if (!externalBridgeOverride &&
                        daemon is DaemonState.Running &&
                        (nextConnection is ConnectionState.Disconnected ||
                            (nextConnection is ConnectionState.Error && nextConnection.code != "unauthorized"))
                    ) {
                        shouldReconnectWs = true
                    }
                    state.copy(
                        daemonState = daemon,
                        connectionState = nextConnection,
                    )
                }
                if (shouldDisconnect) {
                    bridgeClient.disconnect()
                } else if (shouldReconnectWs && bridgeClient.connectionState.value !is ConnectionState.Ready) {
                    bridgeClient.connectWebSocket()
                }
            }
        }
        viewModelScope.launch {
            AgxRuntimeService.activePort.collect { port ->
                if (!externalBridgeOverride) {
                    bridgeClient.updatePort(port)
                    _uiState.update { state ->
                        if (state.activeBridgePort == port) state else state.copy(activeBridgePort = port)
                    }
                }
            }
        }
    }

    private fun observeTurnPowerHint() {
        viewModelScope.launch {
            _uiState
                .map { it.turnState.isActive || it.runningSessionIds.isNotEmpty() }
                .distinctUntilChanged()
                .collect { active ->
                    AgxRuntimeService.setTurnActive(getApplication(), active)
                }
        }
    }

    fun updateComposerText(text: String) {
        _uiState.update { it.copy(composerText = text) }
    }

    fun attachImagesFromUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val existingCount = _uiState.value.pendingAttachments.size
        if (existingCount >= MAX_PENDING_ATTACHMENTS) {
            _uiState.update { it.copy(statusNotice = "Maximum $MAX_PENDING_ATTACHMENTS images per message.") }
            return
        }

        val appContext = context.applicationContext
        val availableSlots = MAX_PENDING_ATTACHMENTS - existingCount
        val candidateUris = uris.distinct().take(availableSlots)
        val truncatedByLimit = uris.distinct().size > availableSlots

        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                candidateUris.mapNotNull { uri -> decodeImageAttachment(appContext, uri) }
            }
            if (decoded.isEmpty()) {
                _uiState.update {
                    it.copy(statusNotice = "Could not attach selected image(s). Confirm file is a valid image under 48 MB.")
                }
                return@launch
            }

            _uiState.update { state ->
                val remaining = (MAX_PENDING_ATTACHMENTS - state.pendingAttachments.size).coerceAtLeast(0)
                val accepted = decoded.take(remaining)
                val notice = when {
                    truncatedByLimit || accepted.size < decoded.size ->
                        "Attached up to $MAX_PENDING_ATTACHMENTS images max."
                    decoded.size < candidateUris.size ->
                        "Some selected images could not be decoded."
                    else -> state.statusNotice
                }
                state.copy(
                    pendingAttachments = (state.pendingAttachments + accepted).toImmutableList(),
                    statusNotice = notice,
                )
            }
        }
    }

    fun attachImageFromClipboard(context: Context): Boolean {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        if (clip == null || clip.itemCount <= 0) {
            _uiState.update { it.copy(statusNotice = "No image in clipboard") }
            return false
        }

        val descriptionHasImage = clip.description?.let { desc ->
            (0 until desc.mimeTypeCount).any { idx ->
                desc.getMimeType(idx)?.startsWith("image/", ignoreCase = true) == true
            }
        } == true

        val uris = buildList {
            for (i in 0 until clip.itemCount) {
                val uri = clip.getItemAt(i).uri ?: continue
                val itemMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                val isImageMime = itemMime?.startsWith("image/", ignoreCase = true) == true
                val isImageScheme = uri.scheme?.equals("image", ignoreCase = true) == true
                val pathLower = uri.toString().lowercase()
                val isImageExt = pathLower.contains(".png") ||
                    pathLower.contains(".jpg") ||
                    pathLower.contains(".jpeg") ||
                    pathLower.contains(".webp") ||
                    pathLower.contains(".gif")
                val isClipImageUri = (descriptionHasImage || isImageExt) && (
                    uri.scheme.equals("content", ignoreCase = true) ||
                        uri.scheme.equals("file", ignoreCase = true)
                    )
                if (isImageMime || isImageScheme || isClipImageUri) {
                    add(uri)
                }
            }
        }.distinct()

        if (uris.isEmpty()) {
            _uiState.update { it.copy(statusNotice = "No image in clipboard") }
            return false
        }

        attachImagesFromUris(context, uris)
        return true
    }

    fun removePendingAttachment(attachmentId: String) {
        _uiState.update { state ->
            state.copy(
                pendingAttachments = state.pendingAttachments
                    .filterNot { it.id == attachmentId }
                    .toImmutableList(),
            )
        }
    }

    fun clearPendingAttachments() {
        _uiState.update { it.copy(pendingAttachments = persistentListOf()) }
    }

    fun sendPrompt() {
        val current = _uiState.value
        val prompt = current.composerText.trim()
        val attachments = current.pendingAttachments
        if (prompt.isEmpty() && attachments.isEmpty()) return

        val lowerPrompt = prompt.lowercase()
        if (attachments.isEmpty() && lowerPrompt == "/clear") {
            newConversation()
            return
        }
        if (attachments.isEmpty() && lowerPrompt == "/status") {
            _uiState.update { it.copy(composerText = "") }
            checkCliUpdate()
            return
        }
        if (attachments.isEmpty() && lowerPrompt == "/usage") {
            handleUsageSlashCommand()
            return
        }
        if (attachments.isEmpty() && (lowerPrompt == "/swarm board" || lowerPrompt == "/swarm ui" || lowerPrompt == "/swarm")) {
            _uiState.update { it.copy(composerText = "") }
            openSwarmBoard()
            return
        }
        if (attachments.isEmpty() && (lowerPrompt == "/swarm dismiss" || lowerPrompt == "/swarm hide")) {
            _uiState.update { it.copy(composerText = "", isSwarmStripDismissed = true) }
            return
        }

        if (current.turnState.isActive) {
            enqueuePromptDuringActiveTurn(
                prompt = prompt,
                attachments = attachments,
                clearComposer = true,
            )
            return
        }

        dispatchPromptInternal(
            prompt = prompt,
            attachments = attachments,
            clearComposer = true,
            appendUserMessage = true,
        )
    }

    private fun enqueuePromptDuringActiveTurn(
        prompt: String,
        attachments: ImmutableList<ImageAttachment> = persistentListOf(),
        clearComposer: Boolean,
    ) {
        val current = _uiState.value
        if (prompt.isEmpty() && attachments.isEmpty()) return

        val userMsg = ChatMessage(
            id = "user-${UUID.randomUUID()}",
            role = MessageRole.USER,
            text = prompt,
            timestampMs = System.currentTimeMillis(),
            attachments = attachments,
        )
        pendingQueuedPrompts.addLast(
            PendingQueuedPrompt(
                sessionId = current.activeSessionId,
                prompt = prompt,
                attachments = attachments,
            ),
        )
        _uiState.update { state ->
            val next = state.copy(
                composerText = if (clearComposer) "" else state.composerText,
                pendingAttachments = if (clearComposer) persistentListOf() else state.pendingAttachments,
                messages = (state.messages + userMsg).toImmutableList(),
                statusNotice = "Queued — will send right after current turn finishes.",
            )
            saveActiveSessionSnapshot(next)
            next
        }
    }

    private fun dispatchPromptInternal(
        prompt: String,
        attachments: ImmutableList<ImageAttachment> = persistentListOf(),
        clearComposer: Boolean,
        appendUserMessage: Boolean = true,
    ) {
        val current = _uiState.value
        if ((prompt.isEmpty() && attachments.isEmpty()) || current.turnState.isActive) return

        val lowerPrompt = prompt.lowercase()
        val now = System.currentTimeMillis()
        val userMsg = if (appendUserMessage) {
            ChatMessage(
                id = "user-${UUID.randomUUID()}",
                role = MessageRole.USER,
                text = prompt,
                timestampMs = now,
                attachments = attachments,
            )
        } else {
            null
        }
        val assistantPlaceholder = ChatMessage(
            id = "asst-${UUID.randomUUID()}",
            role = MessageRole.ASSISTANT,
            text = "",
            thought = "",
            isThoughtComplete = false,
            timestampMs = now + 1L,
            isStreaming = true,
        )

        val nextTitle = if (current.messages.isEmpty()) {
            prompt.lineSequence().firstOrNull()?.take(48)?.trim().orEmpty()
                .ifEmpty { if (attachments.isNotEmpty()) "Image prompt" else current.sessionTitle }
        } else {
            current.sessionTitle
        }

        _uiState.update {
            val appended = if (userMsg != null) {
                it.messages + userMsg + assistantPlaceholder
            } else {
                it.messages + assistantPlaceholder
            }
            val next = it.copy(
                composerText = if (clearComposer) "" else it.composerText,
                pendingAttachments = if (clearComposer) persistentListOf() else it.pendingAttachments,
                sessionTitle = nextTitle,
                turnState = TurnState.Thinking,
                isSwarmStripDismissed = if (lowerPrompt.startsWith("/swarm ")) false else it.isSwarmStripDismissed,
                messages = appended.toImmutableList(),
            )
            saveActiveSessionSnapshot(next)
            next.copy(runningSessionIds = computeRunningSessionIds(next))
        }

        viewModelScope.launch {
            val activeModelId = current.selectedModel?.id ?: current.selectedModelId.takeIf { it.isNotBlank() }
            val sent = bridgeClient.sendPrompt(
                sessionId = current.activeSessionId,
                prompt = prompt,
                modelId = activeModelId,
                effort = current.selectedEffort,
                mode = current.agentMode,
                attachments = attachments,
            )
            if (!sent) {
                markActiveAssistantError("Bridge WebSocket is not connected. Start embedded runtime or retry connection.")
            }
        }
    }

    fun cancelTurn() {
        pendingQueuedPrompts.clear()
        flushPendingDeltas()
        val sessionId = _uiState.value.activeSessionId
        viewModelScope.launch {
            bridgeClient.cancelTurn(sessionId = sessionId)
            _uiState.update { state ->
                val updatedMessages = finishStreamingMessage(state.messages)
                val next = state.copy(
                    turnState = TurnState.Idle,
                    pendingPermission = null,
                    messages = updatedMessages,
                )
                saveActiveSessionSnapshot(next)
                next.copy(runningSessionIds = computeRunningSessionIds(next))
            }
        }
    }

    fun selectModel(model: ModelInfo) {
        selectModelWithEffort(model = model, effort = model.defaultEffort)
    }

    fun selectModelWithEffort(model: ModelInfo, effort: EffortLevel) {
        userLockedModel = true
        persistSelectedModel(modelId = model.id, effort = effort)
        _uiState.update {
            it.copy(
                selectedModelId = model.id,
                selectedEffort = effort,
            )
        }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = model.id,
                effort = effort,
            )
        }
    }

    fun selectEffort(effort: EffortLevel) {
        val targetModelId = _uiState.value.selectedModel?.id
            ?: _uiState.value.selectedModelId.takeIf { it.isNotBlank() }
        if (!targetModelId.isNullOrBlank()) {
            userLockedModel = true
            persistSelectedModel(modelId = targetModelId, effort = effort)
        } else {
            prefs.edit().putString(KEY_SELECTED_EFFORT, effort.wireValue).apply()
        }
        _uiState.update { it.copy(selectedEffort = effort) }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = targetModelId,
                effort = effort,
            )
        }
    }

    fun cycleAgentMode() {
        val modes = AgentMode.entries
        val current = _uiState.value.agentMode
        val next = modes[(modes.indexOf(current) + 1) % modes.size]
        selectAgentMode(next)
    }

    fun selectAgentMode(mode: AgentMode) {
        if (_uiState.value.agentMode == mode) return
        _uiState.update { it.copy(agentMode = mode) }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                mode = mode,
            )
        }
    }

    fun updateOrchestratorConfig(planner: String, executor: String) {
        val cleanPlanner = planner.trim()
        val cleanExecutor = executor.trim()
        if (cleanPlanner.isEmpty() && cleanExecutor.isEmpty()) return
        val nextConfig = OrchestratorConfig(
            planner = cleanPlanner.ifEmpty { _uiState.value.orchestratorConfig.planner },
            executor = cleanExecutor.ifEmpty { _uiState.value.orchestratorConfig.executor },
        )
        _uiState.update { it.copy(orchestratorConfig = nextConfig) }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = _uiState.value.selectedModel?.id,
                effort = _uiState.value.selectedEffort,
                mode = _uiState.value.agentMode,
                orchestrator = nextConfig,
            )
        }
    }

    fun newConversation() {
        pendingQueuedPrompts.clear()
        flushPendingDeltas()
        val current = _uiState.value
        saveActiveSessionSnapshot(current)
        pendingRestoreSessionId = null
        persistActiveSessionId(null)
        _uiState.update {
            val next = it.copy(
                activeSessionId = null,
                sessionTitle = "AntiGravityX",
                messages = persistentListOf(),
                composerText = "",
                pendingAttachments = persistentListOf(),
                turnState = TurnState.Idle,
                pendingPermission = null,
                contextUsage = ContextUsage(),
                swarmSnapshot = null,
                isSwarmStripDismissed = false,
            )
            next.copy(runningSessionIds = computeRunningSessionIds(next))
        }
        viewModelScope.launch {
            bridgeClient.newSession(
                cwd = current.workspaceCwd.takeIf { it.isNotBlank() },
                modelId = current.selectedModel?.id ?: current.selectedModelId.takeIf { it.isNotBlank() },
                effort = current.selectedEffort,
                mode = current.agentMode,
            )
            refreshStatsInternal(current.selectedStatsRange)
        }
    }

    fun selectSession(session: SessionSummary) {
        flushPendingDeltas()
        val current = _uiState.value
        if (current.activeSessionId == session.sessionId && current.messages.isNotEmpty()) {
            return
        }
        pendingQueuedPrompts.clear()
        saveActiveSessionSnapshot(current)
        pendingRestoreSessionId = null
        persistActiveSessionId(session.sessionId)
        val cached = sessionSnapshots[session.sessionId]
        val reuseLiveOrCompleted = cached != null && (cached.turnState.isActive || cached.completedInBackground)
        _uiState.update {
            val next = if (reuseLiveOrCompleted && cached != null) {
                it.copy(
                    activeSessionId = session.sessionId,
                    sessionTitle = session.title.ifBlank { cached.sessionTitle },
                    workspaceCwd = session.cwd.ifBlank { it.workspaceCwd },
                    messages = cached.messages,
                    turnState = cached.turnState,
                    contextUsage = cached.contextUsage,
                    pendingPermission = cached.pendingPermission,
                    swarmSnapshot = null,
                    isSwarmStripDismissed = false,
                )
            } else {
                it.copy(
                    activeSessionId = session.sessionId,
                    sessionTitle = session.title.ifBlank { "Session" },
                    workspaceCwd = session.cwd.ifBlank { it.workspaceCwd },
                    messages = persistentListOf(),
                    turnState = TurnState.Idle,
                    pendingPermission = null,
                    swarmSnapshot = null,
                    isSwarmStripDismissed = false,
                )
            }
            if (reuseLiveOrCompleted && cached != null) {
                sessionSnapshots[session.sessionId] = cached.copy(completedInBackground = false)
            }
            next.copy(runningSessionIds = computeRunningSessionIds(next))
        }
        viewModelScope.launch {
            refreshSwarmInternal(session.sessionId)
        }
        if (!reuseLiveOrCompleted) {
            val lockedModel = if (userLockedModel) {
                current.selectedModel?.id ?: current.selectedModelId.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val lockedEffort = if (userLockedModel) current.selectedEffort else null
            viewModelScope.launch {
                bridgeClient.loadSession(
                    sessionId = session.sessionId,
                    cwd = session.cwd.takeIf { it.isNotBlank() },
                    modelId = lockedModel,
                    effort = lockedEffort,
                )
            }
        }
    }

    fun resumeSession(session: SessionSummary) {
        pendingQueuedPrompts.clear()
        flushPendingDeltas()
        val current = _uiState.value
        saveActiveSessionSnapshot(current)
        pendingRestoreSessionId = null
        persistActiveSessionId(session.sessionId)
        val cached = sessionSnapshots[session.sessionId]
        if (cached != null && cached.turnState.isActive) {
            selectSession(session)
            return
        }
        _uiState.update {
            val next = it.copy(
                activeSessionId = session.sessionId,
                sessionTitle = session.title.ifBlank { "Session" },
                workspaceCwd = session.cwd.ifBlank { it.workspaceCwd },
                messages = persistentListOf(),
                turnState = TurnState.Idle,
                pendingPermission = null,
                swarmSnapshot = null,
                isSwarmStripDismissed = false,
            )
            next.copy(runningSessionIds = computeRunningSessionIds(next))
        }
        viewModelScope.launch {
            refreshSwarmInternal(session.sessionId)
            val lockedModel = if (userLockedModel) {
                current.selectedModel?.id ?: current.selectedModelId.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val lockedEffort = if (userLockedModel) current.selectedEffort else null
            val sent = bridgeClient.resumeSession(
                sessionId = session.sessionId,
                cwd = session.cwd.takeIf { it.isNotBlank() },
                modelId = lockedModel,
                effort = lockedEffort,
            )
            if (!sent) {
                _uiState.update {
                    it.copy(statusNotice = "Bridge WebSocket is not connected. Unable to resume session.")
                }
            }
        }
    }

    fun renameSession(session: SessionSummary, newTitle: String) {
        val cleanedTitle = newTitle.trim()
        if (cleanedTitle.isEmpty()) return
        _uiState.update { state ->
            val updatedSessions = state.sessions.map { item ->
                if (item.sessionId == session.sessionId) {
                    item.copy(title = cleanedTitle)
                } else {
                    item
                }
            }.toImmutableList()
            val nextActiveTitle = if (state.activeSessionId == session.sessionId) {
                cleanedTitle
            } else {
                state.sessionTitle
            }
            state.copy(
                sessions = updatedSessions,
                sessionTitle = nextActiveTitle,
                statusNotice = "Session renamed to \"$cleanedTitle\".",
            )
        }
        viewModelScope.launch {
            val sent = bridgeClient.renameSession(
                sessionId = session.sessionId,
                title = cleanedTitle,
            )
            if (!sent) {
                _uiState.update {
                    it.copy(statusNotice = "Bridge disconnected. Rename could not be synced.")
                }
            }
        }
    }

    fun deleteSession(session: SessionSummary) {
        pendingQueuedPrompts.clear()
        sessionSnapshots.remove(session.sessionId)
        val wasActive = _uiState.value.activeSessionId == session.sessionId
        if (wasActive) {
            pendingRestoreSessionId = null
            persistActiveSessionId(null)
        }
        _uiState.update { state ->
            val remaining = state.sessions.filterNot { it.sessionId == session.sessionId }.toImmutableList()
            val next = if (wasActive) {
                state.copy(
                    sessions = remaining,
                    activeSessionId = null,
                    sessionTitle = "AntiGravityX",
                    messages = persistentListOf(),
                    turnState = TurnState.Idle,
                    pendingPermission = null,
                    contextUsage = ContextUsage(),
                    statusNotice = "Session deleted.",
                )
            } else {
                state.copy(
                    sessions = remaining,
                    statusNotice = "Session deleted.",
                )
            }
            next.copy(runningSessionIds = computeRunningSessionIds(next))
        }
        viewModelScope.launch {
            val sent = bridgeClient.deleteSession(sessionId = session.sessionId)
            if (!sent) {
                _uiState.update {
                    it.copy(statusNotice = "Bridge disconnected. Delete could not be synced.")
                }
            }
        }
    }

    fun refreshSessions() {
        viewModelScope.launch {
            bridgeClient.listSessions(cwd = _uiState.value.workspaceCwd.takeIf { it.isNotBlank() })
        }
    }

    fun respondPermission(decision: PermissionDecision) {
        val request = _uiState.value.pendingPermission ?: return
        val matchedOption = when (decision) {
            PermissionDecision.APPROVE_ONCE -> request.options.firstOrNull {
                it.kind.contains("allow_once", ignoreCase = true) ||
                    it.optionId.contains("once", ignoreCase = true)
            }
            PermissionDecision.APPROVE_SESSION -> request.options.firstOrNull {
                it.kind.contains("allow_always", ignoreCase = true) ||
                    it.kind.contains("session", ignoreCase = true) ||
                    it.optionId.contains("session", ignoreCase = true)
            }
            PermissionDecision.DENY -> request.options.firstOrNull {
                it.kind.contains("reject", ignoreCase = true) ||
                    it.kind.contains("deny", ignoreCase = true)
            }
        }

        _uiState.update {
            it.copy(
                pendingPermission = null,
                turnState = if (decision == PermissionDecision.DENY) TurnState.Idle else TurnState.Thinking,
            )
        }

        viewModelScope.launch {
            bridgeClient.respondPermission(
                requestId = request.requestId,
                decision = decision,
                optionId = matchedOption?.optionId,
                sessionId = request.sessionId.ifBlank { _uiState.value.activeSessionId },
            )
        }
    }

    fun openSetupWizard() {
        viewModelScope.launch {
            val (storageOk, localBundle) = withContext(Dispatchers.IO) {
                AgxPaths.ensureDirectoriesExist(getApplication())
                RootfsInstaller.refreshState(getApplication())
                AgxPaths.hasExternalStoragePermission() to RootfsInstaller.hasLocalImportBundle()
            }
            _uiState.update {
                it.copy(
                    hasStoragePermission = storageOk,
                    hasLocalImportBundle = localBundle,
                    showSetupWizard = true,
                )
            }
        }
    }

    fun dismissSetupWizard() {
        _uiState.update { it.copy(showSetupWizard = false) }
    }

    fun bootstrapRuntime(context: Context) {
        val currentState = _uiState.value
        val daemonRunning = AgxRuntimeService.daemonState.value is DaemonState.Running
        if (hasBootstrapped && isManualOAuthPending && currentState.connectionState is ConnectionState.AuthRequired) {
            return
        }
        if (hasBootstrapped && daemonRunning && currentState.connectionState is ConnectionState.Ready && currentState.hasBridgeToken) {
            return
        }
        hasBootstrapped = true
        val appContext = context.applicationContext
        externalBridgeOverride = false
        val embeddedPort = AgxRuntimeService.activePort.value
        bridgeClient.updatePort(embeddedPort)
        _uiState.update { it.copy(activeBridgePort = embeddedPort) }
        runtimeBootstrapJob?.cancel()
        runtimeBootstrapJob = viewModelScope.launch {
            val (storageOk, rootfsReady, localBundle) = withContext(Dispatchers.IO) {
                AgxPaths.ensureDirectoriesExist(appContext)
                RootfsInstaller.ensureBridgeAssetsExtracted(appContext)
                RootfsInstaller.refreshState(appContext)
                Triple(
                    AgxPaths.hasExternalStoragePermission(),
                    RootfsInstaller.isRootfsReady(appContext),
                    RootfsInstaller.hasLocalImportBundle(),
                )
            }
            _uiState.update {
                it.copy(
                    hasStoragePermission = storageOk,
                    hasLocalImportBundle = localBundle,
                    isIgnoringBatteryOptimizations = BackgroundProtectionHelper.isIgnoringBatteryOptimizations(appContext),
                    holdWakeLock = AgxRuntimeService.isWakeLockPreferenceEnabled(appContext),
                )
            }
            if (!storageOk || !rootfsReady) {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.SetupRequired,
                        showSetupWizard = true,
                    )
                }
                return@launch
            }
            val token = withContext(Dispatchers.IO) {
                RootfsInstaller.ensureBridgeToken(appContext)
            }
            if (token.isNotBlank()) {
                prefs.edit().putString(KEY_BRIDGE_TOKEN, token).apply()
                bridgeClient.updateToken(token)
            }
            _uiState.update {
                it.copy(
                    hasBridgeToken = token.isNotBlank() || it.hasBridgeToken,
                    showSetupWizard = false,
                )
            }
            launchAndAwaitEmbeddedBridge(appContext, restart = false)
        }
    }

    fun onResumeCheck(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val (storageOk, rootfsReady, localBundle) = withContext(Dispatchers.IO) {
                AgxPaths.ensureDirectoriesExist(appContext)
                RootfsInstaller.refreshState(appContext)
                Triple(
                    AgxPaths.hasExternalStoragePermission(),
                    RootfsInstaller.isRootfsReady(appContext),
                    RootfsInstaller.hasLocalImportBundle(),
                )
            }
            _uiState.update {
                it.copy(
                    hasStoragePermission = storageOk,
                    hasLocalImportBundle = localBundle,
                    isIgnoringBatteryOptimizations = BackgroundProtectionHelper.isIgnoringBatteryOptimizations(appContext),
                    holdWakeLock = AgxRuntimeService.isWakeLockPreferenceEnabled(appContext),
                )
            }
            val conn = _uiState.value.connectionState
            if (!storageOk || !rootfsReady) {
                if (conn !is ConnectionState.SetupRequired) {
                    _uiState.update { it.copy(connectionState = ConnectionState.SetupRequired) }
                }
                return@launch
            }
            when {
                conn is ConnectionState.SetupRequired -> bootstrapRuntime(appContext)
                conn is ConnectionState.Disconnected || (conn is ConnectionState.Error && conn.code != "unauthorized") -> {
                    val daemon = AgxRuntimeService.daemonState.value
                    if (daemon is DaemonState.Stopped || daemon is DaemonState.Error) {
                        startEmbeddedRuntime(appContext)
                    } else {
                        retryConnection()
                    }
                }
                conn is ConnectionState.AuthRequired -> {
                    if (!isManualOAuthPending) {
                        val health = bridgeClient.fetchHealth().getOrNull()
                        if (health?.authenticated == true) {
                            bootstrapBridge()
                        }
                    }
                }
            }
        }
    }

    fun onAppForegrounded(context: Context) {
        val appContext = context.applicationContext
        isAppInBackground = false
        bridgeClient.setAppBackgrounded(false)
        ResponseNotificationHelper.cancelAll(appContext)
        _uiState.update {
            it.copy(
                isIgnoringBatteryOptimizations = BackgroundProtectionHelper.isIgnoringBatteryOptimizations(appContext),
                holdWakeLock = AgxRuntimeService.isWakeLockPreferenceEnabled(appContext),
            )
        }
    }

    fun onAppBackgrounded() {
        isAppInBackground = true
        bridgeClient.setAppBackgrounded(true)
        trimInactiveSnapshots(keepMaxInactive = 1)
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            clearAttachmentBitmapCache()
            trimInactiveSnapshots(keepMaxInactive = if (isAppInBackground) 0 else 2)
        }
    }

    private fun trimInactiveSnapshots(keepMaxInactive: Int) {
        val activeSid = _uiState.value.activeSessionId
        val removableKeys = sessionSnapshots.entries
            .filter { (sid, snap) ->
                sid != activeSid && !snap.turnState.isActive && !snap.completedInBackground
            }
            .map { it.key }
        val excess = removableKeys.size - keepMaxInactive.coerceAtLeast(0)
        if (excess > 0) {
            removableKeys.take(excess).forEach { sessionSnapshots.remove(it) }
        }
    }

    fun openSessionById(sessionId: String) {
        val cleanId = sessionId.trim()
        if (cleanId.isEmpty()) return
        val existing = _uiState.value.sessions.firstOrNull { it.sessionId == cleanId }
        val target = existing ?: SessionSummary(
            sessionId = cleanId,
            title = sessionSnapshots[cleanId]?.sessionTitle ?: "Session",
            cwd = _uiState.value.workspaceCwd,
        )
        selectSession(target)
    }

    fun setHoldWakeLock(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        AgxRuntimeService.setWakeLockEnabled(appContext, enabled)
        _uiState.update {
            it.copy(
                holdWakeLock = enabled,
                statusNotice = if (enabled) {
                    "Wake lock held (Termux mode) for uninterrupted background runs."
                } else {
                    "Smart wake lock enabled (holds only during active AI turns)."
                },
            )
        }
    }

    fun requestBatteryUnrestricted(context: Context) {
        if (!BackgroundProtectionHelper.requestIgnoreBatteryOptimizations(context)) {
            _uiState.update {
                it.copy(statusNotice = "Open App Info > Battery > Unrestricted to keep runtime alive.")
            }
        }
    }

    fun openAutostartSettings(context: Context) {
        if (!BackgroundProtectionHelper.openHyperOsAutostartSettings(context)) {
            _uiState.update {
                it.copy(statusNotice = "Could not open OEM autostart settings; open App Info manually.")
            }
        }
    }

    fun openBatteryProtectionSettings(context: Context) {
        if (!BackgroundProtectionHelper.openAppBatterySettings(context)) {
            _uiState.update {
                it.copy(statusNotice = "Could not open OEM battery settings; open App Info manually.")
            }
        }
    }

    fun installFromLocalBundle(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = RootfsInstaller.installFromLocalBundle(appContext)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusNotice = "Local runtime bundle installed. Starting bridge...") }
                    bootstrapRuntime(appContext)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusNotice = err.message ?: "Failed to import local bundle.")
                    }
                },
            )
        }
    }

    fun installFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = RootfsInstaller.installFromUri(appContext, uri)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusNotice = "Runtime bundle imported. Starting bridge...") }
                    bootstrapRuntime(appContext)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusNotice = err.message ?: "Failed to import selected archive.")
                    }
                },
            )
        }
    }

    fun downloadCleanRootfs(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val result = RootfsInstaller.downloadAndInstallCleanUbuntu(appContext)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(statusNotice = "Clean Ubuntu rootfs ready. Starting bridge...") }
                    bootstrapRuntime(appContext)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusNotice = err.message ?: "Failed to download Ubuntu rootfs.")
                    }
                },
            )
        }
    }

    fun startEmbeddedRuntime(context: Context) {
        val appContext = context.applicationContext
        externalBridgeOverride = false
        val embeddedPort = AgxRuntimeService.activePort.value
        bridgeClient.updatePort(embeddedPort)
        _uiState.update { it.copy(activeBridgePort = embeddedPort) }
        runtimeBootstrapJob?.cancel()
        runtimeBootstrapJob = viewModelScope.launch {
            val (storageOk, rootfsReady) = withContext(Dispatchers.IO) {
                AgxPaths.ensureDirectoriesExist(appContext)
                RootfsInstaller.ensureBridgeAssetsExtracted(appContext)
                RootfsInstaller.refreshState(appContext)
                AgxPaths.hasExternalStoragePermission() to RootfsInstaller.isRootfsReady(appContext)
            }
            if (!storageOk || !rootfsReady) {
                _uiState.update {
                    it.copy(
                        hasStoragePermission = storageOk,
                        connectionState = ConnectionState.SetupRequired,
                        showSetupWizard = true,
                    )
                }
                return@launch
            }
            val token = withContext(Dispatchers.IO) { RootfsInstaller.ensureBridgeToken(appContext) }
            if (token.isNotBlank()) {
                prefs.edit().putString(KEY_BRIDGE_TOKEN, token).apply()
                bridgeClient.updateToken(token)
                _uiState.update { it.copy(hasBridgeToken = true) }
            }
            launchAndAwaitEmbeddedBridge(appContext, restart = false)
        }
    }

    fun restartEmbeddedRuntime(context: Context) {
        val appContext = context.applicationContext
        externalBridgeOverride = false
        val embeddedPort = AgxRuntimeService.activePort.value
        bridgeClient.updatePort(embeddedPort)
        _uiState.update { it.copy(activeBridgePort = embeddedPort) }
        runtimeBootstrapJob?.cancel()
        runtimeBootstrapJob = viewModelScope.launch {
            val (storageOk, rootfsReady) = withContext(Dispatchers.IO) {
                AgxPaths.ensureDirectoriesExist(appContext)
                RootfsInstaller.ensureBridgeAssetsExtracted(appContext)
                AgxPaths.hasExternalStoragePermission() to RootfsInstaller.isRootfsReady(appContext)
            }
            if (!storageOk || !rootfsReady) {
                _uiState.update {
                    it.copy(
                        hasStoragePermission = storageOk,
                        connectionState = ConnectionState.SetupRequired,
                        showSetupWizard = true,
                    )
                }
                return@launch
            }
            val token = withContext(Dispatchers.IO) { RootfsInstaller.ensureBridgeToken(appContext) }
            if (token.isNotBlank()) {
                prefs.edit().putString(KEY_BRIDGE_TOKEN, token).apply()
                bridgeClient.updateToken(token)
                _uiState.update { it.copy(hasBridgeToken = true) }
            }
            launchAndAwaitEmbeddedBridge(appContext, restart = true)
        }
    }

    fun stopEmbeddedRuntime(context: Context) {
        val appContext = context.applicationContext
        runtimeBootstrapJob?.cancel()
        isManualOAuthPending = false
        wasAuthenticatedBeforeOAuth = false
        bridgeClient.disconnect()
        AgxRuntimeService.stopBridge(appContext)
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.Disconnected,
                canCancelAuth = false,
                authErrorMessage = null,
                statusNotice = "Embedded runtime stopped.",
            )
        }
    }

    fun syncAccountAndQuota() {
        viewModelScope.launch {
            val refreshRes = bridgeClient.refreshAuthAndQuota()
            val buckets = refreshQuotaInternal(forceRefresh = true)
            val health = bridgeClient.fetchHealth().getOrNull()
            _uiState.update { state ->
                val nextConn = when {
                    health != null && health.authenticated && state.connectionState is ConnectionState.AuthRequired ->
                        ConnectionState.Ready
                    health != null && !health.authenticated ->
                        ConnectionState.AuthRequired("")
                    else -> state.connectionState
                }
                val notice = when {
                    refreshRes.isFailure -> refreshRes.exceptionOrNull()?.message ?: "Auth sync failed."
                    buckets == null -> state.quotaError ?: "Account refreshed; quota unavailable."
                    else -> "Account and quota synced."
                }
                state.copy(
                    healthStatus = health ?: state.healthStatus,
                    connectionState = nextConn,
                    statusNotice = notice,
                )
            }
        }
    }

    private suspend fun launchAndAwaitEmbeddedBridge(appContext: Context, restart: Boolean) {
        if (restart) {
            bridgeClient.disconnect()
        }
        val initialPort = AgxRuntimeService.activePort.value
        val alreadyRunning = !restart && AgxRuntimeService.daemonState.value is DaemonState.Running
        bridgeClient.updatePort(initialPort)
        _uiState.update {
            it.copy(
                activeBridgePort = initialPort,
                connectionState = if (alreadyRunning) ConnectionState.Connecting else ConnectionState.StartingRuntime,
            )
        }
        if (restart) {
            AgxRuntimeService.restartBridge(appContext)
        } else if (!alreadyRunning) {
            AgxRuntimeService.startBridge(appContext)
        }
        bridgeClient.updatePort(AgxRuntimeService.activePort.value)

        if (alreadyRunning) {
            val quickHealth = bridgeClient.fetchHealth().getOrNull()
            if (quickHealth != null) {
                bootstrapBridge(prefetchedHealth = quickHealth)
                return
            }
        }

        repeat(45) { attempt ->
            val daemon = AgxRuntimeService.daemonState.value
            if (daemon is DaemonState.Error) {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Error(
                            code = "runtime_error",
                            message = daemon.message,
                        ),
                    )
                }
                return
            }
            val livePort = AgxRuntimeService.activePort.value
            bridgeClient.updatePort(livePort)
            if (_uiState.value.activeBridgePort != livePort) {
                _uiState.update { it.copy(activeBridgePort = livePort) }
            }
            if (daemon is DaemonState.Running || attempt >= 5) {
                val health = bridgeClient.fetchHealth().getOrNull()
                if (health != null) {
                    bootstrapBridge(prefetchedHealth = health)
                    return
                }
            }
            delay(if (attempt < 15) 100L else 180L)
        }
        val finalDaemon = AgxRuntimeService.daemonState.value
        if (finalDaemon is DaemonState.Error) {
            _uiState.update {
                it.copy(
                    connectionState = ConnectionState.Error(
                        code = "runtime_error",
                        message = finalDaemon.message,
                    ),
                )
            }
            return
        }
        val finalPort = AgxRuntimeService.activePort.value
        bridgeClient.updatePort(finalPort)
        if (_uiState.value.activeBridgePort != finalPort) {
            _uiState.update { it.copy(activeBridgePort = finalPort) }
        }
        bootstrapBridge()
    }

    fun signInWithGoogle(context: Context, urlOverride: String? = null) {
        viewModelScope.launch {
            isManualOAuthPending = true
            val wasAuthed = wasAuthenticatedBeforeOAuth ||
                (_uiState.value.healthStatus?.authenticated == true && _uiState.value.connectionState is ConnectionState.Ready)
            wasAuthenticatedBeforeOAuth = wasAuthed
            _uiState.update { it.copy(authErrorMessage = null) }
            val forceFreshLogin = urlOverride.isNullOrBlank()
            val targetUrl = if (!forceFreshLogin) {
                urlOverride?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }
            } else {
                val response = bridgeClient.startOAuthLogin(force = true).getOrNull()
                response?.url?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }
            } ?: urlOverride?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }

            if (targetUrl == null) {
                isManualOAuthPending = false
                wasAuthenticatedBeforeOAuth = false
                _uiState.update {
                    it.copy(
                        canCancelAuth = false,
                        statusNotice = "Could not obtain Google OAuth URL from local bridge. Confirm agy is installed and bridge token is set.",
                    )
                }
                return@launch
            }

            when (val result = OAuthTabHelper.launchOAuthUrl(context, targetUrl)) {
                OAuthTabHelper.OAuthLaunchResult.LaunchedCustomTab,
                OAuthTabHelper.OAuthLaunchResult.LaunchedExternalBrowser,
                -> {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.AuthRequired(targetUrl),
                            canCancelAuth = wasAuthed,
                            statusNotice = "Copy the code from browser, return here, and paste it below.",
                        )
                    }
                }
                is OAuthTabHelper.OAuthLaunchResult.InvalidUrl -> {
                    isManualOAuthPending = false
                    wasAuthenticatedBeforeOAuth = false
                    _uiState.update { it.copy(canCancelAuth = false, statusNotice = result.reason) }
                }
                is OAuthTabHelper.OAuthLaunchResult.Failed -> {
                    isManualOAuthPending = false
                    wasAuthenticatedBeforeOAuth = false
                    _uiState.update { it.copy(canCancelAuth = false, statusNotice = result.reason) }
                }
            }
        }
    }

    fun cancelManualOAuth() {
        val wasAuthed = wasAuthenticatedBeforeOAuth
        isManualOAuthPending = false
        wasAuthenticatedBeforeOAuth = false
        viewModelScope.launch {
            bridgeClient.cancelOAuthLogin()
        }
        _uiState.update { state ->
            state.copy(
                canCancelAuth = false,
                authErrorMessage = null,
                isSubmittingAuthCode = false,
                connectionState = if (wasAuthed || state.healthStatus?.authenticated == true) {
                    ConnectionState.Ready
                } else {
                    state.connectionState
                },
                statusNotice = "Re-authentication cancelled.",
            )
        }
    }

    fun submitOAuthCode(rawCode: String) {
        val cleaned = rawCode.trim()
        if (cleaned.isEmpty()) {
            _uiState.update {
                it.copy(authErrorMessage = "Paste the Google authorization code first.")
            }
            return
        }
        if (_uiState.value.isSubmittingAuthCode) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmittingAuthCode = true,
                    authErrorMessage = null,
                )
            }
            val result = bridgeClient.submitOAuthCode(cleaned)
            val response = result.getOrNull()
            if (response != null && response.ok) {
                isManualOAuthPending = false
                wasAuthenticatedBeforeOAuth = false
                _uiState.update { state ->
                    state.copy(
                        isSubmittingAuthCode = false,
                        authErrorMessage = null,
                        canCancelAuth = false,
                        healthStatus = (state.healthStatus ?: HealthStatus()).copy(
                            ok = true,
                            authenticated = true,
                        ),
                        connectionState = ConnectionState.Ready,
                        statusNotice = "Google sign-in completed.",
                    )
                }
                bridgeClient.listSessions(cwd = _uiState.value.workspaceCwd.takeIf { it.isNotBlank() })
                refreshModelsInternal()
                refreshStatsInternal(_uiState.value.selectedStatsRange)
                refreshQuotaInternal()
            } else {
                val errMsg = BridgeProtocol.redactSecrets(
                    response?.error?.takeIf { it.isNotBlank() }
                        ?: result.exceptionOrNull()?.message
                        ?: "Failed to verify authorization code.",
                )
                _uiState.update {
                    it.copy(
                        isSubmittingAuthCode = false,
                        authErrorMessage = errMsg,
                    )
                }
            }
        }
    }

    fun retryConnection() {
        bootstrapBridge()
    }

    fun selectStatsRange(range: StatsRange) {
        _uiState.update { it.copy(selectedStatsRange = range) }
        viewModelScope.launch {
            refreshStatsInternal(range)
        }
    }

    fun setThemePreset(preset: ThemePreset) {
        prefs.edit().putString(KEY_THEME_PRESET, preset.name).apply()
        _uiState.update { it.copy(themePreset = preset) }
    }

    fun setReducedMotion(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REDUCED_MOTION, enabled).apply()
        _uiState.update { it.copy(reducedMotionOverride = enabled) }
    }

    fun setWallpaperOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        prefs.edit().putFloat(KEY_WALLPAPER_OPACITY, clamped).apply()
        _uiState.update { it.copy(wallpaperOpacity = clamped) }
    }

    fun setBridgeToken(rawToken: String) {
        val extracted = BridgeProtocol.extractPairingToken(rawToken)
        val cleaned = extracted ?: rawToken.trim()
        prefs.edit().putString(KEY_BRIDGE_TOKEN, cleaned).apply()
        bridgeClient.updateToken(cleaned)
        if (cleaned.isNotEmpty()) {
            externalBridgeOverride = true
            bridgeClient.updatePort(BridgeProtocol.DEFAULT_PORT)
        } else {
            externalBridgeOverride = false
            bridgeClient.updatePort(AgxRuntimeService.activePort.value)
        }
        val activePort = if (externalBridgeOverride) {
            BridgeProtocol.DEFAULT_PORT
        } else {
            AgxRuntimeService.activePort.value
        }
        _uiState.update {
            it.copy(
                activeBridgePort = activePort,
                hasBridgeToken = cleaned.isNotEmpty(),
                statusNotice = if (cleaned.isNotEmpty()) {
                    "Local bridge token saved. Reconnecting..."
                } else {
                    "Local bridge token cleared."
                },
            )
        }
        bridgeClient.disconnect()
        bootstrapBridge()
    }

    fun readRuntimeLogTail(context: Context): String =
        AgxRuntimeService.readRecentLogTail(context)

    fun pairFromUri(uri: Uri?): Boolean {
        val token = BridgeProtocol.extractPairingToken(uri?.toString()) ?: return false
        setBridgeToken(token)
        _uiState.update { it.copy(statusNotice = "Paired external bridge token. Connecting...") }
        return true
    }

    fun pasteBridgeTokenFromClipboard(context: Context): Boolean {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        if (clip == null || clip.itemCount <= 0) {
            _uiState.update { it.copy(statusNotice = "Clipboard is empty.") }
            return false
        }
        for (i in 0 until clip.itemCount) {
            val text = clip.getItemAt(i).coerceToText(context)?.toString()?.trim().orEmpty()
            val token = BridgeProtocol.extractPairingToken(text)
            if (token != null) {
                setBridgeToken(token)
                return true
            }
        }
        _uiState.update { it.copy(statusNotice = "No bridge token or pairing link found in clipboard.") }
        return false
    }

    fun checkCliUpdate() {
        viewModelScope.launch {
            val health = bridgeClient.fetchHealth().getOrNull()
            if (health != null) {
                _uiState.update {
                    it.copy(
                        healthStatus = health,
                        statusNotice = "Running agy ${health.agyVersion.ifBlank { "unknown" }} (ACP v${health.protocolVersion}) in embedded PRoot.",
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusNotice = "Bridge unreachable on ${BridgeProtocol.LOOPBACK_HOST}:${it.activeBridgePort}. Start embedded runtime first.")
                }
            }
        }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun refreshQuota(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            refreshQuotaInternal(forceRefresh = forceRefresh)
        }
    }

    fun refreshSwarm(sessionId: String? = _uiState.value.activeSessionId) {
        val sid = sessionId?.trim().orEmpty()
        if (sid.isEmpty()) return
        viewModelScope.launch {
            refreshSwarmInternal(sid)
        }
    }

    private suspend fun refreshSwarmInternal(sessionId: String? = _uiState.value.activeSessionId) {
        val sid = sessionId?.trim().orEmpty()
        if (sid.isEmpty()) return
        val fetched = bridgeClient.fetchSwarm(sid).getOrNull()
        _uiState.update { state ->
            if (state.activeSessionId != null && state.activeSessionId != sid) return@update state
            val wasActive = state.swarmSnapshot?.active == true
            val nowActive = fetched?.active == true
            state.copy(
                swarmSnapshot = fetched,
                isSwarmStripDismissed = if (!wasActive && nowActive) false else state.isSwarmStripDismissed,
            )
        }
    }

    fun openSwarmBoard() {
        _uiState.update {
            it.copy(
                isSwarmStripDismissed = false,
                openSwarmBoardNonce = it.openSwarmBoardNonce + 1,
            )
        }
        refreshSwarm()
    }

    fun dismissSwarmStrip() {
        _uiState.update { it.copy(isSwarmStripDismissed = true) }
    }

    fun sendSwarmInstruction(instruction: String) {
        val cleaned = instruction.trim()
        if (cleaned.isEmpty()) return
        val current = _uiState.value
        if (current.turnState.isActive) {
            enqueuePromptDuringActiveTurn(
                prompt = cleaned,
                attachments = persistentListOf(),
                clearComposer = false,
            )
            return
        }
        dispatchPromptInternal(
            prompt = cleaned,
            clearComposer = false,
            appendUserMessage = true,
        )
    }

    private fun handleUsageSlashCommand() {
        _uiState.update { it.copy(composerText = "") }
        viewModelScope.launch {
            val buckets = refreshQuotaInternal(forceRefresh = true)
            val replyText = if (buckets != null) {
                formatQuotaMarkdown(buckets)
            } else {
                val errMsg = _uiState.value.quotaError ?: "Unable to query live agy quota."
                "Could not load live quota from bridge: $errMsg"
            }
            val now = System.currentTimeMillis()
            val quotaMessage = ChatMessage(
                id = "quota-${UUID.randomUUID()}",
                role = if (buckets != null) MessageRole.ASSISTANT else MessageRole.SYSTEM,
                text = replyText,
                timestampMs = now,
                isError = buckets == null,
            )
            _uiState.update { state ->
                state.copy(
                    messages = (state.messages + quotaMessage).toImmutableList(),
                )
            }
        }
    }

    private fun formatQuotaMarkdown(buckets: List<QuotaBucket>): String {
        if (buckets.isEmpty()) {
            return "### Live Model Quota\n\nNo quota buckets returned by `agy -p \"/usage\"`."
        }
        val sb = StringBuilder()
        sb.append("### Live Model Quota\n\n")
        sb.append("| Group | Window | Remaining | Reset (UTC) |\n")
        sb.append("| --- | --- | --- | --- |\n")
        for (bucket in buckets) {
            val window = when (bucket.windowKey.lowercase()) {
                "5h" -> "5h"
                "weekly" -> "Weekly"
                else -> bucket.windowLabel.ifBlank { "-" }
            }
            val resetText = if (
                bucket.resetAt.isBlank() ||
                bucket.resetAt.startsWith("1970-01-01") ||
                bucket.remainingPercent >= 100
            ) {
                "Full"
            } else {
                bucket.resetAt
            }
            sb.append("| ")
            sb.append(bucket.group.replace("|", "/"))
            sb.append(" | ")
            sb.append(window.replace("|", "/"))
            sb.append(" | ")
            sb.append(bucket.remainingPercent)
            sb.append("% | ")
            sb.append(resetText.replace("|", "/"))
            sb.append(" |\n")
        }
        return sb.toString().trimEnd()
    }

    override fun onCleared() {
        bridgeClient.close()
        super.onCleared()
    }

    private fun bootstrapBridge(prefetchedHealth: HealthStatus? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(connectionState = ConnectionState.Connecting) }
            val health = prefetchedHealth ?: bridgeClient.fetchHealth().getOrNull()
            if (health != null) {
                _uiState.update { it.copy(healthStatus = health) }
                if (!health.authenticated) {
                    val authUrl = bridgeClient.startOAuthLogin().getOrNull()?.url.orEmpty()
                    _uiState.update {
                        it.copy(connectionState = ConnectionState.AuthRequired(authUrl))
                    }
                }
            }
            bridgeClient.connectWebSocket()
        }
    }

    private fun observeBridgeConnection() {
        viewModelScope.launch {
            bridgeClient.connectionState.collect { nextState ->
                _uiState.update { current ->
                    val keepAuthPrompt =
                        current.connectionState is ConnectionState.AuthRequired &&
                            nextState is ConnectionState.Ready &&
                            (isManualOAuthPending ||
                                (current.healthStatus != null && !current.healthStatus.authenticated))
                    val effectiveState = if (keepAuthPrompt) {
                        current.connectionState
                    } else {
                        nextState
                    }
                    current.copy(connectionState = effectiveState)
                }
                if (nextState is ConnectionState.Ready) {
                    val currentState = _uiState.value
                    val restoreSid = pendingRestoreSessionId
                    if (!restoreSid.isNullOrBlank() && currentState.activeSessionId.isNullOrBlank()) {
                        pendingRestoreSessionId = null
                        val lockedModel = if (userLockedModel) {
                            currentState.selectedModel?.id ?: currentState.selectedModelId.takeIf { it.isNotBlank() }
                        } else {
                            null
                        }
                        val lockedEffort = if (userLockedModel) currentState.selectedEffort else null
                        launch {
                            bridgeClient.loadSession(
                                sessionId = restoreSid,
                                cwd = currentState.workspaceCwd.takeIf { it.isNotBlank() },
                                modelId = lockedModel,
                                effort = lockedEffort,
                            )
                        }
                    }
                    launch {
                        bridgeClient.listSessions(cwd = currentState.workspaceCwd.takeIf { it.isNotBlank() })
                    }
                    launch { refreshModelsInternal() }
                    launch { refreshStatsInternal(currentState.selectedStatsRange) }
                    if (currentState.quotaBuckets.isEmpty() && !currentState.isQuotaLoading) {
                        launch { refreshQuotaInternal() }
                    }
                    if (userLockedModel && currentState.selectedModelId.isNotBlank() && !currentState.turnState.isActive) {
                        launch {
                            bridgeClient.updateSessionConfig(
                                sessionId = currentState.activeSessionId,
                                modelId = currentState.selectedModelId,
                                effort = currentState.selectedEffort,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun observeBridgeEvents() {
        viewModelScope.launch {
            bridgeClient.events.collect { event ->
                reduceBridgeEvent(event)
            }
        }
    }

    private suspend fun refreshModelsInternal() {
        if (isRefreshingModels) return
        isRefreshingModels = true
        try {
            val result = bridgeClient.fetchModels()
            result.onSuccess { fetchedModels ->
                _uiState.update { state ->
                    val matchedId = findMatchingModelId(
                        candidateId = state.selectedModelId,
                        effort = state.selectedEffort,
                        models = fetchedModels,
                    )
                    val activeId = matchedId ?: fetchedModels.firstOrNull()?.id.orEmpty()
                    state.copy(
                        models = fetchedModels,
                        selectedModelId = activeId,
                    )
                }
            }
        } finally {
            isRefreshingModels = false
        }
    }

    private suspend fun refreshStatsInternal(range: StatsRange) {
        _uiState.update { it.copy(isStatsLoading = true) }
        val result = bridgeClient.fetchStats(days = range.days)
        result.onSuccess { stats ->
            _uiState.update { it.copy(overviewStats = stats, isStatsLoading = false) }
        }.onFailure {
            _uiState.update { it.copy(isStatsLoading = false) }
        }
    }

    private suspend fun refreshQuotaInternal(forceRefresh: Boolean = false): List<QuotaBucket>? {
        _uiState.update { it.copy(isQuotaLoading = true, quotaError = null) }
        val result = bridgeClient.fetchQuota(forceRefresh = forceRefresh)
        return result.fold(
            onSuccess = { buckets ->
                _uiState.update {
                    it.copy(
                        quotaBuckets = buckets.toImmutableList(),
                        isQuotaLoading = false,
                        quotaError = null,
                    )
                }
                buckets
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isQuotaLoading = false,
                        quotaError = err.message ?: "Unable to load quota",
                    )
                }
                null
            },
        )
    }

    private fun discardPendingDeltas() {
        deltaFlushJob?.cancel()
        deltaFlushJob = null
        pendingThoughtBuffer.setLength(0)
        pendingTextBuffer.setLength(0)
        pendingDeltaSessionId = ""
        pendingDeltaMessageId = ""
    }

    private fun scheduleDeltaFlush() {
        if (deltaFlushJob?.isActive == true) return
        deltaFlushJob = viewModelScope.launch {
            delay(DELTA_BATCH_WINDOW_MS)
            flushPendingDeltas()
        }
    }

    private fun flushPendingDeltas() {
        deltaFlushJob?.cancel()
        deltaFlushJob = null
        if (pendingThoughtBuffer.isEmpty() && pendingTextBuffer.isEmpty()) return

        val thoughtChunk = if (pendingThoughtBuffer.isNotEmpty()) pendingThoughtBuffer.toString() else ""
        val textChunk = if (pendingTextBuffer.isNotEmpty()) pendingTextBuffer.toString() else ""
        val sessionId = pendingDeltaSessionId
        val messageId = pendingDeltaMessageId

        pendingThoughtBuffer.setLength(0)
        pendingTextBuffer.setLength(0)
        pendingDeltaSessionId = ""
        pendingDeltaMessageId = ""

        val activeId = _uiState.value.activeSessionId
        val isBackground = sessionId.isNotBlank() && !activeId.isNullOrBlank() && sessionId != activeId
        val nextTurn = if (textChunk.isNotEmpty()) TurnState.Streaming else TurnState.Thinking

        if (isBackground) {
            updateBackgroundSession(sessionId) { snap ->
                val nextMessages = mutateActiveAssistant(snap.messages, messageId) { msg ->
                    msg.copy(
                        thought = if (thoughtChunk.isNotEmpty()) msg.thought + thoughtChunk else msg.thought,
                        text = if (textChunk.isNotEmpty()) msg.text + textChunk else msg.text,
                        isThoughtComplete = if (textChunk.isNotEmpty()) true else msg.isThoughtComplete && thoughtChunk.isEmpty(),
                        isStreaming = true,
                    )
                }
                snap.copy(messages = nextMessages, turnState = nextTurn, completedInBackground = false)
            }
            return
        }

        _uiState.update { state ->
            val nextMessages = mutateActiveAssistant(state.messages, messageId) { msg ->
                msg.copy(
                    thought = if (thoughtChunk.isNotEmpty()) msg.thought + thoughtChunk else msg.thought,
                    text = if (textChunk.isNotEmpty()) msg.text + textChunk else msg.text,
                    isThoughtComplete = if (textChunk.isNotEmpty()) true else msg.isThoughtComplete && thoughtChunk.isEmpty(),
                    isStreaming = true,
                )
            }
            val next = state.copy(
                activeSessionId = sessionId.ifBlank { state.activeSessionId },
                turnState = nextTurn,
                messages = nextMessages,
            )
            saveActiveSessionSnapshot(next)
            next.copy(runningSessionIds = computeRunningSessionIds(next))
        }
    }

    private fun reduceBridgeEvent(event: BridgeEvent) {
        when (event) {
            is BridgeEvent.ThoughtDelta -> {
                if (event.delta.isEmpty()) return
                if (pendingDeltaSessionId.isNotBlank() && event.sessionId.isNotBlank() && event.sessionId != pendingDeltaSessionId) {
                    flushPendingDeltas()
                }
                pendingThoughtBuffer.append(event.delta)
                if (event.sessionId.isNotBlank()) pendingDeltaSessionId = event.sessionId
                if (event.messageId.isNotBlank()) pendingDeltaMessageId = event.messageId
                scheduleDeltaFlush()
                return
            }

            is BridgeEvent.TextDelta -> {
                if (event.delta.isEmpty()) return
                if (pendingDeltaSessionId.isNotBlank() && event.sessionId.isNotBlank() && event.sessionId != pendingDeltaSessionId) {
                    flushPendingDeltas()
                }
                pendingTextBuffer.append(event.delta)
                if (event.sessionId.isNotBlank()) pendingDeltaSessionId = event.sessionId
                if (event.messageId.isNotBlank()) pendingDeltaMessageId = event.messageId
                scheduleDeltaFlush()
                return
            }

            else -> flushPendingDeltas()
        }

        when (event) {
            is BridgeEvent.StateSync -> {
                var sessionToRebind: Pair<String, Boolean>? = null
                _uiState.update { state ->
                    val updatedHealth = (state.healthStatus ?: HealthStatus()).copy(
                        ok = true,
                        authenticated = event.authenticated,
                        agyVersion = event.agyVersion.ifBlank { state.healthStatus?.agyVersion.orEmpty() },
                    )
                    val nextSessions = if (event.sessions.isNotEmpty()) event.sessions else state.sessions
                    val nextSessionId = if (state.activeSessionId.isNullOrBlank()) {
                        event.sessionId
                    } else {
                        state.activeSessionId
                    }
                    if (!nextSessionId.isNullOrBlank()) {
                        persistActiveSessionId(nextSessionId)
                        pendingRestoreSessionId = null
                    }
                    val bridgeLostSession = !state.activeSessionId.isNullOrBlank() && event.sessionId.isNullOrBlank()
                    if (bridgeLostSession && !state.turnState.isActive) {
                        sessionToRebind = state.activeSessionId!! to state.messages.isEmpty()
                    }
                    val matchedTitle = nextSessions.firstOrNull { it.sessionId == nextSessionId }?.title
                    val lockedId = state.selectedModelId
                    val preserveLockedModel = userLockedModel && lockedId.isNotBlank() && (
                        event.modelId.isBlank() ||
                            !stripEffortSuffix(event.modelId).equals(stripEffortSuffix(lockedId), ignoreCase = true)
                        )
                    val nextEffort = if (preserveLockedModel) state.selectedEffort else event.effort
                    val resolvedModelId = if (preserveLockedModel) {
                        lockedId
                    } else {
                        resolveModelId(
                            candidateId = event.modelId,
                            effort = event.effort,
                            models = state.models,
                            fallback = state.selectedModelId,
                        )
                    }
                    val nextCommands = if (event.commands.isNotEmpty()) {
                        mergeSlashCommands(event.commands)
                    } else {
                        state.availableCommands
                    }
                    val nextOrch = if (event.orchestrator.planner.isNotBlank() || event.orchestrator.executor.isNotBlank()) {
                        event.orchestrator
                    } else {
                        state.orchestratorConfig
                    }
                    val keepManualAuth = isManualOAuthPending && state.connectionState is ConnectionState.AuthRequired
                    val nextConn = when {
                        keepManualAuth -> state.connectionState
                        event.authenticated -> ConnectionState.Ready
                        else -> state.connectionState
                    }
                    val cleanedMessages = if (bridgeLostSession) {
                        finishStreamingMessage(state.messages)
                    } else {
                        state.messages
                    }
                    state.copy(
                        healthStatus = updatedHealth,
                        activeSessionId = nextSessionId,
                        workspaceCwd = event.cwd.ifBlank { state.workspaceCwd },
                        selectedModelId = resolvedModelId,
                        selectedEffort = nextEffort,
                        agentMode = event.mode,
                        orchestratorConfig = nextOrch,
                        sessions = nextSessions,
                        availableCommands = nextCommands,
                        sessionTitle = matchedTitle?.ifBlank { state.sessionTitle } ?: state.sessionTitle,
                        connectionState = nextConn,
                        messages = cleanedMessages,
                    )
                }
                val rebindTarget = sessionToRebind
                if (rebindTarget != null) {
                    val (rebindId, shouldReplay) = rebindTarget
                    val current = _uiState.value
                    val lockedModel = if (userLockedModel) {
                        current.selectedModel?.id ?: current.selectedModelId.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                    val lockedEffort = if (userLockedModel) current.selectedEffort else null
                    viewModelScope.launch {
                        if (shouldReplay) {
                            bridgeClient.loadSession(
                                sessionId = rebindId,
                                cwd = current.workspaceCwd.takeIf { it.isNotBlank() },
                                modelId = lockedModel,
                                effort = lockedEffort,
                            )
                        } else {
                            bridgeClient.resumeSession(
                                sessionId = rebindId,
                                cwd = current.workspaceCwd.takeIf { it.isNotBlank() },
                                modelId = lockedModel,
                                effort = lockedEffort,
                            )
                        }
                    }
                }
                if (!event.authenticated && !(isManualOAuthPending && _uiState.value.connectionState is ConnectionState.AuthRequired)) {
                    viewModelScope.launch {
                        val url = bridgeClient.startOAuthLogin().getOrNull()?.url.orEmpty()
                        _uiState.update { it.copy(connectionState = ConnectionState.AuthRequired(url)) }
                    }
                } else if (event.authenticated && _uiState.value.quotaBuckets.isEmpty() && !_uiState.value.isQuotaLoading) {
                    viewModelScope.launch {
                        refreshQuotaInternal()
                    }
                }
                val syncedSessionId = _uiState.value.activeSessionId
                if (!syncedSessionId.isNullOrBlank()) {
                    viewModelScope.launch {
                        refreshSwarmInternal(syncedSessionId)
                    }
                }
            }

            is BridgeEvent.UserDelta -> {
                if (event.delta.isEmpty()) return
                val activeId = _uiState.value.activeSessionId
                val isBackground = event.sessionId.isNotBlank() && !activeId.isNullOrBlank() && event.sessionId != activeId
                fun appendUser(list: ImmutableList<ChatMessage>): ImmutableList<ChatMessage> {
                    val finished = finishStreamingMessage(list)
                    val mutable = finished.toMutableList()
                    val last = mutable.lastOrNull()
                    if (last != null && last.role == MessageRole.USER) {
                        mutable[mutable.lastIndex] = last.copy(text = last.text + event.delta)
                    } else {
                        mutable.add(
                            ChatMessage(
                                id = event.messageId.ifBlank { "user-${UUID.randomUUID()}" },
                                role = MessageRole.USER,
                                text = event.delta,
                                timestampMs = System.currentTimeMillis(),
                                isStreaming = false,
                            ),
                        )
                    }
                    return mutable.toImmutableList()
                }
                if (isBackground) {
                    updateBackgroundSession(event.sessionId) { snap ->
                        snap.copy(messages = appendUser(snap.messages))
                    }
                } else {
                    _uiState.update { state ->
                        val next = state.copy(
                            activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                            messages = appendUser(state.messages),
                        )
                        saveActiveSessionSnapshot(next)
                        next
                    }
                }
            }

            is BridgeEvent.CommandsUpdated -> {
                _uiState.update { state ->
                    state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        availableCommands = mergeSlashCommands(event.commands),
                    )
                }
            }

            is BridgeEvent.SessionInfoUpdated -> {
                _uiState.update { state ->
                    val targetId = event.sessionId.ifBlank { state.activeSessionId.orEmpty() }
                    val updatedSessions = if (targetId.isNotEmpty()) {
                        state.sessions.map { item ->
                            if (item.sessionId == targetId) {
                                item.copy(
                                    title = event.title.ifBlank { item.title },
                                    updatedAt = event.updatedAt.ifBlank { item.updatedAt },
                                )
                            } else {
                                item
                            }
                        }.toImmutableList()
                    } else {
                        state.sessions
                    }
                    val nextTitle = if (
                        event.title.isNotBlank() &&
                        (event.sessionId.isBlank() || event.sessionId == state.activeSessionId)
                    ) {
                        event.title
                    } else {
                        state.sessionTitle
                    }
                    state.copy(
                        sessions = updatedSessions,
                        sessionTitle = nextTitle,
                    )
                }
            }

            is BridgeEvent.ConfigUpdated -> {
                _uiState.update { state ->
                    val nextEffort = event.effort ?: state.selectedEffort
                    val nextMode = event.mode ?: state.agentMode
                    val nextOrch = event.orchestrator?.let { inc ->
                        OrchestratorConfig(
                            planner = inc.planner.ifBlank { state.orchestratorConfig.planner },
                            executor = inc.executor.ifBlank { state.orchestratorConfig.executor },
                        )
                    } ?: state.orchestratorConfig
                    val nextModelId = if (event.modelId.isNotBlank()) {
                        resolveModelId(
                            candidateId = event.modelId,
                            effort = nextEffort,
                            models = state.models,
                            fallback = state.selectedModelId,
                        )
                    } else if (event.effort != null && state.selectedModelId.isNotBlank()) {
                        val baseModelId = stripEffortSuffix(state.selectedModelId)
                        findMatchingModelId(
                            candidateId = baseModelId,
                            effort = nextEffort,
                            models = state.models,
                        ) ?: state.selectedModelId
                    } else {
                        state.selectedModelId
                    }
                    state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        selectedModelId = nextModelId,
                        selectedEffort = nextEffort,
                        agentMode = nextMode,
                        orchestratorConfig = nextOrch,
                    )
                }
            }

            is BridgeEvent.ThoughtDelta, is BridgeEvent.TextDelta -> Unit

            is BridgeEvent.ToolCall -> {
                val cappedItem = event.item.copy(output = capStoredToolOutput(event.item.output))
                val activeId = _uiState.value.activeSessionId
                val isBackground = event.sessionId.isNotBlank() && !activeId.isNullOrBlank() && event.sessionId != activeId
                if (isBackground) {
                    updateBackgroundSession(event.sessionId) { snap ->
                        val nextMessages = mutateActiveAssistant(snap.messages, "") { msg ->
                            msg.copy(toolCalls = upsertToolCall(msg.toolCalls, cappedItem), isStreaming = true)
                        }
                        snap.copy(messages = nextMessages, turnState = TurnState.Thinking, completedInBackground = false)
                    }
                } else {
                    _uiState.update { state ->
                        val nextMessages = mutateActiveAssistant(state.messages, "") { msg ->
                            val updatedTools = upsertToolCall(msg.toolCalls, cappedItem)
                            msg.copy(toolCalls = updatedTools, isStreaming = true)
                        }
                        val next = state.copy(
                            activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                            turnState = TurnState.Thinking,
                            messages = nextMessages,
                        )
                        saveActiveSessionSnapshot(next)
                        next.copy(runningSessionIds = computeRunningSessionIds(next))
                    }
                }
            }

            is BridgeEvent.ToolResult -> {
                val cappedOutput = capStoredToolOutput(event.output)
                fun patchTools(list: ImmutableList<ChatMessage>): ImmutableList<ChatMessage> =
                    mutateActiveAssistant(list, "") { msg ->
                        val index = msg.toolCalls.indexOfFirst { it.callId == event.callId }
                        val updatedTools = if (index >= 0) {
                            val existing = msg.toolCalls[index]
                            val patched = existing.copy(
                                output = cappedOutput.ifBlank { existing.output },
                                diff = event.diff ?: existing.diff,
                                status = event.status,
                                isError = event.isError,
                            )
                            msg.toolCalls.toMutableList().apply { set(index, patched) }.toImmutableList()
                        } else {
                            (
                                msg.toolCalls + ToolCallItem(
                                    callId = event.callId.ifBlank { "tool-${UUID.randomUUID()}" },
                                    name = "tool",
                                    output = cappedOutput,
                                    diff = event.diff,
                                    status = event.status,
                                    isError = event.isError,
                                )
                                ).toImmutableList()
                        }
                        msg.copy(toolCalls = updatedTools)
                    }
                val activeId = _uiState.value.activeSessionId
                val isBackground = event.sessionId.isNotBlank() && !activeId.isNullOrBlank() && event.sessionId != activeId
                if (isBackground) {
                    updateBackgroundSession(event.sessionId) { snap ->
                        snap.copy(messages = patchTools(snap.messages))
                    }
                } else {
                    _uiState.update { state ->
                        val next = state.copy(messages = patchTools(state.messages))
                        saveActiveSessionSnapshot(next)
                        next
                    }
                }
            }

            is BridgeEvent.PermissionRequestEvent -> {
                val targetSid = event.request.sessionId
                val activeId = _uiState.value.activeSessionId
                val isBackground = targetSid.isNotBlank() && !activeId.isNullOrBlank() && targetSid != activeId
                if (isBackground) {
                    updateBackgroundSession(targetSid) { snap ->
                        snap.copy(pendingPermission = event.request, turnState = TurnState.WaitingApproval)
                    }
                } else {
                    _uiState.update {
                        val next = it.copy(
                            pendingPermission = event.request,
                            turnState = TurnState.WaitingApproval,
                        )
                        saveActiveSessionSnapshot(next)
                        next.copy(runningSessionIds = computeRunningSessionIds(next))
                    }
                }
            }

            is BridgeEvent.ContextUsageEvent -> {
                val activeId = _uiState.value.activeSessionId
                val isBackground = event.sessionId.isNotBlank() && !activeId.isNullOrBlank() && event.sessionId != activeId
                if (isBackground) {
                    updateBackgroundSession(event.sessionId) { snap ->
                        snap.copy(contextUsage = event.usage)
                    }
                } else {
                    _uiState.update {
                        val next = it.copy(contextUsage = event.usage)
                        saveActiveSessionSnapshot(next)
                        next
                    }
                }
            }

            is BridgeEvent.TurnDone -> {
                val isSessionLoaded = event.stopReason.equals("session_loaded", ignoreCase = true)
                val activeId = _uiState.value.activeSessionId
                val isBackground = event.sessionId.isNotBlank() && !activeId.isNullOrBlank() && event.sessionId != activeId
                if (isBackground) {
                    updateBackgroundSession(event.sessionId) { snap ->
                        if (isSessionLoaded && snap.turnState.isActive) {
                            snap
                        } else {
                            snap.copy(
                                turnState = TurnState.Idle,
                                pendingPermission = null,
                                contextUsage = event.usage ?: snap.contextUsage,
                                messages = finishStreamingMessage(snap.messages),
                                completedInBackground = !isSessionLoaded,
                            )
                        }
                    }
                } else {
                    _uiState.update { state ->
                        val next = state.copy(
                            activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                            turnState = TurnState.Idle,
                            pendingPermission = null,
                            contextUsage = event.usage ?: state.contextUsage,
                            messages = finishStreamingMessage(state.messages),
                        )
                        saveActiveSessionSnapshot(next)
                        next.copy(runningSessionIds = computeRunningSessionIds(next))
                    }
                }
                if (!isSessionLoaded) {
                    val isCancelled = event.stopReason.equals("cancelled", ignoreCase = true)
                    if (isAppInBackground && !isCancelled) {
                        val notifiedSessionId = event.sessionId.ifBlank { _uiState.value.activeSessionId.orEmpty() }
                        val notifiedTitle = if (isBackground) {
                            sessionSnapshots[event.sessionId]?.sessionTitle
                                ?: _uiState.value.sessions.firstOrNull { it.sessionId == event.sessionId }?.title
                        } else {
                            _uiState.value.sessionTitle
                        }
                        val notifiedMessages = if (isBackground) {
                            sessionSnapshots[event.sessionId]?.messages.orEmpty()
                        } else {
                            _uiState.value.messages
                        }
                        val lastAssistant = notifiedMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                        val preview = lastAssistant?.text?.takeIf { it.isNotBlank() }
                            ?: lastAssistant?.thought?.takeIf { it.isNotBlank() }
                            ?: ""
                        ResponseNotificationHelper.notifyResponseReady(
                            context = getApplication(),
                            sessionId = notifiedSessionId.ifBlank { null },
                            sessionTitle = notifiedTitle,
                            rawPreview = preview,
                            isError = lastAssistant?.isError == true,
                        )
                    }
                    viewModelScope.launch {
                        refreshStatsInternal(_uiState.value.selectedStatsRange)
                    }
                    viewModelScope.launch {
                        bridgeClient.listSessions(cwd = _uiState.value.workspaceCwd.takeIf { it.isNotBlank() })
                    }
                }
                if (!isBackground) {
                    val targetSid = event.sessionId.ifBlank { _uiState.value.activeSessionId.orEmpty() }
                    if (targetSid.isNotBlank()) {
                        viewModelScope.launch {
                            refreshSwarmInternal(targetSid)
                        }
                    }
                    if (!isSessionLoaded) {
                        val currentSid = _uiState.value.activeSessionId
                        while (pendingQueuedPrompts.isNotEmpty()) {
                            val nextQueued = pendingQueuedPrompts.first()
                            if (nextQueued.sessionId != null && currentSid != null && nextQueued.sessionId != currentSid) {
                                pendingQueuedPrompts.removeFirst()
                                continue
                            }
                            pendingQueuedPrompts.removeFirst()
                            dispatchPromptInternal(
                                prompt = nextQueued.prompt,
                                attachments = nextQueued.attachments,
                                clearComposer = false,
                                appendUserMessage = false,
                            )
                            break
                        }
                    }
                }
            }

            is BridgeEvent.SwarmUpdated -> {
                val activeId = _uiState.value.activeSessionId
                if (event.sessionId.isBlank() || activeId.isNullOrBlank() || event.sessionId == activeId) {
                    _uiState.update { state ->
                        val wasActive = state.swarmSnapshot?.active == true
                        val nowActive = event.swarm?.active == true
                        state.copy(
                            swarmSnapshot = event.swarm,
                            isSwarmStripDismissed = if (!wasActive && nowActive) false else state.isSwarmStripDismissed,
                        )
                    }
                }
            }

            is BridgeEvent.QuotaUpdated -> {
                _uiState.update { state ->
                    state.copy(
                        quotaBuckets = event.buckets,
                        isQuotaLoading = false,
                        quotaError = null,
                    )
                }
            }

            is BridgeEvent.SessionsUpdated -> {
                _uiState.update { state ->
                    val matchedTitle = event.sessions.firstOrNull { it.sessionId == state.activeSessionId }?.title
                    state.copy(
                        sessions = event.sessions,
                        sessionTitle = matchedTitle?.ifBlank { state.sessionTitle } ?: state.sessionTitle,
                    )
                }
            }

            is BridgeEvent.AuthCompleted -> {
                isManualOAuthPending = false
                wasAuthenticatedBeforeOAuth = false
                _uiState.update { state ->
                    state.copy(
                        isSubmittingAuthCode = false,
                        authErrorMessage = null,
                        canCancelAuth = false,
                        healthStatus = (state.healthStatus ?: HealthStatus()).copy(
                            ok = true,
                            authenticated = event.authenticated,
                        ),
                        connectionState = if (event.authenticated) ConnectionState.Ready else state.connectionState,
                        statusNotice = if (event.authenticated) "Google sign-in completed." else state.statusNotice,
                    )
                }
                if (event.authenticated) {
                    viewModelScope.launch {
                        bridgeClient.listSessions(cwd = _uiState.value.workspaceCwd.takeIf { it.isNotBlank() })
                    }
                    viewModelScope.launch { refreshModelsInternal() }
                    viewModelScope.launch { refreshStatsInternal(_uiState.value.selectedStatsRange) }
                    viewModelScope.launch { refreshQuotaInternal(forceRefresh = true) }
                }
            }

            is BridgeEvent.BridgeError -> {
                val safeMsg = BridgeProtocol.redactSecrets(event.message).ifBlank { "Bridge error" }
                if (event.code.equals("config_warning", ignoreCase = true)) {
                    _uiState.update { it.copy(statusNotice = safeMsg) }
                } else if (event.code.equals("auth_required", ignoreCase = true) || event.code == "-32000") {
                    viewModelScope.launch {
                        val url = bridgeClient.startOAuthLogin().getOrNull()?.url.orEmpty()
                        _uiState.update {
                            it.copy(
                                connectionState = ConnectionState.AuthRequired(url),
                                turnState = TurnState.Idle,
                                messages = finishStreamingMessage(it.messages),
                            )
                        }
                    }
                } else {
                    val wasTurnActive = _uiState.value.turnState.isActive
                    markActiveAssistantError(safeMsg)
                    if (isAppInBackground && wasTurnActive) {
                        val current = _uiState.value
                        ResponseNotificationHelper.notifyResponseReady(
                            context = getApplication(),
                            sessionId = current.activeSessionId,
                            sessionTitle = current.sessionTitle,
                            rawPreview = safeMsg,
                            isError = true,
                        )
                    }
                }
            }

            is BridgeEvent.UnknownEvent -> {
                _uiState.update { state ->
                    val record = UnknownEventRecord(
                        rawType = event.rawType,
                        payload = BridgeProtocol.redactSecrets(event.payload),
                    )
                    val nextMessages = mutateActiveAssistant(state.messages, "") { msg ->
                        msg.copy(unknownEvents = (msg.unknownEvents + record).toImmutableList())
                    }
                    state.copy(messages = nextMessages)
                }
            }
        }
    }

    private fun markActiveAssistantError(message: String) {
        _uiState.update { state ->
            val finished = finishStreamingMessage(state.messages)
            val systemNotice = ChatMessage(
                id = "sys-${UUID.randomUUID()}",
                role = MessageRole.SYSTEM,
                text = message,
                timestampMs = System.currentTimeMillis(),
                isError = true,
            )
            state.copy(
                turnState = TurnState.Error(message),
                pendingPermission = null,
                messages = (finished + systemNotice).toImmutableList(),
            )
        }
    }

    private fun mutateActiveAssistant(
        messages: ImmutableList<ChatMessage>,
        preferredId: String,
        transform: (ChatMessage) -> ChatMessage,
    ): ImmutableList<ChatMessage> {
        val mutable = messages.toMutableList()
        val lastIdx = mutable.indexOfLast { it.role == MessageRole.ASSISTANT && it.isStreaming }
        if (lastIdx >= 0) {
            mutable[lastIdx] = transform(mutable[lastIdx])
            return mutable.toImmutableList()
        }
        val byIdIdx = if (preferredId.isNotBlank()) mutable.indexOfLast { it.id == preferredId } else -1
        if (byIdIdx >= 0) {
            mutable[byIdIdx] = transform(mutable[byIdIdx])
            return mutable.toImmutableList()
        }
        val created = transform(
            ChatMessage(
                id = preferredId.ifBlank { "asst-${UUID.randomUUID()}" },
                role = MessageRole.ASSISTANT,
                timestampMs = System.currentTimeMillis(),
                isStreaming = true,
            ),
        )
        mutable.add(created)
        return mutable.toImmutableList()
    }

    private fun finishStreamingMessage(messages: ImmutableList<ChatMessage>): ImmutableList<ChatMessage> {
        if (messages.none { it.isStreaming }) return messages
        return messages.map { msg ->
            if (msg.isStreaming) {
                msg.copy(isStreaming = false, isThoughtComplete = true)
            } else {
                msg
            }
        }.toImmutableList()
    }

    private fun upsertToolCall(
        existing: ImmutableList<ToolCallItem>,
        incoming: ToolCallItem,
    ): ImmutableList<ToolCallItem> {
        val idx = existing.indexOfFirst { it.callId == incoming.callId && incoming.callId.isNotBlank() }
        return if (idx >= 0) {
            existing.toMutableList().apply { set(idx, incoming) }.toImmutableList()
        } else {
            (existing + incoming).toImmutableList()
        }
    }

    private fun mergeSlashCommands(
        incoming: ImmutableList<SlashCommand>,
        defaults: ImmutableList<SlashCommand> = DEFAULT_SLASH_COMMANDS,
    ): ImmutableList<SlashCommand> {
        if (incoming.isEmpty()) return defaults
        val merged = LinkedHashMap<String, SlashCommand>()
        for (cmd in incoming) {
            val cleanName = cmd.name.trim().trimStart('/')
            val key = cleanName.lowercase()
            if (key.isNotEmpty() && !merged.containsKey(key)) {
                merged[key] = cmd.copy(name = cleanName)
            }
        }
        for (cmd in defaults) {
            val cleanName = cmd.name.trim().trimStart('/')
            val key = cleanName.lowercase()
            if (key.isNotEmpty() && !merged.containsKey(key)) {
                merged[key] = cmd
            }
        }
        return merged.values.toImmutableList()
    }

    private fun resolveModelId(
        candidateId: String,
        effort: EffortLevel,
        models: ImmutableList<ModelInfo>,
        fallback: String,
    ): String {
        val trimmed = candidateId.trim()
        if (trimmed.isEmpty()) return fallback
        return findMatchingModelId(trimmed, effort, models) ?: trimmed
    }

    private fun findMatchingModelId(
        candidateId: String,
        effort: EffortLevel,
        models: ImmutableList<ModelInfo>,
    ): String? {
        val trimmed = candidateId.trim()
        if (trimmed.isEmpty() || models.isEmpty()) return null
        models.firstOrNull { it.id.equals(trimmed, ignoreCase = true) }?.let { return it.id }

        val withEffort = "$trimmed-${effort.wireValue}"
        models.firstOrNull { it.id.equals(withEffort, ignoreCase = true) }?.let { return it.id }

        models.firstOrNull {
            it.id.startsWith("$trimmed-", ignoreCase = true) && it.defaultEffort == effort
        }?.let { return it.id }

        models.firstOrNull {
            it.id.startsWith("$trimmed-", ignoreCase = true)
        }?.let { return it.id }

        return null
    }

    private fun stripEffortSuffix(modelId: String): String {
        return EFFORT_SUFFIX_REGEX.replace(modelId.trim(), "")
    }

    private fun decodeImageAttachment(context: Context, uri: Uri): ImageAttachment? {
        return runCatching {
            val resolver = context.contentResolver
            var displayName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "image"
            var rawSizeBytes = -1L

            runCatching {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            rawSizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }

            if (rawSizeBytes > MAX_IMAGE_RAW_BYTES) {
                return@runCatching null
            }

            // Read URI stream once so single-use clipboard/IME content pipes never fail on re-open.
            val rawBytes = resolver.openInputStream(uri)?.use { stream ->
                readCappedBytes(stream, MAX_IMAGE_RAW_BYTES)
            } ?: return@runCatching null
            if (rawBytes.isEmpty()) {
                return@runCatching null
            }

            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOptions)

            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                return@runCatching null
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(
                    width = boundsOptions.outWidth,
                    height = boundsOptions.outHeight,
                    maxDim = MAX_IMAGE_DIMENSION_PX,
                )
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }

            var bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
                ?: return@runCatching null

            val orientation = runCatching {
                ByteArrayInputStream(rawBytes).use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
            bitmap = applyExifOrientation(bitmap, orientation)

            val maxDim = max(bitmap.width, bitmap.height)
            if (maxDim > MAX_IMAGE_DIMENSION_PX) {
                val scale = MAX_IMAGE_DIMENSION_PX.toFloat() / maxDim.toFloat()
                val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
                if (scaled !== bitmap) {
                    bitmap.recycle()
                }
                bitmap = scaled
            }

            val finalWidth = bitmap.width
            val finalHeight = bitmap.height
            var encodedBytes = ByteArray(0)
            for (quality in intArrayOf(IMAGE_JPEG_QUALITY, 68, 52)) {
                encodedBytes = ByteArrayOutputStream().use { baos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    baos.toByteArray()
                }
                if (encodedBytes.size <= MAX_IMAGE_ENCODED_BYTES) break
            }
            bitmap.recycle()

            if (encodedBytes.isEmpty() || encodedBytes.size > MAX_IMAGE_ENCODED_BYTES) {
                return@runCatching null
            }

            ImageAttachment(
                id = "att-${UUID.randomUUID()}",
                displayName = displayName,
                mimeType = "image/jpeg",
                base64Data = Base64.encodeToString(encodedBytes, Base64.NO_WRAP),
                widthPx = finalWidth,
                heightPx = finalHeight,
                sizeBytes = encodedBytes.size,
            )
        }.getOrNull()
    }

    private fun readCappedBytes(stream: java.io.InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sampleSize = 1
        while (width / (sampleSize * 2) >= maxDim || height / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2
        }
        return sampleSize.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) {
                bitmap.recycle()
            }
            rotated
        }.getOrDefault(bitmap)
    }

    private fun capStoredToolOutput(raw: String): String {
        if (raw.length <= MAX_STORED_TOOL_OUTPUT_CHARS) return raw
        val omitted = raw.length - MAX_STORED_TOOL_OUTPUT_CHARS
        return raw.take(MAX_STORED_TOOL_OUTPUT_CHARS) + "\n...[truncated $omitted chars]"
    }

    companion object {
        private const val PREFS_NAME = "agx_prefs"
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_REDUCED_MOTION = "reduced_motion"
        private const val KEY_WALLPAPER_OPACITY = "wallpaper_opacity"
        private const val KEY_BRIDGE_TOKEN = "bridge_token"
        private const val KEY_SELECTED_MODEL_ID = "selected_model_id"
        private const val KEY_SELECTED_EFFORT = "selected_effort"
        private const val KEY_ACTIVE_SESSION_ID = "active_session_id"
        private const val MAX_STORED_TOOL_OUTPUT_CHARS = 24_000
        private const val MAX_PENDING_ATTACHMENTS = 5
        private const val MAX_IMAGE_DIMENSION_PX = 1280
        private const val IMAGE_JPEG_QUALITY = 80
        private const val MAX_IMAGE_RAW_BYTES = 48L * 1024L * 1024L
        private const val MAX_IMAGE_ENCODED_BYTES = 950 * 1024
        private const val DELTA_BATCH_WINDOW_MS = 28L
        private val EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|max)$", RegexOption.IGNORE_CASE)
    }
}
