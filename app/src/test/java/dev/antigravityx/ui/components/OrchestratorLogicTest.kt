package dev.antigravityx.ui.components

import dev.antigravityx.model.EffortLevel
import dev.antigravityx.model.ModelInfo
import dev.antigravityx.model.OrchestratorConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorLogicTest {

    private val sampleModels = listOf(
        ModelInfo(id = "gemini-pro-orchestrator-neon", label = "Orchestrator (Neon)", family = "Orchestrator"),
        ModelInfo(id = "gemini-pro-orchestrator", label = "Orchestrator (Carbon)", family = "Orchestrator"),
        ModelInfo(id = "gemini-pro-orchestrator-argon", label = "Orchestrator (Argon)", family = "Orchestrator"),
        ModelInfo(id = "gemini-4-neon-medium", label = "Gemini 4 Neon (Medium)", family = "Gemini 4 Neon", effort = "medium"),
        ModelInfo(id = "gemini-4-neon-high", label = "Gemini 4 Neon (High)", family = "Gemini 4 Neon", effort = "high"),
        ModelInfo(id = "gemini-4-neon-xhigh", label = "Gemini 4 Neon (XHigh)", family = "Gemini 4 Neon", effort = "xhigh"),
        ModelInfo(id = "gemini-4-carbon-medium", label = "Gemini 4 Carbon (Medium)", family = "Gemini 4 Carbon", effort = "medium"),
        ModelInfo(id = "gemini-4-carbon-high", label = "Gemini 4 Carbon (High)", family = "Gemini 4 Carbon", effort = "high"),
        ModelInfo(id = "gemini-4-argon-high", label = "Gemini 4 Argon (High)", family = "Gemini 4 Argon", effort = "high"),
        ModelInfo(id = "gemini-4-hydrogen-high", label = "Gemini 4 Hydrogen (High)", family = "Gemini 4 Hydrogen", effort = "high"),
        ModelInfo(id = "claude-opus-5-5-high", label = "Claude Opus 5.5 (High)", family = "Claude Opus 5.5", effort = "high"),
        ModelInfo(id = "gpt-oss-120b-medium", label = "GPT-OSS 120B (Medium)", family = "GPT-OSS 120B", effort = "medium"),
    )

    private val grouped = groupModelsByFamily(sampleModels)
    private val orchestratorGroup = grouped.first { it.isOrchestrator }
    private val candidates = grouped.filterNot { it.isOrchestrator }

    @Test
    fun parseRoleSpec_respectsPresetIdWhenRawSpecIsBlank() {
        val carbonParsed = parseRoleSpec(
            rawSpec = "",
            candidates = candidates,
            fallbackIndex = 0,
            presetId = "gemini-pro-orchestrator",
        )
        assertEquals("Gemini 4 Carbon", carbonParsed.first)
        assertEquals(EffortLevel.HIGH, carbonParsed.second)

        val argonParsed = parseRoleSpec(
            rawSpec = "",
            candidates = candidates,
            fallbackIndex = 0,
            presetId = "gemini-pro-orchestrator-argon",
        )
        assertEquals("Gemini 4 Argon", argonParsed.first)
        assertEquals(EffortLevel.HIGH, argonParsed.second)
    }

    @Test
    fun resolvePreferredOrchestratorPreset_followsSavedPlanner() {
        val preferred = resolvePreferredOrchestratorPreset(
            orchestratorGroup = orchestratorGroup,
            orchestratorConfig = OrchestratorConfig(
                planner = "Gemini 4 Argon (High)",
                executor = "Gemini 4 Hydrogen (High)",
            ),
            candidates = candidates,
        )
        assertEquals("gemini-pro-orchestrator-argon", preferred.id)
    }

    @Test
    fun resolveOrchestratorExecutionStatus_distinguishesTwoPhaseAndSingleAgent() {
        val neonGroup = candidates.first { it.title == "Gemini 4 Neon" }
        val hydrogenGroup = candidates.first { it.title == "Gemini 4 Hydrogen" }
        val claudeGroup = candidates.first { it.title == "Claude Opus 5.5" }

        val twoPhase = resolveOrchestratorExecutionStatus(
            plannerTitle = "Gemini 4 Neon",
            plannerEffort = EffortLevel.HIGH,
            plannerGroup = neonGroup,
            executorTitle = "Gemini 4 Hydrogen",
            executorEffort = EffortLevel.HIGH,
            executorGroup = hydrogenGroup,
            orchestratorModels = orchestratorGroup.models,
        )
        assertTrue(twoPhase.isTwoPhaseNative)
        assertFalse(twoPhase.isSameRoleSingleAgent)
        assertEquals("gemini-pro-orchestrator-neon", twoPhase.nativePreset?.id)

        val customPlanner = resolveOrchestratorExecutionStatus(
            plannerTitle = "Claude Opus 5.5",
            plannerEffort = EffortLevel.HIGH,
            plannerGroup = claudeGroup,
            executorTitle = "Gemini 4 Hydrogen",
            executorEffort = EffortLevel.HIGH,
            executorGroup = hydrogenGroup,
            orchestratorModels = orchestratorGroup.models,
        )
        assertFalse(customPlanner.isTwoPhaseNative)
        assertFalse(customPlanner.isSameRoleSingleAgent)
        assertNull(customPlanner.nativePreset)
        assertEquals("Claude Opus 5.5 (High)", customPlanner.effectiveModelLabel)

        val sameRole = resolveOrchestratorExecutionStatus(
            plannerTitle = "Gemini 4 Neon",
            plannerEffort = EffortLevel.HIGH,
            plannerGroup = neonGroup,
            executorTitle = "Gemini 4 Neon",
            executorEffort = EffortLevel.HIGH,
            executorGroup = neonGroup,
            orchestratorModels = orchestratorGroup.models,
        )
        assertFalse(sameRole.isTwoPhaseNative)
        assertTrue(sameRole.isSameRoleSingleAgent)
        assertNull(sameRole.nativePreset)
        assertEquals("Gemini 4 Neon (High)", sameRole.effectiveModelLabel)

        val sameModelDifferentEffort = resolveOrchestratorExecutionStatus(
            plannerTitle = "Gemini 4 Neon",
            plannerEffort = EffortLevel.XHIGH,
            plannerGroup = neonGroup,
            executorTitle = "Gemini 4 Neon",
            executorEffort = EffortLevel.MEDIUM,
            executorGroup = neonGroup,
            orchestratorModels = orchestratorGroup.models,
        )
        assertTrue(sameModelDifferentEffort.isTwoPhaseNative)
        assertFalse(sameModelDifferentEffort.isSameRoleSingleAgent)
        assertNotNull(sameModelDifferentEffort.nativePreset)
    }

    @Test
    fun formatRoleSpecForGroup_omitsEffortWhenGroupHasNoExplicitEfforts() {
        val noEffortGroup = GroupedModel(
            key = "custom-plain",
            baseId = "custom-plain",
            title = "Custom Plain",
            glyphFamily = "Custom Plain",
            badge = null,
            models = listOf(ModelInfo(id = "custom-plain", label = "Custom Plain")),
            variantByEffort = emptyMap(),
            availableEfforts = emptyList(),
            defaultModel = ModelInfo(id = "custom-plain", label = "Custom Plain"),
            isOrchestrator = false,
        )
        assertEquals("Custom Plain", formatRoleSpecForGroup("Custom Plain", EffortLevel.HIGH, noEffortGroup))

        val neonGroup = candidates.first { it.title == "Gemini 4 Neon" }
        assertEquals("Gemini 4 Neon (High)", formatRoleSpecForGroup("Gemini 4 Neon", EffortLevel.HIGH, neonGroup))
    }

    @Test
    fun formatComposerModelLabel_reflectsNativeCustomAndSameRoleModes() {
        val neonPreset = sampleModels.first { it.id == "gemini-pro-orchestrator-neon" }
        assertEquals(
            "Orchestrator (Neon)",
            formatComposerModelLabel(
                neonPreset,
                OrchestratorConfig(planner = "Gemini 4 Neon (High)", executor = "Gemini 4 Hydrogen (High)"),
            ),
        )
        assertEquals(
            "Orchestrator · Claude Opus 5.5",
            formatComposerModelLabel(
                neonPreset,
                OrchestratorConfig(planner = "Claude Opus 5.5 (High)", executor = "Gemini 4 Hydrogen (High)"),
            ),
        )
        assertEquals(
            "Gemini 4 Neon",
            formatComposerModelLabel(
                neonPreset,
                OrchestratorConfig(planner = "Gemini 4 Neon (High)", executor = "Gemini 4 Neon (High)"),
            ),
        )
    }
}
