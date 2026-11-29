package dev.antigravityx.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import dev.antigravityx.ui.motion.AgxMotion
import dev.antigravityx.ui.theme.AgxRadius
import dev.antigravityx.ui.theme.AgxSpacing
import dev.antigravityx.ui.theme.AgxTextStyles
import dev.antigravityx.ui.theme.AgxTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrchestratorRoleConfigurator(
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

    var plannerTitle by remember { mutableStateOf(initialPlanner.first) }
    var plannerEffort by remember { mutableStateOf(initialPlanner.second) }
    var executorTitle by remember { mutableStateOf(initialExecutor.first) }
    var executorEffort by remember { mutableStateOf(initialExecutor.second) }

    LaunchedEffect(initialPlanner, initialExecutor) {
        plannerTitle = initialPlanner.first
        plannerEffort = initialPlanner.second
        executorTitle = initialExecutor.first
        executorEffort = initialExecutor.second
    }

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

        if (orchestratorGroup.models.isNotEmpty()) {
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
                        onClick = {
                            if (!isPresetActive) {
                                onSelectPreset(preset)
                                if (candidateGroups.isNotEmpty()) {
                                    val (presetPlannerSpec, presetExecutorSpec) =
                                        resolveOrchestratorRoleDefaults(preset.id, candidateGroups)
                                    val parsedPlanner = parseRoleSpec(presetPlannerSpec, candidateGroups, fallbackIndex = 0)
                                    val parsedExecutor = parseRoleSpec(presetExecutorSpec, candidateGroups, fallbackIndex = 1)
                                    plannerTitle = parsedPlanner.first
                                    plannerEffort = parsedPlanner.second
                                    executorTitle = parsedExecutor.first
                                    executorEffort = parsedExecutor.second
                                    commitBoth(
                                        nextPlannerTitle = parsedPlanner.first,
                                        nextPlannerEffort = parsedPlanner.second,
                                        nextExecutorTitle = parsedExecutor.first,
                                        nextExecutorEffort = parsedExecutor.second,
                                    )
                                }
                            }
                        },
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
                    val nextEffort = matchedGroup?.availableEfforts?.takeIf { it.isNotEmpty() }?.let { allowed ->
                        if (plannerEffort in allowed) plannerEffort else preferredEffortForGroup(matchedGroup)
                    } ?: preferredEffortForGroup(matchedGroup)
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
                    val nextEffort = matchedGroup?.availableEfforts?.takeIf { it.isNotEmpty() }?.let { allowed ->
                        if (executorEffort in allowed) executorEffort else preferredEffortForGroup(matchedGroup)
                    } ?: preferredEffortForGroup(matchedGroup)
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

            val (defaultPlannerSpec, _) = remember(selectedModelId, candidateGroups) {
                resolveOrchestratorRoleDefaults(selectedModelId, candidateGroups)
            }
            val defaultPlannerTitle = remember(defaultPlannerSpec, candidateGroups) {
                parseRoleSpec(defaultPlannerSpec, candidateGroups, fallbackIndex = 0).first
            }
            val isCustomPlanner = plannerTitle.isNotBlank() &&
                defaultPlannerTitle.isNotBlank() &&
                !plannerTitle.equals(defaultPlannerTitle, ignoreCase = true)
            if (isCustomPlanner) {
                Text(
                    text = "Custom Planner routes ACP turns directly",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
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
    val supportedEfforts = activeGroup?.availableEfforts.orEmpty()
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

        if (supportedEfforts.size > 1) {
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
        } else {
            val fixedEffort = supportedEfforts.firstOrNull()
            if (fixedEffort != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$roleLabel effort",
                        style = AgxTextStyles.badge,
                        color = colors.textMuted,
                    )
                    OpticalPill(
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.borderHairline,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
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
