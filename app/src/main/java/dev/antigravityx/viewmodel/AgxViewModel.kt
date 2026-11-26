package dev.antigravityx.viewmodel

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.antigravityx.data.BridgeClient
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.data.OAuthTabHelper
import dev.antigravityx.data.TermuxLauncher
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.PermissionDecision
import dev.antigravityx.model.PermissionRequest
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.TurnState
import dev.antigravityx.model.UnknownEventRecord
import dev.antigravityx.ui.components.DEFAULT_SLASH_COMMANDS
import dev.antigravityx.ui.screens.StatsRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

@Immutable
data class AgxUiState(
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val turnState: TurnState = TurnState.Idle,
    val healthStatus: HealthStatus? = null,
    val models: ImmutableList<ModelInfo> = persistentListOf(),
    val selectedModelId: String = "",
    val selectedEffort: EffortLevel = EffortLevel.MEDIUM,
    val agentMode: AgentMode = AgentMode.DEFAULT,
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
) {
    val selectedModel: ModelInfo?
        get() = models.firstOrNull { it.id == selectedModelId } ?: models.firstOrNull()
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

    private val bridgeClient = BridgeClient(token = initialToken)

    private val _uiState = MutableStateFlow(
        AgxUiState(
            themePreset = initialPreset,
            reducedMotionOverride = initialReducedMotion,
            wallpaperOpacity = initialWallpaperOpacity,
            hasBridgeToken = initialToken.isNotEmpty(),
        ),
    )
    val uiState: StateFlow<AgxUiState> = _uiState.asStateFlow()

    init {
        observeBridgeConnection()
        observeBridgeEvents()
        bootstrapBridge()
    }

    fun updateComposerText(text: String) {
        _uiState.update { it.copy(composerText = text) }
    }

    fun sendPrompt() {
        val current = _uiState.value
        val prompt = current.composerText.trim()
        if (prompt.isEmpty() || current.turnState.isActive) return

        val lowerPrompt = prompt.lowercase()
        if (lowerPrompt == "/clear") {
            newConversation()
            return
        }
        if (lowerPrompt == "/status") {
            _uiState.update { it.copy(composerText = "") }
            checkCliUpdate()
            return
        }

        val now = System.currentTimeMillis()
        val userMsg = ChatMessage(
            id = "user-${UUID.randomUUID()}",
            role = MessageRole.USER,
            text = prompt,
            timestampMs = now,
        )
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
            prompt.lineSequence().firstOrNull()?.take(48)?.trim().orEmpty().ifEmpty { current.sessionTitle }
        } else {
            current.sessionTitle
        }

        _uiState.update {
            it.copy(
                composerText = "",
                sessionTitle = nextTitle,
                turnState = TurnState.Thinking,
                messages = (it.messages + userMsg + assistantPlaceholder).toImmutableList(),
            )
        }

        viewModelScope.launch {
            val sent = bridgeClient.sendPrompt(
                sessionId = current.activeSessionId,
                prompt = prompt,
                modelId = current.selectedModel?.id,
                effort = current.selectedEffort,
                mode = current.agentMode,
            )
            if (!sent) {
                markActiveAssistantError("Bridge WebSocket is not connected. Wake Termux or retry connection.")
            }
        }
    }

    fun cancelTurn() {
        val sessionId = _uiState.value.activeSessionId
        viewModelScope.launch {
            bridgeClient.cancelTurn(sessionId = sessionId)
            _uiState.update { state ->
                val updatedMessages = finishStreamingMessage(state.messages)
                state.copy(
                    turnState = TurnState.Idle,
                    pendingPermission = null,
                    messages = updatedMessages,
                )
            }
        }
    }

    fun selectModel(model: ModelInfo) {
        _uiState.update {
            it.copy(
                selectedModelId = model.id,
                selectedEffort = model.defaultEffort,
            )
        }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = model.id,
                effort = model.defaultEffort,
                mode = _uiState.value.agentMode,
            )
        }
    }

    fun selectEffort(effort: EffortLevel) {
        _uiState.update { it.copy(selectedEffort = effort) }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = _uiState.value.selectedModel?.id,
                effort = effort,
                mode = _uiState.value.agentMode,
            )
        }
    }

    fun cycleAgentMode() {
        val modes = AgentMode.entries
        val current = _uiState.value.agentMode
        val next = modes[(modes.indexOf(current) + 1) % modes.size]
        _uiState.update { it.copy(agentMode = next) }
        viewModelScope.launch {
            bridgeClient.updateSessionConfig(
                sessionId = _uiState.value.activeSessionId,
                modelId = _uiState.value.selectedModel?.id,
                effort = _uiState.value.selectedEffort,
                mode = next,
            )
        }
    }

    fun newConversation() {
        val current = _uiState.value
        _uiState.update {
            it.copy(
                activeSessionId = null,
                sessionTitle = "AntiGravityX",
                messages = persistentListOf(),
                composerText = "",
                turnState = TurnState.Idle,
                pendingPermission = null,
                contextUsage = ContextUsage(),
            )
        }
        viewModelScope.launch {
            bridgeClient.newSession(
                cwd = current.workspaceCwd.takeIf { it.isNotBlank() },
                modelId = current.selectedModel?.id,
                effort = current.selectedEffort,
                mode = current.agentMode,
            )
            refreshStatsInternal(current.selectedStatsRange)
        }
    }

    fun selectSession(session: SessionSummary) {
        _uiState.update {
            it.copy(
                activeSessionId = session.sessionId,
                sessionTitle = session.title.ifBlank { "Session" },
                workspaceCwd = session.cwd.ifBlank { it.workspaceCwd },
                messages = persistentListOf(),
                turnState = TurnState.Idle,
                pendingPermission = null,
            )
        }
        viewModelScope.launch {
            bridgeClient.loadSession(
                sessionId = session.sessionId,
                cwd = session.cwd.takeIf { it.isNotBlank() },
            )
        }
    }

    fun resumeSession(session: SessionSummary) {
        _uiState.update {
            it.copy(
                activeSessionId = session.sessionId,
                sessionTitle = session.title.ifBlank { "Session" },
                workspaceCwd = session.cwd.ifBlank { it.workspaceCwd },
                messages = persistentListOf(),
                turnState = TurnState.Idle,
                pendingPermission = null,
            )
        }
        viewModelScope.launch {
            val sent = bridgeClient.resumeSession(
                sessionId = session.sessionId,
                cwd = session.cwd.takeIf { it.isNotBlank() },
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
        val wasActive = _uiState.value.activeSessionId == session.sessionId
        _uiState.update { state ->
            val remaining = state.sessions.filterNot { it.sessionId == session.sessionId }.toImmutableList()
            if (wasActive) {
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

    fun wakeTermuxBridge(context: Context) {
        _uiState.update { it.copy(connectionState = ConnectionState.WakingTermux) }
        when (val result = TermuxLauncher.wakeBridge(context)) {
            TermuxLauncher.LaunchResult.Launched -> {
                _uiState.update {
                    it.copy(statusNotice = "Termux wake command dispatched. Waiting for loopback bridge...")
                }
                viewModelScope.launch {
                    delay(1_800L)
                    bootstrapBridge()
                }
            }
            TermuxLauncher.LaunchResult.TermuxNotInstalled -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Error(
                            code = "termux_missing",
                            message = "Termux is not installed or RUN_COMMAND service is unavailable.",
                        ),
                    )
                }
            }
            is TermuxLauncher.LaunchResult.PermissionDenied -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Error(
                            code = "termux_permission",
                            message = result.reason,
                        ),
                    )
                }
            }
            is TermuxLauncher.LaunchResult.Failed -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Error(
                            code = "termux_launch_failed",
                            message = result.reason,
                        ),
                    )
                }
            }
        }
    }

    fun signInWithGoogle(context: Context, urlOverride: String? = null) {
        viewModelScope.launch {
            val targetUrl = urlOverride?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }
                ?: run {
                    val response = bridgeClient.startOAuthLogin().getOrNull()
                    response?.url?.takeIf { OAuthTabHelper.isValidOAuthUrl(it) }
                }

            if (targetUrl == null) {
                _uiState.update {
                    it.copy(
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
                        it.copy(statusNotice = "Complete Google sign-in in the browser tab, then return here.")
                    }
                }
                is OAuthTabHelper.OAuthLaunchResult.InvalidUrl -> {
                    _uiState.update { it.copy(statusNotice = result.reason) }
                }
                is OAuthTabHelper.OAuthLaunchResult.Failed -> {
                    _uiState.update { it.copy(statusNotice = result.reason) }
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
        val cleaned = rawToken.trim()
        prefs.edit().putString(KEY_BRIDGE_TOKEN, cleaned).apply()
        bridgeClient.updateToken(cleaned)
        _uiState.update {
            it.copy(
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

    fun checkCliUpdate() {
        viewModelScope.launch {
            val health = bridgeClient.fetchHealth().getOrNull()
            if (health != null) {
                _uiState.update {
                    it.copy(
                        healthStatus = health,
                        statusNotice = "Running agy ${health.agyVersion.ifBlank { "unknown" }} (ACP v${health.protocolVersion}). Run 'agy update' in Termux proot to check for updates.",
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusNotice = "Bridge unreachable on ${BridgeProtocol.LOOPBACK_HOST}:${BridgeProtocol.DEFAULT_PORT}. Wake Termux first.")
                }
            }
        }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    override fun onCleared() {
        bridgeClient.close()
        super.onCleared()
    }

    private fun bootstrapBridge() {
        viewModelScope.launch {
            _uiState.update { it.copy(connectionState = ConnectionState.Connecting) }
            val healthResult = bridgeClient.fetchHealth()
            val health = healthResult.getOrNull()
            if (health != null) {
                _uiState.update { it.copy(healthStatus = health) }
                if (!health.authenticated) {
                    val authUrl = bridgeClient.startOAuthLogin().getOrNull()?.url.orEmpty()
                    _uiState.update {
                        it.copy(connectionState = ConnectionState.AuthRequired(authUrl))
                    }
                }
                refreshModelsInternal()
                refreshStatsInternal(_uiState.value.selectedStatsRange)
            }
            bridgeClient.connectWebSocket()
        }
    }

    private fun observeBridgeConnection() {
        viewModelScope.launch {
            bridgeClient.connectionState.collect { nextState ->
                _uiState.update { current ->
                    val effectiveState = if (
                        nextState is ConnectionState.Ready &&
                        current.healthStatus != null &&
                        !current.healthStatus.authenticated &&
                        current.connectionState is ConnectionState.AuthRequired
                    ) {
                        current.connectionState
                    } else {
                        nextState
                    }
                    current.copy(connectionState = effectiveState)
                }
                if (nextState is ConnectionState.Ready) {
                    launch {
                        bridgeClient.listSessions(cwd = _uiState.value.workspaceCwd.takeIf { it.isNotBlank() })
                    }
                    launch { refreshModelsInternal() }
                    launch { refreshStatsInternal(_uiState.value.selectedStatsRange) }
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

    private fun reduceBridgeEvent(event: BridgeEvent) {
        when (event) {
            is BridgeEvent.StateSync -> {
                _uiState.update { state ->
                    val updatedHealth = (state.healthStatus ?: HealthStatus()).copy(
                        ok = true,
                        authenticated = event.authenticated,
                        agyVersion = event.agyVersion.ifBlank { state.healthStatus?.agyVersion.orEmpty() },
                    )
                    val nextSessions = if (event.sessions.isNotEmpty()) event.sessions else state.sessions
                    val nextSessionId = event.sessionId ?: state.activeSessionId
                    val matchedTitle = nextSessions.firstOrNull { it.sessionId == nextSessionId }?.title
                    val resolvedModelId = resolveModelId(
                        candidateId = event.modelId,
                        effort = event.effort,
                        models = state.models,
                        fallback = state.selectedModelId,
                    )
                    val nextCommands = if (event.commands.isNotEmpty()) {
                        mergeSlashCommands(event.commands)
                    } else {
                        state.availableCommands
                    }
                    state.copy(
                        healthStatus = updatedHealth,
                        activeSessionId = nextSessionId,
                        workspaceCwd = event.cwd.ifBlank { state.workspaceCwd },
                        selectedModelId = resolvedModelId,
                        selectedEffort = event.effort,
                        agentMode = event.mode,
                        sessions = nextSessions,
                        availableCommands = nextCommands,
                        sessionTitle = matchedTitle?.ifBlank { state.sessionTitle } ?: state.sessionTitle,
                        connectionState = if (event.authenticated) ConnectionState.Ready else state.connectionState,
                    )
                }
                if (!event.authenticated) {
                    viewModelScope.launch {
                        val url = bridgeClient.startOAuthLogin().getOrNull()?.url.orEmpty()
                        _uiState.update { it.copy(connectionState = ConnectionState.AuthRequired(url)) }
                    }
                }
            }

            is BridgeEvent.UserDelta -> {
                if (event.delta.isEmpty()) return
                _uiState.update { state ->
                    val finished = finishStreamingMessage(state.messages)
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
                    state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        messages = mutable.toImmutableList(),
                    )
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
                    )
                }
            }

            is BridgeEvent.ThoughtDelta -> {
                _uiState.update { state ->
                    val nextMessages = mutateActiveAssistant(state.messages, event.messageId) { msg ->
                        msg.copy(
                            thought = msg.thought + event.delta,
                            isThoughtComplete = false,
                            isStreaming = true,
                        )
                    }
                    state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        turnState = TurnState.Thinking,
                        messages = nextMessages,
                    )
                }
            }

            is BridgeEvent.TextDelta -> {
                _uiState.update { state ->
                    val nextMessages = mutateActiveAssistant(state.messages, event.messageId) { msg ->
                        msg.copy(
                            text = msg.text + event.delta,
                            isThoughtComplete = true,
                            isStreaming = true,
                        )
                    }
                    state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        turnState = TurnState.Streaming,
                        messages = nextMessages,
                    )
                }
            }

            is BridgeEvent.ToolCall -> {
                _uiState.update { state ->
                    val nextMessages = mutateActiveAssistant(state.messages, "") { msg ->
                        val updatedTools = upsertToolCall(msg.toolCalls, event.item)
                        msg.copy(toolCalls = updatedTools, isStreaming = true)
                    }
                    state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        turnState = TurnState.Thinking,
                        messages = nextMessages,
                    )
                }
            }

            is BridgeEvent.ToolResult -> {
                _uiState.update { state ->
                    val nextMessages = mutateActiveAssistant(state.messages, "") { msg ->
                        val index = msg.toolCalls.indexOfFirst { it.callId == event.callId }
                        val updatedTools = if (index >= 0) {
                            val existing = msg.toolCalls[index]
                            val patched = existing.copy(
                                output = event.output.ifBlank { existing.output },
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
                                    output = event.output,
                                    diff = event.diff,
                                    status = event.status,
                                    isError = event.isError,
                                )
                                ).toImmutableList()
                        }
                        msg.copy(toolCalls = updatedTools)
                    }
                    state.copy(messages = nextMessages)
                }
            }

            is BridgeEvent.PermissionRequestEvent -> {
                _uiState.update {
                    it.copy(
                        pendingPermission = event.request,
                        turnState = TurnState.WaitingApproval,
                    )
                }
            }

            is BridgeEvent.ContextUsageEvent -> {
                _uiState.update { it.copy(contextUsage = event.usage) }
            }

            is BridgeEvent.TurnDone -> {
                _uiState.update { state ->
                    state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        turnState = TurnState.Idle,
                        pendingPermission = null,
                        contextUsage = event.usage ?: state.contextUsage,
                        messages = finishStreamingMessage(state.messages),
                    )
                }
                if (!event.stopReason.equals("session_loaded", ignoreCase = true)) {
                    viewModelScope.launch {
                        refreshStatsInternal(_uiState.value.selectedStatsRange)
                    }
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
                    markActiveAssistantError(safeMsg)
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

    companion object {
        private const val PREFS_NAME = "agx_prefs"
        private const val KEY_THEME_PRESET = "theme_preset"
        private const val KEY_REDUCED_MOTION = "reduced_motion"
        private const val KEY_WALLPAPER_OPACITY = "wallpaper_opacity"
        private const val KEY_BRIDGE_TOKEN = "bridge_token"
        private val EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|max)$", RegexOption.IGNORE_CASE)
    }
}
