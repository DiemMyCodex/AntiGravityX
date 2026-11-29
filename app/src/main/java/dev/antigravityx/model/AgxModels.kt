package dev.antigravityx.model

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val DEFAULT_MAX_CONTEXT_TOKENS: Long = 512_000L

@Immutable
sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object SetupRequired : ConnectionState
    data object StartingRuntime : ConnectionState
    data object Connecting : ConnectionState

    @Immutable
    data class AuthRequired(val url: String) : ConnectionState

    data object Ready : ConnectionState

    @Immutable
    data class Error(val code: String, val message: String) : ConnectionState
}

@Immutable
sealed interface TurnState {
    data object Idle : TurnState
    data object Thinking : TurnState
    data object Streaming : TurnState
    data object WaitingApproval : TurnState

    @Immutable
    data class Error(val message: String = "") : TurnState

    val isActive: Boolean
        get() = this == Thinking || this == Streaming || this == WaitingApproval

    val isStreaming: Boolean
        get() = this == Streaming
}

@Immutable
enum class ThemePreset(
    val displayName: String,
    val isDark: Boolean,
) {
    CrystalLight("Crystal Light", isDark = false),
    AlbumWarm("Album Warm", isDark = false),
    ObsidianDark("Obsidian Dark", isDark = true),
    CharcoalWarm("Charcoal Warm", isDark = true),
    ClaudeDark("Claude Dark", isDark = true),
}

@Immutable
enum class ChatFontStyle(
    val displayName: String,
) {
    ClaudeSerif("Claude Serif"),
    SystemSans("System Sans"),
}

@Immutable
enum class EffortLevel(
    val wireValue: String,
    val label: String,
    val stepIndex: Int,
) {
    LOW("low", "Low", 0),
    MEDIUM("medium", "Medium", 1),
    HIGH("high", "High", 2),
    XHIGH("xhigh", "XHigh", 3),
    MAX("max", "Max", 4);

    companion object {
        fun fromWireValue(value: String?): EffortLevel {
            if (value.isNullOrBlank()) return MEDIUM
            return entries.firstOrNull {
                it.wireValue.equals(value.trim(), ignoreCase = true) ||
                    it.name.equals(value.trim(), ignoreCase = true)
            } ?: MEDIUM
        }

        fun fromStepIndex(index: Int): EffortLevel {
            val clamped = index.coerceIn(0, entries.lastIndex)
            return entries[clamped]
        }
    }
}

@Immutable
enum class AgentMode(
    val wireValue: String,
    val label: String,
) {
    DEFAULT("default", "Default"),
    ACCEPT_EDITS("accept-edits", "Accept Edits"),
    AUTO("auto", "Auto"),
    PLAN("plan", "Plan");

    companion object {
        fun fromWireValue(value: String?): AgentMode {
            if (value.isNullOrBlank()) return DEFAULT
            val normalized = value.trim().lowercase()
            if (normalized == "accept-edits" || normalized == "accept_edits" || normalized == "acceptedits") {
                return ACCEPT_EDITS
            }
            return entries.firstOrNull {
                it.wireValue.equals(normalized, ignoreCase = true) ||
                    it.name.equals(normalized, ignoreCase = true)
            } ?: DEFAULT
        }
    }
}

@Immutable
@Serializable
data class SlashCommand(
    val name: String,
    val description: String = "",
    val inputHint: String = "",
)

@Immutable
@Serializable
data class HealthStatus(
    val ok: Boolean = false,
    val agyVersion: String = "",
    val protocolVersion: Int = 1,
    val authenticated: Boolean = false,
)

@Immutable
@Serializable
data class AuthLoginResponse(
    val status: String = "pending",
    val url: String = "",
)

@Immutable
@Serializable
data class AuthSubmitResponse(
    val ok: Boolean = false,
    val status: String = "",
    val authenticated: Boolean = false,
    val error: String = "",
)

