package dev.antigravityx.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.R
import dev.antigravityx.model.ThemePreset
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Centralized optical color tokens for all 4 Obsidian-Prism-inspired themes.
 * All foreground/background pairs are calibrated for WCAG AA (>= 4.5:1) contrast.
 */
@Immutable
data class AgxColors(
    val isDark: Boolean,
    val canvas: Color,
    val backdropStart: Color,
    val backdropMid: Color,
    val backdropEnd: Color,
    val backdropGlow: Color,
    val surfaceGlass: Color,
    val surfaceGlassElevated: Color,
    val surfaceSubtle: Color,
    val surfaceHover: Color,
    val scrim: Color,
    val borderHairline: Color,
    val borderSubtle: Color,
    val prismRimStart: Color,
    val prismRimEnd: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textOnAccent: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val accentPrismBlue: Color,
    val nebulaTrackStart: Color,
    val nebulaTrackMid: Color,
    val nebulaTrackEnd: Color,
    val nebulaStar: Color,
    val success: Color,
    val successSurface: Color,
    val warning: Color,
    val warningSurface: Color,
    val error: Color,
    val errorSurface: Color,
    val diffAddBg: Color,
    val diffAddText: Color,
    val diffRemoveBg: Color,
    val diffRemoveText: Color,
    val heatmapLevels: ImmutableList<Color>,
) {
    fun heatmapColor(level: Int): Color =
        heatmapLevels[level.coerceIn(0, heatmapLevels.lastIndex)]
}

object AgxPalettes {
    val CrystalLight: AgxColors = AgxColors(
        isDark = false,
        canvas = Color(0xFFF5F7FC),
        backdropStart = Color(0xFFDCE7FF),
        backdropMid = Color(0xFFE7DCFF),
        backdropEnd = Color(0xFFF6F8FD),
        backdropGlow = Color(0x47C4B5FD),
        surfaceGlass = Color(0xDBFFFFFF),
        surfaceGlassElevated = Color(0xF2FFFFFF),
        surfaceSubtle = Color(0xFFEEF2FA),
        surfaceHover = Color(0xFFE4EAF7),
        scrim = Color(0x520F172A),
        borderHairline = Color(0xFFD5DDF0),
        borderSubtle = Color(0xFFE4E9F5),
        prismRimStart = Color(0xFFFFFFFF),
        prismRimEnd = Color(0xFFC7D7FE),
        textPrimary = Color(0xFF111827),
        textSecondary = Color(0xFF4B5563),
        textMuted = Color(0xFF525B6B),
        textOnAccent = Color(0xFFFFFFFF),
        accentPrimary = Color(0xFF7C3AED),
        accentSecondary = Color(0xFFA855F7),
        accentPrismBlue = Color(0xFF3186FF),
        nebulaTrackStart = Color(0xFF3186FF),
        nebulaTrackMid = Color(0xFF7C3AED),
        nebulaTrackEnd = Color(0xFFA855F7),
        nebulaStar = Color(0xFFFDF4FF),
        success = Color(0xFF047857),
        successSurface = Color(0xFFD1FAE5),
        warning = Color(0xFFB45309),
        warningSurface = Color(0xFFFEF3C7),
        error = Color(0xFFB91C1C),
        errorSurface = Color(0xFFFEE2E2),
        diffAddBg = Color(0xFFE6F9F0),
        diffAddText = Color(0xFF065F46),
        diffRemoveBg = Color(0xFFFDECEC),
        diffRemoveText = Color(0xFF991B1B),
        heatmapLevels = persistentListOf(
            Color(0xFFE7ECF7),
            Color(0xFFD5C8FE),
            Color(0xFFB394FA),
            Color(0xFF8B5CF6),
            Color(0xFF6D28D9),
        ),
    )

