package dev.antigravityx.data

import dev.antigravityx.model.AgentMode
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ImageAttachment
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.PermissionDecision
import dev.antigravityx.model.ToolCallStatus
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class BridgeProtocolTest {

    @Test
    fun parseHealth_parsesValidPayloadAndIgnoresUnknownFields() {
        val raw = """
            {
              "ok": true,
              "agyVersion": "1.5.18",
              "protocolVersion": 1,
              "authenticated": true,
              "futureFieldV159": "ignored"
            }
        """.trimIndent()

        val health = BridgeProtocol.parseHealth(raw)

        assertTrue(health.ok)
        assertEquals("1.5.18", health.agyVersion)
        assertEquals(1, health.protocolVersion)
        assertTrue(health.authenticated)
    }

    @Test
    fun parseModels_parsesLiveModelsWithBadgesAndUnknownKeys() {
        val raw = """
            {
              "models": [
                {
                  "id": "gemini-2.5-pro",
                  "label": "Gemini 2.5 Pro",
                  "family": "gemini",
                  "effort": "high",
                  "badge": "New",
                  "extraMeta": 42
                },
                {
                  "id": "claude-sonnet-4",
                  "label": "Claude Sonnet 4",
                  "family": "claude",
                  "effort": "xhigh",
                  "badge": null
                }
              ]
            }
        """.trimIndent()

        val models = BridgeProtocol.parseModels(raw)

        assertEquals(2, models.size)
        assertEquals("gemini-2.5-pro", models[0].id)
        assertEquals("New", models[0].badge)
        assertEquals(EffortLevel.HIGH, models[0].defaultEffort)
        assertEquals("claude-sonnet-4", models[1].id)
        assertEquals(EffortLevel.XHIGH, models[1].defaultEffort)
    }

    @Test
    fun parseStats_parsesOverviewMetricsAndHeatmap() {
        val raw = """
            {
              "conversations": 14,
              "messages": 218,
              "totalTokens": 778000,
              "activeDays": 9,
              "cacheHitRate": 0.742,
              "topModel": "gemini-2.5-pro",
              "bookEquivalent": 20.0,
              "heatmap": [
                { "date": "2026-11-25", "tokens": 45000, "level": 2 },
                { "date": "2026-11-26", "tokens": 120000, "level": 4 }
              ],
              "unrecognizedMetric": true
            }
        """.trimIndent()

        val stats = BridgeProtocol.parseStats(raw)

        assertEquals(14, stats.conversations)
        assertEquals(218, stats.messages)
        assertEquals(778_000L, stats.totalTokens)
        assertEquals(9, stats.activeDays)
        assertEquals(0.742, stats.cacheHitRate, 0.0001)
        assertEquals("gemini-2.5-pro", stats.topModel)
        assertEquals(20.0, stats.bookEquivalent, 0.0001)
        assertEquals(2, stats.heatmap.size)
        assertEquals("2026-11-26", stats.heatmap[1].date)
        assertEquals(4, stats.heatmap[1].clampedLevel)
    }

    @Test
    fun parseAuthLogin_parsesPendingOAuthUrl() {
        val raw = """
            {
              "status": "pending",
              "url": "https://accounts.google.com/o/oauth2/v2/auth?client_id=test"
            }
        """.trimIndent()

        val response = BridgeProtocol.parseAuthLogin(raw)

        assertEquals("pending", response.status)
        assertTrue(OAuthTabHelper.isValidOAuthUrl(response.url))
    }

    @Test
    fun parseEvent_stateSync() {
        val raw = """
            {
              "type": "state.sync",
              "sessionId": "sess-01",
              "cwd": "/root/workspaces/AntiGravityX",
              "modelId": "gemini-2.5-pro",
              "effort": "max",
              "mode": "plan",
              "authenticated": true,
              "agyVersion": "1.5.18",
              "sessions": [
                {
                  "sessionId": "sess-01",
                  "cwd": "/root/workspaces/AntiGravityX",
                  "title": "Build Optical UI",
                  "updatedAt": "2026-11-26T15:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val event = BridgeProtocol.parseEvent(raw) as BridgeEvent.StateSync

        assertEquals("sess-01", event.sessionId)
        assertEquals(EffortLevel.MAX, event.effort)
        assertEquals(AgentMode.PLAN, event.mode)
        assertTrue(event.authenticated)
        assertEquals(1, event.sessions.size)
        assertEquals("Build Optical UI", event.sessions[0].title)
    }

    @Test
    fun parseEvent_thoughtAndTextDeltas() {
        val thought = BridgeProtocol.parseEvent(
            """{"type":"thought.delta","sessionId":"s1","messageId":"m1","delta":"Checking imports"}""",
        ) as BridgeEvent.ThoughtDelta
        assertEquals("s1", thought.sessionId)
        assertEquals("m1", thought.messageId)
        assertEquals("Checking imports", thought.delta)

        val text = BridgeProtocol.parseEvent(
            """{"type":"text.delta","payload":{"sessionId":"s1","messageId":"m1","delta":"Hello world"}}""",
        ) as BridgeEvent.TextDelta
        assertEquals("s1", text.sessionId)
        assertEquals("Hello world", text.delta)
    }

    @Test
    fun parseEvent_toolCallAndToolResult() {
        val call = BridgeProtocol.parseEvent(
            """
            {
              "type": "tool.call",
              "sessionId": "s1",
              "callId": "call-7",
              "name": "edit_file",
              "title": "Update AgxModels.kt",
              "argumentsSummary": "AgxModels.kt",
              "status": "running"
            }
            """.trimIndent(),
        ) as BridgeEvent.ToolCall

        assertEquals("call-7", call.item.callId)
        assertEquals("edit_file", call.item.name)
        assertEquals(ToolCallStatus.RUNNING, call.item.status)

        val result = BridgeProtocol.parseEvent(
            """
            {
              "type": "tool.result",
              "sessionId": "s1",
              "callId": "call-7",
              "output": "File updated",
              "diff": "+val ok = true",
              "isError": false
            }
            """.trimIndent(),
        ) as BridgeEvent.ToolResult

        assertEquals("call-7", result.callId)
        assertEquals("+val ok = true", result.diff)
        assertEquals(ToolCallStatus.COMPLETED, result.status)
        assertFalse(result.isError)
    }

    @Test
    fun parseEvent_permissionRequest() {
        val raw = """
            {
              "type": "permission.request",
              "requestId": "perm-99",
              "sessionId": "s1",
              "toolCallId": "call-9",
              "toolName": "run_command",
              "summary": "Run Gradle tests",
              "commandOrPath": "./gradlew test",
              "options": [
                { "optionId": "allow-once", "label": "Approve Once", "kind": "allow_once" },
                { "optionId": "reject", "label": "Deny", "kind": "reject_once" }
              ]
            }
        """.trimIndent()

        val event = BridgeProtocol.parseEvent(raw) as BridgeEvent.PermissionRequestEvent

        assertEquals("perm-99", event.request.requestId)
        assertEquals("run_command", event.request.toolName)
        assertEquals("./gradlew test", event.request.commandOrPath)
        assertEquals(2, event.request.options.size)
        assertEquals("allow-once", event.request.options[0].optionId)
    }

    @Test
    fun parseEvent_contextUsageAndTurnDone() {
        val usageEvent = BridgeProtocol.parseEvent(
            """
            {
              "type": "context.usage",
              "sessionId": "s1",
              "inputTokens": 100000,
              "cacheReadTokens": 128000,
              "outputTokens": 28000,
              "maxTokens": 512000
            }
            """.trimIndent(),
        ) as BridgeEvent.ContextUsageEvent

        assertEquals(256_000L, usageEvent.usage.usedTokens)
        assertEquals(0.5f, usageEvent.usage.fillFraction, 0.001f)
        assertEquals(50, usageEvent.usage.percent)

        val done = BridgeProtocol.parseEvent(
            """
            {
              "type": "turn.done",
              "sessionId": "s1",
              "stopReason": "end_turn",
              "usage": {
                "input_tokens": 1200,
                "cache_read_tokens": 800,
                "output_tokens": 500
              }
            }
            """.trimIndent(),
        ) as BridgeEvent.TurnDone

        assertEquals("end_turn", done.stopReason)
        assertNotNull(done.usage)
        assertEquals(2_500L, done.usage!!.usedTokens)
    }

    @Test
    fun parseEvent_sessionsUpdatedAndBridgeError() {
        val sessions = BridgeProtocol.parseEvent(
            """
            {
              "type": "session.list",
              "sessions": [
                { "sessionId": "s1", "cwd": "/root", "title": "First", "updatedAt": "2026-11-26T10:00:00Z" }
              ]
            }
            """.trimIndent(),
        ) as BridgeEvent.SessionsUpdated
        assertEquals(1, sessions.sessions.size)
        assertEquals("s1", sessions.sessions[0].sessionId)

        val err = BridgeProtocol.parseEvent(
            """{"type":"error","code":"rate_limit","message":"Slow down token=abcdef123456","recoverable":true}""",
        ) as BridgeEvent.BridgeError
        assertEquals("rate_limit", err.code)
        assertFalse(err.message.contains("abcdef123456"))
        assertTrue(err.message.contains("[REDACTED]"))
    }

    @Test
    fun parseEvent_unknownAndFutureEventsFallbackSafely() {
        val explicitUnknown = BridgeProtocol.parseEvent(
            """{"type":"unknown.event","rawType":"session/voice_frame","payload":{"hz":48000}}""",
        ) as BridgeEvent.UnknownEvent
        assertEquals("session/voice_frame", explicitUnknown.rawType)
        assertTrue(explicitUnknown.payload.contains("48000"))

        val unrecognizedFuture = BridgeProtocol.parseEvent(
            """{"type":"agy.v159.canvas_patch","ops":[1,2,3]}""",
        ) as BridgeEvent.UnknownEvent
        assertEquals("agy.v159.canvas_patch", unrecognizedFuture.rawType)
        assertTrue(unrecognizedFuture.payload.contains("canvas_patch"))

        val malformed = BridgeProtocol.parseEvent("not valid json {{{") as BridgeEvent.UnknownEvent
        assertEquals("malformed.json", malformed.rawType)
    }

    @Test
    fun encodeCommand_includesTypeAndPayloadFields() {
        val encoded = BridgeProtocol.encodeCommand(
            type = "session.prompt",
            payload = buildJsonObject {
                put("sessionId", "s1")
                put("prompt", "hello")
                put("effort", EffortLevel.HIGH.wireValue)
            },
        )

        assertTrue(encoded.contains("\"type\":\"session.prompt\""))
        assertTrue(encoded.contains("\"sessionId\":\"s1\""))
        assertTrue(encoded.contains("\"effort\":\"high\""))
    }

    @Test
    fun securityChecks_loopbackOnlyAndHttpsValidationAndBackoff() {
        val client = BridgeClient(token = "deadbeef01234567")
        try {
            val healthUrl = client.buildHttpUrl("health")
            val healthUri = URI(healthUrl)
            assertEquals("http", healthUri.scheme)
            assertEquals(BridgeProtocol.LOOPBACK_HOST, healthUri.host)
            assertEquals(BridgeProtocol.DEFAULT_PORT, healthUri.port)

            val wsUrl = client.buildWebSocketUrl()
            val wsUri = URI(wsUrl)
            assertEquals("ws", wsUri.scheme)
            assertEquals(BridgeProtocol.LOOPBACK_HOST, wsUri.host)
            assertEquals(BridgeProtocol.DEFAULT_PORT, wsUri.port)
            assertEquals("/ws", wsUri.path)
            assertTrue(wsUri.query.startsWith("token="))
        } finally {
            client.close()
        }

        assertEquals(1_000L, BridgeClient.computeBackoffMs(0))
        assertEquals(2_000L, BridgeClient.computeBackoffMs(1))
        assertEquals(4_000L, BridgeClient.computeBackoffMs(2))
        assertEquals(30_000L, BridgeClient.computeBackoffMs(10))

        assertTrue(OAuthTabHelper.isValidOAuthUrl("https://accounts.google.com/o/oauth2/auth"))
        assertFalse(OAuthTabHelper.isValidOAuthUrl("http://accounts.google.com/o/oauth2/auth"))
        assertFalse(OAuthTabHelper.isValidOAuthUrl("javascript:alert(1)"))
        assertFalse(OAuthTabHelper.isValidOAuthUrl("https://"))
        assertFalse(OAuthTabHelper.isValidOAuthUrl("   "))

        assertEquals("approve_once", PermissionDecision.APPROVE_ONCE.wireValue)
        assertEquals("approve_session", PermissionDecision.APPROVE_SESSION.wireValue)
        assertEquals("deny", PermissionDecision.DENY.wireValue)
    }

    @Test
    fun agentMode_acceptEditsWireValueAndFlexibleParsing() {
        assertEquals("accept-edits", AgentMode.ACCEPT_EDITS.wireValue)
        assertEquals(AgentMode.ACCEPT_EDITS, AgentMode.fromWireValue("accept-edits"))
        assertEquals(AgentMode.ACCEPT_EDITS, AgentMode.fromWireValue("accept_edits"))
        assertEquals(AgentMode.ACCEPT_EDITS, AgentMode.fromWireValue("acceptedits"))
        assertEquals(AgentMode.ACCEPT_EDITS, AgentMode.fromWireValue("ACCEPT-EDITS"))
        assertEquals(AgentMode.PLAN, AgentMode.fromWireValue("plan"))
        assertEquals(AgentMode.AUTO, AgentMode.fromWireValue("auto"))
        assertEquals(AgentMode.DEFAULT, AgentMode.fromWireValue("unknown_mode"))
    }

    @Test
    fun parseEvent_userDeltaAndSessionLoadedTurnDone() {
        val userDelta = BridgeProtocol.parseEvent(
            """{"type":"user.delta","sessionId":"s-replay","messageId":"u1","delta":"Explain ACP"}""",
        ) as BridgeEvent.UserDelta
        assertEquals("s-replay", userDelta.sessionId)
        assertEquals("u1", userDelta.messageId)
        assertEquals("Explain ACP", userDelta.delta)

        val userDeltaTextFallback = BridgeProtocol.parseEvent(
            """{"type":"user.delta","payload":{"session_id":"s-replay","text":" continued"}}""",
        ) as BridgeEvent.UserDelta
        assertEquals("s-replay", userDeltaTextFallback.sessionId)
        assertEquals(" continued", userDeltaTextFallback.delta)

        val loadedDone = BridgeProtocol.parseEvent(
            """{"type":"turn.done","sessionId":"s-replay","stopReason":"session_loaded"}""",
        ) as BridgeEvent.TurnDone
        assertEquals("s-replay", loadedDone.sessionId)
        assertEquals("session_loaded", loadedDone.stopReason)
    }

    @Test
    fun parseEvent_commandsUpdatedAndStateSyncCommands() {
        val cmdEvent = BridgeProtocol.parseEvent(
            """
            {
              "type": "commands.updated",
              "sessionId": "s1",
              "commands": [
                { "name": "/plan", "description": "Create implementation plan", "inputHint": "<task>" },
                { "name": "swarm", "description": "Spawn worker swarm", "input": { "hint": "<goal>" } }
              ]
            }
            """.trimIndent(),
        ) as BridgeEvent.CommandsUpdated

        assertEquals("s1", cmdEvent.sessionId)
        assertEquals(2, cmdEvent.commands.size)
        assertEquals("plan", cmdEvent.commands[0].name)
        assertEquals("Create implementation plan", cmdEvent.commands[0].description)
        assertEquals("<task>", cmdEvent.commands[0].inputHint)
        assertEquals("swarm", cmdEvent.commands[1].name)
        assertEquals("<goal>", cmdEvent.commands[1].inputHint)

        val stateSync = BridgeProtocol.parseEvent(
            """
            {
              "type": "state.sync",
              "sessionId": "s1",
              "modelId": "gemini-4-neon",
              "effort": "high",
              "mode": "accept-edits",
              "authenticated": true,
              "commands": [
                { "name": "compact", "description": "Compact conversation context" }
              ]
            }
            """.trimIndent(),
        ) as BridgeEvent.StateSync

        assertEquals(AgentMode.ACCEPT_EDITS, stateSync.mode)
        assertEquals(1, stateSync.commands.size)
        assertEquals("compact", stateSync.commands[0].name)
    }

    @Test
    fun parseEvent_sessionInfoUpdated() {
        val info = BridgeProtocol.parseEvent(
            """
            {
              "type": "session.info",
              "sessionId": "sess-42",
              "title": "Refactored Bridge v2",
              "updatedAt": "2026-11-26T16:30:00Z"
            }
            """.trimIndent(),
        ) as BridgeEvent.SessionInfoUpdated

        assertEquals("sess-42", info.sessionId)
        assertEquals("Refactored Bridge v2", info.title)
        assertEquals("2026-11-26T16:30:00Z", info.updatedAt)
    }

    @Test
    fun parseEvent_configUpdatedFromConfigOptionsAndFlatFields() {
        val fromOptions = BridgeProtocol.parseEvent(
            """
            {
              "type": "config.updated",
              "sessionId": "s1",
              "configOptions": [
                { "id": "model", "currentValue": "gemini-4-neon" },
                { "id": "thought_level", "currentValue": "xhigh" },
                { "id": "mode", "currentValue": "accept-edits" }
              ]
            }
            """.trimIndent(),
        ) as BridgeEvent.ConfigUpdated

        assertEquals("s1", fromOptions.sessionId)
        assertEquals("gemini-4-neon", fromOptions.modelId)
        assertEquals(EffortLevel.XHIGH, fromOptions.effort)
        assertEquals(AgentMode.ACCEPT_EDITS, fromOptions.mode)

        val fromFlat = BridgeProtocol.parseEvent(
            """
            {
              "type": "config.updated",
              "sessionId": "s2",
              "modelId": "claude-sonnet-4",
              "effort": "high"
            }
            """.trimIndent(),
        ) as BridgeEvent.ConfigUpdated

        assertEquals("s2", fromFlat.sessionId)
        assertEquals("claude-sonnet-4", fromFlat.modelId)
        assertEquals(EffortLevel.HIGH, fromFlat.effort)
        assertNull(fromFlat.mode)
    }

    @Test
    fun parseEvent_modeUpdated() {
        val modeEvt = BridgeProtocol.parseEvent(
            """{"type":"mode.updated","sessionId":"s1","modeId":"accept-edits"}""",
        ) as BridgeEvent.ConfigUpdated

        assertEquals("s1", modeEvt.sessionId)
        assertEquals("", modeEvt.modelId)
        assertNull(modeEvt.effort)
        assertEquals(AgentMode.ACCEPT_EDITS, modeEvt.mode)

        val legacyModeEvt = BridgeProtocol.parseEvent(
            """{"type":"mode.updated","sessionId":"s2","mode":"accept_edits"}""",
        ) as BridgeEvent.ConfigUpdated
        assertEquals(AgentMode.ACCEPT_EDITS, legacyModeEvt.mode)
    }

    @Test
    fun encodeSessionManagementCommands_resumeRenameDelete() {
        val resumeEncoded = BridgeProtocol.encodeResumeSession(
            sessionId = "sess-123",
            cwd = "/root/workspaces/AntiGravityX",
        )
        assertTrue(resumeEncoded.contains("\"type\":\"session.resume\""))
        assertTrue(resumeEncoded.contains("\"sessionId\":\"sess-123\""))
        assertTrue(resumeEncoded.contains("\"cwd\":\"/root/workspaces/AntiGravityX\""))

        val resumeNoCwd = BridgeProtocol.encodeResumeSession(sessionId = "sess-123")
        assertTrue(resumeNoCwd.contains("\"type\":\"session.resume\""))
        assertFalse(resumeNoCwd.contains("\"cwd\""))

        val renameEncoded = BridgeProtocol.encodeRenameSession(
            sessionId = "sess-123",
            title = "Onda Motion Upgrade",
        )
        assertTrue(renameEncoded.contains("\"type\":\"session.rename\""))
        assertTrue(renameEncoded.contains("\"sessionId\":\"sess-123\""))
        assertTrue(renameEncoded.contains("\"title\":\"Onda Motion Upgrade\""))

        val deleteEncoded = BridgeProtocol.encodeDeleteSession(sessionId = "sess-123")
        assertTrue(deleteEncoded.contains("\"type\":\"session.delete\""))
        assertTrue(deleteEncoded.contains("\"sessionId\":\"sess-123\""))
    }

    @Test
    fun encodeSendPrompt_preservesStringWithoutAttachmentsAndBuildsMultiImageBlocksWithAttachments() {
        val textOnlyRaw = BridgeProtocol.encodeSendPrompt(
            sessionId = "sess-1",
            prompt = "Check build status",
            modelId = "gemini-4-neon-high",
            effort = EffortLevel.HIGH,
            mode = AgentMode.PLAN,
        )
        val textOnlyObj = BridgeProtocol.json.parseToJsonElement(textOnlyRaw).jsonObject
        assertEquals("session.prompt", textOnlyObj["type"]?.jsonPrimitive?.content)
        assertEquals("Check build status", textOnlyObj["prompt"]?.jsonPrimitive?.content)

        val attachments = listOf(
            ImageAttachment(
                id = "att-1",
                displayName = "screen1.jpg",
                mimeType = "image/jpeg",
                base64Data = "AQIDBA==",
                widthPx = 1200,
                heightPx = 800,
                sizeBytes = 4,
            ),
            ImageAttachment(
                id = "att-2",
                displayName = "screen2.png",
                mimeType = "image/png",
                base64Data = "iVBORw0KGgo=",
                widthPx = 640,
                heightPx = 480,
                sizeBytes = 8,
            ),
        )

        val multiImageRaw = BridgeProtocol.encodeSendPrompt(
            sessionId = "sess-1",
            prompt = "Compare these two screenshots",
            attachments = attachments,
        )
        val multiObj = BridgeProtocol.json.parseToJsonElement(multiImageRaw).jsonObject
        val blocks = multiObj["prompt"] as JsonArray
        assertEquals(3, blocks.size)

        val img0 = blocks[0] as JsonObject
        assertEquals("image", img0["type"]?.jsonPrimitive?.content)
        assertEquals("AQIDBA==", img0["data"]?.jsonPrimitive?.content)
        assertEquals("image/jpeg", img0["mimeType"]?.jsonPrimitive?.content)

        val img1 = blocks[1] as JsonObject
        assertEquals("image", img1["type"]?.jsonPrimitive?.content)
        assertEquals("iVBORw0KGgo=", img1["data"]?.jsonPrimitive?.content)
        assertEquals("image/png", img1["mimeType"]?.jsonPrimitive?.content)

        val txt = blocks[2] as JsonObject
        assertEquals("text", txt["type"]?.jsonPrimitive?.content)
        assertEquals("Compare these two screenshots", txt["text"]?.jsonPrimitive?.content)

        val blankTextMultiRaw = BridgeProtocol.encodeSendPrompt(
            sessionId = "sess-1",
            prompt = "   ",
            attachments = listOf(attachments.first()),
        )
        val blankTextObj = BridgeProtocol.json.parseToJsonElement(blankTextMultiRaw).jsonObject
        val blankBlocks = blankTextObj["prompt"] as JsonArray
        assertEquals(2, blankBlocks.size)
        assertEquals("Analyze the attached image(s).", (blankBlocks[1] as JsonObject)["text"]?.jsonPrimitive?.content)

        val msgDefault = ChatMessage(id = "m1", role = MessageRole.USER, text = "hi")
        assertTrue(msgDefault.attachments.isEmpty())
        val msgWithAttachments = ChatMessage(
            id = "m2",
            role = MessageRole.USER,
            text = "",
            attachments = persistentListOf(attachments.first()),
        )
        assertEquals(1, msgWithAttachments.attachments.size)
        assertEquals("att-1", msgWithAttachments.attachments[0].id)
    }

    @Test
    fun parseQuota_decodesLiveUsageBucketsAndErrors() {
        val okJson = """
            {
              "ok": true,
              "updatedAt": "2026-11-26T17:30:00Z",
              "buckets": [
                {
                  "group": "Gemini Models",
                  "windowLabel": "Weekly Limit Remaining",
                  "windowKey": "weekly",
                  "remainingPercent": 52,
                  "resetAt": "2026-12-03T07:02:06Z"
                },
                {
                  "group": "Gemini Models",
                  "windowLabel": "Five Hour Limit Remaining",
                  "windowKey": "5h",
                  "remainingPercent": 11,
                  "resetAt": "2026-11-26T21:26:26Z"
                }
              ]
            }
        """.trimIndent()

        val dto = BridgeProtocol.parseQuota(okJson)
        assertTrue(dto.ok)
        assertEquals("2026-11-26T17:30:00Z", dto.updatedAt)
        assertEquals(2, dto.buckets.size)
        assertEquals("Gemini Models", dto.buckets[0].group)
        assertEquals("weekly", dto.buckets[0].windowKey)
        assertEquals(52, dto.buckets[0].remainingPercent)
        assertEquals("5h", dto.buckets[1].windowKey)
        assertEquals(11, dto.buckets[1].remainingPercent)
        assertNull(dto.error)

        val errDto = BridgeProtocol.parseQuota(
            """{"ok":false,"error":"agy quota unavailable","buckets":[]}""",
        )
        assertFalse(errDto.ok)
        assertEquals("agy quota unavailable", errDto.error)
        assertTrue(errDto.buckets.isEmpty())
    }

    @Test
    fun parseOrchestratorAndPairingToken_decodesStateSyncAndDeepLinks() {
        val stateSync = BridgeProtocol.parseEvent(
            """
            {
              "type": "state.sync",
              "sessionId": "s-orch",
              "modelId": "gemini-pro-orchestrator-neon",
              "effort": "high",
              "mode": "accept-edits",
              "orchestrator": {
                "planner": "Claude Opus 5.5 (High)",
                "executor": "Gemini 4 Hydrogen (High)"
              },
              "authenticated": true
            }
            """.trimIndent(),
        ) as BridgeEvent.StateSync

        assertEquals("Claude Opus 5.5 (High)", stateSync.orchestrator.planner)
        assertEquals("Gemini 4 Hydrogen (High)", stateSync.orchestrator.executor)

        val cfg = BridgeProtocol.parseEvent(
            """
            {
              "type": "config.updated",
              "sessionId": "s-orch",
              "orchestrator": {
                "planner": "Gemini 4 Neon (XHigh)",
                "executor": "Gemini 4 Carbon (Medium)"
              }
            }
            """.trimIndent(),
        ) as BridgeEvent.ConfigUpdated

        assertEquals(OrchestratorConfig("Gemini 4 Neon (XHigh)", "Gemini 4 Carbon (Medium)"), cfg.orchestrator)

        val hex = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        assertEquals(hex, BridgeProtocol.extractPairingToken("antigravityx://pair?token=$hex"))
        assertEquals(hex, BridgeProtocol.extractPairingToken("  $hex  "))
        assertNull(BridgeProtocol.extractPairingToken("short"))
    }

    @Test
    fun parseEvent_quotaUpdated_decodesFlatAndWrappedBuckets() {
        val flat = BridgeProtocol.parseEvent(
            """
            {
              "type": "quota.updated",
              "ok": true,
              "updatedAt": "2026-11-27T07:30:00Z",
              "buckets": [
                {
                  "group": "Gemini Models",
                  "windowLabel": "Weekly Limit Remaining",
                  "windowKey": "weekly",
                  "remainingPercent": 88,
                  "resetAt": "2026-12-04T07:00:00Z",
                  "extraField": "ignored"
                },
                {
                  "group": "Claude Models",
                  "windowLabel": "Five Hour Limit Remaining",
                  "windowKey": "5h",
                  "remainingPercent": 45,
                  "resetAt": "2026-11-27T12:00:00Z"
                }
              ]
            }
            """.trimIndent(),
        ) as BridgeEvent.QuotaUpdated

        assertEquals(2, flat.buckets.size)
        assertEquals("Gemini Models", flat.buckets[0].group)
        assertEquals("weekly", flat.buckets[0].windowKey)
        assertEquals(88, flat.buckets[0].remainingPercent)
        assertEquals("Claude Models", flat.buckets[1].group)
        assertEquals(45, flat.buckets[1].remainingPercent)

        val wrapped = BridgeProtocol.parseEvent(
            """
            {
              "type": "quota.updated",
              "payload": {
                "buckets": [
                  {
                    "group": "Gemini Models",
                    "windowLabel": "Five Hour Limit Remaining",
                    "windowKey": "5h",
                    "remainingPercent": 100
                  }
                ]
              }
            }
            """.trimIndent(),
        ) as BridgeEvent.QuotaUpdated

        assertEquals(1, wrapped.buckets.size)
        assertEquals(100, wrapped.buckets[0].remainingPercent)

        val empty = BridgeProtocol.parseEvent(
            """{"type":"quota.updated","ok":false,"buckets":[]}""",
        ) as BridgeEvent.QuotaUpdated
        assertTrue(empty.buckets.isEmpty())
    }

    @Test
    fun parseEvent_swarmUpdated_decodesSnapshotAndNullClear() {
        val activeEvt = BridgeProtocol.parseEvent(
            """
            {
              "type": "swarm.updated",
              "sessionId": "sess-swarm",
              "swarm": {
                "active": true,
                "swarmId": "sw-42",
                "title": "Fix Bridge & Android",
                "goalTitle": "Ship v0.3.9",
                "goalLine": "Live quota and queued swarm instructions",
                "head": 7,
                "members": [
                  {
                    "name": "coordinator",
                    "role": "coordinator",
                    "model": "gemini-4-neon",
                    "state": "working",
                    "killed": false,
                    "task": "Coordinate fixes",
                    "lastReadSeq": 7
                  },
                  {
                    "name": "android-dev",
                    "role": "worker",
                    "state": "waiting",
                    "killed": false,
                    "last_read_seq": 3
                  }
                ],
                "threads": [
                  {
                    "id": "th-1",
                    "title": "Android Client",
                    "goal": "Implement QuotaUpdated & queue",
                    "tasks": ["android-dev"]
                  }
                ],
                "messages": [
                  {
                    "seq": 3,
                    "agent": "coordinator",
                    "text": "@android-dev Implement fixes",
                    "time": "2026-11-27 07:39:51",
                    "kind": "brief"
                  }
                ]
              }
            }
            """.trimIndent(),
        ) as BridgeEvent.SwarmUpdated

        assertEquals("sess-swarm", activeEvt.sessionId)
        val swarm = activeEvt.swarm
        assertNotNull(swarm)
        assertTrue(swarm!!.active)
        assertEquals("sw-42", swarm.swarmId)
        assertEquals("Fix Bridge & Android", swarm.title)
        assertEquals("Ship v0.3.9", swarm.goalTitle)
        assertEquals(7, swarm.head)
        assertEquals(1, swarm.workingCount)
        assertEquals(1, swarm.waitingCount)
        assertEquals(2, swarm.members.size)
        assertEquals("android-dev", swarm.members[1].name)
        assertEquals(3, swarm.members[1].lastReadSeq)
        assertEquals(1, swarm.threads.size)
        assertEquals("Android Client", swarm.threads[0].title)
        assertEquals(1, swarm.messages.size)
        assertEquals(3, swarm.messages[0].seq)

        val clearedEvt = BridgeProtocol.parseEvent(
            """{"type":"swarm.updated","sessionId":"sess-swarm","swarm":null}""",
        ) as BridgeEvent.SwarmUpdated
        assertEquals("sess-swarm", clearedEvt.sessionId)
        assertNull(clearedEvt.swarm)
    }

    @Test
    fun parseEvent_swarmUpdatedAndToolResult_decodeEnrichedMetadata() {
        val evt = BridgeProtocol.parseEvent(
            """
            {
              "type": "swarm.updated",
              "sessionId": "s-rich",
              "swarm": {
                "active": true,
                "swarmId": "sw-rich",
                "title": "LightCraft Upgrade",
                "head": 27,
                "totalMessages": 27,
                "startedAtMs": 1000000,
                "updatedAtMs": 2749000,
                "members": [
                  {
                    "name": "ai-models",
                    "role": "worker",
                    "model": "gemini-4-neon-xhigh",
                    "state": "working",
                    "task": "Offline AI Models",
                    "activity": "Edit anatomy.rs",
                    "status": "working",
                    "lastPostSeq": 25,
                    "lastPostPreview": "[done] Phase 2.1",
                    "conversationId": "conv-1"
                  }
                ],
                "threads": [
                  { "id": "t1", "title": "Tasks", "tasks": ["ai-models"], "status": "moving" }
                ],
                "messages": [
                  {
                    "seq": 25,
                    "agent": "ai-models",
                    "text": "@verifier @coordinator [done]",
                    "time": "2026-11-27 07:54:00",
                    "kind": "post",
                    "mentions": ["verifier", "coordinator"],
                    "timestampMs": 2749000
                  }
                ]
              }
            }
            """.trimIndent(),
        ) as BridgeEvent.SwarmUpdated

        val swarm = evt.swarm!!
        assertEquals(27, swarm.effectiveTotalMessages)
        assertEquals(1000000L, swarm.startedAtMs)
        assertEquals(2749000L, swarm.updatedAtMs)
        assertEquals("Edit anatomy.rs", swarm.members[0].activity)
        assertEquals(25, swarm.members[0].lastPostSeq)
        assertEquals("conv-1", swarm.members[0].conversationId)
        assertEquals("moving", swarm.threads[0].status)
        assertEquals(listOf("verifier", "coordinator"), swarm.messages[0].mentions)

        val resultEvt = BridgeProtocol.parseEvent(
            """
            {
              "type": "tool.result",
              "sessionId": "s1",
              "callId": "c1",
              "name": "edit_file",
              "title": "Edit Main.kt",
              "output": "ok",
              "status": "completed"
            }
            """.trimIndent(),
        ) as BridgeEvent.ToolResult
        assertEquals("edit_file", resultEvt.name)
        assertEquals("Edit Main.kt", resultEvt.title)
    }

    @Test
    fun `parses auth completed event`() {
        val event = BridgeProtocol.parseEvent(
            """{"type":"auth.completed","authenticated":true}""",
        ) as BridgeEvent.AuthCompleted
        assertTrue(event.authenticated)
    }

    @Test
    fun encodeAndParseModels_roundTripsAndDecodesModelsUpdatedEvent() {
        val models = listOf(
            ModelInfo(
                id = "gemini-4-neon-high",
                label = "Gemini 4 Neon (High)",
                family = "Gemini 4 Neon",
                effort = "high",
                badge = "New",
            ),
            ModelInfo(
                id = "claude-sonnet-5-5-medium",
                label = "Claude Sonnet 5.5 (Medium)",
                family = "Claude Sonnet 5.5",
                effort = "medium",
            ),
        )
        val encoded = BridgeProtocol.encodeModels(models)
        val decoded = BridgeProtocol.parseModels(encoded)
        assertEquals(2, decoded.size)
        assertEquals("gemini-4-neon-high", decoded[0].id)
        assertEquals("New", decoded[0].badge)
        assertEquals("claude-sonnet-5-5-medium", decoded[1].id)

        val wsEvent = BridgeProtocol.parseEvent(
            """{"type":"models.updated","models":[{"id":"gemini-4-neon-high","label":"Gemini 4 Neon (High)","family":"Gemini 4 Neon","effort":"high","badge":"New"}]}""",
        ) as BridgeEvent.ModelsUpdated
        assertEquals(1, wsEvent.models.size)
        assertEquals("gemini-4-neon-high", wsEvent.models[0].id)
    }

    @Test
    fun parseStateSync_tracksHasEffortAcrossBlankOmittedAndExplicitValues() {
        val blankEffort = BridgeProtocol.parseEvent(
            """{"type":"state.sync","sessionId":"s-orch","modelId":"gemini-pro-orchestrator-neon","effort":""}""",
        ) as BridgeEvent.StateSync
        assertFalse(blankEffort.hasEffort)
        assertEquals(EffortLevel.MEDIUM, blankEffort.effort)

        val omittedEffort = BridgeProtocol.parseEvent(
            """{"type":"state.sync","sessionId":"s-orch","modelId":"gemini-pro-orchestrator-neon"}""",
        ) as BridgeEvent.StateSync
        assertFalse(omittedEffort.hasEffort)
        assertEquals(EffortLevel.MEDIUM, omittedEffort.effort)

        val explicitEffort = BridgeProtocol.parseEvent(
            """{"type":"state.sync","sessionId":"s-gem","modelId":"gemini-4-hydrogen-xhigh","reasoningEffort":"xhigh"}""",
        ) as BridgeEvent.StateSync
        assertTrue(explicitEffort.hasEffort)
        assertEquals(EffortLevel.XHIGH, explicitEffort.effort)
    }

    @Test
    fun parseConfigUpdated_prefersFlatModelIdOverConfigOptionsModel() {
        val evt = BridgeProtocol.parseEvent(
            """
            {
              "type": "config.updated",
              "sessionId": "s-orch",
              "modelId": "gemini-pro-orchestrator-neon",
              "effort": "high",
              "configOptions": [
                { "id": "model", "category": "model", "currentValue": "claude-opus-5-5" },
                { "id": "thought_level", "category": "thought_level", "currentValue": "high" }
              ]
            }
            """.trimIndent(),
        ) as BridgeEvent.ConfigUpdated

        assertEquals("gemini-pro-orchestrator-neon", evt.modelId)
        assertEquals(EffortLevel.HIGH, evt.effort)
    }
}
