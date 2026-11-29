package dev.antigravityx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThoughtTranslatorTest {

    @Test
    fun needsVietnameseTranslation_detectsEnglishVsVietnameseAndCode() {
        assertTrue(
            ThoughtTranslator.needsVietnameseTranslation(
                "Evaluating font candidates from Google Fonts against the target typography shown in the image.",
            ),
        )
        assertFalse(
            ThoughtTranslator.needsVietnameseTranslation(
                "Đang kiểm tra các biến thể phông chữ tiếng Việt và căn chỉnh hiển thị trên màn hình.",
            ),
        )
        assertFalse(ThoughtTranslator.needsVietnameseTranslation("`src/Main.kt`"))
        assertFalse(ThoughtTranslator.needsVietnameseTranslation("   "))
    }

    @Test
    fun maskAndUnmaskTechnicalTokens_preservesInlineCodeFencesAndUrls() {
        val input = "Inspecting `MarkdownParser.kt` and [docs](https://example.com/a/b) before editing:\n```kotlin\nval x = 1\n```"
        val (masked, tokens) = ThoughtTranslator.maskTechnicalTokens(input)

        assertFalse(masked.contains("MarkdownParser.kt"))
        assertFalse(masked.contains("https://example.com/a/b"))
        assertFalse(masked.contains("val x = 1"))
        assertEquals(3, tokens.size)

        val simulatedTranslated = masked.replace("[[0]]", "[[ 0 ]]")
        val restored = ThoughtTranslator.unmaskTechnicalTokens(simulatedTranslated, tokens)
        assertEquals(input, restored)
    }

    @Test
    fun parseGoogleTranslateResponse_concatenatesTranslatedSegmentsSafely() {
        val raw = """[[["Đang kiểm tra ", "Checking ", null, null, 1],["tệp nguồn.", "source files.", null, null, 1]], null, "en"]"""
        assertEquals("Đang kiểm tra tệp nguồn.", ThoughtTranslator.parseGoogleTranslateResponse(raw))
        assertNull(ThoughtTranslator.parseGoogleTranslateResponse("not-json"))
        assertNull(ThoughtTranslator.parseGoogleTranslateResponse("{}"))
    }
}
