package dev.antigravityx.runtime

import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ContextUsage
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ToolCallItem
import dev.antigravityx.model.ToolCallStatus
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SessionCacheStoreTest {

    @Test
    fun writeAndRead_roundTripsMessagesCapsToolOutputAndPrunesLru() {
        val tempDir = Files.createTempDirectory("agx-session-cache-test").toFile()
        try {
            val hugeOutput = "x".repeat(4000)
            val msgs = listOf(
                ChatMessage(
                    id = "u-1",
                    role = MessageRole.USER,
                    text = "hello",
                    timestampMs = 100L,
                ),
                ChatMessage(
                    id = "a-1",
                    role = MessageRole.ASSISTANT,
                    text = "world",
                    thought = "thinking",
                    toolCalls = persistentListOf(
                        ToolCallItem(
                            callId = "tc-1",
                            name = "run_command",
                            title = "Run",
                            output = hugeOutput,
                            status = ToolCallStatus.RUNNING,
                        ),
                    ),
                    timestampMs = 200L,
                ),
            )
            SessionCacheStore.write(
                cacheDir = tempDir,
                sessionId = "sess-alpha",
                title = "Alpha Chat",
                messages = msgs,
                contextUsage = ContextUsage(inputTokens = 1000L, cacheReadTokens = 200L, outputTokens = 50L),
            )

            val loaded = SessionCacheStore.read(tempDir, "sess-alpha")
            assertNotNull(loaded)
            assertEquals("Alpha Chat", loaded!!.title)
            assertEquals(2, loaded.messages.size)
            assertEquals(MessageRole.USER, loaded.messages[0].role)
            assertEquals(2048, loaded.messages[1].toolCalls[0].output.length)
            assertEquals(ToolCallStatus.COMPLETED, loaded.messages[1].toolCalls[0].status)
            assertEquals(1000L, loaded.contextUsage.inputTokens)

            for (i in 1..10) {
                val sid = "sess-lru-$i"
                SessionCacheStore.write(
                    cacheDir = tempDir,
                    sessionId = sid,
                    title = sid,
                    messages = msgs,
                    contextUsage = ContextUsage(),
                )
                File(tempDir, "$sid.json").setLastModified(1_000_000L + i * 1_000L)
            }
            val remaining = tempDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.size ?: 0
            assertEquals(8, remaining)

            SessionCacheStore.remove(tempDir, "sess-lru-10")
            assertNull(SessionCacheStore.read(tempDir, "sess-lru-10"))
            assertFalse(File(tempDir, "../escape.json").exists())
            assertNull(SessionCacheStore.read(tempDir, "../escape"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun bridgeProtocol_parsesSessionHistoryResponse() {
        val raw = """
            {
              "ok": true,
              "sessionId": "sess-hist-1",
              "found": true,
              "mtimeMs": 1700000000000,
              "messages": [
                {
                  "id": "m-1",
                  "role": "user",
                  "text": "check link",
                  "thought": "",
                  "toolCalls": [],
                  "timestampMs": 100
                },
                {
                  "id": "m-2",
                  "role": "assistant",
                  "text": "done",
                  "thought": "checking",
                  "toolCalls": [
                    {
                      "callId": "tc-1",
                      "name": "run_command",
                      "title": "run_command",
                      "argumentsSummary": "curl -I",
                      "output": "200 OK",
                      "status": "completed",
                      "isError": false
                    }
                  ],
                  "timestampMs": 200
                }
              ],
              "usage": {
                "inputTokens": 500,
                "cacheReadTokens": 100,
                "outputTokens": 40
              }
            }
        """.trimIndent()

        val parsed = BridgeProtocol.parseSessionHistory(raw)
        assertTrue(parsed.found)
        assertEquals("sess-hist-1", parsed.sessionId)
        assertEquals(1700000000000L, parsed.mtimeMs)
        assertEquals(2, parsed.messages.size)
        assertEquals(MessageRole.USER, parsed.messages[0].role)
        assertEquals("check link", parsed.messages[0].text)
        assertEquals(MessageRole.ASSISTANT, parsed.messages[1].role)
        assertEquals(1, parsed.messages[1].toolCalls.size)
        assertEquals("200 OK", parsed.messages[1].toolCalls[0].output)
        assertEquals(500L, parsed.usage?.inputTokens)
    }
}
