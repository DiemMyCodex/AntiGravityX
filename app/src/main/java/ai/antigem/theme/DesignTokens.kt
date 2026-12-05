package ai.antigem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Centralized Design System tokens for AntiGravityX v2.1.3.
 * Keeps spacing, radii, elevation, palette, glass, and typography consistent across screens.
 */
object DesignSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val minTouchTarget = 48.dp
}

object DesignRadii {
    val chip = 12.dp
    val card = 20.dp
    val glass = 28.dp
    val chipShape = RoundedCornerShape(chip)
    val cardShape = RoundedCornerShape(card)
    val glassShape = RoundedCornerShape(glass)
    val sheetShape = RoundedCornerShape(topStart = glass, topEnd = glass)
    val pillShape = RoundedCornerShape(50)
}

object DesignElevation {
    val none = 0.dp
    val subtle = 4.dp
    val card = 8.dp
    val floating = 14.dp
    val modal = 20.dp
}

object DesignPalette {
    val NavyBase = Color(0xFF0A0F1A)
    val NavySurface = Color(0xFF101726)
    val NavyCard = Color(0xFF141820)
    val NavyElevated = Color(0xFF1A2233)
    val NavyBorder = Color(0xFF263147)

    val ElectricBlue = Color(0xFF3B82F6)
    val ElectricBlueBright = Color(0xFF60A5FA)
    val ElectricBlueDeep = Color(0xFF2563EB)

    val SemanticGreen = Color(0xFF22C55E)
    val SemanticAmber = Color(0xFFF59E0B)
    val SemanticRed = Color(0xFFEF4444)

    // Cool translucent slate for inline code chips (replaces amber/terracotta wash)
    val InlineCodeBgDark = Color(0xFF1E293B).copy(alpha = 0.78f)
    val InlineCodeBorderDark = Color(0xFF475569).copy(alpha = 0.48f)
    val InlineCodeTextDark = Color(0xFFE2E8F0)

    val InlineCodeBgLight = Color(0xFFF1F5F9)
    val InlineCodeBorderLight = Color(0xFFCBD5E1)
    val InlineCodeTextLight = Color(0xFF0F172A)

    // Faint atmospheric radial glow colors behind the chat canvas
    val BackdropGlowBlue = Color(0xFF3B82F6)
    val BackdropGlowPurple = Color(0xFF7C3AED)

    fun inlineCodeBg(isDark: Boolean): Color = if (isDark) InlineCodeBgDark else InlineCodeBgLight
    fun inlineCodeText(isDark: Boolean): Color = if (isDark) InlineCodeTextDark else InlineCodeTextLight
    fun inlineCodeBorder(isDark: Boolean): Color = if (isDark) InlineCodeBorderDark else InlineCodeBorderLight
}

object DesignGlass {
    val BlurRadius = 32.dp
    val TintDark = Color(0xFF141820)
    const val TintAlphaSubtle = 0.30f
    const val TintAlphaCard = 0.34f
    const val TintAlphaElevated = 0.36f
    const val TintAlphaFloating = 0.38f

    const val FallbackAlphaSubtle = 0.72f
    const val FallbackAlphaCard = 0.80f
    const val FallbackAlphaElevated = 0.86f
    const val FallbackAlphaFloating = 0.90f

    const val EdgeLightAlpha = 0.12f
    const val TopHighlightAlpha = 0.15f
    val BorderWidth = 1.dp
}

object DesignTypography {
    // Generous lineHeight gives Vietnamese diacritics breathing room without clipping
    val scale = Typography(
        headlineMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 30.sp,
            letterSpacing = (-0.3).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 19.sp,
            lineHeight = 26.sp,
            letterSpacing = (-0.2).sp
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 26.sp,
            letterSpacing = (-0.1).sp
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 23.sp
        ),
        titleSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 15.5.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.1.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 21.5.sp
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 12.5.sp,
            lineHeight = 18.5.sp
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.2.sp
        )
    )

    val CodeInline = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 18.sp
    )

    val StatsMono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
}
