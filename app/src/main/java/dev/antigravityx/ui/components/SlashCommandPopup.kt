package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Default Antigravity slash commands catalog available before or alongside
 * live commands advertised by the ACP bridge.
 */
val DEFAULT_SLASH_COMMANDS: ImmutableList<SlashCommand> = persistentListOf(
    SlashCommand(
        name = "plan",
        description = "Draft a step-by-step plan before editing",
        inputHint = "<task>",
    ),
    SlashCommand(
        name = "teamwork",
        description = "Coordinate multi-role specialist workflow",
        inputHint = "<goal>",
    ),
    SlashCommand(
        name = "goal",
        description = "Run an autonomous thorough loop until verified",
        inputHint = "<objective>",
    ),
    SlashCommand(
        name = "grill-me",
        description = "Stress-test design choices with targeted questions",
        inputHint = "<topic>",
    ),
    SlashCommand(
        name = "boost",
        description = "Raise reasoning depth for the current turn",
    ),
    SlashCommand(
        name = "compact",
        description = "Summarize conversation history to free context",
    ),
    SlashCommand(
        name = "schedule",
        description = "Set a one-shot timer or recurring cron prompt",
        inputHint = "<when> <prompt>",
    ),
    SlashCommand(
        name = "browser",
        description = "Inspect or interact with a live web page",
        inputHint = "<url>",
    ),
    SlashCommand(
        name = "learn",
        description = "Persist a solved workflow rule for future tasks",
        inputHint = "<note>",
    ),
    SlashCommand(
        name = "swarm",
        description = "Spawn parallel worker agents on a shared board",
        inputHint = "<task>",
    ),
    SlashCommand(
        name = "clear",
        description = "Reset the active conversation thread",
    ),
    SlashCommand(
        name = "models",
        description = "List or switch available AI models",
    ),
    SlashCommand(
        name = "status",
        description = "Show bridge health, session and token usage",
    ),
    SlashCommand(
        name = "usage",
        description = "Show 5h & weekly model quota limits",
    ),
)

/**
 * Optical elevated glass slash command picker filtering commands by query.
 * Capped at 240dp scroll height with smooth animateContentSize spring, animated
 * item placement, >=48dp tactile spring rows, and GPU-only press scale.
 */
