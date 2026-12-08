package ai.antigem.ui.models

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.domain.model.AgyQuotaGroups
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ModelFamily
import ai.antigem.domain.model.ModelGroupPrefs
import ai.antigem.domain.model.ModelQuota
import ai.antigem.domain.model.ModelQuotaGroup
import ai.antigem.domain.model.QuotaAgent
import ai.antigem.domain.model.QuotaGroup
import ai.antigem.domain.model.QuotaSummaryResponse
import ai.antigem.domain.model.QuotaWindowInfo
import ai.antigem.i18n.L
import ai.antigem.theme.DesignPalette
import ai.antigem.theme.GeminiTheme
import ai.antigem.theme.QuotaAmber
import ai.antigem.theme.QuotaGreen
import ai.antigem.theme.QuotaRed
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.components.AgyAccent
import ai.antigem.ui.components.ClaudeAccent
import ai.antigem.ui.components.MotionTokens
import ai.antigem.ui.components.breathePulse
import ai.antigem.ui.components.glassSpecularEdge
import ai.antigem.ui.components.pressScale
import ai.antigem.ui.components.rememberReduceMotion
import ai.antigem.ui.components.staggeredEntrance
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SheetCornerRadius = 28.dp
private val SheetShape = RoundedCornerShape(topStart = SheetCornerRadius, topEnd = SheetCornerRadius)
private val SheetGlassTint = Color(0xFF141820).copy(alpha = 0.70f)
private val SheetFallbackSurface = Color(0xFF0F1522).copy(alpha = 0.92f)
private val SheetBorderColor = Color.White.copy(alpha = 0.10f)
private val CardGlassFill = Color(0xFF1A2233).copy(alpha = 0.64f)
private val ScrimColor = Color.Black.copy(alpha = 0.40f)
private val TextPrimaryDark = Color(0xFFF1F5F9)
private val TextMutedDark = Color(0xFF94A3B8)

/**
 * In-window frosted glass modal bottom sheet for Antigravity model selection.
 * Uses Haze 32dp backdrop blur when mounted over [hazeState], falling back to solid `#0F1522` at 92% alpha
 * when blur is unavailable (e.g., previews or pre-API 31).
 */
@Composable
fun ModelSelectorBottomSheet(
    selectedModelId: String,
    availableModels: List<AiModel>,
    @Suppress("UNUSED_PARAMETER") quotas: List<ModelQuota>,
    quotaSummary: QuotaSummaryResponse? = null,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean = true,
    hazeState: HazeState? = null
) {
    val reduceMotion = rememberReduceMotion()
    val density = LocalDensity.current
    val dragOffsetPx = remember { Animatable(0f) }
    val dismissDragThresholdPx = with(density) { 112.dp.toPx() }

    LaunchedEffect(visible) {
        if (visible) {
            dragOffsetPx.snapTo(0f)
        }
    }

    if (visible) {
        BackHandler(onBack = onDismiss)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 40% black scrim behind sheet, dimming smoothly as user drags down
        AnimatedVisibility(
            visible = visible,
            enter = if (reduceMotion) fadeIn(snap()) else fadeIn(tween(220, easing = MotionTokens.EaseOut)),
            exit = if (reduceMotion) fadeOut(snap()) else fadeOut(tween(180, easing = MotionTokens.EaseOut))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val dragProgress = (dragOffsetPx.value / (dismissDragThresholdPx * 2.2f)).coerceIn(0f, 0.72f)
                        alpha = 1f - dragProgress
                    }
                    .background(ScrimColor)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onDismiss() })
                    }
                    .semantics { contentDescription = L.common.close }
            )
        }

        // Animated bottom sheet entering & exiting with crisp EaseDrawer / spring
        AnimatedVisibility(
            visible = visible,
            enter = if (reduceMotion) fadeIn(snap()) else slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)
            ) + fadeIn(tween(190, easing = MotionTokens.EaseOut)),
            exit = if (reduceMotion) fadeOut(snap()) else slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(210, easing = MotionTokens.EaseDrawer)
            ) + fadeOut(tween(160, easing = MotionTokens.EaseOut)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ModelSelectorSheetBody(
                selectedModelId = selectedModelId,
                availableModels = availableModels,
                quotaSummary = quotaSummary,
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                onSelectModel = onSelectModel,
                onDismiss = onDismiss,
                hazeState = hazeState,
                dragOffsetPx = dragOffsetPx,
                dismissDragThresholdPx = dismissDragThresholdPx
            )
        }
    }
}

