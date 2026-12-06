package ai.antigem.ui.models

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.domain.model.QuotaGroup
import ai.antigem.domain.model.QuotaPillWindow
import ai.antigem.domain.model.QuotaWindowUi
import ai.antigem.domain.model.quotaPercentText
import ai.antigem.i18n.L
import ai.antigem.theme.DesignPalette
import ai.antigem.theme.QuotaAmber
import ai.antigem.theme.QuotaGreen
import ai.antigem.theme.QuotaRed
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.components.MotionTokens
import ai.antigem.ui.components.glassSpecularEdge
import ai.antigem.ui.components.pressScale
import ai.antigem.ui.components.rememberReduceMotion
import ai.antigem.ui.components.shimmerSweep

private val QuotaCardBgDark = Color(0xFF1A2233).copy(alpha = 0.68f)
private val QuotaCardBorderDark = Color.White.copy(alpha = 0.10f)
private val SegmentTrackDark = Color(0xFF0E131D)

/** Green (> 50%) / Amber (20-50%) / Red (< 20%) by quota remaining. */
fun quotaLeftColor(remaining: Float): Color = when {
    remaining > 0.50f -> QuotaGreen
    remaining >= 0.20f -> QuotaAmber
    else -> QuotaRed
}

/**
 * Compact equal-width quota card: window label, animated percent, thin progress bar, and reset countdown.
 */
