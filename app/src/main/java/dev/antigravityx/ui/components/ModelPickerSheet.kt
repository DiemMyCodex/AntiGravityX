package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.motion.rememberPressScaleState
import dev.antigravityx.ui.theme.AgxColors
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay

private val ID_EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
private val LABEL_EFFORT_PAREN_REGEX = Regex("\\s*[\\[(]\\s*(low|medium|high|xhigh|ultra|max)\\s*[\\])]\\s*", RegexOption.IGNORE_CASE)
private val LABEL_EFFORT_DASH_REGEX = Regex("\\s*-\\s*(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
private val ORCHESTRATOR_VARIANT_PAREN_REGEX = Regex("\\s*\\(([^)]+)\\)\\s*$")
private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
private const val ORCHESTRATOR_GROUP_KEY = "__orchestrator__"

@Immutable
private data class GroupedModel(
    val key: String,
    val baseId: String,
    val title: String,
    val glyphFamily: String,
    val badge: String?,
    val models: List<ModelInfo>,
    val variantByEffort: Map<EffortLevel, ModelInfo>,
    val availableEfforts: List<EffortLevel>,
    val defaultModel: ModelInfo,
    val isOrchestrator: Boolean = false,
)

/**
 * Obsidian-Prism frosted glass live model picker sheet.
 * - Uses [AgxFrostedBottomSheet] for real see-through backdrop blur.
 * - Fixes overlap/clipping via single-owner AnimatedVisibility (zero nested animateContentSize).
 * - Hides clickable Low..Max pills and keeps 1 dynamic effort label on [StarryEffortSlider] with
 *   escalating ChatGPT-style drag effects.
 * - Collapses all Orchestrator presets into 1 unified row exposing real live Planner & Executor roles.
 * - Stays open after selecting models or dragging effort; closes only on Done / swipe / scrim / back.
 */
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
    onViewUsage: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AgxFrostedBottomSheet(
        onDismissRequest = onDismissRequest,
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
    onDone: (() -> Unit)? = null,
    animateSliderOnMount: Boolean = true,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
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

    // Auto-expand currently selected model on initial open or keep valid key.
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.lg)
            .padding(bottom = AgxSpacing.lg),
    ) {
        // Redesigned Obsidian-Prism Header with live pill + Done action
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
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    colors.accentPrismBlue.copy(alpha = 0.22f),
                                    colors.accentPrimary.copy(alpha = 0.22f),
                                ),
                            ),
                            shape = RoundedCornerShape(AgxRadius.sm),
                        )
                        .border(
                            width = 1.dp,
                            color = colors.accentPrimary.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(AgxRadius.sm),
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
                                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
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
                        text = "Tap to select and slide reasoning intensity",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (onDone != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    OpticalPill(
                        containerColor = colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f),
                        borderColor = colors.accentPrimary.copy(alpha = 0.45f),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDone()
                        },
                    ) {
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
                            maxLines = 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSubtle.copy(alpha = 0.75f))
                            .border(1.dp, colors.borderHairline, CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDone()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close models",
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
                cornerRadius = AgxRadius.md,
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
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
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
                                // Select model immediately and toggle expand without closing sheet
                                if (!isGroupSelected) {
                                    val resolved = if (group.isOrchestrator) {
                                        group.defaultModel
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
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(AgxSpacing.sm))
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        Spacer(modifier = Modifier.height(AgxSpacing.xs))

        ViewUsageRow(onClick = onViewUsage)
    }
}

