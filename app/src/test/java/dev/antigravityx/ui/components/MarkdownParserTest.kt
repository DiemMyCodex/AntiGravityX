package dev.antigravityx.ui.components

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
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

    @Test
    fun parseInlineMarkdown_handlesRealChatRegressionCasesWithUprightCode() {
        val case1 = parseInlineMarkdown(
            "*(Ghi chú test 1 — nghiêng bọc ngoài: [MarkdownParser.kt](file:///root/workspaces/apps/AntiGravityX/app/src/main/java/dev/antigravityx/ui/components/MarkdownParser.kt) và `inline code` kèm `*dấu sao trong code*`, xem link còn bị xổ thô không.)*",
            AgxPalettes.CrystalLight,
            isError = false,
        )
        assertFalse(case1.text.contains("file:///"))
        assertFalse(case1.text.contains("`"))
        assertTrue(case1.text.contains("*dấu sao trong code*"))
        assertTrue(case1.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(case1.spanStyles.any { it.item.fontFamily == FontFamily.Monospace && it.item.fontStyle == FontStyle.Normal })
        assertTrue(case1.spanStyles.any { it.item.textDecoration == TextDecoration.Underline })

        val case2 = parseInlineMarkdown(
            "***Ca test 2 — đậm nghiêng bọc ngoài: mở thử [MarkdownParserTest.kt](file:///root/workspaces/apps/AntiGravityX/app/src/test/java/dev/antigravityx/ui/components/MarkdownParserTest.kt) và `node --version`***",
            AgxPalettes.CrystalLight,
            isError = false,
        )
        assertFalse(case2.text.contains("*"))
        assertFalse(case2.text.contains("file:///"))
        assertFalse(case2.text.contains("`"))
        assertTrue(case2.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold })
        assertTrue(case2.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(case2.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
        assertTrue(case2.spanStyles.any { it.item.textDecoration == TextDecoration.Underline })

        val case3 = parseInlineMarkdown(
            "*Ca test 3 — nghiêng bọc **chữ đậm** cùng `code` lồng bên trong.*",
            AgxPalettes.CrystalLight,
            isError = false,
        )
        assertFalse(case3.text.contains("*"))
        assertFalse(case3.text.contains("`"))
        assertTrue(case3.text.contains("Ca test 3 — nghiêng bọc chữ đậm cùng  code  lồng bên trong."))
        assertTrue(case3.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(case3.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold })
        assertTrue(case3.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
    }

    @Test
    fun parseMarkdownBlocks_propagatesExtraBoldWeightForClaudeDark() {
        val codeOverride = SpanStyle(
            fontFamily = FontFamily.Monospace,
            fontStyle = FontStyle.Normal,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            color = AgxPalettes.ClaudeDark.textPrimary,
            background = AgxPalettes.ClaudeDark.surfaceSubtle,
        )
        val blocks = parseMarkdownBlocks(
            text = "- **Google:** Dòng `Gemini 4`\n\nĐoạn **in đậm** rõ nét.",
            colors = AgxPalettes.ClaudeDark,
            isError = false,
            boldWeight = FontWeight.ExtraBold,
            codeSpanStyleOverride = codeOverride,
        )

        assertEquals(2, blocks.size)
        val listItem = blocks[0] as MarkdownBlock.ListItem
        val paragraph = blocks[1] as MarkdownBlock.Paragraph
        assertTrue(listItem.content.spanStyles.any { it.item.fontWeight == FontWeight.ExtraBold })
        assertTrue(listItem.content.spanStyles.any { it.item.fontSize == 15.sp && it.item.background == AgxPalettes.ClaudeDark.surfaceSubtle })
        assertTrue(paragraph.content.spanStyles.any { it.item.fontWeight == FontWeight.ExtraBold })
    }
}
