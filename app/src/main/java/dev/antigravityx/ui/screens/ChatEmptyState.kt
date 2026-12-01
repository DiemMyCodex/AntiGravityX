package dev.antigravityx.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.ConnectionState
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OverviewStats
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.components.ClaudeSunburstGlyph
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxFonts
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Immutable
private data class StarterPromptItem(
    val title: String,
    val prompt: String,
    val icon: ImageVector,
)

private val STARTER_PROMPTS: List<StarterPromptItem> = listOf(
    StarterPromptItem(
        title = "Build me a web app",
        prompt = "Build me a modern responsive web app with clean layout and interactive states.",
        icon = Icons.Rounded.Web,
    ),
    StarterPromptItem(
        title = "Audit this workspace",
        prompt = "Inspect the workspace structure, summarize key entry points, and flag any risks.",
        icon = Icons.Rounded.Code,
    ),
    StarterPromptItem(
        title = "Debug & refactor code",
        prompt = "Help me trace a bug, simplify complex logic, and verify with tests.",
        icon = Icons.Rounded.AutoFixHigh,
    ),
)

private val GREETING_EFFORT_PAREN_REGEX = Regex(
    "\\s*\\((low|medium|high|xhigh|ultra|max)\\)\\s*",
    RegexOption.IGNORE_CASE,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyWorkspaceBody(
    workspaceCwd: String,
    connectionState: ConnectionState,
    selectedModel: ModelInfo?,
    overviewStats: OverviewStats,
    selectedRange: StatsRange,
    onSelectRange: (StatsRange) -> Unit,
    onSelectStarterPrompt: (String) -> Unit,
    isStatsLoading: Boolean,
    topPadding: androidx.compose.ui.unit.Dp = AgxSpacing.sm,
    bottomPadding: androidx.compose.ui.unit.Dp = AgxSpacing.sm,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val shortCwd = remember(workspaceCwd) { formatShortCwd(workspaceCwd).ifEmpty { "workspace" } }
    val modelLine = remember(selectedModel?.label, selectedModel?.id) {
        selectedModel?.label?.ifBlank { selectedModel.id }?.let { raw ->
            GREETING_EFFORT_PAREN_REGEX.replace(raw, "").trim().ifBlank { raw }
        }
    }

    Box(modifier = modifier) {
        if (!isClaudeDark) {
            EmptyStateOpticalAura(
                reducedMotion = reducedMotion,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = AgxSpacing.md,
                    end = AgxSpacing.md,
                    top = topPadding,
                    bottom = bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            if (isClaudeDark) {
                val heroReveal = remember { Animatable(if (reducedMotion) 1f else 0f) }
                LaunchedEffect(reducedMotion) {
                    if (reducedMotion) {
                        if (heroReveal.value != 1f) heroReveal.snapTo(1f)
                    } else if (heroReveal.value < 1f) {
                        heroReveal.animateTo(1f, AgxMotion.ClaudeGlideFloat)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AgxSpacing.xl, bottom = AgxSpacing.xs)
                        .graphicsLayer {
                            val p = heroReveal.value
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 12.dp.toPx()
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
                ) {
                    ClaudeSunburstGlyph(
                        color = colors.accentSecondary,
                        animate = false,
                        modifier = Modifier.size(38.dp),
                    )
                    Text(
                        text = "What are we building?",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = AgxFonts.claudeSerif,
                            fontWeight = FontWeight.Medium,
                            fontSize = 26.sp,
                            lineHeight = 32.sp,
                        ),
                        color = colors.textPrimary,
                        textAlign = TextAlign.Center,
                    )
                    OpticalPill(
                        containerColor = colors.surfaceGlass,
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (modelLine != null) {
                                "$shortCwd · $modelLine"
                            } else {
                                "$shortCwd · agy acp"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AgxSpacing.xs, start = AgxSpacing.xs, end = AgxSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    Text(
                        text = "What are we building?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = if (modelLine != null) {
                            "Local Antigravity session ready with $modelLine."
                        } else {
                            "Local Antigravity workspace powered by agy acp."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                }
            }

            if (isClaudeDark) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    STARTER_PROMPTS.forEachIndexed { index, item ->
                        StarterPromptChip(
                            item = item,
                            staggerIndex = index,
                            reducedMotion = reducedMotion,
                            onClick = { onSelectStarterPrompt(item.prompt) },
                        )
                    }
                }

                OverviewStatsCard(
                    stats = overviewStats,
                    selectedRange = selectedRange,
                    onSelectRange = onSelectRange,
                    isLoading = isStatsLoading,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OverviewStatsCard(
                    stats = overviewStats,
                    selectedRange = selectedRange,
                    onSelectRange = onSelectRange,
                    isLoading = isStatsLoading,
                    modifier = Modifier.fillMaxWidth(),
                )

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    STARTER_PROMPTS.forEachIndexed { index, item ->
                        StarterPromptChip(
                            item = item,
                            staggerIndex = index,
                            reducedMotion = reducedMotion,
                            onClick = { onSelectStarterPrompt(item.prompt) },
                        )
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (isClaudeDark) Arrangement.Center else Arrangement.spacedBy(AgxSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                WorkspaceContextPill(
                    shortCwd = shortCwd,
                    connectionState = connectionState,
                )
            }
        }
    }
}

@Composable
private fun EmptyStateOpticalAura(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val phaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            phaseState.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (this@LaunchedEffect.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phaseState.floatValue = (phaseState.floatValue + dt * (PI.toFloat() / 8.4f)) % (2f * PI.toFloat())
                }
                lastNanos = frameNanos
            }
        }
    }
    val drift: Float = if (!reducedMotion) {
        (sin(phaseState.floatValue.toDouble()).toFloat() + 1f) * 0.5f
    } else {
        0.5f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val minDim = size.minDimension.coerceAtLeast(1f)
        val primaryAuraAlpha = if (colors.isDark) 0.16f else 0.24f
        val prismAuraAlpha = if (colors.isDark) 0.14f else 0.20f

        val orb1Center = Offset(
            x = w * (0.20f + 0.12f * drift),
            y = h * (0.76f - 0.08f * drift),
        )
        val orb2Center = Offset(
            x = w * (0.82f - 0.10f * drift),
            y = h * (0.84f - 0.06f * (1f - drift)),
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.accentSecondary.copy(alpha = primaryAuraAlpha),
                    Color.Transparent,
                ),
                center = orb1Center,
                radius = minDim * 0.72f,
            ),
            radius = minDim * 0.72f,
            center = orb1Center,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.accentPrismBlue.copy(alpha = prismAuraAlpha),
                    Color.Transparent,
                ),
                center = orb2Center,
                radius = minDim * 0.64f,
            ),
            radius = minDim * 0.64f,
            center = orb2Center,
        )
    }
}

