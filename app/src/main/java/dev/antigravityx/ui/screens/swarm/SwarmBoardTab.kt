package dev.antigravityx.ui.screens.swarm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.SwarmBoardMessage
import dev.antigravityx.ui.components.MarkdownText
import dev.antigravityx.ui.components.OndaMessageReveal
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.coroutines.launch

@Composable
internal fun SwarmBoardTab(
    messages: List<SwarmBoardMessage>,
    selectedFilter: String,
    lastSeenSeq: Int,
    onFilterChange: (String) -> Unit,
    onMentionAgent: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val distinctAgents = remember(messages) {
        messages.mapNotNull { it.agent.trim().takeIf { a -> a.isNotEmpty() } }.distinct().take(10)
    }

    val filteredMessages = remember(messages, selectedFilter, searchQuery) {
        val byChip = when (selectedFilter) {
            "ALL" -> messages
            "DONE" -> messages.filter {
                it.text.contains("[done]", ignoreCase = true) ||
                    it.kind.equals("done", ignoreCase = true)
            }
            "ALERTS" -> messages.filter {
                it.text.contains("[stall]", ignoreCase = true) ||
                    it.text.contains("[quota]", ignoreCase = true) ||
                    it.kind.contains("error", ignoreCase = true) ||
                    it.kind.contains("warn", ignoreCase = true)
            }
            else -> messages.filter {
                it.agent.equals(selectedFilter, ignoreCase = true) ||
                    extractRecipients(it).any { r -> r.equals(selectedFilter, ignoreCase = true) }
            }
        }
        val cleanQuery = searchQuery.trim()
        if (cleanQuery.isEmpty()) {
            byChip
        } else {
            val seqQuery = cleanQuery.removePrefix("#").toIntOrNull()
            byChip.filter { msg ->
                (seqQuery != null && msg.seq == seqQuery) ||
                    msg.agent.contains(cleanQuery, ignoreCase = true) ||
                    msg.text.contains(cleanQuery, ignoreCase = true)
            }
        }
    }

    val firstNewIndex = remember(filteredMessages, lastSeenSeq) {
        if (lastSeenSeq <= 0) -1 else filteredMessages.indexOfFirst { it.seq > lastSeenSeq }
    }

    val canJumpToBottom by remember(listState) {
        derivedStateOf { listState.canScrollForward }
    }

    LaunchedEffect(selectedFilter, filteredMessages.size) {
        if (filteredMessages.isNotEmpty() && searchQuery.isBlank() && !listState.canScrollForward) {
            listState.scrollToItem(filteredMessages.lastIndex)
        }
    }

    LaunchedEffect(selectedFilter) {
        if (filteredMessages.isNotEmpty()) {
            listState.scrollToItem(filteredMessages.lastIndex)
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        SwarmSearchBar(
            query = searchQuery,
            placeholder = "Search posts, @agent, #seq...",
            onQueryChange = { searchQuery = it },
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            val baseFilters = listOf(
                "ALL" to "All (${messages.size})",
                "DONE" to "Done",
                "ALERTS" to "Alerts",
            ) + distinctAgents.map { it to "@$it" }

            items(items = baseFilters, key = { it.first }) { (key, label) ->
                val isSelected = selectedFilter.equals(key, ignoreCase = true)
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) accent.copy(alpha = 0.22f) else colors.surfaceSubtle,
                    animationSpec = AgxMotion.snappySpec(reducedMotion),
                    label = "board_tab_filter_bg",
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(AgxRadius.pill))
                        .background(bgColor)
                        .border(
                            1.dp,
                            if (isSelected) accent.copy(alpha = 0.55f) else colors.borderSubtle,
                            RoundedCornerShape(AgxRadius.pill),
                        )
                        .clickable(
                            role = Role.Tab,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onFilterChange(key)
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = AgxTextStyles.badge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) colors.textPrimary else colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }

        if (filteredMessages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = if (messages.isEmpty()) "No board messages yet" else "No matching board posts",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )
                }
            }
            return@Column
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = AgxSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
            ) {
                itemsIndexed(
                    items = filteredMessages,
                    key = { _, item -> "${item.seq}_${item.agent}" },
                ) { index, msg ->
                    if (index == firstNewIndex) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "New",
                                style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = colors.accentPrismBlue,
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(1.dp)
                                    .background(colors.accentPrismBlue.copy(alpha = 0.6f)),
                            )
                        }
                    }

                    OndaMessageReveal(key = "board_msg_${msg.seq}_${msg.agent}") {
                        SwarmBoardMessageCard(
                            msg = msg,
                            onMentionAgent = onMentionAgent,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = canJumpToBottom,
                enter = fadeIn(AgxMotion.snappySpec(reducedMotion)),
                exit = fadeOut(AgxMotion.snappySpec(reducedMotion)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 6.dp),
            ) {
                OpticalPill(
                    containerColor = colors.surfaceGlassElevated,
                    borderColor = colors.borderHairline,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            if (reducedMotion) {
                                listState.scrollToItem(filteredMessages.lastIndex)
                            } else {
                                listState.animateScrollToItem(filteredMessages.lastIndex)
                            }
                        }
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Jump to latest post",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Latest",
                            style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwarmBoardMessageCard(
    msg: SwarmBoardMessage,
    onMentionAgent: (String) -> Unit,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(AgxRadius.md)
    val agentName = msg.agent.ifBlank { "system" }
    val isCoordinator = agentName.equals("coordinator", ignoreCase = true)
    val recipients = remember(msg) { extractRecipients(msg) }
    val isDonePost = msg.text.contains("[done]", ignoreCase = true) || msg.kind.equals("done", ignoreCase = true)
    val isAlertPost = msg.text.contains("[stall]", ignoreCase = true) || msg.text.contains("[quota]", ignoreCase = true)
    val borderColor = when {
        isAlertPost -> colors.warning.copy(alpha = 0.45f)
        isDonePost -> colors.success.copy(alpha = 0.40f)
        else -> colors.borderSubtle
    }
    val formattedTime = remember(msg.time) { formatShortBoardTime(msg.time) }
    val mentionTint = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.64f else 0.88f))
            .border(1.dp, borderColor, cardShape)
            .padding(AgxSpacing.md),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                SwarmPixelAvatar(
                    name = agentName,
                    isCoordinator = isCoordinator,
                    size = 24.dp,
                )
                Text(
                    text = "@$agentName",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMentionAgent(agentName)
                        },
                    ),
                )
                if (recipients.isNotEmpty()) {
                    Text(
                        text = "-> ${recipients.take(3).joinToString(" ") { "@$it" }}",
                        style = AgxTextStyles.badge.copy(fontWeight = FontWeight.Medium),
                        color = mentionTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (isDonePost) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(colors.successSurface)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "DONE",
                            style = AgxTextStyles.badge.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = colors.success,
                        )
                    }
                } else if (isAlertPost) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(colors.warningSurface)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = "ALERT",
                            style = AgxTextStyles.badge.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = colors.warning,
                        )
                    }
                }
                Text(
                    text = if (formattedTime.isNotEmpty()) "#${msg.seq} · $formattedTime" else "#${msg.seq}",
                    style = AgxTextStyles.codeInline.copy(fontSize = 10.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }
        }

        SelectionContainer {
            MarkdownText(
                text = msg.text,
                compact = true,
                useProseFont = false,
                baseColorOverride = colors.textSecondary,
                highlightSwarmTokens = true,
            )
        }
    }
}
