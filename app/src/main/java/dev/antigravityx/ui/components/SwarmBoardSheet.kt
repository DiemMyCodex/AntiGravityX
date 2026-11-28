package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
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
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.agxPressScale
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxElevation
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.coroutines.launch

private data class SwarmPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val rolesPrompt: String,
)

private val SWARM_PRESETS = listOf(
    SwarmPreset(
        id = "feature",
        title = "Build + Verify (3)",
        subtitle = "Planner, Builder, Verifier",
        icon = Icons.Rounded.Build,
        rolesPrompt = "split into planner, builder, and verifier with disjoint file ownership",
    ),
    SwarmPreset(
        id = "fullstack",
        title = "Full Team (4)",
        subtitle = "Arch, UI, Backend, QA",
        icon = Icons.Rounded.AutoAwesome,
        rolesPrompt = "split into architect, ui-dev, backend-dev, and qa-verifier with disjoint files",
    ),
    SwarmPreset(
        id = "audit",
        title = "Bug & Audit (4)",
        subtitle = "Hunt, Security, Fixer, QA",
        icon = Icons.Rounded.Security,
        rolesPrompt = "parallel read-only audit for bugs and security first, then targeted fix and verification",
    ),
    SwarmPreset(
        id = "polish",
        title = "UI Polish (3)",
        subtitle = "Layout, Motion, Visual QA",
        icon = Icons.Rounded.Tune,
        rolesPrompt = "parallel UI layout, 120fps spring motion, and accessibility contrast polish with verifier",
    ),
)

@Composable
private fun SwarmRatioBar(
    swarm: SwarmSnapshot,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val total = swarm.members.size.coerceAtLeast(1)
    val workingTarget = swarm.workingCount.toFloat() / total.toFloat()
    val waitingTarget = swarm.waitingCount.toFloat() / total.toFloat()

    val workingFrac by animateFloatAsState(
        targetValue = workingTarget.coerceIn(0f, 1f),
        animationSpec = AgxMotion.standardSpec(reducedMotion),
        label = "swarm_working_frac",
    )
    val waitingFrac by animateFloatAsState(
        targetValue = (workingTarget + waitingTarget).coerceIn(0f, 1f),
        animationSpec = AgxMotion.standardSpec(reducedMotion),
        label = "swarm_waiting_frac",
    )
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(AgxRadius.pill))
            .background(colors.surfaceSubtle),
    ) {
        if (waitingFrac > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(waitingFrac)
                    .fillMaxHeight()
                    .background(accent.copy(alpha = 0.55f)),
            )
        }
        if (workingFrac > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(workingFrac)
                    .fillMaxHeight()
                    .background(colors.success),
            )
        }
    }
}