@Composable
fun QuotaMeter(window: QuotaWindowUi, modifier: Modifier = Modifier) {
    val isDark = isAppInDarkTheme()
    val reduceMotion = rememberReduceMotion()
    val targetRemaining = window.remaining.coerceIn(0f, 1f)
    var barReady by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(reduceMotion) {
        barReady = true
    }
    val animatedRemaining by animateFloatAsState(
        targetValue = if (barReady) targetRemaining else 0f,
        animationSpec = MotionTokens.spec(
            reduceMotion,
            tween(durationMillis = 320, easing = MotionTokens.EaseOut)
        ),
        label = "quota_meter_value"
    )
    val color by animateColorAsState(
        targetValue = quotaLeftColor(targetRemaining),
        animationSpec = MotionTokens.spec(reduceMotion, tween(220, easing = MotionTokens.EaseOut)),
        label = "quota_meter_color"
    )
    val pctText = quotaPercentText(animatedRemaining, window.oneDecimal)
    val time = formatCleanCountdown(window.resetIso, window.countdown)
    val primaryInk = if (isDark) Color(0xFFF1F5F9) else MaterialTheme.colorScheme.onSurface
    val mutedInk = if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) QuotaCardBgDark else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(
            1.dp,
            if (isDark) QuotaCardBorderDark else MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassSpecularEdge(cornerRadius = 14.dp, isDark = isDark)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = window.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryInk,
                    maxLines = 1
                )
                Text(
                    text = pctText,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isDark) Color.White.copy(alpha = 0.10f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = animatedRemaining
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        }
                        .clip(RoundedCornerShape(2.dp))
                        .background(color)
                        .shimmerSweep(
                            enabled = targetRemaining > 0.01f,
                            color = Color.White,
                            maxAlpha = 0.22f,
                            durationMs = 1150,
                            delayBetweenMs = 2800
                        )
                )
            }

            if (time.isNotBlank()) {
                Text(
                    text = time,
                    fontSize = 11.sp,
                    color = mutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Section header of a quota group: colored dot + small-caps title + model count,
 * followed by two equal-width quota cards (`weight(1f)` each, `8.dp` gap, no right clipping).
 */
@Composable
fun QuotaGroupHeader(
    title: String,
    accent: Color,
    count: Int,
    windows: List<QuotaWindowUi>,
    modifier: Modifier = Modifier,
    titleHorizontalPadding: Dp = 0.dp,
    quotaRowHorizontalPadding: Dp = 0.dp
) {
    val isDark = isAppInDarkTheme()
    val mutedInk = if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = titleHorizontalPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title.uppercase(),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
                color = mutedInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (count == 1) "1 model" else L.models.quotaGroupUi.countModels(count),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = mutedInk.copy(alpha = 0.85f),
                maxLines = 1
            )
        }
        if (windows.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = quotaRowHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                windows.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { w ->
                            QuotaMeter(window = w, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Display setting: "Shown in chat" label + 12sp muted helper text on top,
 * and full-width 40dp sliding spring segmented control (`5h` | `7d`) directly below.
 */
@Composable
fun PillWindowRow(
    selected: QuotaPillWindow,
    accent: Color,
    modifier: Modifier = Modifier,
    onSelect: (QuotaPillWindow) -> Unit
) {
    val isDark = isAppInDarkTheme()
    val primaryInk = if (isDark) Color(0xFFF1F5F9) else MaterialTheme.colorScheme.onSurface
    val mutedInk = if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = L.models.quotaGroupUi.shownInChat,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryInk
            )
            Text(
                text = L.models.quotaGroupUi.shareLeftNextToTheModel,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = mutedInk
            )
        }
        SlidingWindowSegmentedControl(
            selected = selected,
            accent = accent,
            onSelect = onSelect
        )
    }
}

@Composable
private fun SlidingWindowSegmentedControl(
    selected: QuotaPillWindow,
    accent: Color,
    onSelect: (QuotaPillWindow) -> Unit
) {
    val isDark = isAppInDarkTheme()
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val options = remember { listOf(QuotaPillWindow.FIVE_HOUR to "5h", QuotaPillWindow.WEEKLY to "7d") }
    val selectedIndex = if (selected == QuotaPillWindow.FIVE_HOUR) 0 else 1
    val shape = RoundedCornerShape(12.dp)
    val thumbShape = RoundedCornerShape(9.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(if (isDark) SegmentTrackDark else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(
                1.dp,
                if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
                shape
            )
            .padding(3.dp)
            .selectableGroup()
    ) {
        val segmentWidth = (maxWidth / options.size).coerceAtLeast(0.dp)
        val targetOffsetPx = with(density) { (segmentWidth * selectedIndex).toPx() }
        val indicatorOffsetPx by animateFloatAsState(
            targetValue = targetOffsetPx,
            animationSpec = MotionTokens.spec(reduceMotion, MotionTokens.DetentSpring),
            label = "window_segment_slide"
        )

        Box(
            modifier = Modifier
                .graphicsLayer { translationX = indicatorOffsetPx }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(thumbShape)
                .background(accent.copy(alpha = if (isDark) 0.24f else 0.16f))
                .border(1.dp, accent.copy(alpha = 0.55f), thumbShape)
                .glassSpecularEdge(cornerRadius = 9.dp, accent = accent, isActive = true, isDark = isDark)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        if (isDark) Color(0xFFF8FAFC) else accent
                    } else {
                        if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = MotionTokens.spec(reduceMotion, tween(160, easing = MotionTokens.EaseOut)),
                    label = "segment_label_color"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .semantics { this.selected = isSelected }
                        .clickable(role = Role.Tab) {
                            if (value != selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(value)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = labelColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Header button that turns group editing on and off (48dp touch target). */
@Composable
fun EditGroupsAction(editing: Boolean, accent: Color, onToggle: () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = if (editing) accent.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = MotionTokens.spec(reduceMotion, tween(180, easing = MotionTokens.EaseOut)),
        label = "edit_groups_bg"
    )
    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
        interactionSource = interaction,
        modifier = Modifier
            .size(48.dp)
            .pressScale(interaction)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = editing,
                transitionSpec = { MotionTokens.pillSwapTransition(reduceMotion) },
                label = "edit_groups_icon"
            ) { isEditing ->
                Icon(
                    imageVector = if (isEditing) Icons.Filled.Check else Icons.Outlined.Edit,
                    contentDescription = if (isEditing) L.models.quotaGroupUi.doneEditingGroups else L.models.quotaGroupUi.editQuotaGroups,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Shown while editing groups, in place of the "Shown in chat" section. */
@Composable
fun EditGroupsBanner(accent: Color, modifier: Modifier = Modifier, onDone: () -> Unit) {
    val isDark = isAppInDarkTheme()
    val primaryInk = if (isDark) Color(0xFFF1F5F9) else MaterialTheme.colorScheme.onSurface
    val mutedInk = if (isDark) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Tune, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = L.models.quotaGroupUi.editQuotaGroups,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )
                Text(
                    text = L.models.quotaGroupUi.pickWhichLimitEachModelCounts,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = mutedInk
                )
            }
            TextButton(
                onClick = onDone,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(L.common.done, color = accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Moves a model to another quota group, or back to the automatic one. */
@Composable
fun GroupMoveButton(
    current: QuotaGroup?,
    automatic: QuotaGroup?,
    isMoved: Boolean,
    groups: List<QuotaGroup>,
    accent: Color,
    onPick: (String?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val reduceMotion = rememberReduceMotion()
    val interaction = remember { MutableInteractionSource() }
    val arrowRotation by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = MotionTokens.spec(reduceMotion, tween(180, easing = MotionTokens.EaseOut)),
        label = "group_move_chevron"
    )
    val muted = MaterialTheme.colorScheme.onSurface
    Box {
        Surface(
            onClick = { open = true },
            interactionSource = interaction,
            shape = RoundedCornerShape(10.dp),
            color = accent.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.32f)),
            modifier = Modifier
                .defaultMinSize(minHeight = 40.dp)
                .pressScale(interaction)
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = current?.title ?: L.models.quotaGroupUi.noGroup,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1
                )
                if (isMoved) {
                    Text(
                        text = " \u00B7 moved",
                        fontSize = 11.sp,
                        color = muted.copy(alpha = 0.55f)
                    )
                }
                Icon(
                    Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = arrowRotation }
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(L.models.quotaGroupUi.automatic, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(automatic?.title ?: L.models.quotaGroupUi.noGroup, fontSize = 11.5.sp, color = muted.copy(alpha = 0.55f))
                    }
                },
                leadingIcon = { CheckSlot(!isMoved, accent) },
                onClick = { open = false; onPick(null) },
                modifier = Modifier.semantics { selected = !isMoved }
            )
            HorizontalDivider(color = muted.copy(alpha = 0.08f))
            groups.forEach { g ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(g.title, fontSize = 14.sp)
                            val limits = g.headerWindows.joinToString(" \u00B7 ") { "${it.label} ${quotaPercentText(it.remaining, it.oneDecimal)}" }
                            if (limits.isNotBlank()) Text(limits, fontSize = 11.5.sp, color = muted.copy(alpha = 0.55f))
                        }
                    },
                    leadingIcon = { CheckSlot(isMoved && g.id == current?.id, accent) },
                    onClick = { open = false; onPick(g.id) },
                    modifier = Modifier.semantics { selected = isMoved && g.id == current?.id }
                )
            }
        }
    }
}

@Composable
private fun CheckSlot(on: Boolean, accent: Color) {
    Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
        if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
    }
}

/** Check badge on the currently active model card. */
@Composable
fun ActiveModelBadge(accent: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.18f))
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
            .shimmerSweep(
                enabled = true,
                color = accent,
                maxAlpha = 0.16f,
                durationMs = 1200,
                delayBetweenMs = 2800
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { contentDescription = L.common.active },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(L.common.active, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent)
    }
}