    val AlbumWarm: AgxColors = AgxColors(
        isDark = false,
        canvas = Color(0xFFFAF7F2),
        backdropStart = Color(0xFFFDE8D7),
        backdropMid = Color(0xFFF9DFEC),
        backdropEnd = Color(0xFFFAF7F2),
        backdropGlow = Color(0x40F5C2A8),
        surfaceGlass = Color(0xDDFFFDF9),
        surfaceGlassElevated = Color(0xF4FFFDF9),
        surfaceSubtle = Color(0xFFF3ECE2),
        surfaceHover = Color(0xFFEBE1D5),
        scrim = Color(0x521F1A17),
        borderHairline = Color(0xFFE2D7C9),
        borderSubtle = Color(0xFFECE3D7),
        prismRimStart = Color(0xFFFFFDF9),
        prismRimEnd = Color(0xFFF2C8B8),
        textPrimary = Color(0xFF1F1A17),
        textSecondary = Color(0xFF574D45),
        textMuted = Color(0xFF63584F),
        textOnAccent = Color(0xFFFFFFFF),
        accentPrimary = Color(0xFF7C3AED),
        accentSecondary = Color(0xFFC05678),
        accentPrismBlue = Color(0xFF3B6EE8),
        nebulaTrackStart = Color(0xFFD97706),
        nebulaTrackMid = Color(0xFF9333EA),
        nebulaTrackEnd = Color(0xFFC05678),
        nebulaStar = Color(0xFFFFFBEB),
        success = Color(0xFF047857),
        successSurface = Color(0xFFDCEFE6),
        warning = Color(0xFFB45309),
        warningSurface = Color(0xFFFCE9C8),
        error = Color(0xFFB91C1C),
        errorSurface = Color(0xFFFCE2E0),
        diffAddBg = Color(0xFFE8F5EC),
        diffAddText = Color(0xFF065F46),
        diffRemoveBg = Color(0xFFFCE8E6),
        diffRemoveText = Color(0xFF991B1B),
        heatmapLevels = persistentListOf(
            Color(0xFFEDE5DA),
            Color(0xFFF3C6B8),
            Color(0xFFE2969E),
            Color(0xFFB55A8A),
            Color(0xFF7C3AED),
        ),
    )

    val ObsidianDark: AgxColors = AgxColors(
        isDark = true,
        canvas = Color(0xFF0B0E17),
        backdropStart = Color(0xFF10172B),
        backdropMid = Color(0xFF1A1333),
        backdropEnd = Color(0xFF0B0E17),
        backdropGlow = Color(0x387C3AED),
        surfaceGlass = Color(0xDC141A29),
        surfaceGlassElevated = Color(0xF01B2336),
        surfaceSubtle = Color(0xFF192033),
        surfaceHover = Color(0xFF232C45),
        scrim = Color(0x8C05070C),
        borderHairline = Color(0xFF2B3550),
        borderSubtle = Color(0xFF1E263B),
        prismRimStart = Color(0xFF60A5FA),
        prismRimEnd = Color(0xFFA78BFA),
        textPrimary = Color(0xFFF3F4F6),
        textSecondary = Color(0xFFB4BCD0),
        textMuted = Color(0xFF8E99B3),
        textOnAccent = Color(0xFFFFFFFF),
        accentPrimary = Color(0xFF7C3AED),
        accentSecondary = Color(0xFFA78BFA),
        accentPrismBlue = Color(0xFF60A5FA),
        nebulaTrackStart = Color(0xFF60A5FA),
        nebulaTrackMid = Color(0xFF7C3AED),
        nebulaTrackEnd = Color(0xFFA78BFA),
        nebulaStar = Color(0xFFFFFFFF),
        success = Color(0xFF34D399),
        successSurface = Color(0xFF0F2E26),
        warning = Color(0xFFFBBF24),
        warningSurface = Color(0xFF33260F),
        error = Color(0xFFF87171),
        errorSurface = Color(0xFF38161A),
        diffAddBg = Color(0xFF102B24),
        diffAddText = Color(0xFF6EE7B7),
        diffRemoveBg = Color(0xFF33151B),
        diffRemoveText = Color(0xFFFCA5A5),
        heatmapLevels = persistentListOf(
            Color(0xFF192136),
            Color(0xFF31285C),
            Color(0xFF533994),
            Color(0xFF7C3AED),
            Color(0xFFA78BFA),
        ),
    )

    val CharcoalWarm: AgxColors = AgxColors(
        isDark = true,
        canvas = Color(0xFF141210),
        backdropStart = Color(0xFF221B15),
        backdropMid = Color(0xFF211726),
        backdropEnd = Color(0xFF141210),
        backdropGlow = Color(0x30D97706),
        surfaceGlass = Color(0xD6201D1A),
        surfaceGlassElevated = Color(0xED2A2622),
        surfaceSubtle = Color(0xFF26221E),
        surfaceHover = Color(0xFF332D28),
        scrim = Color(0x8C0A0908),
        borderHairline = Color(0xFF3B352E),
        borderSubtle = Color(0xFF2C2722),
        prismRimStart = Color(0xFFF59E0B),
        prismRimEnd = Color(0xFFA78BFA),
        textPrimary = Color(0xFFF5F2EE),
        textSecondary = Color(0xFFC4BAB0),
        textMuted = Color(0xFF9E9388),
        textOnAccent = Color(0xFFFFFFFF),
        accentPrimary = Color(0xFF7C3AED),
        accentSecondary = Color(0xFFC4B5FD),
        accentPrismBlue = Color(0xFFF59E0B),
        nebulaTrackStart = Color(0xFFF59E0B),
        nebulaTrackMid = Color(0xFF9333EA),
        nebulaTrackEnd = Color(0xFFA78BFA),
        nebulaStar = Color(0xFFFFFBEB),
        success = Color(0xFF34D399),
        successSurface = Color(0xFF152C24),
        warning = Color(0xFFFBBF24),
        warningSurface = Color(0xFF352710),
        error = Color(0xFFF87171),
        errorSurface = Color(0xFF3A1818),
        diffAddBg = Color(0xFF142A21),
        diffAddText = Color(0xFF6EE7B7),
        diffRemoveBg = Color(0xFF361818),
        diffRemoveText = Color(0xFFFCA5A5),
        heatmapLevels = persistentListOf(
            Color(0xFF28231E),
            Color(0xFF4F3424),
            Color(0xFF7D4B34),
            Color(0xFFB46945),
            Color(0xFFF59E0B),
        ),
    )

