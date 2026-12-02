package dev.antigravityx.viewmodel

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.PermissionRequest
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.TurnState
import dev.antigravityx.model.UnknownEventRecord
import dev.antigravityx.runtime.ResponseNotificationHelper
import dev.antigravityx.ui.screens.StatsRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

internal fun AgxViewModel.reduceBridgeEventImpl(event: BridgeEvent) {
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
            var transitionedFromAuthToReady = false
            _uiState.update { state ->
                val updatedHealth = (state.healthStatus ?: HealthStatus()).copy(
                    ok = true,
                    authenticated = event.authenticated,
                    agyVersion = event.agyVersion.ifBlank { state.healthStatus?.agyVersion.orEmpty() },
                )
                val nextSessions = if (event.sessions.isNotEmpty()) event.sessions else state.sessions
                val incomingSessionId = event.sessionId?.trim()?.takeIf { it.isNotEmpty() }
                val staleDiscardedSync = isAwaitingNewSession &&
                    incomingSessionId != null &&
                    incomingSessionId == discardedSessionIdBeforeNew
                val nextSessionId = when {
                    !state.activeSessionId.isNullOrBlank() -> state.activeSessionId
                    staleDiscardedSync -> null
                    incomingSessionId != null -> {
                        isAwaitingNewSession = false
                        discardedSessionIdBeforeNew = null
                        incomingSessionId
                    }
                    else -> null
                }
                if (!nextSessionId.isNullOrBlank()) {
                    persistActiveSessionId(nextSessionId)
                    pendingRestoreSessionId = null
                }
                val bridgeLostSession = !isAwaitingNewSession &&
                    !state.activeSessionId.isNullOrBlank() &&
                    event.sessionId.isNullOrBlank()
                if (bridgeLostSession && !state.turnState.isActive) {
                    sessionToRebind = state.activeSessionId!! to state.messages.isEmpty()
                }
                val matchedTitle = nextSessions.firstOrNull { it.sessionId == nextSessionId }?.title
                val nowMs = System.currentTimeMillis()
                val lockActive = nowMs < configLockExpiresAtMs
                val modelDecision = resolveStateSyncModelAndEffort(
                    state = state,
                    event = event,
                    userLockedModel = userLockedModel,
                    lockedTargetEffort = lockedTargetEffort,
                    lockActive = lockActive,
                )
                if (modelDecision.clearConfigLock) {
                    lockedTargetEffort = null
                    configLockExpiresAtMs = 0L
                }
                val nextEffort = modelDecision.selectedEffort
                val resolvedModelId = modelDecision.selectedModelId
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
                if (state.connectionState is ConnectionState.AuthRequired && nextConn is ConnectionState.Ready) {
                    transitionedFromAuthToReady = true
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
                val lockedEffort = if (userLockedModel) {
                    resolveOutgoingEffort(
                        model = current.selectedModel,
                        modelId = lockedModel,
                        requestedEffort = current.selectedEffort,
                        models = current.models,
                    )
                } else {
                    null
                }
                viewModelScope.launch {
                    attachSessionDeduped(
                        sessionId = rebindId,
                        replay = shouldReplay,
                        cwd = current.workspaceCwd.takeIf { it.isNotBlank() },
                        modelId = lockedModel,
                        effort = lockedEffort,
                    )
                }
            }
            if (!event.authenticated && !(isManualOAuthPending && _uiState.value.connectionState is ConnectionState.AuthRequired)) {
                viewModelScope.launch {
                    val url = bridgeClient.startOAuthLogin().getOrNull()?.url.orEmpty()
                    _uiState.update { it.copy(connectionState = ConnectionState.AuthRequired(url)) }
                }
            } else if (event.authenticated) {
                if (transitionedFromAuthToReady) {
                    viewModelScope.launch {
                        refreshStatsInternal(_uiState.value.selectedStatsRange)
                    }
                    viewModelScope.launch {
                        refreshModelsInternal()
                    }
                }
                if (_uiState.value.quotaBuckets.isEmpty() && !_uiState.value.isQuotaLoading) {
                    scheduleDeferredQuotaRefresh()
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
            val snapshot = _uiState.value
            if (shouldIgnoreUnboundSessionEvent(
                    eventSessionId = event.sessionId,
                    activeSessionId = snapshot.activeSessionId,
                    isAwaitingNewSession = isAwaitingNewSession,
                    turnState = snapshot.turnState,
                )
            ) {
                return
            }
            val isBackground = shouldRouteToBackgroundSession(
                eventSessionId = event.sessionId,
                activeSessionId = snapshot.activeSessionId,
                isAwaitingNewSession = isAwaitingNewSession,
                discardedSessionId = discardedSessionIdBeforeNew,
                knownSessionIds = sessionSnapshots.keys,
                sessions = snapshot.sessions,
            )
            if (isBackground) {
                updateBackgroundSession(event.sessionId) { snap ->
                    snap.copy(messages = appendUserMessageDedup(snap.messages, event.delta, event.messageId))
                }
            } else {
                if (event.sessionId.isNotBlank() && isAwaitingNewSession) {
                    isAwaitingNewSession = false
                    discardedSessionIdBeforeNew = null
                }
                _uiState.update { state ->
                    val next = state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        messages = appendUserMessageDedup(state.messages, event.delta, event.messageId),
                        isSessionLoading = false,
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
                val nowMs = System.currentTimeMillis()
                val lockActive = nowMs < configLockExpiresAtMs
                val incomingEffort = event.effort
                val sameBaseModel = event.modelId.isBlank() ||
                    state.selectedModelId.isBlank() ||
                    stripEffortSuffix(event.modelId).equals(stripEffortSuffix(state.selectedModelId), ignoreCase = true)
                val staleEffortDuringLock = lockActive &&
                    lockedTargetEffort != null &&
                    incomingEffort != null &&
                    incomingEffort != lockedTargetEffort
                val staleModelDuringLock = lockActive && userLockedModel && !sameBaseModel
                if (lockActive && !staleModelDuringLock && incomingEffort != null && incomingEffort == lockedTargetEffort) {
                    lockedTargetEffort = null
                    configLockExpiresAtMs = 0L
                }
                val nextEffort = when {
                    staleEffortDuringLock || staleModelDuringLock -> state.selectedEffort
                    incomingEffort != null -> incomingEffort
                    else -> state.selectedEffort
                }
                val nextMode = event.mode ?: state.agentMode
                val nextOrch = event.orchestrator?.let { inc ->
                    OrchestratorConfig(
                        planner = inc.planner.ifBlank { state.orchestratorConfig.planner },
                        executor = inc.executor.ifBlank { state.orchestratorConfig.executor },
                    )
                } ?: state.orchestratorConfig
                val nextModelId = if (staleModelDuringLock || staleEffortDuringLock) {
                    state.selectedModelId
                } else if (event.modelId.isNotBlank()) {
                    resolveModelId(
                        candidateId = event.modelId,
                        effort = nextEffort,
                        models = state.models,
                        fallback = state.selectedModelId,
                    )
                } else if (incomingEffort != null && state.selectedModelId.isNotBlank()) {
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
            val snapshot = _uiState.value
            if (shouldIgnoreUnboundSessionEvent(
                    eventSessionId = event.sessionId,
                    activeSessionId = snapshot.activeSessionId,
                    isAwaitingNewSession = isAwaitingNewSession,
                    turnState = snapshot.turnState,
                )
            ) {
                return
            }
            val isBackground = shouldRouteToBackgroundSession(
                eventSessionId = event.sessionId,
                activeSessionId = snapshot.activeSessionId,
                isAwaitingNewSession = isAwaitingNewSession,
                discardedSessionId = discardedSessionIdBeforeNew,
                knownSessionIds = sessionSnapshots.keys,
                sessions = snapshot.sessions,
            )
            fun applyToolCall(list: ImmutableList<ChatMessage>): ImmutableList<ChatMessage> =
                upsertToolCallAcrossMessages(list, cappedItem)
                    ?: mutateActiveAssistant(list, "") { msg ->
                        msg.copy(toolCalls = upsertToolCall(msg.toolCalls, cappedItem), isStreaming = true)
                    }
            if (isBackground) {
                updateBackgroundSession(event.sessionId) { snap ->
                    snap.copy(
                        messages = applyToolCall(snap.messages),
                        turnState = TurnState.Thinking,
                        completedInBackground = false,
                    )
                }
            } else {
                if (event.sessionId.isNotBlank() && isAwaitingNewSession) {
                    isAwaitingNewSession = false
                    discardedSessionIdBeforeNew = null
                }
                _uiState.update { state ->
                    val next = state.copy(
                        activeSessionId = event.sessionId.ifBlank { state.activeSessionId },
                        turnState = TurnState.Thinking,
                        messages = applyToolCall(state.messages),
                        isSessionLoading = false,
                    )
                    saveActiveSessionSnapshot(next)
                    next.copy(runningSessionIds = computeRunningSessionIds(next))
                }
            }
        }

        is BridgeEvent.ToolResult -> {
            val cappedOutput = capStoredToolOutput(event.output)
            val snapshot = _uiState.value
            if (shouldIgnoreUnboundSessionEvent(
                    eventSessionId = event.sessionId,
                    activeSessionId = snapshot.activeSessionId,
                    isAwaitingNewSession = isAwaitingNewSession,
                    turnState = snapshot.turnState,
                )
            ) {
                return
            }
            fun patchTools(list: ImmutableList<ChatMessage>): ImmutableList<ChatMessage> =
                patchToolResultAcrossMessages(
                    messages = list,
                    callId = event.callId,
                    output = cappedOutput,
                    diff = event.diff,
                    status = event.status,
                    isError = event.isError,
                    name = event.name,
                    title = event.title,
                ) ?: run {
                    if (cappedOutput.isBlank() &&
                        event.diff.isNullOrBlank() &&
                        isGenericToolPlaceholder(event.title) &&
                        isGenericToolPlaceholder(event.name)
                    ) {
                        list
                    } else {
                        val resolvedTitle = event.title.takeIf { !isGenericToolPlaceholder(it) }
                            ?: event.name.takeIf { !isGenericToolPlaceholder(it) }
                            ?: "Tool step"
                        val resolvedName = event.name.takeIf { !isGenericToolPlaceholder(it) } ?: resolvedTitle
                        mutateActiveAssistant(list, "") { msg ->
                            val fallbackTools = (
                                msg.toolCalls + ToolCallItem(
                                    callId = event.callId.ifBlank { "tool-${UUID.randomUUID()}" },
                                    name = resolvedName,
                                    title = resolvedTitle,
                                    output = cappedOutput,
                                    diff = event.diff,
                                    status = event.status,
                                    isError = event.isError,
                                )
                                ).toImmutableList()
                            msg.copy(toolCalls = fallbackTools)
                        }
                    }
                }
            val isBackground = shouldRouteToBackgroundSession(
                eventSessionId = event.sessionId,
                activeSessionId = snapshot.activeSessionId,
                isAwaitingNewSession = isAwaitingNewSession,
                discardedSessionId = discardedSessionIdBeforeNew,
                knownSessionIds = sessionSnapshots.keys,
                sessions = snapshot.sessions,
            )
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
            val snapshot = _uiState.value
            val isBackground = shouldRouteToBackgroundSession(
                eventSessionId = targetSid,
                activeSessionId = snapshot.activeSessionId,
                isAwaitingNewSession = isAwaitingNewSession,
                discardedSessionId = discardedSessionIdBeforeNew,
                knownSessionIds = sessionSnapshots.keys,
                sessions = snapshot.sessions,
            )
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
            val snapshot = _uiState.value
            if (shouldIgnoreUnboundSessionEvent(
                    eventSessionId = event.sessionId,
                    activeSessionId = snapshot.activeSessionId,
                    isAwaitingNewSession = isAwaitingNewSession,
                    turnState = snapshot.turnState,
                )
            ) {
                return
            }
            val isBackground = shouldRouteToBackgroundSession(
                eventSessionId = event.sessionId,
                activeSessionId = snapshot.activeSessionId,
                isAwaitingNewSession = isAwaitingNewSession,
                discardedSessionId = discardedSessionIdBeforeNew,
                knownSessionIds = sessionSnapshots.keys,
                sessions = snapshot.sessions,
            )
            if (isBackground) {
                updateBackgroundSession(event.sessionId) { snap ->
                    snap.copy(contextUsage = mergeContextUsage(snap.contextUsage, event.usage))
                }
            } else {
                _uiState.update {
                    val next = it.copy(contextUsage = mergeContextUsage(it.contextUsage, event.usage))
                    saveActiveSessionSnapshot(next)
                    next
                }
            }
        }

        is BridgeEvent.TurnDone -> {
            val isSessionLoaded = event.stopReason.equals("session_loaded", ignoreCase = true)
            val isCancelled = event.stopReason.equals("cancelled", ignoreCase = true)
            val snapshot = _uiState.value
            if (shouldIgnoreUnboundSessionEvent(
                    eventSessionId = event.sessionId,
                    activeSessionId = snapshot.activeSessionId,
                    isAwaitingNewSession = isAwaitingNewSession,
                    turnState = snapshot.turnState,
                )
            ) {
                return
            }
            val isBackground = shouldRouteToBackgroundSession(
                eventSessionId = event.sessionId,
                activeSessionId = snapshot.activeSessionId,
                isAwaitingNewSession = isAwaitingNewSession,
                discardedSessionId = discardedSessionIdBeforeNew,
                knownSessionIds = sessionSnapshots.keys,
                sessions = snapshot.sessions,
            )
            if (isBackground) {
                updateBackgroundSession(event.sessionId) { snap ->
                    if (isSessionLoaded && snap.turnState.isActive) {
                        snap
                    } else {
                        snap.copy(
                            turnState = TurnState.Idle,
                            pendingPermission = null,
                            contextUsage = mergeContextUsage(snap.contextUsage, event.usage),
                            messages = finishStreamingMessage(snap.messages, cancelled = isCancelled),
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
                        contextUsage = mergeContextUsage(state.contextUsage, event.usage),
                        messages = finishStreamingMessage(state.messages, cancelled = isCancelled),
                        isSessionLoading = false,
                    )
                    saveActiveSessionSnapshot(next)
                    next.copy(runningSessionIds = computeRunningSessionIds(next))
                }
                persistActiveSessionCache()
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
                        context = getApplication<Application>(),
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
                    cancelRequestedForActiveTurn = false
                    val currentSid = _uiState.value.activeSessionId
                    val matchedPrompts = mutableListOf<String>()
                    val matchedAttachments = mutableListOf<dev.antigravityx.model.ImageAttachment>()
                    while (pendingQueuedPrompts.isNotEmpty()) {
                        val nextQueued = pendingQueuedPrompts.removeFirst()
                        if (nextQueued.sessionId != null && currentSid != null && nextQueued.sessionId != currentSid) {
                            continue
                        }
                        if (nextQueued.prompt.isNotBlank()) {
                            matchedPrompts.add(nextQueued.prompt)
                        }
                        if (nextQueued.attachments.isNotEmpty()) {
                            val remainingSlots = (MAX_PENDING_ATTACHMENTS - matchedAttachments.size).coerceAtLeast(0)
                            if (remainingSlots > 0) {
                                matchedAttachments.addAll(nextQueued.attachments.take(remainingSlots))
                            }
                        }
                    }
                    val combinedPrompt = matchedPrompts.joinToString("\n")
                    if (combinedPrompt.isNotEmpty() || matchedAttachments.isNotEmpty()) {
                        dispatchPromptInternal(
                            prompt = combinedPrompt,
                            attachments = matchedAttachments.toImmutableList(),
                            clearComposer = false,
                            appendUserMessage = false,
                        )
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

        is BridgeEvent.ModelsUpdated -> {
            applyFetchedModels(event.models)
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
                            isSessionLoading = false,
                        )
                    }
                }
            } else {
                val snapshot = _uiState.value
                val wasTurnActive = snapshot.turnState.isActive
                val transientNotice = when {
                    !wasTurnActive &&
                        snapshot.messages.isNotEmpty() &&
                        safeMsg.contains("was closed while loading", ignoreCase = true) ->
                        "Session busy or closed on another client; showing cached history."
                    else -> transientRecycleNoticeOrNull(
                        wasTurnActive = wasTurnActive,
                        message = safeMsg,
                    )
                }
                _uiState.update {
                    if (transientNotice != null) {
                        it.copy(
                            isSessionLoading = false,
                            statusNotice = transientNotice,
                        )
                    } else {
                        it.copy(isSessionLoading = false)
                    }
                }
                if (transientNotice == null) {
                    markActiveAssistantError(safeMsg)
                }
                if (transientNotice == null && isAppInBackground && wasTurnActive) {
                    val current = _uiState.value
                    ResponseNotificationHelper.notifyResponseReady(
                        context = getApplication<Application>(),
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

internal fun AgxViewModel.markActiveAssistantError(message: String) {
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

internal fun transientRecycleNoticeOrNull(
    wasTurnActive: Boolean,
    message: String,
): String? {
    if (wasTurnActive) return null
    val lower = message.lowercase()
    return when {
        lower.contains("acp child process terminated (auth_changed)") ->
            "Session credentials refreshed — runtime restarted."
        lower.contains("acp child process terminated (idle)") ||
            lower.contains("acp child process terminated (background_idle)") ->
            "Runtime restarted after idle sleep."
        else -> null
    }
}

internal data class StateSyncModelDecision(
    val selectedModelId: String,
    val selectedEffort: EffortLevel,
    val clearConfigLock: Boolean,
)

internal fun resolveStateSyncModelAndEffort(
    state: AgxUiState,
    event: BridgeEvent.StateSync,
    userLockedModel: Boolean,
    lockedTargetEffort: EffortLevel?,
    lockActive: Boolean,
): StateSyncModelDecision {
    val lockedId = state.selectedModelId
    val sameBaseModel = event.modelId.isNotBlank() &&
        lockedId.isNotBlank() &&
        stripEffortSuffix(event.modelId).equals(stripEffortSuffix(lockedId), ignoreCase = true)
    val effortMatchesTarget = lockedTargetEffort == null ||
        (event.hasEffort && event.effort == lockedTargetEffort)
    val preserveLockedModel = userLockedModel && lockedId.isNotBlank() && (
        event.modelId.isBlank() ||
            !sameBaseModel ||
            (lockActive && !effortMatchesTarget)
        )
    val clearConfigLock = lockActive && sameBaseModel && effortMatchesTarget
    val nextEffort = if (preserveLockedModel || !event.hasEffort) {
        state.selectedEffort
    } else {
        event.effort
    }
    val resolvedModelId = if (preserveLockedModel) {
        lockedId
    } else {
        resolveModelId(
            candidateId = event.modelId,
            effort = nextEffort,
            models = state.models,
            fallback = state.selectedModelId,
        )
    }
    return StateSyncModelDecision(
        selectedModelId = resolvedModelId,
        selectedEffort = nextEffort,
        clearConfigLock = clearConfigLock,
    )
}