@Composable
fun SlashCommandPopup(
    commands: ImmutableList<SlashCommand>,
    query: String,
    onSelectCommand: (SlashCommand) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current

    val cleanQuery = remember(query) {
        query.trim().removePrefix("/").lowercase()
    }
    val filtered = remember(commands, cleanQuery) {
        val source = if (commands.isEmpty()) DEFAULT_SLASH_COMMANDS else commands
        filterSlashCommands(source, cleanQuery)
    }

    val dismissInteraction = remember { MutableInteractionSource() }
    val dismissPressed by dismissInteraction.collectIsPressedAsState()
    val dismissScale = rememberPressScaleState(
        pressed = dismissPressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.88f,
    )

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.lg,
        blurRadius = 22.dp,
        elevation = AgxElevation.floating,
        elevated = true,
        frostedBackdrop = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = AgxMotion.standardSpec(reducedMotion = reducedMotion),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AgxSpacing.md, end = AgxSpacing.xs, top = AgxSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (cleanQuery.isEmpty()) "Slash commands" else "Commands matching /$cleanQuery",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .graphicsLayer {
                            scaleX = dismissScale.value
                            scaleY = dismissScale.value
                        }
                        .clip(RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)))
                        .clickable(
                            interactionSource = dismissInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismiss()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss commands",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.borderSubtle),
            )

            AnimatedContent(
                targetState = filtered.isEmpty(),
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(animationSpec = AgxMotion.snappySpring()) togetherWith
                            fadeOut(animationSpec = AgxMotion.snappySpring())
                    }
                },
                label = "agx_slash_empty_transition",
            ) { isEmpty ->
                if (isEmpty) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.lg),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = "No commands match /$cleanQuery",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                    ) {
                        itemsIndexed(
                            items = filtered,
                            key = { _, cmd -> cmd.name },
                        ) { index, cmd ->
                            Column(
                                modifier = Modifier.animateItem(
                                    fadeInSpec = if (reducedMotion) null else AgxMotion.standardSpring(),
                                    placementSpec = if (reducedMotion) null else AgxMotion.standardSpring(),
                                    fadeOutSpec = if (reducedMotion) null else AgxMotion.snappySpring(),
                                ),
                            ) {
                                SlashCommandRow(
                                    command = cmd,
                                    query = cleanQuery,
                                    isHighlighted = index == 0 && cleanQuery.isNotEmpty(),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectCommand(cmd)
                                    },
                                )
                                if (index != filtered.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = AgxSpacing.md)
                                            .height(1.dp)
                                            .background(colors.borderSubtle),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlashCommandRow(
    command: SlashCommand,
    query: String,
    isHighlighted: Boolean,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.97f,
    )
    val rowBgColor by animateColorAsState(
        targetValue = when {
            pressed -> colors.surfaceHover
            isHighlighted -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
            else -> Color.Transparent
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion = reducedMotion),
        label = "agx_slash_row_highlight",
    )
    val accentTint = if (colors.isDark) colors.accentPrismBlue else colors.accentPrimary
    val commandAnnotated = remember(command.name, query, accentTint, colors.accentSecondary, colors.textPrimary) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = accentTint, fontWeight = FontWeight.Bold)) {
                append("/")
            }
            val q = query.trim().lowercase()
            val matchIdx = if (q.isNotEmpty()) command.name.lowercase().indexOf(q) else -1
            if (matchIdx >= 0) {
                if (matchIdx > 0) {
                    withStyle(SpanStyle(color = accentTint)) {
                        append(command.name.substring(0, matchIdx))
                    }
                }
                withStyle(
                    SpanStyle(
                        color = colors.textPrimary,
                        background = colors.accentSecondary.copy(alpha = 0.24f),
                        fontWeight = FontWeight.Bold,
                    ),
                ) {
                    append(command.name.substring(matchIdx, matchIdx + q.length))
                }
                if (matchIdx + q.length < command.name.length) {
                    withStyle(SpanStyle(color = accentTint)) {
                        append(command.name.substring(matchIdx + q.length))
                    }
                }
            } else {
                withStyle(SpanStyle(color = accentTint)) {
                    append(command.name)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .background(rowBgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = commandAnnotated,
                style = AgxTextStyles.codeInline.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
            )
            if (command.inputHint.isNotBlank()) {
                Spacer(modifier = Modifier.width(AgxSpacing.sm))
                Text(
                    text = command.inputHint,
                    style = AgxTextStyles.codeInline,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (command.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = command.description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun filterSlashCommands(
    commands: ImmutableList<SlashCommand>,
    cleanQuery: String,
): ImmutableList<SlashCommand> {
    if (cleanQuery.isEmpty()) return commands

    val prefixMatches = ArrayList<SlashCommand>()
    val nameContainsMatches = ArrayList<SlashCommand>()
    val descriptionMatches = ArrayList<SlashCommand>()

    for (cmd in commands) {
        val nameLower = cmd.name.lowercase()
        val descLower = cmd.description.lowercase()
        when {
            nameLower.startsWith(cleanQuery) -> prefixMatches.add(cmd)
            cleanQuery in nameLower -> nameContainsMatches.add(cmd)
            cleanQuery in descLower -> descriptionMatches.add(cmd)
        }
    }

    val combined = ArrayList<SlashCommand>(
        prefixMatches.size + nameContainsMatches.size + descriptionMatches.size,
    )
    combined.addAll(prefixMatches)
    combined.addAll(nameContainsMatches)
    combined.addAll(descriptionMatches)
    return combined.toImmutableList()
}
