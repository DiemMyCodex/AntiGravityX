package dev.antigravityx.ui.screens.swarm

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravityx.model.SwarmSnapshot
import dev.antigravityx.ui.components.OndaOrbitalPulse
import dev.antigravityx.ui.components.OpticalBackdrop
import dev.antigravityx.ui.components.OpticalPill
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.agxPressScale
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.coroutines.launch

private data class SwarmLauncherPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val rolesPrompt: String,
)

private val SWARM_LAUNCHER_PRESETS = listOf(
    SwarmLauncherPreset(
        id = "feature",
        title = "Build + Verify (3)",
        subtitle = "Planner, Builder, Verifier",
        icon = Icons.Rounded.Build,
        rolesPrompt = "split into planner, builder, and verifier with disjoint file ownership",
    ),
    SwarmLauncherPreset(
        id = "fullstack",
        title = "Full Team (4)",
        subtitle = "Arch, UI, Backend, QA",
        icon = Icons.Rounded.AutoAwesome,
        rolesPrompt = "split into architect, ui-dev, backend-dev, and qa-verifier with disjoint files",
    ),
    SwarmLauncherPreset(
        id = "audit",
        title = "Bug & Audit (4)",
        subtitle = "Hunt, Security, Fixer, QA",
        icon = Icons.Rounded.Security,
        rolesPrompt = "parallel read-only audit for bugs and security first, then targeted fix and verification",
    ),
    SwarmLauncherPreset(
        id = "polish",
        title = "UI Polish (3)",
        subtitle = "Layout, Motion, Visual QA",
        icon = Icons.Rounded.Tune,
        rolesPrompt = "parallel UI layout, 120fps spring motion, and accessibility contrast polish with verifier",
    ),
)