@Composable
private fun ModelSelectorSheetBody(
    selectedModelId: String,
    availableModels: List<AiModel>,
    quotaSummary: QuotaSummaryResponse?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit,
    hazeState: HazeState?,
    dragOffsetPx: Animatable<Float, *>,
    dismissDragThresholdPx: Float
) {
    val context = LocalContext.current
    val inPreview = LocalInspectionMode.current
    remember(inPreview) {
        if (!inPreview) runCatching { ModelGroupPrefs.init(context) }
        true
    }
    val overrides by ModelGroupPrefs.overrides(QuotaAgent.AGY).collectAsState()
    val pillWindow by ModelGroupPrefs.pillWindow(QuotaAgent.AGY).collectAsState()
    var editing by remember { mutableStateOf(false) }
    var isDraggingHandle by remember { mutableStateOf(false) }

    val groups = remember(quotaSummary) { AgyQuotaGroups.groups(quotaSummary) }
    val families = remember(availableModels) { groupModelsByBaseName(availableModels) }
    val currentLevel by remember(availableModels, selectedModelId) {
        derivedStateOf {
            availableModels.firstOrNull { it.id == selectedModelId }
                ?.let { m -> m.levelKey.ifBlank { m.tier.orEmpty() } }
                .orEmpty()
        }
    }
    val sections = remember(groups, families, overrides) {
        if (groups.isEmpty()) {
            listOf(AgySection(null, families))
        } else {
            val byGroup = families.groupBy { AgyQuotaGroups.groupOf(it.variants.first().model, groups, overrides)?.id }
            groups.mapNotNull { g -> byGroup[g.id]?.let { AgySection(g, it) } } +
                listOfNotNull(byGroup[null]?.let { AgySection(null, it) })
        }
    }

    val reduceMotion = rememberReduceMotion()
    val isDark = isAppInDarkTheme()
    val scope = rememberCoroutineScope()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val handleScaleX by animateFloatAsState(
        targetValue = if (isDraggingHandle && !reduceMotion) 1.32f else 1f,
        animationSpec = MotionTokens.spec(reduceMotion, MotionTokens.CrispSpring),
        label = "sheet_handle_scale"
    )
    val handleAlpha by animateFloatAsState(
        targetValue = if (isDraggingHandle) 0.44f else 0.26f,
        animationSpec = MotionTokens.spec(reduceMotion, tween(140, easing = MotionTokens.EaseOut)),
        label = "sheet_handle_alpha"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = dragOffsetPx.value
                val dragShrink = (dragOffsetPx.value / (dismissDragThresholdPx * 3f)).coerceIn(0f, 0.014f)
                val s = 1f - dragShrink
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
    ) {
        val sheetMaxHeight = (maxHeight - statusBarTop).coerceAtLeast(320.dp)
        val sheetModifier = Modifier
            .fillMaxWidth()
            .heightIn(max = sheetMaxHeight)
            .clip(SheetShape)
            .then(
                if (hazeState != null && !inPreview) {
                    Modifier.hazeEffect(
                        state = hazeState,
                        style = HazeStyle(
                            backgroundColor = Color(0xFF0F1522),
                            tints = listOf(HazeTint(if (isDark) SheetGlassTint else Color.White.copy(alpha = 0.82f))),
                            fallbackTint = HazeTint(if (isDark) SheetFallbackSurface else Color.White.copy(alpha = 0.94f)),
                            blurRadius = 32.dp,
                            noiseFactor = 0f
                        )
                    )
                } else {
                    Modifier.background(if (isDark) SheetFallbackSurface else MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                }
            )
            .border(
                width = 1.dp,
                color = if (isDark) SheetBorderColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                shape = SheetShape
            )
            // Consume background taps so clicks inside sheet do not dismiss it
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }

        Column(
            modifier = sheetModifier.navigationBarsPadding()
        ) {
            // Drag handle + Header share vertical swipe-to-dismiss cleanly without conflicting with list scroll
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            val next = (dragOffsetPx.value + delta).coerceAtLeast(0f)
                            scope.launch { dragOffsetPx.snapTo(next) }
                        },
                        onDragStarted = { isDraggingHandle = true },
                        onDragStopped = { velocity ->
                            isDraggingHandle = false
                            if (dragOffsetPx.value >= dismissDragThresholdPx || velocity > 900f) {
                                onDismiss()
                            } else {
                                scope.launch {
                                    if (reduceMotion) dragOffsetPx.snapTo(0f)
                                    else dragOffsetPx.animateTo(0f, MotionTokens.DetentSpring)
                                }
                            }
                        }
                    )
            ) {
                // Single drag handle: 36x4dp with 12dp top padding, morphs subtly while dragged
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .graphicsLayer {
                                scaleX = handleScaleX
                                alpha = if (isDark) handleAlpha else if (isDraggingHandle) 0.36f else 0.20f
                            }
                            .clip(CircleShape)
                            .background(if (isDark) Color.White else Color.Black)
                    )
                }

                SelectModelHeader(
                    modelCount = availableModels.size,
                    isRefreshing = isRefreshing,
                    canEditGroups = groups.size > 1,
                    editing = editing,
                    accent = MaterialTheme.colorScheme.primary,
                    onToggleEdit = { editing = !editing },
                    onRefresh = onRefresh
                )
            }

            Spacer(Modifier.height(16.dp))

            // Smooth cross-transition between "Shown in chat" and Edit Groups banner
            AnimatedContent(
                targetState = editing,
                transitionSpec = { MotionTokens.pillSwapTransition(reduceMotion) },
                label = "sheet_header_banner_swap"
            ) { isEditing ->
                if (isEditing) {
                    EditGroupsBanner(
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    ) { editing = false }
                } else if (groups.any { it.fiveHour != null }) {
                    PillWindowRow(
                        selected = pillWindow,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp),
                        onSelect = { ModelGroupPrefs.setPillWindow(QuotaAgent.AGY, it) }
                    )
                } else {
                    Spacer(Modifier.height(0.dp))
                }
            }

            Spacer(Modifier.height(16.dp))

            if (availableModels.isEmpty()) {
                NoModelsCard(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Spacer(Modifier.height(16.dp))
            } else {
                val activeFamily = remember(families, selectedModelId) {
                    families.firstOrNull { f -> f.variants.any { it.model.id == selectedModelId } } ?: families.firstOrNull()
                }
                val activeVariants = remember(activeFamily) {
                    activeFamily?.variants?.sortedBy { tierRank(it.tierLabel) }.orEmpty()
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    var runningCardIndex = 0
                    sections.forEachIndexed { sectionIndex, section ->
                        val accent = section.group?.let(::agyGroupColor) ?: DesignPalette.ElectricBlue
                        item(key = "h_${section.group?.id ?: "_none"}") {
                            QuotaGroupHeader(
                                title = section.group?.title ?: L.common.models,
                                accent = accent,
                                count = section.families.size,
                                windows = section.group?.headerWindows.orEmpty(),
                                titleHorizontalPadding = 20.dp,
                                quotaRowHorizontalPadding = 20.dp,
                                modifier = Modifier
                                    .staggeredEntrance(index = sectionIndex, maxStagger = 4, offsetDp = 8.dp)
                                    .animateItem(
                                        placementSpec = if (reduceMotion) null else MotionTokens.PlacementSpring
                                    )
                            )
                        }
                        itemsIndexed(section.families, key = { _, fam -> "m_${fam.baseId}" }) { _, family ->
                            val idx = runningCardIndex++
                            val key = AgyQuotaGroups.modelKey(family.variants.first().model)
                            AgyModelCard(
                                family = family,
                                selectedModelId = selectedModelId,
                                currentLevel = currentLevel,
                                accent = accent,
                                editing = editing,
                                staggerIndex = idx,
                                groupControl = if (editing) {
                                    {
                                        GroupMoveButton(
                                            current = section.group,
                                            automatic = AgyQuotaGroups.autoGroup(family.variants.first().model, groups),
                                            isMoved = overrides[key] != null && groups.any { it.id == overrides[key] },
                                            groups = groups,
                                            accent = accent,
                                            onPick = { ModelGroupPrefs.setGroup(QuotaAgent.AGY, key, it) }
                                        )
                                    }
                                } else null,
                                onSelect = { id ->
                                    val alreadyInFamily = family.variants.any { it.model.id == selectedModelId }
                                    onSelectModel(id)
                                    if (alreadyInFamily || family.variants.size <= 1) {
                                        onDismiss()
                                    }
                                },
                                modifier = Modifier
                                    .padding(horizontal = 20.dp)
                                    .animateItem(
                                        placementSpec = if (reduceMotion) null else MotionTokens.PlacementSpring
                                    )
                            )
                        }
                    }
                }

                if (!editing && activeFamily != null && activeVariants.isNotEmpty()) {
                    val selectedVariantIdx = activeVariants.indexOfFirst { it.model.id == selectedModelId }.coerceAtLeast(0)
                    EffortIntensitySlider(
                        modelName = activeFamily.baseName,
                        effortLabels = activeVariants.map { levelName(it) },
                        selectedIndex = selectedVariantIdx,
                        onSelectIndex = { idx ->
                            activeVariants.getOrNull(idx)?.let { onSelectModel(it.model.id) }
                        },
                        isDark = isDark,
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .padding(top = 4.dp, bottom = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectModelHeader(
    modelCount: Int,
    isRefreshing: Boolean,
    canEditGroups: Boolean,
    editing: Boolean,
    accent: Color,
    onToggleEdit: () -> Unit,
    onRefresh: () -> Unit
) {
    val isDark = isAppInDarkTheme()
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val primaryInk = if (isDark) TextPrimaryDark else MaterialTheme.colorScheme.onSurface
    val mutedInk = if (isDark) TextMutedDark else MaterialTheme.colorScheme.onSurfaceVariant
    val subtitle = if (modelCount > 0) {
        "Antigravity \u00B7 " + if (modelCount == 1) "1 model" else "$modelCount models"
    } else {
        "Antigravity \u00B7 ${L.models.modelSelectorBottom.noModelsLoaded}"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Rocket icon in 40dp tinted circle with subtle pulse when refreshing
        Box(
            modifier = Modifier
                .size(40.dp)
                .breathePulse(
                    enabled = isRefreshing,
                    minAlpha = 0.78f,
                    maxAlpha = 1f,
                    minScale = 0.96f,
                    maxScale = 1.05f,
                    durationMs = 900
                )
                .clip(CircleShape)
                .background(accent.copy(alpha = if (isDark) 0.18f else 0.12f))
                .border(1.dp, accent.copy(alpha = 0.28f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.RocketLaunch,
                contentDescription = L.common.selectModel,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = L.common.selectModel,
                style = MaterialTheme.typography.titleLarge,
                color = primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            AnimatedContent(
                targetState = subtitle,
                transitionSpec = { MotionTokens.pillSwapTransition(reduceMotion) },
                label = "select_model_subtitle"
            ) { text ->
                Text(
                    text = text,
                    fontSize = 13.sp,
                    color = mutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (canEditGroups) {
            EditGroupsAction(editing = editing, accent = accent, onToggle = onToggleEdit)
        }

        val refreshInteraction = remember { MutableInteractionSource() }
        val angle = if (isRefreshing && !reduceMotion) {
            val inf = rememberInfiniteTransition(label = "select_model_refresh")
            inf.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Restart),
                label = "select_model_refresh_angle"
            ).value
        } else 0f

        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onRefresh()
            },
            enabled = !isRefreshing,
            interactionSource = refreshInteraction,
            modifier = Modifier
                .size(48.dp)
                .pressScale(refreshInteraction, enabled = !isRefreshing)
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = L.common.refresh,
                tint = accent,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = angle }
            )
        }
    }
}

private data class AgySection(val group: QuotaGroup?, val families: List<SubGroupedModel>)

private fun agyGroupColor(g: QuotaGroup): Color = when {
    g.id == "argon" || g.title.contains("argon", ignoreCase = true) -> Color(0xFF818CF8)
    g.id == "claude_gpt" || g.title.contains("claude", ignoreCase = true) || g.title.contains("gpt", ignoreCase = true) -> ClaudeAccent
    g.id == "gemini" || g.title.contains("gemini", ignoreCase = true) -> DesignPalette.ElectricBlue
    else -> AgyAccent
}

@Composable
private fun NoModelsCard(modifier: Modifier = Modifier) {
    val isDark = isAppInDarkTheme()
    val primaryInk = if (isDark) TextPrimaryDark else MaterialTheme.colorScheme.onSurface
    val mutedInk = if (isDark) TextMutedDark else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) CardGlassFill else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(
            1.dp,
            if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.RocketLaunch,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = L.models.modelSelectorBottom.noModelsLoaded2,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = primaryInk,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = L.models.modelSelectorBottom.connectYourGoogleAccountInSettings,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                color = mutedInk
            )
        }
    }
}

/**
 * Flagship glass model card:
 * - Active card: crisp 1.5dp accent border, clean inner specular glass highlight (zero shadow bleed), and "Active" badge.
 * - Inactive card: hairline neutral border, press-scale 0.98 with haptic tick.
 * - Thinking levels rendered as selectable compact chips, highlighting the current level.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgyModelCard(
    family: SubGroupedModel,
    selectedModelId: String,
    currentLevel: String,
    accent: Color,
    editing: Boolean,
    staggerIndex: Int,
    groupControl: (@Composable () -> Unit)?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isAppInDarkTheme()
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val variants = remember(family) { family.variants.sortedBy { tierRank(it.tierLabel) } }
    val active = variants.firstOrNull { it.model.id == selectedModelId }
    val isActive = active != null
    val highlightedVariant = active ?: variantWithLevel(variants, currentLevel)

    val cardShape = RoundedCornerShape(16.dp)
    val borderColor by animateColorAsState(
        targetValue = if (isActive) accent.copy(alpha = 0.85f)
        else if (isDark) Color.White.copy(alpha = 0.09f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
        animationSpec = MotionTokens.spec(reduceMotion, tween(200, easing = MotionTokens.EaseOut)),
        label = "model_card_border"
    )
    val baseFill = if (isDark) CardGlassFill else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    val cardColor by animateColorAsState(
        targetValue = if (isActive) accent.copy(alpha = if (isDark) 0.16f else 0.10f) else baseFill,
        animationSpec = MotionTokens.spec(reduceMotion, tween(200, easing = MotionTokens.EaseOut)),
        label = "model_card_fill"
    )
    val primaryInk = if (isDark) TextPrimaryDark else MaterialTheme.colorScheme.onSurface
    val mutedInk = if (isDark) TextMutedDark else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelect((active ?: variantWithLevel(variants, currentLevel) ?: defaultVariant(variants)).model.id)
        },
        interactionSource = interaction,
        enabled = !editing,
        shape = cardShape,
        color = cardColor,
        border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .staggeredEntrance(index = staggerIndex, maxStagger = 8, offsetDp = 12.dp, stepDelayMs = 26L)
            .pressScale(interaction, enabled = !editing, pressedScale = 0.98f)
            .semantics { this.selected = isActive }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassSpecularEdge(cornerRadius = 16.dp, accent = accent, isActive = isActive, isDark = isDark)
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = family.baseName,
                        fontSize = 15.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (family.description.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = family.description,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = mutedInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                AnimatedVisibility(
                    visible = isActive && !editing,
                    enter = MotionTokens.badgePopEnter(reduceMotion),
                    exit = MotionTokens.badgePopExit(reduceMotion)
                ) {
                    Row {
                        Spacer(Modifier.width(10.dp))
                        ActiveModelBadge(accent)
                    }
                }
            }

            if (variants.size > 1) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    variants.forEach { variant ->
                        val chipSelected = variant.model.id == highlightedVariant?.model?.id
                        ThinkingTierChip(
                            label = levelName(variant),
                            isSelected = chipSelected,
                            isCardActive = isActive,
                            accent = accent,
                            enabled = !editing,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(variant.model.id)
                            }
                        )
                    }
                }
            }

            if (groupControl != null) {
                Spacer(Modifier.height(10.dp))
                groupControl()
            }
        }
    }
}

@Composable
private fun ThinkingTierChip(
    label: String,
    isSelected: Boolean,
    isCardActive: Boolean,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val isDark = isAppInDarkTheme()
    val reduceMotion = rememberReduceMotion()
    val interaction = remember { MutableInteractionSource() }
    val highlight = isSelected && (isCardActive || isDark)
    val targetBg = when {
        isSelected && isCardActive -> accent.copy(alpha = 0.24f)
        isSelected -> accent.copy(alpha = if (isDark) 0.15f else 0.12f)
        else -> if (isDark) Color.White.copy(alpha = 0.05f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    }
    val targetStroke = when {
        isSelected && isCardActive -> accent.copy(alpha = 0.65f)
        isSelected -> accent.copy(alpha = 0.38f)
        else -> if (isDark) Color.White.copy(alpha = 0.09f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
    }
    val targetInk = when {
        highlight && isCardActive -> if (isDark) Color(0xFFF8FAFC) else accent
        isSelected -> accent
        else -> if (isDark) TextMutedDark else MaterialTheme.colorScheme.onSurfaceVariant
    }

    val bg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = MotionTokens.spec(reduceMotion, tween(170, easing = MotionTokens.EaseOut)),
        label = "tier_chip_bg"
    )
    val stroke by animateColorAsState(
        targetValue = targetStroke,
        animationSpec = MotionTokens.spec(reduceMotion, tween(170, easing = MotionTokens.EaseOut)),
        label = "tier_chip_stroke"
    )
    val ink by animateColorAsState(
        targetValue = targetInk,
        animationSpec = MotionTokens.spec(reduceMotion, tween(170, easing = MotionTokens.EaseOut)),
        label = "tier_chip_ink"
    )

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, stroke),
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .pressScale(interaction, enabled = enabled, pressedScale = 0.94f)
            .semantics { selected = isSelected }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = ink,
                maxLines = 1
            )
        }
    }
}

private fun tierRank(label: String): Int = when (label.lowercase()) {
    "minimal" -> 0
    "low" -> 1
    "medium", "med" -> 2
    "high" -> 3
    "xhigh", "extra high", "extra-high" -> 4
    "max" -> 5
    else -> 6
}

/** A level's name as shown: the hub's own ("Extra High"), else the translated Low / Medium / High. */
private fun levelName(v: ModelVariant): String = when {
    v.model.levelKey.isNotBlank() -> v.tierLabel.ifBlank { v.model.levelKey }
    tierRank(v.tierLabel) == 1 -> L.models.modelSelectorBottom.low
    tierRank(v.tierLabel) == 2 -> L.models.modelSelectorBottom.medium
    tierRank(v.tierLabel) == 3 -> L.models.modelSelectorBottom.high
    else -> v.tierLabel.ifBlank { v.model.displayName }
}

/** The variant with the chat's current thinking [level] (its id, "high", or its name), if the model has it. */
private fun variantWithLevel(variants: List<ModelVariant>, level: String): ModelVariant? =
    level.takeIf { it.isNotBlank() }?.let { l ->
        variants.firstOrNull { it.model.levelKey.equals(l, ignoreCase = true) } ?: variants.firstOrNull { it.tierLabel.equals(l, ignoreCase = true) }
    }

/** Tapping a card (not a tier) picks the server's default tier, else Medium, else the first. */
private fun defaultVariant(variants: List<ModelVariant>): ModelVariant =
    variants.firstOrNull { it.model.isDefault } ?: variants.firstOrNull { tierRank(it.tierLabel) == 2 } ?: variants.first()

/** One model's tier (High, Medium, Low) as a selectable variant. */
data class ModelVariant(
    val model: AiModel,
    val tierLabel: String
)

/** A model with all its thinking tiers. */
data class SubGroupedModel(
    val baseId: String,
    val baseName: String,
    val description: String,
    val family: ModelFamily,
    val variants: List<ModelVariant>
)

private fun groupModelsByBaseName(models: List<AiModel>): List<SubGroupedModel> {
    val map = LinkedHashMap<String, MutableList<AiModel>>()
    for (model in models) map.getOrPut(AgyQuotaGroups.modelKey(model)) { mutableListOf() }.add(model)

    return map.map { (baseId, modelList) ->
        val first = modelList.first()
        val cleanBaseName = first.baseName.ifBlank {
            first.displayName.replace(Regex("\\s*\\((High|Medium|Low|Med|Thinking)\\)", RegexOption.IGNORE_CASE), "").trim()
        }
        val variants = modelList.map { m ->
            val label = m.tier?.ifBlank { null } ?: when {
                m.key.endsWith("-high", ignoreCase = true) || m.id.endsWith("-high", ignoreCase = true) || m.displayName.contains("High", ignoreCase = true) -> "High"
                m.key.endsWith("-medium", ignoreCase = true) || m.key.endsWith("-med", ignoreCase = true) || m.id.endsWith("-medium", ignoreCase = true) || m.displayName.contains("Medium", ignoreCase = true) -> "Medium"
                m.key.endsWith("-low", ignoreCase = true) || m.id.endsWith("-low", ignoreCase = true) || m.displayName.contains("Low", ignoreCase = true) -> "Low"
                else -> ""
            }
            ModelVariant(m, if (label.equals("Med", ignoreCase = true)) "Medium" else label)
        }
        SubGroupedModel(
            baseId = baseId,
            baseName = cleanBaseName,
            description = first.description,
            family = first.family,
            variants = variants
        )
    }
}

/**
 * Formats countdown strings such as "5h · 15% · 2h 4m" cleanly.
 */
fun formatCleanCountdown(isoString: String?, rawCountdown: String? = null): String {
    if (!isoString.isNullOrBlank()) {
        try {
            val clean = isoString.substringBefore('.').substringBefore('Z')
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val target = sdf.parse(clean)?.time
            if (target != null) {
                val diffMs = target - System.currentTimeMillis()
                if (diffMs <= 0) return L.common.ready
                val totalMins = diffMs / (1000 * 60)
                val days = totalMins / (60 * 24)
                val hours = (totalMins % (60 * 24)) / 60
                val mins = totalMins % 60
                return when {
                    days > 0 && hours > 0 -> L.models.modelSelectorBottom.daysDHoursH(days, hours)
                    days > 0 -> L.models.modelSelectorBottom.daysD(days)
                    hours > 0 && mins > 0 -> L.models.modelSelectorBottom.hoursHMinsM(hours, mins)
                    hours > 0 -> L.models.modelSelectorBottom.hoursH(hours)
                    else -> L.models.modelSelectorBottom.minsM(mins)
                }
            }
        } catch (_: Exception) {}
    }
    if (!rawCountdown.isNullOrBlank()) {
        return rawCountdown.removePrefix("Resets in ").removePrefix("Reset in ").removePrefix("• ").trim()
    }
    return ""
}

fun buildQuotaSummaryLine(
    windowLabel: String,
    fraction: Float?,
    resetTime: String?,
    rawCountdown: String?
): String? {
    if (fraction == null) return null
    val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
    val time = formatCleanCountdown(resetTime, rawCountdown)
    return if (time.isNotBlank()) {
        "$windowLabel \u00B7 $pct% \u00B7 $time"
    } else {
        "$windowLabel \u00B7 $pct%"
    }
}

@Composable
fun QuotaBadgeChip(
    text: String,
    fraction: Float?,
    modifier: Modifier = Modifier
) {
    val pct = fraction?.let { (it * 100f).roundToInt().coerceIn(0, 100) } ?: 100
    val dotColor = when {
        pct > 50 -> QuotaGreen
        pct > 20 -> QuotaAmber
        else -> QuotaRed
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                letterSpacing = 0.1.sp
            )
        }
    }
}

