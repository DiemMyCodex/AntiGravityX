package dev.antigravityx.viewmodel

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.TurnState
import dev.antigravityx.runtime.SessionCacheStore
import dev.antigravityx.ui.screens.StatsRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.max

internal fun AgxViewModel.performAttachImagesFromUris(context: Context, uris: List<Uri>) {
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

internal fun AgxViewModel.performAttachImageFromClipboard(context: Context): Boolean {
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


internal fun AgxViewModel.performSendPrompt() {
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
        performEnqueuePromptDuringActiveTurn(
            prompt = prompt,
            attachments = attachments,
            clearComposer = true,
            interruptActiveTurn = current.swarmSnapshot?.active == true,
        )
        return
    }

    performDispatchPromptInternal(
        prompt = prompt,
        attachments = attachments,
        clearComposer = true,
        appendUserMessage = true,
    )
}

internal fun AgxViewModel.performEnqueuePromptDuringActiveTurn(
    prompt: String,
    attachments: ImmutableList<ImageAttachment> = persistentListOf(),
    clearComposer: Boolean,
    interruptActiveTurn: Boolean = false,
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
            statusNotice = if (interruptActiveTurn) null else "Queued — will send right after current turn finishes.",
        )
        saveActiveSessionSnapshot(next)
        next
    }
    if (interruptActiveTurn && !cancelRequestedForActiveTurn) {
        cancelRequestedForActiveTurn = true
        viewModelScope.launch {
            bridgeClient.cancelTurn(sessionId = current.activeSessionId)
        }
    }
}

internal fun AgxViewModel.performDispatchPromptInternal(
    prompt: String,
    attachments: ImmutableList<ImageAttachment> = persistentListOf(),
    clearComposer: Boolean,
    appendUserMessage: Boolean = true,
) {
    val current = _uiState.value
    if ((prompt.isEmpty() && attachments.isEmpty()) || current.turnState.isActive) return
    cancelRequestedForActiveTurn = false
    if (!current.activeSessionId.isNullOrBlank()) {
        isAwaitingNewSession = false
        discardedSessionIdBeforeNew = null
    }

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
        val outgoingEffort = resolveOutgoingEffort(
            model = current.selectedModel,
            modelId = activeModelId,
            requestedEffort = current.selectedEffort,
            models = current.models,
        )
        val sent = bridgeClient.sendPrompt(
            sessionId = current.activeSessionId,
            prompt = prompt,
            modelId = activeModelId,
            effort = outgoingEffort,
            mode = current.agentMode,
            attachments = attachments,
        )
        if (!sent) {
            markActiveAssistantError("Bridge WebSocket is not connected. Start embedded runtime or retry connection.")
        }
    }
}


internal fun AgxViewModel.performNewConversation() {
    pendingQueuedPrompts.clear()
    cancelRequestedForActiveTurn = false
    flushPendingDeltas()
    val current = _uiState.value
    saveActiveSessionSnapshot(current)
    persistActiveSessionCache(current)
    discardedSessionIdBeforeNew = current.activeSessionId?.takeIf { it.isNotBlank() }
    isAwaitingNewSession = true
    pendingRestoreSessionId = null
    pendingResumeSessionId = null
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
            answeredAskMessageIds = persistentSetOf(),
            isSessionLoading = false,
        )
        next.copy(runningSessionIds = computeRunningSessionIds(next))
    }
    viewModelScope.launch {
        val activeModelId = current.selectedModel?.id ?: current.selectedModelId.takeIf { it.isNotBlank() }
        val outgoingEffort = resolveOutgoingEffort(
            model = current.selectedModel,
            modelId = activeModelId,
            requestedEffort = current.selectedEffort,
            models = current.models,
        )
        bridgeClient.newSession(
            cwd = current.workspaceCwd.takeIf { it.isNotBlank() },
            modelId = activeModelId,
            effort = outgoingEffort,
            mode = current.agentMode,
        )
        refreshStatsInternal(current.selectedStatsRange)
    }
}

