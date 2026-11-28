package dev.antigravityx.ui.components

import dev.antigravityx.data.BridgeProtocol
import dev.antigravityx.model.AskQuestionItem
import dev.antigravityx.model.AskQuestionOption
import dev.antigravityx.model.AskQuestionPrompt
import dev.antigravityx.model.ChatMessage
import dev.antigravityx.model.ToolCallItem
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

private val OPTION_LINE_REGEX = Regex("^\\s*(?:[-*+]\\s*)?\\[(\\d{1,2})\\]\\s+(.+?)\\s*$")
private val RECOMMENDED_TAG_REGEX = Regex("\\*{0,2}\\(\\s*(?:Recommended|Khuyến\\s+nghị)\\s*\\)\\*{0,2}", RegexOption.IGNORE_CASE)
private val MULTI_SELECT_HINT_REGEX = Regex("select\\s+all\\s+that\\s+apply|multi[-\\s]?select|multiple\\s+choice|chọn\\s+nhiều", RegexOption.IGNORE_CASE)
private val REPLY_HINT_LINE_REGEX = Regex("^(?:reply\\s+with|enter\\s+(?:the\\s+)?(?:number|option|choice)|type\\s+(?:the\\s+)?(?:number|option)|respond\\s+with|or\\s+type\\s+your\\s+own)\\b.*$", RegexOption.IGNORE_CASE)
private val MULTI_SELECT_ONLY_LINE_REGEX = Regex("^[*_\\(\\s]*(?:select\\s+all\\s+that\\s+apply|multi[-\\s]?select|chọn\\s+nhiều)[*_\\)\\s.:]*$", RegexOption.IGNORE_CASE)
private val AGENT_HAS_QUESTIONS_REGEX = Regex("^The\\s+agent\\s+has\\s+\\d+\\s+questions?\\.?$", RegexOption.IGNORE_CASE)
private val COLLAPSE_SPACES_REGEX = Regex("\\s{2,}")

private data class ParsedTextQuestions(
    val preamble: String,
    val questions: List<AskQuestionItem>,
    val cleanMessageText: String,
)

fun parseAskQuestionPrompt(message: ChatMessage): AskQuestionPrompt? {
    val structured = parseStructuredAskQuestions(message.toolCalls)
    val textParsed = parseTextAskQuestions(message.text)

    if (structured.isNotEmpty()) {
        val cleanText = textParsed?.cleanMessageText ?: message.text.trim()
        val preamble = textParsed?.preamble.orEmpty()
        return AskQuestionPrompt(
            messageId = message.id,
            preamble = preamble,
            questions = structured.toImmutableList(),
            cleanMessageText = cleanText,
        )
    }

    if (textParsed != null && textParsed.questions.isNotEmpty()) {
        return AskQuestionPrompt(
            messageId = message.id,
            preamble = textParsed.preamble,
            questions = textParsed.questions.toImmutableList(),
            cleanMessageText = textParsed.cleanMessageText,
        )
    }

    return null
}

