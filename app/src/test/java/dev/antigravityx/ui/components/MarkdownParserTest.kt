package dev.antigravityx.ui.components

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import dev.antigravityx.ui.theme.AgxPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parseInlineMarkdown_parsesLinksAndCodeSpansInsideItalic() {
        val raw = "*(Ghi chú: trong `~/.gemini/` có [web-design-guidelines](file:///root/.gemini/config/skills/web-design-guidelines/SKILL.md) và [docs](https://example.com/a*b).)*"
        val result = parseInlineMarkdown(raw, AgxPalettes.CrystalLight, isError = false)
        val plain = result.text

        assertFalse(plain.contains("file:///"))
        assertFalse(plain.contains("https://"))
        assertFalse(plain.contains("`"))
        assertTrue(plain.contains("web-design-guidelines"))
        assertTrue(plain.contains("docs"))

        val urlLinks = result.getLinkAnnotations(0, plain.length)
        assertEquals(1, urlLinks.size)
        assertEquals("https://example.com/a*b", (urlLinks.first().item as LinkAnnotation.Url).url)

        assertTrue(result.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(result.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
        assertTrue(result.spanStyles.any { it.item.textDecoration == TextDecoration.Underline })
    }

    @Test
    fun parseInlineMarkdown_parsesNestedFormattingInsideBoldAndBoldItalic() {
        val result = parseInlineMarkdown(
            "***xem [link](https://example.com) và `cmd`*** cùng *chữ **đậm** lồng*",
            AgxPalettes.CrystalLight,
            isError = false,
        )
        val plain = result.text

        assertFalse(plain.contains("*"))
        assertFalse(plain.contains("`"))
        assertTrue(plain.contains("xem link và  cmd  cùng chữ đậm lồng"))
        assertTrue(result.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold })
        assertTrue(result.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertEquals(1, result.getLinkAnnotations(0, plain.length).size)
    }

    @Test
    fun parseInlineMarkdown_skipsAsteriskInsideCodeSpanWhenClosingItalic() {
        val result = parseInlineMarkdown(
            "*dùng `a * b` ở đây*",
            AgxPalettes.CrystalLight,
            isError = false,
        )

        assertEquals("dùng  a * b  ở đây", result.text)
        assertTrue(result.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(result.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
    }
}