    val ClaudeDark: AgxColors = AgxColors(
        isDark = true,
        canvas = Color(0xFF0D0D0D),
        backdropStart = Color(0xFF0D0D0D),
        backdropMid = Color(0xFF10100F),
        backdropEnd = Color(0xFF090909),
        backdropGlow = Color.Transparent,
        surfaceGlass = Color(0xEE181817),
        surfaceGlassElevated = Color(0xF720201E),
        surfaceSubtle = Color(0xFF1A1A19),
        surfaceHover = Color(0xFF292927),
        scrim = Color(0xB8000000),
        borderHairline = Color(0xFF343431),
        borderSubtle = Color(0xFF262624),
        prismRimStart = Color(0xFF4C4C48),
        prismRimEnd = Color(0xFF2E2E2B),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFD6D6D2),
        textMuted = Color(0xFF9C9C97),
        textOnAccent = Color(0xFFFFFFFF),
        accentPrimary = Color(0xFFBC5534),
        accentSecondary = Color(0xFFE59A7E),
        accentPrismBlue = Color(0xFFE8E6DF),
        nebulaTrackStart = Color(0xFF8C4A33),
        nebulaTrackMid = Color(0xFFBC5534),
        nebulaTrackEnd = Color(0xFFE59A7E),
        nebulaStar = Color(0xFFFFFFFF),
        success = Color(0xFF4ADE80),
        successSurface = Color(0xFF11291B),
        warning = Color(0xFFFBBF24),
        warningSurface = Color(0xFF2E230E),
        error = Color(0xFFF87171),
        errorSurface = Color(0xFF331416),
        diffAddBg = Color(0xFF11261B),
        diffAddText = Color(0xFF86EFAC),
        diffRemoveBg = Color(0xFF301417),
        diffRemoveText = Color(0xFFFCA5A5),
        heatmapLevels = persistentListOf(
            Color(0xFF1E1E1C),
            Color(0xFF47271C),
            Color(0xFF753B27),
            Color(0xFFA64F34),
            Color(0xFFD97757),
        ),
    )

    fun forPreset(preset: ThemePreset): AgxColors = when (preset) {
        ThemePreset.CrystalLight -> CrystalLight
        ThemePreset.AlbumWarm -> AlbumWarm
        ThemePreset.ObsidianDark -> ObsidianDark
        ThemePreset.CharcoalWarm -> CharcoalWarm
        ThemePreset.ClaudeDark -> ClaudeDark
    }
}

object AgxSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp
    val minTapTarget = 48.dp
}

object AgxRadius {
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val sheet = 28.dp
    val pill = 999.dp
}

object AgxElevation {
    val none = 0.dp
    val subtle = 2.dp
    val card = 6.dp
    val floating = 12.dp
    val sheet = 16.dp
    val glassBlurRadius = 20.dp
    val backdropBlurRadius = 32.dp
}

@OptIn(ExperimentalTextApi::class)
object AgxFonts {
    val claudeSerif: FontFamily by lazy {
        val weights = listOf(
            FontWeight.Normal,
            FontWeight.Medium,
            FontWeight.SemiBold,
            FontWeight.Bold,
            FontWeight.ExtraBold,
        )
        FontFamily(
            weights.flatMap { weight ->
                val variation = FontVariation.Settings(
                    FontVariation.weight(weight.weight),
                    FontVariation.Setting("opsz", 16f),
                )
                listOf(
                    Font(
                        resId = R.font.claude_serif_regular,
                        weight = weight,
                        style = FontStyle.Normal,
                        variationSettings = variation,
                    ),
                    Font(
                        resId = R.font.claude_serif_italic,
                        weight = weight,
                        style = FontStyle.Italic,
                        variationSettings = variation,
                    ),
                )
            },
        )
    }
}

object AgxTextStyles {
    val metricValue = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
    )
    val codeInline = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )
    val codeBlock = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )
    val badge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
    )
}

val AgxTypography: Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
    ),
)

val AgxClaudeDarkTypography: Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.15.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.25.sp,
    ),
)