@Immutable
@Serializable
data class ModelInfo(
    val id: String,
    val label: String,
    val family: String = "",
    val effort: String = "",
    val badge: String? = null,
) {
    val hasEffort: Boolean
        get() = effort.isNotBlank()

    val defaultEffortOrNull: EffortLevel?
        get() = if (effort.isBlank()) null else EffortLevel.fromWireValue(effort)

    val defaultEffort: EffortLevel
        get() = EffortLevel.fromWireValue(effort)
}

@Serializable
data class ModelsResponseDto(
    val models: List<ModelInfo> = emptyList(),
)

@Immutable
@Serializable
data class OrchestratorConfig(
    val planner: String = "",
    val executor: String = "",
)

@Immutable
@Serializable
data class QuotaBucket(
    val group: String,
    val windowLabel: String,
    val windowKey: String = "",
    val remainingPercent: Int,
    val resetAt: String = "",
)

@Serializable
data class QuotaResponseDto(
    val ok: Boolean = true,
    val updatedAt: String = "",
    val buckets: List<QuotaBucket> = emptyList(),
    val error: String? = null,
)

@Immutable
@Serializable
data class HeatmapCell(
    val date: String,
    val tokens: Long = 0L,
    val level: Int = 0,
) {
    val clampedLevel: Int
        get() = level.coerceIn(0, 4)
}

@Immutable
data class OverviewStats(
    val conversations: Int = 0,
    val messages: Int = 0,
    val totalTokens: Long = 0L,
    val activeDays: Int = 0,
    val cacheHitRate: Double = 0.0,
    val topModel: String = "",
    val heatmap: ImmutableList<HeatmapCell> = persistentListOf(),
    val bookEquivalent: Double = 0.0,
)

@Serializable
data class OverviewStatsDto(
    val conversations: Int = 0,
    val messages: Int = 0,
    val totalTokens: Long = 0L,
    val activeDays: Int = 0,
    val cacheHitRate: Double = 0.0,
    val topModel: String = "",
    val heatmap: List<HeatmapCell> = emptyList(),
    val bookEquivalent: Double = 0.0,
) {
    fun toDomain(): OverviewStats = OverviewStats(
        conversations = conversations,
        messages = messages,
        totalTokens = totalTokens,
        activeDays = activeDays,
        cacheHitRate = cacheHitRate,
        topModel = topModel,
        heatmap = heatmap.toImmutableList(),
        bookEquivalent = bookEquivalent,
    )
}

@Immutable
@Serializable
data class SessionSummary(
    val sessionId: String,
    val cwd: String = "",
    val title: String = "",
    val updatedAt: String = "",
)

@Immutable
enum class ToolCallStatus(val wireValue: String) {
    RUNNING("running"),
    COMPLETED("completed"),
    FAILED("failed"),
    DENIED("denied"),
    PENDING_APPROVAL("pending_approval");

    companion object {
        fun fromWireValue(value: String?): ToolCallStatus {
            if (value.isNullOrBlank()) return RUNNING
            return entries.firstOrNull {
                it.wireValue.equals(value.trim(), ignoreCase = true) ||
                    it.name.equals(value.trim(), ignoreCase = true)
            } ?: RUNNING
        }
    }
}

@Immutable
data class ToolCallItem(
    val callId: String,
    val name: String,
    val title: String = "",
    val argumentsSummary: String = "",
    val output: String = "",
    val diff: String? = null,
    val status: ToolCallStatus = ToolCallStatus.RUNNING,
    val isError: Boolean = false,
)

@Immutable
enum class PermissionDecision(val wireValue: String) {
    APPROVE_ONCE("approve_once"),
    APPROVE_SESSION("approve_session"),
    DENY("deny"),
}

@Immutable
@Serializable
data class PermissionOption(
    val optionId: String,
    val label: String,
    val kind: String = "",
)