// ----------------------------------------------------------------------------------------------------
// Compose Previews (light data, empty list, 4 models grouped, and low quota red state)
// ----------------------------------------------------------------------------------------------------

private fun previewModelsFour(): List<AiModel> = listOf(
    AiModel(
        id = "gemini-pro-low",
        displayName = "Gemini 2.5 Pro",
        baseName = "Gemini 2.5 Pro",
        description = "Flagship reasoning across code, images, and long context.",
        tier = "Low",
        levelKey = "low"
    ),
    AiModel(
        id = "gemini-pro-medium",
        displayName = "Gemini 2.5 Pro",
        baseName = "Gemini 2.5 Pro",
        description = "Flagship reasoning across code, images, and long context.",
        tier = "Medium",
        levelKey = "medium",
        isDefault = true
    ),
    AiModel(
        id = "gemini-pro-high",
        displayName = "Gemini 2.5 Pro",
        baseName = "Gemini 2.5 Pro",
        description = "Flagship reasoning across code, images, and long context.",
        tier = "High",
        levelKey = "high"
    ),
    AiModel(
        id = "gemini-pro-xhigh",
        displayName = "Gemini 2.5 Pro",
        baseName = "Gemini 2.5 Pro",
        description = "Flagship reasoning across code, images, and long context.",
        tier = "Extra High",
        levelKey = "xhigh"
    ),
    AiModel(
        id = "gemini-flash",
        displayName = "Gemini 2.5 Flash",
        baseName = "Gemini 2.5 Flash",
        description = "Low-latency fast coding assistant.",
        family = ModelFamily.GEMINI
    ),
    AiModel(
        id = "claude-sonnet-4",
        displayName = "Claude Sonnet 4",
        baseName = "Claude Sonnet 4",
        description = "Balanced coding & agentic execution.",
        family = ModelFamily.CLAUDE
    ),
    AiModel(
        id = "claude-opus-4",
        displayName = "Claude Opus 4",
        baseName = "Claude Opus 4",
        description = "Deep architectural analysis.",
        family = ModelFamily.CLAUDE
    )
)

