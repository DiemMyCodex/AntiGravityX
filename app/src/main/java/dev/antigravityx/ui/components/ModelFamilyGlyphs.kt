package dev.antigravityx.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

internal val ID_EFFORT_SUFFIX_REGEX = Regex("-(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
internal val LABEL_EFFORT_PAREN_REGEX = Regex("\\s*[\\[(]\\s*(low|medium|high|xhigh|ultra|max)\\s*[\\])]\\s*", RegexOption.IGNORE_CASE)
internal val LABEL_EFFORT_DASH_REGEX = Regex("\\s*-\\s*(low|medium|high|xhigh|ultra|max)$", RegexOption.IGNORE_CASE)
internal val ORCHESTRATOR_VARIANT_PAREN_REGEX = Regex("\\s*\\(([^)]+)\\)\\s*$")
internal val MULTI_SPACE_REGEX = Regex("\\s{2,}")
internal const val ORCHESTRATOR_GROUP_KEY = "__orchestrator__"

@Immutable
internal data class GroupedModel(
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

@Immutable
internal data class OrchestratorExecutionStatus(
    val isTwoPhaseNative: Boolean,
    val isSameRoleSingleAgent: Boolean,
    val nativePreset: ModelInfo?,
    val effectiveModelLabel: String,
)

@Composable
internal fun ModelBadgePill(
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
internal fun ViewUsageRow(
    onClick: () -> Unit,
) {
    val colors = AgxTheme.colors
    val reducedMotion = AgxTheme.reducedMotion
    val haptic = LocalHapticFeedback.current
    val rowShape = remember { RoundedCornerShape(18.dp) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale = rememberPressScaleState(
        pressed = pressed,
        reducedMotion = reducedMotion,
        pressedScale = 0.975f,
    )
    val pressBg by animateColorAsState(
        targetValue = if (pressed) {
            colors.surfaceHover
        } else {
            colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.65f else 0.78f)
        },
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
            .border(width = 1.dp, color = colors.borderSubtle, shape = rowShape)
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
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(colors.accentPrismBlue.copy(alpha = if (colors.isDark) 0.20f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.BarChart,
                contentDescription = null,
                tint = colors.accentPrismBlue,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.width(AgxSpacing.md))
        Text(
            text = "Usage & Context Window",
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


internal fun isOrchestratorModel(model: ModelInfo): Boolean {
    val idLower = model.id.lowercase()
    val labelLower = model.label.lowercase()
    val familyLower = model.family.lowercase()
    return idLower.contains("orchestrator") ||
        labelLower.startsWith("orchestrator") ||
        familyLower.startsWith("orchestrator")
}

internal fun groupModelsByFamily(models: List<ModelInfo>): List<GroupedModel> {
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
        if (!isOrch) {
            for (entry in entries) {
                val tier = extractExplicitEffortOrNull(entry) ?: continue
                if (!variantByEffort.containsKey(tier)) {
                    variantByEffort[tier] = entry
                }
            }
        }

        val availableEfforts = if (isOrch) {
            emptyList()
        } else {
            variantByEffort.keys.sortedBy { it.stepIndex }
        }

        val defaultModel = if (isOrch) {
            entries.firstOrNull { it.id.equals("gemini-pro-orchestrator-neon", ignoreCase = true) }
                ?: entries.firstOrNull { it.id.equals("gemini-pro-orchestrator", ignoreCase = true) }
                ?: first
        } else {
            variantByEffort[EffortLevel.MEDIUM]
                ?: variantByEffort[EffortLevel.HIGH]
                ?: first
        }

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

internal fun preferredEffortForGroup(group: GroupedModel?): EffortLevel {
    val efforts = group?.availableEfforts.orEmpty()
    if (efforts.isEmpty()) return EffortLevel.HIGH
    if (EffortLevel.HIGH in efforts) return EffortLevel.HIGH
    return efforts.last()
}

internal fun resolveOrchestratorRoleDefaults(
    presetId: String?,
    candidates: List<GroupedModel>,
): Pair<String, String> {
    if (candidates.isEmpty()) return "" to ""
    val presetLower = presetId.orEmpty().lowercase()
    val plannerKeyword = when {
        presetLower.contains("argon") -> "argon"
        presetLower == "gemini-pro-orchestrator" || presetLower.contains("carbon") -> "carbon"
        else -> "neon"
    }
    val plannerGroup = candidates.firstOrNull {
        it.title.contains(plannerKeyword, ignoreCase = true) ||
            it.baseId.contains(plannerKeyword, ignoreCase = true)
    } ?: candidates.firstOrNull {
        it.title.contains("neon", ignoreCase = true) || it.baseId.contains("neon", ignoreCase = true)
    } ?: candidates.first()

    val executorGroup = candidates.firstOrNull {
        it.title.contains("hydrogen", ignoreCase = true) ||
            it.baseId.contains("hydrogen", ignoreCase = true)
    } ?: candidates.firstOrNull {
        !it.key.equals(plannerGroup.key, ignoreCase = true)
    } ?: plannerGroup

    val plannerSpec = formatRoleSpec(plannerGroup.title, preferredEffortForGroup(plannerGroup))
    val executorSpec = formatRoleSpec(executorGroup.title, preferredEffortForGroup(executorGroup))
    return plannerSpec to executorSpec
}

internal fun parseRoleSpec(
    rawSpec: String,
    candidates: List<GroupedModel>,
    fallbackIndex: Int,
    presetId: String? = null,
): Pair<String, EffortLevel> {
    val defaultPair = resolveOrchestratorRoleDefaults(presetId, candidates)
    val defaultSpec = if (fallbackIndex == 0) defaultPair.first else defaultPair.second
    val trimmed = rawSpec.trim()
    if (trimmed.isEmpty()) {
        if (defaultSpec.isNotEmpty() && rawSpec != defaultSpec) {
            return parseRoleSpec(defaultSpec, candidates, fallbackIndex, presetId)
        }
        val fallbackGroup = candidates.getOrNull(fallbackIndex) ?: candidates.firstOrNull()
        return (fallbackGroup?.title ?: "") to preferredEffortForGroup(fallbackGroup)
    }

    val parenMatch = LABEL_EFFORT_PAREN_REGEX.find(trimmed)
    val rawTitle = LABEL_EFFORT_PAREN_REGEX.replace(trimmed, " ")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    val matchedGroup = candidates.firstOrNull {
        it.title.equals(rawTitle, ignoreCase = true) ||
            it.baseId.equals(rawTitle, ignoreCase = true)
    }
    val matchedTitle = matchedGroup?.title ?: rawTitle.ifBlank { candidates.firstOrNull()?.title.orEmpty() }
    val effort = parenMatch?.let { parseEffortToken(it.groupValues[1]) } ?: preferredEffortForGroup(matchedGroup)
    val clampedEffort = matchedGroup?.availableEfforts?.takeIf { it.isNotEmpty() }?.let { allowed ->
        if (effort in allowed) effort else allowed.minByOrNull { abs(it.stepIndex - effort.stepIndex) } ?: effort
    } ?: effort

    return matchedTitle to clampedEffort
}

internal fun formatRoleSpec(modelTitle: String, effort: EffortLevel): String {
    val cleanTitle = modelTitle.trim()
    if (cleanTitle.isEmpty()) return ""
    return "$cleanTitle (${effort.label})"
}

internal fun formatRoleSpecForGroup(
    modelTitle: String,
    effort: EffortLevel,
    group: GroupedModel?,
): String {
    val cleanTitle = modelTitle.trim()
    if (cleanTitle.isEmpty()) return ""
    if (group != null && group.availableEfforts.isEmpty()) return cleanTitle
    return formatRoleSpec(cleanTitle, effort)
}

internal fun findMatchingOrchestratorPreset(
    plannerTitle: String,
    orchestratorModels: List<ModelInfo>,
): ModelInfo? {
    val lower = plannerTitle.trim().lowercase()
    if (lower.isEmpty() || orchestratorModels.isEmpty()) return null
    return when {
        lower.contains("neon") -> orchestratorModels.firstOrNull { it.id.contains("neon", ignoreCase = true) }
        lower.contains("argon") -> orchestratorModels.firstOrNull { it.id.contains("argon", ignoreCase = true) }
        lower.contains("carbon") -> orchestratorModels.firstOrNull {
            it.id.equals("gemini-pro-orchestrator", ignoreCase = true) ||
                it.id.contains("carbon", ignoreCase = true)
        }
        else -> null
    }
}

internal fun resolvePreferredOrchestratorPreset(
    orchestratorGroup: GroupedModel,
    orchestratorConfig: OrchestratorConfig,
    candidates: List<GroupedModel>,
): ModelInfo {
    if (orchestratorConfig.planner.isNotBlank()) {
        val plannerTitle = parseRoleSpec(orchestratorConfig.planner, candidates, fallbackIndex = 0).first
        val matched = findMatchingOrchestratorPreset(plannerTitle, orchestratorGroup.models)
        if (matched != null) return matched
    }
    return orchestratorGroup.defaultModel
}

internal fun resolveOrchestratorExecutionStatus(
    plannerTitle: String,
    plannerEffort: EffortLevel,
    plannerGroup: GroupedModel?,
    executorTitle: String,
    executorEffort: EffortLevel,
    executorGroup: GroupedModel?,
    orchestratorModels: List<ModelInfo>,
): OrchestratorExecutionStatus {
    val plannerSpec = formatRoleSpecForGroup(plannerTitle, plannerEffort, plannerGroup)
    val executorSpec = formatRoleSpecForGroup(executorTitle, executorEffort, executorGroup)
    val isSameRoleSingleAgent = plannerTitle.isNotBlank() &&
        plannerTitle.equals(executorTitle, ignoreCase = true) &&
        plannerSpec.equals(executorSpec, ignoreCase = true)
    val nativePreset = if (isSameRoleSingleAgent) {
        null
    } else {
        findMatchingOrchestratorPreset(plannerTitle, orchestratorModels)
    }
    val isTwoPhaseNative = !isSameRoleSingleAgent && nativePreset != null
    val effectiveModelLabel = if (isTwoPhaseNative && nativePreset != null) {
        nativePreset.label.ifBlank { nativePreset.id }
    } else {
        plannerSpec.ifBlank { plannerTitle }
    }
    return OrchestratorExecutionStatus(
        isTwoPhaseNative = isTwoPhaseNative,
        isSameRoleSingleAgent = isSameRoleSingleAgent,
        nativePreset = nativePreset,
        effectiveModelLabel = effectiveModelLabel,
    )
}

internal fun formatComposerModelLabel(
    selectedModel: ModelInfo?,
    orchestratorConfig: OrchestratorConfig,
): String {
    if (selectedModel == null) return "Models"
    val baseLabel = stripEffortSuffix(selectedModel.label.ifBlank { selectedModel.id })
    if (!isOrchestratorModel(selectedModel)) return baseLabel
    val planner = orchestratorConfig.planner.trim()
    if (planner.isBlank()) return baseLabel
    val executor = orchestratorConfig.executor.trim()
    val plannerBase = LABEL_EFFORT_PAREN_REGEX.replace(planner, " ")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()
    if (executor.isNotBlank() && planner.equals(executor, ignoreCase = true)) {
        return plannerBase.ifBlank { planner }
    }
    val variant = extractOrchestratorVariantName(selectedModel.label)
    if (variant.isNotBlank() && plannerBase.contains(variant, ignoreCase = true)) {
        return "Orchestrator ($variant)"
    }
    return "Orchestrator · ${plannerBase.ifBlank { planner }}"
}

internal fun stepCandidateTitle(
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

internal fun extractOrchestratorVariantName(label: String): String {
    val match = ORCHESTRATOR_VARIANT_PAREN_REGEX.find(label.trim())
    return match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() } ?: label.trim()
}

internal fun resolveModelForEffort(group: GroupedModel, tier: EffortLevel): ModelInfo {
    group.variantByEffort[tier]?.let { return it }
    if (group.variantByEffort.isNotEmpty()) {
        val nearest = group.variantByEffort.entries.minByOrNull { (variantTier, _) ->
            abs(variantTier.stepIndex - tier.stepIndex)
        }?.value
        if (nearest != null) return nearest
    }
    return group.defaultModel
}

internal fun stripEffortIdSuffix(modelId: String): String =
    ID_EFFORT_SUFFIX_REGEX.replace(modelId.trim(), "")

internal fun cleanModelTitle(model: ModelInfo): String {
    val raw = model.label.ifBlank { model.id }.trim()
    val withoutParen = LABEL_EFFORT_PAREN_REGEX.replace(raw, " ")
    val withoutDash = LABEL_EFFORT_DASH_REGEX.replace(withoutParen, "")
    val collapsed = MULTI_SPACE_REGEX.replace(withoutDash, " ").trim()
    if (collapsed.isNotBlank()) return collapsed
    return model.family.trim().ifBlank { stripEffortIdSuffix(model.id) }
}

internal fun extractExplicitEffortOrNull(model: ModelInfo): EffortLevel? {
    if (isOrchestratorModel(model)) return null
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
    val explicitEffort = model.effort.trim()
    if (explicitEffort.isEmpty()) return null
    return parseEffortToken(explicitEffort)
}

internal fun extractEffortFromModel(model: ModelInfo): EffortLevel {
    return extractExplicitEffortOrNull(model) ?: EffortLevel.MEDIUM
}

internal fun modelSupportsEffortControl(model: ModelInfo?, models: List<ModelInfo>): Boolean {
    if (model == null || isOrchestratorModel(model)) return false
    if (models.isEmpty()) return true
    val targetBase = stripEffortIdSuffix(model.id.trim()).lowercase()
    val familyEfforts = models
        .filter { !isOrchestratorModel(it) && stripEffortIdSuffix(it.id.trim()).lowercase() == targetBase }
        .mapNotNull(::extractExplicitEffortOrNull)
        .distinct()
    return familyEfforts.size > 1
}

internal fun familyEffortsForModel(model: ModelInfo?, models: List<ModelInfo>): List<EffortLevel> {
    if (model == null || isOrchestratorModel(model) || models.isEmpty()) return emptyList()
    val targetBase = stripEffortIdSuffix(model.id.trim()).lowercase()
    return models
        .filter { !isOrchestratorModel(it) && stripEffortIdSuffix(it.id.trim()).lowercase() == targetBase }
        .mapNotNull(::extractExplicitEffortOrNull)
        .distinct()
        .sortedBy { it.stepIndex }
}

internal fun parseEffortToken(token: String?): EffortLevel {
    val normalized = token?.trim()?.lowercase().orEmpty()
    if (normalized == "ultra") return EffortLevel.MAX
    return EffortLevel.fromWireValue(normalized)
}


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
