package dev.antigravityx.viewmodel

import androidx.compose.runtime.Immutable
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.ui.components.DEFAULT_SLASH_COMMANDS
import dev.antigravityx.ui.components.familyEffortsForModel
import dev.antigravityx.ui.components.isOrchestratorModel
import dev.antigravityx.ui.components.modelSupportsEffortControl
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.map
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max

internal fun computeRunningSessionIds(
    state: AgxUiState,
    snapshots: Map<String, SessionSnapshot>,
): ImmutableList<String> {
    val ids = LinkedHashSet<String>()
    state.activeSessionId?.takeIf { it.isNotBlank() && state.turnState.isActive }?.let { ids.add(it) }
    for ((sid, snap) in snapshots) {
        if (sid != state.activeSessionId && snap.turnState.isActive) {
            ids.add(sid)
        }
    }
    return ids.toImmutableList()
}

internal fun mutateActiveAssistant(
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

internal fun finishStreamingMessage(messages: ImmutableList<ChatMessage>): ImmutableList<ChatMessage> {
    if (messages.none { it.isStreaming }) return messages
    return messages.map { msg ->
        if (msg.isStreaming) {
            msg.copy(isStreaming = false, isThoughtComplete = true)
        } else {
            msg
        }
    }.toImmutableList()
}

internal fun upsertToolCall(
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

internal fun mergeSlashCommands(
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

internal fun resolveOutgoingEffort(
    model: ModelInfo?,
    modelId: String?,
    requestedEffort: EffortLevel,
    models: List<ModelInfo>,
): EffortLevel? {
    val resolvedModel = model ?: modelId?.takeIf { it.isNotBlank() }?.let { id ->
        models.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
    if (resolvedModel != null && isOrchestratorModel(resolvedModel)) return null
    if (modelId != null && modelId.contains("orchestrator", ignoreCase = true)) return null
    if (resolvedModel != null && models.isNotEmpty()) {
        if (!modelSupportsEffortControl(resolvedModel, models)) return null
        val supported = familyEffortsForModel(resolvedModel, models)
        if (supported.isNotEmpty() && requestedEffort !in supported) {
            return supported.minByOrNull { abs(it.stepIndex - requestedEffort.stepIndex) } ?: requestedEffort
        }
    }
    return requestedEffort
}

internal fun resolveModelId(
    candidateId: String,
    effort: EffortLevel,
    models: ImmutableList<ModelInfo>,
    fallback: String,
): String {
    val trimmed = candidateId.trim()
    if (trimmed.isEmpty()) return fallback
    return findMatchingModelId(trimmed, effort, models) ?: trimmed
}

internal fun findMatchingModelId(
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

internal fun stripEffortSuffix(modelId: String): String {
    return SESSION_EFFORT_SUFFIX_REGEX.replace(modelId.trim(), "")
}

internal fun formatQuotaMarkdown(buckets: List<QuotaBucket>): String {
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


private val SESSION_EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|max)$", RegexOption.IGNORE_CASE)