private fun previewQuotaSummary(fiveHourLeft: Float, weeklyLeft: Float): QuotaSummaryResponse = QuotaSummaryResponse(
    groups = listOf(
        ModelQuotaGroup(
            groupId = "gemini",
            groupName = "Gemini Models",
            description = "Gemini 2.5 Pro, Gemini 2.5 Flash",
            fiveHour = QuotaWindowInfo(window = "5h", remainingFraction = fiveHourLeft, countdown = "2h 14m"),
            weekly = QuotaWindowInfo(window = "7d", remainingFraction = weeklyLeft, countdown = "4d 8h")
        ),
        ModelQuotaGroup(
            groupId = "claude_gpt",
            groupName = "Claude & GPT",
            description = "Claude Sonnet 4, Claude Opus 4",
            fiveHour = QuotaWindowInfo(window = "5h", remainingFraction = (fiveHourLeft + 0.1f).coerceAtMost(1f), countdown = "3h 40m"),
            weekly = QuotaWindowInfo(window = "7d", remainingFraction = (weeklyLeft + 0.15f).coerceAtMost(1f), countdown = "5d 12h")
        )
    )
)

@Preview(name = "Select Model - Light Data", showBackground = true, heightDp = 640)
@Composable
private fun SelectModelSheetLightDataPreview() {
    GeminiTheme(darkTheme = false) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFFE2E8F0))) {
            ModelSelectorBottomSheet(
                selectedModelId = "gemini-pro-high",
                availableModels = previewModelsFour().take(5),
                quotas = emptyList(),
                quotaSummary = QuotaSummaryResponse(
                    groups = listOf(previewQuotaSummary(0.84f, 0.68f).groups.first())
                ),
                onSelectModel = {},
                onDismiss = {}
            )
        }
    }
}

