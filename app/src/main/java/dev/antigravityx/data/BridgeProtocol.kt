package dev.antigravityx.data

import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.AuthLoginResponse
import dev.antigravityx.model.AuthSubmitResponse
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.DEFAULT_MAX_CONTEXT_TOKENS
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.ModelsResponseDto
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.OverviewStatsDto
import dev.antigravityx.model.PermissionOption
import dev.antigravityx.model.PermissionRequest
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.QuotaResponseDto
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.model.SwarmBoardMessage
import dev.antigravityx.model.SwarmMember
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.model.SwarmThread
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Request
import okhttp3.Response

object BridgeProtocol {
    const val LOOPBACK_HOST: String = "127.0.0.1"
    const val DEFAULT_PORT: Int = 47291
    const val TOKEN_HEADER: String = "X-AGX-Token"
    const val TOKEN_QUERY_PARAM: String = "token"

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val tokenRedactionRegex = Regex("(?i)(token|x-agx-token|authorization|bearer)([=:\\s]+)([^\\s&\"']+)")

    fun redactSecrets(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        return tokenRedactionRegex.replace(input) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
    }

    fun extractPairingToken(rawInput: String?): String? {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("antigravityx://", ignoreCase = true)) {
            val match = Regex("[?&]token=([A-Za-z0-9._~+/=-]{32,256})").find(trimmed)
            return match?.groupValues?.getOrNull(1)
        }
        return trimmed.takeIf { Regex("^[A-Za-z0-9._~+/=-]{32,256}$").matches(it) }
    }

    fun parseHealth(rawJson: String): HealthStatus =
        json.decodeFromString(HealthStatus.serializer(), rawJson)

    fun parseModels(rawJson: String): ImmutableList<ModelInfo> {
        val trimmed = rawJson.trim()
        if (trimmed.startsWith("[")) {
            val array = json.parseToJsonElement(trimmed) as? JsonArray ?: return persistentListOf()
            return array.mapNotNull { elem ->
                runCatching { json.decodeFromJsonElement(ModelInfo.serializer(), elem) }.getOrNull()
            }.toImmutableList()
        }
        return json.decodeFromString(ModelsResponseDto.serializer(), trimmed).models.toImmutableList()
    }

    fun encodeModels(models: List<ModelInfo>): String =
        json.encodeToString(ModelsResponseDto.serializer(), ModelsResponseDto(models = models))

    fun parseStats(rawJson: String): OverviewStats =
        json.decodeFromString(OverviewStatsDto.serializer(), rawJson).toDomain()

    fun parseAuthLogin(rawJson: String): AuthLoginResponse =
        json.decodeFromString(AuthLoginResponse.serializer(), rawJson)

    fun parseAuthSubmit(rawJson: String): AuthSubmitResponse =
        json.decodeFromString(AuthSubmitResponse.serializer(), rawJson)

    fun parseQuota(rawJson: String): QuotaResponseDto =
        json.decodeFromString(QuotaResponseDto.serializer(), rawJson)

    fun parseSwarmResponse(rawJson: String): SwarmSnapshot? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val swarmObj = root["swarm"] as? JsonObject ?: return null
        return parseSwarmObject(swarmObj)
    }

    internal fun parseSwarmObject(obj: JsonObject): SwarmSnapshot {
        val membersArr = obj["members"] as? JsonArray
        val members = membersArr?.mapNotNull { el ->
            val m = el as? JsonObject ?: return@mapNotNull null
            val name = m.stringOf("name").orEmpty().trim()
            if (name.isEmpty()) return@mapNotNull null
            SwarmMember(
                name = name,
                role = m.stringOf("role").orEmpty().ifBlank { "worker" },
                model = m.stringOf("model").orEmpty(),
                state = m.stringOf("state").orEmpty().ifBlank { "waiting" },
                killed = m.boolOf("killed") ?: false,
                task = m.stringOf("task").orEmpty(),
                lastReadSeq = m.intOf("lastReadSeq", "last_read_seq") ?: 0,
                activity = m.stringOf("activity", "current_activity").orEmpty(),
                status = m.stringOf("status", "task_status").orEmpty(),
                lastPostSeq = m.intOf("lastPostSeq", "last_post_seq") ?: 0,
                lastPostPreview = m.stringOf("lastPostPreview", "last_post_preview").orEmpty(),
                conversationId = m.stringOf("conversationId", "conversation_id").orEmpty(),
            )
        }?.toImmutableList() ?: persistentListOf()

        val threadsArr = obj["threads"] as? JsonArray
        val threads = threadsArr?.mapNotNull { el ->
            val t = el as? JsonObject ?: return@mapNotNull null
            val tasks = (t["tasks"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?.toImmutableList()
                ?: persistentListOf()
            SwarmThread(
                id = t.stringOf("id").orEmpty(),
                title = t.stringOf("title").orEmpty(),
                goal = t.stringOf("goal").orEmpty(),
                tasks = tasks,
                status = t.stringOf("status").orEmpty(),
            )
        }?.toImmutableList() ?: persistentListOf()

        val msgsArr = obj["messages"] as? JsonArray
        val messages = msgsArr?.mapNotNull { el ->
            val b = el as? JsonObject ?: return@mapNotNull null
            val mentions = (b["mentions"] as? JsonArray)
                ?.mapNotNull {
                    (it as? JsonPrimitive)?.contentOrNull?.trim()?.removePrefix("@")?.takeIf { s -> s.isNotEmpty() }
                }
                ?.toImmutableList()
                ?: persistentListOf()
            SwarmBoardMessage(
                seq = b.intOf("seq") ?: 0,
                agent = b.stringOf("agent").orEmpty(),
                text = b.stringOf("text").orEmpty(),
                time = b.stringOf("time").orEmpty(),
                kind = b.stringOf("kind").orEmpty().ifBlank { "post" },
                mentions = mentions,
                timestampMs = b.longOf("timestampMs", "timestamp_ms") ?: 0L,
            )
        }?.toImmutableList() ?: persistentListOf()

        return SwarmSnapshot(
            active = obj.boolOf("active") ?: (members.any { !it.killed } || messages.isNotEmpty()),
            swarmId = obj.stringOf("swarmId", "swarm_id").orEmpty(),
            title = obj.stringOf("title").orEmpty().ifBlank { "Active Swarm" },
            goalTitle = obj.stringOf("goalTitle", "goal_title").orEmpty(),
            goalLine = obj.stringOf("goalLine", "goal_line").orEmpty(),
            head = obj.intOf("head") ?: (messages.lastOrNull()?.seq ?: 0),
            totalMessages = obj.intOf("totalMessages", "total_messages") ?: messages.size,
            startedAtMs = obj.longOf("startedAtMs", "started_at_ms") ?: 0L,
            updatedAtMs = obj.longOf("updatedAtMs", "updated_at_ms") ?: 0L,
            members = members,
            threads = threads,
            messages = messages,
        )
    }

    fun parseEvent(rawJson: String): BridgeEvent {
        val rootElement = runCatching { json.parseToJsonElement(rawJson) }.getOrNull()
            ?: return BridgeEvent.UnknownEvent(rawType = "malformed.json", payload = rawJson)

        val root = rootElement as? JsonObject
            ?: return BridgeEvent.UnknownEvent(rawType = "non.object", payload = rawJson)

        val eventType = root.stringOf("type", "event", "method")
            ?: return BridgeEvent.UnknownEvent(rawType = "missing.type", payload = rawJson)

        val body = (root["payload"] as? JsonObject)
            ?: (root["data"] as? JsonObject)
            ?: root

        return when (eventType) {
            "state.sync" -> parseStateSync(root, body)
            "user.delta" -> BridgeEvent.UserDelta(
                sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                messageId = body.stringOf("messageId", "message_id") ?: root.stringOf("messageId", "message_id").orEmpty(),
                delta = body.stringOf("delta", "text", "content").orEmpty(),
            )
            "commands.updated" -> BridgeEvent.CommandsUpdated(
                sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                commands = parseCommandsArray(
                    body["commands"] ?: root["commands"] ?: body["availableCommands"] ?: root["availableCommands"],
                ),
            )
            "session.info" -> BridgeEvent.SessionInfoUpdated(
                sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                title = body.stringOf("title", "name") ?: root.stringOf("title", "name").orEmpty(),
                updatedAt = body.stringOf("updatedAt", "updated_at") ?: root.stringOf("updatedAt", "updated_at").orEmpty(),
            )
            "config.updated" -> parseConfigUpdated(root, body)
            "mode.updated" -> {
                val modeStr = body.stringOf(
                    "modeId",
                    "mode_id",
                    "currentModeId",
                    "current_mode_id",
                    "mode",
                    "agentMode",
                    "agent_mode",
                ) ?: root.stringOf(
                    "modeId",
                    "mode_id",
                    "currentModeId",
                    "current_mode_id",
                    "mode",
                    "agentMode",
                    "agent_mode",
                )
                BridgeEvent.ConfigUpdated(
                    sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                    mode = modeStr?.takeIf { it.isNotBlank() }?.let { AgentMode.fromWireValue(it) },
                )
            }
            "thought.delta" -> BridgeEvent.ThoughtDelta(
                sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                messageId = body.stringOf("messageId", "message_id") ?: root.stringOf("messageId", "message_id").orEmpty(),
                delta = body.stringOf("delta", "text", "thought", "content").orEmpty(),
            )
            "text.delta" -> BridgeEvent.TextDelta(
                sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                messageId = body.stringOf("messageId", "message_id") ?: root.stringOf("messageId", "message_id").orEmpty(),
                delta = body.stringOf("delta", "text", "content").orEmpty(),
            )
            "tool.call" -> parseToolCall(root, body)
            "tool.result" -> parseToolResult(root, body)
            "permission.request" -> parsePermissionRequest(root, body)
            "context.usage" -> BridgeEvent.ContextUsageEvent(
                sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                usage = parseContextUsage(body),
            )
            "turn.done" -> {
                val usageObj = (body["usage"] as? JsonObject) ?: (root["usage"] as? JsonObject)
                BridgeEvent.TurnDone(
                    sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
                    stopReason = body.stringOf("stopReason", "stop_reason", "reason") ?: "end_turn",
                    usage = usageObj?.let(::parseContextUsage),
                )
            }
            "session.list", "sessions.list" -> {
                val sessions = parseSessionsArray(body["sessions"] ?: root["sessions"])
                BridgeEvent.SessionsUpdated(sessions = sessions)
            }
            "models.updated" -> {
                val rawArray = body["models"] ?: root["models"]
                val parsed = (rawArray as? JsonArray)?.mapNotNull { elem ->
                    runCatching { json.decodeFromJsonElement(ModelInfo.serializer(), elem) }.getOrNull()
                }?.toImmutableList() ?: persistentListOf()
                BridgeEvent.ModelsUpdated(models = parsed)
            }
            "swarm.updated" -> {
                val sid = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty()
                val swarmObj = (body["swarm"] as? JsonObject) ?: (root["swarm"] as? JsonObject)
                BridgeEvent.SwarmUpdated(
                    sessionId = sid,
                    swarm = swarmObj?.let(::parseSwarmObject),
                )
            }
            "quota.updated" -> BridgeEvent.QuotaUpdated(
                buckets = parseQuotaBuckets(body["buckets"] ?: root["buckets"]),
            )
            "auth.completed" -> BridgeEvent.AuthCompleted(
                authenticated = body.boolOf("authenticated") ?: true,
            )
            "error" -> BridgeEvent.BridgeError(
                code = body.stringOf("code") ?: root.stringOf("code") ?: "bridge_error",
                message = redactSecrets(body.stringOf("message", "error") ?: root.stringOf("message") ?: "Unknown bridge error"),
                recoverable = body.boolOf("recoverable") ?: true,
            )
            "unknown.event" -> BridgeEvent.UnknownEvent(
                rawType = body.stringOf("rawType", "raw_type", "method", "originalType")
                    ?: root.stringOf("rawType", "raw_type", "method", "originalType")
                    ?: "unknown.event",
                payload = body.stringOf("payload")
                    ?: root.stringOf("payload")
                    ?: root["payload"]?.toString()
                    ?: body["raw"]?.toString()
                    ?: rawJson,
            )
            else -> BridgeEvent.UnknownEvent(
                rawType = eventType,
                payload = rawJson,
            )
        }
    }

    fun encodeCommand(type: String, payload: JsonObject = buildJsonObject {}): String {
        val envelope = buildJsonObject {
            put("type", type)
            for ((key, value) in payload) {
                if (key != "type") {
                    put(key, value)
                }
            }
        }
        return envelope.toString()
    }

    fun encodeResumeSession(
        sessionId: String,
        cwd: String? = null,
        modelId: String? = null,
        effort: EffortLevel? = null,
        mode: AgentMode? = null,
    ): String = encodeCommand(
        type = "session.resume",
        payload = buildJsonObject {
            put("sessionId", sessionId)
            if (!cwd.isNullOrBlank()) put("cwd", cwd)
            if (!modelId.isNullOrBlank()) put("modelId", modelId)
            if (effort != null) put("effort", effort.wireValue)
            if (mode != null) put("mode", mode.wireValue)
        },
    )

    fun encodeRenameSession(sessionId: String, title: String): String = encodeCommand(
        type = "session.rename",
        payload = buildJsonObject {
            put("sessionId", sessionId)
            put("title", title)
        },
    )

    fun encodeDeleteSession(sessionId: String): String = encodeCommand(
        type = "session.delete",
        payload = buildJsonObject {
            put("sessionId", sessionId)
        },
    )

    fun encodeSendPrompt(
        sessionId: String?,
        prompt: String,
        modelId: String? = null,
        effort: EffortLevel? = null,
        mode: AgentMode? = null,
        attachments: List<ImageAttachment> = emptyList(),
    ): String = encodeCommand(
        type = "session.prompt",
        payload = buildJsonObject {
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
            if (attachments.isEmpty()) {
                put("prompt", prompt)
            } else {
                putJsonArray("prompt") {
                    for (att in attachments) {
                        addJsonObject {
                            put("type", "image")
                            put("data", att.base64Data)
                            put("mimeType", att.mimeType)
                        }
                    }
                    addJsonObject {
                        put("type", "text")
                        put("text", prompt.ifBlank { DEFAULT_IMAGE_PROMPT_TEXT })
                    }
                }
            }
            if (!modelId.isNullOrBlank()) put("modelId", modelId)
            if (effort != null) put("effort", effort.wireValue)
            if (mode != null) put("mode", mode.wireValue)
        },
    )

    private const val DEFAULT_IMAGE_PROMPT_TEXT: String = "Analyze the attached image(s)."

    private fun parseStateSync(root: JsonObject, body: JsonObject): BridgeEvent.StateSync {
        val sessions = parseSessionsArray(body["sessions"] ?: root["sessions"])
        val commands = parseCommandsArray(
            body["commands"] ?: root["commands"] ?: body["availableCommands"] ?: root["availableCommands"],
        )
        val orchestratorObj = (body["orchestrator"] as? JsonObject) ?: (root["orchestrator"] as? JsonObject)
        val orchestrator = if (orchestratorObj != null) {
            OrchestratorConfig(
                planner = orchestratorObj.stringOf("planner").orEmpty().trim(),
                executor = orchestratorObj.stringOf("executor").orEmpty().trim(),
            )
        } else {
            OrchestratorConfig()
        }
        val rawEffort = body.stringOf("effort", "reasoningEffort", "reasoning_effort")
        return BridgeEvent.StateSync(
            sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id"),
            cwd = body.stringOf("cwd").orEmpty(),
            modelId = body.stringOf("modelId", "model_id", "model").orEmpty(),
            effort = EffortLevel.fromWireValue(rawEffort),
            hasEffort = !rawEffort.isNullOrBlank(),
            mode = AgentMode.fromWireValue(body.stringOf("mode", "agentMode", "agent_mode")),
            orchestrator = orchestrator,
            authenticated = body.boolOf("authenticated") ?: false,
            agyVersion = body.stringOf("agyVersion", "agy_version").orEmpty(),
            sessions = sessions,
            commands = commands,
        )
    }

    private fun parseConfigUpdated(root: JsonObject, body: JsonObject): BridgeEvent.ConfigUpdated {
        var optModel = ""
        var optEffort: String? = null
        var optMode: String? = null

        val configArray = (body["configOptions"] as? JsonArray)
            ?: (root["configOptions"] as? JsonArray)
            ?: (body["options"] as? JsonArray)
            ?: (root["options"] as? JsonArray)
        if (configArray != null) {
            for (elem in configArray) {
                val obj = elem as? JsonObject ?: continue
                val id = (obj.stringOf("id", "category") ?: "").trim().lowercase()
                val currentVal = obj.stringOf("currentValue", "current_value", "value")?.trim().orEmpty()
                if (currentVal.isEmpty()) continue
                when (id) {
                    "model" -> optModel = currentVal
                    "thought_level", "effort" -> optEffort = currentVal
                    "mode" -> optMode = currentVal
                }
            }
        }

        val flatModel = body.stringOf("modelId", "model_id", "model")
            ?: root.stringOf("modelId", "model_id", "model")
            ?: ""
        val flatEffort = body.stringOf("effort", "reasoningEffort", "reasoning_effort", "thoughtLevel", "thought_level")
            ?: root.stringOf("effort", "reasoningEffort", "reasoning_effort", "thoughtLevel", "thought_level")
        val flatMode = body.stringOf("mode", "modeId", "mode_id", "currentModeId", "agentMode", "agent_mode")
            ?: root.stringOf("mode", "modeId", "mode_id", "currentModeId", "agentMode", "agent_mode")
        val orchestratorObj = (body["orchestrator"] as? JsonObject) ?: (root["orchestrator"] as? JsonObject)
        val orchestrator = orchestratorObj?.let {
            OrchestratorConfig(
                planner = it.stringOf("planner").orEmpty().trim(),
                executor = it.stringOf("executor").orEmpty().trim(),
            )
        }

        val resolvedModel = flatModel.trim().ifBlank { optModel }
        val resolvedEffortStr = optEffort?.takeIf { it.isNotBlank() } ?: flatEffort?.takeIf { it.isNotBlank() }
        val resolvedModeStr = optMode?.takeIf { it.isNotBlank() } ?: flatMode?.takeIf { it.isNotBlank() }

        return BridgeEvent.ConfigUpdated(
            sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
            modelId = resolvedModel,
            effort = resolvedEffortStr?.let { EffortLevel.fromWireValue(it) },
            mode = resolvedModeStr?.let { AgentMode.fromWireValue(it) },
            orchestrator = orchestrator,
        )
    }

    private fun parseCommandsArray(element: JsonElement?): ImmutableList<SlashCommand> {
        val arr = element as? JsonArray ?: return persistentListOf()
        return arr.mapNotNull { item ->
            val obj = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val rawName = obj.stringOf("name", "command")?.trim()?.trimStart('/').orEmpty()
            if (rawName.isEmpty()) return@mapNotNull null
            val inputObj = obj["input"] as? JsonObject
            val hint = obj.stringOf("inputHint", "input_hint")
                ?: inputObj?.stringOf("hint")
                ?: ""
            SlashCommand(
                name = rawName,
                description = obj.stringOf("description").orEmpty().trim(),
                inputHint = hint.trim(),
            )
        }.toImmutableList()
    }

    private fun parseToolCall(root: JsonObject, body: JsonObject): BridgeEvent.ToolCall {
        val callId = body.stringOf("callId", "call_id", "toolCallId", "id").orEmpty()
        val name = body.stringOf("name", "toolName", "tool_name", "tool") ?: "tool"
        val argsElem = body["arguments"] ?: body["args"] ?: body["input"]
        val argsSummary = body.stringOf("argumentsSummary", "arguments_summary", "summary")
            ?: argsElem?.let { if (it is JsonPrimitive) it.contentOrNull.orEmpty() else it.toString() }.orEmpty()
        val status = ToolCallStatus.fromWireValue(body.stringOf("status"))
        return BridgeEvent.ToolCall(
            sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
            item = ToolCallItem(
                callId = callId,
                name = name,
                title = body.stringOf("title").orEmpty(),
                argumentsSummary = argsSummary,
                output = body.stringOf("output").orEmpty(),
                diff = body.stringOf("diff"),
                status = status,
                isError = body.boolOf("isError", "is_error") ?: (status == ToolCallStatus.FAILED),
            ),
        )
    }

    private fun parseToolResult(root: JsonObject, body: JsonObject): BridgeEvent.ToolResult {
        val isError = body.boolOf("isError", "is_error") ?: false
        val statusStr = body.stringOf("status")
        val status = if (statusStr != null) {
            ToolCallStatus.fromWireValue(statusStr)
        } else if (isError) {
            ToolCallStatus.FAILED
        } else {
            ToolCallStatus.COMPLETED
        }
        return BridgeEvent.ToolResult(
            sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
            callId = body.stringOf("callId", "call_id", "toolCallId", "id").orEmpty(),
            name = body.stringOf("name", "toolName", "tool_name", "kind").orEmpty(),
            title = body.stringOf("title").orEmpty(),
            output = body.stringOf("output", "result", "content").orEmpty(),
            diff = body.stringOf("diff"),
            isError = isError,
            status = status,
        )
    }

    private fun parsePermissionRequest(root: JsonObject, body: JsonObject): BridgeEvent.PermissionRequestEvent {
        val toolCallObj = body["toolCall"] as? JsonObject
        val optionsArray = body["options"] as? JsonArray
        val options = optionsArray?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val optionId = obj.stringOf("optionId", "option_id", "id") ?: return@mapNotNull null
            PermissionOption(
                optionId = optionId,
                label = obj.stringOf("label", "name") ?: optionId,
                kind = obj.stringOf("kind").orEmpty(),
            )
        }?.toImmutableList() ?: persistentListOf()

        val request = PermissionRequest(
            requestId = body.stringOf("requestId", "request_id", "id").orEmpty(),
            sessionId = body.stringOf("sessionId", "session_id") ?: root.stringOf("sessionId", "session_id").orEmpty(),
            toolCallId = body.stringOf("toolCallId", "tool_call_id")
                ?: toolCallObj?.stringOf("toolCallId", "callId", "id").orEmpty(),
            toolName = body.stringOf("toolName", "tool_name", "name", "tool")
                ?: toolCallObj?.stringOf("title", "name", "kind")
                ?: "tool",
            summary = body.stringOf("summary", "description", "message")
                ?: toolCallObj?.stringOf("title").orEmpty(),
            commandOrPath = body.stringOf("commandOrPath", "command", "path").orEmpty(),
            diff = body.stringOf("diff"),
            options = options,
        )
        return BridgeEvent.PermissionRequestEvent(request = request)
    }

    private fun parseContextUsage(obj: JsonObject): ContextUsage {
        val input = obj.longOf("inputTokens", "input_tokens") ?: 0L
        val cacheRead = obj.longOf("cacheReadTokens", "cache_read_tokens") ?: 0L
        val output = obj.longOf("outputTokens", "output_tokens") ?: 0L
        val total = obj.longOf("totalTokens", "total_tokens") ?: (input + cacheRead + output)
        val max = obj.longOf("maxTokens", "max_tokens") ?: DEFAULT_MAX_CONTEXT_TOKENS
        return ContextUsage(
            inputTokens = input,
            cacheReadTokens = cacheRead,
            outputTokens = output,
            totalTokens = total,
            maxTokens = max,
        )
    }

    data class SessionHistoryResult(
        val sessionId: String,
        val found: Boolean,
        val mtimeMs: Long,
        val messages: ImmutableList<ChatMessage>,
        val usage: ContextUsage?,
    )

    fun parseSessionHistory(rawJson: String): SessionHistoryResult {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val sid = root.stringOf("sessionId").orEmpty()
        val found = root.boolOf("found") ?: false
        val mtimeMs = root.longOf("mtimeMs") ?: 0L
        val usageObj = root["usage"] as? JsonObject
        val usage = usageObj?.let(::parseContextUsage)
        val rawArr = root["messages"] as? JsonArray ?: JsonArray(emptyList())
        val messages = rawArr.mapNotNull { elem ->
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = obj.stringOf("id") ?: return@mapNotNull null
            val role = when (obj.stringOf("role")?.lowercase()) {
                "user" -> MessageRole.USER
                "system" -> MessageRole.SYSTEM
                else -> MessageRole.ASSISTANT
            }
            val rawTools = obj["toolCalls"] as? JsonArray
            val tools = rawTools?.mapNotNull { tElem ->
                val tObj = runCatching { tElem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val callId = tObj.stringOf("callId") ?: return@mapNotNull null
                ToolCallItem(
                    callId = callId,
                    name = tObj.stringOf("name") ?: "tool",
                    title = tObj.stringOf("title").orEmpty(),
                    argumentsSummary = tObj.stringOf("argumentsSummary").orEmpty(),
                    output = tObj.stringOf("output").orEmpty(),
                    diff = tObj.stringOf("diff"),
                    status = ToolCallStatus.fromWireValue(tObj.stringOf("status")),
                    isError = tObj.boolOf("isError") ?: false,
                )
            }?.toImmutableList() ?: persistentListOf()
            ChatMessage(
                id = id,
                role = role,
                text = obj.stringOf("text").orEmpty(),
                thought = obj.stringOf("thought").orEmpty(),
                isThoughtComplete = true,
                toolCalls = tools,
                timestampMs = obj.longOf("timestampMs") ?: 0L,
                isStreaming = false,
            )
        }.toImmutableList()
        return SessionHistoryResult(
            sessionId = sid,
            found = found,
            mtimeMs = mtimeMs,
            messages = messages,
            usage = usage,
        )
    }

    private fun parseQuotaBuckets(element: JsonElement?): ImmutableList<QuotaBucket> {
        val arr = element as? JsonArray ?: return persistentListOf()
        return arr.mapNotNull { elem ->
            runCatching { json.decodeFromJsonElement(QuotaBucket.serializer(), elem) }.getOrNull()
        }.toImmutableList()
    }

    private fun parseSessionsArray(element: JsonElement?): ImmutableList<SessionSummary> {
        val arr = element as? JsonArray ?: return persistentListOf()
        return arr.mapNotNull { item ->
            val obj = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val sessionId = obj.stringOf("sessionId", "session_id", "id") ?: return@mapNotNull null
            SessionSummary(
                sessionId = sessionId,
                cwd = obj.stringOf("cwd").orEmpty(),
                title = obj.stringOf("title").orEmpty(),
                updatedAt = obj.stringOf("updatedAt", "updated_at").orEmpty(),
            )
        }.toImmutableList()
    }

    private fun JsonObject.stringOf(vararg keys: String): String? {
        for (key in keys) {
            val primitive = this[key] as? JsonPrimitive ?: continue
            val value = primitive.contentOrNull
            if (value != null) return value
        }
        return null
    }

    private fun JsonObject.longOf(vararg keys: String): Long? {
        for (key in keys) {
            val primitive = this[key] as? JsonPrimitive ?: continue
            val value = primitive.longOrNull ?: primitive.intOrNull?.toLong()
            if (value != null) return value
        }
        return null
    }

    private fun JsonObject.intOf(vararg keys: String): Int? {
        for (key in keys) {
            val primitive = this[key] as? JsonPrimitive ?: continue
            val value = primitive.intOrNull ?: primitive.longOrNull?.toInt()
            if (value != null) return value
        }
        return null
    }

    private fun JsonObject.boolOf(vararg keys: String): Boolean? {
        for (key in keys) {
            val primitive = this[key] as? JsonPrimitive ?: continue
            val value = primitive.booleanOrNull
            if (value != null) return value
        }
        return null
    }
}
