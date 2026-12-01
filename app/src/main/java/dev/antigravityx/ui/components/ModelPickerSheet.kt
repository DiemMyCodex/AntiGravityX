package dev.antigravityx.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.model.ThemePreset
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay

@Composable
fun ModelPickerSheet(
    models: ImmutableList<ModelInfo>,
    selectedModelId: String?,
    selectedEffort: EffortLevel,
    orchestratorConfig: OrchestratorConfig = OrchestratorConfig(),
    onSelectModel: (ModelInfo) -> Unit,
    onEffortChange: (EffortLevel) -> Unit,
    onSelectModelWithEffort: ((ModelInfo, EffortLevel) -> Unit)? = null,
    onUpdateOrchestratorConfig: (planner: String, executor: String) -> Unit = { _, _ -> },
    onSelectOrchestratorPreset: ((ModelInfo, String, String) -> Unit)? = null,
    onUpdateOrchestratorConfigWithModel: ((planner: String, executor: String, targetModelId: String?) -> Unit)? = null,
    onViewUsage: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissStart: () -> Unit = {},
) {
    AgxFrostedBottomSheet(
        onDismissRequest = onDismissRequest,
        onDismissStart = onDismissStart,
        modifier = modifier,
    ) { dismiss ->
        ModelPickerSheetContent(
            models = models,
            selectedModelId = selectedModelId,
            selectedEffort = selectedEffort,
            orchestratorConfig = orchestratorConfig,
            onSelectModel = onSelectModel,
            onEffortChange = onEffortChange,
            onSelectModelWithEffort = onSelectModelWithEffort,
            onUpdateOrchestratorConfig = onUpdateOrchestratorConfig,
            onSelectOrchestratorPreset = onSelectOrchestratorPreset,
            onUpdateOrchestratorConfigWithModel = onUpdateOrchestratorConfigWithModel,
            onViewUsage = {
                dismiss()
                onViewUsage()
            },
            onDone = dismiss,
            animateSliderOnMount = true,
        )
    }
}