@Immutable
data class PermissionRequest(
    val requestId: String,
    val sessionId: String = "",
    val toolCallId: String = "",
    val toolName: String,
    val summary: String = "",
    val commandOrPath: String = "",
    val diff: String? = null,
    val options: ImmutableList<PermissionOption> = persistentListOf(),
)

@Immutable
enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

@Immutable
data class AskQuestionOption(
    val index: Int,
    val label: String,
    val isRecommended: Boolean = false,
)

@Immutable
data class AskQuestionItem(
    val question: String,
    val options: ImmutableList<AskQuestionOption>,
    val isMultiSelect: Boolean = false,
)

@Immutable
data class AskQuestionPrompt(
    val messageId: String,
    val preamble: String = "",
    val questions: ImmutableList<AskQuestionItem>,
    val cleanMessageText: String = "",
)

@Immutable
data class UnknownEventRecord(
    val rawType: String,
    val payload: String,
)

@Immutable
data class ImageAttachment(
    val id: String,
    val displayName: String = "image",
    val mimeType: String = "image/jpeg",
    val base64Data: String,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val sizeBytes: Int = 0,
)

@Immutable
data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val text: String = "",
    val thought: String = "",
    val isThoughtComplete: Boolean = true,
    val toolCalls: ImmutableList<ToolCallItem> = persistentListOf(),
    val unknownEvents: ImmutableList<UnknownEventRecord> = persistentListOf(),
    val timestampMs: Long = 0L,
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val attachments: ImmutableList<ImageAttachment> = persistentListOf(),
)

@Immutable
@Serializable
data class ContextUsage(
    @SerialName("inputTokens")
    val inputTokens: Long = 0L,
    @SerialName("cacheReadTokens")
    val cacheReadTokens: Long = 0L,
    @SerialName("outputTokens")
    val outputTokens: Long = 0L,
    @SerialName("totalTokens")
    val totalTokens: Long = 0L,
    @SerialName("maxTokens")
    val maxTokens: Long = DEFAULT_MAX_CONTEXT_TOKENS,
) {
    val usedTokens: Long
        get() = if (totalTokens > 0L) totalTokens else (inputTokens + cacheReadTokens + outputTokens).coerceAtLeast(0L)

    val fillFraction: Float
        get() = if (maxTokens <= 0L) 0f else (usedTokens.toFloat() / maxTokens.toFloat()).coerceIn(0f, 1f)

    val percent: Int
        get() = (fillFraction * 100f).toInt().coerceIn(0, 100)
}

@Immutable
data class SwarmMember(
    val name: String,
    val role: String = "worker",
    val model: String = "",
    val state: String = "waiting",
    val killed: Boolean = false,
    val task: String = "",
    val lastReadSeq: Int = 0,
    val activity: String = "",
    val status: String = "",
    val lastPostSeq: Int = 0,
    val lastPostPreview: String = "",
    val conversationId: String = "",
)

@Immutable
data class SwarmThread(
    val id: String = "",
    val title: String = "",
    val goal: String = "",
    val tasks: ImmutableList<String> = persistentListOf(),
    val status: String = "",
)

@Immutable
data class SwarmBoardMessage(
    val seq: Int = 0,
    val agent: String = "",
    val text: String = "",
    val time: String = "",
    val kind: String = "post",
    val mentions: ImmutableList<String> = persistentListOf(),
    val timestampMs: Long = 0L,
)

@Immutable
data class SwarmSnapshot(
    val active: Boolean = false,
    val swarmId: String = "",
    val title: String = "",
    val goalTitle: String = "",
    val goalLine: String = "",
    val head: Int = 0,
    val totalMessages: Int = 0,
    val startedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val members: ImmutableList<SwarmMember> = persistentListOf(),
    val threads: ImmutableList<SwarmThread> = persistentListOf(),
    val messages: ImmutableList<SwarmBoardMessage> = persistentListOf(),
) {
    val workingCount: Int get() = members.count { !it.killed && it.state.equals("working", ignoreCase = true) }
    val waitingCount: Int get() = members.count { !it.killed && it.state.equals("waiting", ignoreCase = true) }
    val effectiveTotalMessages: Int get() = if (totalMessages > 0) totalMessages else messages.size
}