private fun parseStructuredAskQuestions(toolCalls: List<ToolCallItem>): List<AskQuestionItem> {
    if (toolCalls.isEmpty()) return emptyList()
    val result = mutableListOf<AskQuestionItem>()
    for (tc in toolCalls) {
        val isAskTool = tc.name.contains("ask_question", ignoreCase = true) ||
            tc.title.contains("ask_question", ignoreCase = true)
        if (!isAskTool || tc.argumentsSummary.isBlank()) continue
        val obj = runCatching {
            BridgeProtocol.json.parseToJsonElement(tc.argumentsSummary) as? JsonObject
        }.getOrNull() ?: continue
        val questionsArr = when (val rawQuestions = obj["questions"]) {
            is JsonArray -> rawQuestions
            is JsonPrimitive -> rawQuestions.contentOrNull?.let { nestedJson ->
                runCatching { BridgeProtocol.json.parseToJsonElement(nestedJson) as? JsonArray }.getOrNull()
            }
            else -> null
        } ?: continue
        for (qElem in questionsArr) {
            val qObj = qElem as? JsonObject ?: continue
            val rawQuestion = (qObj["question"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val isMulti = (qObj["is_multi_select"] as? JsonPrimitive)?.booleanOrNull
                ?: (qObj["isMultiSelect"] as? JsonPrimitive)?.booleanOrNull
                ?: false
            val optsArr = qObj["options"] as? JsonArray ?: continue
            val options = optsArr.mapIndexedNotNull { idx, optElem ->
                val rawLabel = when (optElem) {
                    is JsonPrimitive -> optElem.contentOrNull.orEmpty()
                    is JsonObject -> (optElem["text"] as? JsonPrimitive)?.contentOrNull
                        ?: (optElem["label"] as? JsonPrimitive)?.contentOrNull
                        ?: (optElem["name"] as? JsonPrimitive)?.contentOrNull
                        ?: ""
                    else -> ""
                }
                if (rawLabel.isBlank()) return@mapIndexedNotNull null
                val (cleanLabel, recommended) = extractRecommendedAndCleanLabel(rawLabel)
                AskQuestionOption(
                    index = idx + 1,
                    label = cleanLabel,
                    isRecommended = recommended,
                )
            }
            if (options.size >= 2 || (rawQuestion.isNotEmpty() && options.isNotEmpty())) {
                result.add(
                    AskQuestionItem(
                        question = rawQuestion.ifEmpty { "Select an option" },
                        options = options.toImmutableList(),
                        isMultiSelect = isMulti,
                    ),
                )
            }
        }
    }
    return result
}

private fun parseTextAskQuestions(rawText: String): ParsedTextQuestions? {
    if (rawText.isBlank()) return null
    val normalized = rawText.replace("\r\n", "\n")
    val lines = normalized.split('\n')
    val inFence = BooleanArray(lines.size)
    var fenceActive = false
    for (idx in lines.indices) {
        val trimmed = lines[idx].trim()
        if (trimmed.startsWith("```")) {
            inFence[idx] = true
            fenceActive = !fenceActive
        } else {
            inFence[idx] = fenceActive
        }
    }

    val stripped = BooleanArray(lines.size)
    val parsedQuestions = mutableListOf<AskQuestionItem>()

    var i = 0
    while (i < lines.size) {
        if (inFence[i]) {
            i++
            continue
        }
        val firstMatch = OPTION_LINE_REGEX.matchEntire(lines[i])
        if (firstMatch == null || firstMatch.groupValues[1].toIntOrNull() != 1) {
            i++
            continue
        }

        val collectedLines = mutableListOf<Pair<Int, String>>()
        val optionIndices = mutableListOf<Int>()
        collectedLines.add(1 to firstMatch.groupValues[2])
        optionIndices.add(i)

        var cursor = i
        var expectedIndex = 2
        while (cursor + 1 < lines.size) {
            val nextIdx = cursor + 1
            if (inFence[nextIdx]) break
            val nextTrimmed = lines[nextIdx].trim()
            if (nextTrimmed.isEmpty()) {
                val peekIdx = nextIdx + 1
                if (peekIdx < lines.size && !inFence[peekIdx]) {
                    val peekMatch = OPTION_LINE_REGEX.matchEntire(lines[peekIdx])
                    if (peekMatch != null && peekMatch.groupValues[1].toIntOrNull() == expectedIndex) {
                        optionIndices.add(nextIdx)
                        optionIndices.add(peekIdx)
                        collectedLines.add(expectedIndex to peekMatch.groupValues[2])
                        expectedIndex++
                        cursor = peekIdx
                        continue
                    }
                }
                break
            }
            val nextMatch = OPTION_LINE_REGEX.matchEntire(lines[nextIdx])
            if (nextMatch != null && nextMatch.groupValues[1].toIntOrNull() == expectedIndex) {
                optionIndices.add(nextIdx)
                collectedLines.add(expectedIndex to nextMatch.groupValues[2])
                expectedIndex++
                cursor = nextIdx
                continue
            }
            break
        }

        if (collectedLines.size < 2) {
            i++
            continue
        }

        val optStartLine = i
        val optEndLine = cursor
        for (optIdx in optionIndices) {
            stripped[optIdx] = true
        }

        var isMultiSelect = false
        var qCursor = optStartLine - 1
        while (qCursor >= 0 && !stripped[qCursor] && lines[qCursor].trim().isEmpty() && (optStartLine - qCursor) <= 1) {
            stripped[qCursor] = true
            qCursor--
        }

        while (qCursor >= 0 && !inFence[qCursor] && !stripped[qCursor]) {
            val candidate = lines[qCursor].trim()
            if (MULTI_SELECT_ONLY_LINE_REGEX.matches(candidate)) {
                isMultiSelect = true
                stripped[qCursor] = true
                qCursor--
                continue
            }
            break
        }

        var questionText = ""
        if (qCursor >= 0 && !inFence[qCursor] && !stripped[qCursor]) {
            val candidate = lines[qCursor].trim()
            if (candidate.isNotEmpty() && !candidate.startsWith("---") && !candidate.startsWith("```")) {
                questionText = candidate
                stripped[qCursor] = true
                if (MULTI_SELECT_HINT_REGEX.containsMatchIn(candidate)) {
                    isMultiSelect = true
                }
                val prevIdx = qCursor - 1
                if (prevIdx >= 0 && !inFence[prevIdx] && !stripped[prevIdx]) {
                    val prevLine = lines[prevIdx].trim()
                    if (AGENT_HAS_QUESTIONS_REGEX.matches(prevLine)) {
                        stripped[prevIdx] = true
                    }
                }
            }
        }

        var postCursor = optEndLine + 1
        if (postCursor < lines.size && !inFence[postCursor] && lines[postCursor].trim().isEmpty()) {
            val afterBlank = postCursor + 1
            if (afterBlank < lines.size && !inFence[afterBlank]) {
                val afterText = lines[afterBlank].trim()
                if (REPLY_HINT_LINE_REGEX.matches(afterText) || MULTI_SELECT_ONLY_LINE_REGEX.matches(afterText)) {
                    stripped[postCursor] = true
                    stripped[afterBlank] = true
                    if (MULTI_SELECT_HINT_REGEX.containsMatchIn(afterText)) {
                        isMultiSelect = true
                    }
                    postCursor = afterBlank + 1
                }
            }
        } else if (postCursor < lines.size && !inFence[postCursor]) {
            val nextText = lines[postCursor].trim()
            if (REPLY_HINT_LINE_REGEX.matches(nextText) || MULTI_SELECT_ONLY_LINE_REGEX.matches(nextText)) {
                stripped[postCursor] = true
                if (MULTI_SELECT_HINT_REGEX.containsMatchIn(nextText)) {
                    isMultiSelect = true
                }
                postCursor++
            }
        }

        val options = collectedLines.map { (optNum, rawLabel) ->
            val (cleanLabel, recommended) = extractRecommendedAndCleanLabel(rawLabel)
            AskQuestionOption(
                index = optNum,
                label = cleanLabel,
                isRecommended = recommended,
            )
        }

        parsedQuestions.add(
            AskQuestionItem(
                question = questionText.ifBlank { "Select an option" },
                options = options.toImmutableList(),
                isMultiSelect = isMultiSelect,
            ),
        )

        i = postCursor.coerceAtLeast(optEndLine + 1)
    }

    if (parsedQuestions.isEmpty()) return null

    val remainingLines = mutableListOf<String>()
    var prevWasBlank = true
    for (idx in lines.indices) {
        if (stripped[idx]) continue
        val line = lines[idx]
        if (line.trim().isEmpty()) {
            if (!prevWasBlank) {
                remainingLines.add("")
                prevWasBlank = true
            }
        } else {
            remainingLines.add(line)
            prevWasBlank = false
        }
    }
    while (remainingLines.isNotEmpty() && remainingLines.last().trim().isEmpty()) {
        remainingLines.removeAt(remainingLines.lastIndex)
    }
    val cleanMessageText = remainingLines.joinToString("\n").trim()

    return ParsedTextQuestions(
        preamble = cleanMessageText,
        questions = parsedQuestions,
        cleanMessageText = cleanMessageText,
    )
}

private fun extractRecommendedAndCleanLabel(raw: String): Pair<String, Boolean> {
    val isRec = RECOMMENDED_TAG_REGEX.containsMatchIn(raw)
    val cleaned = RECOMMENDED_TAG_REGEX.replace(raw, " ")
        .replace(COLLAPSE_SPACES_REGEX, " ")
        .trim()
        .trimEnd('-', ':')
        .trim()
    return (cleaned.ifBlank { raw.trim() }) to isRec
}

fun formatAskQuestionReply(
    prompt: AskQuestionPrompt,
    selections: Map<Int, Set<Int>>,
    customAnswers: Map<Int, String>,
): String {
    if (prompt.questions.isEmpty()) return ""
    if (prompt.questions.size == 1) {
        return formatSingleQuestionAnswer(
            item = prompt.questions.first(),
            selectedIndices = selections[0].orEmpty(),
            customAnswer = customAnswers[0].orEmpty(),
        )
    }

    val parts = mutableListOf<String>()
    prompt.questions.forEachIndexed { qIdx, item ->
        val ans = formatSingleQuestionAnswer(
            item = item,
            selectedIndices = selections[qIdx].orEmpty(),
            customAnswer = customAnswers[qIdx].orEmpty(),
        )
        if (ans.isNotBlank()) {
            parts.add("${qIdx + 1}. $ans")
        }
    }
    return parts.joinToString("\n")
}

private fun formatSingleQuestionAnswer(
    item: AskQuestionItem,
    selectedIndices: Set<Int>,
    customAnswer: String,
): String {
    val chosen = item.options
        .filter { it.index in selectedIndices }
        .sortedBy { it.index }
        .map { "${it.index}. ${it.label}" }
    val trimmedCustom = customAnswer.trim()

    return when {
        chosen.isNotEmpty() && trimmedCustom.isNotEmpty() -> (chosen + trimmedCustom).joinToString("\n")
        chosen.isNotEmpty() -> chosen.joinToString("\n")
        trimmedCustom.isNotEmpty() -> trimmedCustom
        else -> ""
    }
}
