package dev.antigravityx.viewmodel

import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
}
