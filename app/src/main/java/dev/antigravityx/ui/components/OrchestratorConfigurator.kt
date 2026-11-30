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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.delay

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
    onSelectPresetAtomic: ((ModelInfo, String, String) -> Unit)? = null,
    onUpdateOrchestratorConfigWithModel: ((planner: String, executor: String, targetModelId: String?) -> Unit)? = null,
) {
    val colors = AgxTheme.colors
    val haptic = LocalHapticFeedback.current
    val initialPlanner = remember(orchestratorConfig.planner, candidateGroups, selectedModelId) {
        parseRoleSpec(
            orchestratorConfig.planner,
            candidateGroups,
            fallbackIndex = 0,
            presetId = selectedModelId,
        )
    }
    val initialExecutor = remember(orchestratorConfig.executor, candidateGroups, selectedModelId) {
        parseRoleSpec(
            orchestratorConfig.executor,
            candidateGroups,
            fallbackIndex = if (candidateGroups.size > 1) 1 else 0,
            presetId = selectedModelId,
        )
    }

    var plannerTitle by remember { mutableStateOf(initialPlanner.first) }
    var plannerEffort by remember { mutableStateOf(initialPlanner.second) }
    var executorTitle by remember { mutableStateOf(initialExecutor.first) }
    var executorEffort by remember { mutableStateOf(initialExecutor.second) }
    var isPlannerDragging by remember { mutableStateOf(false) }
    var isExecutorDragging by remember { mutableStateOf(false) }
    var pendingConfigSync by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(pendingConfigSync) {
        if (pendingConfigSync != null) {
            delay(1500L)
            pendingConfigSync = null
        }
    }

    LaunchedEffect(
        initialPlanner,
        initialExecutor,
        orchestratorConfig.planner,
        orchestratorConfig.executor,
        isPlannerDragging,
        isExecutorDragging,
        pendingConfigSync,
    ) {
        if (isPlannerDragging || isExecutorDragging) return@LaunchedEffect
        val pending = pendingConfigSync
        if (pending != null) {
            val incomingPair = orchestratorConfig.planner.trim() to orchestratorConfig.executor.trim()
            if (incomingPair == pending) {
                pendingConfigSync = null
            } else {
                return@LaunchedEffect
            }
        }
        plannerTitle = initialPlanner.first
        plannerEffort = initialPlanner.second
        executorTitle = initialExecutor.first
        executorEffort = initialExecutor.second
    }

    val plannerGroup = remember(plannerTitle, candidateGroups) {
        candidateGroups.firstOrNull { it.title.equals(plannerTitle, ignoreCase = true) }
    }
    val executorGroup = remember(executorTitle, candidateGroups) {
        candidateGroups.firstOrNull { it.title.equals(executorTitle, ignoreCase = true) }
    }
    val execStatus = remember(
        plannerTitle,
        plannerEffort,
        plannerGroup,
        executorTitle,
        executorEffort,
        executorGroup,
        orchestratorGroup.models,
    ) {
        resolveOrchestratorExecutionStatus(
            plannerTitle = plannerTitle,
            plannerEffort = plannerEffort,
            plannerGroup = plannerGroup,
            executorTitle = executorTitle,
            executorEffort = executorEffort,
            executorGroup = executorGroup,
            orchestratorModels = orchestratorGroup.models,
        )
    }

    fun commitBoth(
        nextPlannerTitle: String = plannerTitle,
        nextPlannerEffort: EffortLevel = plannerEffort,
        nextExecutorTitle: String = executorTitle,
        nextExecutorEffort: EffortLevel = executorEffort,
    ) {
        val nextPlannerGroup = candidateGroups.firstOrNull { it.title.equals(nextPlannerTitle, ignoreCase = true) }
        val nextExecutorGroup = candidateGroups.firstOrNull { it.title.equals(nextExecutorTitle, ignoreCase = true) }
        val plannerSpec = formatRoleSpecForGroup(nextPlannerTitle, nextPlannerEffort, nextPlannerGroup)
        val executorSpec = formatRoleSpecForGroup(nextExecutorTitle, nextExecutorEffort, nextExecutorGroup)
        val nextStatus = resolveOrchestratorExecutionStatus(
            plannerTitle = nextPlannerTitle,
            plannerEffort = nextPlannerEffort,
            plannerGroup = nextPlannerGroup,
            executorTitle = nextExecutorTitle,
            executorEffort = nextExecutorEffort,
            executorGroup = nextExecutorGroup,
            orchestratorModels = orchestratorGroup.models,
        )
        val targetModelId = if (
            nextStatus.isTwoPhaseNative &&
            nextStatus.nativePreset != null &&
            !nextStatus.nativePreset.id.equals(selectedModelId, ignoreCase = true)
        ) {
            nextStatus.nativePreset.id
        } else {
            null
        }
        pendingConfigSync = plannerSpec to executorSpec
        if (onUpdateOrchestratorConfigWithModel != null) {
            onUpdateOrchestratorConfigWithModel(plannerSpec, executorSpec, targetModelId)
        } else {
            onUpdateOrchestratorConfig(plannerSpec, executorSpec)
        }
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
                    val isPresetActive = preset.id.equals(selectedModelId, ignoreCase = true) &&
                        (candidateGroups.isEmpty() || execStatus.isTwoPhaseNative)
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clip(RoundedCornerShape(AgxRadius.pill))
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (!isPresetActive) {
                                        if (candidateGroups.isNotEmpty()) {
                                            val (presetPlannerSpec, presetExecutorSpec) =
                                                resolveOrchestratorRoleDefaults(preset.id, candidateGroups)
                                            val parsedPlanner = parseRoleSpec(
                                                presetPlannerSpec,
                                                candidateGroups,
                                                fallbackIndex = 0,
                                                presetId = preset.id,
                                            )
                                            val parsedExecutor = parseRoleSpec(
                                                presetExecutorSpec,
                                                candidateGroups,
                                                fallbackIndex = if (candidateGroups.size > 1) 1 else 0,
                                                presetId = preset.id,
                                            )
                                            val pGroup = candidateGroups.firstOrNull { it.title.equals(parsedPlanner.first, ignoreCase = true) }
                                            val eGroup = candidateGroups.firstOrNull { it.title.equals(parsedExecutor.first, ignoreCase = true) }
                                            val plannerSpec = formatRoleSpecForGroup(parsedPlanner.first, parsedPlanner.second, pGroup)
                                            val executorSpec = formatRoleSpecForGroup(parsedExecutor.first, parsedExecutor.second, eGroup)
                                            plannerTitle = parsedPlanner.first
                                            plannerEffort = parsedPlanner.second
                                            executorTitle = parsedExecutor.first
                                            executorEffort = parsedExecutor.second
                                            pendingConfigSync = plannerSpec to executorSpec
                                            if (onSelectPresetAtomic != null) {
                                                onSelectPresetAtomic(preset, plannerSpec, executorSpec)
                                            } else {
                                                onSelectPreset(preset)
                                                commitBoth(
                                                    nextPlannerTitle = parsedPlanner.first,
                                                    nextPlannerEffort = parsedPlanner.second,
                                                    nextExecutorTitle = parsedExecutor.first,
                                                    nextExecutorEffort = parsedExecutor.second,
                                                )
                                            }
                                        } else {
                                            if (onSelectPresetAtomic != null) {
                                                onSelectPresetAtomic(preset, orchestratorConfig.planner, orchestratorConfig.executor)
                                            } else {
                                                onSelectPreset(preset)
                                            }
                                        }
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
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
                            onClick = null,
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
                onDragStateChange = { isPlannerDragging = it },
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
                onDragStateChange = { isExecutorDragging = it },
                isDimmed = !execStatus.isTwoPhaseNative,
                statusBadge = if (!execStatus.isTwoPhaseNative) "Bypassed" else null,
            )

            val statusText = when {
                execStatus.isSameRoleSingleAgent ->
                    "Same model & effort · runs single-agent on ${execStatus.effectiveModelLabel}"
                !execStatus.isTwoPhaseNative ->
                    "Direct single-agent ACP route on ${execStatus.effectiveModelLabel} · Executor saved for CLI"
                else ->
                    "Two-phase ACP preset (${extractOrchestratorVariantName(execStatus.nativePreset?.label.orEmpty())}) · custom effort & Executor saved for CLI"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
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
    onDragStateChange: (Boolean) -> Unit = {},
    isDimmed: Boolean = false,
    statusBadge: String? = null,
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
            .graphicsLayer {
                alpha = if (isDimmed) 0.56f else 1f
            }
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
            Column(
                modifier = Modifier.width(74.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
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
                if (!statusBadge.isNullOrBlank()) {
                    OpticalPill(
                        containerColor = colors.warningSurface,
                        borderColor = colors.warning.copy(alpha = 0.45f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = statusBadge,
                            style = AgxTextStyles.badge,
                            color = colors.warning,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(AgxRadius.pill))
                    .background(colors.surfaceSubtle)
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AgxRadius.pill))
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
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
                    val displayGroup = candidateGroups.firstOrNull { it.title.equals(title, ignoreCase = true) }
                        ?: activeGroup
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        ModelFamilyGlyph(
                            family = displayGroup?.glyphFamily.orEmpty(),
                            modelId = displayGroup?.baseId.orEmpty(),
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
                        .size(44.dp)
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
                onDragStateChange = onDragStateChange,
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
