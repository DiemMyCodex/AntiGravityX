package dev.antigravityx.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object ThoughtTranslator {

    private val VIETNAMESE_DIACRITIC_REGEX = Regex(
        "[àáảãạăằắẳẵặâầấẩẫậđèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵ]",
        RegexOption.IGNORE_CASE,
    )
    private val LATIN_LETTER_REGEX = Regex("[A-Za-z]")
    private val FENCE_REGEX = Regex("```[\\s\\S]*?```")
    private val INLINE_CODE_REGEX = Regex("`[^`\\n]+`")
    private val URL_REGEX = Regex("https?://[^\\s)\\]>\"']+|file://[^\\s)\\]>\"']+")
    private val PLACEHOLDER_REGEX = Regex("\\[\\[\\s*(\\d+)\\s*]]")

    private val cacheLock = Any()
    private val translationCache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > 256
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    fun needsVietnameseTranslation(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val strippedCode = FENCE_REGEX.replace(INLINE_CODE_REGEX.replace(trimmed, " "), " ")
        val viMatches = VIETNAMESE_DIACRITIC_REGEX.findAll(strippedCode).count()
        val latinMatches = LATIN_LETTER_REGEX.findAll(strippedCode).count()
        if (viMatches >= 3) return false
        if (latinMatches == 0) return false
        if (viMatches > 0 && viMatches * 20 >= latinMatches) return false
        return latinMatches >= 12
    }

    internal fun maskTechnicalTokens(raw: String): Pair<String, List<String>> {
        val tokens = ArrayList<String>()
        fun stash(value: String): String {
            val idx = tokens.size
            tokens.add(value)
            return "[[$idx]]"
        }

        var masked = FENCE_REGEX.replace(raw) { stash(it.value) }
        masked = INLINE_CODE_REGEX.replace(masked) { stash(it.value) }
        masked = URL_REGEX.replace(masked) { stash(it.value) }
        return masked to tokens
    }

    internal fun unmaskTechnicalTokens(
        translated: String,
        tokens: List<String>,
    ): String {
        if (tokens.isEmpty()) return translated
        return PLACEHOLDER_REGEX.replace(translated) { match ->
            val idx = match.groupValues[1].toIntOrNull()
            if (idx != null && idx in tokens.indices) {
                tokens[idx]
            } else {
                match.value
            }
        }
    }

    internal fun parseGoogleTranslateResponse(rawJson: String): String? {
        val root = runCatching { BridgeProtocol.json.parseToJsonElement(rawJson) as? JsonArray }
            .getOrNull() ?: return null
        val segments = root.firstOrNull() as? JsonArray ?: return null
        val sb = StringBuilder()
        for (elem in segments) {
            val tuple = elem as? JsonArray ?: continue
            val chunk = tuple.firstOrNull()?.jsonPrimitive?.contentOrNull ?: continue
            sb.append(chunk)
        }
        return sb.toString().trim().takeIf { it.isNotEmpty() }
    }

    fun cachedOrNull(paragraph: String): String? {
        val key = paragraph.trim()
        if (key.isEmpty()) return null
        synchronized(cacheLock) {
            return translationCache[key]
        }
    }

    suspend fun translateParagraphToVietnamese(paragraph: String): String {
        val key = paragraph.trim()
        if (key.isEmpty() || !needsVietnameseTranslation(key)) return paragraph

        synchronized(cacheLock) {
            translationCache[key]?.let { return it }
        }

        val safeText = BridgeProtocol.redactSecrets(key)
        val (masked, tokens) = maskTechnicalTokens(safeText)
        if (masked.isBlank()) return paragraph

        val translated = withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://translate.googleapis.com/translate_a/single".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("client", "gtx")
                    .addQueryParameter("sl", "auto")
                    .addQueryParameter("tl", "vi")
                    .addQueryParameter("dt", "t")
                    .addQueryParameter("q", masked)
                    .build()
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .get()
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    val body = response.body?.string().orEmpty()
                    parseGoogleTranslateResponse(body)
                }
            }.getOrNull()
        } ?: return paragraph

        val restored = unmaskTechnicalTokens(translated, tokens)
            .replace(Regex(" \\*([^*\\n]+)\\* "), " *$1* ")
            .trim()
            .ifBlank { paragraph }

        synchronized(cacheLock) {
            translationCache[key] = restored
        }
        return restored
    }
}