@Composable
fun SwarmStudioScreen(
    swarm: SwarmSnapshot,
    isTurnActive: Boolean = false,
    wallpaperOpacity: Float = 1f,
    onRefresh: () -> Unit,
    onDismissStrip: () -> Unit,
    onSendToSwarm: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = true) {
        onClose()
    }

    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    val hasSwarmData = swarm.active || swarm.members.isNotEmpty() || swarm.messages.isNotEmpty()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 4 })
    var boardFilter by rememberSaveable(swarm.swarmId) { mutableStateOf("ALL") }
    var lastSeenBoardSeq by rememberSaveable(swarm.swarmId) { mutableIntStateOf(swarm.head) }
    var draftNote by rememberSaveable(swarm.swarmId) { mutableStateOf("") }
    var commandExpandedOnGraph by rememberSaveable { mutableStateOf(false) }
    val refreshRotation = remember { Animatable(0f) }

    val summary = remember(swarm) { deriveSwarmSummary(swarm) }

    LaunchedEffect(pagerState.currentPage, swarm.head) {
        if (pagerState.currentPage == 1 && swarm.head > lastSeenBoardSeq) {
            lastSeenBoardSeq = swarm.head
        }
    }

    val appendToken: (String) -> Unit = { token ->
        val current = draftNote
        draftNote = when {
            current.isBlank() -> "$token "
            current.endsWith(" ") -> "$current$token "
            else -> "$current $token "
        }
        if (pagerState.currentPage == 3) {
            commandExpandedOnGraph = true
        }
    }

    val jumpToBoardWithFilter: (String) -> Unit = { filter ->
        boardFilter = filter
        scope.launch {
            if (reducedMotion) {
                pagerState.scrollToPage(1)
            } else {
                pagerState.animateScrollToPage(1)
            }
        }
    }

    OpticalBackdrop(
        modifier = modifier.fillMaxSize(),
        wallpaperOpacity = wallpaperOpacity,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                val backInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(AgxSpacing.minTapTarget)
                        .agxPressScale(
                            interactionSource = backInteraction,
                            pressedScale = 0.92f,
                            reducedMotion = reducedMotion,
                        )
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = backInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClose()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to chat",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasSwarmData) swarm.title.ifBlank { "Swarm Studio" } else "Swarm Studio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (hasSwarmData) {
                            "${swarm.workingCount} working · ${swarm.waitingCount} standing by · #${swarm.head}"
                        } else {
                            "Multi-agent orchestration workspace"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (hasSwarmData) {
                    OpticalPill(
                        containerColor = if (swarm.workingCount > 0) colors.successSurface else colors.surfaceGlass,
                        borderColor = if (swarm.workingCount > 0) colors.success.copy(alpha = 0.45f) else colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            OndaOrbitalPulse(
                                isActive = swarm.workingCount > 0,
                                color = if (swarm.workingCount > 0) colors.success else colors.textMuted,
                                modifier = Modifier.size(8.dp),
                            )
                            Text(
                                text = if (swarm.workingCount > 0) "Live" else "Idle",
                                style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = if (swarm.workingCount > 0) colors.success else colors.textSecondary,
                            )
                        }
                    }
                }

                val refreshInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .agxPressScale(
                            interactionSource = refreshInteraction,
                            pressedScale = 0.92f,
                            reducedMotion = reducedMotion,
                        )
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = refreshInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (!reducedMotion) {
                                    scope.launch {
                                        refreshRotation.snapTo(0f)
                                        refreshRotation.animateTo(
                                            targetValue = 360f,
                                            animationSpec = AgxMotion.StandardFloat,
                                        )
                                    }
                                }
                                onRefresh()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh swarm board",
                        tint = colors.textSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = refreshRotation.value },
                    )
                }

                if (swarm.active) {
                    OpticalPill(
                        containerColor = colors.surfaceSubtle.copy(alpha = 0.85f),
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismissStrip()
                            onClose()
                        },
                    ) {
                        Text(
                            text = "Hide",
                            style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (!hasSwarmData) {
                SwarmEmptyLauncherPage(
                    isTurnActive = isTurnActive,
                    onLaunch = { prompt ->
                        onSendToSwarm(prompt)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = AgxSpacing.lg),
                )
                return@Column
            }

            val tabs = listOf(
                "Overview",
                "Board ${swarm.effectiveTotalMessages}",
                "Members ${swarm.members.size}",
                "Graph",
            )
            SwarmTopTabStrip(
                tabs = tabs,
                selectedIndex = pagerState.currentPage,
                onSelectTab = { idx ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch {
                        if (reducedMotion) {
                            pagerState.scrollToPage(idx)
                        } else {
                            pagerState.animateScrollToPage(idx)
                        }
                    }
                },
                modifier = Modifier.padding(horizontal = AgxSpacing.md),
            )

            HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = pagerState.currentPage != 3,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.xs),
                ) {
                    when (page) {
                        0 -> SwarmOverviewTab(
                            swarm = swarm,
                            summary = summary,
                            onSelectWorkerFilter = jumpToBoardWithFilter,
                            onMentionAgent = { name -> appendToken("@$name") },
                        )
                        1 -> SwarmBoardTab(
                            messages = swarm.messages,
                            selectedFilter = boardFilter,
                            lastSeenSeq = lastSeenBoardSeq,
                            onFilterChange = { boardFilter = it },
                            onMentionAgent = { name -> appendToken("@$name") },
                        )
                        2 -> SwarmMembersTab(
                            swarm = swarm,
                            onMentionAgent = { name -> appendToken("@$name") },
                            onViewMemberPosts = jumpToBoardWithFilter,
                        )
                        else -> SwarmGraphTab(
                            swarm = swarm,
                            summary = summary,
                            onSelectMemberPosts = jumpToBoardWithFilter,
                        )
                    }
                }
            }

            val showFullCommandDock = pagerState.currentPage != 3 || commandExpandedOnGraph
            SwarmDockedCommandBar(
                swarm = swarm,
                draftNote = draftNote,
                isTurnActive = isTurnActive,
                collapsed = !showFullCommandDock,
                onExpand = { commandExpandedOnGraph = true },
                onCollapse = { commandExpandedOnGraph = false },
                onDraftChange = { draftNote = it },
                onAppendToken = appendToken,
                onSend = {
                    val text = draftNote.trim()
                    if (text.isNotEmpty()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        draftNote = ""
                        onSendToSwarm(text)
                    }
                },
            )
        }
    }
}

@Composable
private fun SwarmTopTabStrip(
    tabs: List<String>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val tabWidth = maxWidth / tabs.size.coerceAtLeast(1)
        val indicatorOffset by animateDpAsState(
            targetValue = tabWidth * selectedIndex,
            animationSpec = AgxMotion.snappySpec(reducedMotion),
            label = "swarm_page_tab_indicator",
        )

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { idx, label ->
                    val isSelected = selectedIndex == idx
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) colors.textPrimary else colors.textMuted,
                        animationSpec = AgxMotion.snappySpec(reducedMotion),
                        label = "swarm_page_tab_color_$idx",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clickable(
                                role = Role.Tab,
                                onClick = { onSelectTab(idx) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(tabWidth)
                    .height(2.5.dp)
                    .graphicsLayer {
                        translationX = with(density) { indicatorOffset.toPx() }
                    }
                    .padding(horizontal = 10.dp)
                    .clip(RoundedCornerShape(AgxRadius.pill))
                    .background(accent),
            )
        }
    }
}

