package dev.antigravityx.ui.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.AgxMotion
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgxTokensTest {

    @Test
    fun forPreset_mapsEveryThemePresetWithMatchingDarkFlag() {
        for (preset in ThemePreset.entries) {
            val palette = AgxPalettes.forPreset(preset)
            assertEquals(preset.isDark, palette.isDark)
        }
    }

    @Test
    fun claudeDark_usesPureWhiteOnDeepBlackWithAaContrastAndBoldTypography() {
        val palette = AgxPalettes.forPreset(ThemePreset.ClaudeDark)

        assertTrue(palette.isDark)
        assertEquals(Color(0xFF0D0D0D), palette.canvas)
        assertEquals(Color(0xFFFFFFFF), palette.textPrimary)
        assertEquals(Color.Transparent, palette.backdropGlow)
        assertTrue(contrastRatio(palette.textPrimary, palette.canvas) >= 15.0)
        assertTrue(contrastRatio(palette.textSecondary, palette.canvas) >= 10.0)
        assertTrue(contrastRatio(palette.textMuted, palette.canvas) >= 4.5)
        assertTrue(contrastRatio(palette.textOnAccent, palette.accentPrimary) >= 4.5)
        assertEquals(FontWeight.SemiBold, AgxClaudeDarkTypography.bodyLarge.fontWeight)
        assertTrue(AgxClaudeDarkTypography.bodyLarge.fontSize.value > AgxTypography.bodyLarge.fontSize.value)
        assertEquals(1f, palette.surfaceGlass.alpha, 0.001f)
        assertEquals(1f, palette.surfaceGlassElevated.alpha, 0.001f)
        assertEquals(Color(0xFFD97757), palette.accentSecondary)
    }

    @Test
    fun claudeMotionSpecs_areCriticallyDampedAndRespectReducedMotion() {
        assertTrue(AgxMotion.ClaudeGlideDamping >= 0.85f)
        assertTrue(AgxMotion.ClaudeCrispDamping >= 0.85f)
        assertTrue(AgxMotion.ClaudeCrispStiffness > AgxMotion.ClaudeGlideStiffness)
        assertTrue(AgxMotion.claudeGlideSpec<Float>(reducedMotion = true) is SnapSpec)
        assertTrue(AgxMotion.claudeCrispSpec<Float>(reducedMotion = true) is SnapSpec)
        assertTrue(AgxMotion.claudeGlideIntSizeSpec(reducedMotion = true) is SnapSpec)
        assertTrue(AgxMotion.claudeCrispIntSizeSpec(reducedMotion = true) is SnapSpec)
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = maxOf(relativeLuminance(foreground), relativeLuminance(background))
        val l2 = minOf(relativeLuminance(foreground), relativeLuminance(background))
        return (l1 + 0.05) / (l2 + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
