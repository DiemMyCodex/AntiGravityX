package dev.antigravityx.viewmodel

import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.BridgeEvent
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.SessionSummary
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import dev.antigravityx.model.TurnState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionReducersTest {
    @Test
    fun upsertToolCallAcrossMessages_updatesOriginalMessageEvenWhenNewerAssistantIsStreaming() {
        val originalTool = ToolCallItem(
            callId = "tc-ask-99",
            name = "ask_question",
            title = "ask_question",
            argumentsSummary = """{"questions":[{"question":"Pick?","options":["A","B"]}]}""",
            status = ToolCallStatus.RUNNING,
        )
        val msg1 = ChatMessage(
            id = "asst-1",
            role = MessageRole.ASSISTANT,
            toolCalls = persistentListOf(originalTool),
            isStreaming = false,
        )
        val user1 = ChatMessage(
            id = "user-1",
            role = MessageRole.USER,
            text = "1. A",
        )
        val msg2 = ChatMessage(
            id = "asst-2",
            role = MessageRole.ASSISTANT,
            text = "Got it",
            isStreaming = true,
        )

        val updated = upsertToolCallAcrossMessages(
            messages = persistentListOf(msg1, user1, msg2),
            incoming = ToolCallItem(
                callId = "tc-ask-99",
                name = "ask_question",
                title = "ask_question",
                argumentsSummary = "",
                status = ToolCallStatus.COMPLETED,
            ),
        )

        assertNotNull(updated)
        updated!!
        assertEquals(1, updated[0].toolCalls.size)
        assertEquals(ToolCallStatus.COMPLETED, updated[0].toolCalls[0].status)
        assertEquals(originalTool.argumentsSummary, updated[0].toolCalls[0].argumentsSummary)
        assertEquals(0, updated[2].toolCalls.size)
    }

    @Test
    fun patchToolResultAcrossMessages_attachesResultToOriginalMessageAndSkipsUnmatched() {
        val msg1 = ChatMessage(
            id = "asst-1",
            role = MessageRole.ASSISTANT,
            toolCalls = persistentListOf(
                ToolCallItem(
                    callId = "tc-1",
                    name = "ask_question",
                    title = "ask_question",
                    status = ToolCallStatus.RUNNING,
                ),
            ),
            isStreaming = false,
        )
        val msg2 = ChatMessage(
            id = "asst-2",
            role = MessageRole.ASSISTANT,
            isStreaming = true,
        )

        val patched = patchToolResultAcrossMessages(
            messages = persistentListOf(msg1, msg2),
            callId = "tc-1",
            output = "A1: 1. Option A",
            diff = null,
            status = ToolCallStatus.COMPLETED,
            isError = false,
        )

        assertNotNull(patched)
        patched!!
        assertEquals("A1: 1. Option A", patched[0].toolCalls[0].output)
        assertEquals(ToolCallStatus.COMPLETED, patched[0].toolCalls[0].status)
        assertEquals(0, patched[1].toolCalls.size)

        val unmatched = patchToolResultAcrossMessages(
            messages = persistentListOf(msg1, msg2),
            callId = "tc-missing",
            output = "done",
            diff = null,
            status = ToolCallStatus.COMPLETED,
            isError = false,
        )
        assertNull(unmatched)
    }

    @Test
    fun appendUserMessageDedup_skipsDuplicateUserPromptAtTail() {
        val existingUser = ChatMessage(
            id = "user-local",
            role = MessageRole.USER,
            text = "1. Option A",
        )
        val reply = ChatMessage(
            id = "asst-1",
            role = MessageRole.ASSISTANT,
            text = "Sure",
            isStreaming = false,
        )

        val deduped = appendUserMessageDedup(
            messages = persistentListOf(existingUser, reply),
            delta = "  1. Option A  ",
            messageId = "ext-user-10",
        )
        assertEquals(2, deduped.size)

        val distinct = appendUserMessageDedup(
            messages = persistentListOf(existingUser, reply),
            delta = "Follow up question",
            messageId = "ext-user-11",
        )
        assertEquals(3, distinct.size)
        assertEquals("Follow up question", distinct[2].text)
    }

    @Test
    fun finishStreamingMessage_closesLeftoverRunningTools() {
        val msg = ChatMessage(
            id = "asst-run",
            role = MessageRole.ASSISTANT,
            isStreaming = true,
            toolCalls = persistentListOf(
                ToolCallItem(callId = "t1", name = "run_command", title = "node -e ...", status = ToolCallStatus.RUNNING),
                ToolCallItem(callId = "t2", name = "edit_file", title = "Edit", status = ToolCallStatus.PENDING_APPROVAL),
            ),
        )
        val completed = finishStreamingMessage(persistentListOf(msg), cancelled = false)
        assertFalse(completed[0].isStreaming)
        assertEquals(ToolCallStatus.COMPLETED, completed[0].toolCalls[0].status)
        assertEquals(ToolCallStatus.COMPLETED, completed[0].toolCalls[1].status)

        val cancelled = finishStreamingMessage(persistentListOf(msg), cancelled = true)
        assertEquals(ToolCallStatus.DENIED, cancelled[0].toolCalls[0].status)
    }

    @Test
    fun sessionIsolation_routesOldSessionEventsAwayWhileAwaitingNewSession() {
        assertTrue(
            shouldRouteToBackgroundSession(
                eventSessionId = "old-sess",
                activeSessionId = null,
                isAwaitingNewSession = true,
                discardedSessionId = "old-sess",
                knownSessionIds = emptySet(),
                sessions = emptyList(),
            ),
        )
        assertTrue(
            shouldRouteToBackgroundSession(
                eventSessionId = "known-sess",
                activeSessionId = null,
                isAwaitingNewSession = true,
                discardedSessionId = null,
                knownSessionIds = emptySet(),
                sessions = listOf(SessionSummary(sessionId = "known-sess", title = "Old Chat")),
            ),
        )
        assertFalse(
            shouldRouteToBackgroundSession(
                eventSessionId = "brand-new-sess",
                activeSessionId = null,
                isAwaitingNewSession = true,
                discardedSessionId = "old-sess",
                knownSessionIds = setOf("old-sess"),
                sessions = listOf(SessionSummary(sessionId = "old-sess", title = "Old Chat")),
            ),
        )
        assertTrue(
            shouldIgnoreUnboundSessionEvent(
                eventSessionId = "",
                activeSessionId = null,
                isAwaitingNewSession = true,
                turnState = TurnState.Idle,
            ),
        )
    }

    @Test
    fun mergeContextUsage_preservesNonZeroUsageAgainstZeroResetEvent() {
        val current = ContextUsage(inputTokens = 50_000L, totalTokens = 95_000L, maxTokens = 512_000L)
        val zeroed = ContextUsage(inputTokens = 0L, totalTokens = 0L, maxTokens = 512_000L)
        assertEquals(95_000L, mergeContextUsage(current, zeroed).usedTokens)
        val updated = ContextUsage(inputTokens = 60_000L, totalTokens = 110_000L, maxTokens = 512_000L)
        assertEquals(110_000L, mergeContextUsage(current, updated).usedTokens)
    }

    @Test
    fun upsertToolCall_upgradesGenericToolPlaceholder() {
        val existing = persistentListOf(
            ToolCallItem(callId = "c1", name = "tool", title = "Tool Call", status = ToolCallStatus.RUNNING),
        )
        val upgraded = upsertToolCall(
            existing = existing,
            incoming = ToolCallItem(callId = "c1", name = "run_command", title = "Run tests", status = ToolCallStatus.COMPLETED),
        )
        assertEquals("run_command", upgraded[0].name)
        assertEquals("Run tests", upgraded[0].title)
    }

    @Test
    fun resolveStateSyncModelAndEffort_blankEffortPreservesHighAndXHighEffort() {
        val models = persistentListOf(
            ModelInfo(
                id = "gemini-pro-orchestrator-neon",
                label = "Orchestrator (Neon)",
                family = "Orchestrator",
            ),
            ModelInfo(
                id = "gemini-4-hydrogen-medium",
                label = "Gemini 4 Hydrogen (Medium)",
                family = "Gemini 4 Hydrogen",
                effort = "medium",
            ),
            ModelInfo(
                id = "gemini-4-hydrogen-high",
                label = "Gemini 4 Hydrogen (High)",
                family = "Gemini 4 Hydrogen",
                effort = "high",
            ),
            ModelInfo(
                id = "gemini-4-hydrogen-xhigh",
                label = "Gemini 4 Hydrogen (XHigh)",
                family = "Gemini 4 Hydrogen",
                effort = "xhigh",
            ),
        )
        val syncWithBlankEffort = BridgeProtocol.parseEvent(
            """{"type":"state.sync","sessionId":"s-orch","modelId":"gemini-pro-orchestrator-neon","effort":""}""",
        ) as BridgeEvent.StateSync
        assertFalse(syncWithBlankEffort.hasEffort)

        val highDecision = resolveStateSyncModelAndEffort(
            state = AgxUiState(
                models = models,
                selectedModelId = "gemini-4-hydrogen-high",
                selectedEffort = EffortLevel.HIGH,
            ),
            event = syncWithBlankEffort,
            userLockedModel = false,
            lockedTargetEffort = null,
            lockActive = false,
        )
        assertEquals("gemini-pro-orchestrator-neon", highDecision.selectedModelId)
        assertEquals(EffortLevel.HIGH, highDecision.selectedEffort)

        val xHighDecision = resolveStateSyncModelAndEffort(
            state = AgxUiState(
                models = models,
                selectedModelId = "gemini-pro-orchestrator-neon",
                selectedEffort = EffortLevel.XHIGH,
            ),
            event = syncWithBlankEffort,
            userLockedModel = true,
            lockedTargetEffort = null,
            lockActive = true,
        )
        assertEquals("gemini-pro-orchestrator-neon", xHighDecision.selectedModelId)
        assertEquals(EffortLevel.XHIGH, xHighDecision.selectedEffort)
        assertTrue(xHighDecision.clearConfigLock)

        val baseModelResolution = resolveStateSyncModelAndEffort(
            state = AgxUiState(
                models = models,
                selectedModelId = "",
                selectedEffort = EffortLevel.XHIGH,
            ),
            event = BridgeEvent.StateSync(
                modelId = "gemini-4-hydrogen",
                effort = EffortLevel.MEDIUM,
                hasEffort = false,
            ),
            userLockedModel = false,
            lockedTargetEffort = null,
            lockActive = false,
        )
        assertEquals(EffortLevel.XHIGH, baseModelResolution.selectedEffort)
        assertEquals("gemini-4-hydrogen-xhigh", baseModelResolution.selectedModelId)

        val explicitEffortSync = resolveStateSyncModelAndEffort(
            state = AgxUiState(
                models = models,
                selectedModelId = "gemini-4-hydrogen-high",
                selectedEffort = EffortLevel.HIGH,
            ),
            event = BridgeEvent.StateSync(
                modelId = "gemini-4-hydrogen-xhigh",
                effort = EffortLevel.XHIGH,
                hasEffort = true,
            ),
            userLockedModel = false,
            lockedTargetEffort = null,
            lockActive = false,
        )
        assertEquals(EffortLevel.XHIGH, explicitEffortSync.selectedEffort)
        assertEquals("gemini-4-hydrogen-xhigh", explicitEffortSync.selectedModelId)
    }

    @Test
    fun transientRecycleNoticeOrNull_suppressesOnlyIdlePlannedRecycles() {
        assertNotNull(
            transientRecycleNoticeOrNull(
                wasTurnActive = false,
                message = "ACP child process terminated (auth_changed)",
            ),
        )
        assertNotNull(
            transientRecycleNoticeOrNull(
                wasTurnActive = false,
                message = "ACP child process terminated (background_idle)",
            ),
        )
        assertNull(
            transientRecycleNoticeOrNull(
                wasTurnActive = true,
                message = "ACP child process terminated (auth_changed)",
            ),
        )
        assertNull(
            transientRecycleNoticeOrNull(
                wasTurnActive = false,
                message = "ACP child process terminated (closed)",
            ),
        )
        assertNull(
            transientRecycleNoticeOrNull(
                wasTurnActive = false,
                message = "Generic bridge failure",
            ),
        )
    }
}
