package dev.antigravityx.viewmodel

import android.content.Context
import androidx.compose.runtime.Immutable
import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.ChatFontStyle
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.PermissionRequest
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.model.TurnState
import dev.antigravityx.runtime.AgxRuntimeClient
import dev.antigravityx.runtime.DaemonState
import dev.antigravityx.runtime.ProotCommandBuilder
import dev.antigravityx.runtime.RuntimeInstallState
import dev.antigravityx.ui.components.DEFAULT_SLASH_COMMANDS
import dev.antigravityx.ui.screens.StatsRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlin.math.max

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
val holdWakeLock: Boolean = AgxRuntimeClient.wakeLockHeld.value,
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
val isSessionLoading: Boolean = false,
val messages: ImmutableList<ChatMessage> = persistentListOf(),
val availableCommands: ImmutableList<SlashCommand> = DEFAULT_SLASH_COMMANDS,
val composerText: String = "",
val contextUsage: ContextUsage = ContextUsage(),
val overviewStats: OverviewStats = OverviewStats(),
val selectedStatsRange: StatsRange = StatsRange.DAYS_30,
val isStatsLoading: Boolean = false,
val pendingPermission: PermissionRequest? = null,
val themePreset: ThemePreset = ThemePreset.CrystalLight,
val chatFontStyle: ChatFontStyle = ChatFontStyle.ClaudeSerif,
val translateThinkingToVi: Boolean = true,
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
val answeredAskMessageIds: ImmutableSet<String> = persistentSetOf(),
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

internal data class SessionSnapshot(
    val messages: ImmutableList<ChatMessage> = persistentListOf(),
    val turnState: TurnState = TurnState.Idle,
    val contextUsage: ContextUsage = ContextUsage(),
    val pendingPermission: PermissionRequest? = null,
    val sessionTitle: String = "AntiGravityX",
    val completedInBackground: Boolean = false,
)

internal data class PendingQueuedPrompt(
    val sessionId: String?,
    val prompt: String,
    val attachments: ImmutableList<ImageAttachment> = persistentListOf(),
)

internal const val PREFS_NAME = "agx_prefs"
internal const val KEY_THEME_PRESET = "theme_preset"
internal const val KEY_CHAT_FONT_STYLE = "chat_font_style"
internal const val KEY_TRANSLATE_THINKING_VI = "translate_thinking_vi"
internal const val KEY_REDUCED_MOTION = "reduced_motion"
internal const val KEY_WALLPAPER_OPACITY = "wallpaper_opacity"
internal const val KEY_BRIDGE_TOKEN = "bridge_token"
internal const val KEY_SELECTED_MODEL_ID = "selected_model_id"
internal const val KEY_SELECTED_EFFORT = "selected_effort"
internal const val KEY_CACHED_MODELS_JSON = "cached_models_json"
internal const val KEY_CACHED_OVERVIEW_STATS_JSON = "cached_overview_stats_json"
internal const val KEY_SELECTED_STATS_RANGE = "selected_stats_range"
internal const val KEY_ACTIVE_SESSION_ID = "active_session_id"
internal const val MAX_PENDING_ATTACHMENTS = 5
internal const val DELTA_BATCH_WINDOW_MS = 28L
internal const val CONFIG_SYNC_LOCK_MS = 5_000L