@Immutable
sealed interface BridgeEvent {
    @Immutable
    data class StateSync(
        val sessionId: String? = null,
        val cwd: String = "",
        val modelId: String = "",
        val effort: EffortLevel = EffortLevel.MEDIUM,
        val hasEffort: Boolean = true,
        val mode: AgentMode = AgentMode.DEFAULT,
        val orchestrator: OrchestratorConfig = OrchestratorConfig(),
        val authenticated: Boolean = false,
        val agyVersion: String = "",
        val sessions: ImmutableList<SessionSummary> = persistentListOf(),
        val commands: ImmutableList<SlashCommand> = persistentListOf(),
    ) : BridgeEvent

    @Immutable
    data class UserDelta(
        val sessionId: String = "",
        val messageId: String = "",
        val delta: String,
    ) : BridgeEvent

    @Immutable
    data class CommandsUpdated(
        val sessionId: String = "",
        val commands: ImmutableList<SlashCommand>,
    ) : BridgeEvent

    @Immutable
    data class SessionInfoUpdated(
        val sessionId: String = "",
        val title: String = "",
        val updatedAt: String = "",
    ) : BridgeEvent

    @Immutable
    data class ConfigUpdated(
        val sessionId: String = "",
        val modelId: String = "",
        val effort: EffortLevel? = null,
        val mode: AgentMode? = null,
        val orchestrator: OrchestratorConfig? = null,
    ) : BridgeEvent

    @Immutable
    data class ThoughtDelta(
        val sessionId: String = "",
        val messageId: String = "",
        val delta: String,
    ) : BridgeEvent

    @Immutable
    data class TextDelta(
        val sessionId: String = "",
        val messageId: String = "",
        val delta: String,
    ) : BridgeEvent

    @Immutable
    data class ToolCall(
        val sessionId: String = "",
        val item: ToolCallItem,
    ) : BridgeEvent

    @Immutable
    data class ToolResult(
        val sessionId: String = "",
        val callId: String,
        val name: String = "",
        val title: String = "",
        val output: String = "",
        val diff: String? = null,
        val isError: Boolean = false,
        val status: ToolCallStatus = if (isError) ToolCallStatus.FAILED else ToolCallStatus.COMPLETED,
    ) : BridgeEvent

    @Immutable
    data class PermissionRequestEvent(
        val request: PermissionRequest,
    ) : BridgeEvent

    @Immutable
    data class ContextUsageEvent(
        val sessionId: String = "",
        val usage: ContextUsage,
    ) : BridgeEvent

    @Immutable
    data class TurnDone(
        val sessionId: String = "",
        val stopReason: String = "end_turn",
        val usage: ContextUsage? = null,
    ) : BridgeEvent

    @Immutable
    data class SessionsUpdated(
        val sessions: ImmutableList<SessionSummary>,
    ) : BridgeEvent

    @Immutable
    data class ModelsUpdated(
        val models: ImmutableList<ModelInfo>,
    ) : BridgeEvent

    @Immutable
    data class SwarmUpdated(
        val sessionId: String = "",
        val swarm: SwarmSnapshot?,
    ) : BridgeEvent

    @Immutable
    data class QuotaUpdated(
        val buckets: ImmutableList<QuotaBucket>,
    ) : BridgeEvent

    @Immutable
    data class AuthCompleted(
        val authenticated: Boolean = true,
    ) : BridgeEvent

    @Immutable
    data class BridgeError(
        val code: String = "bridge_error",
        val message: String,
        val recoverable: Boolean = true,
    ) : BridgeEvent

    @Immutable
    data class UnknownEvent(
        val rawType: String,
        val payload: String,
    ) : BridgeEvent
}