@Composable
private fun SwarmDockedCommandBar(
    swarm: SwarmSnapshot,
    draftNote: String,
    isTurnActive: Boolean,
    collapsed: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onDraftChange: (String) -> Unit,
    onAppendToken: (String) -> Unit,
    onSend: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.canvas.copy(alpha = 0.72f))
            .border(
                width = 1.dp,
                color = colors.borderSubtle,
                shape = RoundedCornerShape(topStart = AgxRadius.lg, topEnd = AgxRadius.lg),
            )
            .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        if (collapsed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(AgxRadius.pill))
                    .background(colors.surfaceSubtle.copy(alpha = 0.85f))
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AgxRadius.pill))
                    .clickable(role = Role.Button, onClick = onExpand)
                    .padding(horizontal = AgxSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (draftNote.isNotBlank()) draftNote else "Tap to send instruction to swarm...",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (draftNote.isNotBlank()) colors.textPrimary else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Expand swarm command",
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            return@Column
        }

        val quickTokens = remember(swarm.members) {
            val liveNames = swarm.members
                .filter { !it.killed && it.name.isNotBlank() }
                .map { "@${it.name}" }
            (listOf("@all", "@coordinator") + liveNames).distinct()
        }
        val quickPhrases = listOf(
            "Status?" to "status update",
            "Verify" to "run full check and verify",
            "Wrap up" to "wrap up and post [done] summary",
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items = quickTokens, key = { it }) { mention ->
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 34.dp)
                        .clip(RoundedCornerShape(AgxRadius.pill))
                        .background(accent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(AgxRadius.pill))
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAppendToken(mention)
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mention,
                        style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                        color = accent,
                        maxLines = 1,
                    )
                }
            }
            items(items = quickPhrases, key = { it.first }) { (label, phrase) ->
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 34.dp)
                        .clip(RoundedCornerShape(AgxRadius.pill))
                        .background(colors.surfaceSubtle)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(AgxRadius.pill))
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAppendToken(phrase)
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = AgxTextStyles.badge,
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }

        var isNoteFocused by remember { mutableStateOf(false) }
        val canSend = draftNote.trim().isNotEmpty()
        val noteBarShape = RoundedCornerShape(22.dp)
        val noteBorderColor by animateColorAsState(
            targetValue = if (isNoteFocused) {
                colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.56f else 0.46f)
            } else {
                colors.borderHairline
            },
            animationSpec = AgxMotion.snappySpec(reducedMotion),
            label = "swarm_page_note_border",
        )
        val sendInteraction = remember { MutableInteractionSource() }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(noteBarShape)
                .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.92f))
                .border(if (isNoteFocused) 1.25.dp else 0.75.dp, noteBorderColor, noteBarShape)
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (draftNote.isEmpty()) {
                    Text(
                        text = if (isTurnActive) {
                            "Send instruction to coordinator..."
                        } else {
                            "Tap @chip above or type instruction..."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = draftNote,
                    onValueChange = onDraftChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isNoteFocused = it.isFocused },
                    maxLines = 3,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accentPrimary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = {
                        onSend()
                        onCollapse()
                    }),
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .agxPressScale(
                        interactionSource = sendInteraction,
                        pressedScale = 0.92f,
                        enabled = canSend,
                        reducedMotion = reducedMotion,
                    )
                    .clip(CircleShape)
                    .clickable(
                        enabled = canSend,
                        interactionSource = sendInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            onSend()
                            onCollapse()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (canSend) colors.accentPrimary else colors.surfaceGlassElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send to swarm",
                        tint = if (canSend) colors.textOnAccent else colors.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SwarmEmptyLauncherPage(
    isTurnActive: Boolean,
    onLaunch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    var selectedPresetId by rememberSaveable { mutableStateOf(SWARM_LAUNCHER_PRESETS.first().id) }
    var taskDraft by rememberSaveable { mutableStateOf("") }
    var isDraftFocused by remember { mutableStateOf(false) }
    val selectedPreset = SWARM_LAUNCHER_PRESETS.firstOrNull { it.id == selectedPresetId }
        ?: SWARM_LAUNCHER_PRESETS.first()

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(vertical = AgxSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.md),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AgxRadius.lg))
                .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.64f else 0.90f))
                .border(1.dp, colors.borderHairline, RoundedCornerShape(AgxRadius.lg))
                .padding(AgxSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(AgxRadius.md))
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(AgxRadius.md)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Hub,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "Launch a Specialist Swarm",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                Text(
                    text = "Split UI, logic, review, and verification across isolated parallel workers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }

        Text(
            text = "CHOOSE A TEAM PRESET",
            style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = colors.textMuted,
        )

        val rows = SWARM_LAUNCHER_PRESETS.chunked(2)
        Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs)) {
            rows.forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    rowPresets.forEach { preset ->
                        val isSelected = preset.id == selectedPresetId
                        val interaction = remember { MutableInteractionSource() }
                        val cardBg by animateColorAsState(
                            targetValue = if (isSelected) {
                                accent.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                            } else {
                                colors.surfaceSubtle.copy(alpha = 0.78f)
                            },
                            animationSpec = AgxMotion.snappySpec(reducedMotion),
                            label = "launcher_preset_bg_${preset.id}",
                        )
                        val cardBorder by animateColorAsState(
                            targetValue = if (isSelected) accent.copy(alpha = 0.72f) else colors.borderSubtle,
                            animationSpec = AgxMotion.snappySpec(reducedMotion),
                            label = "launcher_preset_border_${preset.id}",
                        )
                        val shape = RoundedCornerShape(AgxRadius.md)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 76.dp)
                                .agxPressScale(
                                    interactionSource = interaction,
                                    pressedScale = 0.97f,
                                    reducedMotion = reducedMotion,
                                )
                                .clip(shape)
                                .background(cardBg)
                                .border(1.dp, cardBorder, shape)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    role = Role.RadioButton,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedPresetId = preset.id
                                    },
                                )
                                .padding(AgxSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = preset.icon,
                                    contentDescription = null,
                                    tint = if (isSelected) accent else colors.textSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = preset.subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = colors.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        val launchGoal: () -> Unit = {
            val goal = taskDraft.trim()
            if (goal.isNotEmpty()) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val prompt = "/swarm $goal (${selectedPreset.rolesPrompt})"
                taskDraft = ""
                onLaunch(prompt)
            }
        }

        val draftShape = RoundedCornerShape(AgxRadius.lg)
        val draftBorderColor by animateColorAsState(
            targetValue = if (isDraftFocused) colors.accentPrismBlue.copy(alpha = 0.56f) else colors.borderHairline,
            animationSpec = AgxMotion.snappySpec(reducedMotion),
            label = "swarm_page_draft_border",
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 96.dp)
                .clip(draftShape)
                .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.90f))
                .border(1.dp, draftBorderColor, draftShape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.TopStart,
        ) {
            if (taskDraft.isEmpty()) {
                Text(
                    text = "Describe your objective (e.g. build login screen, API routes, and unit tests)...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            }
            BasicTextField(
                value = taskDraft,
                onValueChange = { taskDraft = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isDraftFocused = it.isFocused },
                maxLines = 5,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accentPrimary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { launchGoal() }),
            )
        }

        val canLaunch = taskDraft.trim().isNotEmpty()
        val launchInteraction = remember { MutableInteractionSource() }
        val launchBg by animateColorAsState(
            targetValue = if (canLaunch) colors.accentPrimary else colors.surfaceSubtle,
            animationSpec = AgxMotion.snappySpec(reducedMotion),
            label = "swarm_page_launch_bg",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 50.dp)
                .agxPressScale(
                    interactionSource = launchInteraction,
                    pressedScale = 0.98f,
                    enabled = canLaunch,
                    reducedMotion = reducedMotion,
                )
                .clip(RoundedCornerShape(AgxRadius.pill))
                .background(launchBg)
                .clickable(
                    enabled = canLaunch,
                    interactionSource = launchInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = launchGoal,
                )
                .padding(horizontal = AgxSpacing.md),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = if (canLaunch) colors.textOnAccent else colors.textMuted,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (isTurnActive) {
                    "Queue ${selectedPreset.title} Swarm"
                } else {
                    "Launch ${selectedPreset.title} Swarm"
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (canLaunch) colors.textOnAccent else colors.textMuted,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}