@Composable
fun SwarmStatusStrip(
    swarm: SwarmSnapshot,
    onOpenBoard: () -> Unit,
    onDismissStrip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val hasWorking = swarm.workingCount > 0
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.98f,
    )

    OpticalSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.md)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        cornerRadius = AgxRadius.lg,
        blurRadius = 20.dp,
        elevation = AgxElevation.card,
        elevated = true,
        frostedBackdrop = true,
        animateColors = true,
        borderColor = if (hasWorking) colors.success.copy(alpha = 0.55f) else accent.copy(alpha = 0.34f),
        contentPadding = PaddingValues(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenBoard()
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                OndaOrbitalPulse(
                    isActive = hasWorking,
                    color = if (hasWorking) colors.success else accent,
                    modifier = Modifier.size(14.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Swarm: ${swarm.title.ifBlank { "Active" }}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${swarm.workingCount} working · ${swarm.waitingCount} waiting · #${swarm.head} board",
                        style = AgxTextStyles.badge.copy(fontSize = 10.sp),
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OpticalPill(
                    containerColor = accent.copy(alpha = if (colors.isDark) 0.24f else 0.13f),
                    borderColor = accent.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenBoard()
                    },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (hasWorking) {
                            OndaWaveLoader(
                                isActive = true,
                                barCount = 3,
                                accentColor = colors.success,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = "Board",
                            style = AgxTextStyles.badge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismissStrip()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss swarm strip (Alt+X)",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            SwarmRatioBar(swarm = swarm)
        }
    }
}

@Composable
private fun SwarmQuickLauncher(
    isTurnActive: Boolean,
    onLaunch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    var selectedPresetId by rememberSaveable { mutableStateOf(SWARM_PRESETS.first().id) }
    var taskDraft by rememberSaveable { mutableStateOf("") }
    var isDraftFocused by remember { mutableStateOf(false) }
    val selectedPreset = SWARM_PRESETS.firstOrNull { it.id == selectedPresetId } ?: SWARM_PRESETS.first()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        Text(
            text = "CHOOSE A TEAM PRESET",
            style = AgxTextStyles.badge.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = colors.textMuted,
        )

        val rows = SWARM_PRESETS.chunked(2)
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
                            label = "preset_bg_${preset.id}",
                        )
                        val cardBorder by animateColorAsState(
                            targetValue = if (isSelected) {
                                accent.copy(alpha = 0.72f)
                            } else {
                                colors.borderSubtle
                            },
                            animationSpec = AgxMotion.snappySpec(reducedMotion),
                            label = "preset_border_${preset.id}",
                        )
                        val shape = RoundedCornerShape(AgxRadius.md)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 68.dp)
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
                            verticalArrangement = Arrangement.spacedBy(3.dp),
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
                                maxLines = 1,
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
            label = "swarm_launcher_draft_border",
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(draftShape)
                .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.90f))
                .border(1.dp, draftBorderColor, draftShape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (taskDraft.isEmpty()) {
                Text(
                    text = "Describe your goal (e.g. build login screen and tests)...",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = taskDraft,
                onValueChange = { taskDraft = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isDraftFocused = it.isFocused },
                maxLines = 3,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary),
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
            label = "swarm_launch_bg",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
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

@Composable
fun SwarmBoardSheet(
    swarm: SwarmSnapshot,
    isTurnActive: Boolean = false,
    onRefresh: () -> Unit,
    onDismissStrip: () -> Unit,
    onSendToSwarm: (String) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val accent = if (colors.isDark) colors.accentSecondary else colors.accentPrimary

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var draftNote by rememberSaveable { mutableStateOf("") }
    val refreshRotation = remember { Animatable(0f) }

    val appendToken: (String) -> Unit = { token ->
        val current = draftNote
        draftNote = when {
            current.isBlank() -> "$token "
            current.endsWith(" ") -> "$current$token "
            else -> "$current $token "
        }
    }

    AgxFrostedBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AgxSpacing.lg)
                .padding(bottom = AgxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        colors.accentPrismBlue.copy(alpha = 0.28f),
                                        accent.copy(alpha = 0.28f),
                                    ),
                                ),
                                shape = RoundedCornerShape(AgxRadius.sm),
                            )
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(AgxRadius.sm)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (swarm.workingCount > 0) {
                            OndaOrbitalPulse(
                                isActive = true,
                                color = colors.success,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (swarm.active || swarm.members.isNotEmpty()) {
                                swarm.title.ifBlank { "Swarm Board" }
                            } else {
                                "Swarm Studio"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (swarm.active || swarm.members.isNotEmpty()) {
                                "${swarm.workingCount} working · ${swarm.waitingCount} waiting · #${swarm.head} board"
                            } else {
                                "Pick a preset or write one goal to launch agents"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val refreshInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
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
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle.copy(alpha = 0.85f))
                                .border(1.dp, colors.borderHairline, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh swarm board",
                                tint = colors.textSecondary,
                                modifier = Modifier
                                    .size(17.dp)
                                    .graphicsLayer {
                                        rotationZ = refreshRotation.value
                                    },
                            )
                        }
                    }

                    if (swarm.active) {
                        OpticalPill(
                            containerColor = colors.surfaceSubtle.copy(alpha = 0.85f),
                            borderColor = colors.borderHairline,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDismissStrip()
                                dismiss()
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

                    val closeInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .agxPressScale(
                                interactionSource = closeInteraction,
                                pressedScale = 0.92f,
                                reducedMotion = reducedMotion,
                            )
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = closeInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dismiss()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle.copy(alpha = 0.85f))
                                .border(1.dp, colors.borderHairline, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close swarm board",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }

            if (swarm.members.isNotEmpty()) {
                SwarmRatioBar(swarm = swarm)
            }

            if (!swarm.active && swarm.members.isEmpty()) {
                SwarmQuickLauncher(
                    isTurnActive = isTurnActive,
                    onLaunch = { prompt ->
                        dismiss()
                        onSendToSwarm(prompt)
                    },
                )
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AgxRadius.pill))
                        .background(colors.surfaceSubtle)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(AgxRadius.pill))
                        .padding(3.dp),
                ) {
                    val density = LocalDensity.current
                    val tabWidth = (maxWidth - 3.dp) / 2
                    val indicatorOffset by animateDpAsState(
                        targetValue = if (selectedTab == 0) 0.dp else tabWidth + 3.dp,
                        animationSpec = AgxMotion.snappySpec(reducedMotion),
                        label = "swarm_tab_indicator_offset",
                    )

                    Box(
                        modifier = Modifier
                            .width(tabWidth)
                            .height(38.dp)
                            .graphicsLayer {
                                translationX = with(density) { indicatorOffset.toPx() }
                            }
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .background(colors.surfaceGlassElevated)
                            .border(
                                1.dp,
                                colors.borderHairline,
                                RoundedCornerShape(AgxRadius.pill),
                            ),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        val tabs = listOf(
                            0 to "Overview (${swarm.members.size})",
                            1 to "Board (#${swarm.messages.size})",
                        )
                        tabs.forEach { (idx, label) ->
                            val isSelected = selectedTab == idx
                            val textColor by animateColorAsState(
                                targetValue = if (isSelected) colors.textPrimary else colors.textMuted,
                                animationSpec = AgxMotion.snappySpec(reducedMotion),
                                label = "swarm_tab_text",
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(AgxRadius.pill))
                                    .clickable(
                                        role = Role.Tab,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectedTab = idx
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = textColor,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = selectedTab,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(AgxMotion.snappySpring()) { dir * it / 4 } +
                                fadeIn(AgxMotion.snappySpring())) togetherWith
                                (slideOutHorizontally(AgxMotion.snappySpring()) { -dir * it / 4 } +
                                    fadeOut(AgxMotion.snappySpring()))
                        }
                    },
                    label = "swarm_board_tab_content",
                ) { tab ->
                    if (tab == 0) {
                        SwarmOverviewTab(
                            swarm = swarm,
                            onSelectMember = { memberName ->
                                appendToken("@$memberName")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                        )
                    } else {
                        SwarmMessagesTab(
                            messages = swarm.messages,
                            onSelectAgent = { agentName ->
                                appendToken("@$agentName")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                        )
                    }
                }

                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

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

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(items = quickTokens, key = { it }) { mention ->
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(AgxRadius.pill))
                                .background(accent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                                .border(
                                    1.dp,
                                    accent.copy(alpha = 0.35f),
                                    RoundedCornerShape(AgxRadius.pill),
                                )
                                .clickable(
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        appendToken(mention)
                                    },
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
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
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(RoundedCornerShape(AgxRadius.pill))
                                .background(colors.surfaceSubtle)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(AgxRadius.pill))
                                .clickable(
                                    role = Role.Button,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        appendToken(phrase)
                                    },
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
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
                val submitNote: () -> Unit = {
                    val text = draftNote.trim()
                    if (text.isNotEmpty()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        draftNote = ""
                        dismiss()
                        onSendToSwarm(text)
                    }
                }
                val noteBarShape = RoundedCornerShape(22.dp)
                val noteBorderColor by animateColorAsState(
                    targetValue = if (isNoteFocused) {
                        colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.56f else 0.46f)
                    } else {
                        colors.borderHairline
                    },
                    animationSpec = AgxMotion.snappySpec(reducedMotion),
                    label = "swarm_note_bar_border",
                )
                val sendInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(noteBarShape)
                        .background(colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.90f))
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
                            onValueChange = { draftNote = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isNoteFocused = it.isFocused },
                            maxLines = 3,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = colors.textPrimary,
                            ),
                            cursorBrush = SolidColor(colors.accentPrimary),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send,
                            ),
                            keyboardActions = KeyboardActions(onSend = { submitNote() }),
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
                                onClick = submitNote,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (canSend) colors.accentPrimary else colors.surfaceGlassElevated,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Send,
                                contentDescription = "Send to swarm",
                                tint = if (canSend) colors.textOnAccent else colors.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