@Preview(name = "Select Model - Empty List", showBackground = true, heightDp = 520)
@Composable
private fun SelectModelSheetEmptyPreview() {
    GeminiTheme(darkTheme = true) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0F1A))) {
            ModelSelectorBottomSheet(
                selectedModelId = "",
                availableModels = emptyList(),
                quotas = emptyList(),
                quotaSummary = null,
                onSelectModel = {},
                onDismiss = {}
            )
        }
    }
}

@Preview(name = "Select Model - 4 Models Grouped", showBackground = true, heightDp = 760)
@Composable
private fun SelectModelSheetFourModelsPreview() {
    GeminiTheme(darkTheme = true) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0F1A))) {
            ModelSelectorBottomSheet(
                selectedModelId = "gemini-pro-high",
                availableModels = previewModelsFour(),
                quotas = emptyList(),
                quotaSummary = previewQuotaSummary(0.76f, 0.42f),
                onSelectModel = {},
                onDismiss = {}
            )
        }
    }
}

@Preview(name = "Select Model - Low Quota Red State", showBackground = true, heightDp = 680)
@Composable
private fun SelectModelSheetLowQuotaRedPreview() {
    GeminiTheme(darkTheme = true) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0F1A))) {
            ModelSelectorBottomSheet(
                selectedModelId = "gemini-pro-medium",
                availableModels = previewModelsFour().take(5),
                quotas = emptyList(),
                quotaSummary = QuotaSummaryResponse(
                    groups = listOf(previewQuotaSummary(0.11f, 0.18f).groups.first())
                ),
                onSelectModel = {},
                onDismiss = {}
            )
        }
    }
}
