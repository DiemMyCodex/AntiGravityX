package dev.antigravityx.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import dev.antigravityx.model.ChatFontStyle
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.rememberIsReducedMotion

val LocalAgxColors = staticCompositionLocalOf { AgxPalettes.CrystalLight }

val LocalReducedMotion = staticCompositionLocalOf { false }

val LocalThemePreset = staticCompositionLocalOf { ThemePreset.CrystalLight }

val LocalChatFontStyle = staticCompositionLocalOf { ChatFontStyle.ClaudeSerif }

object AgxTheme {
    val colors: AgxColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAgxColors.current

    val reducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReducedMotion.current

    val preset: ThemePreset
        @Composable
        @ReadOnlyComposable
        get() = LocalThemePreset.current

    val chatFontStyle: ChatFontStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalChatFontStyle.current
}

@Composable
fun AgxTheme(
    preset: ThemePreset = ThemePreset.CrystalLight,
    chatFontStyle: ChatFontStyle = ChatFontStyle.ClaudeSerif,
    reducedMotionOverride: Boolean = false,
    content: @Composable () -> Unit,
) {
    val agxColors = remember(preset) { AgxPalettes.forPreset(preset) }
    val reducedMotion = rememberIsReducedMotion(override = reducedMotionOverride)
    val materialColorScheme = remember(agxColors) { agxColors.toMaterialColorScheme() }
    val typography = remember(preset) {
        if (preset == ThemePreset.ClaudeDark) AgxClaudeDarkTypography else AgxTypography
    }

    CompositionLocalProvider(
        LocalAgxColors provides agxColors,
        LocalReducedMotion provides reducedMotion,
        LocalThemePreset provides preset,
        LocalChatFontStyle provides chatFontStyle,
    ) {
        MaterialTheme(
            colorScheme = materialColorScheme,
            typography = typography,
            content = content,
        )
    }
}

private fun AgxColors.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accentPrimary,
        onPrimary = textOnAccent,
        primaryContainer = surfaceHover,
        onPrimaryContainer = textPrimary,
        secondary = accentSecondary,
        onSecondary = textOnAccent,
        secondaryContainer = surfaceSubtle,
        onSecondaryContainer = textPrimary,
        tertiary = accentPrismBlue,
        onTertiary = textOnAccent,
        background = canvas,
        onBackground = textPrimary,
        surface = surfaceGlassElevated,
        onSurface = textPrimary,
        surfaceVariant = surfaceSubtle,
        onSurfaceVariant = textSecondary,
        outline = borderHairline,
        outlineVariant = borderSubtle,
        error = error,
        onError = textOnAccent,
        errorContainer = errorSurface,
        onErrorContainer = error,
        scrim = scrim,
    )
} else {
    lightColorScheme(
        primary = accentPrimary,
        onPrimary = textOnAccent,
        primaryContainer = surfaceHover,
        onPrimaryContainer = textPrimary,
        secondary = accentSecondary,
        onSecondary = textOnAccent,
        secondaryContainer = surfaceSubtle,
        onSecondaryContainer = textPrimary,
        tertiary = accentPrismBlue,
        onTertiary = textOnAccent,
        background = canvas,
        onBackground = textPrimary,
        surface = surfaceGlassElevated,
        onSurface = textPrimary,
        surfaceVariant = surfaceSubtle,
        onSurfaceVariant = textSecondary,
        outline = borderHairline,
        outlineVariant = borderSubtle,
        error = error,
        onError = textOnAccent,
        errorContainer = errorSurface,
        onErrorContainer = error,
        scrim = scrim,
    )
}