@Composable
fun ModelPickerSheetContent(
    models: ImmutableList<ModelInfo>,
    selectedModelId: String?,
    selectedEffort: EffortLevel,
    onSelectModel: (ModelInfo) -> Unit,
    onEffortChange: (EffortLevel) -> Unit,
    onViewUsage: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectModelWithEffort: ((ModelInfo, EffortLevel) -> Unit)? = null,
    orchestratorConfig: OrchestratorConfig = OrchestratorConfig(),
    onUpdateOrchestratorConfig: (planner: String, executor: String) -> Unit = { _, _ -> },
    onSelectOrchestratorPreset: ((ModelInfo, String, String) -> Unit)? = null,
    onUpdateOrchestratorConfigWithModel: ((planner: String, executor: String, targetModelId: String?) -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    animateSliderOnMount: Boolean = true,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val groupedModels = remember(models) { groupModelsByFamily(models) }
    val roleCandidateGroups = remember(groupedModels) {
        groupedModels.filterNot { it.isOrchestrator }
    }
    var expandedGroupKey by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val normalizedSelectedBase = remember(selectedModelId) {
        selectedModelId?.trim()?.let(::stripEffortIdSuffix)?.lowercase().orEmpty()
    }

    LaunchedEffect(groupedModels) {
        if (expandedGroupKey != null && groupedModels.none { it.key == expandedGroupKey }) {
            expandedGroupKey = null
        } else if (expandedGroupKey == null && selectedModelId != null) {
            val activeGroup = groupedModels.firstOrNull { group ->
                group.models.any { it.id.equals(selectedModelId, ignoreCase = true) } ||
                    (normalizedSelectedBase.isNotEmpty() && group.baseId.equals(normalizedSelectedBase, ignoreCase = true))
            }
            if (activeGroup != null) {
                expandedGroupKey = activeGroup.key
            }
        }
    }

    LaunchedEffect(expandedGroupKey) {
        val targetKey = expandedGroupKey ?: return@LaunchedEffect
        val idx = groupedModels.indexOfFirst { it.key == targetKey }
        if (idx >= 0) {
            listState.animateScrollToItem(idx)
        }
    }

    val headerBadgeShape = remember { RoundedCornerShape(11.dp) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.lg)
            .padding(bottom = AgxSpacing.lg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = AgxSpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
                modifier = Modifier.weight(1f),
            ) {
                if (!isClaudeDark) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        colors.accentPrismBlue.copy(alpha = 0.24f),
                                        colors.accentPrimary.copy(alpha = 0.24f),
                                    ),
                                ),
                                shape = headerBadgeShape,
                            )
                            .border(
                                width = 1.dp,
                                color = colors.accentPrimary.copy(alpha = 0.36f),
                                shape = headerBadgeShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        ModelFamilyGlyph(
                            family = "gemini",
                            modelId = "gemini",
                            isSelected = true,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                    ) {
                        Text(
                            text = "Models",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                        if (groupedModels.isNotEmpty()) {
                            OpticalPill(
                                containerColor = colors.surfaceSubtle.copy(alpha = 0.85f),
                                borderColor = colors.borderHairline,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "${groupedModels.size} live",
                                    style = AgxTextStyles.badge,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Text(
                        text = "Tap a model · slide reasoning effort",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (onDone != null) {
                val closeInteraction = remember { MutableInteractionSource() }
                val closePressed by closeInteraction.collectIsPressedAsState()
                val closeScale by rememberPressScaleState(
                    pressed = closePressed,
                    reducedMotion = reducedMotion,
                    pressedScale = 0.90f,
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .graphicsLayer {
                            scaleX = closeScale
                            scaleY = closeScale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = closeInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDone()
                            },
                        )
                        .semantics { contentDescription = "Close models" },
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
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }

        if (groupedModels.isEmpty()) {
            OpticalSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = AgxSpacing.sm),
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(AgxSpacing.lg),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs)) {
                    Text(
                        text = "No live models loaded",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Connect the local bridge to fetch available models from agy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
            ) {
                itemsIndexed(
                    items = groupedModels,
                    key = { _, it -> it.key },
                ) { index, group ->
                    val isGroupSelected = selectedModelId != null && (
                        group.models.any { it.id.equals(selectedModelId, ignoreCase = true) } ||
                            (normalizedSelectedBase.isNotEmpty() && group.baseId.equals(normalizedSelectedBase, ignoreCase = true))
                        )
                    val isExpanded = expandedGroupKey == group.key

                    StaggeredModelEntrance(
                        index = index,
                        reducedMotion = reducedMotion,
                    ) {
                        GroupedModelCard(
                            group = group,
                            isSelected = isGroupSelected,
                            isExpanded = isExpanded,
                            selectedModelId = selectedModelId,
                            selectedEffort = selectedEffort,
                            orchestratorConfig = orchestratorConfig,
                            roleCandidateGroups = roleCandidateGroups,
                            animateSliderOnMount = animateSliderOnMount,
                            onHeaderClick = {
                                if (!isGroupSelected) {
                                    val resolved = if (group.isOrchestrator) {
                                        resolvePreferredOrchestratorPreset(
                                            orchestratorGroup = group,
                                            orchestratorConfig = orchestratorConfig,
                                            candidates = roleCandidateGroups,
                                        )
                                    } else {
                                        resolveModelForEffort(group, selectedEffort)
                                    }
                                    onSelectModel(resolved)
                                    expandedGroupKey = group.key
                                } else {
                                    expandedGroupKey = if (isExpanded) null else group.key
                                }
                            },
                            onSelectTier = { tier ->
                                val resolved = resolveModelForEffort(group, tier)
                                if (onSelectModelWithEffort != null) {
                                    onSelectModelWithEffort(resolved, tier)
                                } else {
                                    onSelectModel(resolved)
                                    onEffortChange(tier)
                                }
                            },
                            onSelectOrchestratorPreset = { presetModel ->
                                onSelectModel(presetModel)
                            },
                            onUpdateOrchestratorConfig = onUpdateOrchestratorConfig,
                            onSelectPresetAtomic = onSelectOrchestratorPreset,
                            onUpdateOrchestratorConfigWithModel = onUpdateOrchestratorConfigWithModel,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(AgxSpacing.sm))
        HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.7f), thickness = 1.dp)
        Spacer(modifier = Modifier.height(AgxSpacing.sm))

        ViewUsageRow(onClick = onViewUsage)
    }
}

@Composable
private fun StaggeredModelEntrance(
    index: Int,
    reducedMotion: Boolean,
    content: @Composable () -> Unit,
) {
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion, isClaudeDark) {
        if (reducedMotion) {
            if (progress.value != 1f) progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (progress.value < 1f) {
            val stepMs = if (isClaudeDark) 18L else 24L
            val delayMs = (index.coerceIn(0, 8) * stepMs)
            if (delayMs > 0L) delay(delayMs)
            progress.animateTo(
                1f,
                if (isClaudeDark) AgxMotion.ClaudeGlideFloat else AgxMotion.ondaSpring(),
            )
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * (if (isClaudeDark) 8.dp else 10.dp).toPx()
        },
    ) {
        content()
    }
}

@Composable
private fun GroupedModelCard(
    group: GroupedModel,
    isSelected: Boolean,
    isExpanded: Boolean,
    selectedModelId: String?,
    selectedEffort: EffortLevel,
    orchestratorConfig: OrchestratorConfig,
    roleCandidateGroups: List<GroupedModel>,
    animateSliderOnMount: Boolean,
    onHeaderClick: () -> Unit,
    onSelectTier: (EffortLevel) -> Unit,
    onSelectOrchestratorPreset: (ModelInfo) -> Unit,
    onUpdateOrchestratorConfig: (planner: String, executor: String) -> Unit,
    onSelectPresetAtomic: ((ModelInfo, String, String) -> Unit)? = null,
    onUpdateOrchestratorConfigWithModel: ((planner: String, executor: String, targetModelId: String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val isClaudeDark = AgxTheme.preset == ThemePreset.ClaudeDark
    val haptic = LocalHapticFeedback.current
    val rowShape = remember(isClaudeDark) { RoundedCornerShape(if (isClaudeDark) 16.dp else 20.dp) }
    val glyphShape = remember { RoundedCornerShape(11.dp) }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val headerScale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.982f,
    )

    val backgroundColor by animateColorAsState(
        targetValue = if (isClaudeDark) {
            when {
                isSelected -> colors.surfaceSubtle
                isExpanded -> colors.surfaceGlassElevated
                else -> colors.surfaceGlass
            }
        } else {
            when {
                isSelected -> colors.surfaceHover.copy(alpha = if (colors.isDark) 0.88f else 0.94f)
                isExpanded -> colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.74f else 0.86f)
                else -> colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.44f else 0.56f)
            }
        },
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
        label = "model_card_bg",
    )
    val borderBrush = remember(isSelected, isExpanded, colors, isClaudeDark) {
        if (isClaudeDark) {
            val stroke = if (isSelected || isExpanded) colors.borderHairline else colors.borderSubtle
            Brush.linearGradient(colors = listOf(stroke, stroke))
        } else {
            when {
                isSelected -> Brush.linearGradient(
                    colors = listOf(
                        colors.accentPrismBlue.copy(alpha = 0.78f),
                        colors.accentPrimary.copy(alpha = 0.78f),
                    ),
                )
                isExpanded -> Brush.linearGradient(
                    colors = listOf(colors.borderHairline, colors.borderHairline),
                )
                else -> Brush.linearGradient(
                    colors = listOf(colors.borderSubtle.copy(alpha = 0.75f), colors.borderSubtle.copy(alpha = 0.75f)),
                )
            }
        }
    }
    val glyphTint = remember(group.glyphFamily, group.baseId, colors) {
        val key = "${group.glyphFamily.lowercase()} ${group.baseId.lowercase()}"
        when {
            key.contains("claude") || key.contains("anthropic") -> colors.warning
            key.contains("gpt") || key.contains("openai") -> colors.success
            key.contains("orchestrator") -> colors.accentPrismBlue
            else -> colors.accentPrimary
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.ondaSpec(reducedMotion),
        label = "model_chevron_rotation",
    )

    val activeTierForGroup = remember(isSelected, selectedEffort, group) {
        if (isSelected) selectedEffort else extractEffortFromModel(group.defaultModel)
    }
    var isSliderDragging by remember(group.key) { mutableStateOf(false) }
    var pendingCommittedTier by remember(group.key) { mutableStateOf<EffortLevel?>(null) }
    var previewEffort by remember(group.key) {
        mutableStateOf(activeTierForGroup)
    }
    LaunchedEffect(pendingCommittedTier) {
        if (pendingCommittedTier != null) {
            delay(1500L)
            pendingCommittedTier = null
        }
    }
    LaunchedEffect(activeTierForGroup, isSliderDragging, pendingCommittedTier) {
        if (isSliderDragging) return@LaunchedEffect
        val pending = pendingCommittedTier
        if (pending != null) {
            if (activeTierForGroup == pending) {
                pendingCommittedTier = null
                previewEffort = activeTierForGroup
            }
            return@LaunchedEffect
        }
        previewEffort = activeTierForGroup
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(backgroundColor)
            .drawBehind {
                if (!isClaudeDark && isSelected && size.width > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colors.accentPrimary.copy(alpha = if (colors.isDark) 0.16f else 0.10f),
                                Color.Transparent,
                            ),
                            center = Offset(36.dp.toPx(), 28.dp.toPx()),
                            radius = size.width * 0.55f,
                        ),
                        radius = size.width * 0.55f,
                        center = Offset(36.dp.toPx(), 28.dp.toPx()),
                    )
                }
            }
            .border(width = if (isSelected && !isClaudeDark) 1.25.dp else 1.dp, brush = borderBrush, shape = rowShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 54.dp)
                .graphicsLayer {
                    scaleX = headerScale.value
                    scaleY = headerScale.value
                }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onHeaderClick()
                    },
                )
                .semantics {
                    stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                }
                .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(
                        color = glyphTint.copy(
                            alpha = when {
                                isSelected && colors.isDark -> 0.24f
                                isSelected -> 0.14f
                                colors.isDark -> 0.12f
                                else -> 0.08f
                            },
                        ),
                        shape = glyphShape,
                    )
                    .border(
                        width = 1.dp,
                        color = glyphTint.copy(alpha = if (isSelected) 0.38f else 0.18f),
                        shape = glyphShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                ModelFamilyGlyph(
                    family = group.glyphFamily,
                    modelId = group.baseId,
                    isSelected = isSelected,
                    modifier = Modifier.size(19.dp),
                )
            }

            Spacer(modifier = Modifier.width(AgxSpacing.sm))

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )

                val activeOrchestratorVariant = if (group.isOrchestrator) {
                    val activePreset = group.models.firstOrNull { it.id.equals(selectedModelId, ignoreCase = true) }
                        ?: resolvePreferredOrchestratorPreset(group, orchestratorConfig, roleCandidateGroups)
                    extractOrchestratorVariantName(activePreset.label)
                } else {
                    ""
                }

                val badgeText = group.badge?.trim().orEmpty()
                if (badgeText.isNotEmpty()) {
                    ModelBadgePill(badge = badgeText, colors = colors)
                } else if (group.isOrchestrator) {
                    ModelBadgePill(
                        badge = activeOrchestratorVariant.ifBlank { "Plan + Exec" },
                        colors = colors,
                    )
                } else if (isSelected && !isExpanded && group.availableEfforts.isNotEmpty()) {
                    OpticalPill(
                        containerColor = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
                        borderColor = colors.accentPrimary.copy(alpha = 0.38f),
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = previewEffort.label,
                            style = AgxTextStyles.badge,
                            color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(AgxSpacing.xs))

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn(if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion)) +
                    scaleIn(
                        initialScale = 0.72f,
                        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.ondaSpec(reducedMotion),
                    ),
                exit = fadeOut(if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion)) +
                    scaleOut(
                        targetScale = 0.72f,
                        animationSpec = if (isClaudeDark) AgxMotion.claudeCrispSpec(reducedMotion) else AgxMotion.snappySpec(reducedMotion),
                    ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isClaudeDark) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = colors.accentSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = if (colors.isDark) colors.accentSecondary else colors.accentPrismBlue,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(AgxSpacing.xs))
                }
            }

            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (isExpanded) "Collapse options" else "Expand options",
                tint = colors.textMuted,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        rotationZ = chevronRotation
                    },
            )
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(
                animationSpec = if (isClaudeDark) {
                    AgxMotion.claudeGlideIntSizeSpec(reducedMotion)
                } else {
                    AgxMotion.gentleIntSizeSpec(reducedMotion)
                },
                expandFrom = Alignment.Top,
            ) + fadeIn(
                animationSpec = if (isClaudeDark) {
                    AgxMotion.claudeGlideSpec(reducedMotion)
                } else {
                    AgxMotion.standardSpec(reducedMotion)
                },
            ),
            exit = shrinkVertically(
                animationSpec = if (isClaudeDark) {
                    AgxMotion.claudeCrispIntSizeSpec(reducedMotion)
                } else {
                    AgxMotion.snappyIntSizeSpec(reducedMotion)
                },
                shrinkTowards = Alignment.Top,
            ) + fadeOut(
                animationSpec = if (isClaudeDark) {
                    AgxMotion.claudeCrispSpec(reducedMotion)
                } else {
                    AgxMotion.snappySpec(reducedMotion)
                },
            ),
        ) {
            if (group.isOrchestrator) {
                OrchestratorRoleConfigurator(
                    orchestratorGroup = group,
                    selectedModelId = selectedModelId,
                    orchestratorConfig = orchestratorConfig,
                    candidateGroups = roleCandidateGroups,
                    animateSliderOnMount = animateSliderOnMount,
                    onSelectPreset = onSelectOrchestratorPreset,
                    onUpdateOrchestratorConfig = onUpdateOrchestratorConfig,
                    onSelectPresetAtomic = onSelectPresetAtomic,
                    onUpdateOrchestratorConfigWithModel = onUpdateOrchestratorConfigWithModel,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AgxSpacing.md)
                        .padding(bottom = AgxSpacing.sm),
                ) {
                    HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.7f), thickness = 1.dp)
                    Spacer(modifier = Modifier.height(AgxSpacing.sm))

                    if (group.availableEfforts.size > 1) {
                        StarryEffortSlider(
                            effort = previewEffort,
                            onEffortChange = { tier ->
                                previewEffort = tier
                            },
                            onEffortCommit = { tier ->
                                pendingCommittedTier = tier
                                previewEffort = tier
                                onSelectTier(tier)
                            },
                            onDragStateChange = { dragging ->
                                isSliderDragging = dragging
                            },
                            supportedEfforts = group.availableEfforts,
                            compact = true,
                            headerTitle = "Reasoning",
                            showHeader = true,
                            animateOnMount = animateSliderOnMount,
                        )
                    } else {
                        val fixedEffort = group.availableEfforts.firstOrNull()
                        if (fixedEffort != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Reasoning",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textMuted,
                                )
                                OpticalPill(
                                    containerColor = colors.surfaceGlass,
                                    borderColor = colors.borderHairline,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "${fixedEffort.label} (Fixed)",
                                        style = AgxTextStyles.badge,
                                        color = colors.textSecondary,
                                        maxLines = 1,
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
