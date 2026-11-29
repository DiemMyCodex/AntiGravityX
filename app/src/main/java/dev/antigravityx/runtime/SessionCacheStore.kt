package dev.antigravityx.runtime

import android.content.Context
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

@Serializable
data class CachedToolCallDto(
    val callId: String,
    val name: String,
    val title: String = "",
    val argumentsSummary: String = "",
    val output: String = "",
    val diff: String? = null,
    val status: String = "completed",
    val isError: Boolean = false,
)

@Serializable
data class CachedMessageDto(
    val id: String,
    val role: String,
    val text: String = "",
    val thought: String = "",
    val isThoughtComplete: Boolean = true,
    val toolCalls: List<CachedToolCallDto> = emptyList(),
    val timestampMs: Long = 0L,
    val isError: Boolean = false,
)

@Serializable
data class CachedSessionDto(
    val sessionId: String,
    val title: String = "",
    val messages: List<CachedMessageDto> = emptyList(),
    val contextUsage: ContextUsage = ContextUsage(),
    val updatedAtMs: Long = 0L,
)

data class CachedSessionSnapshot(
    val sessionId: String,
    val title: String,
    val messages: ImmutableList<ChatMessage>,
    val contextUsage: ContextUsage,
    val updatedAtMs: Long,
)

object SessionCacheStore {
    private const val MAX_CACHED_SESSIONS: Int = 8
    private const val MAX_CACHED_MESSAGES: Int = 60
    private const val MAX_TOOL_TEXT_CHARS: Int = 2048
    private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9._-]{3,80}$")
    private val cacheJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val ioLock = Any()

    fun read(context: Context, sessionId: String): CachedSessionSnapshot? =
        read(AgxPaths.sessionCacheDir(context.applicationContext), sessionId)

    fun read(cacheDir: File, sessionId: String): CachedSessionSnapshot? {
        val file = resolveSessionFile(cacheDir, sessionId) ?: return null
        return synchronized(ioLock) {
            runCatching {
                if (!file.exists() || !file.isFile) return@runCatching null
                val raw = file.readText(StandardCharsets.UTF_8)
                if (raw.isBlank()) return@runCatching null
                val dto = cacheJson.decodeFromString(CachedSessionDto.serializer(), raw)
                if (dto.messages.isEmpty()) return@runCatching null
                val mappedMessages = dto.messages.map { m ->
                    val role = when (m.role.lowercase()) {
                        "user" -> MessageRole.USER
                        "system" -> MessageRole.SYSTEM
                        else -> MessageRole.ASSISTANT
                    }
                    ChatMessage(
                        id = m.id,
                        role = role,
                        text = m.text,
                        thought = m.thought,
                        isThoughtComplete = m.isThoughtComplete,
                        toolCalls = m.toolCalls.map { t ->
                            ToolCallItem(
                                callId = t.callId,
                                name = t.name,
                                title = t.title,
                                argumentsSummary = t.argumentsSummary,
                                output = t.output,
                                diff = t.diff,
                                status = ToolCallStatus.fromWireValue(t.status),
                                isError = t.isError,
                            )
                        }.toImmutableList(),
                        timestampMs = m.timestampMs,
                        isStreaming = false,
                        isError = m.isError,
                    )
                }.toImmutableList()
                CachedSessionSnapshot(
                    sessionId = dto.sessionId,
                    title = dto.title,
                    messages = mappedMessages,
                    contextUsage = dto.contextUsage,
                    updatedAtMs = dto.updatedAtMs,
                )
            }.getOrNull()
        }
    }

    fun write(
        context: Context,
        sessionId: String,
        title: String,
        messages: List<ChatMessage>,
        contextUsage: ContextUsage,
    ) {
        write(
            cacheDir = AgxPaths.sessionCacheDir(context.applicationContext),
            sessionId = sessionId,
            title = title,
            messages = messages,
            contextUsage = contextUsage,
        )
    }

    fun write(
        cacheDir: File,
        sessionId: String,
        title: String,
        messages: List<ChatMessage>,
        contextUsage: ContextUsage,
    ) {
        val file = resolveSessionFile(cacheDir, sessionId) ?: return
        if (messages.isEmpty()) return
        val recent = if (messages.size > MAX_CACHED_MESSAGES) {
            messages.takeLast(MAX_CACHED_MESSAGES)
        } else {
            messages
        }
        val dto = CachedSessionDto(
            sessionId = sessionId.trim(),
            title = title.trim(),
            messages = recent.map { m ->
                CachedMessageDto(
                    id = m.id,
                    role = m.role.name.lowercase(),
                    text = m.text,
                    thought = m.thought,
                    isThoughtComplete = true,
                    toolCalls = m.toolCalls.map { t ->
                        CachedToolCallDto(
                            callId = t.callId,
                            name = t.name,
                            title = t.title,
                            argumentsSummary = t.argumentsSummary,
                            output = capText(t.output),
                            diff = t.diff?.let(::capText),
                            status = if (t.status == ToolCallStatus.RUNNING || t.status == ToolCallStatus.PENDING_APPROVAL) {
                                ToolCallStatus.COMPLETED.wireValue
                            } else {
                                t.status.wireValue
                            },
                            isError = t.isError,
                        )
                    },
                    timestampMs = m.timestampMs,
                    isError = m.isError,
                )
            },
            contextUsage = contextUsage,
            updatedAtMs = System.currentTimeMillis(),
        )
        synchronized(ioLock) {
            runCatching {
                cacheDir.mkdirs()
                val encoded = cacheJson.encodeToString(CachedSessionDto.serializer(), dto)
                val tmp = File(cacheDir, "${file.name}.${UUID.randomUUID()}.tmp")
                tmp.writeText(encoded, StandardCharsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(encoded, StandardCharsets.UTF_8)
                    tmp.delete()
                }
                pruneOldEntries(cacheDir)
            }
        }
    }

    fun remove(context: Context, sessionId: String) {
        remove(AgxPaths.sessionCacheDir(context.applicationContext), sessionId)
    }

    fun remove(cacheDir: File, sessionId: String) {
        val file = resolveSessionFile(cacheDir, sessionId) ?: return
        synchronized(ioLock) {
            runCatching { file.delete() }
        }
    }

    private fun resolveSessionFile(cacheDir: File, sessionId: String): File? {
        val cleaned = sessionId.trim()
        if (!SAFE_ID_REGEX.matches(cleaned)) return null
        return File(cacheDir, "$cleaned.json")
    }

    private fun pruneOldEntries(cacheDir: File) {
        val entries = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
        if (entries.size <= MAX_CACHED_SESSIONS) return
        entries.sortByDescending { it.lastModified() }
        for (stale in entries.drop(MAX_CACHED_SESSIONS)) {
            runCatching { stale.delete() }
        }
    }

    private fun capText(raw: String): String =
        if (raw.length <= MAX_TOOL_TEXT_CHARS) raw else raw.take(MAX_TOOL_TEXT_CHARS)
}
