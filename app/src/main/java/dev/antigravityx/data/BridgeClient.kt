package dev.antigravityx.data

import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.AuthLoginResponse
import dev.antigravityx.model.AuthSubmitResponse
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.HealthStatus
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.PermissionDecision
import dev.antigravityx.model.QuotaBucket
import dev.antigravityx.model.SwarmSnapshot
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.Closeable
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

class BridgeClient(
    token: String = "",
    port: Int = BridgeProtocol.DEFAULT_PORT,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    httpClient: OkHttpClient? = null,
) : Closeable {

    init {
        require(port in 1..65535) { "Bridge port must be between 1 and 65535" }
    }

    private val tokenRef = AtomicReference(token.trim())
    private val portRef = AtomicInteger(port)
    private val shouldReconnect = AtomicBoolean(false)
    private val isClosed = AtomicBoolean(false)
    private val isAppBackgrounded = AtomicBoolean(false)
    private val reconnectAttempt = AtomicInteger(0)
    private val activeSocket = AtomicReference<WebSocket?>(null)
    private val reconnectLock = Any()
    private var reconnectJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val baseHttpClient: OkHttpClient = httpClient ?: OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val wsHttpClient: OkHttpClient = baseHttpClient.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<BridgeEvent>(
        replay = 0,
        extraBufferCapacity = 256,
    )
    val events: SharedFlow<BridgeEvent> = _events.asSharedFlow()

    fun updateToken(newToken: String) {
        tokenRef.set(newToken.trim())
    }

    fun setAppBackgrounded(backgrounded: Boolean) {
        val changed = isAppBackgrounded.getAndSet(backgrounded) != backgrounded
        if (changed && activeSocket.get() != null) {
            scope.launch {
                sendWsCommand(
                    type = "client.lifecycle",
                    payload = buildJsonObject {
                        put("background", backgrounded)
                    },
                )
            }
        }
        if (!backgrounded && shouldReconnect.get() && !isClosed.get() && activeSocket.get() == null) {
            connectWebSocket()
        }
    }

    fun updatePort(newPort: Int) {
        require(newPort in 1..65535) { "Bridge port must be between 1 and 65535" }
        portRef.set(newPort)
    }

    fun buildHttpUrl(path: String, queryParams: Map<String, String> = emptyMap()): String {
        val cleanPath = path.trimStart('/')
        val builder = HttpUrl.Builder()
            .scheme("http")
            .host(BridgeProtocol.LOOPBACK_HOST)
            .port(portRef.get())
        if (cleanPath.isNotEmpty()) {
            builder.addPathSegments(cleanPath)
        }
        for ((k, v) in queryParams) {
            builder.addQueryParameter(k, v)
        }
        return builder.build().toString()
    }

    fun buildWebSocketUrl(): String {
        val currentToken = tokenRef.get()
        val base = "ws://${BridgeProtocol.LOOPBACK_HOST}:${portRef.get()}/ws"
        return if (currentToken.isNotEmpty()) {
            val encoded = URLEncoder.encode(currentToken, StandardCharsets.UTF_8.name())
            "$base?${BridgeProtocol.TOKEN_QUERY_PARAM}=$encoded"
        } else {
            base
        }
    }

    suspend fun fetchHealth(): Result<HealthStatus> = executeGet(
        path = "health",
        parser = BridgeProtocol::parseHealth,
    )

    suspend fun fetchModels(): Result<ImmutableList<ModelInfo>> = executeGet(
        path = "models",
        parser = BridgeProtocol::parseModels,
    )

    suspend fun fetchStats(days: Int = 30): Result<OverviewStats> {
        val params = if (days > 0) mapOf("days" to days.toString()) else mapOf("days" to "0")
        return executeGet(
            path = "stats",
            queryParams = params,
            parser = BridgeProtocol::parseStats,
        )
    }

    suspend fun fetchQuota(forceRefresh: Boolean = false): Result<List<QuotaBucket>> = executeGet(
        path = "quota",
        queryParams = if (forceRefresh) mapOf("refresh" to "1") else emptyMap(),
        parser = { rawJson ->
            val dto = BridgeProtocol.parseQuota(rawJson)
            if (!dto.ok) {
                throw IOException(dto.error?.takeIf { it.isNotBlank() } ?: "Failed to fetch agy quota")
            }
            dto.buckets
        },
    )

    suspend fun fetchSwarm(sessionId: String? = null): Result<SwarmSnapshot?> = executeGet(
        path = "swarm",
        queryParams = if (!sessionId.isNullOrBlank()) mapOf("sessionId" to sessionId) else emptyMap(),
        parser = BridgeProtocol::parseSwarmResponse,
    )

    suspend fun fetchSessionHistory(
        sessionId: String,
        limit: Int = 60,
    ): Result<BridgeProtocol.SessionHistoryResult> = executeGet(
        path = "sessions/history",
        queryParams = mapOf(
            "sessionId" to sessionId.trim(),
            "limit" to limit.coerceIn(1, 200).toString(),
        ),
        parser = BridgeProtocol::parseSessionHistory,
    )

    suspend fun startOAuthLogin(force: Boolean = false): Result<AuthLoginResponse> = withContext(ioDispatcher) {
        runCatching {
            val payload = if (force) """{"force":true}""" else "{}"
            val request = newAuthorizedRequestBuilder(buildHttpUrl("auth/login"))
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            baseHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Bridge HTTP ${response.code} on /auth/login")
                }
                BridgeProtocol.parseAuthLogin(body)
            }
        }.recoverCatching { throw sanitizeThrowable(it) }
    }

    suspend fun cancelOAuthLogin(): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val request = newAuthorizedRequestBuilder(buildHttpUrl("auth/cancel"))
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
            baseHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful && response.code != 404) {
                    throw IOException("Bridge HTTP ${response.code} on /auth/cancel")
                }
            }
        }.recoverCatching { throw sanitizeThrowable(it) }
    }

    suspend fun submitOAuthCode(code: String): Result<AuthSubmitResponse> = withContext(ioDispatcher) {
        runCatching {
            val payload = buildJsonObject {
                put("code", code.trim())
            }.toString()
            val request = newAuthorizedRequestBuilder(buildHttpUrl("auth/code"))
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            baseHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val parsedErr = runCatching { BridgeProtocol.parseAuthSubmit(body) }.getOrNull()
                    if (parsedErr != null && parsedErr.error.isNotBlank()) {
                        return@runCatching parsedErr
                    }
                    throw IOException("Bridge HTTP ${response.code} on /auth/code")
                }
                BridgeProtocol.parseAuthSubmit(body)
            }
        }.recoverCatching { throw sanitizeThrowable(it) }
    }

    suspend fun refreshAuthAndQuota(): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val request = newAuthorizedRequestBuilder(buildHttpUrl("auth/refresh"))
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
            baseHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code == 409) {
                        throw IOException("Turn currently active; wait for turn completion before syncing auth.")
                    }
                    throw IOException("Bridge HTTP ${response.code} on /auth/refresh")
                }
            }
        }.recoverCatching { throw sanitizeThrowable(it) }
    }

    fun connectWebSocket() {
        if (isClosed.get()) return
        shouldReconnect.set(true)
        synchronized(reconnectLock) {
            reconnectJob?.cancel()
            reconnectJob = null
        }
        if (activeSocket.get() == null) {
            reconnectAttempt.set(0)
            openWebSocketInternal()
        }
    }

    fun disconnect() {
        shouldReconnect.set(false)
        synchronized(reconnectLock) {
            reconnectJob?.cancel()
            reconnectJob = null
        }
        reconnectAttempt.set(0)
        activeSocket.getAndSet(null)?.close(1000, "Client disconnect")
        _connectionState.value = ConnectionState.Disconnected
    }

    suspend fun sendPrompt(
        sessionId: String?,
        prompt: String,
        modelId: String? = null,
        effort: EffortLevel? = null,
        mode: AgentMode? = null,
        attachments: List<ImageAttachment> = emptyList(),
    ): Boolean = sendEncodedWsCommand(
        BridgeProtocol.encodeSendPrompt(
            sessionId = sessionId,
            prompt = prompt,
            modelId = modelId,
            effort = effort,
            mode = mode,
            attachments = attachments,
        ),
    )

    suspend fun cancelTurn(sessionId: String? = null): Boolean = sendWsCommand(
        type = "session.cancel",
        payload = buildJsonObject {
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
        },
    )

    suspend fun respondPermission(
        requestId: String,
        decision: PermissionDecision,
        optionId: String? = null,
        sessionId: String? = null,
    ): Boolean = sendWsCommand(
        type = "permission.respond",
        payload = buildJsonObject {
            put("requestId", requestId)
            put("decision", decision.wireValue)
            if (!optionId.isNullOrBlank()) put("optionId", optionId)
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
        },
    )

    suspend fun listSessions(cwd: String? = null): Boolean = sendWsCommand(
        type = "session.list",
        payload = buildJsonObject {
            if (!cwd.isNullOrBlank()) put("cwd", cwd)
        },
    )

    suspend fun newSession(
        cwd: String? = null,
        modelId: String? = null,
        effort: EffortLevel? = null,
        mode: AgentMode? = null,
    ): Boolean = sendWsCommand(
        type = "session.new",
        payload = buildJsonObject {
            if (!cwd.isNullOrBlank()) put("cwd", cwd)
            if (!modelId.isNullOrBlank()) put("modelId", modelId)
            if (effort != null) put("effort", effort.wireValue)
            if (mode != null) put("mode", mode.wireValue)
        },
    )

    suspend fun loadSession(
        sessionId: String,
        cwd: String? = null,
        modelId: String? = null,
        effort: EffortLevel? = null,
        mode: AgentMode? = null,
    ): Boolean = sendWsCommand(
        type = "session.load",
        payload = buildJsonObject {
            put("sessionId", sessionId)
            if (!cwd.isNullOrBlank()) put("cwd", cwd)
            if (!modelId.isNullOrBlank()) put("modelId", modelId)
            if (effort != null) put("effort", effort.wireValue)
            if (mode != null) put("mode", mode.wireValue)
        },
    )

    suspend fun resumeSession(
        sessionId: String,
        cwd: String? = null,
        modelId: String? = null,
        effort: EffortLevel? = null,
        mode: AgentMode? = null,
    ): Boolean = sendEncodedWsCommand(
        BridgeProtocol.encodeResumeSession(
            sessionId = sessionId,
            cwd = cwd,
            modelId = modelId,
            effort = effort,
            mode = mode,
        ),
    )

    suspend fun renameSession(
        sessionId: String,
        title: String,
    ): Boolean = sendEncodedWsCommand(
        BridgeProtocol.encodeRenameSession(sessionId = sessionId, title = title),
    )

    suspend fun deleteSession(
        sessionId: String,
    ): Boolean = sendEncodedWsCommand(
        BridgeProtocol.encodeDeleteSession(sessionId = sessionId),
    )

    suspend fun updateSessionConfig(
        sessionId: String? = null,
        modelId: String? = null,
        effort: EffortLevel? = null,
        mode: AgentMode? = null,
        orchestrator: OrchestratorConfig? = null,
    ): Boolean = sendWsCommand(
        type = "session.config",
        payload = buildJsonObject {
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
            if (!modelId.isNullOrBlank()) put("modelId", modelId)
            if (effort != null) put("effort", effort.wireValue)
            if (mode != null) put("mode", mode.wireValue)
            if (orchestrator != null && (orchestrator.planner.isNotBlank() || orchestrator.executor.isNotBlank())) {
                put(
                    "orchestrator",
                    buildJsonObject {
                        if (orchestrator.planner.isNotBlank()) put("planner", orchestrator.planner)
                        if (orchestrator.executor.isNotBlank()) put("executor", orchestrator.executor)
                    },
                )
            }
        },
    )

    override fun close() {
        if (!isClosed.compareAndSet(false, true)) return
        disconnect()
        scope.cancel()
    }

    private suspend fun <T> executeGet(
        path: String,
        queryParams: Map<String, String> = emptyMap(),
        parser: (String) -> T,
    ): Result<T> = withContext(ioDispatcher) {
        runCatching {
            val request = newAuthorizedRequestBuilder(buildHttpUrl(path, queryParams))
                .get()
                .build()
            baseHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Bridge HTTP ${response.code} on /$path")
                }
                parser(body)
            }
        }.recoverCatching { throw sanitizeThrowable(it) }
    }

    private suspend fun sendWsCommand(type: String, payload: JsonObject): Boolean =
        sendEncodedWsCommand(BridgeProtocol.encodeCommand(type, payload))

    private suspend fun sendEncodedWsCommand(encoded: String): Boolean = withContext(ioDispatcher) {
        val socket = activeSocket.get() ?: return@withContext false
        socket.send(encoded)
    }

    private fun openWebSocketInternal() {
        if (isClosed.get() || !shouldReconnect.get()) return
        _connectionState.value = ConnectionState.Connecting
        val request = newAuthorizedRequestBuilder(buildWebSocketUrl()).build()
        val socket = wsHttpClient.newWebSocket(request, socketListener)
        val previous = activeSocket.getAndSet(socket)
        previous?.cancel()
    }

    private val socketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (activeSocket.get() != webSocket) {
                webSocket.close(1000, "Superseded")
                return
            }
            reconnectAttempt.set(0)
            _connectionState.value = ConnectionState.Ready
            if (isAppBackgrounded.get()) {
                webSocket.send(
                    BridgeProtocol.encodeCommand(
                        type = "client.lifecycle",
                        payload = buildJsonObject { put("background", true) },
                    ),
                )
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (activeSocket.get() != webSocket) return
            val event = BridgeProtocol.parseEvent(text)
            if (event is BridgeEvent.StateSync && event.authenticated) {
                _connectionState.value = ConnectionState.Ready
            }
            _events.tryEmit(event)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, reason)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (!activeSocket.compareAndSet(webSocket, null)) return
            if (shouldReconnect.get() && !isClosed.get()) {
                scheduleReconnect(code = "ws_closed_$code", message = "Bridge connection closed")
            } else {
                _connectionState.value = ConnectionState.Disconnected
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!activeSocket.compareAndSet(webSocket, null)) return
            val httpCode = response?.code
            if (httpCode == 401 || httpCode == 403) {
                shouldReconnect.set(false)
                _connectionState.value = ConnectionState.Error(
                    code = "unauthorized",
                    message = "Bridge rejected local session token",
                )
                return
            }
            val safeMessage = BridgeProtocol.redactSecrets(t.message).ifBlank { "Bridge unreachable on loopback" }
            if (shouldReconnect.get() && !isClosed.get()) {
                scheduleReconnect(code = "ws_failure", message = safeMessage)
            } else {
                _connectionState.value = ConnectionState.Error(code = "ws_failure", message = safeMessage)
            }
        }
    }

    private fun scheduleReconnect(code: String, message: String) {
        val attempt = reconnectAttempt.getAndIncrement()
        val delayMs = if (isAppBackgrounded.get()) MAX_BACKOFF_MS else computeBackoffMs(attempt)
        _connectionState.value = if (attempt < 3) {
            ConnectionState.Connecting
        } else {
            ConnectionState.Error(code = code, message = message)
        }
        synchronized(reconnectLock) {
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(delayMs)
                if (isActive && shouldReconnect.get() && !isClosed.get() && activeSocket.get() == null) {
                    openWebSocketInternal()
                }
            }
        }
    }

    private fun newAuthorizedRequestBuilder(url: String): Request.Builder {
        val builder = Request.Builder().url(url)
        val token = tokenRef.get()
        if (token.isNotEmpty()) {
            builder.header(BridgeProtocol.TOKEN_HEADER, token)
        }
        return builder
    }

    private fun sanitizeThrowable(throwable: Throwable): IOException {
        val safeMessage = BridgeProtocol.redactSecrets(throwable.message).ifBlank { "Bridge request failed" }
        return IOException(safeMessage)
    }

    companion object {
        private const val INITIAL_BACKOFF_MS: Long = 1_000L
        private const val MAX_BACKOFF_MS: Long = 30_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun computeBackoffMs(attempt: Int): Long {
            val safeAttempt = attempt.coerceIn(0, 10)
            val multiplier = 1L shl safeAttempt
            return min(INITIAL_BACKOFF_MS * multiplier, MAX_BACKOFF_MS)
        }
    }
}
