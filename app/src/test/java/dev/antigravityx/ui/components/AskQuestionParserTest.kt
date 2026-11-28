package dev.antigravityx.ui.components

import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.MessageRole
import dev.antigravityx.model.ToolCallItem
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskQuestionParserTest {

    @Test
    fun parseAskQuestionPrompt_parsesVietnameseAcpOptionsAndStripsFromChatText() {
        val rawText = """
            Chọn kiểu dời mày muốn rồi tao triển luôn:
            Mày muốn chia thư mục và xử lý các path hardcode kiểu nào?
            - [1] (Recommended) Gom hết vào 4 nhóm (apps, agents, scouts, playground) + tự động cập nhật các path hardcode trong AGENTS.md và skills
            - [2] Gom hết vào 4 nhóm nhưng chỉ di chuyển thư mục, không sửa AGENTS.md hay skills
            - [3] Giữ nguyên opencode-skills và AntiGravityX ở root, chỉ gom 11 thư mục còn lại vào 3 nhóm (apps, agents, lab)
        """.trimIndent()

        val msg = ChatMessage(
            id = "asst-1",
            role = MessageRole.ASSISTANT,
            text = rawText,
            isStreaming = false,
        )

        val prompt = parseAskQuestionPrompt(msg)
        assertNotNull(prompt)
        prompt!!

        assertEquals("Chọn kiểu dời mày muốn rồi tao triển luôn:", prompt.cleanMessageText)
        assertEquals(1, prompt.questions.size)

        val q = prompt.questions.first()
        assertEquals("Mày muốn chia thư mục và xử lý các path hardcode kiểu nào?", q.question)
        assertFalse(q.isMultiSelect)
        assertEquals(3, q.options.size)
        assertEquals(1, q.options[0].index)
        assertTrue(q.options[0].isRecommended)
        assertEquals(
            "Gom hết vào 4 nhóm (apps, agents, scouts, playground) + tự động cập nhật các path hardcode trong AGENTS.md và skills",
            q.options[0].label,
        )
        assertEquals(2, q.options[1].index)
        assertFalse(q.options[1].isRecommended)
        assertEquals(3, q.options[2].index)

        val reply = formatAskQuestionReply(
            prompt = prompt,
            selections = mapOf(0 to setOf(1)),
            customAnswers = emptyMap(),
        )
        assertEquals(
            "1. Gom hết vào 4 nhóm (apps, agents, scouts, playground) + tự động cập nhật các path hardcode trong AGENTS.md và skills",
            reply,
        )
    }

    @Test
    fun parseAskQuestionPrompt_clearsWholeMessageWhenOnlyQuestionAndOptionsPresent() {
        val rawText = """
            Which theme preset do you prefer?
            - [1] Crystal Light (Recommended)
            - [2] Obsidian Dark
            Reply with the option number.
        """.trimIndent()

        val prompt = parseAskQuestionPrompt(
            ChatMessage(id = "asst-2", role = MessageRole.ASSISTANT, text = rawText),
        )
        assertNotNull(prompt)
        prompt!!

        assertEquals("", prompt.cleanMessageText)
        assertEquals(1, prompt.questions.size)
        assertEquals("Crystal Light", prompt.questions[0].options[0].label)
        assertTrue(prompt.questions[0].options[0].isRecommended)
        assertEquals("Obsidian Dark", prompt.questions[0].options[1].label)
    }

    @Test
    fun parseAskQuestionPrompt_parsesMultiQuestionAndMultiSelectAndFormatsReply() {
        val rawText = """
            The agent has 2 questions.
            Select all checks to run (select all that apply):
            - [1] Unit tests
            - [2] Lint check
            - [3] Release build

            Target branch?
            - [1] main (Recommended)
            - [2] dev
        """.trimIndent()

        val prompt = parseAskQuestionPrompt(
            ChatMessage(id = "asst-3", role = MessageRole.ASSISTANT, text = rawText),
        )
        assertNotNull(prompt)
        prompt!!

        assertEquals("", prompt.cleanMessageText)
        assertEquals(2, prompt.questions.size)
        assertTrue(prompt.questions[0].isMultiSelect)
        assertFalse(prompt.questions[1].isMultiSelect)

        val reply = formatAskQuestionReply(
            prompt = prompt,
            selections = mapOf(0 to setOf(1, 3), 1 to setOf(2)),
            customAnswers = emptyMap(),
        )
        assertEquals("1. 1. Unit tests\n3. Release build\n2. 2. dev", reply)
    }

    @Test
    fun parseAskQuestionPrompt_ignoresNormalMarkdownListsAndCodeBlocks() {
        val bulletMarkdown = """
            Here are the changes:
            - Added rounded drawer
            - Fixed sheet drag physics
            1. First step
            2. Second step
        """.trimIndent()

        assertNull(
            parseAskQuestionPrompt(
                ChatMessage(id = "asst-4", role = MessageRole.ASSISTANT, text = bulletMarkdown),
            ),
        )

        val codeBlockMsg = """
            Example array indices:
            ```text
            - [1] item one
            - [2] item two
            ```
        """.trimIndent()

        assertNull(
            parseAskQuestionPrompt(
                ChatMessage(id = "asst-5", role = MessageRole.ASSISTANT, text = codeBlockMsg),
            ),
        )
    }

    @Test
    fun parseAskQuestionPrompt_parsesStructuredAskQuestionToolCallJson() {
        val toolJson = """
            {
              "questions": [
                {
                  "question": "Pick deployment mode",
                  "is_multi_select": true,
                  "options": [
                    "(Recommended) Staging",
                    "Production"
                  ]
                }
              ]
            }
        """.trimIndent()

        val prompt = parseAskQuestionPrompt(
            ChatMessage(
                id = "asst-6",
                role = MessageRole.ASSISTANT,
                text = "",
                toolCalls = persistentListOf(
                    ToolCallItem(
                        callId = "tc-ask-1",
                        name = "ask_question",
                        title = "ask_question",
                        argumentsSummary = toolJson,
                    ),
                ),
            ),
        )

        assertNotNull(prompt)
        prompt!!
        assertEquals(1, prompt.questions.size)
        assertEquals("Pick deployment mode", prompt.questions[0].question)
        assertTrue(prompt.questions[0].isMultiSelect)
        assertEquals("Staging", prompt.questions[0].options[0].label)
        assertTrue(prompt.questions[0].options[0].isRecommended)
        assertEquals("Production", prompt.questions[0].options[1].label)
    }

    @Test
    fun parseAskQuestionPrompt_parsesSerializedStringQuestionsField() {
        val toolJson = """
            {
              "questions": "[{\"question\":\"Pick build target\",\"is_multi_select\":false,\"options\":[\"(Recommended) Release\",\"Debug\"]}]"
            }
        """.trimIndent()

        val prompt = parseAskQuestionPrompt(
            ChatMessage(
                id = "asst-7",
                role = MessageRole.ASSISTANT,
                text = "",
                toolCalls = persistentListOf(
                    ToolCallItem(
                        callId = "tc-ask-2",
                        name = "ask_question",
                        title = "ask_question",
                        argumentsSummary = toolJson,
                    ),
                ),
            ),
        )

        assertNotNull(prompt)
        prompt!!
        assertEquals(1, prompt.questions.size)
        assertEquals("Pick build target", prompt.questions[0].question)
        assertEquals("Release", prompt.questions[0].options[0].label)
        assertTrue(prompt.questions[0].options[0].isRecommended)
        assertEquals("Debug", prompt.questions[0].options[1].label)
    }
}