@Composable
private fun StaggeredModelEntrance(
    index: Int,
    reducedMotion: Boolean,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            if (progress.value != 1f) progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (progress.value < 1f) {
            val delayMs = (index.coerceIn(0, 8) * 26L)
            if (delayMs > 0L) delay(delayMs)
            progress.animateTo(1f, AgxMotion.ondaSpring())
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * 10.dp.toPx()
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
    modifier: Modifier = Modifier,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val rowCorner = AgxRadius.md.coerceAtLeast(0.dp)
    val rowShape = remember(rowCorner) { RoundedCornerShape(rowCorner) }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val headerScale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.982f,
    )

    val backgroundColor by animateColorAsState(
        targetValue = when {
            isSelected -> colors.surfaceHover.copy(alpha = if (colors.isDark) 0.85f else 0.92f)
            isExpanded -> colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.72f else 0.85f)
            else -> colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.28f else 0.35f)
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "model_card_bg",
    )
    val borderBrush = remember(isSelected, isExpanded, colors) {
        when {
            isSelected -> Brush.linearGradient(
                colors = listOf(
                    colors.accentPrismBlue.copy(alpha = 0.75f),
                    colors.accentPrimary.copy(alpha = 0.75f),
                ),
            )
            isExpanded -> Brush.linearGradient(
                colors = listOf(colors.borderHairline, colors.borderHairline),
            )
            else -> Brush.linearGradient(
                colors = listOf(colors.borderSubtle.copy(alpha = 0.45f), colors.borderSubtle.copy(alpha = 0.45f)),
            )
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = AgxMotion.ondaSpec(reducedMotion),
        label = "model_chevron_rotation",
    )

    val activeTierForGroup = remember(isSelected, selectedEffort, group) {
        if (isSelected) selectedEffort else extractEffortFromModel(group.defaultModel)
    }
    var previewEffort by remember(group.key) {
        mutableStateOf(activeTierForGroup)
    }
    LaunchedEffect(activeTierForGroup) {
        previewEffort = activeTierForGroup
    }

    // Single-owner Column with clip BEFORE background/border and NO nested animateContentSize!
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(backgroundColor)
            .border(width = if (isSelected) 1.25.dp else 1.dp, brush = borderBrush, shape = rowShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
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
                    .size(30.dp)
                    .background(
                        color = if (isSelected) {
                            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.24f else 0.12f)
                        } else {
                            Color.Transparent
                        },
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                ModelFamilyGlyph(
                    family = group.glyphFamily,
                    modelId = group.baseId,
                    isSelected = isSelected,
                    modifier = Modifier.size(20.dp),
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

                val badgeText = group.badge?.trim().orEmpty()
                if (badgeText.isNotEmpty()) {
                    ModelBadgePill(badge = badgeText, colors = colors)
                } else if (group.isOrchestrator) {
                    ModelBadgePill(badge = "Dual-Role", colors = colors)
                }
            }

            Spacer(modifier = Modifier.width(AgxSpacing.xs))

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn(AgxMotion.snappySpec(reducedMotion)) +
                    scaleIn(initialScale = 0.70f, animationSpec = AgxMotion.ondaSpec(reducedMotion)),
                exit = fadeOut(AgxMotion.snappySpec(reducedMotion)) +
                    scaleOut(targetScale = 0.70f, animationSpec = AgxMotion.snappySpec(reducedMotion)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = if (colors.isDark) colors.accentSecondary else colors.accentPrismBlue,
                        modifier = Modifier.size(18.dp),
                    )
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
                animationSpec = AgxMotion.gentleIntSizeSpec(reducedMotion),
                expandFrom = Alignment.Top,
            ) + fadeIn(
                animationSpec = AgxMotion.standardSpec(reducedMotion),
            ),
            exit = shrinkVertically(
                animationSpec = AgxMotion.snappyIntSizeSpec(reducedMotion),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(
                animationSpec = AgxMotion.snappySpec(reducedMotion),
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
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AgxSpacing.md)
                        .padding(bottom = AgxSpacing.sm),
                ) {
                    HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(AgxSpacing.sm))

                    StarryEffortSlider(
                        effort = previewEffort,
                        onEffortChange = { tier ->
                            previewEffort = tier
                        },
                        onEffortCommit = { tier ->
                            previewEffort = tier
                            onSelectTier(tier)
                        },
                        supportedEfforts = group.availableEfforts,
                        compact = true,
                        headerTitle = "Reasoning",
                        showHeader = true,
                        animateOnMount = animateSliderOnMount,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrchestratorRoleConfigurator(
    orchestratorGroup: GroupedModel,
    selectedModelId: String?,
    orchestratorConfig: OrchestratorConfig,
    candidateGroups: List<GroupedModel>,
    animateSliderOnMount: Boolean,
    onSelectPreset: (ModelInfo) -> Unit,
    onUpdateOrchestratorConfig: (planner: String, executor: String) -> Unit,
) {
    val colors = AgxTheme.colors
    val initialPlanner = remember(orchestratorConfig.planner, candidateGroups) {
        parseRoleSpec(orchestratorConfig.planner, candidateGroups, fallbackIndex = 0)
    }
    val initialExecutor = remember(orchestratorConfig.executor, candidateGroups) {
        parseRoleSpec(
            orchestratorConfig.executor,
            candidateGroups,
            fallbackIndex = if (candidateGroups.size > 1) 1 else 0,
        )
    }

    var plannerTitle by remember(initialPlanner.first) { mutableStateOf(initialPlanner.first) }
    var plannerEffort by remember(initialPlanner.second) { mutableStateOf(initialPlanner.second) }
    var executorTitle by remember(initialExecutor.first) { mutableStateOf(initialExecutor.first) }
    var executorEffort by remember(initialExecutor.second) { mutableStateOf(initialExecutor.second) }

    fun commitBoth(
        nextPlannerTitle: String = plannerTitle,
        nextPlannerEffort: EffortLevel = plannerEffort,
        nextExecutorTitle: String = executorTitle,
        nextExecutorEffort: EffortLevel = executorEffort,
    ) {
        val plannerSpec = formatRoleSpec(nextPlannerTitle, nextPlannerEffort)
        val executorSpec = formatRoleSpec(nextExecutorTitle, nextExecutorEffort)
        onUpdateOrchestratorConfig(plannerSpec, executorSpec)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AgxSpacing.md)
            .padding(bottom = AgxSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.sm),
    ) {
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)

        if (candidateGroups.isEmpty()) {
            Text(
                text = "Waiting for live models from agy to configure Planner & Executor.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        } else {
            OrchestratorRoleRow(
                roleLabel = "Planner",
                roleTag = "Architect",
                currentTitle = plannerTitle,
                currentEffort = plannerEffort,
                candidateGroups = candidateGroups,
                animateSliderOnMount = animateSliderOnMount,
                onStepModel = { delta ->
                    val nextTitle = stepCandidateTitle(plannerTitle, candidateGroups, delta)
                    val matchedGroup = candidateGroups.firstOrNull { it.title == nextTitle }
                    val nextEffort = matchedGroup?.availableEfforts?.let { allowed ->
                        if (plannerEffort in allowed) plannerEffort else allowed.last()
                    } ?: plannerEffort
                    plannerTitle = nextTitle
                    plannerEffort = nextEffort
                    commitBoth(nextPlannerTitle = nextTitle, nextPlannerEffort = nextEffort)
                },
                onEffortDrag = { tier ->
                    plannerEffort = tier
                },
                onEffortCommit = { tier ->
                    plannerEffort = tier
                    commitBoth(nextPlannerEffort = tier)
                },
            )

            OrchestratorRoleRow(
                roleLabel = "Executor",
                roleTag = "Builder",
                currentTitle = executorTitle,
                currentEffort = executorEffort,
                candidateGroups = candidateGroups,
                animateSliderOnMount = animateSliderOnMount,
                onStepModel = { delta ->
                    val nextTitle = stepCandidateTitle(executorTitle, candidateGroups, delta)
                    val matchedGroup = candidateGroups.firstOrNull { it.title == nextTitle }
                    val nextEffort = matchedGroup?.availableEfforts?.let { allowed ->
                        if (executorEffort in allowed) executorEffort else allowed.last()
                    } ?: executorEffort
                    executorTitle = nextTitle
                    executorEffort = nextEffort
                    commitBoth(nextExecutorTitle = nextTitle, nextExecutorEffort = nextEffort)
                },
                onEffortDrag = { tier ->
                    executorEffort = tier
                },
                onEffortCommit = { tier ->
                    executorEffort = tier
                    commitBoth(nextExecutorEffort = tier)
                },
            )
        }

        if (orchestratorGroup.models.size > 1) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                orchestratorGroup.models.forEach { preset ->
                    val presetName = extractOrchestratorVariantName(preset.label)
                    val isPresetActive = preset.id.equals(selectedModelId, ignoreCase = true)
                    OpticalPill(
                        containerColor = if (isPresetActive) {
                            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f)
                        } else {
                            colors.surfaceGlass
                        },
                        borderColor = if (isPresetActive) {
                            colors.accentPrimary.copy(alpha = 0.55f)
                        } else {
                            colors.borderHairline
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        onClick = { onSelectPreset(preset) },
                    ) {
                        Text(
                            text = presetName,
                            style = AgxTextStyles.badge,
                            fontWeight = if (isPresetActive) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isPresetActive) {
                                if (colors.isDark) colors.accentSecondary else colors.accentPrimary
                            } else {
                                colors.textSecondary
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrchestratorRoleRow(
    roleLabel: String,
    roleTag: String,
    currentTitle: String,
    currentEffort: EffortLevel,
    candidateGroups: List<GroupedModel>,
    animateSliderOnMount: Boolean,
    onStepModel: (Int) -> Unit,
    onEffortDrag: (EffortLevel) -> Unit,
    onEffortCommit: (EffortLevel) -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val activeGroup = remember(currentTitle, candidateGroups) {
        candidateGroups.firstOrNull { it.title.equals(currentTitle, ignoreCase = true) }
            ?: candidateGroups.firstOrNull()
    }
    val supportedEfforts = activeGroup?.availableEfforts ?: EffortLevel.entries
    val containerShape = remember { RoundedCornerShape(AgxRadius.sm) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(colors.surfaceGlass.copy(alpha = if (colors.isDark) 0.72f else 0.85f))
            .border(1.dp, colors.borderSubtle, containerShape)
            .padding(horizontal = AgxSpacing.sm, vertical = AgxSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
        ) {
            Column(modifier = Modifier.width(68.dp)) {
                Text(
                    text = roleLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = roleTag,
                    style = AgxTextStyles.badge,
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }

            // Live model stepper: ◂ [Model Name] ▸ matching agy CLI
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(AgxRadius.pill))
                    .background(colors.surfaceSubtle)
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AgxRadius.pill))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStepModel(-1)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Previous $roleLabel model",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                AnimatedContent(
                    targetState = currentTitle,
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(AgxMotion.snappySpring()) togetherWith fadeOut(AgxMotion.snappySpring())
                        }
                    },
                    modifier = Modifier.weight(1f),
                    label = "orch_role_model_name",
                ) { title ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        ModelFamilyGlyph(
                            family = activeGroup?.glyphFamily.orEmpty(),
                            modelId = activeGroup?.baseId.orEmpty(),
                            isSelected = true,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStepModel(+1)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Next $roleLabel model",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        StarryEffortSlider(
            effort = currentEffort,
            onEffortChange = onEffortDrag,
            onEffortCommit = onEffortCommit,
            supportedEfforts = supportedEfforts,
            compact = true,
            headerTitle = "$roleLabel effort",
            showHeader = true,
            animateOnMount = animateSliderOnMount,
        )
    }
}

@Composable
private fun ModelBadgePill(
    badge: String,
    colors: AgxColors,
) {
    val normalized = badge.lowercase()
    val (fill, border, textColor) = when {
        normalized.contains("new") -> Triple(
            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.26f else 0.12f),
            colors.accentPrimary.copy(alpha = 0.45f),
            if (colors.isDark) colors.accentSecondary else colors.accentPrimary,
        )
        normalized.contains("leaving") || normalized.contains("deprecat") -> Triple(
            colors.warningSurface,
            colors.warning.copy(alpha = 0.45f),
            colors.warning,
        )
        normalized.contains("notice") || normalized.contains("preview") || normalized.contains("beta") || normalized.contains("dual") -> Triple(
            colors.surfaceSubtle,
            colors.accentPrismBlue.copy(alpha = 0.45f),
            if (colors.isDark) colors.accentPrismBlue else colors.textPrimary,
        )
        else -> Triple(
            colors.surfaceSubtle,
            colors.borderHairline,
            colors.textSecondary,
        )
    }

    OpticalPill(
        containerColor = fill,
        borderColor = border,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = badge,
            style = AgxTextStyles.badge,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ViewUsageRow(
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val rowCorner = AgxRadius.md.coerceAtLeast(0.dp)
    val rowShape = remember(rowCorner) { RoundedCornerShape(rowCorner) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.975f,
    )
    val pressBg by animateColorAsState(
        targetValue = if (pressed) colors.surfaceHover else Color.Transparent,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "view_usage_press_bg",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AgxSpacing.minTapTarget)
            .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
                shape = rowShape
                clip = true
            }
            .background(pressBg)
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
    ) {
        Icon(
            imageVector = Icons.Rounded.BarChart,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(AgxSpacing.md))
        Text(
            text = "View Usage",
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun isOrchestratorModel(model: ModelInfo): Boolean {
    val idLower = model.id.lowercase()
    val labelLower = model.label.lowercase()
    val familyLower = model.family.lowercase()
    return idLower.contains("orchestrator") ||
        labelLower.startsWith("orchestrator") ||
        familyLower.startsWith("orchestrator")
}

private fun groupModelsByFamily(models: List<ModelInfo>): List<GroupedModel> {
    if (models.isEmpty()) return emptyList()

    val buckets = LinkedHashMap<String, MutableList<ModelInfo>>()
    for (model in models) {
        val key = if (isOrchestratorModel(model)) {
            ORCHESTRATOR_GROUP_KEY
        } else {
            val baseId = stripEffortIdSuffix(model.id.trim())
            val cleanTitle = cleanModelTitle(model)
            baseId.lowercase().ifBlank { cleanTitle.lowercase() }
        }
        buckets.getOrPut(key) { mutableListOf() }.add(model)
    }

    return buckets.entries.map { (key, entries) ->
        val isOrch = key == ORCHESTRATOR_GROUP_KEY
        val first = entries.first()
        val baseId = stripEffortIdSuffix(first.id.trim())
        val title = if (isOrch) "Orchestrator" else cleanModelTitle(first)
        val badge = if (isOrch) null else entries.firstNotNullOfOrNull { it.badge?.trim()?.takeIf(String::isNotEmpty) }
        val glyphFamily = if (isOrch) "orchestrator" else (entries.firstOrNull { it.family.isNotBlank() }?.family ?: title)

        val variantByEffort = LinkedHashMap<EffortLevel, ModelInfo>()
        for (entry in entries) {
            val tier = extractEffortFromModel(entry)
            if (!variantByEffort.containsKey(tier)) {
                variantByEffort[tier] = entry
            }
        }

        val availableEfforts = if (variantByEffort.size > 1) {
            variantByEffort.keys.sortedBy { it.stepIndex }
        } else {
            EffortLevel.entries.toList()
        }

        val defaultModel = variantByEffort[EffortLevel.MEDIUM]
            ?: variantByEffort[EffortLevel.HIGH]
            ?: first

        GroupedModel(
            key = key,
            baseId = baseId,
            title = title,
            glyphFamily = glyphFamily,
            badge = badge,
            models = entries,
            variantByEffort = variantByEffort,
            availableEfforts = availableEfforts,
            defaultModel = defaultModel,
            isOrchestrator = isOrch,
        )
    }
}

private fun parseRoleSpec(
    rawSpec: String,
    candidates: List<GroupedModel>,
    fallbackIndex: Int,
): Pair<String, EffortLevel> {
    val fallbackGroup = candidates.getOrNull(fallbackIndex) ?: candidates.firstOrNull()
    val fallbackTitle = fallbackGroup?.title ?: ""
    val trimmed = rawSpec.trim()
    if (trimmed.isEmpty()) {
        return fallbackTitle to EffortLevel.HIGH
    }

    val parenMatch = LABEL_EFFORT_PAREN_REGEX.find(trimmed)
    val effort = parenMatch?.let { parseEffortToken(it.groupValues[1]) } ?: EffortLevel.HIGH
    val rawTitle = LABEL_EFFORT_PAREN_REGEX.replace(trimmed, " ")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    val matchedTitle = candidates.firstOrNull {
        it.title.equals(rawTitle, ignoreCase = true) ||
            it.baseId.equals(rawTitle, ignoreCase = true)
    }?.title ?: rawTitle.ifBlank { fallbackTitle }

    return matchedTitle to effort
}

private fun formatRoleSpec(modelTitle: String, effort: EffortLevel): String {
    val cleanTitle = modelTitle.trim()
    if (cleanTitle.isEmpty()) return ""
    return "$cleanTitle (${effort.label})"
}

private fun stepCandidateTitle(
    currentTitle: String,
    candidates: List<GroupedModel>,
    delta: Int,
): String {
    if (candidates.isEmpty()) return currentTitle
    val idx = candidates.indexOfFirst { it.title.equals(currentTitle, ignoreCase = true) }
    val baseIdx = if (idx >= 0) idx else 0
    val nextIdx = ((baseIdx + delta) % candidates.size + candidates.size) % candidates.size
    return candidates[nextIdx].title
}

private fun extractOrchestratorVariantName(label: String): String {
    val match = ORCHESTRATOR_VARIANT_PAREN_REGEX.find(label.trim())
    return match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() } ?: label.trim()
}

private fun resolveModelForEffort(group: GroupedModel, tier: EffortLevel): ModelInfo {
    group.variantByEffort[tier]?.let { return it }
    if (group.variantByEffort.isNotEmpty()) {
        val nearest = group.variantByEffort.entries.minByOrNull { (variantTier, _) ->
            abs(variantTier.stepIndex - tier.stepIndex)
        }?.value
        if (nearest != null) return nearest
    }
    return group.defaultModel
}

private fun stripEffortIdSuffix(modelId: String): String =
    ID_EFFORT_SUFFIX_REGEX.replace(modelId.trim(), "")

private fun cleanModelTitle(model: ModelInfo): String {
    val raw = model.label.ifBlank { model.id }.trim()
    val withoutParen = LABEL_EFFORT_PAREN_REGEX.replace(raw, " ")
    val withoutDash = LABEL_EFFORT_DASH_REGEX.replace(withoutParen, "")
    val collapsed = MULTI_SPACE_REGEX.replace(withoutDash, " ").trim()
    if (collapsed.isNotBlank()) return collapsed
    return model.family.trim().ifBlank { stripEffortIdSuffix(model.id) }
}

private fun extractEffortFromModel(model: ModelInfo): EffortLevel {
    val idMatch = ID_EFFORT_SUFFIX_REGEX.find(model.id.trim())
    if (idMatch != null) {
        return parseEffortToken(idMatch.groupValues[1])
    }
    val parenMatch = LABEL_EFFORT_PAREN_REGEX.find(model.label.trim())
    if (parenMatch != null) {
        return parseEffortToken(parenMatch.groupValues[1])
    }
    val dashMatch = LABEL_EFFORT_DASH_REGEX.find(model.label.trim())
    if (dashMatch != null) {
        return parseEffortToken(dashMatch.groupValues[1])
    }
    return parseEffortToken(model.effort)
}

private fun parseEffortToken(token: String?): EffortLevel {
    val normalized = token?.trim()?.lowercase().orEmpty()
    if (normalized == "ultra") return EffortLevel.MAX
    return EffortLevel.fromWireValue(normalized)
}

/**
 * Pure vector/Canvas geometric model family glyph (zero emoji).
 * Reusable by both ModelPickerSheet and ComposerBar model chips.
 */
@Composable
fun ModelFamilyGlyph(
    family: String,
    modelId: String,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
) {
    val colors = AgxTheme.colors
    val key = remember(family, modelId) {
        "${family.lowercase()} ${modelId.lowercase()}"
    }

    Canvas(modifier = modifier.size(24.dp)) {
        val primary = if (isSelected) colors.accentPrimary else colors.textSecondary
        val prism = colors.accentPrismBlue
        val secondary = colors.accentSecondary

        when {
            key.contains("orchestrator") -> {
                drawOrchestratorOrbitalGlyph(
                    ringColor = prism,
                    nodeColor = secondary,
                )
            }
            key.contains("gemini") || key.contains("google") -> {
                drawPrismStarGlyph(
                    startColor = prism,
                    endColor = secondary,
                )
            }
            key.contains("claude") || key.contains("anthropic") -> {
                drawSunburstGlyph(
                    color = if (isSelected) colors.warning else colors.accentSecondary,
                )
            }
            key.contains("gpt") || key.contains("openai") || key.contains("o1") || key.contains("o3") || key.contains("o4") -> {
                drawHexPrismGlyph(
                    strokeColor = if (isSelected) colors.success else primary,
                    coreColor = prism,
                )
            }
            else -> {
                drawCrystalNodeGlyph(
                    strokeColor = primary,
                    accentColor = secondary,
                )
            }
        }
    }
}

private fun DrawScope.drawOrchestratorOrbitalGlyph(
    ringColor: Color,
    nodeColor: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.36f
    val strokePx = (size.minDimension * 0.085f).coerceAtLeast(1.4f)
    drawCircle(
        color = ringColor,
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = strokePx),
    )
    drawCircle(
        color = nodeColor,
        radius = size.minDimension * 0.13f,
        center = Offset(cx, cy - r),
    )
    drawCircle(
        color = ringColor,
        radius = size.minDimension * 0.13f,
        center = Offset(cx, cy + r),
    )
}

private fun DrawScope.drawPrismStarGlyph(
    startColor: Color,
    endColor: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.44f
    val inner = r * 0.28f

    val path = Path().apply {
        moveTo(cx, cy - r)
        quadraticTo(cx + inner, cy - inner, cx + r, cy)
        quadraticTo(cx + inner, cy + inner, cx, cy + r)
        quadraticTo(cx - inner, cy + inner, cx - r, cy)
        quadraticTo(cx - inner, cy - inner, cx, cy - r)
        close()
    }

    drawPath(
        path = path,
        brush = Brush.linearGradient(
            colors = listOf(startColor, endColor),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
        ),
    )
}

private fun DrawScope.drawSunburstGlyph(color: Color) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val outer = size.minDimension * 0.42f
    val inner = size.minDimension * 0.14f
    val strokePx = (size.minDimension * 0.09f).coerceAtLeast(1.5f)
    val rays = 8

    for (i in 0 until rays) {
        val angle = (i * (2.0 * PI / rays)).toFloat()
        val start = Offset(cx + cos(angle) * inner, cy + sin(angle) * inner)
        val end = Offset(cx + cos(angle) * outer, cy + sin(angle) * outer)
        drawLine(
            color = color,
            start = start,
            end = end,
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
        )
    }
    drawCircle(
        color = color,
        radius = size.minDimension * 0.12f,
        center = Offset(cx, cy),
    )
}

private fun DrawScope.drawHexPrismGlyph(
    strokeColor: Color,
    coreColor: Color,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val r = size.minDimension * 0.40f
    val strokePx = (size.minDimension * 0.085f).coerceAtLeast(1.5f)

    val hex = Path().apply {
        for (i in 0 until 6) {
            val angle = ((i * 60.0 - 30.0) * PI / 180.0).toFloat()
            val x = cx + cos(angle) * r
            val y = cy + sin(angle) * r
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    drawPath(
        path = hex,
        color = strokeColor,
        style = Stroke(width = strokePx),
    )
    drawCircle(
        color = coreColor,
        radius = size.minDimension * 0.13f,
        center = Offset(cx, cy),
    )
}

private fun DrawScope.drawCrystalNodeGlyph(
    strokeColor: Color,
    accentColor: Color,
) {
    val pad = size.minDimension * 0.16f
    val boxSize = (size.minDimension - pad * 2f).coerceAtLeast(1f)
    val strokePx = (size.minDimension * 0.085f).coerceAtLeast(1.5f)
    val corner = (boxSize * 0.28f).coerceAtLeast(0f)

    drawRoundRect(
        color = strokeColor,
        topLeft = Offset(pad, pad),
        size = Size(boxSize, boxSize),
        cornerRadius = CornerRadius(corner, corner),
        style = Stroke(width = strokePx),
    )
    drawCircle(
        color = accentColor,
        radius = size.minDimension * 0.14f,
        center = Offset(size.width * 0.5f, size.height * 0.5f),
    )
}
