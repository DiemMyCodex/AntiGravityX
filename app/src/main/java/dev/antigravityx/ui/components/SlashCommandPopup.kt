package dev.antigravityx.ui.components

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.SlashCommand
import dev.antigravityx.ui.motion.AgxMotion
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
)

/**
 * Optical elevated glass slash command picker filtering commands by query.
 * Capped at 240dp scroll height with >=48dp tactile spring rows and GPU-only press scale.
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
    val cleanQuery = remember(query) {
        query.trim().removePrefix("/").lowercase()
    }
    val filtered = remember(commands, cleanQuery) {
        val source = if (commands.isEmpty()) DEFAULT_SLASH_COMMANDS else commands
        filterSlashCommands(source, cleanQuery)
    }

    OpticalSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = AgxRadius.lg,
        elevation = AgxElevation.floating,
        elevated = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                        .clip(RoundedCornerShape(AgxRadius.pill))
                        .clickable(role = Role.Button, onClick = onDismiss),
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

            if (filtered.isEmpty()) {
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
                        SlashCommandRow(
                            command = cmd,
                            onClick = { onSelectCommand(cmd) },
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

@Composable
private fun SlashCommandRow(
    command: SlashCommand,
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.97f else 1f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion = reducedMotion),
        label = "slash_row_press_scale",
    )
    val accentTint = if (colors.isDark) colors.accentPrismBlue else colors.accentPrimary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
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
                text = "/${command.name}",
                style = AgxTextStyles.codeInline.copy(fontWeight = FontWeight.SemiBold),
                color = accentTint,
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
