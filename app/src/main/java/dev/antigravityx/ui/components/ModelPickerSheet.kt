package dev.antigravityx.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

private val ID_EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
private val LABEL_EFFORT_PAREN_REGEX = Regex("\\s*[\\[(]\\s*(low|medium|high|xhigh|ultra|max)\\s*[\\])]\\s*", RegexOption.IGNORE_CASE)
private val LABEL_EFFORT_DASH_REGEX = Regex("\\s*-\\s*(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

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
)

/**
 * Obsidian-Prism-inspired live model picker bottom sheet.
 * Renders dynamic models fetched from `agy models`, grouped into single compact rows with
 * custom geometric family glyphs (0 emoji), semantic status pills, active checkmark,
 * click-to-expand inline effort pills + StarryEffortSlider, and View Usage row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    models: ImmutableList<ModelInfo>,
    selectedModelId: String?,
    selectedEffort: EffortLevel,
    onSelectModel: (ModelInfo) -> Unit,
    onEffortChange: (EffortLevel) -> Unit,
    onViewUsage: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val colors = AgxTheme.colors
    val sheetCorner = AgxRadius.sheet.coerceAtLeast(0.dp)
    val sheetShape = remember(sheetCorner) {
        RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner)
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = sheetShape,
        containerColor = colors.surfaceGlassElevated,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = AgxSpacing.md, bottom = AgxSpacing.sm)
                    .size(width = 36.dp, height = 4.dp)
                    .background(
                        color = colors.borderHairline,
                        shape = RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)),
                    ),
            )
        },
    ) {
        ModelPickerSheetContent(
            models = models,
            selectedModelId = selectedModelId,
            selectedEffort = selectedEffort,
            onSelectModel = onSelectModel,
            onEffortChange = onEffortChange,
            onViewUsage = onViewUsage,
            animateSliderOnMount = true,
            modifier = Modifier.navigationBarsPadding(),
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
    animateSliderOnMount: Boolean = true,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val groupedModels = remember(models) { groupModelsByFamily(models) }
    var expandedGroupKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(groupedModels) {
        if (expandedGroupKey != null && groupedModels.none { it.key == expandedGroupKey }) {
            expandedGroupKey = null
        }
    }

    val normalizedSelectedBase = remember(selectedModelId) {
        selectedModelId?.trim()?.let(::stripEffortIdSuffix)?.lowercase().orEmpty()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = AgxMotion.gentleSpec(reducedMotion))
            .padding(horizontal = AgxSpacing.lg)
            .padding(bottom = AgxSpacing.lg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = AgxSpacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Model",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (groupedModels.isNotEmpty()) {
                Text(
                    text = "${groupedModels.size} live",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1,
                )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
            ) {
                items(
                    items = groupedModels,
                    key = { it.key },
                ) { group ->
                    val isGroupSelected = selectedModelId != null && (
                        group.models.any { it.id.equals(selectedModelId, ignoreCase = true) } ||
                            (normalizedSelectedBase.isNotEmpty() && group.baseId.equals(normalizedSelectedBase, ignoreCase = true))
                        )
                    val isExpanded = expandedGroupKey == group.key

                    GroupedModelCard(
                        group = group,
                        isSelected = isGroupSelected,
                        isExpanded = isExpanded,
                        selectedEffort = selectedEffort,
                        animateSliderOnMount = animateSliderOnMount,
                        onToggleExpand = {
                            expandedGroupKey = if (isExpanded) null else group.key
                        },
                        onSelectTier = { tier ->
                            val resolved = resolveModelForEffort(group, tier)
                            onSelectModel(resolved)
                            onEffortChange(tier)
                        },
                        modifier = Modifier.animateItem(
                            fadeInSpec = AgxMotion.gentleSpec(reducedMotion),
                            placementSpec = AgxMotion.gentleSpec(reducedMotion),
                            fadeOutSpec = AgxMotion.snappySpec(reducedMotion),
                        ),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(AgxSpacing.md))
        HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
        Spacer(modifier = Modifier.height(AgxSpacing.xs))

        ViewUsageRow(onClick = onViewUsage)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupedModelCard(
    group: GroupedModel,
    isSelected: Boolean,
    isExpanded: Boolean,
    selectedEffort: EffortLevel,
    animateSliderOnMount: Boolean,
    onToggleExpand: () -> Unit,
    onSelectTier: (EffortLevel) -> Unit,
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
            isSelected -> colors.surfaceHover
            isExpanded -> colors.surfaceSubtle
            else -> Color.Transparent
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "model_card_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> colors.accentPrimary.copy(alpha = if (colors.isDark) 0.55f else 0.35f)
            isExpanded -> colors.borderHairline
            else -> Color.Transparent
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "model_card_border",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "model_chevron_rotation",
    )

    val activeTierForGroup = remember(isSelected, selectedEffort, group) {
        if (isSelected) {
            selectedEffort
        } else {
            extractEffortFromModel(group.defaultModel)
        }
    }
    var previewEffort by remember(group.key, isExpanded, activeTierForGroup) {
        mutableStateOf(activeTierForGroup)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = AgxMotion.gentleSpec(reducedMotion))
            .graphicsLayer {
                shape = rowShape
                clip = true
            }
            .background(backgroundColor)
            .border(width = 1.dp, color = borderColor, shape = rowShape),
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
                        onToggleExpand()
                    },
                )
                .semantics {
                    stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                }
                .padding(horizontal = AgxSpacing.md, vertical = AgxSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModelFamilyGlyph(
                family = group.glyphFamily,
                modelId = group.baseId,
                isSelected = isSelected,
                modifier = Modifier.size(22.dp),
            )

            Spacer(modifier = Modifier.width(AgxSpacing.md))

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

                AnimatedVisibility(
                    visible = isSelected,
                    enter = fadeIn(AgxMotion.snappySpec(reducedMotion)) +
                        scaleIn(initialScale = 0.88f, animationSpec = AgxMotion.snappySpec(reducedMotion)),
                    exit = fadeOut(AgxMotion.snappySpec(reducedMotion)) +
                        scaleOut(targetScale = 0.88f, animationSpec = AgxMotion.snappySpec(reducedMotion)),
                ) {
                    ActiveEffortTag(effort = selectedEffort, colors = colors)
                }

                val badgeText = group.badge?.trim().orEmpty()
                if (badgeText.isNotEmpty()) {
                    ModelBadgePill(badge = badgeText, colors = colors)
                }
            }

            Spacer(modifier = Modifier.width(AgxSpacing.xs))

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn(AgxMotion.snappySpec(reducedMotion)) +
                    scaleIn(initialScale = 0.72f, animationSpec = AgxMotion.snappySpec(reducedMotion)),
                exit = fadeOut(AgxMotion.snappySpec(reducedMotion)) +
                    scaleOut(targetScale = 0.72f, animationSpec = AgxMotion.snappySpec(reducedMotion)),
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
                contentDescription = if (isExpanded) "Collapse effort options" else "Expand effort options",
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
                animationSpec = AgxMotion.standardSpec(reducedMotion),
                expandFrom = Alignment.Top,
            ) + fadeIn(
                animationSpec = AgxMotion.standardSpec(reducedMotion),
            ),
            exit = shrinkVertically(
                animationSpec = AgxMotion.snappySpec(reducedMotion),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(
                animationSpec = AgxMotion.snappySpec(reducedMotion),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AgxSpacing.md)
                    .padding(bottom = AgxSpacing.sm),
            ) {
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                Spacer(modifier = Modifier.height(AgxSpacing.sm))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Reasoning Effort",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                    Text(
                        text = previewEffort.label,
                        style = AgxTextStyles.badge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (colors.isDark) colors.accentSecondary else colors.accentPrismBlue,
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.height(AgxSpacing.xs))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(AgxSpacing.xs),
                ) {
                    group.availableEfforts.forEach { tier ->
                        val isTierActive = tier == previewEffort
                        EffortTierPill(
                            tier = tier,
                            isActive = isTierActive,
                            colors = colors,
                            reducedMotion = reducedMotion,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                previewEffort = tier
                                onSelectTier(tier)
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(AgxSpacing.xs))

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
                    animateOnMount = animateSliderOnMount,
                )
            }
        }
    }
}

@Composable
private fun ActiveEffortTag(
    effort: EffortLevel,
    colors: AgxColors,
) {
    val accentColor = if (colors.isDark) colors.accentSecondary else colors.accentPrismBlue
    OpticalPill(
        containerColor = colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
        borderColor = colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.42f else 0.30f),
        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = effort.label,
            style = AgxTextStyles.badge,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun EffortTierPill(
    tier: EffortLevel,
    isActive: Boolean,
    colors: AgxColors,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.94f,
    )
    val fillColor by animateColorAsState(
        targetValue = if (isActive) {
            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.28f else 0.14f)
        } else {
            colors.surfaceGlass
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "tier_pill_fill",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) {
            colors.accentPrimary.copy(alpha = if (colors.isDark) 0.65f else 0.50f)
        } else {
            colors.borderHairline
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "tier_pill_border",
    )
    val textColor by animateColorAsState(
        targetValue = if (isActive) {
            if (colors.isDark) colors.accentSecondary else colors.accentPrimary
        } else {
            colors.textSecondary
        },
        animationSpec = AgxMotion.snappySpec(reducedMotion),
        label = "tier_pill_text",
    )
    val pillShape = remember { RoundedCornerShape(AgxRadius.pill.coerceAtLeast(0.dp)) }

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    shape = pillShape
                    clip = true
                }
                .background(fillColor)
                .border(width = 1.dp, color = borderColor, shape = pillShape)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = tier.label,
                style = AgxTextStyles.badge,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                softWrap = false,
            )
        }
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
        normalized.contains("notice") || normalized.contains("preview") || normalized.contains("beta") -> Triple(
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

private fun groupModelsByFamily(models: List<ModelInfo>): List<GroupedModel> {
    if (models.isEmpty()) return emptyList()

    val buckets = LinkedHashMap<String, MutableList<ModelInfo>>()
    for (model in models) {
        val baseId = stripEffortIdSuffix(model.id.trim())
        val cleanTitle = cleanModelTitle(model)
        val key = baseId.lowercase().ifBlank { cleanTitle.lowercase() }
        buckets.getOrPut(key) { mutableListOf() }.add(model)
    }

    return buckets.entries.map { (key, entries) ->
        val first = entries.first()
        val baseId = stripEffortIdSuffix(first.id.trim())
        val title = cleanModelTitle(first)
        val badge = entries.firstNotNullOfOrNull { it.badge?.trim()?.takeIf(String::isNotEmpty) }
        val glyphFamily = entries.firstOrNull { it.family.isNotBlank() }?.family ?: title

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
        )
    }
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