@Composable
private fun WorkspaceContextPill(
    shortCwd: String,
    connectionState: ConnectionState,
) {
    val colors = AgxTheme.colors
    val (dotColor, statusText) = when (connectionState) {
        ConnectionState.Ready -> colors.success to "Live"
        ConnectionState.Connecting, ConnectionState.StartingRuntime -> colors.accentPrismBlue to "Starting"
        ConnectionState.SetupRequired -> colors.warning to "Setup"
        is ConnectionState.AuthRequired -> colors.warning to "Sign in"
        ConnectionState.Disconnected -> colors.textMuted to "Stopped"
        is ConnectionState.Error -> colors.error to "Error"
    }

    OpticalPill(
        containerColor = colors.surfaceGlass,
        borderColor = colors.borderHairline,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Text(
                text = "Local",
                style = AgxTextStyles.badge,
                color = colors.textSecondary,
                maxLines = 1,
            )
            Text(
                text = "|",
                style = AgxTextStyles.badge,
                color = colors.textMuted,
                maxLines = 1,
            )
            Text(
                text = shortCwd,
                style = AgxTextStyles.codeInline,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "|",
                style = AgxTextStyles.badge,
                color = colors.textMuted,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(color = dotColor, shape = CircleShape),
            )
            Text(
                text = statusText,
                style = AgxTextStyles.badge,
                color = colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StarterPromptChip(
    item: StarterPromptItem,
    staggerIndex: Int,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val reveal = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion, isClaudeDark) {
        if (reducedMotion) {
            if (reveal.value != 1f) reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            if (staggerIndex > 0) delay(staggerIndex * if (isClaudeDark) 36L else 55L)
            reveal.animateTo(
                1f,
                if (isClaudeDark) AgxMotion.ClaudeGlideFloat else AgxMotion.OndaBouncyFloat,
            )
        }
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.97f,
    )
    val chipShape = remember { RoundedCornerShape(AgxRadius.md.coerceAtLeast(0.dp)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                val p = reveal.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * 14.dp.toPx()
                scaleX = pressScale
                scaleY = pressScale
                shape = chipShape
                clip = true
            }
            .background(colors.surfaceGlass)
            .border(width = 1.dp, color = colors.borderHairline, shape = chipShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = when {
                isClaudeDark -> colors.accentSecondary
                colors.isDark -> colors.accentPrismBlue
                else -> colors.accentPrimary
            },
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

