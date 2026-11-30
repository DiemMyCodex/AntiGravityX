package dev.antigravityx.viewmodel

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.antigravityx.data.BridgeClient
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ChatFontStyle
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.OverviewStatsDto
import dev.antigravityx.model.PermissionDecision
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.model.TurnState
import dev.antigravityx.runtime.AgxPaths
import dev.antigravityx.runtime.AgxRuntimeClient
import dev.antigravityx.runtime.DaemonState
import dev.antigravityx.runtime.RootfsInstaller
import dev.antigravityx.runtime.RuntimeInstallState
import dev.antigravityx.runtime.SessionCacheStore
import dev.antigravityx.ui.screens.StatsRange
import dev.antigravityx.ui.screens.clearAttachmentBitmapCache
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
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
import java.util.UUID

class AgxViewModel(
    application: Application,
) : AndroidViewModel(application) {

    internal val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val initialToken = prefs.getString(KEY_BRIDGE_TOKEN, "").orEmpty().trim()
    private val initialPreset = runCatching {
        ThemePreset.valueOf(prefs.getString(KEY_THEME_PRESET, ThemePreset.CrystalLight.name).orEmpty())
    }.getOrDefault(ThemePreset.CrystalLight)
    private val initialChatFontStyle = runCatching {
        ChatFontStyle.valueOf(prefs.getString(KEY_CHAT_FONT_STYLE, ChatFontStyle.ClaudeSerif.name).orEmpty())
    }.getOrDefault(ChatFontStyle.ClaudeSerif)
    private val initialTranslateThinkingToVi = prefs.getBoolean(KEY_TRANSLATE_THINKING_VI, true)
    private val initialReducedMotion = prefs.getBoolean(KEY_REDUCED_MOTION, false)
    private val initialWallpaperOpacity = prefs.getFloat(KEY_WALLPAPER_OPACITY, 1f).coerceIn(0f, 1f)
    private val initialSelectedModelId = prefs.getString(KEY_SELECTED_MODEL_ID, "").orEmpty().trim()
    private val initialSelectedEffort = EffortLevel.fromWireValue(prefs.getString(KEY_SELECTED_EFFORT, null))
    private val initialCachedModels: ImmutableList<ModelInfo> = runCatching {
        prefs.getString(KEY_CACHED_MODELS_JSON, null)
            ?.takeIf { it.isNotBlank() }
            ?.let(BridgeProtocol::parseModels)
    }.getOrNull() ?: persistentListOf()
    private val initialSelectedStatsRange = runCatching {
        StatsRange.valueOf(prefs.getString(KEY_SELECTED_STATS_RANGE, StatsRange.DAYS_30.name).orEmpty())
    }.getOrDefault(StatsRange.DAYS_30)
    private val initialCachedOverviewStats: OverviewStats = runCatching {
        prefs.getString(KEY_CACHED_OVERVIEW_STATS_JSON, null)
            ?.takeIf { it.isNotBlank() }
            ?.let(BridgeProtocol::parseStats)
    }.getOrNull() ?: OverviewStats()
    private val initialActiveSessionId = prefs.getString(KEY_ACTIVE_SESSION_ID, "").orEmpty().trim()

    init {
        AgxRuntimeClient.attach(application)
    }

    internal val bridgeClient = BridgeClient(
        token = initialToken,
        port = AgxRuntimeClient.activePort.value,
    )

    internal val _uiState = MutableStateFlow(
        AgxUiState(
            activeBridgePort = AgxRuntimeClient.activePort.value,
            models = initialCachedModels,
            selectedModelId = initialSelectedModelId,
            selectedEffort = initialSelectedEffort,
            overviewStats = initialCachedOverviewStats,
            selectedStatsRange = initialSelectedStatsRange,
            themePreset = initialPreset,
            chatFontStyle = initialChatFontStyle,
            translateThinkingToVi = initialTranslateThinkingToVi,
            reducedMotionOverride = initialReducedMotion,
            wallpaperOpacity = initialWallpaperOpacity,
            hasBridgeToken = initialToken.isNotEmpty(),
            isSessionLoading = initialActiveSessionId.isNotBlank(),
        ),
    )
    val uiState: StateFlow<AgxUiState> = _uiState.asStateFlow()

    @Volatile
    internal var userLockedModel: Boolean = initialSelectedModelId.isNotBlank()

    @Volatile
    internal var lockedTargetEffort: EffortLevel? = if (initialSelectedModelId.isNotBlank()) initialSelectedEffort else null

    @Volatile
    internal var configLockExpiresAtMs: Long = if (initialSelectedModelId.isNotBlank()) {
        System.currentTimeMillis() + CONFIG_SYNC_LOCK_MS
    } else {
        0L
    }

    @Volatile
    private var isRefreshingModels: Boolean = false

    @Volatile
    internal var isManualOAuthPending: Boolean = false

    internal var wasAuthenticatedBeforeOAuth: Boolean = false

    @Volatile
    internal var hasBootstrapped: Boolean = false

    @Volatile
    internal var pendingRestoreSessionId: String? = initialActiveSessionId.ifBlank { null }

    @Volatile
    internal var pendingResumeSessionId: String? = null

    @Volatile
    internal var lastSessionHistoryFetchMs: Long = 0L

    @Volatile
    internal var lastAttachDispatchSessionId: String = ""

    @Volatile
    internal var lastAttachDispatchAtMs: Long = 0L

    @Volatile
    internal var isAwaitingNewSession: Boolean = false

    @Volatile
    internal var discardedSessionIdBeforeNew: String? = null

    private fun persistSelectedModel(modelId: String, effort: EffortLevel?) {
        prefs.edit().apply {
            putString(KEY_SELECTED_MODEL_ID, modelId.trim())
            if (effort != null) {
                putString(KEY_SELECTED_EFFORT, effort.wireValue)
            }
        }.apply()
    }

    private fun persistCachedModels(models: List<ModelInfo>) {
        if (models.isEmpty()) return
        runCatching { BridgeProtocol.encodeModels(models) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { encoded ->
                if (prefs.getString(KEY_CACHED_MODELS_JSON, null) != encoded) {
                    prefs.edit().putString(KEY_CACHED_MODELS_JSON, encoded).apply()
                }
            }
    }

    private fun persistCachedOverviewStats(stats: OverviewStats) {
        runCatching {
            val dto = OverviewStatsDto(
                conversations = stats.conversations,
                messages = stats.messages,
                totalTokens = stats.totalTokens,
                activeDays = stats.activeDays,
                cacheHitRate = stats.cacheHitRate,
                topModel = stats.topModel,
                heatmap = stats.heatmap.toList(),
                bookEquivalent = stats.bookEquivalent,
            )
            BridgeProtocol.json.encodeToString(OverviewStatsDto.serializer(), dto)
        }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { encoded ->
                if (prefs.getString(KEY_CACHED_OVERVIEW_STATS_JSON, null) != encoded) {
                    prefs.edit().putString(KEY_CACHED_OVERVIEW_STATS_JSON, encoded).apply()
                }
            }
    }

    private fun persistSelectedStatsRange(range: StatsRange) {
        if (prefs.getString(KEY_SELECTED_STATS_RANGE, null) != range.name) {
            prefs.edit().putString(KEY_SELECTED_STATS_RANGE, range.name).apply()
        }
    }

    internal fun persistActiveSessionId(sessionId: String?) {
        val cleaned = sessionId?.trim().orEmpty()
        prefs.edit().apply {
            if (cleaned.isEmpty()) remove(KEY_ACTIVE_SESSION_ID) else putString(KEY_ACTIVE_SESSION_ID, cleaned)
        }.apply()
    }

    internal val sessionSnapshots = mutableMapOf<String, SessionSnapshot>()
    internal val pendingThoughtBuffer = StringBuilder()
    internal val pendingTextBuffer = StringBuilder()
    internal var pendingDeltaSessionId: String = ""
    internal var pendingDeltaMessageId: String = ""
    private var deltaFlushJob: Job? = null
    internal val pendingQueuedPrompts = ArrayDeque<PendingQueuedPrompt>()
    internal var cancelRequestedForActiveTurn: Boolean = false
    internal var runtimeBootstrapJob: Job? = null
    internal var deferredQuotaJob: Job? = null
    internal var statsRefreshJob: Job? = null

    @Volatile
    private var lastAskSubmittedMessageId: String = ""

    @Volatile
    private var lastAskSubmittedAnswer: String = ""

    @Volatile
    private var lastAskSubmittedAtMs: Long = 0L

    internal fun saveActiveSessionSnapshot(state: AgxUiState = _uiState.value) {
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

    internal fun computeRunningSessionIds(state: AgxUiState): ImmutableList<String> =
        dev.antigravityx.viewmodel.computeRunningSessionIds(state, sessionSnapshots)

    internal fun updateBackgroundSession(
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
    internal var isAppInBackground: Boolean = false

    internal fun persistActiveSessionCache(state: AgxUiState = _uiState.value) {
        val sid = state.activeSessionId?.takeIf { it.isNotBlank() } ?: return
        if (state.messages.isEmpty()) return
        val app = getApplication<Application>()
        val title = state.sessionTitle
        val msgs = state.messages
        val usage = state.contextUsage
        viewModelScope.launch(Dispatchers.IO) {
            SessionCacheStore.write(
                context = app,
                sessionId = sid,
                title = title,
                messages = msgs,
                contextUsage = usage,
            )
        }
    }

    internal suspend fun attachSessionDeduped(
        sessionId: String,
        replay: Boolean,
        cwd: String?,
        modelId: String?,
        effort: EffortLevel?,
    ) {
        val now = System.currentTimeMillis()
        if (!replay && lastAttachDispatchSessionId == sessionId && now - lastAttachDispatchAtMs < 2_500L) {
            return
        }
        lastAttachDispatchSessionId = sessionId
        lastAttachDispatchAtMs = now
        if (replay) {
            bridgeClient.loadSession(
                sessionId = sessionId,
                cwd = cwd,
                modelId = modelId,
                effort = effort,
            )
        } else {
            bridgeClient.resumeSession(
                sessionId = sessionId,
                cwd = cwd,
                modelId = modelId,
                effort = effort,
            )
        }
    }

    internal suspend fun restoreSessionFast(
        sessionId: String,
        cwd: String?,
        modelId: String?,
        effort: EffortLevel?,
        preferResumeOnly: Boolean = false,
    ) {
        if (preferResumeOnly) {
            attachSessionDeduped(
                sessionId = sessionId,
                replay = false,
                cwd = cwd,
                modelId = modelId,
                effort = effort,
            )
            return
        }
        val history = bridgeClient.fetchSessionHistory(sessionId = sessionId, limit = 60).getOrNull()
        if (history != null && history.found && history.messages.isNotEmpty()) {
            lastSessionHistoryFetchMs = history.mtimeMs
            val app = getApplication<Application>()
            _uiState.update { state ->
                if (state.activeSessionId != null && state.activeSessionId != sessionId) {
                    state
                } else if (state.messages.isNotEmpty() && state.activeSessionId == sessionId) {
                    state.copy(isSessionLoading = false)
                } else {
                    val matchedTitle = state.sessions.firstOrNull { it.sessionId == sessionId }?.title
                        ?.takeIf { it.isNotBlank() } ?: state.sessionTitle
                    val next = state.copy(
                        activeSessionId = sessionId,
                        sessionTitle = matchedTitle,
                        messages = history.messages,
                        contextUsage = mergeContextUsage(state.contextUsage, history.usage),
                        isSessionLoading = false,
                    )
                    saveActiveSessionSnapshot(next)
                    next
                }
            }
            viewModelScope.launch(Dispatchers.IO) {
                SessionCacheStore.write(
                    context = app,
                    sessionId = sessionId,
                    title = _uiState.value.sessionTitle,
                    messages = history.messages,
                    contextUsage = _uiState.value.contextUsage,
                )
            }
            bridgeClient.resumeSession(
                sessionId = sessionId,
                cwd = cwd,
                modelId = modelId,
                effort = effort,
            )
            return
        }
        bridgeClient.loadSession(
            sessionId = sessionId,
            cwd = cwd,
            modelId = modelId,
            effort = effort,
        )
    }

    init {
        if (initialActiveSessionId.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                val cached = SessionCacheStore.read(getApplication(), initialActiveSessionId)
                if (cached != null && cached.messages.isNotEmpty()) {
                    lastSessionHistoryFetchMs = cached.updatedAtMs
                    pendingRestoreSessionId = null
                    pendingResumeSessionId = initialActiveSessionId
                    _uiState.update { state ->
                        if (!state.activeSessionId.isNullOrBlank() && state.activeSessionId != initialActiveSessionId) {
                            state
                        } else {
                            val next = state.copy(
                                activeSessionId = initialActiveSessionId,
                                sessionTitle = cached.title.ifBlank { state.sessionTitle },
                                messages = cached.messages,
                                contextUsage = mergeContextUsage(state.contextUsage, cached.contextUsage),
                                isSessionLoading = false,
                            )
                            saveActiveSessionSnapshot(next)
                            next
                        }
                    }
                }
            }
        }
        observeRuntimeState()
        observeBridgeConnection()
        observeBridgeEvents()
        observeTurnPowerHint()
    }


    private fun observeRuntimeState() {
        viewModelScope.launch {
            RootfsInstaller.installState.collect { install ->
                val localBundle = if (install is RuntimeInstallState.NeedsSetup || install is RuntimeInstallState.Error) {
                    withContext(Dispatchers.IO) { RootfsInstaller.hasLocalImportBundle() }
                } else {
                    _uiState.value.hasLocalImportBundle
                }
                _uiState.update { state ->
                    state.copy(
                        runtimeInstallState = install,
                        hasLocalImportBundle = localBundle,
                    )
                }
            }
        }
        viewModelScope.launch {
            AgxRuntimeClient.wakeLockHeld.collect { held ->
                _uiState.update { it.copy(holdWakeLock = held) }
            }
        }
        viewModelScope.launch {
            AgxRuntimeClient.daemonState.collect { daemon ->
                var shouldDisconnect = false
                var shouldReconnectWs = false
                val bootstrapActive = runtimeBootstrapJob?.isActive == true
                _uiState.update { state ->
                    val canSurfaceRuntimeError =
                        state.connectionState is ConnectionState.StartingRuntime ||
                            state.connectionState is ConnectionState.Connecting ||
                            (state.connectionState is ConnectionState.Error && state.connectionState.code == "ws_failure")
                    var nextConnection = when {
                        daemon is DaemonState.Error && canSurfaceRuntimeError -> {
                            shouldDisconnect = true
                            ConnectionState.Error(code = "runtime_error", message = daemon.message)
                        }
                        daemon is DaemonState.Stopped && state.connectionState is ConnectionState.StartingRuntime ->
                            ConnectionState.Disconnected
                        else -> state.connectionState
                    }
                    if (daemon is DaemonState.Running &&
                        (nextConnection is ConnectionState.Disconnected ||
                            (!bootstrapActive && nextConnection is ConnectionState.StartingRuntime) ||
                            (nextConnection is ConnectionState.Error && nextConnection.code != "unauthorized"))
                    ) {
                        shouldReconnectWs = true
                        if (nextConnection is ConnectionState.StartingRuntime) {
                            nextConnection = ConnectionState.Connecting
                        }
                    }
                    state.copy(
                        daemonState = daemon,
                        connectionState = nextConnection,
                    )
                }
                if (shouldDisconnect) {
                    bridgeClient.disconnect()
                } else if (shouldReconnectWs && bridgeClient.connectionState.value !is ConnectionState.Ready) {
                    val livePort = AgxRuntimeClient.activePort.value
                    bridgeClient.updatePort(livePort)
                    _uiState.update { state ->
                        if (state.activeBridgePort == livePort) state else state.copy(activeBridgePort = livePort)
                    }
                    bridgeClient.connectWebSocket()
                }
            }
        }
        viewModelScope.launch {
            AgxRuntimeClient.activePort.collect { port ->
                bridgeClient.updatePort(port)
                _uiState.update { state ->
                    if (state.activeBridgePort == port) state else state.copy(activeBridgePort = port)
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
                    AgxRuntimeClient.setTurnActive(getApplication(), active)
                }
        }
    }

    fun updateComposerText(text: String) {
        _uiState.update { it.copy(composerText = text) }
    }

    fun attachImagesFromUris(context: Context, uris: List<Uri>) = performAttachImagesFromUris(context, uris)

    fun attachImageFromClipboard(context: Context): Boolean = performAttachImageFromClipboard(context)

    fun removePendingAttachment(attachmentId: String) {
        _uiState.update { state ->
            state.copy(
                pendingAttachments = state.pendingAttachments.filterNot { it.id == attachmentId }.toImmutableList(),
            )
        }
    }

    fun clearPendingAttachments() {
        _uiState.update { it.copy(pendingAttachments = persistentListOf()) }
    }

    fun sendPrompt() = performSendPrompt()

    internal fun dispatchPromptInternal(
        prompt: String,
        attachments: ImmutableList<ImageAttachment> = persistentListOf(),
        clearComposer: Boolean = true,
        appendUserMessage: Boolean = true,
    ) = performDispatchPromptInternal(prompt, attachments, clearComposer, appendUserMessage)

    fun cancelTurn() {
        pendingQueuedPrompts.clear()
        flushPendingDeltas()
        val sessionId = _uiState.value.activeSessionId
        viewModelScope.launch {
            bridgeClient.cancelTurn(sessionId = sessionId)
            _uiState.update { state ->
                val updatedMessages = finishStreamingMessage(state.messages, cancelled = true)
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
        val initialEffort = model.defaultEffortOrNull ?: _uiState.value.selectedEffort
        selectModelInternal(model = model, effort = initialEffort)
    }

    fun selectModelWithEffort(model: ModelInfo, effort: EffortLevel) {
        selectModelInternal(model = model, effort = effort)
    }

    private fun selectModelInternal(model: ModelInfo, effort: EffortLevel?) {
        val currentModels = _uiState.value.models
        val outgoingEffort = resolveOutgoingEffort(
            model = model,
            modelId = model.id,
            requestedEffort = effort ?: _uiState.value.selectedEffort,
            models = currentModels,
        )
        userLockedModel = true
        lockedTargetEffort = outgoingEffort
        configLockExpiresAtMs = System.currentTimeMillis() + CONFIG_SYNC_LOCK_MS
        persistSelectedModel(modelId = model.id, effort = outgoingEffort)
        _uiState.update {
            it.copy(
                selectedModelId = model.id,
                selectedEffort = outgoingEffort ?: it.selectedEffort,
            )
        }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = model.id,
                effort = outgoingEffort,
            )
        }
    }

    fun selectEffort(effort: EffortLevel) {
        val currentState = _uiState.value
        val targetModelId = currentState.selectedModel?.id
            ?: currentState.selectedModelId.takeIf { it.isNotBlank() }
        val resolvedTargetId = targetModelId?.let { id ->
            val base = stripEffortSuffix(id)
            if (base.isNotBlank()) {
                findMatchingModelId(
                    candidateId = base,
                    effort = effort,
                    models = currentState.models,
                ) ?: id
            } else {
                id
            }
        }
        lockedTargetEffort = effort
        configLockExpiresAtMs = System.currentTimeMillis() + CONFIG_SYNC_LOCK_MS
        if (!resolvedTargetId.isNullOrBlank()) {
            userLockedModel = true
            persistSelectedModel(modelId = resolvedTargetId, effort = effort)
        } else {
            prefs.edit().putString(KEY_SELECTED_EFFORT, effort.wireValue).apply()
        }
        _uiState.update {
            it.copy(
                selectedModelId = resolvedTargetId ?: it.selectedModelId,
                selectedEffort = effort,
            )
        }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = resolvedTargetId,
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

    fun selectOrchestratorPreset(preset: ModelInfo, planner: String, executor: String) {
        val cleanPlanner = planner.trim()
        val cleanExecutor = executor.trim()
        val current = _uiState.value.orchestratorConfig
        val nextConfig = OrchestratorConfig(
            planner = cleanPlanner.ifEmpty { current.planner },
            executor = cleanExecutor.ifEmpty { current.executor },
        )
        userLockedModel = true
        lockedTargetEffort = null
        configLockExpiresAtMs = System.currentTimeMillis() + CONFIG_SYNC_LOCK_MS
        persistSelectedModel(modelId = preset.id, effort = null)
        _uiState.update {
            it.copy(
                selectedModelId = preset.id,
                orchestratorConfig = nextConfig,
            )
        }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = preset.id,
                effort = null,
                mode = null,
                orchestrator = nextConfig,
            )
        }
    }

    fun updateOrchestratorConfig(planner: String, executor: String) =
        updateOrchestratorConfig(planner = planner, executor = executor, targetModelId = null)

    fun updateOrchestratorConfig(planner: String, executor: String, targetModelId: String?) {
        val cleanPlanner = planner.trim()
        val cleanExecutor = executor.trim()
        val cleanTargetModelId = targetModelId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPlanner.isEmpty() && cleanExecutor.isEmpty() && cleanTargetModelId == null) return
        val nextConfig = OrchestratorConfig(
            planner = cleanPlanner.ifEmpty { _uiState.value.orchestratorConfig.planner },
            executor = cleanExecutor.ifEmpty { _uiState.value.orchestratorConfig.executor },
        )
        configLockExpiresAtMs = System.currentTimeMillis() + CONFIG_SYNC_LOCK_MS
        if (cleanTargetModelId != null) {
            userLockedModel = true
            lockedTargetEffort = null
            persistSelectedModel(modelId = cleanTargetModelId, effort = null)
        }
        _uiState.update {
            it.copy(
                orchestratorConfig = nextConfig,
                selectedModelId = cleanTargetModelId ?: it.selectedModelId,
            )
        }
        val currentState = _uiState.value
        val activeModel = currentState.selectedModel
        val effectiveModelId = cleanTargetModelId
            ?: activeModel?.id
            ?: currentState.selectedModelId.takeIf { it.isNotBlank() }
        val outgoingEffort = resolveOutgoingEffort(
            model = activeModel,
            modelId = effectiveModelId,
            requestedEffort = currentState.selectedEffort,
            models = currentState.models,
        )
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = currentState.activeSessionId,
                modelId = effectiveModelId,
                effort = outgoingEffort,
                mode = null,
                orchestrator = nextConfig,
            )
        }
    }


    fun newConversation() = performNewConversation()

    fun selectSession(session: SessionSummary) = performSelectSession(session)

    fun resumeSession(session: SessionSummary) = performResumeSession(session)

    fun renameSession(session: SessionSummary, newTitle: String) = performRenameSession(session, newTitle)

    fun deleteSession(session: SessionSummary) = performDeleteSession(session)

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


    fun bootstrapRuntime(context: Context) = performBootstrapRuntime(context)

    fun onResumeCheck(context: Context) = performOnResumeCheck(context)

    fun onAppForegrounded(context: Context) {
        isAppInBackground = false
        onResumeCheck(context)
    }

    fun onAppBackgrounded() {
        isAppInBackground = true
        persistActiveSessionCache()
        releaseBackgroundCaches(keepMaxInactive = 0)
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            releaseBackgroundCaches(keepMaxInactive = 0)
        }
    }

    private fun releaseBackgroundCaches(keepMaxInactive: Int = 0) {
        clearAttachmentBitmapCache()
        trimInactiveSnapshots(keepMaxInactive = keepMaxInactive)
    }

    internal fun trimInactiveSnapshots(keepMaxInactive: Int) {
        val activeSid = _uiState.value.activeSessionId
        val removable = sessionSnapshots.entries
            .filter { (sid, snap) -> sid != activeSid && !snap.turnState.isActive }
            .map { it.key }
        val excess = removable.size - keepMaxInactive.coerceAtLeast(0)
        if (excess > 0) {
            for (sid in removable.take(excess)) {
                sessionSnapshots.remove(sid)
            }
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

    fun setHoldWakeLock(context: Context, enabled: Boolean) = performSetHoldWakeLock(context, enabled)

    fun requestBatteryUnrestricted(context: Context) = performRequestBatteryUnrestricted(context)

    fun openAutostartSettings(context: Context) = performOpenAutostartSettings(context)

    fun openBatteryProtectionSettings(context: Context) = performOpenBatteryProtectionSettings(context)

    fun installFromLocalBundle(context: Context) = performInstallFromLocalBundle(context)

    fun installFromUri(context: Context, uri: Uri) = performInstallFromUri(context, uri)

    fun downloadCleanRootfs(context: Context) = performDownloadCleanRootfs(context)

    fun startEmbeddedRuntime(context: Context) = performStartEmbeddedRuntime(context)

    fun restartEmbeddedRuntime(context: Context) = performRestartEmbeddedRuntime(context)

    fun stopEmbeddedRuntime(context: Context) = performStopEmbeddedRuntime(context)

    fun syncAccountAndQuota() = performSyncAccountAndQuota()

    fun signInWithGoogle(context: Context, urlOverride: String? = null) =
        performSignInWithGoogle(context, urlOverride)

    fun cancelManualOAuth() = performCancelManualOAuth()

    fun submitOAuthCode(rawCode: String) = performSubmitOAuthCode(rawCode)

    fun retryConnection() {
        bootstrapBridge(connectImmediately = AgxRuntimeClient.daemonState.value is DaemonState.Running)
    }

    fun selectStatsRange(range: StatsRange) {
        persistSelectedStatsRange(range)
        _uiState.update { it.copy(selectedStatsRange = range) }
        statsRefreshJob?.cancel()
        statsRefreshJob = viewModelScope.launch {
            refreshStatsInternal(range)
        }
    }

    fun setThemePreset(preset: ThemePreset) {
        prefs.edit().putString(KEY_THEME_PRESET, preset.name).apply()
        _uiState.update { it.copy(themePreset = preset) }
    }

    fun setChatFontStyle(style: ChatFontStyle) {
        prefs.edit().putString(KEY_CHAT_FONT_STYLE, style.name).apply()
        _uiState.update { it.copy(chatFontStyle = style) }
    }

    fun setTranslateThinkingToVi(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TRANSLATE_THINKING_VI, enabled).apply()
        _uiState.update { it.copy(translateThinkingToVi = enabled) }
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

    fun readRuntimeLogTail(context: Context): String =
        AgxRuntimeClient.readRecentLogTail(context)

    fun checkCliUpdate() = performCheckCliUpdate()

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun refreshQuota(forceRefresh: Boolean = false) {
        deferredQuotaJob?.cancel()
        deferredQuotaJob = null
        viewModelScope.launch {
            refreshQuotaInternal(forceRefresh = forceRefresh)
        }
    }

    internal fun scheduleDeferredQuotaRefresh(delayMs: Long = 1_800L) {
        if (deferredQuotaJob?.isActive == true) return
        deferredQuotaJob = viewModelScope.launch {
            delay(delayMs)
            val state = _uiState.value
            if (state.connectionState is ConnectionState.Ready &&
                state.quotaBuckets.isEmpty() &&
                !state.isQuotaLoading
            ) {
                refreshQuotaInternal(forceRefresh = false)
            }
        }
    }

    fun refreshSwarm(sessionId: String? = _uiState.value.activeSessionId) {
        val sid = sessionId?.trim().orEmpty()
        if (sid.isEmpty()) return
        viewModelScope.launch {
            refreshSwarmInternal(sid)
        }
    }

    internal suspend fun refreshSwarmInternal(sessionId: String? = _uiState.value.activeSessionId) {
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
            performEnqueuePromptDuringActiveTurn(
                prompt = cleaned,
                attachments = persistentListOf(),
                clearComposer = false,
                interruptActiveTurn = current.swarmSnapshot?.active == true,
            )
            return
        }
        dispatchPromptInternal(
            prompt = cleaned,
            clearComposer = false,
            appendUserMessage = true,
        )
    }

    fun submitAskQuestionAnswer(messageId: String, answerText: String) {
        val cleaned = answerText.trim()
        if (cleaned.isEmpty()) return
        val current = _uiState.value
        if (messageId.isNotBlank() && messageId in current.answeredAskMessageIds) return
        val nowMs = System.currentTimeMillis()
        if (lastAskSubmittedMessageId == messageId && messageId.isNotBlank()) return
        if (lastAskSubmittedAnswer == cleaned && (nowMs - lastAskSubmittedAtMs) < 1_500L) return
        lastAskSubmittedMessageId = messageId
        lastAskSubmittedAnswer = cleaned
        lastAskSubmittedAtMs = nowMs

        if (messageId.isNotBlank()) {
            _uiState.update { state ->
                state.copy(answeredAskMessageIds = (state.answeredAskMessageIds + messageId).toImmutableSet())
            }
        }

        val updatedState = _uiState.value
        if (updatedState.turnState.isActive) {
            if (pendingQueuedPrompts.lastOrNull()?.prompt == cleaned) return
            performEnqueuePromptDuringActiveTurn(
                prompt = cleaned,
                attachments = persistentListOf(),
                clearComposer = false,
                interruptActiveTurn = updatedState.swarmSnapshot?.active == true,
            )
            return
        }
        dispatchPromptInternal(
            prompt = cleaned,
            clearComposer = false,
            appendUserMessage = true,
        )
    }

    internal fun handleUsageSlashCommand() {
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


    override fun onCleared() {
        AgxRuntimeClient.detach()
        bridgeClient.close()
        super.onCleared()
    }

    internal fun bootstrapBridge(
        prefetchedHealth: HealthStatus? = null,
        connectImmediately: Boolean = false,
    ) {
        viewModelScope.launch {
            if (bridgeClient.connectionState.value !is ConnectionState.Ready) {
                _uiState.update { it.copy(connectionState = ConnectionState.Connecting) }
            }
            if (prefetchedHealth != null) {
                applyHealthAuthCheck(prefetchedHealth)
                bridgeClient.connectWebSocket()
                return@launch
            }
            if (connectImmediately) {
                launch { refreshModelsInternal() }
                bridgeClient.connectWebSocket()
                val health = bridgeClient.fetchHealth().getOrNull()
                if (health != null) {
                    applyHealthAuthCheck(health)
                }
                return@launch
            }
            val health = bridgeClient.fetchHealth().getOrNull()
            if (health != null) {
                applyHealthAuthCheck(health)
            }
            bridgeClient.connectWebSocket()
        }
    }

    private suspend fun applyHealthAuthCheck(health: HealthStatus) {
        _uiState.update { it.copy(healthStatus = health) }
        if (!health.authenticated) {
            val authUrl = bridgeClient.startOAuthLogin().getOrNull()?.url.orEmpty()
            _uiState.update {
                it.copy(connectionState = ConnectionState.AuthRequired(authUrl))
            }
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
                    val resumeSid = pendingResumeSessionId
                    val hasPendingSession = !resumeSid.isNullOrBlank() ||
                        (!restoreSid.isNullOrBlank() && currentState.activeSessionId.isNullOrBlank())
                    val lockedModel = if (userLockedModel) {
                        currentState.selectedModel?.id ?: currentState.selectedModelId.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                    val lockedEffort = if (userLockedModel) {
                        resolveOutgoingEffort(
                            model = currentState.selectedModel,
                            modelId = lockedModel,
                            requestedEffort = currentState.selectedEffort,
                            models = currentState.models,
                        )
                    } else {
                        null
                    }
                    if (!resumeSid.isNullOrBlank()) {
                        pendingResumeSessionId = null
                        launch {
                            restoreSessionFast(
                                sessionId = resumeSid,
                                cwd = currentState.workspaceCwd.takeIf { it.isNotBlank() },
                                modelId = lockedModel,
                                effort = lockedEffort,
                                preferResumeOnly = true,
                            )
                        }
                    } else if (!restoreSid.isNullOrBlank() && currentState.activeSessionId.isNullOrBlank()) {
                        pendingRestoreSessionId = null
                        _uiState.update { it.copy(isSessionLoading = true) }
                        launch {
                            restoreSessionFast(
                                sessionId = restoreSid,
                                cwd = currentState.workspaceCwd.takeIf { it.isNotBlank() },
                                modelId = lockedModel,
                                effort = lockedEffort,
                                preferResumeOnly = false,
                            )
                        }
                    }
                    launch {
                        if (hasPendingSession) {
                            delay(900L)
                        }
                        bridgeClient.listSessions(cwd = _uiState.value.workspaceCwd.takeIf { it.isNotBlank() })
                    }
                    launch {
                        if (hasPendingSession && _uiState.value.models.isNotEmpty()) {
                            delay(1_100L)
                        }
                        refreshModelsInternal()
                    }
                    if (!hasPendingSession && currentState.activeSessionId.isNullOrBlank()) {
                        statsRefreshJob?.cancel()
                        statsRefreshJob = launch { refreshStatsInternal(currentState.selectedStatsRange) }
                    }
                    if (currentState.quotaBuckets.isEmpty() && !currentState.isQuotaLoading) {
                        scheduleDeferredQuotaRefresh(if (hasPendingSession) 2_600L else 1_800L)
                    }
                    if (!hasPendingSession && userLockedModel && currentState.selectedModelId.isNotBlank() && !currentState.turnState.isActive) {
                        val outgoingEffort = resolveOutgoingEffort(
                            model = currentState.selectedModel,
                            modelId = currentState.selectedModelId,
                            requestedEffort = currentState.selectedEffort,
                            models = currentState.models,
                        )
                        lockedTargetEffort = outgoingEffort
                        configLockExpiresAtMs = System.currentTimeMillis() + CONFIG_SYNC_LOCK_MS
                        launch {
                            bridgeClient.updateSessionConfig(
                                sessionId = currentState.activeSessionId,
                                modelId = currentState.selectedModelId,
                                effort = outgoingEffort,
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
                reduceBridgeEventImpl(event)
            }
        }
    }

    internal fun applyFetchedModels(fetchedModels: ImmutableList<ModelInfo>) {
        if (fetchedModels.isEmpty()) return
        persistCachedModels(fetchedModels)
        _uiState.update { state ->
            val matchedId = findMatchingModelId(
                candidateId = state.selectedModelId,
                effort = state.selectedEffort,
                models = fetchedModels,
            )
            val activeId = matchedId ?: fetchedModels.firstOrNull()?.id.orEmpty()
            if (state.models == fetchedModels && state.selectedModelId == activeId) {
                state
            } else {
                state.copy(
                    models = fetchedModels,
                    selectedModelId = activeId,
                )
            }
        }
    }

    internal suspend fun refreshModelsInternal() {
        if (isRefreshingModels) return
        isRefreshingModels = true
        try {
            val result = bridgeClient.fetchModels()
            result.onSuccess { fetchedModels ->
                applyFetchedModels(fetchedModels)
            }
        } finally {
            isRefreshingModels = false
        }
    }

    internal suspend fun refreshStatsInternal(range: StatsRange) {
        _uiState.update { it.copy(isStatsLoading = true) }
        val retryDelaysMs = longArrayOf(800L, 1_800L)
        var attempt = 0
        while (true) {
            val result = bridgeClient.fetchStats(days = range.days)
            val stats = result.getOrNull()
            if (stats != null) {
                if (_uiState.value.selectedStatsRange == range) {
                    _uiState.update { it.copy(overviewStats = stats, isStatsLoading = false) }
                    persistCachedOverviewStats(stats)
                } else {
                    _uiState.update { it.copy(isStatsLoading = false) }
                }
                return
            }
            val current = _uiState.value
            val canRetry = attempt < retryDelaysMs.size &&
                current.connectionState is ConnectionState.Ready &&
                current.selectedStatsRange == range
            if (!canRetry) {
                _uiState.update { it.copy(isStatsLoading = false) }
                return
            }
            delay(retryDelaysMs[attempt])
            attempt += 1
        }
    }

    internal suspend fun refreshQuotaInternal(forceRefresh: Boolean = false): List<QuotaBucket>? {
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

    internal fun discardPendingDeltas() {
        deltaFlushJob?.cancel()
        deltaFlushJob = null
        pendingThoughtBuffer.setLength(0)
        pendingTextBuffer.setLength(0)
        pendingDeltaSessionId = ""
        pendingDeltaMessageId = ""
    }

    internal fun scheduleDeltaFlush() {
        if (deltaFlushJob?.isActive == true) return
        deltaFlushJob = viewModelScope.launch {
            delay(DELTA_BATCH_WINDOW_MS)
            flushPendingDeltas()
        }
    }

    internal fun flushPendingDeltas() {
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

        val currentSnapshot = _uiState.value
        if (shouldIgnoreUnboundSessionEvent(
                eventSessionId = sessionId,
                activeSessionId = currentSnapshot.activeSessionId,
                isAwaitingNewSession = isAwaitingNewSession,
                turnState = currentSnapshot.turnState,
            )
        ) {
            return
        }
        val isBackground = shouldRouteToBackgroundSession(
            eventSessionId = sessionId,
            activeSessionId = currentSnapshot.activeSessionId,
            isAwaitingNewSession = isAwaitingNewSession,
            discardedSessionId = discardedSessionIdBeforeNew,
            knownSessionIds = sessionSnapshots.keys,
            sessions = currentSnapshot.sessions,
        )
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

        if (sessionId.isNotBlank() && isAwaitingNewSession) {
            isAwaitingNewSession = false
            discardedSessionIdBeforeNew = null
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
                isSessionLoading = false,
            )
            saveActiveSessionSnapshot(next)
            next.copy(runningSessionIds = computeRunningSessionIds(next))
        }
    }

}