internal fun AgxViewModel.performSelectSession(session: SessionSummary) {
    flushPendingDeltas()
    val current = _uiState.value
    if (current.activeSessionId == session.sessionId && current.messages.isNotEmpty()) {
        return
    }
    pendingQueuedPrompts.clear()
    cancelRequestedForActiveTurn = false
    isAwaitingNewSession = false
    discardedSessionIdBeforeNew = null
    saveActiveSessionSnapshot(current)
    persistActiveSessionCache(current)
    pendingRestoreSessionId = null
    pendingResumeSessionId = null
    persistActiveSessionId(session.sessionId)
    val cached = sessionSnapshots[session.sessionId]
    val reuseRamSnapshot = cached != null && cached.messages.isNotEmpty()
    _uiState.update {
        val next = if (reuseRamSnapshot && cached != null) {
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
                isSessionLoading = false,
            )
        } else {
            it.copy(
                activeSessionId = session.sessionId,
                sessionTitle = session.title.ifBlank { "Session" },
                workspaceCwd = session.cwd.ifBlank { it.workspaceCwd },
                messages = persistentListOf(),
                turnState = TurnState.Idle,
                pendingPermission = null,
                contextUsage = ContextUsage(),
                swarmSnapshot = null,
                isSwarmStripDismissed = false,
                isSessionLoading = true,
            )
        }
        if (reuseRamSnapshot && cached != null && cached.completedInBackground) {
            sessionSnapshots[session.sessionId] = cached.copy(completedInBackground = false)
        }
        next.copy(runningSessionIds = computeRunningSessionIds(next))
    }
    viewModelScope.launch {
        refreshSwarmInternal(session.sessionId)
    }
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
    if (reuseRamSnapshot) {
        if (cached?.turnState?.isActive != true) {
            viewModelScope.launch {
                bridgeClient.resumeSession(
                    sessionId = session.sessionId,
                    cwd = session.cwd.takeIf { it.isNotBlank() },
                    modelId = lockedModel,
                    effort = lockedEffort,
                )
            }
        }
    } else {
        viewModelScope.launch {
            val diskCached = withContext(Dispatchers.IO) {
                SessionCacheStore.read(getApplication(), session.sessionId)
            }
            if (diskCached != null && diskCached.messages.isNotEmpty() && _uiState.value.activeSessionId == session.sessionId) {
                _uiState.update { state ->
                    if (state.activeSessionId != session.sessionId) {
                        state
                    } else {
                        val next = state.copy(
                            sessionTitle = session.title.ifBlank { diskCached.title.ifBlank { state.sessionTitle } },
                            messages = diskCached.messages,
                            contextUsage = mergeContextUsage(state.contextUsage, diskCached.contextUsage),
                            isSessionLoading = false,
                        )
                        saveActiveSessionSnapshot(next)
                        next
                    }
                }
                bridgeClient.resumeSession(
                    sessionId = session.sessionId,
                    cwd = session.cwd.takeIf { it.isNotBlank() },
                    modelId = lockedModel,
                    effort = lockedEffort,
                )
            } else {
                restoreSessionFast(
                    sessionId = session.sessionId,
                    cwd = session.cwd.takeIf { it.isNotBlank() },
                    modelId = lockedModel,
                    effort = lockedEffort,
                    preferResumeOnly = false,
                )
            }
        }
    }
}

internal fun AgxViewModel.performResumeSession(session: SessionSummary) {
    pendingQueuedPrompts.clear()
    flushPendingDeltas()
    val current = _uiState.value
    isAwaitingNewSession = false
    discardedSessionIdBeforeNew = null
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
            contextUsage = ContextUsage(),
            swarmSnapshot = null,
            isSwarmStripDismissed = false,
            answeredAskMessageIds = persistentSetOf(),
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

internal fun AgxViewModel.performRenameSession(session: SessionSummary, newTitle: String) {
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

internal fun AgxViewModel.performDeleteSession(session: SessionSummary) {
    pendingQueuedPrompts.clear()
    cancelRequestedForActiveTurn = false
    sessionSnapshots.remove(session.sessionId)
    viewModelScope.launch(Dispatchers.IO) {
        SessionCacheStore.remove(getApplication(), session.sessionId)
    }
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

